package dev.fluxlogic;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(FluxLogic.ID)
@PrefixGameTestTemplate(false)
public final class LogisticsGameTests {
    @GameTest(template = "logistics", timeoutTicks = 80)
    public static void waitsForSpaceAndKeepsNetworksSeparate(GameTestHelper helper) {
        UUID network = UUID.randomUUID();
        BarrelBlockEntity source = barrel(helper, 0);
        BarrelBlockEntity target = barrel(helper, 4);
        BarrelBlockEntity unrelated = barrel(helper, 7);
        endpoint(helper, 1, true, Direction.WEST).bind(network);
        endpoint(helper, 3, false, Direction.EAST).bind(network);
        endpoint(helper, 6, false, Direction.EAST).bind(UUID.randomUUID());

        for (int slot = 0; slot < target.getContainerSize(); slot++) {
            target.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        source.setItem(0, new ItemStack(Items.DIAMOND, 20));

        helper.runAtTickTime(18, () -> {
            helper.assertTrue(source.getItem(0).getCount() == 20, "A full destination drained the source");
            helper.assertTrue(unrelated.isEmpty(), "The unrelated network received items");
            target.setItem(0, ItemStack.EMPTY);
        });
        helper.runAtTickTime(27, () -> {
            int received = target.getItem(0).getCount();
            helper.assertTrue(received >= 16 && received <= 20, "Transfer did not resume when space became available");
        });
        helper.runAtTickTime(45, () -> {
            helper.assertTrue(source.isEmpty(), "Some items were left in the source");
            helper.assertTrue(target.getItem(0).is(Items.DIAMOND)
                    && target.getItem(0).getCount() == 20, "The destination did not receive exactly 20 diamonds");
            helper.assertTrue(unrelated.isEmpty(), "The unrelated network received items");
            helper.succeed();
        });
    }

    @GameTest(template = "logistics", timeoutTicks = 200)
    public static void crossesDimensions(GameTestHelper helper) {
        UUID network = UUID.randomUUID();
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos portPos = new BlockPos(8, 100, 8);
        BlockPos targetPos = portPos.east();
        nether.setChunkForced(0, 0, true);
        nether.setBlockAndUpdate(targetPos, Blocks.BARREL.defaultBlockState());
        nether.setBlockAndUpdate(portPos, FluxLogic.RECEIVER.get().defaultBlockState()
                .setValue(EndpointBlock.FACING, Direction.EAST));
        ((EndpointEntity) nether.getBlockEntity(portPos)).bind(network);
        var target = (BarrelBlockEntity) nether.getBlockEntity(targetPos);

        BarrelBlockEntity source = barrel(helper, 0);
        endpoint(helper, 1, true, Direction.WEST).bind(network);
        source.setItem(0, new ItemStack(Items.EMERALD, 16));

        helper.succeedWhen(() -> {
            helper.assertTrue(target.getItem(0).is(Items.EMERALD)
                    && target.getItem(0).getCount() == 16, "The Nether did not receive the emeralds");
            helper.assertTrue(source.isEmpty(), "Some emeralds remained in the Overworld");
            nether.removeBlock(portPos, false);
            nether.removeBlock(targetPos, false);
            nether.setChunkForced(0, 0, false);
        });
    }

    private static BarrelBlockEntity barrel(GameTestHelper helper, int x) {
        BlockPos pos = new BlockPos(x, 1, 0);
        helper.setBlock(pos, Blocks.BARREL);
        return (BarrelBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }

    private static EndpointEntity endpoint(GameTestHelper helper, int x, boolean sender, Direction facing) {
        BlockPos pos = new BlockPos(x, 1, 0);
        var block = sender ? FluxLogic.SENDER.get() : FluxLogic.RECEIVER.get();
        helper.setBlock(pos, block.defaultBlockState().setValue(EndpointBlock.FACING, facing));
        return (EndpointEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }
}

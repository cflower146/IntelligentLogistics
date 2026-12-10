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
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.ItemStackHandler;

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

    @GameTest(template = "logistics", timeoutTicks = 80)
    public static void transfersMixedSlotsInOneBatch(GameTestHelper helper) {
        UUID network = UUID.randomUUID();
        BarrelBlockEntity source = barrel(helper, 0);
        BarrelBlockEntity target = barrel(helper, 4);
        endpoint(helper, 1, true, Direction.WEST).bind(network);
        endpoint(helper, 3, false, Direction.EAST).bind(network);
        source.setItem(0, new ItemStack(Items.DIAMOND, 32));
        source.setItem(2, new ItemStack(Items.EMERALD, 32));

        helper.runAtTickTime(10, () -> {
            helper.assertTrue(source.isEmpty(), "The sender did not move 64 items from two slots in one cycle");
            helper.assertTrue(target.countItem(Items.DIAMOND) == 32
                    && target.countItem(Items.EMERALD) == 32, "The two stacks did not arrive intact");
            helper.succeed();
        });
    }

    @GameTest(template = "logistics", timeoutTicks = 80)
    public static void visitsThreeReceivers(GameTestHelper helper) {
        UUID network = UUID.randomUUID();
        BarrelBlockEntity source = barrel(helper, 0);
        BarrelBlockEntity first = barrel(helper, 3);
        BarrelBlockEntity second = barrel(helper, 5);
        BarrelBlockEntity third = barrel(helper, 7);
        endpoint(helper, 1, true, Direction.WEST).bind(network);
        endpoint(helper, 2, false, Direction.EAST).bind(network);
        endpoint(helper, 4, false, Direction.EAST).bind(network);
        endpoint(helper, 6, false, Direction.EAST).bind(network);
        for (int slot = 0; slot < 3; slot++) {
            source.setItem(slot, new ItemStack(Items.EMERALD, 64));
        }

        helper.runAtTickTime(26, () -> {
            helper.assertTrue(source.isEmpty(), "Three batches did not leave the source");
            helper.assertTrue(first.countItem(Items.EMERALD) == 64 && second.countItem(Items.EMERALD) == 64
                    && third.countItem(Items.EMERALD) == 64, "Round robin skipped a receiver");
            helper.succeed();
        });
    }

    @GameTest(template = "logistics", timeoutTicks = 80)
    public static void skipsOtherHalfOfSourceChest(GameTestHelper helper) {
        UUID network = UUID.randomUUID();
        BlockPos leftPos = new BlockPos(0, 1, 0);
        BlockPos rightPos = leftPos.east();
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        helper.setBlock(leftPos, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        helper.setBlock(rightPos, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        var left = (ChestBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(leftPos));
        BarrelBlockEntity target = barrel(helper, 5);
        endpoint(helper, 2, true, Direction.WEST).bind(network);
        endpoint(helper, leftPos.above(), false, Direction.DOWN).bind(network);
        endpoint(helper, 4, false, Direction.EAST).bind(network);
        left.setItem(0, new ItemStack(Items.EMERALD, 64));

        helper.runAtTickTime(10, () -> {
            helper.assertTrue(target.countItem(Items.EMERALD) == 64,
                    "The sender failed to skip the other half or failed to extract from the double chest");
            helper.assertTrue(left.isEmpty(), "Some emeralds remained in the double chest");
            helper.succeed();
        });
    }

    @GameTest(template = "logistics", timeoutTicks = 80)
    public static void respectsFurnaceFaces(GameTestHelper helper) {
        UUID network = UUID.randomUUID();
        BarrelBlockEntity source = barrel(helper, 0);
        BlockPos furnacePos = new BlockPos(4, 1, 0);
        helper.setBlock(furnacePos, Blocks.FURNACE);
        var furnace = (FurnaceBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(furnacePos));
        endpoint(helper, 1, true, Direction.WEST).bind(network);
        endpoint(helper, 3, false, Direction.EAST).bind(network);
        source.setItem(0, new ItemStack(Items.RAW_IRON, 8));

        helper.runAtTickTime(12, () -> {
            helper.assertTrue(furnace.isEmpty() && source.countItem(Items.RAW_IRON) == 8,
                    "A furnace side accepted a non-fuel item");
            endpoint(helper, furnacePos.above(), false, Direction.DOWN).bind(network);
        });
        helper.runAtTickTime(22, () -> {
            helper.assertTrue(furnace.getItem(0).is(Items.RAW_IRON) && furnace.getItem(0).getCount() == 8
                    && source.isEmpty(), "The same items did not arrive through the furnace top");
            helper.succeed();
        });
    }

    @GameTest(template = "logistics")
    public static void trustsVirtualInsertionSlot(GameTestHelper helper) {
        EndpointEntity sender = endpoint(helper, 1, true, Direction.WEST);
        ItemStackHandler source = new ItemStackHandler();
        source.setStackInSlot(0, new ItemStack(Items.EMERALD, 24));
        ItemStackHandler target = new ItemStackHandler() {
            @Override
            public ItemStack getStackInSlot(int slot) {
                // This slot displays a placeholder but still accepts other items through insertItem.
                return new ItemStack(Items.PAPER);
            }
        };
        int moved = sender.transferTo(source, target);
        helper.assertTrue(moved == 24 && source.getStackInSlot(0).isEmpty(),
                "The virtual slot was skipped because of its display stack");
        ItemStack received = target.extractItem(0, 64, true);
        helper.assertTrue(received.is(Items.EMERALD) && received.getCount() == 24,
                "The virtual slot did not store the full batch");
        helper.succeed();
    }

    private static BarrelBlockEntity barrel(GameTestHelper helper, int x) {
        BlockPos pos = new BlockPos(x, 1, 0);
        helper.setBlock(pos, Blocks.BARREL);
        return (BarrelBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }

    private static EndpointEntity endpoint(GameTestHelper helper, int x, boolean sender, Direction facing) {
        return endpoint(helper, new BlockPos(x, 1, 0), sender, facing);
    }

    private static EndpointEntity endpoint(GameTestHelper helper, BlockPos pos, boolean sender, Direction facing) {
        var block = sender ? FluxLogic.SENDER.get() : FluxLogic.RECEIVER.get();
        helper.setBlock(pos, block.defaultBlockState().setValue(EndpointBlock.FACING, facing));
        return (EndpointEntity) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }
}

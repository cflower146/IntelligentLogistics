package dev.fluxlogic;

import java.util.List;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

final class LinkerItem extends Item {
    private static final String NETWORK = "FluxNetwork";
    private static final String OWNER = "FluxOwner";

    LinkerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null || !(level.getBlockState(context.getClickedPos()).getBlock() instanceof EndpointBlock)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && level.getBlockEntity(context.getClickedPos()) instanceof EndpointEntity endpoint) {
            configure(player, endpoint, context.getItemInHand());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private void configure(Player player, EndpointEntity endpoint, ItemStack stack) {
        UUID playerId = player.getUUID();
        CompoundTag tag = stack.getOrCreateTag();
        if (!endpoint.canConfigure(playerId)
                || (tag.hasUUID(OWNER) && !playerId.equals(tag.getUUID(OWNER)))) {
            player.displayClientMessage(Component.translatable("message.fluxlogic.denied"), true);
            return;
        }

        endpoint.claim(playerId);
        if (player.isShiftKeyDown() || !tag.hasUUID(NETWORK)) {
            UUID selected = endpoint.network();
            if (selected == null) {
                selected = UUID.randomUUID();
                endpoint.bind(selected);
            }
            tag.putUUID(NETWORK, selected);
            tag.putUUID(OWNER, playerId);
        } else {
            endpoint.bind(tag.getUUID(NETWORK));
        }
        player.displayClientMessage(Component.translatable("message.fluxlogic.bound", endpoint.networkLabel()), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            return InteractionResultHolder.pass(stack);
        }
        if (!level.isClientSide) {
            stack.removeTagKey(NETWORK);
            stack.removeTagKey(OWNER);
            player.displayClientMessage(Component.translatable("message.fluxlogic.cleared"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag tag = stack.getTag();
        Component label = tag != null && tag.hasUUID(NETWORK)
                ? Component.literal(tag.getUUID(NETWORK).toString().substring(0, 8))
                : Component.translatable("message.fluxlogic.unlinked");
        tooltip.add(Component.translatable("tooltip.fluxlogic.network", label));
        tooltip.add(Component.translatable("tooltip.fluxlogic.linker"));
    }
}

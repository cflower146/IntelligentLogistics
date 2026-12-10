package dev.fluxlogic;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

final class EndpointEntity extends BlockEntity {
    private static final int TRANSFER_INTERVAL = 8;
    private static final int TRANSFER_LIMIT = 16;

    private UUID owner;
    private UUID network;
    private UUID indexedNetwork;
    private ItemStack buffer = ItemStack.EMPTY;
    private int nextSlot;
    private int nextReceiver;

    EndpointEntity(BlockPos pos, BlockState state) {
        super(FluxLogic.ENDPOINT.get(), pos, state);
    }

    void claim(UUID player) {
        if (owner == null) {
            owner = player;
            setChanged();
        }
    }

    boolean canConfigure(UUID player) {
        return owner == null || owner.equals(player);
    }

    UUID network() {
        return network;
    }

    void bind(UUID network) {
        unregister();
        this.network = network;
        nextReceiver = 0;
        register();
        setChanged();
    }

    Component networkLabel() {
        return network == null ? Component.translatable("message.fluxlogic.unlinked")
                : Component.literal(network.toString().substring(0, 8));
    }

    int bufferCount() {
        return buffer.getCount();
    }

    ItemStack takeBuffer() {
        ItemStack result = buffer;
        buffer = ItemStack.EMPTY;
        setChanged();
        return result;
    }

    private boolean isSender() {
        return ((EndpointBlock) getBlockState().getBlock()).isSender();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        register();
    }

    @Override
    public void onChunkUnloaded() {
        unregister();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        unregister();
        super.setRemoved();
    }

    private void register() {
        if (network != null && level instanceof ServerLevel server && !isSender() && !isRemoved()) {
            ReceiverIndex.add(server.getServer(), network, this);
            indexedNetwork = network;
        }
    }

    private void unregister() {
        if (indexedNetwork != null && level instanceof ServerLevel server) {
            ReceiverIndex.remove(server.getServer(), indexedNetwork, this);
            indexedNetwork = null;
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        unregister();
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        network = tag.hasUUID("Network") ? tag.getUUID("Network") : null;
        buffer = tag.contains("Buffer", Tag.TAG_COMPOUND)
                ? ItemStack.of(tag.getCompound("Buffer")) : ItemStack.EMPTY;
        register();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        if (network != null) {
            tag.putUUID("Network", network);
        }
        if (!buffer.isEmpty()) {
            tag.put("Buffer", buffer.save(new CompoundTag()));
        }
    }

    private BlockPos inventoryPos() {
        return worldPosition.relative(getBlockState().getValue(EndpointBlock.FACING));
    }

    IItemHandler attachedInventory() {
        if (!(level instanceof ServerLevel server) || !server.hasChunkAt(inventoryPos())) {
            return null;
        }
        BlockEntity inventory = server.getBlockEntity(inventoryPos());
        Direction side = getBlockState().getValue(EndpointBlock.FACING).getOpposite();
        return inventory == null ? null : inventory.getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
    }

    static void tickSender(Level level, BlockPos pos, BlockState state, EndpointEntity sender) {
        if (sender.network != null && (level.getGameTime() + pos.asLong()) % TRANSFER_INTERVAL == 0
                && level instanceof ServerLevel server) {
            sender.transfer(server);
        }
    }

    private void transfer(ServerLevel server) {
        List<EndpointEntity> receivers = ReceiverIndex.receivers(server.getServer(), network);
        if (receivers.isEmpty()) {
            return;
        }

        IItemHandler source = buffer.isEmpty() ? attachedInventory() : null;
        if (buffer.isEmpty() && (source == null || source.getSlots() == 0)) {
            return;
        }

        int start = nextReceiver % receivers.size();
        for (int offset = 0; offset < receivers.size(); offset++) {
            int index = (start + offset) % receivers.size();
            EndpointEntity receiver = receivers.get(index);
            if (!(receiver.level instanceof ServerLevel destination)
                    || !destination.shouldTickBlocksAt(receiver.worldPosition)
                    || receiver.isRemoved()
                    || (level == destination && inventoryPos().equals(receiver.inventoryPos()))) {
                continue;
            }
            IItemHandler target = receiver.attachedInventory();
            if (target == null || target == source) {
                continue;
            }
            if (buffer.isEmpty()) {
                extractFor(source, target);
                if (buffer.isEmpty()) {
                    continue;
                }
            }

            int before = buffer.getCount();
            buffer = ItemHandlerHelper.insertItemStacked(target, buffer, false);
            if (buffer.getCount() != before) {
                nextReceiver = index + 1;
                setChanged();
                return;
            }
        }
    }

    private void extractFor(IItemHandler source, IItemHandler target) {
        int slots = source.getSlots();
        for (int offset = 0; offset < slots; offset++) {
            int slot = (nextSlot + offset) % slots;
            ItemStack candidate = source.extractItem(slot, TRANSFER_LIMIT, true);
            if (candidate.isEmpty()) {
                continue;
            }
            int accepted = candidate.getCount()
                    - ItemHandlerHelper.insertItemStacked(target, candidate, true).getCount();
            if (accepted > 0) {
                buffer = source.extractItem(slot, accepted, false);
                if (!buffer.isEmpty()) {
                    nextSlot = (slot + 1) % slots;
                    setChanged();
                    return;
                }
            }
        }
    }
}

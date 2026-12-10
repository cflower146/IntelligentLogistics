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
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

final class EndpointEntity extends BlockEntity {
    private static final int TRANSFER_INTERVAL = 8;
    private static final int TRANSFER_LIMIT = 64;
    private static final int MAX_BATCHES = 8;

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

    Direction inventorySide() {
        return getBlockState().getValue(EndpointBlock.FACING).getOpposite();
    }

    InventoryAccess attachedInventory() {
        BlockPos pos = inventoryPos();
        if (!(level instanceof ServerLevel server) || !server.hasChunkAt(pos)) {
            return null;
        }

        BlockPos identity = pos;
        BlockState state = server.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos otherPos = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!server.hasChunkAt(otherPos)) {
                return null;
            }
            BlockState other = server.getBlockState(otherPos);
            if (state.getValue(ChestBlock.TYPE) == ChestType.RIGHT
                    && other.is(state.getBlock()) && other.getValue(ChestBlock.TYPE) == ChestType.LEFT
                    && other.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING)) {
                identity = otherPos;
            }
        }

        BlockEntity inventory = server.getBlockEntity(pos);
        IItemHandler handler = inventory == null ? null
                : inventory.getCapability(ForgeCapabilities.ITEM_HANDLER, inventorySide()).orElse(null);
        return handler == null ? null : new InventoryAccess(handler, identity);
    }

    record InventoryAccess(IItemHandler handler, BlockPos identity) {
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

        InventoryAccess source = attachedInventory();
        if (buffer.isEmpty() && (source == null || source.handler().getSlots() == 0)) {
            return;
        }

        int start = nextReceiver % receivers.size();
        BlockPos sourcePos = inventoryPos();
        for (int offset = 0; offset < receivers.size(); offset++) {
            int index = (start + offset) % receivers.size();
            EndpointEntity receiver = receivers.get(index);
            if (!(receiver.level instanceof ServerLevel destination)
                    || receiver.isRemoved() || !network.equals(receiver.network)
                    || !destination.shouldTickBlocksAt(receiver.worldPosition)
                    || (server == destination && sourcePos.equals(receiver.inventoryPos()))) {
                continue;
            }
            InventoryAccess target = receiver.attachedInventory();
            if (target == null || (source != null && (source.handler() == target.handler()
                    || (server == destination && source.identity().equals(target.identity()))))) {
                continue;
            }
            if (transferTo(source == null ? null : source.handler(), target.handler()) > 0) {
                nextReceiver = (index + 1) % receivers.size();
                return;
            }
        }
    }

    int transferTo(IItemHandler source, IItemHandler target) {
        int moved = 0;
        int batches = 0;
        if (!buffer.isEmpty()) {
            moved = deliverBuffer(target);
            if (!buffer.isEmpty()) {
                return moved;
            }
            batches++;
        }

        if (source == null) {
            return moved;
        }
        int slots = source.getSlots();
        int start = slots == 0 ? 0 : nextSlot % slots;
        for (int offset = 0; offset < slots && moved < TRANSFER_LIMIT && batches < MAX_BATCHES; offset++) {
            int slot = (start + offset) % slots;
            ItemStack candidate = source.extractItem(slot, TRANSFER_LIMIT - moved, true);
            if (candidate.isEmpty()) {
                continue;
            }
            int accepted = candidate.getCount() - ItemHandlerHelper.insertItem(target, candidate, true).getCount();
            if (accepted <= 0) {
                continue;
            }
            buffer = source.extractItem(slot, accepted, false);
            if (buffer.isEmpty()) {
                continue;
            }
            nextSlot = (slot + 1) % slots;
            setChanged();
            moved += deliverBuffer(target);
            batches++;
            if (!buffer.isEmpty()) {
                break;
            }
        }
        return moved;
    }

    private int deliverBuffer(IItemHandler target) {
        int before = buffer.getCount();
        buffer = ItemHandlerHelper.insertItem(target, buffer, false);
        int moved = before - buffer.getCount();
        if (moved > 0) {
            setChanged();
        }
        return moved;
    }
}

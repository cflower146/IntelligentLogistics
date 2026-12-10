package dev.fluxlogic;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(FluxLogic.ID)
public final class FluxLogic {
    public static final String ID = "fluxlogic";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    static final RegistryObject<Block> SENDER = BLOCKS.register("sender",
            () -> new EndpointBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK), true));
    static final RegistryObject<Block> RECEIVER = BLOCKS.register("receiver",
            () -> new EndpointBlock(BlockBehaviour.Properties.copy(Blocks.IRON_BLOCK), false));
    private static final RegistryObject<Item> SENDER_ITEM = ITEMS.register("sender",
            () -> new BlockItem(SENDER.get(), new Item.Properties()));
    private static final RegistryObject<Item> RECEIVER_ITEM = ITEMS.register("receiver",
            () -> new BlockItem(RECEIVER.get(), new Item.Properties()));
    private static final RegistryObject<Item> LINKER = ITEMS.register("linker",
            () -> new LinkerItem(new Item.Properties().stacksTo(1)));
    static final RegistryObject<BlockEntityType<EndpointEntity>> ENDPOINT = ENTITIES.register("endpoint",
            () -> BlockEntityType.Builder.of(EndpointEntity::new, SENDER.get(), RECEIVER.get()).build(null));

    static {
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.fluxlogic.main"))
                .icon(() -> SENDER_ITEM.get().getDefaultInstance())
                .displayItems((parameters, output) -> {
                    output.accept(SENDER_ITEM.get());
                    output.accept(RECEIVER_ITEM.get());
                    output.accept(LINKER.get());
                })
                .build());
    }

    public FluxLogic() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        TABS.register(bus);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) ->
                ReceiverIndex.clear(event.getServer()));
    }
}

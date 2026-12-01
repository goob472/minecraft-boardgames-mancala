package com.goob472.mancala;

import com.goob472.mancala.block.MancalaBoardBlock;
import com.goob472.mancala.block.SpruceChairBlock;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.entity.SeatEntity;
import com.goob472.mancala.net.ModNetwork;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

@Mod(MancalaMod.MODID)
public class MancalaMod {
    public static final String MODID = "mancala";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    // One board and one chair block per vanilla wood. ~5 seconds to break by hand (hardness * 1.5 s); no tool is faster.
    public static final java.util.Map<Wood, DeferredBlock<SpruceChairBlock>> CHAIRS = new java.util.EnumMap<>(Wood.class);
    public static final java.util.Map<Wood, DeferredBlock<MancalaBoardBlock>> BOARDS = new java.util.EnumMap<>(Wood.class);
    public static final java.util.Map<Wood, DeferredItem<BlockItem>> BOARD_ITEMS = new java.util.EnumMap<>(Wood.class);

    private static BlockBehaviour.Properties woodProps(Wood w) {
        BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(w.color).strength(3.34f, 3.0f)
                .sound(w.sound).noOcclusion().pushReaction(PushReaction.BLOCK);
        return w == Wood.CRIMSON || w == Wood.WARPED ? p : p.ignitedByLava();
    }

    static {
        for (Wood w : Wood.values()) {
            DeferredBlock<SpruceChairBlock> chair = BLOCKS.register(w.chairId(), () -> new SpruceChairBlock(woodProps(w).noLootTable()));
            DeferredBlock<MancalaBoardBlock> board = BLOCKS.register(w.boardId(), () -> new MancalaBoardBlock(woodProps(w), w, chair));
            CHAIRS.put(w, chair);
            BOARDS.put(w, board);
            BOARD_ITEMS.put(w, ITEMS.register(w.boardId(), () -> new BlockItem(board.get(), new Item.Properties().stacksTo(16))));
        }
    }

    public static final DeferredBlock<MancalaBoardBlock> MANCALA_BOARD = BOARDS.get(Wood.SPRUCE);
    public static final DeferredItem<BlockItem> MANCALA_BOARD_ITEM = BOARD_ITEMS.get(Wood.SPRUCE);

    public static final DeferredBlock<com.goob472.mancala.block.ChairSideBlock> CHAIR_SIDE = BLOCKS.register("chair_side",
            () -> new com.goob472.mancala.block.ChairSideBlock(BlockBehaviour.Properties.of().mapColor(MapColor.PODZOL)
                    .strength(3.34f, 3.0f).sound(SoundType.WOOD).noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MancalaBoardBlockEntity>> BOARD_BE =
            BLOCK_ENTITIES.register("mancala_board", () -> BlockEntityType.Builder.of(MancalaBoardBlockEntity::new,
                    BOARDS.values().stream().map(DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));

    public static final DeferredHolder<EntityType<?>, EntityType<SeatEntity>> SEAT = ENTITIES.register("seat",
            () -> EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC).sized(0.01f, 0.01f)
                    .noSummon().clientTrackingRange(10).updateInterval(20).build("seat"));

    public static final DeferredRegister<net.minecraft.world.item.CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    /** "Board Games" creative tab, shown with the Mancala Board as its icon. */
    public static final DeferredHolder<net.minecraft.world.item.CreativeModeTab, net.minecraft.world.item.CreativeModeTab> BOARD_GAMES_TAB =
            TABS.register("board_games", () -> net.minecraft.world.item.CreativeModeTab.builder()
                    .title(net.minecraft.network.chat.Component.translatable("itemGroup.mancala.board_games"))
                    .icon(() -> new net.minecraft.world.item.ItemStack(MANCALA_BOARD_ITEM.get()))
                    .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
                    .displayItems((params, out) -> BOARD_ITEMS.values().forEach(i -> out.accept(i.get())))
                    .build());

    public MancalaMod(IEventBus modBus, ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER, MancalaConfig.SPEC);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ENTITIES.register(modBus);
        TABS.register(modBus);
        modBus.addListener(ModNetwork::register);
        NeoForge.EVENT_BUS.register(ServerEvents.class);
    }
}

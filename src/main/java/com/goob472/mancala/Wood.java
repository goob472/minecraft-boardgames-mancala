package com.goob472.mancala;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;

/** The vanilla wood types a Mancala Board (and its chairs) can be made of. */
public enum Wood {
    OAK(MapColor.WOOD, SoundType.WOOD),
    SPRUCE(MapColor.PODZOL, SoundType.WOOD),
    BIRCH(MapColor.SAND, SoundType.WOOD),
    JUNGLE(MapColor.DIRT, SoundType.WOOD),
    ACACIA(MapColor.COLOR_ORANGE, SoundType.WOOD),
    DARK_OAK(MapColor.COLOR_BROWN, SoundType.WOOD),
    MANGROVE(MapColor.COLOR_RED, SoundType.WOOD),
    CHERRY(MapColor.TERRACOTTA_WHITE, SoundType.CHERRY_WOOD),
    BAMBOO(MapColor.COLOR_YELLOW, SoundType.BAMBOO_WOOD),
    CRIMSON(MapColor.CRIMSON_STEM, SoundType.NETHER_WOOD),
    WARPED(MapColor.WARPED_STEM, SoundType.NETHER_WOOD);

    public final MapColor color;
    public final SoundType sound;

    Wood(MapColor color, SoundType sound) {
        this.color = color;
        this.sound = sound;
    }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    /** Spruce keeps the original 1.0 id so existing boards in worlds stay spruce. */
    public String boardId() { return this == SPRUCE ? "mancala_board" : id() + "_mancala_board"; }

    public String chairId() { return id() + "_chair"; }

    /** Vanilla log texture name: stems for nether woods, the bamboo block for bamboo. */
    public String logName() {
        return switch (this) {
            case BAMBOO -> "bamboo_block";
            case CRIMSON -> "crimson_stem";
            case WARPED -> "warped_stem";
            default -> id() + "_log";
        };
    }
}

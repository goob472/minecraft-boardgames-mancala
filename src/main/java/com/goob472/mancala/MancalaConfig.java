package com.goob472.mancala;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server settings (saved per world in serverconfig/mancala-server.toml, editable from the Mods menu in single player).
 * Only read on the server; values the client needs travel with the board's sync data.
 */
public final class MancalaConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ALLOW_BETS;
    public static final ModConfigSpec.IntValue MAX_BET;
    public static final ModConfigSpec.IntValue SOW_TICKS;
    public static final ModConfigSpec.IntValue CPU_DEPTH;
    public static final ModConfigSpec.IntValue CPU_THINK_TICKS;
    public static final ModConfigSpec.IntValue AWAY_SECONDS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        ALLOW_BETS = b.comment("Allow players to bet emeralds or diamonds before a game.")
                .define("allowBets", true);
        MAX_BET = b.comment("Most emeralds or diamonds each player can bet in one game.")
                .defineInRange("maxBet", 5, 1, 15);
        SOW_TICKS = b.comment("Game ticks between marbles while sowing (20 ticks = 1 second). Lower is faster.")
                .defineInRange("sowTicks", 6, 2, 20);
        CPU_DEPTH = b.comment("How many moves ahead the CPU looks. 1 is easy, 6 is strong.")
                .defineInRange("cpuStrength", 6, 1, 8);
        CPU_THINK_TICKS = b.comment("How long the CPU waits before each move, in ticks.")
                .defineInRange("cpuThinkTicks", 30, 0, 200);
        AWAY_SECONDS = b.comment("Seconds a player can be offline or more than 24 blocks away. Mid-game they then forfeit (the other player wins any bet); before the game starts, bets are returned.")
                .defineInRange("awaySeconds", 30, 10, 600);
        SPEC = b.build();
    }

    private MancalaConfig() {}
}

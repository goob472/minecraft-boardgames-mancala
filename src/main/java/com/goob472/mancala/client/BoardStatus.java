package com.goob472.mancala.client;

import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity.Phase;
import com.goob472.mancala.game.MancalaRules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/** The status text shown in the board screen and the from-the-chair HUD. */
public final class BoardStatus {
    private BoardStatus() {}

    public static MutableComponent name(MancalaBoardBlockEntity be, int side) {
        String n = be.names[side].isEmpty() ? (side == 0 ? "Blue" : "Red") : be.names[side];
        return Component.literal(n).withStyle(side == 0 ? ChatFormatting.AQUA : ChatFormatting.RED);
    }

    public static Component currency(MancalaBoardBlockEntity be, int amount, int currency) {
        return Component.translatable(currency == 1 ? "ui.mancala.diamonds" : "ui.mancala.emeralds", amount);
    }

    public static List<Component> lines(MancalaBoardBlockEntity be) {
        List<Component> out = new ArrayList<>();
        int me = BoardView.mySide(be);
        int other = me < 0 ? -1 : 1 - me;
        switch (be.phase) {
            case WAITING -> {
                if (me >= 0) out.add(Component.translatable("ui.mancala.waiting", other + 1));
                else if (be.hasPlayer(0) || be.hasPlayer(1)) out.add(Component.translatable("ui.mancala.watch_waiting", name(be, be.hasPlayer(0) ? 0 : 1)));
            }
            case BETTING -> {
                int first = be.firstPlayer;
                if (be.proposedBet < 0) {
                    if (me == first) out.add(Component.translatable("ui.mancala.you_first_bet"));
                    else out.add(Component.translatable("ui.mancala.choosing_bet", name(be, first)));
                } else if (me == 1 - first) {
                    out.add(Component.translatable("ui.mancala.bet_offer", name(be, first), currency(be, be.proposedBet, be.currency)));
                } else if (me == first) {
                    out.add(Component.translatable("ui.mancala.bet_waiting", name(be, 1 - first), currency(be, be.proposedBet, be.currency)));
                } else {
                    out.add(Component.translatable("ui.mancala.bet_watch", name(be, first), currency(be, be.proposedBet, be.currency), name(be, 1 - first)));
                }
            }
            case PLAYING -> {
                if (be.turn == me) out.add(Component.translatable("ui.mancala.your_turn").withStyle(ChatFormatting.GREEN));
                else if (be.isCpu() && be.turn == be.cpuSide) out.add(Component.translatable("ui.mancala.cpu_thinking"));
                else out.add(Component.translatable("ui.mancala.turn_of", name(be, be.turn)));
                out.add(score(be));
                if (be.bet > 0) out.add(Component.translatable("ui.mancala.bet_each", currency(be, be.bet, be.currency)).withStyle(ChatFormatting.GRAY));
            }
            case FINISHED -> {
                if (be.winner == 2) out.add(Component.translatable("ui.mancala.draw").withStyle(ChatFormatting.YELLOW));
                else if (be.winner == me) out.add(Component.translatable("ui.mancala.you_win").withStyle(ChatFormatting.GREEN));
                else out.add(Component.translatable("ui.mancala.wins", name(be, be.winner)));
                out.add(score(be));
                if (be.bet > 0 && be.winner == me) out.add(Component.translatable("ui.mancala.won_bet", currency(be, be.bet * 2, be.currency)).withStyle(ChatFormatting.GREEN));
            }
            case CANCELLED -> {
                if (be.eventKey.equals("event.mancala.declined")) out.add(Component.translatable("ui.mancala.declined", name(be, be.eventArg)));
                else out.add(Component.translatable("ui.mancala.cancelled"));
            }
        }
        Component ev = recentEvent(be);
        if (ev != null) out.add(ev);
        return out;
    }

    /**
     * One line for someone just looking at a board they're not at: who's playing, the score and whose turn.
     * Null (nothing shown) while no game is under way.
     */
    public static Component glance(MancalaBoardBlockEntity be) {
        return switch (be.phase) {
            case WAITING -> null;
            case BETTING -> Component.translatable("ui.mancala.glance_betting", name(be, 0), name(be, 1));
            case PLAYING -> Component.empty().append(score(be)).append(Component.literal("   ").append(
                    Component.translatable("ui.mancala.turn_of", name(be, be.turn)).withStyle(ChatFormatting.GRAY)));
            case FINISHED -> be.eventKey.startsWith("event.mancala.forfeit")
                    ? Component.translatable("ui.mancala.wins_forfeit", name(be, be.winner))
                    : Component.empty().append(be.winner == 2 ? Component.translatable("ui.mancala.draw")
                    : Component.translatable("ui.mancala.wins", name(be, be.winner))).append("   ").append(score(be));
            case CANCELLED -> Component.translatable("ui.mancala.cancelled");
        };
    }

    private static Component score(MancalaBoardBlockEntity be) {
        return Component.empty().append(name(be, 0)).append(" " + be.pits[MancalaRules.STORE_0] + "  -  " + be.pits[MancalaRules.STORE_1] + " ").append(name(be, 1));
    }

    /** Big top-centre popup for captures and extra turns; fades out after two seconds. */
    public static void drawPopup(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.gui.Font font, MancalaBoardBlockEntity be, int width, int y) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long age = mc.level.getGameTime() - be.eventTime;
        if (age < 0 || age > 45) return;
        int side = be.eventArg & 1, amount = be.eventArg >> 1;
        Component text = switch (be.eventKey) {
            case "event.mancala.extra_turn" -> Component.translatable("event.mancala.extra_turn", name(be, side));
            case "event.mancala.capture" -> Component.translatable("event.mancala.capture", name(be, side), amount);
            default -> null;
        };
        if (text == null) return;
        int alpha = age < 35 ? 255 : (int) (255 * (45 - age) / 10f);
        if (alpha <= 8) return;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(width / 2f, y, 0);
        pose.scale(2f, 2f, 1f);
        int w = font.width(text);
        g.fill(-w / 2 - 4, -3, w / 2 + 4, 11, (alpha * 0x90 / 255) << 24);
        g.drawString(font, text, -w / 2, 0, (alpha << 24) | 0xFFD84A, true);
        pose.popPose();
    }

    private static Component recentEvent(MancalaBoardBlockEntity be) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        // Forfeits stay on the result screen; other events show for 3 seconds.
        boolean sticky = be.phase == Phase.FINISHED && be.eventKey.startsWith("event.mancala.forfeit");
        if (!sticky && mc.level.getGameTime() - be.eventTime > 60) return null;
        return switch (be.eventKey) {
            case "event.mancala.first" -> be.phase == Phase.PLAYING || be.phase == Phase.BETTING
                    ? Component.translatable("event.mancala.first", name(be, be.eventArg)).withStyle(ChatFormatting.YELLOW) : null;
            case "event.mancala.forfeit" -> Component.translatable("event.mancala.forfeit", name(be, be.eventArg)).withStyle(ChatFormatting.YELLOW);
            case "event.mancala.forfeit_away" -> Component.translatable("event.mancala.forfeit_away", name(be, be.eventArg), name(be, 1 - be.eventArg)).withStyle(ChatFormatting.YELLOW);
            case "event.mancala.abandoned" -> Component.translatable("event.mancala.abandoned").withStyle(ChatFormatting.YELLOW);
            default -> null;
        };
    }
}

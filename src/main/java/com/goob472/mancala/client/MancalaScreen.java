package com.goob472.mancala.client;

import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity.Phase;
import com.goob472.mancala.game.MancalaRules;
import com.goob472.mancala.net.ModNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** Top-down board view: the world shows through, the mouse picks pits, vanilla buttons drive the game. */
public class MancalaScreen extends Screen {
    private static int betAmount = 1, betCurrency = 0;
    private String layoutKey = "";
    private int betRowY = -1;

    public MancalaScreen() {
        super(Component.translatable("block.mancala.mancala_board"));
    }

    private String key(MancalaBoardBlockEntity be) {
        if (be == null) return "none";
        return be.phase + "|" + BoardView.mySide(be) + "|" + BoardView.spectating + "|" + be.proposedBet + "|" + be.hasPlayer(0) + be.hasPlayer(1) + "|" + be.firstPlayer;
    }

    @Override
    protected void init() {
        MancalaBoardBlockEntity be = BoardView.be();
        layoutKey = key(be);
        betRowY = -1;
        int cx = width / 2;
        int bottom = height - 28;
        boolean watching = BoardView.spectating;
        if (watching) {
            // Watchers aren't in a chair, so there's no look-around view: just a way out.
            addRenderableWidget(Button.builder(Component.translatable("ui.mancala.stop_watching"), b -> BoardView.exit())
                    .bounds(cx - 75, bottom, 150, 20).build());
        } else {
            // Esc (or a controller's back button) switches between this view and looking around from the chair,
            // so the game menu has its own button here.
            addRenderableWidget(Button.builder(Component.translatable("menu.game"),
                    b -> minecraft.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)))
                    .bounds(cx - 154, bottom, 150, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("ui.mancala.leave"), b -> {
                ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_LEAVE, 0);
                BoardView.exit();
            }).bounds(cx + 4, bottom, 150, 20).build());
        }
        if (be == null) return;
        int me = BoardView.mySide(be);
        int y = 8 + 12 * 4;
        switch (be.phase) {
            case WAITING -> {
                if (me >= 0 && !be.hasPlayer(1 - me)) {
                    addRenderableWidget(Button.builder(Component.translatable("ui.mancala.play_cpu"),
                            b -> ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_PLAY_CPU, 0)).bounds(cx - 75, y, 150, 20).build());
                }
            }
            case BETTING -> {
                if (me == be.firstPlayer && be.proposedBet < 0) {
                    betRowY = y;
                    addRenderableWidget(Button.builder(Component.literal("-"), b -> betAmount = Math.max(0, betAmount - 1))
                            .bounds(cx - 60, y, 20, 20).build());
                    addRenderableWidget(Button.builder(Component.literal("+"), b -> betAmount = Math.min(be.betCap, betAmount + 1))
                            .bounds(cx + 40, y, 20, 20).build());
                    addRenderableWidget(Button.builder(currencyLabel(), b -> {
                        betCurrency = 1 - betCurrency;
                        b.setMessage(currencyLabel());
                    }).bounds(cx - 154, y + 24, 150, 20).build());
                    addRenderableWidget(Button.builder(Component.translatable("ui.mancala.place_bet"),
                            b -> ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_PROPOSE, clampedBet(be) | (betCurrency << 4)))
                            .bounds(cx + 4, y + 24, 150, 20).build());
                } else if (me == 1 - be.firstPlayer && be.proposedBet > 0) {
                    addRenderableWidget(Button.builder(Component.translatable("ui.mancala.accept"),
                            b -> ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_ACCEPT, 0)).bounds(cx - 154, y, 150, 20).build());
                    addRenderableWidget(Button.builder(Component.translatable("ui.mancala.decline"),
                            b -> ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_DECLINE, 0)).bounds(cx + 4, y, 150, 20).build());
                }
            }
            case FINISHED, CANCELLED -> {
                if (me >= 0) addRenderableWidget(Button.builder(Component.translatable("ui.mancala.new_game"),
                        b -> ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_NEW_GAME, 0)).bounds(cx - 75, y, 150, 20).build());
            }
            default -> {}
        }
    }

    private static Component currencyLabel() {
        return Component.translatable(betCurrency == 1 ? "ui.mancala.bet_diamonds" : "ui.mancala.bet_emeralds");
    }

    private static int clampedBet(MancalaBoardBlockEntity be) {
        return Math.max(0, Math.min(betAmount, be.maxBet(betCurrency)));
    }

    @Override
    public void tick() {
        if (!key(BoardView.be()).equals(layoutKey)) rebuildWidgets();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Keep the board visible: no blur, no dimming.
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        MancalaBoardBlockEntity be = BoardView.be();
        boolean overWidget = children().stream().anyMatch(c -> c.isMouseOver(mouseX, mouseY));
        BoardView.hovered = overWidget || be == null || be.phase != Phase.PLAYING ? -1 : BoardView.pick(mouseX, mouseY, width, height);
        if (be != null) {
            List<Component> lines = BoardStatus.lines(be);
            int w = 0;
            for (Component c : lines) w = Math.max(w, font.width(c));
            int top = 6;
            g.fill(width / 2 - w / 2 - 6, top - 3, width / 2 + w / 2 + 6, top + lines.size() * 12 + 1, 0x90000000);
            for (int i = 0; i < lines.size(); i++) g.drawCenteredString(font, lines.get(i), width / 2, top + i * 12, 0xFFFFFF);
            if (betRowY >= 0) {
                int max = be.maxBet(betCurrency);
                int shown = clampedBet(be);
                g.fill(width / 2 - 38, betRowY, width / 2 + 38, betRowY + 20, 0x90000000);
                g.renderItem(new ItemStack(betCurrency == 1 ? Items.DIAMOND : Items.EMERALD), width / 2 - 30, betRowY + 2);
                g.drawString(font, "x " + shown, width / 2 - 8, betRowY + 6, 0xFFFFFF);
                g.drawCenteredString(font, Component.translatable("ui.mancala.max_bet", max), width / 2, betRowY + 48, 0xA0A0A0);
            }
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (be != null) BoardStatus.drawPopup(g, font, be, width, 8 + 12 * 4 + 6);
        boolean watching = be != null && BoardView.mySide(be) < 0;
        if (watching) g.drawCenteredString(font, Component.translatable("ui.mancala.watch_hint"), width / 2, height - 40, 0xA0A0A0);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        MancalaBoardBlockEntity be = BoardView.be();
        if (be != null && button == 0 && BoardView.hovered >= 0 && be.phase == Phase.PLAYING) {
            ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_MOVE, BoardView.hovered);
            BoardView.flash(BoardView.hovered);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (MancalaClient.TOGGLE_VIEW.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        // Keys 1-6 play your pits from left to right as you see them.
        MancalaBoardBlockEntity be = BoardView.be();
        int me = BoardView.mySide(be);
        if (be != null && me >= 0 && be.phase == Phase.PLAYING && keyCode >= 49 && keyCode <= 54) {
            int n = keyCode - 49;
            int slot = me == 0 ? n : 7 + n;
            ModNetwork.send(BoardView.board, MancalaBoardBlockEntity.A_MOVE, slot);
            BoardView.flash(slot);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (BoardView.spectating) {          // Esc while watching stops watching
            BoardView.exit();
            return;
        }
        if (BoardView.mode == BoardView.Mode.TOP) {
            BoardView.mode = BoardView.Mode.CHAIR;
            BoardView.faceSeat();   // Look Around starts facing the board
        }
        BoardView.hovered = -1;
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

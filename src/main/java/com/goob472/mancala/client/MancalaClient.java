package com.goob472.mancala.client;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.util.List;

@Mod(value = MancalaMod.MODID, dist = Dist.CLIENT)
public class MancalaClient {
    public static final KeyMapping TOGGLE_VIEW = new KeyMapping("key.mancala.toggle_view", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.mancala");

    public MancalaClient(IEventBus modBus, net.neoforged.fml.ModContainer container) {
        // Settings screen from the Mods menu (server settings are editable here in single player).
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class, net.neoforged.neoforge.client.gui.ConfigurationScreen::new);
        modBus.addListener(MancalaClient::registerRenderers);
        modBus.addListener(MancalaClient::registerKeys);
        modBus.addListener(MancalaClient::registerLayers);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(SeatedVillager::hookEntityModelFeatures));
        NeoForge.EVENT_BUS.addListener(MancalaClient::onTick);
        NeoForge.EVENT_BUS.addListener(MancalaClient::onRenderLevel);
        NeoForge.EVENT_BUS.addListener(MancalaClient::onRenderHand);
        NeoForge.EVENT_BUS.addListener(MancalaClient::onRenderLayer);
        NeoForge.EVENT_BUS.addListener(MancalaClient::onScreenOpening);
        // last in line and only if nobody cancelled, so the matching Post (which undoes the shift) always follows
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, (RenderLivingEvent.Pre<?, ?> e) -> SeatedVillager.pre(e));
        NeoForge.EVENT_BUS.addListener((RenderLivingEvent.Post<?, ?> e) -> SeatedVillager.post(e));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderHighlightEvent.Block e) -> {
            if (BoardView.mode == BoardView.Mode.TOP) e.setCanceled(true);
        });
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(MancalaMod.BOARD_BE.get(), BoardRenderer::new);
        e.registerEntityRenderer(MancalaMod.SEAT.get(), NoopRenderer::new);
    }

    private static void registerKeys(RegisterKeyMappingsEvent e) {
        e.register(TOGGLE_VIEW);
    }

    private static void registerLayers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.CROSSHAIR, ResourceLocation.fromNamespaceAndPath(MancalaMod.MODID, "board_hud"),
                (g, delta) -> renderHud(g));
    }

    private static void onTick(ClientTickEvent.Post e) {
        BoardView.tick();
        while (TOGGLE_VIEW.consumeClick()) {
            if (BoardView.mode == BoardView.Mode.CHAIR && BoardView.board != null) BoardView.toTop();
        }
    }

    private static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && BoardView.mode == BoardView.Mode.TOP) {
            BoardView.captureMatrices(e.getProjectionMatrix(), e.getModelViewMatrix(), e.getCamera().getPosition());
        }
    }

    /**
     * Looking around from the chair, Esc (or a controller's back button, which opens the same game menu) goes back
     * to the top-down view instead. The game menu is a button there. Losing window focus still pauses as usual.
     */
    private static void onScreenOpening(net.neoforged.neoforge.client.event.ScreenEvent.Opening e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getNewScreen() instanceof net.minecraft.client.gui.screens.PauseScreen && e.getCurrentScreen() == null
                && BoardView.mode == BoardView.Mode.CHAIR && BoardView.board != null && mc.isWindowActive()
                && mc.player != null && mc.player.getVehicle() instanceof com.goob472.mancala.entity.SeatEntity) {
            BoardView.markTop();
            e.setNewScreen(new MancalaScreen());
        }
    }

    private static void onRenderHand(RenderHandEvent e) {
        // No first-person hand or held item while seated at a board, in either view.
        Minecraft mc = Minecraft.getInstance();
        if (BoardView.mode != BoardView.Mode.NONE || (mc.player != null && mc.player.getVehicle() instanceof com.goob472.mancala.entity.SeatEntity)) {
            e.setCanceled(true);
        }
    }

    /** HUD parts hidden while seated at (or viewing) a board: the hotbar and everything around it. */
    private static final java.util.Set<ResourceLocation> HIDDEN_AT_BOARD = java.util.Set.of(
            VanillaGuiLayers.HOTBAR, VanillaGuiLayers.SELECTED_ITEM_NAME, VanillaGuiLayers.PLAYER_HEALTH,
            VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.AIR_LEVEL,
            VanillaGuiLayers.VEHICLE_HEALTH, VanillaGuiLayers.JUMP_METER, VanillaGuiLayers.EXPERIENCE_BAR,
            VanillaGuiLayers.EXPERIENCE_LEVEL);

    private static void onRenderLayer(RenderGuiLayerEvent.Pre e) {
        if (BoardView.mode == BoardView.Mode.NONE) return;
        if (HIDDEN_AT_BOARD.contains(e.getName()) || isModdedStatusLayer(e.getName())) e.setCanceled(true);
        if (BoardView.mode == BoardView.Mode.TOP && e.getName().equals(VanillaGuiLayers.CROSSHAIR)) e.setCanceled(true);
    }

    /**
     * Other mods' additions to the status bars, e.g. AppleSkin's saturation, exhaustion and restore previews
     * (appleskin:saturation_level, exhaustion_level, hunger_restored, health_restored).
     */
    private static boolean isModdedStatusLayer(ResourceLocation id) {
        String ns = id.getNamespace();
        if (ns.equals("minecraft") || ns.equals(MancalaMod.MODID)) return false;
        if (ns.equals("appleskin")) return true;
        String p = id.getPath();
        return p.contains("hotbar") || p.contains("health") || p.contains("hunger") || p.contains("food")
                || p.contains("saturation") || p.contains("exhaustion") || p.contains("armor") || p.contains("air_level");
    }

    /** Anyone looking at a board from up to 6 blocks away sees who's playing, the score and whose turn it is. */
    private static void renderGlance(GuiGraphics g, Minecraft mc) {
        if (mc.options.hideGui || mc.screen != null || mc.level == null || mc.player == null) return;
        if (!(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return;
        var state = mc.level.getBlockState(hit.getBlockPos());
        if (!(state.getBlock() instanceof com.goob472.mancala.block.MancalaBoardBlock)) return;
        var main = com.goob472.mancala.block.MancalaBoardBlock.mainPos(hit.getBlockPos(), state);
        if (!(mc.level.getBlockEntity(main) instanceof MancalaBoardBlockEntity be)) return;
        if (mc.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(main)) > 36) return;
        Component line = BoardStatus.glance(be);
        if (line == null) return;   // no game at this board: nothing to show
        int w = mc.font.width(line);
        g.fill(g.guiWidth() / 2 - w / 2 - 4, 4, g.guiWidth() / 2 + w / 2 + 4, 17, 0x90000000);
        g.drawCenteredString(mc.font, line, g.guiWidth() / 2, 7, 0xFFFFFF);
        if (be.phase != MancalaBoardBlockEntity.Phase.WAITING && BoardView.mySide(be) < 0) {
            g.drawCenteredString(mc.font, Component.translatable("ui.mancala.glance_hint"), g.guiWidth() / 2, 20, 0xA0A0A0);
        }
    }

    /** From-the-chair HUD: status at the top, hint to go back to the top-down view. */
    private static void renderHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (BoardView.mode == BoardView.Mode.NONE) { renderGlance(g, mc); return; }
        if (BoardView.mode != BoardView.Mode.CHAIR || mc.options.hideGui || mc.screen != null) return;
        MancalaBoardBlockEntity be = BoardView.be();
        if (be == null) return;
        List<Component> lines = BoardStatus.lines(be);
        int w = g.guiWidth();
        int top = 6;
        for (int i = 0; i < lines.size(); i++) g.drawCenteredString(mc.font, lines.get(i), w / 2, top + i * 12, 0xFFFFFF);
        g.drawCenteredString(mc.font, Component.translatable("ui.mancala.chair_hint", TOGGLE_VIEW.getTranslatedKeyMessage()),
                w / 2, top + lines.size() * 12 + 2, 0xA0A0A0);
        BoardStatus.drawPopup(g, mc.font, be, w, top + lines.size() * 12 + 18);
    }
}

package com.goob472.mancala.client;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.block.MancalaBoardBlock;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity.Phase;
import com.goob472.mancala.game.BoardGeometry;
import com.goob472.mancala.game.MancalaRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Draws the live game on the board: one marble model per marble, pit counts, bet icons and the hovered pit. */
public class BoardRenderer implements BlockEntityRenderer<MancalaBoardBlockEntity> {
    private static final ResourceLocation MARBLE_TEX = ResourceLocation.fromNamespaceAndPath(MancalaMod.MODID, "textures/entity/marble.png");
    private static final int[] COLORS = {0x6CCF3C, 0xD24FD0, 0x5FB6E8, 0xF2D13A, 0xF08A2C, 0xF28AB0, 0x34B5B0, 0x9A54D6};
    private static final float S = BoardGeometry.MARBLE;
    private static final List<float[]> PIT_SPOTS = buildSpots(2.75f, 4f, 3, 5, 2, 4, 0.25f, 0.125f, 0.625f, 0.5f);
    private static final List<float[]> STORE_SPOTS = buildSpots(3.25f, 9f, 4, 12, 3, 11, 0.125f, 0f, 0.5f, 0.375f);

    private final Font font;

    public BoardRenderer(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
    }

    /**
     * Marble spots inside a hollow, in fill order: even layers are a full grid without its four corners,
     * odd layers sit in the gaps of the layer below. Each layer fills from the centre outward.
     * Every spot lies inside the hollow's footprint, so a marble never spills out of its pit.
     */
    private static List<float[]> buildSpots(float w, float d, int ec, int er, int oc, int or, float ex, float ez, float ox, float oz) {
        List<float[]> out = new ArrayList<>();
        for (int layer = 0; out.size() < 48; layer++) {
            List<float[]> l = new ArrayList<>();
            boolean even = layer % 2 == 0;
            int cols = even ? ec : oc, rows = even ? er : or;
            for (int c = 0; c < cols; c++) for (int r = 0; r < rows; r++) {
                boolean corner = even && (c == 0 || c == cols - 1) && (r == 0 || r == rows - 1);
                if (corner) continue;
                l.add(new float[]{(even ? ex : ox) + c * S, layer * S, (even ? ez : oz) + r * S});
            }
            float cx = w / 2 - S / 2, cz = d / 2 - S / 2;
            l.sort(Comparator.comparingDouble(p -> (p[0] - cx) * (p[0] - cx) + (p[2] - cz) * (p[2] - cz) + p[0] * 0.001));
            out.addAll(l);
        }
        return out;
    }

    @Override
    public void render(MancalaBoardBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getBlockState().getValue(MancalaBoardBlock.PART) != MancalaBoardBlock.Part.MAIN) return;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180f - be.facing().toYRot()));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);

        VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(MARBLE_TEX));
        for (int slot = 0; slot < MancalaRules.SLOTS; slot++) {
            drawPile(pose, vc, slot, be.pits[slot], BoardGeometry.FLOOR_Y, light, slot * 31);
        }
        if (be.cursor >= 0 && be.hand > 0) {
            float bob = (float) Math.sin((Minecraft.getInstance().level.getGameTime() + partialTick) * 0.3) * 0.15f;
            drawPile(pose, vc, be.cursor, be.hand, BoardGeometry.TOP_Y + 1.2f + bob, light, 977);
        }

        int viewSide = BoardView.viewSide(be);
        for (int slot = 0; slot < MancalaRules.SLOTS && be.phase == Phase.PLAYING; slot++) {
            if (MancalaRules.isStore(slot)) continue;
            float[] p = BoardGeometry.labelPos(slot);
            drawLabel(pose, buffers, String.valueOf(be.pits[slot]), p[0], p[1], viewSide, light);
        }

        if (be.phase == Phase.PLAYING && be.bet > 0) {
            ItemStack icon = new ItemStack(be.currencyItem());
            for (int side = 0; side < 2; side++) {
                for (int i = 0; i < be.bet; i++) {
                    float x = side == 0 ? 1.3f + i * 0.85f : 30.7f - i * 0.85f;
                    float z = side == 0 ? 14.6f : 1.4f;
                    drawIcon(be, pose, buffers, icon, x, z, side, light, overlay);
                }
            }
        }

        if (be.getBlockPos().equals(BoardView.board) && BoardView.hovered >= 0) {
            int s = BoardView.hovered;
            boolean legal = be.phase == Phase.PLAYING && !be.animating() && be.turn == BoardView.mySide(be) && MancalaRules.isLegal(be.pits, be.turn, s);
            drawOutline(pose, buffers, BoardGeometry.slotRect(s), legal ? 0x55FF55 : 0xFFFFFF);
        }
        pose.popPose();
    }

    private static void drawPile(PoseStack pose, VertexConsumer vc, int slot, int count, float baseY, int light, int seed) {
        if (count <= 0) return;
        float[] r = BoardGeometry.slotRect(slot);
        List<float[]> spots = MancalaRules.isStore(slot) ? STORE_SPOTS : PIT_SPOTS;
        // A pit can hold at most 48 marbles (all of them); spots always cover that, so the model count matches the number.
        for (int i = 0; i < count && i < spots.size(); i++) {
            float[] sp = spots.get(i);
            int color = COLORS[Math.floorMod(seed * 7 + i * 5 + (i * i) % 3, COLORS.length)];
            cube(pose, vc, r[0] + sp[0], baseY + sp[1], r[1] + sp[2], S, color, light);
        }
    }

    private static void cube(PoseStack pose, VertexConsumer vc, float x, float y, float z, float s, int rgb, int light) {
        PoseStack.Pose p = pose.last();
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float x2 = x + s, y2 = y + s, z2 = z + s;
        quad(p, vc, r, g, b, light, 0, 1, 0, x, y2, z, x, y2, z2, x2, y2, z2, x2, y2, z);
        quad(p, vc, r, g, b, light, 0, -1, 0, x, y, z, x2, y, z, x2, y, z2, x, y, z2);
        quad(p, vc, r, g, b, light, 0, 0, -1, x, y, z, x, y2, z, x2, y2, z, x2, y, z);
        quad(p, vc, r, g, b, light, 0, 0, 1, x, y, z2, x2, y, z2, x2, y2, z2, x, y2, z2);
        quad(p, vc, r, g, b, light, -1, 0, 0, x, y, z, x, y, z2, x, y2, z2, x, y2, z);
        quad(p, vc, r, g, b, light, 1, 0, 0, x2, y, z, x2, y2, z, x2, y2, z2, x2, y, z2);
    }

    private static void quad(PoseStack.Pose p, VertexConsumer vc, int r, int g, int b, int light, float nx, float ny, float nz,
                             float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4) {
        vert(p, vc, x1, y1, z1, 0, 0, r, g, b, light, nx, ny, nz);
        vert(p, vc, x2, y2, z2, 0, 1, r, g, b, light, nx, ny, nz);
        vert(p, vc, x3, y3, z3, 1, 1, r, g, b, light, nx, ny, nz);
        vert(p, vc, x4, y4, z4, 1, 0, r, g, b, light, nx, ny, nz);
    }

    private static void vert(PoseStack.Pose p, VertexConsumer vc, float x, float y, float z, float u, float v, int r, int g, int b, int light, float nx, float ny, float nz) {
        vc.addVertex(p, x, y, z).setColor(r, g, b, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
    }

    private void drawLabel(PoseStack pose, MultiBufferSource buffers, String text, float x, float z, int viewSide, int light) {
        pose.pushPose();
        pose.translate(x, BoardGeometry.CLOTH_Y + 0.03f, z);
        if (viewSide == 1) pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.mulPose(Axis.XP.rotationDegrees(90));
        float s = 0.25f;
        pose.scale(s, s, s);
        float w = font.width(text);
        font.drawInBatch8xOutline(Component.literal(text).getVisualOrderText(), -w / 2f, -3.5f, 0xFFFFFF, 0x2A1A10,
                pose.last().pose(), buffers, light);
        pose.popPose();
    }

    private static void drawIcon(MancalaBoardBlockEntity be, PoseStack pose, MultiBufferSource buffers, ItemStack icon, float x, float z, int side, int light, int overlay) {
        pose.pushPose();
        pose.translate(x, BoardGeometry.CLOTH_Y + 0.05f, z);
        if (side == 1) pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.scale(1.7f, 1.7f, 0.4f);
        Minecraft.getInstance().getItemRenderer().renderStatic(icon, ItemDisplayContext.FIXED, light, overlay, pose, buffers, be.getLevel(), 0);
        pose.popPose();
    }

    private static void drawOutline(PoseStack pose, MultiBufferSource buffers, float[] r, int rgb) {
        VertexConsumer vc = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose p = pose.last();
        float y = BoardGeometry.TOP_Y + 0.05f, x1 = r[0] - 0.1f, z1 = r[1] - 0.1f, x2 = r[0] + r[2] + 0.1f, z2 = r[1] + r[3] + 0.1f;
        line(p, vc, x1, y, z1, x2, y, z1, rgb);
        line(p, vc, x2, y, z1, x2, y, z2, rgb);
        line(p, vc, x2, y, z2, x1, y, z2, rgb);
        line(p, vc, x1, y, z2, x1, y, z1, rgb);
    }

    private static void line(PoseStack.Pose p, VertexConsumer vc, float x1, float y1, float z1, float x2, float y2, float z2, int rgb) {
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1, len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        vc.addVertex(p, x1, y1, z1).setColor(r, g, b, 255).setNormal(p, dx / len, dy / len, dz / len);
        vc.addVertex(p, x2, y2, z2).setColor(r, g, b, 255).setNormal(p, dx / len, dy / len, dz / len);
    }

    @Override
    public AABB getRenderBoundingBox(MancalaBoardBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2.0);
    }

    @Override
    public int getViewDistance() { return 48; }
}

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
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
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

        drawRoundedCorners(be, pose, buffers, light);

        VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(MARBLE_TEX));
        float now = be.getLevel().getGameTime() + partialTick;
        Anim a = anims.computeIfAbsent(be.getBlockPos(), k -> new Anim());
        if (be.cursor != a.cursor) {
            a.prev = a.cursor;
            a.cursor = be.cursor;
            a.start = now;
        }
        float t = Math.min(1f, Math.max(0f, (now - a.start) / Math.max(1, be.sowTicks)));
        boolean sowing = be.cursor >= 0;
        boolean stepping = sowing && a.prev >= 0;   // a marble was just dropped into be.cursor
        boolean dropping = stepping && t >= 0.5f;

        for (int slot = 0; slot < MancalaRules.SLOTS; slot++) {
            int shown = be.pits[slot];
            if (stepping && slot == be.cursor) shown--;   // the newest marble is still in the air
            drawPile(be, pose, vc, slot, shown, BoardGeometry.FLOOR_Y, light);
        }
        if (sowing) {
            float[] to = center(be.cursor);
            if (!stepping) {
                // picking the marbles up: the handful rises out of the pit
                float y = BoardGeometry.FLOOR_Y + (HAND_Y - BoardGeometry.FLOOR_Y) * ease(t);
                drawHand(be, pose, vc, to[0], y, to[1], false, light);
            } else if (!dropping) {
                // carrying the handful (including the marble about to drop) along an arc to the next slot
                float u = ease(t / 0.5f);
                float[] from = center(a.prev);
                float x = from[0] + (to[0] - from[0]) * u, z = from[1] + (to[1] - from[1]) * u;
                float y = HAND_Y + (float) Math.sin(Math.PI * u) * 0.8f;
                drawHand(be, pose, vc, x, y, z, true, light);
            } else {
                float u = (t - 0.5f) / 0.5f;
                if (be.hand > 0) drawHand(be, pose, vc, to[0], HAND_Y, to[1], false, light);
                // one marble falls from the hand into its spot in the slot
                int idx = be.pits[be.cursor] - 1;
                List<float[]> spots = MancalaRules.isStore(be.cursor) ? STORE_SPOTS : PIT_SPOTS;
                if (idx >= 0 && idx < spots.size()) {
                    float[] r = BoardGeometry.slotRect(be.cursor), sp = spots.get(idx);
                    float tx = r[0] + sp[0], tz = r[1] + sp[2], ty = BoardGeometry.FLOOR_Y + sp[1];
                    float sx = to[0] - S / 2, sz = to[1] - S / 2;
                    float fall = u * u;
                    int color = COLORS[be.marbleColor(be.cursor, idx) % COLORS.length];
                    cube(pose, vc, sx + (tx - sx) * u, HAND_Y + (ty - HAND_Y) * fall, sz + (tz - sz) * u, S, color, light);
                }
            }
        }

        int viewSide = BoardView.viewSide(be);
        for (int slot = 0; slot < MancalaRules.SLOTS && be.phase == Phase.PLAYING; slot++) {
            if (MancalaRules.isStore(slot) || be.pits[slot] == 0) continue;   // empty pits show no number
            float[] p = BoardGeometry.labelPos(slot);
            drawLabel(pose, buffers, String.valueOf(be.pits[slot]), p[0], p[1], viewSide, light);   // centred on the pit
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

        if (be.getBlockPos().equals(BoardView.board) && be.phase == Phase.PLAYING) {
            // One white outline, traced around the pit's rounded rim: the pit just played (briefly), else the hovered pit.
            int slot = BoardView.flashSlot >= 0 && now - BoardView.flashTime < 12 ? BoardView.flashSlot : BoardView.hovered;
            if (slot >= 0) drawOutline(pose, buffers, slot, 0xFFFFFF);
        }
        pose.popPose();
    }

    private static final int ARC_SEGMENTS = 8;

    /**
     * The block model cuts each pit as a plain rectangle; here every corner gets a smooth rounded fillet (top surface)
     * and a curved inner wall, in the board's own vanilla stripped-log texture, so pits are truly round-cornered.
     */
    private static void drawRoundedCorners(MancalaBoardBlockEntity be, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!(be.getBlockState().getBlock() instanceof MancalaBoardBlock board)) return;
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ResourceLocation.withDefaultNamespace("block/stripped_" + board.wood.logName()));
        VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS));
        PoseStack.Pose p = pose.last();
        float top = BoardGeometry.TOP_Y, floor = BoardGeometry.FLOOR_Y;
        for (int slot = 0; slot < MancalaRules.SLOTS; slot++) {
            float[] r = BoardGeometry.slotRect(slot);
            float rad = MancalaRules.isStore(slot) ? 1.0f : 0.75f;
            float x0 = r[0], z0 = r[1], x1 = r[0] + r[2], z1 = r[1] + r[3];
            // {centre x, centre z, corner x, corner z, start angle}
            float[][] corners = {{x0 + rad, z0 + rad, x0, z0, 180}, {x1 - rad, z0 + rad, x1, z0, 270},
                                 {x1 - rad, z1 - rad, x1, z1, 0}, {x0 + rad, z1 - rad, x0, z1, 90}};
            for (float[] c : corners) {
                float prevX = 0, prevZ = 0;
                for (int i = 0; i <= ARC_SEGMENTS; i++) {
                    double a = Math.toRadians(c[4] + 90.0 * i / ARC_SEGMENTS);
                    float x = c[0] + (float) Math.cos(a) * rad, z = c[1] + (float) Math.sin(a) * rad;
                    if (i > 0) {
                        // top: a thin wedge between the square corner and the arc
                        tri(p, vc, sprite, light, c[2], top, c[3], prevX, top, prevZ, x, top, z, 0, 1, 0);
                        // inner wall: a narrow strip of the curved side, facing the pit's centre
                        float mx = (prevX + x) / 2 - c[0], mz = (prevZ + z) / 2 - c[1];
                        float len = (float) Math.sqrt(mx * mx + mz * mz);
                        wall(p, vc, sprite, light, prevX, prevZ, x, z, floor, top, -mx / len, -mz / len);
                    }
                    prevX = x;
                    prevZ = z;
                }
            }
        }
    }

    /** One triangle, drawn as a quad with a repeated corner, from both sides (the corner wedges are tiny). */
    private static void tri(PoseStack.Pose p, VertexConsumer vc, TextureAtlasSprite s, int light,
                            float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                            float nx, float ny, float nz) {
        float[][] pts = {{ax, az}, {bx, bz}, {cx, cz}};
        // texture follows the board's grain: board x along the texture's v, z along u (as the model's top face)
        for (int side = 0; side < 2; side++) {
            int[] order = side == 0 ? new int[]{0, 1, 2, 2} : new int[]{0, 2, 1, 1};
            for (int o : order) {
                float x = pts[o][0], z = pts[o][1];
                vc.addVertex(p, x, ay, z).setColor(255, 255, 255, 255)
                        .setUv(s.getU(wrap(z)), s.getV(wrap(x))).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(p, nx, ny, nz);
            }
        }
    }

    private static void wall(PoseStack.Pose p, VertexConsumer vc, TextureAtlasSprite s, int light,
                             float xa, float za, float xb, float zb, float y0, float y1, float nx, float nz) {
        float ua = wrap(xa + za), ub = ua + (float) Math.hypot(xb - xa, zb - za) / 16f;
        float v0 = 1f - y1 / 16f, v1 = 1f - y0 / 16f;
        for (int side = 0; side < 2; side++) {
            float[][] q = side == 0
                    ? new float[][]{{xa, y1, za, ua, v0}, {xb, y1, zb, ub, v0}, {xb, y0, zb, ub, v1}, {xa, y0, za, ua, v1}}
                    : new float[][]{{xa, y1, za, ua, v0}, {xa, y0, za, ua, v1}, {xb, y0, zb, ub, v1}, {xb, y1, zb, ub, v0}};
            for (float[] v : q) {
                vc.addVertex(p, v[0], v[1], v[2]).setColor(255, 255, 255, 255)
                        .setUv(s.getU(Math.min(1f, v[3])), s.getV(v[4])).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(p, nx, 0, nz);
            }
        }
    }

    /** Board pixels to a 0..1 texture coordinate, repeating every block like the model's faces. */
    private static float wrap(float px) {
        return (float) (((px % 16f) + 16f) % 16f) / 16f;
    }

    private static final float HAND_Y = BoardGeometry.TOP_Y + 1.0f;   // height the handful is carried at

    /** Client-side memory of the last sowing step per board, used to tween between server updates. */
    private static final class Anim {
        int cursor = -1, prev = -1;
        float start;
    }

    private final java.util.Map<net.minecraft.core.BlockPos, Anim> anims = new java.util.HashMap<>();

    private static float ease(float x) {
        x = Math.min(1f, Math.max(0f, x));
        return x * x * (3 - 2 * x);
    }

    private static float[] center(int slot) {
        float[] r = BoardGeometry.slotRect(slot);
        return new float[]{r[0] + r[2] / 2f, r[1] + r[3] / 2f};
    }

    /**
     * The handful being carried, packed like a pit pile around a centre point, in the marbles' own colors.
     * With {@code withDropped}, the marble that was just dropped into the cursor slot is still shown in the hand
     * (it leaves the hand halfway through the step).
     */
    private static void drawHand(MancalaBoardBlockEntity be, PoseStack pose, VertexConsumer vc, float cx, float y, float cz,
                                 boolean withDropped, int light) {
        java.util.List<Integer> hand = new java.util.ArrayList<>();
        if (withDropped && be.cursor >= 0 && be.pits[be.cursor] > 0) hand.add(be.marbleColor(be.cursor, be.pits[be.cursor] - 1));
        for (int i = 0; i < be.hand; i++) hand.add(i < be.handColors.size() ? (int) be.handColors.get(i) : i % COLORS.length);
        int count = hand.size();
        for (int i = 0; i < count && i < PIT_SPOTS.size(); i++) {
            float[] sp = PIT_SPOTS.get(i);
            int color = COLORS[hand.get(i) % COLORS.length];
            cube(pose, vc, cx - 1.375f + sp[0], y + sp[1], cz - 2f + sp[2], S, color, light);
        }
    }

    private static void drawPile(MancalaBoardBlockEntity be, PoseStack pose, VertexConsumer vc, int slot, int count, float baseY, int light) {
        if (count <= 0) return;
        float[] r = BoardGeometry.slotRect(slot);
        List<float[]> spots = MancalaRules.isStore(slot) ? STORE_SPOTS : PIT_SPOTS;
        // A pit can hold at most 48 marbles (all of them); spots always cover that, so the model count matches the number.
        for (int i = 0; i < count && i < spots.size(); i++) {
            float[] sp = spots.get(i);
            int color = COLORS[be.marbleColor(slot, i) % COLORS.length];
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
        float s = 0.19f;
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

    /** Outline that follows the pit's rounded-rectangle rim (corner radius from the model: 0.75 px pits, 1 px stores). */
    private static void drawOutline(PoseStack pose, MultiBufferSource buffers, int slot, int rgb) {
        // A flat band lying on the board (GL lines are always hairline-thin), from the rim outwards.
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        PoseStack.Pose p = pose.last();
        float[] r = BoardGeometry.slotRect(slot);
        float w = OUTLINE_WIDTH, rad = MancalaRules.isStore(slot) ? 1.0f : 0.75f;
        float x1 = r[0], z1 = r[1], x2 = r[0] + r[2], z2 = r[1] + r[3], y = BoardGeometry.TOP_Y + 0.05f;
        // corner centres, walked clockwise starting at the top-left corner
        float[][] c = {{x1 + rad, z1 + rad, 180}, {x2 - rad, z1 + rad, 270}, {x2 - rad, z2 - rad, 0}, {x1 + rad, z2 - rad, 90}};
        int seg = 6;
        int cr = rgb >> 16 & 255, cg = rgb >> 8 & 255, cb = rgb & 255;
        float pix = Float.NaN, piz = 0, pox = 0, poz = 0, fix = 0, fiz = 0, fox = 0, foz = 0;
        for (float[] k : c) {
            for (int i = 0; i <= seg; i++) {
                double ang = Math.toRadians(k[2] + 90.0 * i / seg);
                float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
                float ix = k[0] + cos * rad, iz = k[1] + sin * rad, ox = k[0] + cos * (rad + w), oz = k[1] + sin * (rad + w);
                if (Float.isNaN(pix)) { fix = ix; fiz = iz; fox = ox; foz = oz; }
                else band(p, vc, pix, piz, pox, poz, ix, iz, ox, oz, y, cr, cg, cb);
                pix = ix; piz = iz; pox = ox; poz = oz;
            }
        }
        band(p, vc, pix, piz, pox, poz, fix, fiz, fox, foz, y, cr, cg, cb);
    }

    /** Outline thickness in board pixels. */
    private static final float OUTLINE_WIDTH = 0.3f;

    private static void band(PoseStack.Pose p, VertexConsumer vc, float ax, float az, float aox, float aoz,
                             float bx, float bz, float box, float boz, float y, int r, int g, int b) {
        vc.addVertex(p, ax, y, az).setColor(r, g, b, 255);
        vc.addVertex(p, aox, y, aoz).setColor(r, g, b, 255);
        vc.addVertex(p, box, y, boz).setColor(r, g, b, 255);
        vc.addVertex(p, bx, y, bz).setColor(r, g, b, 255);
    }

    @Override
    public AABB getRenderBoundingBox(MancalaBoardBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2.0);
    }

    @Override
    public int getViewDistance() { return 48; }
}

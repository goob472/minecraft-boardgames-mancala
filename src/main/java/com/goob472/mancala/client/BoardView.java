package com.goob472.mancala.client;

import com.goob472.mancala.block.MancalaBoardBlock;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.entity.SeatEntity;
import com.goob472.mancala.game.BoardGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Client-side state of the board view: which board, top-down or from the chair, and the hovered pit. */
public final class BoardView {
    public enum Mode { NONE, TOP, CHAIR }

    public static Mode mode = Mode.NONE;
    public static BlockPos board;
    public static int hovered = -1;
    /** Pit the local player just played (click, number key or use key) and when, for the outline flash. */
    public static int flashSlot = -1;
    public static long flashTime;
    private static boolean useWasDown;

    public static void flash(int slot) {
        Minecraft mc = Minecraft.getInstance();
        flashSlot = slot;
        flashTime = mc.level == null ? 0 : mc.level.getGameTime();
    }

    private static final Matrix4f proj = new Matrix4f(), view = new Matrix4f();
    private static Vec3 camPos = Vec3.ZERO;
    private static boolean haveMatrices;
    private static int grace;

    private BoardView() {}

    /** Watching someone else's game: no seat, no moves, just the view and the status. */
    public static boolean spectating;

    public static void enter(BlockPos pos, boolean spectate) {
        board = pos.immutable();
        spectating = spectate;
        grace = 40;
        faceSeatPending = !spectate;
        wasSeated = false;   // so sitting down clears the dismount hint every time
        toTop();
    }

    /** Turn to face the board once the seat is known (sitting down from the side leaves you looking sideways). */
    private static boolean faceSeatPending;

    /** Points the seated player straight ahead at the board, looking down at it a little. */
    public static void faceSeat() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getVehicle() instanceof SeatEntity seat)) return;
        float yaw = seat.getYRot();
        mc.player.setYRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setYHeadRot(yaw);
        mc.player.yHeadRotO = yaw;
        mc.player.setYBodyRot(yaw);
        mc.player.yBodyRotO = yaw;
        mc.player.setXRot(35f);
        mc.player.xRotO = 35f;
    }

    /** Switches to the top-down view without opening its screen (the caller is opening it). */
    public static void markTop() {
        mode = Mode.TOP;
        haveMatrices = false;
        faceSeat();   // every switch of view puts you back facing the board
    }

    public static void toTop() {
        if (board == null) return;
        markTop();
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof MancalaScreen)) mc.setScreen(new MancalaScreen());
    }

    public static void toChair() {
        mode = Mode.CHAIR;
        hovered = -1;
        faceSeat();
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MancalaScreen) mc.setScreen(null);
    }

    public static void exit() {
        mode = Mode.NONE;
        spectating = false;
        board = null;
        hovered = -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MancalaScreen) mc.setScreen(null);
    }

    public static MancalaBoardBlockEntity be() {
        Minecraft mc = Minecraft.getInstance();
        if (board == null || mc.level == null) return null;
        return mc.level.getBlockEntity(board) instanceof MancalaBoardBlockEntity b ? b : null;
    }

    public static int mySide(MancalaBoardBlockEntity be) {
        Minecraft mc = Minecraft.getInstance();
        return be == null || mc.player == null ? -1 : be.sideOf(mc.player.getUUID());
    }

    /** Which side's point of view to use: your own seat, else the side you are standing on. */
    public static int viewSide(MancalaBoardBlockEntity be) {
        int s = mySide(be);
        if (s >= 0) return s;
        Minecraft mc = Minecraft.getInstance();
        if (be == null || mc.player == null) return 0;
        double[] l = BoardGeometry.toLocal(be.getBlockPos(), be.facing(), mc.player.position());
        return l[1] > 8 ? 0 : 1;
    }

    // ------------------------------------------------------------------ camera
    public static Vec3 topCameraPos() {
        if (mode != Mode.TOP) return null;
        MancalaBoardBlockEntity be = be();
        if (be == null) return null;
        Minecraft mc = Minecraft.getInstance();
        double half = Math.toRadians(mc.options.fov().get()) / 2.0;
        double aspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        double h = Math.max(1.15 / (aspect * Math.tan(half)), 0.8 / Math.tan(half));
        Vec3 c = BoardGeometry.toWorld(be.getBlockPos(), be.facing(), 16, BoardGeometry.TOP_Y, 8);
        return c.add(0, h, 0);
    }

    public static float topYaw() {
        MancalaBoardBlockEntity be = be();
        if (be == null) return 0;
        Direction f = be.facing();
        return (viewSide(be) == 0 ? f : f.getOpposite()).toYRot();
    }

    public static void captureMatrices(Matrix4f projection, Matrix4f modelView, Vec3 cameraPos) {
        proj.set(projection);
        view.set(modelView);
        camPos = cameraPos;
        haveMatrices = true;
    }

    /** Pit under the mouse in top-down mode (GUI coordinates), or -1. */
    public static int pick(double mouseX, double mouseY, int guiW, int guiH) {
        MancalaBoardBlockEntity be = be();
        if (be == null || !haveMatrices) return -1;
        float nx = (float) (mouseX / guiW * 2 - 1), ny = (float) (1 - mouseY / guiH * 2);
        Matrix4f inv = new Matrix4f(proj).mul(view).invert();
        Vector3f near = inv.transformProject(new Vector3f(nx, ny, -1));
        Vector3f far = inv.transformProject(new Vector3f(nx, ny, 1));
        Vec3 o = camPos.add(near.x, near.y, near.z);
        Vec3 d = new Vec3(far.x - near.x, far.y - near.y, far.z - near.z);
        double planeY = be.getBlockPos().getY() + BoardGeometry.TOP_Y / 16.0;
        if (Math.abs(d.y) < 1e-6) return -1;
        double t = (planeY - o.y) / d.y;
        if (t < 0) return -1;
        Vec3 hit = o.add(d.scale(t));
        double[] l = BoardGeometry.toLocal(be.getBlockPos(), be.facing(), hit);
        return BoardGeometry.slotAt(l[0], l[1], 0.35);
    }

    // ------------------------------------------------------------------ tick
    private static boolean wasSeated;

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mode == Mode.NONE || mc.player == null) return;
        MancalaBoardBlockEntity be = be();
        if (be == null || !(mc.level.getBlockState(board).getBlock() instanceof MancalaBoardBlock)) { exit(); return; }
        if (mc.player.position().distanceToSqr(Vec3.atCenterOf(board)) > 8 * 8) { exit(); return; }
        if (grace > 0) grace--;
        boolean seated = mc.player.getVehicle() instanceof SeatEntity;
        // Chairs are left with the Leave Game button, not by sneaking: clear vanilla's "Press Shift to Dismount".
        if (seated && !wasSeated) mc.gui.setOverlayMessage(net.minecraft.network.chat.Component.empty(), false);
        wasSeated = seated;
        if (faceSeatPending && seated) {
            faceSeat();
            faceSeatPending = false;
        }
        if (spectating && seated) spectating = false;             // took a seat after watching
        // The board view (and the hidden hotbar) only lasts while you're in a chair or watching from above.
        if (grace == 0 && !seated && !spectating) { exit(); return; }
        if (spectating && mode == Mode.CHAIR) { exit(); return; }
        if (mode == Mode.TOP && !(mc.screen instanceof MancalaScreen)) {
            // back from the pause menu (or the screen closed some other way): reopen the top-down view
            if (mc.screen == null) mc.setScreen(new MancalaScreen());
        }
        if (mode == Mode.CHAIR) {
            hovered = -1;
            HitResult hr = mc.hitResult;
            if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK) {
                var state = mc.level.getBlockState(bhr.getBlockPos());
                if (state.getBlock() instanceof MancalaBoardBlock && MancalaBoardBlock.mainPos(bhr.getBlockPos(), state).equals(board)) {
                    double[] l = BoardGeometry.toLocal(board, be.facing(), bhr.getLocation());
                    hovered = BoardGeometry.slotAt(l[0], l[1], 0.3);
                }
            }
            boolean useDown = mc.options.keyUse.isDown();
            if (useDown && !useWasDown && hovered >= 0) flash(hovered);
            useWasDown = useDown;
        }
    }
}

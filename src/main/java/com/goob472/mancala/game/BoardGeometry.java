package com.goob472.mancala.game;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Board layout in "board pixels" (1/16 block) for a board facing NORTH.
 * Local +x runs along the board to the right (main block x 0-16, side block x 16-32),
 * local +z points toward player 0's (blue) side. Matches tools/gen_assets.py.
 */
public final class BoardGeometry {
    public static final float CLOTH_Y = 0.5f, FLOOR_Y = 1.0f, TOP_Y = 1.75f;
    public static final float MARBLE = 0.75f;

    private BoardGeometry() {}

    /** {x0, z0, width, depth} of a slot's hollow, in board pixels. */
    public static float[] slotRect(int slot) {
        if (slot == MancalaRules.STORE_0) return new float[]{26.75f, 3.5f, 3.25f, 9f};
        if (slot == MancalaRules.STORE_1) return new float[]{2f, 3.5f, 3.25f, 9f};
        if (slot < 6) return new float[]{5.875f + 3.5f * slot, 8.5f, 2.75f, 4f};
        int col = 12 - slot;
        return new float[]{5.875f + 3.5f * col, 3.5f, 2.75f, 4f};
    }

    /** Where a slot's count label sits on the cloth: {x, z} in board pixels. */
    public static float[] labelPos(int slot) {
        float[] r = slotRect(slot);
        return new float[]{r[0] + r[2] / 2f, slot < 6 ? 14.6f : 1.4f};
    }

    /** Returns the slot under a local point (board pixels), or -1. */
    public static int slotAt(double lx, double lz, double margin) {
        for (int i = 0; i < MancalaRules.SLOTS; i++) {
            float[] r = slotRect(i);
            if (lx >= r[0] - margin && lx <= r[0] + r[2] + margin && lz >= r[1] - margin && lz <= r[1] + r[3] + margin) return i;
        }
        return -1;
    }

    public static Direction right(Direction facing) { return facing.getClockWise(); }

    /** World position of a local point given in board pixels (y in pixels above the main block's floor). */
    public static Vec3 toWorld(BlockPos main, Direction facing, double px, double py, double pz) {
        Direction r = facing.getClockWise(), b = facing.getOpposite();
        double lx = px / 16.0 - 0.5, lz = pz / 16.0 - 0.5;
        return new Vec3(main.getX() + 0.5 + r.getStepX() * lx + b.getStepX() * lz,
                main.getY() + py / 16.0,
                main.getZ() + 0.5 + r.getStepZ() * lx + b.getStepZ() * lz);
    }

    /** Local board pixels {x, z} of a world point. */
    public static double[] toLocal(BlockPos main, Direction facing, Vec3 world) {
        Direction r = facing.getClockWise(), b = facing.getOpposite();
        double dx = world.x - (main.getX() + 0.5), dz = world.z - (main.getZ() + 0.5);
        double lx = dx * r.getStepX() + dz * r.getStepZ();
        double lz = dx * b.getStepX() + dz * b.getStepZ();
        return new double[]{(lx + 0.5) * 16.0, (lz + 0.5) * 16.0};
    }

    /** Chair position (floor level) for a side: 0 = blue/near, 1 = red/far. */
    public static BlockPos chairPos(BlockPos main, Direction facing, int side) {
        return (side == 0 ? main.relative(facing.getOpposite()) : main.relative(facing)).below();
    }
}

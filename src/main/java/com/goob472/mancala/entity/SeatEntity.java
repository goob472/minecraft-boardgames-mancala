package com.goob472.mancala.entity;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.block.MancalaChairBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Invisible entity that a player or the CPU villager rides while sitting in a chair. */
public class SeatEntity extends Entity {
    private BlockPos chairPos = BlockPos.ZERO;
    /** Set while the mod itself stands a rider up; otherwise sneaking can't dismount (ServerEvents). */
    private boolean releasing;

    public boolean isReleasing() { return releasing; }

    /** Stands the rider up: the Leave Game button, or the chair going away. */
    public void release(Entity rider) {
        releasing = true;
        try { rider.stopRiding(); } finally { releasing = false; }
    }

    public SeatEntity(EntityType<? extends SeatEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static SeatEntity create(Level level, BlockPos chair, BlockState state) {
        SeatEntity seat = new SeatEntity(MancalaMod.SEAT.get(), level);
        seat.chairPos = chair.immutable();
        Vec3 p = MancalaChairBlock.seatPosition(chair, state);
        seat.setPos(p.x, p.y, p.z);
        seat.setYRot(state.getValue(MancalaChairBlock.FACING).toYRot());
        return seat;
    }

    public BlockPos getChairPos() { return chairPos; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        NbtUtils.readBlockPos(tag, "Chair").ifPresent(p -> chairPos = p);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Chair", NbtUtils.writeBlockPos(chairPos));
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount > 5) {
            if (getPassengers().isEmpty() || !(level().getBlockState(chairPos).getBlock() instanceof MancalaChairBlock)) {
                releasing = true;
                ejectPassengers();
                discard();
            }
        }
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float partialTick) {
        // Riders sit at vanilla height; the CPU villager is drawn lower on the client (SeatedVillager).
        return Vec3.ZERO;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        BlockState state = level().getBlockState(chairPos);
        Direction facing = state.getBlock() instanceof MancalaChairBlock ? state.getValue(MancalaChairBlock.FACING) : Direction.NORTH;
        Direction[] tries = {facing.getOpposite(), facing.getClockWise(), facing.getCounterClockWise()};
        for (Direction d : tries) {
            BlockPos p = chairPos.relative(d);
            Vec3 at = new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
            if (level().noCollision(passenger, passenger.getDimensions(passenger.getPose()).makeBoundingBox(at))) return at;
            Vec3 up = at.add(0, 1, 0);
            if (level().noCollision(passenger, passenger.getDimensions(passenger.getPose()).makeBoundingBox(up))) return up;
        }
        return new Vec3(chairPos.getX() + 0.5, chairPos.getY() + 1.3, chairPos.getZ() + 0.5);
    }

    /** Standing up: tell the board, so a player who leaves before a game starts gives up their seat. */
    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide && passenger instanceof net.minecraft.server.level.ServerPlayer player) {
            BlockState state = level().getBlockState(chairPos);
            if (state.getBlock() instanceof MancalaChairBlock) {
                BlockPos board = MancalaChairBlock.boardMain(level(), chairPos, state);
                if (board != null && level().getBlockEntity(board) instanceof com.goob472.mancala.blockentity.MancalaBoardBlockEntity be) {
                    be.onStoodUp(player);
                }
            }
        }
    }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean canBeCollidedWith() { return false; }

    @Override
    public boolean shouldRiderSit() { return true; }
}

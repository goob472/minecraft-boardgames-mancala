package com.goob472.mancala.block;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.entity.SeatEntity;
import com.goob472.mancala.net.ModNetwork;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SpruceChairBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<SpruceChairBlock> CODEC = simpleCodec(SpruceChairBlock::new);

    public enum Shift implements StringRepresentable {
        NONE, LEFT, RIGHT;
        @Override public String getSerializedName() { return name().toLowerCase(); }
    }

    public enum Cushion implements StringRepresentable {
        NONE, RED, BLUE;
        @Override public String getSerializedName() { return name().toLowerCase(); }
    }

    public static final EnumProperty<Shift> SHIFT = EnumProperty.create("shift", Shift.class);
    public static final EnumProperty<Cushion> CUSHION = EnumProperty.create("cushion", Cushion.class);
    /** True when the chair was placed by a board: it belongs to that board and drops nothing. */
    public static final BooleanProperty LINKED = BooleanProperty.create("linked");

    private static final Map<BlockState, VoxelShape> SHAPES = new HashMap<>();

    public SpruceChairBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SHIFT, Shift.NONE)
                .setValue(CUSHION, Cushion.NONE).setValue(LINKED, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, SHIFT, CUSHION, LINKED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    public static Direction shiftDirection(BlockState state) {
        Direction f = state.getValue(FACING);
        return switch (state.getValue(SHIFT)) {
            case LEFT -> f.getCounterClockWise();
            case RIGHT -> f.getClockWise();
            default -> null;
        };
    }

    public static Vec3 seatPosition(BlockPos pos, BlockState state) {
        Direction s = shiftDirection(state);
        double ox = s == null ? 0 : s.getStepX() * 0.5, oz = s == null ? 0 : s.getStepZ() * 0.5;
        return new Vec3(pos.getX() + 0.5 + ox, pos.getY() + 0.6, pos.getZ() + 0.5 + oz);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.computeIfAbsent(state, SpruceChairBlock::makeShape);
    }

    private static VoxelShape makeShape(BlockState state) {
        Direction s = shiftDirection(state);
        double ox = s == null ? 0 : s.getStepX() * 0.5, oz = s == null ? 0 : s.getStepZ() * 0.5;
        AABB seat = new AABB(2 / 16.0, 0, 2 / 16.0, 14 / 16.0, 10 / 16.0, 14 / 16.0).move(ox, 0, oz)
                .intersect(new AABB(0, 0, 0, 1, 1, 1));
        return Shapes.create(seat);
    }

    /** Chairs only come with a board, so pick-block on a chair gives the board. */
    @Override
    public net.minecraft.world.item.ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        BlockPos main = level instanceof Level l ? boardMain(l, pos, state) : null;
        return main == null ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(level.getBlockState(main).getBlock());
    }

    /** The chairs are part of the board: breaking one breaks the board (which drops itself and removes both chairs). */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos main = boardMain(level, pos, state);
            if (main != null) level.destroyBlock(main, !player.isCreative(), player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Same when a chair disappears any other way (explosion, piston, command): take the board with it. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BlockPos main = boardMain(level, pos, state);
            if (main != null) level.destroyBlock(main, true);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    /** The board block this chair belongs to, or null. */
    public static BlockPos boardMain(Level level, BlockPos chair, BlockState state) {
        BlockPos p = chair.above().relative(state.getValue(FACING));
        BlockState bs = level.getBlockState(p);
        if (!(bs.getBlock() instanceof MancalaBoardBlock)) return null;
        return MancalaBoardBlock.mainPos(p, bs);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        List<SeatEntity> seats = level.getEntitiesOfClass(SeatEntity.class, new AABB(pos).inflate(1.0), s -> s.getChairPos().equals(pos));
        for (SeatEntity s : seats) {
            if (!s.getPassengers().isEmpty()) {
                if (s.hasPassenger(player)) return InteractionResult.CONSUME;
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.mancala.seat_taken"), true);
                return InteractionResult.CONSUME;
            }
        }
        BlockPos main = state.getValue(LINKED) ? boardMain(level, pos, state) : null;
        MancalaBoardBlockEntity board = main != null && level.getBlockEntity(main) instanceof MancalaBoardBlockEntity be ? be : null;
        if (board != null) {
            int side = state.getValue(CUSHION) == Cushion.BLUE ? 0 : 1;
            if (!board.join((ServerPlayer) player, side)) return InteractionResult.CONSUME;
        }
        SeatEntity seat = SeatEntity.create(level, pos, state);
        level.addFreshEntity(seat);
        player.startRiding(seat, true);
        player.setYRot(state.getValue(FACING).toYRot());
        player.setYHeadRot(player.getYRot());
        level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.6f, 1.2f);
        if (board != null) ModNetwork.openView((ServerPlayer) player, main, false);
        return InteractionResult.CONSUME;
    }
}

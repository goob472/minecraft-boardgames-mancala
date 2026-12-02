package com.goob472.mancala.block;

import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.entity.SeatEntity;
import com.goob472.mancala.net.ModNetwork;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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

/**
 * A Mancala Chair: placed with a board and centred on it, so it spans half of two block spaces. Like the board it is
 * one block in two parts (MAIN holds the chair's position, SIDE is the half that hangs into the next space): both
 * parts have the same name, wood and particles, either can be clicked, and either breaking takes the whole table.
 */
public class MancalaChairBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<MancalaChairBlock> CODEC = simpleCodec(MancalaChairBlock::new);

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
    public static final EnumProperty<MancalaBoardBlock.Part> PART = MancalaBoardBlock.PART;
    /** True when the chair was placed by a board (all chairs are, since chairs are not items). */
    public static final BooleanProperty LINKED = BooleanProperty.create("linked");

    private static final Map<BlockState, VoxelShape> SHAPES = new HashMap<>();

    public MancalaChairBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SHIFT, Shift.NONE)
                .setValue(CUSHION, Cushion.NONE).setValue(LINKED, false).setValue(PART, MancalaBoardBlock.Part.MAIN));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, SHIFT, CUSHION, LINKED, PART);
    }

    /** Which way the chair is shifted (toward its SIDE part), or null for an unshifted chair. */
    public static Direction shiftDirection(BlockState state) {
        Direction f = state.getValue(FACING);
        return switch (state.getValue(SHIFT)) {
            case LEFT -> f.getCounterClockWise();
            case RIGHT -> f.getClockWise();
            default -> null;
        };
    }

    public static boolean isSide(BlockState state) {
        return state.getValue(PART) == MancalaBoardBlock.Part.SIDE && shiftDirection(state) != null;
    }

    /** Position of the chair's MAIN part. */
    public static BlockPos mainPos(BlockPos pos, BlockState state) {
        return isSide(state) ? pos.relative(shiftDirection(state).getOpposite()) : pos;
    }

    private static Direction toOther(BlockState state) {
        Direction s = shiftDirection(state);
        if (s == null) return null;
        return isSide(state) ? s.getOpposite() : s;
    }

    /** Where a player sits, for a chair whose MAIN part is at {@code pos}. */
    public static Vec3 seatPosition(BlockPos pos, BlockState state) {
        Direction s = shiftDirection(state);
        double ox = s == null ? 0 : s.getStepX() * 0.5, oz = s == null ? 0 : s.getStepZ() * 0.5;
        return new Vec3(pos.getX() + 0.5 + ox, pos.getY() + 0.6, pos.getZ() + 0.5 + oz);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.computeIfAbsent(state, MancalaChairBlock::makeShape);
    }

    private static VoxelShape makeShape(BlockState state) {
        Direction s = shiftDirection(state);
        double k = s == null ? 0 : (isSide(state) ? -0.5 : 0.5);   // seat offset as seen from this part's space
        double ox = s == null ? 0 : s.getStepX() * k, oz = s == null ? 0 : s.getStepZ() * k;
        AABB seat = new AABB(2 / 16.0, 0, 2 / 16.0, 14 / 16.0, 10 / 16.0, 14 / 16.0).move(ox, 0, oz)
                .intersect(new AABB(0, 0, 0, 1, 1, 1));
        return Shapes.create(seat);
    }

    /** The two halves belong together: if one goes, so does the other. */
    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        Direction other = toOther(state);
        if (other != null && dir == other) {
            boolean ok = neighbor.is(this) && neighbor.getValue(PART) != state.getValue(PART)
                    && neighbor.getValue(FACING) == state.getValue(FACING) && neighbor.getValue(SHIFT) == state.getValue(SHIFT);
            if (!ok) return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    /** Chairs only come with a board, so pick-block on a chair gives that board. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        BlockPos board = level instanceof Level l ? boardMain(l, pos, state) : null;
        return board == null ? ItemStack.EMPTY : new ItemStack(level.getBlockState(board).getBlock());
    }

    /** The chairs are part of the board: breaking either half breaks the board (which drops itself and removes both chairs). */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos board = boardMain(level, pos, state);
            if (board != null) level.destroyBlock(board, !player.isCreative(), player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Same when a chair disappears any other way (explosion, command): take the board with it. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BlockPos board = boardMain(level, pos, state);
            if (board != null) level.destroyBlock(board, true);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    /** The board block this chair belongs to, or null. */
    public static BlockPos boardMain(Level level, BlockPos chair, BlockState state) {
        BlockPos p = mainPos(chair, state).above().relative(state.getValue(FACING));
        BlockState bs = level.getBlockState(p);
        if (!(bs.getBlock() instanceof MancalaBoardBlock)) return null;
        return MancalaBoardBlock.mainPos(p, bs);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState clicked, Level level, BlockPos clickedPos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        BlockPos pos = mainPos(clickedPos, clicked);
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof MancalaChairBlock)) return InteractionResult.PASS;
        List<SeatEntity> seats = level.getEntitiesOfClass(SeatEntity.class, new AABB(pos).inflate(1.0), s -> s.getChairPos().equals(pos));
        for (SeatEntity s : seats) {
            if (!s.getPassengers().isEmpty()) {
                if (s.hasPassenger(player)) return InteractionResult.CONSUME;
                player.displayClientMessage(Component.translatable("message.mancala.seat_taken"), true);
                return InteractionResult.CONSUME;
            }
        }
        BlockPos main = boardMain(level, pos, state);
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

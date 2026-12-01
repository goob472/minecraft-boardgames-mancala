package com.goob472.mancala.block;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import com.goob472.mancala.game.BoardGeometry;
import com.goob472.mancala.net.ModNetwork;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Two-block mancala board. The MAIN half holds the game; the SIDE half sits to its right. */
public class MancalaBoardBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<MancalaBoardBlock> CODEC = simpleCodec(p -> new MancalaBoardBlock(p, com.goob472.mancala.Wood.SPRUCE, MancalaMod.CHAIRS.get(com.goob472.mancala.Wood.SPRUCE)));

    /** The chair block (same wood) placed on both long sides with this board. */
    private final java.util.function.Supplier<? extends Block> chairBlock;
    /** The wood this board is made of (the renderer draws its rounded pit corners in the matching stripped log). */
    public final com.goob472.mancala.Wood wood;

    public enum Part implements StringRepresentable {
        MAIN, SIDE;
        @Override public String getSerializedName() { return name().toLowerCase(); }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 2, 16);

    public MancalaBoardBlock(Properties props, com.goob472.mancala.Wood wood, java.util.function.Supplier<? extends Block> chairBlock) {
        super(props);
        this.wood = wood;
        this.chairBlock = chairBlock;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.MAIN));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, PART); }

    public static Direction toOther(BlockState state) {
        Direction f = state.getValue(FACING);
        return state.getValue(PART) == Part.MAIN ? f.getClockWise() : f.getCounterClockWise();
    }

    public static BlockPos mainPos(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.MAIN ? pos : pos.relative(toOther(state));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection();
        BlockPos pos = ctx.getClickedPos();
        BlockPos other = pos.relative(facing.getClockWise());
        Level level = ctx.getLevel();
        String problem = placementProblem(ctx, level, pos, other, facing);
        if (problem != null) {
            if (!level.isClientSide && ctx.getPlayer() != null) {
                ctx.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.translatable(problem)
                        .withStyle(net.minecraft.ChatFormatting.YELLOW), false);
            }
            return null;
        }
        return defaultBlockState().setValue(FACING, facing).setValue(PART, Part.MAIN);
    }

    /**
     * The board needs a 1x2 table that is one block tall (standing on the ground) with a free chair spot,
     * on solid ground, on both long sides: a 3x2 area. Returns the message key for the first problem, or null.
     */
    private static String placementProblem(BlockPlaceContext ctx, Level level, BlockPos pos, BlockPos other, Direction facing) {
        if (!level.getWorldBorder().isWithinBounds(other) || !level.getBlockState(other).canBeReplaced(ctx)) return "message.mancala.place_width";
        for (BlockPos p : new BlockPos[]{pos, other}) {
            if (!supported(level, p)) return "message.mancala.place_table";
        }
        for (BlockPos p : new BlockPos[]{pos, other}) {
            BlockPos ground = p.below(2);
            if (!level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) return "message.mancala.place_height";
        }
        for (Direction side : new Direction[]{facing, facing.getOpposite()}) {
            for (BlockPos p : new BlockPos[]{pos, other}) {
                BlockPos chair = p.relative(side).below();
                BlockPos floor = chair.below();
                if (!level.getBlockState(chair).canBeReplaced() || !level.getBlockState(chair.above()).canBeReplaced()
                        || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return "message.mancala.place_chairs";
            }
        }
        return null;
    }

    private static boolean supported(LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return supported(level, pos); }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == toOther(state)) {
            boolean ok = neighbor.is(this) && neighbor.getValue(PART) != state.getValue(PART) && neighbor.getValue(FACING) == state.getValue(FACING);
            return ok ? state : Blocks.AIR.defaultBlockState();
        }
        if (dir == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        level.setBlock(pos.relative(toOther(state)), state.setValue(PART, Part.SIDE), 3);
        placeChairs(level, pos, state.getValue(FACING));
    }

    private void placeChairs(Level level, BlockPos main, Direction facing) {
        for (int side = 0; side < 2; side++) {
            BlockPos p = BoardGeometry.chairPos(main, facing, side);
            if (!level.getBlockState(p).canBeReplaced() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
            BlockState chair = chairBlock.get().defaultBlockState()
                    .setValue(SpruceChairBlock.FACING, side == 0 ? facing : facing.getOpposite())
                    .setValue(SpruceChairBlock.SHIFT, side == 0 ? SpruceChairBlock.Shift.RIGHT : SpruceChairBlock.Shift.LEFT)
                    .setValue(SpruceChairBlock.CUSHION, side == 0 ? SpruceChairBlock.Cushion.BLUE : SpruceChairBlock.Cushion.RED)
                    .setValue(SpruceChairBlock.LINKED, true);
            level.setBlock(p, chair, 3);
            // The chair is centred on the board, so half of it hangs into the next cell: fill that cell too.
            Direction shift = SpruceChairBlock.shiftDirection(chair);
            BlockPos side2 = p.relative(shift);
            if (level.getBlockState(side2).canBeReplaced()) {
                level.setBlock(side2, MancalaMod.CHAIR_SIDE.get().defaultBlockState().setValue(ChairSideBlock.FACING, shift.getOpposite()), 3);
            }
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && state.getValue(PART) == Part.SIDE) {
            // Breaking the right half breaks the whole board; the item drops from the main half.
            BlockPos main = mainPos(pos, state);
            if (level.getBlockState(main).is(this)) level.destroyBlock(main, !player.isCreative(), player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && state.getValue(PART) == Part.MAIN && !level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof MancalaBoardBlockEntity be) be.onBoardRemoved();
            Direction facing = state.getValue(FACING);
            for (int side = 0; side < 2; side++) {
                BlockPos p = BoardGeometry.chairPos(pos, facing, side);
                BlockState cs = level.getBlockState(p);
                if (cs.getBlock() instanceof SpruceChairBlock && cs.getValue(SpruceChairBlock.LINKED)) level.removeBlock(p, false);
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        BlockPos main = mainPos(pos, state);
        if (!(level.getBlockEntity(main) instanceof MancalaBoardBlockEntity be)) return InteractionResult.PASS;
        double[] local = BoardGeometry.toLocal(main, state.getValue(FACING), hit.getLocation());
        int slot = BoardGeometry.slotAt(local[0], local[1], 0.3);
        ServerPlayer sp = (ServerPlayer) player;
        if (be.sideOf(player.getUUID()) < 0) {
            double[] pl = BoardGeometry.toLocal(main, state.getValue(FACING), player.position());
            int preferred = pl[1] > 8 ? 0 : 1;
            int side = be.canJoin(preferred) ? preferred : be.canJoin(1 - preferred) ? 1 - preferred : -1;
            if (side >= 0 && be.join(sp, side)) {
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.WOOD_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 1.2f);
                ModNetwork.openView(sp, main, false);
            } else {
                // Board is full or a game is running: watch it instead.
                ModNetwork.openView(sp, main, true);
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.mancala.spectating"), true);
            }
            return InteractionResult.CONSUME;
        }
        if (slot >= 0) be.tryMove(sp, slot);
        return InteractionResult.CONSUME;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new MancalaBoardBlockEntity(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || state.getValue(PART) != Part.MAIN || type != MancalaMod.BOARD_BE.get()) return null;
        return (l, p, s, be) -> ((MancalaBoardBlockEntity) be).serverTick();
    }
}

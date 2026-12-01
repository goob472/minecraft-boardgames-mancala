package com.goob472.mancala.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible half of a shifted (board-centred) chair. A chair centred on a two-block board hangs half a block into
 * the next cell; this block fills that cell with the rest of the seat's shape so the whole chair can be clicked
 * and bumped into. FACING points from this block to the chair block.
 */
public class ChairSideBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<ChairSideBlock> CODEC = simpleCodec(ChairSideBlock::new);

    public ChairSideBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    public static BlockPos chairPos(BlockPos pos, BlockState state) { return pos.relative(state.getValue(FACING)); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        Direction d = state.getValue(FACING);
        AABB seat = new AABB(2 / 16.0, 0, 2 / 16.0, 14 / 16.0, 10 / 16.0, 14 / 16.0)
                .move(d.getStepX() * 0.5, 0, d.getStepZ() * 0.5).intersect(new AABB(0, 0, 0, 1, 1, 1));
        return Shapes.create(seat);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos chair = chairPos(pos, state);
        BlockState cs = level.getBlockState(chair);
        if (!(cs.getBlock() instanceof SpruceChairBlock)) return InteractionResult.PASS;
        return cs.useWithoutItem(level, player, new BlockHitResult(hit.getLocation(), hit.getDirection(), chair, hit.isInside()));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        // Goes away with its chair.
        if (dir == state.getValue(FACING) && !(neighbor.getBlock() instanceof SpruceChairBlock)) return Blocks.AIR.defaultBlockState();
        return state;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // Breaking this half breaks the chair (which drops whatever the chair drops).
        BlockPos chair = chairPos(pos, state);
        if (!level.isClientSide && level.getBlockState(chair).getBlock() instanceof SpruceChairBlock) {
            level.destroyBlock(chair, !player.isCreative(), player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        BlockPos chair = chairPos(pos, state);
        BlockState cs = level.getBlockState(chair);
        return cs.getBlock() instanceof SpruceChairBlock c ? c.getCloneItemStack(level, chair, cs) : ItemStack.EMPTY;   // chairs come with the board
    }
}

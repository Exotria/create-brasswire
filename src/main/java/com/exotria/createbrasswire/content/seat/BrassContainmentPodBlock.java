package com.exotria.createbrasswire.content.seat;

import com.exotria.createbrasswire.core.seat.SeatPoseSpec.BrasswireSeatStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * 1x2 vertical Brass Containment Pod seat (HL2-inspired standing pod with articulated ribcage bars).
 * Doubles as the lore-tied Phase-Locked Receiver for the Priority 5 Emergency Recall Anchor.
 */
public class BrassContainmentPodBlock extends AbstractBrasswireSeatBlock {

    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty OCCUPIED = BooleanProperty.create("occupied");

    public BrassContainmentPodBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(OCCUPIED, false));
    }

    @Override
    public BrasswireSeatStyle getSeatStyle() {
        return BrasswireSeatStyle.BRASS_CONTAINMENT_POD;
    }

    public boolean isPhaseLockedReceiver() {
        return true;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HALF, OCCUPIED);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return super.getStateForPlacement(context)
                .setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(OCCUPIED, false);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        }
    }

    @Override
    public BlockPos resolvePrimaryPos(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Override
    public void onOccupancyChanged(Level level, BlockPos primaryPos, boolean occupied) {
        if (level.isClientSide) {
            return;
        }
        BlockState lower = level.getBlockState(primaryPos);
        if (!lower.is(this)) {
            return;
        }
        boolean changed = lower.getValue(OCCUPIED) != occupied;
        if (changed) {
            level.setBlock(primaryPos, lower.setValue(OCCUPIED, occupied), Block.UPDATE_ALL);
            BlockPos upperPos = primaryPos.above();
            BlockState upper = level.getBlockState(upperPos);
            if (upper.is(this)) {
                level.setBlock(upperPos, upper.setValue(OCCUPIED, occupied), Block.UPDATE_ALL);
            }
            level.playSound(
                    null,
                    primaryPos,
                    occupied ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_OPEN,
                    SoundSource.BLOCKS,
                    0.55f,
                    occupied ? 0.85f : 1.15f
            );
        }
    }

    @Override
    public BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        DoubleBlockHalf half = state.getValue(HALF);
        if (direction.getAxis() == Direction.Axis.Y
                && ((half == DoubleBlockHalf.LOWER && direction == Direction.UP)
                || (half == DoubleBlockHalf.UPPER && direction == Direction.DOWN))) {
            if (!neighborState.is(this) || neighborState.getValue(HALF) == half) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            DoubleBlockHalf half = state.getValue(HALF);
            BlockPos partnerPos = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState partnerState = level.getBlockState(partnerPos);
            if (partnerState.is(this) && partnerState.getValue(HALF) != half) {
                level.setBlock(partnerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                if (!player.isCreative() && half == DoubleBlockHalf.UPPER) {
                    Block.dropResources(partnerState, level, partnerPos, null, player, player.getMainHandItem());
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            return Shapes.or(
                    rotatedBox(1, 0, 1, 15, 2.5, 15, facing),
                    rotatedBox(2, 2.5, 11, 14, 16, 15.5, facing),
                    rotatedBox(1, 2.5, 4, 3, 16, 13, facing),
                    rotatedBox(13, 2.5, 4, 15, 16, 13, facing)
            );
        }
        return Shapes.or(
                rotatedBox(2, 0, 11, 14, 15, 15.5, facing),
                rotatedBox(1, 0, 4, 3, 13, 13, facing),
                rotatedBox(13, 0, 4, 15, 13, 13, facing),
                rotatedBox(1.5, 12.5, 2, 14.5, 16, 15.5, facing)
        );
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            return Shapes.or(
                    rotatedBox(1, 0, 1, 15, 2.5, 15, facing),
                    rotatedBox(2, 2.5, 11.5, 14, 16, 15.5, facing)
            );
        }
        return rotatedBox(2, 0, 11.5, 14, 15.5, 15.5, facing);
    }
}

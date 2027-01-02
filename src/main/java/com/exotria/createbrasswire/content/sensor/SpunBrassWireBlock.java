package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.core.sensor.ContactSensorLogic;
import com.exotria.createbrasswire.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Low-profile warm-brass {@code Spun Brass Wire} strand strung between two facing
 * {@link BrassTripwireHookBlock}s.
 *
 * <p>Strictly Redstone-silent and {@code 0}-ticking while vacant; notifies both attached endpoint
 * hooks with exact {@code TripDistance} on {@link #entityInside} and updates tamper integrity
 * immediately when placed or broken.
 */
public class SpunBrassWireBlock extends Block {

    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty ATTACHED = BlockStateProperties.ATTACHED;

    private static final VoxelShape SHAPE_X = Block.box(0.0, 1.0, 7.0, 16.0, 2.5, 9.0);
    private static final VoxelShape SHAPE_Z = Block.box(7.0, 1.0, 0.0, 9.0, 2.5, 16.0);
    private static final AABB TRIP_AABB = new AABB(0.0, 0.0, 0.0, 1.0, 0.5, 1.0);

    public SpunBrassWireBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(AXIS, Direction.Axis.X)
                .setValue(ATTACHED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, ATTACHED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.X ? SHAPE_X : SHAPE_Z;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis axis = context.getHorizontalDirection().getAxis();
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        // Prefer axis of an adjacent hook or spun brass wire
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState nb = level.getBlockState(pos.relative(d));
            if (nb.is(ModBlocks.BRASS_TRIPWIRE_HOOK.get()) && nb.getValue(BrassTripwireHookBlock.FACING) == d.getOpposite()) {
                axis = d.getAxis();
                break;
            }
            if (nb.is(this)) {
                axis = nb.getValue(AXIS);
                break;
            }
        }
        return defaultBlockState().setValue(AXIS, axis).setValue(ATTACHED, false);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(this) && level instanceof ServerLevel sl) {
            notifyAdjacentHooks(sl, pos, state.getValue(AXIS));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) {
            notifyAdjacentHooks(sl, pos, state.getValue(AXIS));
        }
    }

    private void notifyAdjacentHooks(ServerLevel sl, BlockPos wirePos, Direction.Axis axis) {
        Direction posDir = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        for (Direction dir : new Direction[]{posDir, posDir.getOpposite()}) {
            for (int i = 1; i <= ContactSensorLogic.MAX_TRIPWIRE_SPAN + 1; i++) {
                BlockPos p = wirePos.relative(dir, i);
                BlockState s = sl.getBlockState(p);
                if (s.is(ModBlocks.BRASS_TRIPWIRE_HOOK.get()) && s.getValue(BrassTripwireHookBlock.FACING) == dir.getOpposite()) {
                    BrassTripwireHookBlock.recalculateLine(sl, p, s);
                    break;
                }
                if (!s.is(this)) {
                    break;
                }
            }
        }
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !state.getValue(ATTACHED) || entity.isSpectator() || entity.isIgnoringBlockTriggers()) {
            return;
        }
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        List<Entity> touching = sl.getEntitiesOfClass(Entity.class, TRIP_AABB.move(pos),
                e -> e.isAlive() && !e.isSpectator() && !e.isIgnoringBlockTriggers());
        if (touching.isEmpty()) {
            return;
        }
        Direction.Axis axis = state.getValue(AXIS);
        Direction posDir = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        boolean notifiedAny = false;
        for (Direction dir : new Direction[]{posDir, posDir.getOpposite()}) {
            for (int i = 1; i <= ContactSensorLogic.MAX_TRIPWIRE_SPAN + 1; i++) {
                BlockPos p = pos.relative(dir, i);
                BlockState s = sl.getBlockState(p);
                if (s.is(ModBlocks.BRASS_TRIPWIRE_HOOK.get()) && s.getValue(BrassTripwireHookBlock.FACING) == dir.getOpposite()) {
                    if (sl.getBlockEntity(p) instanceof BrassTripwireHookBlockEntity hookBe) {
                        hookBe.onWireTripped(sl, touching, (double) i);
                        notifiedAny = true;
                    }
                    break;
                }
                if (!s.is(this)) {
                    break;
                }
            }
        }
        if (notifiedAny && (sl.getGameTime() & 7L) == 0L) {
            sl.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.25f, 1.35f);
        }
    }
}

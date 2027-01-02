package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Redstone-silent {@code Brass Pressure Plate} block ({@code getSignal == 0, getDirectSignal == 0}).
 *
 * <p>Safe to place directly beside doors, hoppers, and powered rails without leaking Redstone power.
 * Strictly event-driven via {@link #entityInside} + on-demand scheduled ticks while occupied or
 * latched ({@code 0.000 ms} idle TPS when vacant).
 */
public class BrassPressurePlateBlock extends Block implements EntityBlock {

    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape UNPRESSED_SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 1.0, 15.0);
    private static final VoxelShape PRESSED_SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 0.5, 15.0);
    private static final AABB TOUCH_AABB = new AABB(0.0625, 0.0, 0.0625, 0.9375, 0.25, 0.9375);
    private static final int CHECK_STEP_TICKS = 4;

    public BrassPressurePlateBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(POWERED) ? PRESSED_SHAPE : UNPRESSED_SHAPE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return canSupportRigidBlock(level, below) || canSupportCenter(level, below, Direction.UP);
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    // ---- Strictly Redstone-Silent ----

    @Override
    protected boolean isSignalSource(BlockState state) {
        return false;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 0;
    }

    // ---- Event-Driven Contact & Zero-Idle Scheduled Latch Tick ----

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || entity.isSpectator() || entity.isIgnoringBlockTriggers()) {
            return;
        }
        if (level instanceof ServerLevel sl && level.getBlockEntity(pos) instanceof BrassPressurePlateBlockEntity be) {
            List<Entity> touching = sl.getEntitiesOfClass(Entity.class, TOUCH_AABB.move(pos),
                    e -> e.isAlive() && !e.isSpectator() && !e.isIgnoringBlockTriggers());
            if (!touching.isEmpty()) {
                boolean wasPressed = state.getValue(POWERED);
                if (!wasPressed) {
                    sl.setBlock(pos, state.setValue(POWERED, true), Block.UPDATE_CLIENTS);
                    sl.playSound(null, pos, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON, SoundSource.BLOCKS, 0.3f, 1.15f);
                }
                be.recordPhysicalTouch(sl, touching);
                if (!sl.getBlockTicks().hasScheduledTick(pos, this)) {
                    sl.scheduleTick(pos, this, CHECK_STEP_TICKS);
                }
            }
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof BrassPressurePlateBlockEntity be)) {
            return;
        }
        List<Entity> touching = level.getEntitiesOfClass(Entity.class, TOUCH_AABB.move(pos),
                e -> e.isAlive() && !e.isSpectator() && !e.isIgnoringBlockTriggers());
        if (!touching.isEmpty()) {
            if (!state.getValue(POWERED)) {
                level.setBlock(pos, state.setValue(POWERED, true), Block.UPDATE_CLIENTS);
            }
            be.recordPhysicalTouch(level, touching);
            level.scheduleTick(pos, this, CHECK_STEP_TICKS);
        } else {
            if (state.getValue(POWERED)) {
                level.setBlock(pos, state.setValue(POWERED, false), Block.UPDATE_CLIENTS);
                level.playSound(null, pos, SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundSource.BLOCKS, 0.3f, 0.95f);
            }
            if (be.tickVacant(CHECK_STEP_TICKS)) {
                // Still holding visitor latch — check again until countdown hits 0, then sleep completely
                level.scheduleTick(pos, this, CHECK_STEP_TICKS);
            }
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return ModBlockEntities.BRASS_PRESSURE_PLATE.get().create(pos, state);
    }
}

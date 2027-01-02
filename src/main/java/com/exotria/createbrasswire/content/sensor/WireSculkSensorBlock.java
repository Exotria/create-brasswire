package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Brass-housed {@code Wired Sculk Acoustic Sensor} ({@code wire_sculk_sensor}).
 *
 * <p>Event-driven listener for Minecraft vibrations, audible sounds, and inaudible Infrasound
 * ({@code < 20 Hz}) / Ultrasound ({@code > 20,000 Hz}) respecting Wool occlusion. Sleeps at
 * {@code 0} ticks while silent and schedules decay ticks only while one of its 4 acoustic slots
 * is active.
 */
public class WireSculkSensorBlock extends Block implements EntityBlock {

    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 9.0, 16.0);
    private static final int DECAY_STEP_TICKS = 4;

    public WireSculkSensorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof WireSculkSensorBlockEntity be)) {
            return;
        }
        if (be.tickDecay(level, DECAY_STEP_TICKS)) {
            level.scheduleTick(pos, this, DECAY_STEP_TICKS);
        } else if (state.getValue(POWERED)) {
            level.setBlock(pos, state.setValue(POWERED, false), Block.UPDATE_CLIENTS);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return ModBlockEntities.WIRE_SCULK_SENSOR.get().create(pos, state);
    }
}

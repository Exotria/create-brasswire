package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.jetbrains.annotations.Nullable;

/**
 * Creative / Admin-only fuel-free 6-way thruster block shared by {@code creative_linear_thruster}
 * and {@code creative_vector_thruster} (no survival recipe, server force clamp).
 */
public class CreativeThrusterBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty THRUSTING = BooleanProperty.create("thrusting");

    private final boolean vectorCapable;

    public CreativeThrusterBlock(Properties properties, boolean vectorCapable) {
        super(properties);
        this.vectorCapable = vectorCapable;
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.SOUTH)
                .setValue(THRUSTING, false));
    }

    public boolean isVectorCapable() {
        return vectorCapable;
    }

    public static int lightLevelForState(BlockState state) {
        return state.hasProperty(THRUSTING) && state.getValue(THRUSTING) ? 12 : 0;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, THRUSTING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (context.getPlayer() != null && !context.getPlayer().getAbilities().instabuild && !context.getPlayer().hasPermissions(2)) {
            return null;
        }
        Direction dir = context.getPlayer() != null && context.getPlayer().isShiftKeyDown()
                ? context.getNearestLookingDirection()
                : context.getNearestLookingDirection().getOpposite();
        return defaultBlockState().setValue(FACING, dir).setValue(THRUSTING, false);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return vectorCapable
                ? CreativeThrusterBlockEntity.createVector(pos, state)
                : CreativeThrusterBlockEntity.createLinear(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        BlockEntityType<?> expected = vectorCapable
                ? ModBlockEntities.CREATIVE_VECTOR_THRUSTER.get()
                : ModBlockEntities.CREATIVE_LINEAR_THRUSTER.get();
        if (level.isClientSide || type != expected) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof CreativeThrusterBlockEntity thruster) {
                thruster.serverTick();
            }
        };
    }
}

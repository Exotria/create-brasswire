package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Flush wall/floor/ceiling telemetry screen panel displaying live Brasswire values, strings,
 * quad telemetry readouts, or analog bar gauges.
 *
 * <p>Intentionally registers NO {@code BlockEntityTicker}: all server updates are 100%
 * event-driven via {@code WireGraphEngine} with strict rate-limited delta sync.
 */
public class WireScreenBlock extends AbstractWireBlock {

    private static final VoxelShape FLOOR_SHAPE = Block.box(0, 0, 0, 16, 2, 16);
    private static final VoxelShape CEILING_SHAPE = Block.box(0, 14, 0, 16, 16, 16);
    private static final VoxelShape WALL_NORTH_SHAPE = Block.box(0, 0, 14, 16, 16, 16);
    private static final VoxelShape WALL_SOUTH_SHAPE = Block.box(0, 0, 0, 16, 16, 2);
    private static final VoxelShape WALL_WEST_SHAPE = Block.box(14, 0, 0, 16, 16, 16);
    private static final VoxelShape WALL_EAST_SHAPE = Block.box(0, 0, 0, 2, 16, 16);

    public WireScreenBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        AttachFace face = state.getValue(FACE);
        if (face == AttachFace.FLOOR) return FLOOR_SHAPE;
        if (face == AttachFace.CEILING) return CEILING_SHAPE;
        Direction facing = state.getValue(FACING);
        return switch (facing) {
            case NORTH -> WALL_NORTH_SHAPE;
            case SOUTH -> WALL_SOUTH_SHAPE;
            case WEST -> WALL_WEST_SHAPE;
            default -> WALL_EAST_SHAPE;
        };
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireScreenBlockEntity(pos, state);
    }

    @Override
    public com.simibubi.create.content.schematics.requirement.ItemRequirement getRequiredItems(
            BlockState state,
            BlockEntity blockEntity
    ) {
        return new com.simibubi.create.content.schematics.requirement.ItemRequirement(
                com.simibubi.create.content.schematics.requirement.ItemRequirement.ItemUseType.CONSUME,
                this.asItem()
        );
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.isClientSide) {
            ClientScreenOpener.openWireScreen(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

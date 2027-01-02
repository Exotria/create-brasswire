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
        if (level.getBlockEntity(pos) instanceof WireScreenBlockEntity screenBe) {
            WireTouchscreenBlockEntity touchMaster = screenBe.resolveTouchscreenMaster();
            if (touchMaster != null) {
                BlockPos masterPos = touchMaster.getBlockPos();
                if (player.isShiftKeyDown()) {
                    if (level.isClientSide && net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
                        ClientScreenOpener.openTouchscreenConfig(masterPos);
                    }
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
                net.minecraft.world.phys.Vec3 hit = hitResult.getLocation();
                double lx = hit.x - pos.getX();
                double ly = hit.y - pos.getY();
                double lz = hit.z - pos.getZ();
                double[] uv = com.exotria.createbrasswire.core.screen.ScreenSpanLayout.projectSpannedHitToCanvasUv(
                        WireTouchscreenBlock.toMountFace(state.getValue(FACE)),
                        WireTouchscreenBlock.toMountFacing(state.getValue(FACING)),
                        screenBe.getSpanTileCol(),
                        screenBe.getSpanTileRow(),
                        touchMaster.getSpanWidth(),
                        touchMaster.getSpanHeight(),
                        touchMaster.getDocument().scaleMode(),
                        lx, ly, lz
                );
                if (uv != null) {
                    com.exotria.createbrasswire.core.screen.BentoCanvasLayout.HitResult hr =
                            com.exotria.createbrasswire.core.screen.BentoCanvasLayout.hitTest(
                                    touchMaster.getDocument().page(touchMaster.getActivePage()), uv[0], uv[1]);
                    if (hr != null && (hr.widget().kind() == com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind.FOCUS_BUTTON
                            || hr.widget().kind() == com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind.CAMERA_LINK)) {
                        if (level.isClientSide && net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
                            ClientScreenOpener.openTouchscreenFocus(masterPos);
                        }
                        return InteractionResult.sidedSuccess(level.isClientSide);
                    }
                }
                if (!level.isClientSide) {
                    touchMaster.handleSpannedSurfaceClick(screenBe.getSpanTileCol(), screenBe.getSpanTileRow(), lx, ly, lz, player);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (level.isClientSide) {
                ClientScreenOpener.openWireScreen(screenBe.resolveScreenMaster().getBlockPos());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            ClientScreenOpener.openWireScreen(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResult onToolgunConfigure(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.isClientSide && net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
            if (level.getBlockEntity(pos) instanceof WireScreenBlockEntity screenBe) {
                WireTouchscreenBlockEntity touchMaster = screenBe.resolveTouchscreenMaster();
                if (touchMaster != null) {
                    ClientScreenOpener.openTouchscreenConfig(touchMaster.getBlockPos());
                } else {
                    ClientScreenOpener.openWireScreen(screenBe.resolveScreenMaster().getBlockPos());
                }
            } else {
                ClientScreenOpener.openWireScreen(pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void neighborChanged(
            BlockState state,
            Level level,
            BlockPos pos,
            Block neighborBlock,
            BlockPos fromPos,
            boolean movedByPiston
    ) {
        super.neighborChanged(state, level, pos, neighborBlock, fromPos, movedByPiston);
        if (!level.isClientSide && fromPos.equals(pos.relative(WireScreenBlockEntity.getSupportDirection(state)))) {
            if (level.getBlockEntity(pos) instanceof WireScreenBlockEntity screenBe) {
                screenBe.onBackingBlockNeighborChanged();
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!state.is(newState.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel sl) {
            ScreenSpanManager.recomputeNeighbors(sl, pos, state);
        }
    }
}

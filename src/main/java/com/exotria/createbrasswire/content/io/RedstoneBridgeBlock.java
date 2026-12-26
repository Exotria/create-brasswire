package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Clean analog (0-15) Redstone <-> Brasswire bridge with non-self-feedback directional modes,
 * Comparator mode, independent scaling, hysteresis anti-chatter, and Redstone storm rate limiting.
 */
public class RedstoneBridgeBlock extends AbstractWireBlock {

    public RedstoneBridgeBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RedstoneBridgeBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide) {
            return null;
        }
        return type == ModBlockEntities.REDSTONE_BRIDGE.get()
                ? (lvl, pos, st, be) -> ((RedstoneBridgeBlockEntity) be).serverTick()
                : null;
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            ClientScreenOpener.openRedstoneBridge(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void neighborChanged(
            BlockState state,
            Level level,
            BlockPos pos,
            Block neighborBlock,
            BlockPos neighborPos,
            boolean movedByPiston
    ) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RedstoneBridgeBlockEntity bridge) {
            bridge.pollRedstoneInput();
        }
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level.getBlockEntity(pos) instanceof RedstoneBridgeBlockEntity bridge) {
            return bridge.getEmittedSignal(state, direction);
        }
        return 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level.getBlockEntity(pos) instanceof RedstoneBridgeBlockEntity bridge && bridge.isStrongPower()) {
            return bridge.getEmittedSignal(state, direction);
        }
        return 0;
    }
}

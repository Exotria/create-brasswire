package com.exotria.createbrasswire.content.fx;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 3x3 Consolidated FX Emitter micro-chip block ({@code Particles}, {@code Trail}, and {@code Tesla Arc}).
 */
public class FxEmitterBlock extends AbstractWireBlock {

    public FxEmitterBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FxEmitterBlockEntity(pos, state);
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
            int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
            ClientScreenOpener.openFxEmitter(pos, slot);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

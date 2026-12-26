package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Universal configurable Wire Gate block covering all arithmetic, comparison, logic,
 * memory/time, string, and vector operations.
 */
public class WireGateBlock extends AbstractWireBlock {

    public WireGateBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireGateBlockEntity(pos, state);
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
            ClientScreenOpener.openGatePicker(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

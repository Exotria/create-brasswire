package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Create Display Source bridge block: feeds live formatted Brasswire values into
 * Create Display Links (Display Boards, Nixie Tubes, Signs, Lecterns).
 */
public class WireDisplaySourceBlock extends AbstractWireBlock {

    public WireDisplaySourceBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireDisplaySourceBlockEntity(pos, state);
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
        return type == ModBlockEntities.WIRE_DISPLAY_SOURCE.get()
                ? (lvl, pos, st, be) -> ((WireDisplaySourceBlockEntity) be).serverTick()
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
            ClientScreenOpener.openDisplaySource(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

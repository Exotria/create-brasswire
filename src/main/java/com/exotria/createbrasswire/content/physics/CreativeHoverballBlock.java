package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Creative / Admin-only {@code Hoverball} altitude-hold block ({@code creative_hoverball}).
 */
public class CreativeHoverballBlock extends Block implements EntityBlock {

    public CreativeHoverballBlock(Properties properties) {
        super(properties);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (context.getPlayer() != null && !context.getPlayer().getAbilities().instabuild && !context.getPlayer().hasPermissions(2)) {
            return null;
        }
        return defaultBlockState();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CreativeHoverballBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.CREATIVE_HOVERBALL.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof CreativeHoverballBlockEntity hover) {
                hover.serverTick();
            }
        };
    }
}

package com.exotria.createbrasswire.content.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

/**
 * Creative / Admin-only {@code Wired Chunkloader} ({@code wire_chunkloader}) backed by NeoForge's
 * official {@code TicketController} with server radius &amp; per-dimension active caps.
 */
public class WireChunkloaderBlock extends Block implements EntityBlock {

    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public WireChunkloaderBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false));
    }

    public static int lightLevelForState(BlockState state) {
        return state.hasProperty(ACTIVE) && state.getValue(ACTIVE) ? 9 : 0;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (context.getPlayer() != null && !context.getPlayer().getAbilities().instabuild && !context.getPlayer().hasPermissions(2)) {
            return null;
        }
        return defaultBlockState().setValue(ACTIVE, false);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireChunkloaderBlockEntity(pos, state);
    }
}

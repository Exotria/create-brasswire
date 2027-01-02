package com.exotria.createbrasswire.content.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Creative / Admin-only {@code Wired Admin Portal} ({@code wire_portal}).
 *
 * <p>Teleports stepping entities (or a wired {@code Target} on rising-edge {@code Trigger}) to
 * {@code DestPos (Vec3)}, strictly server-clamped by {@code admin.enableWirePortal} and
 * {@code admin.wirePortalMaxDistance}.
 */
public class WirePortalBlock extends Block implements EntityBlock {

    public WirePortalBlock(Properties properties) {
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

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        super.stepOn(level, pos, state, entity);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WirePortalBlockEntity portal) {
            portal.onEntityStep(entity);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WirePortalBlockEntity(pos, state);
    }
}

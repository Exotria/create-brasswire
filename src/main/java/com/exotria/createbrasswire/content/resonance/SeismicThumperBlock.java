package com.exotria.createbrasswire.content.resonance;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5B {@code Brass Seismic Thumper} ({@code seismic_thumper}).
 *
 * <p>Event-driven subsurface sonar thumper scanning for deterministic 3D Latent Resonant Veins
 * (plottable on the {@code Topographic Holo-Table}) and crystallizing them once when paired with
 * a tuned ultrasonic {@code WireSpeaker}.
 */
public class SeismicThumperBlock extends Block implements EntityBlock {

    public static final BooleanProperty VEIN_LOCKED = BooleanProperty.create("vein_locked");

    public SeismicThumperBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(VEIN_LOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(VEIN_LOCKED);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        if (!player.isShiftKeyDown() && level.getBlockEntity(pos) instanceof SeismicThumperBlockEntity be) {
            if (!level.isClientSide) {
                be.triggerManualThump(player);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SeismicThumperBlockEntity(pos, state);
    }
}

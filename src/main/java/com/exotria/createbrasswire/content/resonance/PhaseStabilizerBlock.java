package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5B {@code Harmonic Phase Stabilizer} ({@code phase_stabilizer}).
 *
 * <p>Tracks out-of-phase Harmonic Echoes (snapping them into physical {@code Phase Shards} &amp;
 * {@code Harmonic Filaments} via matching {@code WireSpeaker} ultrasound) and orchestrates the
 * repeatable, pausable 3-phase {@code Harmonic Leviathan} engineering encounter to crystallize a
 * {@code Phase Core}.
 */
public class PhaseStabilizerBlock extends Block implements EntityBlock {

    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public PhaseStabilizerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PhaseStabilizerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.PHASE_STABILIZER.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof PhaseStabilizerBlockEntity stabilizer) {
                stabilizer.serverTick();
            }
        };
    }
}

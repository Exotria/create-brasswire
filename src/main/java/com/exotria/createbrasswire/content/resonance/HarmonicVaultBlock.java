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
 * Priority 5B {@code Harmonic Vault} ({@code harmonic_vault}) — Tier 2–3 Acoustic Lockpicking vault.
 *
 * <p>Hums with a drifting ultrasonic chord ({@code TargetFreqHz}); sustaining the matching
 * frequency on a nearby {@code WireSpeaker} for 5 seconds resonates the vault open for rare
 * Tier 3 Precision Chips, Resonant Crystal Shards, and Makers Lore Punchcards.
 */
public class HarmonicVaultBlock extends Block implements EntityBlock {

    public static final BooleanProperty UNLOCKED = BooleanProperty.create("unlocked");

    public HarmonicVaultBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(UNLOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(UNLOCKED);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HarmonicVaultBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.HARMONIC_VAULT.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof HarmonicVaultBlockEntity vault) {
                vault.serverTick();
            }
        };
    }
}

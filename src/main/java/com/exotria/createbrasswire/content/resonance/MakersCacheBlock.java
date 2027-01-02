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
 * Priority 5B {@code Makers Supply Cache} ({@code makers_cache}) — Tier 1–2 Logic Lock puzzle chest.
 *
 * <p>Exposes two live drifting outputs ({@code A}, {@code B}) and an etched {@code Formula} plate;
 * holding the live matching result on {@code UnlockIn} for 5 seconds pops the cache open for
 * stamped Brass Punchcards, chips, and Resonant Dust, permanently silencing its sector beacon.
 */
public class MakersCacheBlock extends Block implements EntityBlock {

    public static final BooleanProperty UNLOCKED = BooleanProperty.create("unlocked");

    public MakersCacheBlock(Properties properties) {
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
        return new MakersCacheBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.MAKERS_CACHE.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof MakersCacheBlockEntity cache) {
                cache.serverTick();
            }
        };
    }
}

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
 * Priority 5B compact {@code 1×1 Warden Heart Jar} ({@code warden_heart_jar}).
 *
 * <p>Acts as a wired Bio-Acoustic Transducer, a passive through-wall seismic motion sensor
 * ({@code VibrationLevel}, {@code NearestPos}), and a {@code Holo-Table} seismic entity radar source.
 */
public class WardenHeartJarBlock extends Block implements EntityBlock {

    public static final BooleanProperty PULSING = BooleanProperty.create("pulsing");

    public WardenHeartJarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PULSING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PULSING);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WardenHeartJarBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.WARDEN_HEART_JAR.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof WardenHeartJarBlockEntity jar) {
                jar.serverTick();
            }
        };
    }
}

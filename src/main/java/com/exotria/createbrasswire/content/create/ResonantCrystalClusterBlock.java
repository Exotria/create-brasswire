package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IHarmonicFieldProvider;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Growing crystal node for the Modulo-Timed "Window Harvesting" loop.
 *
 * <p>Aligns for 60 ticks every 2400 ticks ({@code WorldTime % 2400 <= 60}). Manual breaking yields
 * standard shards; wiring {@code Brass Chronometer → Modulo(2400) → Less or Equal(60)} into the
 * cluster's {@code Harvest} input harvests Pristine Shards cleanly (doubled when adjacent to a Pure
 * Field Harmonic Dynamo).
 */
public class ResonantCrystalClusterBlock extends Block implements EntityBlock {

    public static final IntegerProperty AGE = IntegerProperty.create("age", 0, ResonantResourceLogic.MAX_CLUSTER_AGE);
    public static final BooleanProperty ALIGNED = BooleanProperty.create("aligned");

    private static final VoxelShape[] SHAPES = {
            Block.box(4, 0, 4, 12, 6, 12),
            Block.box(3, 0, 3, 13, 9, 13),
            Block.box(2, 0, 2, 14, 12, 14),
            Block.box(1, 0, 1, 15, 15, 15)
    };

    public ResonantCrystalClusterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AGE, 0).setValue(ALIGNED, false));
    }

    public static int lightLevelForState(BlockState state) {
        int age = state.hasProperty(AGE) ? state.getValue(AGE) : 0;
        boolean aligned = state.hasProperty(ALIGNED) && state.getValue(ALIGNED);
        if (age >= ResonantResourceLogic.MAX_CLUSTER_AGE) {
            return aligned ? 12 : 6;
        }
        return 2 + age;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE, ALIGNED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int age = Math.max(0, Math.min(SHAPES.length - 1, state.getValue(AGE)));
        return SHAPES[age];
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(AGE) < ResonantResourceLogic.MAX_CLUSTER_AGE;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int age = state.getValue(AGE);
        if (age >= ResonantResourceLogic.MAX_CLUSTER_AGE) {
            return;
        }
        boolean fieldBoosted = hasActiveAdjacentField(level, pos);
        float chance = fieldBoosted ? 0.60f : 0.25f;
        if (random.nextFloat() < chance) {
            boolean aligned = ResonantResourceLogic.isWindowAligned(level.getGameTime());
            BlockState next = state.setValue(AGE, age + 1).setValue(ALIGNED, aligned);
            level.setBlock(pos, next, Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(pos) instanceof ResonantCrystalClusterBlockEntity be) {
                be.refreshMatureOutput();
            }
        }
    }

    static boolean hasActiveAdjacentField(Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            if (!level.isLoaded(neighbor)) {
                continue;
            }
            IHarmonicFieldProvider provider = BrasswireCapabilities.resolveHarmonicField(level, neighbor, dir.getOpposite());
            if (provider != null && provider.getFieldState().isActive()) {
                return true;
            }
        }
        return false;
    }

    static boolean hasPureAdjacentField(Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            if (!level.isLoaded(neighbor)) {
                continue;
            }
            IHarmonicFieldProvider provider = BrasswireCapabilities.resolveHarmonicField(level, neighbor, dir.getOpposite());
            if (provider != null && provider.getFieldState().pureField()) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ResonantCrystalClusterBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide || type != ModBlockEntities.RESONANT_CRYSTAL_CLUSTER.get()) {
            return null;
        }
        return (lvl, p, st, be) -> {
            if (be instanceof ResonantCrystalClusterBlockEntity cluster) {
                cluster.serverTick();
            }
        };
    }
}

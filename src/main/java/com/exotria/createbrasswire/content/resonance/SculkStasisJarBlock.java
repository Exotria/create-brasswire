package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5B Stage-2 {@code Sculk-Stasis Bell Jar} ({@code sculk_stasis_jar}).
 *
 * <p>Right-click with a {@code Bottled Storm-Charge} or {@code Sonic Charge} to prime the stasis
 * field. Sustaining a 12 Hz infrasonic {@code WireSpeaker} wave near a Warden collapses it cleanly
 * into a compact {@code 1×1 Warden Heart Jar}.
 */
public class SculkStasisJarBlock extends Block implements EntityBlock {

    public static final BooleanProperty PRIMED = BooleanProperty.create("primed");

    public SculkStasisJarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PRIMED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PRIMED);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        if ((stack.is(ModItems.BOTTLED_STORM_CHARGE.get()) || stack.is(ModItems.SONIC_CHARGE.get()))
                && level.getBlockEntity(pos) instanceof SculkStasisJarBlockEntity be) {
            if (!level.isClientSide && be.primeJar(player, stack)) {
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SculkStasisJarBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.SCULK_STASIS_JAR.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof SculkStasisJarBlockEntity jar) {
                jar.serverTick();
            }
        };
    }
}

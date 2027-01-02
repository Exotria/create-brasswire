package com.exotria.createbrasswire.content.weather;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
 * Priority 6 {@code Atmospheric Lightning Harvester & Storm Battery} ({@code lightning_harvester}).
 *
 * <p>Brass Tesla spire harvesting atmospheric storm charge during thunderstorms; right-click with
 * a Glass Bottle (or automate via funnels/hoppers) to draw a {@code Bottled Storm-Charge}.
 */
public class LightningHarvesterBlock extends Block implements EntityBlock {

    public static final BooleanProperty CHARGED = BooleanProperty.create("charged");

    public LightningHarvesterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CHARGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGED);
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
        if (stack.is(Items.GLASS_BOTTLE)
                && level.getBlockEntity(pos) instanceof LightningHarvesterBlockEntity be) {
            if (!level.isClientSide && be.tryBottleByHand(player, stack)) {
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LightningHarvesterBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.LIGHTNING_HARVESTER.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof LightningHarvesterBlockEntity lh) {
                lh.serverTick();
            }
        };
    }
}

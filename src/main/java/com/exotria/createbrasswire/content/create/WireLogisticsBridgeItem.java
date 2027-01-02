package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.BrasswireItemDocs;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBlockItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Custom {@link LogisticallyLinkedBlockItem} for {@link WireLogisticsBridgeBlock} that preserves
 * Create Stock Link / Stock Ticker network tuning while also supporting 3x3 multi-chip placement.
 */
public class WireLogisticsBridgeItem extends LogisticallyLinkedBlockItem {

    public WireLogisticsBridgeItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockPos clickedPos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        ItemStack stack = context.getItemInHand();

        // Try adding a tuned chip into an existing WireLogisticsBridgeBlock on clickedPos or adjacentPos
        if (tryAddIntoExisting(level, clickedPos, null, context.getClickLocation(), stack, player)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        BlockPos adjPos = clickedPos.relative(clickedFace);
        if (tryAddIntoExisting(level, adjPos, clickedFace, context.getClickLocation(), stack, player)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // Otherwise let LogisticallyLinkedBlockItem handle tuning on Stock Links/Tickers or fresh placement
        return super.useOn(context);
    }

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        boolean placed = super.placeBlock(context, state);
        if (placed && !context.getLevel().isClientSide) {
            BlockPos pos = context.getClickedPos();
            if (context.getLevel().getBlockEntity(pos) instanceof WireLogisticsBridgeBlockEntity logBe) {
                int slot = ChipGridGeometry.getEmptyPlacementSlot(
                        state.getValue(AbstractWireBlock.FACE),
                        state.getValue(AbstractWireBlock.FACING),
                        0,
                        pos,
                        context.getClickLocation()
                );
                if (slot < 0) slot = 4;
                logBe.initInitialSlot(slot, context.getItemInHand());
                if (context.getPlayer() != null) {
                    logBe.setSlotOwner(slot, context.getPlayer().getUUID());
                }
            }
        }
        return placed;
    }

    private boolean tryAddIntoExisting(
            Level level,
            BlockPos targetPos,
            @Nullable Direction requiredFace,
            net.minecraft.world.phys.Vec3 clickLoc,
            ItemStack stack,
            @Nullable Player player
    ) {
        if (player != null && player.isShiftKeyDown()) return false;
        BlockState state = level.getBlockState(targetPos);
        if (!state.is(this.getBlock())) return false;
        if (requiredFace != null && !ChipGridGeometry.matchesClickedSurface(state, requiredFace)) return false;
        if (!(level.getBlockEntity(targetPos) instanceof WireLogisticsBridgeBlockEntity logBe)) return false;
        int emptySlot = ChipGridGeometry.getEmptyPlacementSlot(
                state.getValue(AbstractWireBlock.FACE),
                state.getValue(AbstractWireBlock.FACING),
                logBe.getOccupiedMask(),
                targetPos,
                clickLoc
        );
        if (emptySlot < 0) return false;
        if (!level.isClientSide) {
            if (!logBe.addChipSlot(emptySlot, stack)) return false;
            if (player != null) {
                logBe.setSlotOwner(emptySlot, player.getUUID());
            }
            if (player == null || !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            level.playSound(null, targetPos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.85f, 1.15f);
        }
        return true;
    }
}

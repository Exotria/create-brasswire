package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipBlockItem;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * 3x3 compact surface Create wireless Redstone Link bridge block (up to 9 independent frequencies per face).
 */
public class WireRedstoneLinkBlock extends AbstractWireBlock {

    public WireRedstoneLinkBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireRedstoneLinkBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide) return null;
        return type == ModBlockEntities.WIRE_REDSTONE_LINK.get()
                ? (lvl, pos, st, be) -> ((WireRedstoneLinkBlockEntity) be).serverTick()
                : null;
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult
    ) {
        if (stack.getItem() instanceof WiringToolItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // Let holding another WireRedstoneLink chip item place a new chip into an empty 3x3 cell
        if (stack.getItem() instanceof ChipBlockItem cbi && cbi.getBlock() == this) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!stack.isEmpty() && level.getBlockEntity(pos) instanceof WireRedstoneLinkBlockEntity linkBe) {
            int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
            if (!level.isClientSide) {
                boolean secondSlot = player.isShiftKeyDown();
                ItemStack copy = stack.copyWithCount(1);
                if (secondSlot) {
                    linkBe.setFrequencySecond(slot, copy);
                } else {
                    linkBe.setFrequencyFirst(slot, copy);
                }
                player.displayClientMessage(
                        Component.literal("Chip #" + (slot + 1) + " Freq Slot " + (secondSlot ? "2" : "1")
                                + " set to " + copy.getHoverName().getString()),
                        true
                );
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            ClientScreenOpener.openRedstoneLink(pos, slot);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

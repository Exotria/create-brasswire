package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.foundation.block.IBE;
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
 * 3x3 compact surface Create 6.0 Stock/Logistics Network bridge block (up to 9 independent stock chips per face).
 */
public class WireLogisticsBridgeBlock extends AbstractWireBlock implements IBE<WireLogisticsBridgeBlockEntity> {

    public WireLogisticsBridgeBlock(Properties properties) {
        super(properties);
    }

    @Override
    public Class<WireLogisticsBridgeBlockEntity> getBlockEntityClass() {
        return WireLogisticsBridgeBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends WireLogisticsBridgeBlockEntity> getBlockEntityType() {
        return ModBlockEntities.WIRE_LOGISTICS_BRIDGE.get();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireLogisticsBridgeBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide) return null;
        return type == ModBlockEntities.WIRE_LOGISTICS_BRIDGE.get()
                ? (lvl, pos, st, be) -> ((WireLogisticsBridgeBlockEntity) be).serverTick()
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
        if (stack.getItem() instanceof WiringToolItem || stack.getItem() instanceof WireLogisticsBridgeItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!stack.isEmpty() && level.getBlockEntity(pos) instanceof WireLogisticsBridgeBlockEntity logBe) {
            int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
            if (!level.isClientSide) {
                ItemStack filter = stack.copyWithCount(1);
                logBe.setFilterItem(slot, filter);
                player.displayClientMessage(
                        Component.literal("Chip #" + (slot + 1) + " Stock Filter set to " + filter.getHoverName().getString()),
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
            ClientScreenOpener.openLogisticsBridge(pos, slot);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * 3x3 compact surface circuit block hosting up to 9 independent chips of any mix of
 * {@link ChipSlotKind#GATE}, {@link ChipSlotKind#CONSTANT}, {@link ChipSlotKind#BUTTON},
 * and {@link ChipSlotKind#INDICATOR} on a single block face.
 *
 * <p>Only 12 BlockStates exist (FACE x FACING); per-slot occupancy and per-function/per-state
 * textures are rendered via NeoForge {@code ModelData} + {@code ChipGridBakedModel}.
 */
public class WireGateBlock extends AbstractWireBlock {

    public WireGateBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireGateBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide) {
            return null;
        }
        return type == ModBlockEntities.WIRE_GATE.get()
                ? (lvl, pos, st, be) -> ((WireGateBlockEntity) be).serverTick()
                : null;
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!(level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe)) {
            return InteractionResult.PASS;
        }
        int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
        if (!boardBe.isSlotOccupied(slot)) {
            return InteractionResult.PASS;
        }
        ChipSlotKind kind = boardBe.getSlot(slot).getKind();
        switch (kind) {
            case GATE -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openGatePicker(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case CONSTANT -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openConstantValue(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case BUTTON -> {
                if (!level.isClientSide) {
                    if (player.isShiftKeyDown()) {
                        boolean toggle = boardBe.toggleButtonMode(slot);
                        player.displayClientMessage(
                                Component.translatable(toggle
                                        ? "message.create_brasswire.button_mode_toggle"
                                        : "message.create_brasswire.button_mode_momentary"),
                                true
                        );
                    } else {
                        boolean on = boardBe.pressButton(slot);
                        level.playSound(
                                null, pos,
                                on ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                                SoundSource.BLOCKS, 0.5f, on ? 1.15f : 0.9f
                        );
                    }
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case INDICATOR -> {
                return InteractionResult.PASS;
            }
        }
        return InteractionResult.PASS;
    }
}

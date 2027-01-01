package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Interactive momentary/toggle wire button. Shift-right-click switches between Momentary and Toggle modes.
 */
public class WireButtonBlock extends AbstractWireBlock {

    public WireButtonBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireButtonBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WireButtonBlockEntity buttonBe) {
            if (player.isShiftKeyDown()) {
                boolean toggleMode = buttonBe.toggleMode();
                player.displayClientMessage(
                        Component.translatable(toggleMode
                                ? "message.create_brasswire.button_mode_toggle"
                                : "message.create_brasswire.button_mode_momentary"),
                        true
                );
            } else {
                boolean nowActive = buttonBe.press();
                level.playSound(
                        null,
                        pos,
                        nowActive ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                        SoundSource.BLOCKS,
                        0.4f,
                        nowActive ? 1.1f : 0.9f
                );
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResult onToolgunConfigure(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WireButtonBlockEntity buttonBe) {
            boolean toggleMode = buttonBe.toggleMode();
            player.displayClientMessage(
                    Component.translatable(toggleMode
                            ? "message.create_brasswire.button_mode_toggle"
                            : "message.create_brasswire.button_mode_momentary"),
                    true
            );
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

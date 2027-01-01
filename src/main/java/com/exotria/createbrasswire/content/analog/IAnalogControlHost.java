package com.exotria.createbrasswire.content.analog;

import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

/**
 * Shared block-entity host contract for direct-drag analog inputs.
 *
 * <p>Implemented by 3x3 {@code WireGateBlockEntity} panels (delegating per-slot to
 * {@link IAnalogControlSlot} modules) as well as future full-block cockpit controls
 * ({@code Brass Throttle Lever}, {@code Brass Panel Slider}).
 */
public interface IAnalogControlHost {

    boolean isAnalogControlSlot(int slot);

    @Nullable
    AnalogControlSpec getAnalogControlSpec(int slot);

    double getAnalogControlValue(int slot);

    default boolean isAnalogControlLocked(int slot) {
        return false;
    }

    default boolean canDirectDrag(int slot, Player player) {
        return isAnalogControlSlot(slot) && !isAnalogControlLocked(slot);
    }

    void setAnalogControlValue(int slot, double value, boolean isDragRelease, @Nullable ServerPlayer sender);

    default void setClientDragPreview(int slot, double value) {}

    boolean applyAnalogControlConfig(
            int slot,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            @Nullable ServerPlayer sender
    );

    default com.exotria.createbrasswire.core.analog.ControlHardwareModifiers getAnalogHardwareModifiers(int slot) {
        return com.exotria.createbrasswire.core.analog.ControlHardwareModifiers.NONE;
    }

    default boolean isAnalogGuardClosed(int slot) {
        return false;
    }

    default boolean applyAnalogControlConfig(
            int slot,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            com.exotria.createbrasswire.core.analog.ControlHardwareModifiers modifiers,
            @Nullable ServerPlayer sender
    ) {
        return applyAnalogControlConfig(slot, min, max, step, defaultValue, centerDetent, label, sender);
    }

    BlockPos getBlockPos();
}

package com.exotria.createbrasswire.content.analog;

import com.exotria.createbrasswire.content.gate.module.ChipModuleHost;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/**
 * Optional capability sub-interface for {@code ChipSlotModule} implementations that expose
 * direct-drag analog controls (sliders, levers, rotary selectors) on a 3x3 Brasswire panel.
 */
public interface IAnalogControlSlot {

    AnalogControlSpec getAnalogSpec(ChipModuleHost host, int slotIndex);

    double getAnalogValue();

    default boolean isAnalogLocked() {
        return false;
    }

    void setAnalogValue(
            ChipModuleHost host,
            int slotIndex,
            double value,
            boolean isDragRelease,
            @Nullable ServerPlayer sender
    );

    default void setClientDragPreview(ChipModuleHost host, int slotIndex, double value) {}

    boolean applyAnalogConfig(
            ChipModuleHost host,
            int slotIndex,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            @Nullable ServerPlayer sender
    );

    default com.exotria.createbrasswire.core.analog.ControlHardwareModifiers getHardwareModifiers() {
        return com.exotria.createbrasswire.core.analog.ControlHardwareModifiers.NONE;
    }

    default boolean isGuardClosed() {
        return false;
    }

    default boolean applyAnalogConfig(
            ChipModuleHost host,
            int slotIndex,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            com.exotria.createbrasswire.core.analog.ControlHardwareModifiers modifiers,
            @Nullable ServerPlayer sender
    ) {
        return applyAnalogConfig(host, slotIndex, min, max, step, defaultValue, centerDetent, label, sender);
    }
}

package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;

/**
 * 3x3 direct-drag {@code Micro-Lever} module (vertical cockpit throttle default).
 */
public final class MicroLeverSlotModule extends AbstractAnalogControlSlotModule {

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MICRO_LEVER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:micro_lever";
    }

    @Override
    protected AnalogControlSpec defaultHardwareSpec() {
        return AnalogControlSpec.defaultLever();
    }

    @Override
    protected String displayTypeName() {
        return "Micro-Lever";
    }

    @Override
    protected String positionSpriteKey(double normalized) {
        int idx = Math.max(0, Math.min(4, (int) Math.round(normalized * 4.0)));
        return "micro_lever_" + idx;
    }
}

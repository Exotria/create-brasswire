package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;

/**
 * 3x3 direct-drag {@code Micro-Rotary Selector} module (4-position stepped dial default).
 */
public final class MicroRotarySlotModule extends AbstractAnalogControlSlotModule {

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MICRO_ROTARY;
    }

    @Override
    public String catalogEntryId() {
        return "chip:micro_rotary";
    }

    @Override
    protected AnalogControlSpec defaultHardwareSpec() {
        return AnalogControlSpec.defaultRotary(4);
    }

    @Override
    protected String displayTypeName() {
        return "Micro-Rotary Selector";
    }

    @Override
    protected String positionSpriteKey(double normalized) {
        int idx = Math.max(0, Math.min(3, (int) Math.round(normalized * 3.0)));
        return "micro_rotary_" + idx;
    }
}

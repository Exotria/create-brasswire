package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;

/**
 * 3x3 direct-drag {@code Micro-Slider} module (continuous {@code 0..1} default).
 */
public final class MicroSliderSlotModule extends AbstractAnalogControlSlotModule {

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MICRO_SLIDER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:micro_slider";
    }

    @Override
    protected AnalogControlSpec defaultHardwareSpec() {
        return AnalogControlSpec.defaultSlider();
    }

    @Override
    protected String displayTypeName() {
        return "Micro-Slider";
    }

    @Override
    protected String positionSpriteKey(double normalized) {
        int idx = Math.max(0, Math.min(4, (int) Math.round(normalized * 4.0)));
        return "micro_slider_" + idx;
    }
}

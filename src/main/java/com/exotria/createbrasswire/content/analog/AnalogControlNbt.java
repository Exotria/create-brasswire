package com.exotria.createbrasswire.content.analog;

import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Schema-versioned NBT persistence helper shared by all direct-drag analog controls.
 *
 * <p>Missing or legacy fields safely fall back to the provided hardware preset so future schema
 * additions never corrupt existing saves or schematics.
 */
public final class AnalogControlNbt {

    public static final int SCHEMA_VERSION = 1;

    public static final String KEY_VERSION = "AnalogSpecVer";
    public static final String KEY_MIN = "AnalogMin";
    public static final String KEY_MAX = "AnalogMax";
    public static final String KEY_STEP = "AnalogStep";
    public static final String KEY_DEFAULT = "AnalogDefault";
    public static final String KEY_CENTER_DETENT = "AnalogDetent";
    public static final String KEY_STYLE = "AnalogStyle";
    public static final String KEY_DRAG_AXIS = "AnalogAxis";
    public static final String KEY_LABEL = "AnalogLabel";
    public static final String KEY_VALUE = "AnalogVal";

    private AnalogControlNbt() {}

    public static void save(CompoundTag tag, AnalogControlSpec spec, double value) {
        if (tag == null) {
            return;
        }
        AnalogControlSpec safe = spec == null ? AnalogControlSpec.defaultSlider() : spec;
        tag.putInt(KEY_VERSION, SCHEMA_VERSION);
        tag.putDouble(KEY_MIN, safe.min());
        tag.putDouble(KEY_MAX, safe.max());
        tag.putDouble(KEY_STEP, safe.step());
        tag.putDouble(KEY_DEFAULT, safe.defaultValue());
        tag.putBoolean(KEY_CENTER_DETENT, safe.centerDetent());
        tag.putString(KEY_STYLE, safe.style().serializedName());
        tag.putString(KEY_DRAG_AXIS, safe.dragAxis().serializedName());
        tag.putString(KEY_LABEL, safe.label());
        tag.putDouble(KEY_VALUE, safe.quantize(value));
    }

    public static AnalogControlSpec loadSpec(CompoundTag tag, AnalogControlSpec fallback) {
        AnalogControlSpec base = fallback == null ? AnalogControlSpec.defaultSlider() : fallback;
        if (tag == null) {
            return base;
        }
        double min = tag.contains(KEY_MIN, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(KEY_MIN) : base.min();
        double max = tag.contains(KEY_MAX, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(KEY_MAX) : base.max();
        double step = tag.contains(KEY_STEP, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(KEY_STEP) : base.step();
        double def = tag.contains(KEY_DEFAULT, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(KEY_DEFAULT) : base.defaultValue();
        boolean detent = tag.contains(KEY_CENTER_DETENT, Tag.TAG_ANY_NUMERIC)
                ? tag.getBoolean(KEY_CENTER_DETENT)
                : base.centerDetent();
        AnalogControlSpec.ControlStyle style = tag.contains(KEY_STYLE, Tag.TAG_STRING)
                ? AnalogControlSpec.ControlStyle.byName(tag.getString(KEY_STYLE))
                : base.style();
        AnalogControlSpec.DragAxis axis = tag.contains(KEY_DRAG_AXIS, Tag.TAG_STRING)
                ? AnalogControlSpec.DragAxis.byName(tag.getString(KEY_DRAG_AXIS))
                : base.dragAxis();
        String label = tag.contains(KEY_LABEL, Tag.TAG_STRING) ? tag.getString(KEY_LABEL) : base.label();
        return new AnalogControlSpec(min, max, step, def, detent, style, axis, label);
    }

    public static double loadValue(CompoundTag tag, AnalogControlSpec spec) {
        AnalogControlSpec safe = spec == null ? AnalogControlSpec.defaultSlider() : spec;
        if (tag == null || !tag.contains(KEY_VALUE, Tag.TAG_ANY_NUMERIC)) {
            return safe.defaultValue();
        }
        return safe.quantize(tag.getDouble(KEY_VALUE));
    }
}

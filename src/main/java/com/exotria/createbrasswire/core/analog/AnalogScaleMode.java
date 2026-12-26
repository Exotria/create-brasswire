package com.exotria.createbrasswire.core.analog;

/**
 * Mapping mode between continuous numeric wire signals and integer Minecraft Redstone strength (0-15).
 */
public enum AnalogScaleMode {
    /** Exact 1:1 integer pass-through clamped to [0, 15]. */
    RAW_0_15("raw_0_15"),
    /** Normalized 0.0..1.0 <-> 0..15. */
    NORMALIZED_0_1("normalized_0_1"),
    /** Custom [min, max] <-> 0..15 linear mapping. */
    CUSTOM_RANGE("custom_range");

    private final String serializedName;

    AnalogScaleMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public AnalogScaleMode next() {
        AnalogScaleMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static AnalogScaleMode byName(String name) {
        if (name == null) {
            return RAW_0_15;
        }
        for (AnalogScaleMode mode : values()) {
            if (mode.serializedName.equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return RAW_0_15;
    }
}

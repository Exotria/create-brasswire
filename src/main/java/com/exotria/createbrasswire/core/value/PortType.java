package com.exotria.createbrasswire.core.value;

/**
 * Signal type carried by a wire port.
 */
public enum PortType {
    NUMBER("number", 0xD9A441),
    STRING("string", 0x22D3EE),
    VECTOR("vector", 0x34D399),
    ITEM_FILTER("item_filter", 0xF59E0B),
    LOG_BUFFER("log_buffer", 0xEF4444),
    TARGET("target", 0xA855F7),
    ANY("any", 0xE2E8F0);

    private final String serializedName;
    private final int colorRgb;

    PortType(String serializedName, int colorRgb) {
        this.serializedName = serializedName;
        this.colorRgb = colorRgb;
    }

    public String serializedName() {
        return serializedName;
    }

    public int colorRgb() {
        return colorRgb;
    }

    /**
     * Checks whether a source port of {@code this} type can connect to a target input port of {@code targetType}.
     */
    public boolean isCompatibleWith(PortType targetType) {
        if (this == targetType || this == ANY || targetType == ANY) {
            return true;
        }
        // Keep wiring strictly typed across all domain types; only allow NUMBER -> STRING
        // so numeric readouts can plug directly into string displays without an extra converter.
        return this == NUMBER && targetType == STRING;
    }

    public WireValue defaultValue() {
        return switch (this) {
            case NUMBER, ANY -> WireValue.ZERO;
            case STRING -> WireValue.EMPTY_STRING;
            case VECTOR -> WireValue.ZERO_VECTOR;
            case ITEM_FILTER -> WireValue.EMPTY_ITEM_FILTER;
            case LOG_BUFFER -> WireValue.EMPTY_LOG_BUFFER;
            case TARGET -> WireValue.EMPTY_TARGET;
        };
    }

    public static PortType byName(String name) {
        if (name == null) {
            return NUMBER;
        }
        for (PortType value : values()) {
            if (value.serializedName.equalsIgnoreCase(name)) {
                return value;
            }
        }
        return NUMBER;
    }
}

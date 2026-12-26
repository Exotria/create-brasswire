package com.exotria.createbrasswire.core.value;

/**
 * Signal type carried by a wire port.
 */
public enum PortType {
    NUMBER("number", 0x4ADE80),
    STRING("string", 0xFBBF24),
    VECTOR("vector", 0x38BDF8),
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
        // Numbers can implicitly feed string inputs (formatted compactly) and vectors can feed string/number length
        // if explicit coercion is desired; keep strict wiring for NUMBER/STRING/VECTOR except NUMBER -> STRING.
        return this == NUMBER && targetType == STRING;
    }

    public WireValue defaultValue() {
        return switch (this) {
            case NUMBER, ANY -> WireValue.ZERO;
            case STRING -> WireValue.EMPTY_STRING;
            case VECTOR -> WireValue.ZERO_VECTOR;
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

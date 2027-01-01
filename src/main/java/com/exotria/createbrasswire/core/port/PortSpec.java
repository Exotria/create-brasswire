package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Objects;

/**
 * Declarative specification of a single named input or output port on a wire node.
 */
public record PortSpec(
        String id,
        String displayName,
        PortDirection direction,
        PortType type,
        WireValue defaultValue,
        boolean advanced
) {
    public PortSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(type, "type");
        displayName = displayName == null || displayName.isEmpty() ? id : displayName;
        defaultValue = defaultValue == null ? type.defaultValue() : defaultValue;
    }

    /** Backwards-compatible 5-arg constructor for core (Simple-mode) ports. */
    public PortSpec(
            String id,
            String displayName,
            PortDirection direction,
            PortType type,
            WireValue defaultValue
    ) {
        this(id, displayName, direction, type, defaultValue, false);
    }

    /** Returns a copy of this port marked as an Advanced-mode secondary port. */
    public PortSpec asAdvanced() {
        return advanced ? this : new PortSpec(id, displayName, direction, type, defaultValue, true);
    }

    public static PortSpec input(String id, PortType type) {
        return new PortSpec(id, id, PortDirection.INPUT, type, type.defaultValue());
    }

    public static PortSpec input(String id, PortType type, WireValue defaultValue) {
        return new PortSpec(id, id, PortDirection.INPUT, type, defaultValue);
    }

    public static PortSpec numberInput(String id, double defaultValue) {
        return new PortSpec(id, id, PortDirection.INPUT, PortType.NUMBER, WireValue.ofNumber(defaultValue));
    }

    public static PortSpec numberInput(String id) {
        return numberInput(id, 0.0);
    }

    public static PortSpec stringInput(String id) {
        return new PortSpec(id, id, PortDirection.INPUT, PortType.STRING, WireValue.EMPTY_STRING);
    }

    public static PortSpec vectorInput(String id) {
        return new PortSpec(id, id, PortDirection.INPUT, PortType.VECTOR, WireValue.ZERO_VECTOR);
    }

    public static PortSpec targetInput(String id) {
        return new PortSpec(id, id, PortDirection.INPUT, PortType.TARGET, WireValue.EMPTY_TARGET);
    }

    public static PortSpec itemFilterInput(String id) {
        return new PortSpec(id, id, PortDirection.INPUT, PortType.ITEM_FILTER, WireValue.EMPTY_ITEM_FILTER);
    }

    public static PortSpec logBufferInput(String id) {
        return new PortSpec(id, id, PortDirection.INPUT, PortType.LOG_BUFFER, WireValue.EMPTY_LOG_BUFFER);
    }

    public static PortSpec anyInput(String id) {
        return new PortSpec(id, id, PortDirection.INPUT, PortType.ANY, WireValue.ZERO);
    }

    public static PortSpec output(String id, PortType type) {
        return new PortSpec(id, id, PortDirection.OUTPUT, type, type.defaultValue());
    }

    public static PortSpec numberOutput(String id) {
        return output(id, PortType.NUMBER);
    }

    public static PortSpec stringOutput(String id) {
        return output(id, PortType.STRING);
    }

    public static PortSpec vectorOutput(String id) {
        return output(id, PortType.VECTOR);
    }

    public static PortSpec targetOutput(String id) {
        return output(id, PortType.TARGET);
    }

    public static PortSpec itemFilterOutput(String id) {
        return output(id, PortType.ITEM_FILTER);
    }

    public static PortSpec logBufferOutput(String id) {
        return output(id, PortType.LOG_BUFFER);
    }

    public static PortSpec anyOutput(String id) {
        return output(id, PortType.ANY);
    }
}

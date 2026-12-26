package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;
import java.util.Map;

/**
 * Core contract implemented by every Brasswire block entity and contraption actor.
 */
public interface WireNode {

    List<PortSpec> getPorts();

    WireValue getOutputValue(String portId);

    Map<String, WireConnection> getInputConnections();

    /**
     * Returns the last cached value received on {@code inputPortId} (used when remote source is unloaded).
     */
    WireValue getCachedInputValue(String inputPortId);

    /**
     * Updates the cached value for {@code inputPortId}.
     */
    void setCachedInputValue(String inputPortId, WireValue value);

    /**
     * Optional per-port constant override when no wire is connected (may return null).
     */
    WireValue getConstantOverride(String inputPortId);

    /**
     * Evaluates this node given resolved input values. Returns true if any output value changed.
     */
    boolean evaluate(WireEvaluationContext context);

    default PortSpec findPort(String portId, PortDirection direction) {
        for (PortSpec spec : getPorts()) {
            if (spec.direction() == direction && spec.id().equals(portId)) {
                return spec;
            }
        }
        return null;
    }

    default boolean hasOutputPort(String portId) {
        return findPort(portId, PortDirection.OUTPUT) != null;
    }

    default boolean hasInputPort(String portId) {
        return findPort(portId, PortDirection.INPUT) != null;
    }
}

package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Evaluation context passed to {@link WireNode#evaluate(WireEvaluationContext)} during propagation.
 */
public interface WireEvaluationContext {

    long currentTick();

    /**
     * Returns the resolved value for an input port (connected value -> cached unloaded value -> constant override -> port default).
     */
    WireValue getInput(String inputPortId);

    /**
     * Returns true if {@code inputPortId} currently has a wire connection.
     */
    boolean isConnected(String inputPortId);

    /**
     * Returns true if {@code inputPortId} has a wire connection whose source chunk is currently unloaded.
     */
    boolean isSourceUnloaded(String inputPortId);

    /**
     * Returns true if any wired input port on this node points into a currently unloaded chunk.
     */
    default boolean hasAnyUnloadedInput() {
        return false;
    }

    /**
     * Schedules this node to be evaluated again on the next tick (used by timers, smoothers, delays, PIDs).
     */
    void requestNextTick();
}

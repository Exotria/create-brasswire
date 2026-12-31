package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Map;

/**
 * Execution context provided to each {@link WireGateOp} during evaluation.
 */
public final class GateEvalContext {
    private final WireEvaluationContext wireContext;
    private final GateState state;
    private final Map<String, WireValue> outputSink;
    private final int maxDelayTicks;
    private final int maxStringLength;

    public GateEvalContext(
            WireEvaluationContext wireContext,
            GateState state,
            Map<String, WireValue> outputSink,
            int maxDelayTicks,
            int maxStringLength
    ) {
        this.wireContext = wireContext;
        this.state = state;
        this.outputSink = outputSink;
        this.maxDelayTicks = Math.max(1, maxDelayTicks);
        this.maxStringLength = Math.max(16, maxStringLength);
    }

    public long currentTick() {
        return wireContext.currentTick();
    }

    public WireValue input(String portId) {
        return wireContext.getInput(portId);
    }

    public double num(String portId) {
        return input(portId).asNumber();
    }

    public boolean bool(String portId) {
        return input(portId).asBoolean();
    }

    public String str(String portId) {
        return input(portId).asString();
    }

    public Vec3d vec(String portId) {
        return input(portId).asVector();
    }

    public boolean isConnected(String portId) {
        return wireContext.isConnected(portId);
    }

    public boolean isSourceUnloaded(String portId) {
        return wireContext.isSourceUnloaded(portId);
    }

    public boolean hasAnyUnloadedInput() {
        return wireContext.hasAnyUnloadedInput();
    }

    public GateState state() {
        return state;
    }

    public int maxDelayTicks() {
        return maxDelayTicks;
    }

    public int maxStringLength() {
        return maxStringLength;
    }

    public void requestNextTick() {
        wireContext.requestNextTick();
    }

    public void out(String portId, WireValue value) {
        outputSink.put(portId, value == null ? WireValue.ZERO : value);
    }

    public void outNumber(String portId, double value) {
        outputSink.put(portId, WireValue.ofNumber(value));
    }

    public void outBool(String portId, boolean value) {
        outputSink.put(portId, WireValue.ofBoolean(value));
    }

    public void outString(String portId, String value) {
        outputSink.put(portId, WireValue.ofString(value, maxStringLength));
    }

    public void outVector(String portId, Vec3d vec) {
        outputSink.put(portId, WireValue.ofVector(vec));
    }
}

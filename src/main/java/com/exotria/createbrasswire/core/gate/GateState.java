package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java persistent state bag for stateful gates (latches, counters, delays, smoothers, PIDs).
 */
public final class GateState {
    private final Map<String, Double> doubles = new LinkedHashMap<>();
    private final Map<String, Long> longs = new LinkedHashMap<>();
    private final Map<String, Boolean> booleans = new LinkedHashMap<>();
    private final Map<String, WireValue> values = new LinkedHashMap<>();
    private final Deque<WireValue> delayBuffer = new ArrayDeque<>();

    public double getDouble(String key, double def) {
        return doubles.getOrDefault(key, def);
    }

    public void putDouble(String key, double value) {
        doubles.put(key, WireValue.sanitize(value));
    }

    public long getLong(String key, long def) {
        return longs.getOrDefault(key, def);
    }

    public void putLong(String key, long value) {
        longs.put(key, value);
    }

    public boolean getBoolean(String key, boolean def) {
        return booleans.getOrDefault(key, def);
    }

    public void putBoolean(String key, boolean value) {
        booleans.put(key, value);
    }

    public WireValue getValue(String key, WireValue def) {
        return values.getOrDefault(key, def);
    }

    public void putValue(String key, WireValue value) {
        if (value == null) {
            values.remove(key);
        } else {
            values.put(key, value);
        }
    }

    public Deque<WireValue> delayBuffer() {
        return delayBuffer;
    }

    public Map<String, Double> allDoubles() {
        return Collections.unmodifiableMap(doubles);
    }

    public Map<String, Long> allLongs() {
        return Collections.unmodifiableMap(longs);
    }

    public Map<String, Boolean> allBooleans() {
        return Collections.unmodifiableMap(booleans);
    }

    public Map<String, WireValue> allValues() {
        return Collections.unmodifiableMap(values);
    }

    public boolean isEmpty() {
        return doubles.isEmpty() && longs.isEmpty() && booleans.isEmpty() && values.isEmpty() && delayBuffer.isEmpty();
    }

    /**
     * Returns a copy containing only keys rendered or inspected on the client (currently PID needle,
     * saturation, and Auto-Tune suggestion fields). All server-only integrators, delay ring buffers,
     * and held {@code LogBuffer} values are omitted to keep {@code getUpdateTag()} packets lean.
     */
    public GateState copyClientVisibleState(String gateId) {
        GateState out = new GateState();
        if (!PidControllerMath.GATE_ID.equals(gateId)) {
            return out;
        }
        copyDoubleIfPresent(out, PidControllerMath.KEY_NEEDLE);
        copyBooleanIfPresent(out, PidControllerMath.KEY_SATURATED);
        copyLongIfPresent(out, PidControllerMath.KEY_TUNE_STATUS);
        copyDoubleIfPresent(out, PidControllerMath.KEY_TUNE_KP);
        copyDoubleIfPresent(out, PidControllerMath.KEY_TUNE_KI);
        copyDoubleIfPresent(out, PidControllerMath.KEY_TUNE_KD);
        return out;
    }

    private void copyDoubleIfPresent(GateState out, String key) {
        Double v = doubles.get(key);
        if (v != null) {
            out.putDouble(key, v);
        }
    }

    private void copyLongIfPresent(GateState out, String key) {
        Long v = longs.get(key);
        if (v != null) {
            out.putLong(key, v);
        }
    }

    private void copyBooleanIfPresent(GateState out, String key) {
        Boolean v = booleans.get(key);
        if (v != null) {
            out.putBoolean(key, v);
        }
    }

    public void clear() {
        doubles.clear();
        longs.clear();
        booleans.clear();
        values.clear();
        delayBuffer.clear();
    }
}

package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.HashMap;
import java.util.Map;

/**
 * Pure-Java 1-tick pulse stretcher for Live Inspect and {@code Trace / Inspect} debugging.
 *
 * <p>Because inspection and trace packets stream at {@code 5 Hz} (every 4 ticks), a 1-tick
 * ({@code 50 ms}) rising pulse can assert and clear between network snapshots. {@code PulseCatcher}
 * samples active subscribed ports every server tick with zero allocations when steady, latching
 * any {@code false -> true} edge (or transient non-empty burst) for {@link #HOLD_TICKS} ticks
 * ({@code 0.5 s}) so players always see a crisp {@code ⚡} flash pip.
 */
public final class PulseCatcher {

    /** Stretch duration for transient pulses: 10 ticks = 0.5 seconds at 20 TPS. */
    public static final int HOLD_TICKS = 10;
    public static final String PULSE_PIP = " ⚡";

    private static final class Entry {
        boolean lastActive;
        long latchedUntilTick = Long.MIN_VALUE;
        String latchedText = "1";
    }

    private final Map<String, Entry> entries = new HashMap<>();

    /**
     * Records a single tick sample for {@code key}. Any rising edge ({@code false -> true})
     * latches the formatted value for {@link #HOLD_TICKS} ticks.
     */
    public void sample(String key, WireValue value, long currentTick) {
        if (key == null) {
            return;
        }
        boolean active = value != null && value.asBoolean();
        Entry e = entries.computeIfAbsent(key, k -> new Entry());
        if (active && !e.lastActive) {
            e.latchedUntilTick = currentTick + HOLD_TICKS;
            e.latchedText = value.formatCompact();
        } else if (active && currentTick <= e.latchedUntilTick) {
            e.latchedText = value.formatCompact();
        }
        e.lastActive = active;
    }

    /**
     * Samples a stringified primary/edge value (for {@code TraceSessionManager} nodes/edges).
     * Treats transitions from falsy ({@code "0"}, {@code "0.0"}, {@code ""}, {@code "false"})
     * to truthy as a catchable pulse edge.
     */
    public void sampleText(String key, String compactValue, long currentTick) {
        if (key == null) {
            return;
        }
        boolean active = isTruthyCompact(compactValue);
        Entry e = entries.computeIfAbsent(key, k -> new Entry());
        if (active && !e.lastActive) {
            e.latchedUntilTick = currentTick + HOLD_TICKS;
            e.latchedText = compactValue == null || compactValue.isEmpty() ? "1" : compactValue;
        } else if (active && currentTick <= e.latchedUntilTick) {
            e.latchedText = compactValue == null || compactValue.isEmpty() ? "1" : compactValue;
        }
        e.lastActive = active;
    }

    /** Returns {@code true} if {@code key} is currently within its stretched pulse flash window. */
    public boolean isPulsing(String key, long currentTick) {
        Entry e = entries.get(key);
        return e != null && currentTick <= e.latchedUntilTick;
    }

    /**
     * Formats {@code liveValue} for HUD/inspector display, substituting the latched peak value and
     * appending {@link #PULSE_PIP} when a brief pulse recently fired.
     */
    public String formatWithPulse(String key, WireValue liveValue, long currentTick) {
        String base = liveValue == null ? "0" : liveValue.formatCompact();
        Entry e = entries.get(key);
        if (e == null || currentTick > e.latchedUntilTick) {
            return base;
        }
        boolean liveActive = liveValue != null && liveValue.asBoolean();
        if (!liveActive) {
            return e.latchedText + PULSE_PIP;
        }
        return base + PULSE_PIP;
    }

    /** Formats a stringified trace value with the stretched pulse pip when recently pulsed. */
    public String formatTextWithPulse(String key, String liveText, long currentTick) {
        String base = liveText == null ? "" : liveText;
        Entry e = entries.get(key);
        if (e == null || currentTick > e.latchedUntilTick) {
            return base;
        }
        if (!isTruthyCompact(base)) {
            return e.latchedText + PULSE_PIP;
        }
        return base + PULSE_PIP;
    }

    public void clear() {
        entries.clear();
    }

    public static boolean isTruthyCompact(String s) {
        if (s == null || s.isBlank()) {
            return false;
        }
        String t = s.trim();
        if ("0".equals(t) || "0.0".equals(t) || "-0".equals(t) || "-0.0".equals(t)
                || "false".equalsIgnoreCase(t) || "[]".equals(t) || "(0, 0, 0)".equals(t)
                || "∅".equals(t)) {
            return false;
        }
        try {
            double v = Double.parseDouble(t);
            return Double.isFinite(v) && Math.abs(v) > 1e-9;
        } catch (NumberFormatException ignored) {
            return true;
        }
    }
}

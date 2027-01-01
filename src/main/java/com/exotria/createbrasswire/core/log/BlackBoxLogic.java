package com.exotria.createbrasswire.core.log;

import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;

/**
 * Pure-Java edge-triggered recording logic, Auto-Watch channel handling, and port schema for the
 * decoupled {@code Black-Box Logger} 3x3 panel chip.
 *
 * <p>Kept strictly free of Minecraft/NeoForge imports for fast headless JUnit testing.
 */
public final class BlackBoxLogic {

    public static final int MAX_AUTO_WATCH_CHANNELS = 4;
    public static final int MIN_CAPACITY = 8;
    public static final int DEFAULT_CAPACITY = 32;
    public static final int MAX_CAPACITY = LogBuffer.MAX_ENTRIES;
    public static final int MAX_WATCH_LABEL_LEN = 48;

    public static final List<String> DEFAULT_WATCH_LABELS = List.of(
            "Fault 1", "Fault 2", "Fault 3", "Fault 4"
    );
    public static final byte DEFAULT_WATCH_SEVERITY = LogBuffer.SEVERITY_WARN;

    public static final List<PortSpec> MANUAL_PORTS = List.of(
            PortSpec.numberInput("Trigger", 0.0),
            PortSpec.stringInput("Message"),
            PortSpec.numberInput("Severity", 0.0),
            PortSpec.numberInput("Clear", 0.0),
            PortSpec.logBufferOutput("Log"),
            PortSpec.stringOutput("LastEntry"),
            PortSpec.numberOutput("EntryCount"),
            PortSpec.numberOutput("HasCrit"),
            PortSpec.numberOutput("NewLogEntry")
    );

    public static final List<PortSpec> AUTO_WATCH_PORTS = List.of(
            PortSpec.numberInput("Trigger", 0.0),
            PortSpec.stringInput("Message"),
            PortSpec.numberInput("Severity", 0.0),
            PortSpec.numberInput("Clear", 0.0),
            PortSpec.numberInput("Fault_1", 0.0),
            PortSpec.numberInput("Fault_2", 0.0),
            PortSpec.numberInput("Fault_3", 0.0),
            PortSpec.numberInput("Fault_4", 0.0),
            PortSpec.logBufferOutput("Log"),
            PortSpec.stringOutput("LastEntry"),
            PortSpec.numberOutput("EntryCount"),
            PortSpec.numberOutput("HasCrit"),
            PortSpec.numberOutput("NewLogEntry")
    );

    public record StepResult(
            LogBuffer buffer,
            boolean appendedAny,
            boolean cleared,
            boolean nextPrevTrigger,
            boolean nextPrevClear,
            boolean[] nextPrevFaults
    ) {}

    private BlackBoxLogic() {}

    public static List<PortSpec> portsFor(boolean autoWatchEnabled) {
        return autoWatchEnabled ? AUTO_WATCH_PORTS : MANUAL_PORTS;
    }

    public static int clampCapacity(int capacity) {
        return Math.max(MIN_CAPACITY, Math.min(MAX_CAPACITY, capacity));
    }

    public static byte clampSeverity(double raw) {
        double safe = Double.isFinite(raw) ? raw : 0.0;
        int rounded = (int) Math.round(safe);
        return (byte) Math.max(LogBuffer.SEVERITY_INFO, Math.min(LogBuffer.SEVERITY_CRIT, rounded));
    }

    public static String sanitizeWatchLabel(String raw, int channelIndex) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            int idx = Math.max(0, Math.min(MAX_AUTO_WATCH_CHANNELS - 1, channelIndex));
            return DEFAULT_WATCH_LABELS.get(idx);
        }
        return WireValue.truncateString(trimmed, MAX_WATCH_LABEL_LEN);
    }

    public static LogBuffer trimToCapacity(LogBuffer buffer, int capacity) {
        if (buffer == null || buffer.isEmpty()) {
            return LogBuffer.EMPTY;
        }
        int cap = clampCapacity(capacity);
        if (buffer.size() <= cap) {
            return buffer;
        }
        List<LogBuffer.LogEntry> entries = buffer.entries();
        return LogBuffer.of(entries.subList(entries.size() - cap, entries.size()));
    }

    public static LogBuffer appendBounded(
            LogBuffer current,
            int capacity,
            long tick,
            int severity,
            String message
    ) {
        LogBuffer base = current == null ? LogBuffer.EMPTY : current;
        String safeMsg = (message == null || message.isBlank()) ? "Event" : message;
        return trimToCapacity(base.append(tick, severity, safeMsg), capacity);
    }

    /**
     * Evaluates one zero-idle-cost step of the Black-Box Logger:
     * <ol>
     *     <li>Rising edge on {@code Clear} wipes the ring buffer.</li>
     *     <li>Rising edge on {@code Trigger} appends {@code Message} at {@code Severity}.</li>
     *     <li>When Auto-Watch is enabled, rising edges on {@code Fault_1..Fault_4} append their
     *         configured watch labels and severities in channel order.</li>
     * </ol>
     */
    public static StepResult evaluateStep(
            LogBuffer current,
            int capacity,
            long tick,
            boolean triggerHigh,
            boolean prevTriggerHigh,
            String message,
            double severityRaw,
            boolean clearHigh,
            boolean prevClearHigh,
            boolean autoWatchEnabled,
            boolean[] faultHighs,
            boolean[] prevFaultHighs,
            String[] watchLabels,
            byte[] watchSeverities
    ) {
        LogBuffer buf = trimToCapacity(current, capacity);
        boolean cleared = false;
        boolean appendedAny = false;

        if (clearHigh && !prevClearHigh && !buf.isEmpty()) {
            buf = LogBuffer.EMPTY;
            cleared = true;
        }

        if (triggerHigh && !prevTriggerHigh) {
            String msg = (message == null || message.isBlank()) ? "Event" : message;
            buf = appendBounded(buf, capacity, tick, clampSeverity(severityRaw), msg);
            appendedAny = true;
        }

        boolean[] nextPrevFaults = new boolean[MAX_AUTO_WATCH_CHANNELS];
        for (int i = 0; i < MAX_AUTO_WATCH_CHANNELS; i++) {
            boolean high = faultHighs != null && i < faultHighs.length && faultHighs[i];
            boolean prevHigh = prevFaultHighs != null && i < prevFaultHighs.length && prevFaultHighs[i];
            if (autoWatchEnabled && high && !prevHigh) {
                String label = (watchLabels != null && i < watchLabels.length) ? watchLabels[i] : "";
                byte sev = (watchSeverities != null && i < watchSeverities.length)
                        ? clampSeverity(watchSeverities[i])
                        : DEFAULT_WATCH_SEVERITY;
                buf = appendBounded(buf, capacity, tick, sev, sanitizeWatchLabel(label, i));
                appendedAny = true;
            }
            nextPrevFaults[i] = high;
        }

        return new StepResult(buf, appendedAny, cleared, triggerHigh, clearHigh, nextPrevFaults);
    }

    public static final int[] CAPACITY_PRESETS = {16, 32, 48, 64};

    public static int nextCapacityPreset(int current) {
        for (int i = 0; i < CAPACITY_PRESETS.length; i++) {
            if (current < CAPACITY_PRESETS[i]) {
                return CAPACITY_PRESETS[i];
            }
            if (current == CAPACITY_PRESETS[i]) {
                return CAPACITY_PRESETS[(i + 1) % CAPACITY_PRESETS.length];
            }
        }
        return CAPACITY_PRESETS[0];
    }

    public static String severityBadge(byte severity) {
        if (severity >= LogBuffer.SEVERITY_CRIT) {
            return "CRT";
        }
        if (severity == LogBuffer.SEVERITY_WARN) {
            return "WRN";
        }
        return "INF";
    }

    public static byte nextSeverity(byte severity) {
        if (severity <= LogBuffer.SEVERITY_INFO) {
            return LogBuffer.SEVERITY_WARN;
        }
        if (severity == LogBuffer.SEVERITY_WARN) {
            return LogBuffer.SEVERITY_CRIT;
        }
        return LogBuffer.SEVERITY_INFO;
    }

    /** Returns entries with {@code severity >= minSeverity}, ordered newest-first for the log viewer. */
    public static List<LogBuffer.LogEntry> filterEntriesNewestFirst(LogBuffer buffer, int minSeverity) {
        if (buffer == null || buffer.isEmpty()) {
            return List.of();
        }
        List<LogBuffer.LogEntry> entries = buffer.entries();
        List<LogBuffer.LogEntry> result = new java.util.ArrayList<>(entries.size());
        for (int i = entries.size() - 1; i >= 0; i--) {
            LogBuffer.LogEntry entry = entries.get(i);
            if (entry != null && entry.severity() >= minSeverity) {
                result.add(entry);
            }
        }
        return List.copyOf(result);
    }
}

package com.exotria.createbrasswire.core.value;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable pure-Java ring buffer carried by {@link PortType#LOG_BUFFER} wires (emitted by
 * {@code Black-Box Logger} and {@code Player Telemetry Link}, consumed by {@code WireScreen}
 * and {@code Topographic Holo-Table}).
 *
 * <p>Hard-capped at {@link #MAX_ENTRIES} timestamped entries and {@link #MAX_MESSAGE_LENGTH} chars
 * per entry so packet and NBT sizes stay tightly bounded with zero idle tick cost.
 */
public final class LogBuffer {

    public static final int MAX_ENTRIES = 64;
    public static final int MAX_MESSAGE_LENGTH = 128;

    public static final byte SEVERITY_INFO = 0;
    public static final byte SEVERITY_WARN = 1;
    public static final byte SEVERITY_CRIT = 2;

    public static final LogBuffer EMPTY = new LogBuffer(List.of());

    public record LogEntry(long tick, byte severity, String message) {
        public LogEntry {
            severity = (byte) Math.max(SEVERITY_INFO, Math.min(SEVERITY_CRIT, severity));
            message = WireValue.truncateString(Objects.requireNonNullElse(message, ""), MAX_MESSAGE_LENGTH);
        }
    }

    private final List<LogEntry> entries;

    private LogBuffer(List<LogEntry> entries) {
        this.entries = entries;
    }

    public static LogBuffer of(List<LogEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return EMPTY;
        }
        int start = Math.max(0, entries.size() - MAX_ENTRIES);
        List<LogEntry> trimmed = new ArrayList<>(entries.size() - start);
        for (int i = start; i < entries.size(); i++) {
            LogEntry e = entries.get(i);
            if (e != null) {
                trimmed.add(e);
            }
        }
        return trimmed.isEmpty() ? EMPTY : new LogBuffer(List.copyOf(trimmed));
    }

    public LogBuffer append(long tick, int severity, String message) {
        LogEntry entry = new LogEntry(tick, (byte) severity, message);
        int keep = Math.min(entries.size(), MAX_ENTRIES - 1);
        int start = entries.size() - keep;
        List<LogEntry> next = new ArrayList<>(keep + 1);
        for (int i = start; i < entries.size(); i++) {
            next.add(entries.get(i));
        }
        next.add(entry);
        return new LogBuffer(List.copyOf(next));
    }

    public List<LogEntry> entries() {
        return entries;
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    public LogEntry latest() {
        return entries.isEmpty() ? null : entries.get(entries.size() - 1);
    }

    public String latestMessage() {
        LogEntry last = latest();
        return last == null ? "" : last.message();
    }

    public boolean hasCrit() {
        for (LogEntry e : entries) {
            if (e.severity() >= SEVERITY_CRIT) {
                return true;
            }
        }
        return false;
    }

    public String formatCompact() {
        if (entries.isEmpty()) {
            return "0 logs";
        }
        String last = latestMessage();
        if (last.length() > 24) {
            last = last.substring(0, 21) + "...";
        }
        return "[" + entries.size() + "] " + last;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof LogBuffer other && entries.equals(other.entries));
    }

    @Override
    public int hashCode() {
        return entries.hashCode();
    }

    @Override
    public String toString() {
        return "LogBuffer{size=" + entries.size() + "}";
    }
}

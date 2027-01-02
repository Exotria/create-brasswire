package com.exotria.createbrasswire.core.logistics;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.value.MatchSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pure-Java parsing, clamping, grace-period, and authorization helpers shared by Create 6.0
 * Logistics, Redstone Link, Packager Route Writer, and Schematicannon bridges.
 */
public final class CreateBridgeLogic {

    public static final int WORLD_LOAD_GRACE_TICKS = 20;
    public static final int MAX_MANIFEST_ENTRIES = 16;
    public static final int MAX_REQUEST_COUNT = 256;
    public static final int MAX_PACKAGER_ADDRESS_LENGTH = 64;
    public static final int MAX_BRIDGE_LINK_DISTANCE = 32;

    public record ManifestEntry(MatchSpec spec, int count) {}

    private CreateBridgeLogic() {}

    /**
     * Parses a multi-item logistics manifest separated by {@code ;}, {@code ,}, or newlines.
     * Supports {@code id=N}, {@code id xN}, and {@code namespace:path:N} count suffixes.
     */
    public static List<ManifestEntry> parseManifest(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String[] segments = raw.split("[;,\r\n]+");
        List<ManifestEntry> entries = new ArrayList<>();
        for (String segment : segments) {
            if (entries.size() >= MAX_MANIFEST_ENTRIES) {
                break;
            }
            String trimmed = segment.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            ManifestEntry parsed = parseManifestSegment(trimmed);
            if (parsed != null && !parsed.spec().isEmpty()) {
                entries.add(parsed);
            }
        }
        return List.copyOf(entries);
    }

    private static ManifestEntry parseManifestSegment(String trimmed) {
        int eqIdx = trimmed.lastIndexOf('=');
        if (eqIdx > 0) {
            String body = trimmed.substring(0, eqIdx).trim();
            String countStr = trimmed.substring(eqIdx + 1).trim();
            Integer count = tryParsePositiveInt(countStr);
            if (count != null) {
                return buildEntry(body, count);
            }
        }

        // Check for a second ':' followed purely by digits (e.g., minecraft:iron_ingot:32)
        int firstColon = trimmed.indexOf(':');
        int lastColon = trimmed.lastIndexOf(':');
        if (firstColon >= 0 && lastColon > firstColon) {
            String tail = trimmed.substring(lastColon + 1).trim();
            Integer count = tryParsePositiveInt(tail);
            if (count != null) {
                return buildEntry(trimmed.substring(0, lastColon).trim(), count);
            }
        }

        MatchSpec spec = MatchSpec.parse(trimmed);
        if (spec.isEmpty()) {
            return null;
        }
        int clampedCount = clampCount(spec.count() > 0 ? spec.count() : 1);
        MatchSpec normalized = spec.isTag()
                ? MatchSpec.ofTag(spec.id(), clampedCount)
                : MatchSpec.ofItem(spec.id(), clampedCount);
        return new ManifestEntry(normalized, clampedCount);
    }

    private static ManifestEntry buildEntry(String rawId, int rawCount) {
        if (rawId == null || rawId.isBlank()) {
            return null;
        }
        int clamped = clampCount(rawCount);
        boolean isTag = rawId.startsWith("#");
        String idBody = isTag ? rawId.substring(1).trim() : rawId.trim();
        MatchSpec spec = isTag
                ? MatchSpec.ofTag(idBody, clamped)
                : MatchSpec.ofItem(idBody, clamped);
        return spec.isEmpty() ? null : new ManifestEntry(spec, clamped);
    }

    private static Integer tryParsePositiveInt(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return null;
            }
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ignored) {
            return MAX_REQUEST_COUNT;
        }
    }

    private static int clampCount(int raw) {
        return Math.max(1, Math.min(MAX_REQUEST_COUNT, raw));
    }

    /** Returns true while inside the initial 20-tick world-load grace window. */
    public static boolean isInGracePeriod(long loadedAtTick, long currentTick) {
        return loadedAtTick >= 0L
                && currentTick >= loadedAtTick
                && (currentTick - loadedAtTick) < WORLD_LOAD_GRACE_TICKS;
    }

    /** Strips control characters, trims, and clamps a Create Packager address string. */
    public static String sanitizePackagerAddress(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= 0x20 && c != 0x7F) {
                sb.append(c);
            }
        }
        String cleaned = sb.toString().trim();
        if (cleaned.length() > MAX_PACKAGER_ADDRESS_LENGTH) {
            cleaned = cleaned.substring(0, MAX_PACKAGER_ADDRESS_LENGTH).trim();
        }
        return cleaned;
    }

    /** Normalizes a Schematicannon enum state name to lowercase {@code running}, {@code paused}, or {@code stopped}. */
    public static String formatSchematicannonStatus(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            return "stopped";
        }
        String lower = rawState.trim().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "running" -> "running";
            case "paused" -> "paused";
            default -> "stopped";
        };
    }

    /** Clamps a floating-point progress ratio safely into {@code [0.0, 1.0]}. */
    public static double clampProgress(float raw) {
        if (!Float.isFinite(raw)) {
            return 0.0;
        }
        if (raw < 0.0f) {
            return 0.0;
        }
        if (raw > 1.0f) {
            return 1.0;
        }
        return raw;
    }

    /** Returns true when a bridge is authorized to request items from a Create stock network. */
    public static boolean isLockedNetworkAuthorized(boolean locked, UUID networkOwner, UUID bridgeOwner) {
        if (!locked) {
            return true;
        }
        return networkOwner != null && networkOwner.equals(bridgeOwner);
    }

    /** Returns true if a non-zero relative link offset lies within {@link #MAX_BRIDGE_LINK_DISTANCE} blocks. */
    public static boolean isBridgeLinkWithinRange(GridPos offset) {
        if (offset == null || offset.isZero()) {
            return false;
        }
        double maxSq = (double) MAX_BRIDGE_LINK_DISTANCE * MAX_BRIDGE_LINK_DISTANCE;
        return offset.distSqr(GridPos.ZERO) <= maxSq;
    }
}

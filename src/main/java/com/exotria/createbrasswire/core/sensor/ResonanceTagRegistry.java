package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java {@code O(1)} per-dimension spatial registry backing {@code Resonance Tag}
 * ({@code chip:resonance_tag}) and {@code Tag Sensor} ({@code chip:tag_sensor}).
 *
 * <p>Avoids broad chunk/entity scanning completely while supporting stationary blocks, moving
 * Create contraptions, and Sable airships via world-projected {@link Vec3d} coordinates.
 */
public final class ResonanceTagRegistry {

    public static final double MIN_RADIUS = 0.5;
    public static final double MAX_RADIUS = 32.0;
    public static final double DEFAULT_RADIUS = 8.0;

    public static final int[] TAG_COLOR_RGB = {
            0xE8B54A, // 0: Brass Gold
            0x4CE0D8, // 1: Phosphor Cyan
            0x5AE68A, // 2: Signal Emerald
            0xF26868, // 3: Caution Coral
            0xC080F0, // 4: Resonance Violet
            0xF5E064, // 5: Bright Amber
            0x66B8F2, // 6: Sky Azure
            0xECEFF4  // 7: Crisp Ivory
    };

    public record TagRecord(
            NodeAddr addr,
            String tagName,
            int colorIndex,
            Vec3d worldPos
    ) {}

    public record QueryResult(
            boolean detected,
            int matchCount,
            double closestDistance,
            Vec3d closestWorldPos
    ) {
        public static final QueryResult NONE = new QueryResult(false, 0, 0.0, Vec3d.ZERO);
    }

    private static final Map<String, Map<NodeAddr, TagRecord>> BY_DIMENSION = new ConcurrentHashMap<>();

    private ResonanceTagRegistry() {}

    public static int clampColorIndex(int raw) {
        return Math.floorMod(raw, TAG_COLOR_RGB.length);
    }

    public static int colorRgbForIndex(int index) {
        return TAG_COLOR_RGB[clampColorIndex(index)];
    }

    public static double clampRadius(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_RADIUS;
        }
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, raw));
    }

    public static String normalizeTag(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.length() > 32 ? trimmed.substring(0, 32) : trimmed;
    }

    public static void registerOrUpdate(
            String dimensionId,
            NodeAddr addr,
            String tagName,
            int colorIndex,
            Vec3d worldPos
    ) {
        if (dimensionId == null || dimensionId.isEmpty() || addr == null || worldPos == null) {
            return;
        }
        String cleanTag = normalizeTag(tagName);
        if (cleanTag.isEmpty()) {
            unregister(dimensionId, addr);
            return;
        }
        BY_DIMENSION
                .computeIfAbsent(dimensionId, k -> new ConcurrentHashMap<>())
                .put(addr, new TagRecord(addr, cleanTag, clampColorIndex(colorIndex), worldPos));
    }

    public static void unregister(String dimensionId, NodeAddr addr) {
        if (dimensionId == null || addr == null) {
            return;
        }
        Map<NodeAddr, TagRecord> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap != null) {
            dimMap.remove(addr);
        }
    }

    public static void clearDimension(String dimensionId) {
        if (dimensionId != null) {
            BY_DIMENSION.remove(dimensionId);
        }
    }

    public static void clearAll() {
        BY_DIMENSION.clear();
    }

    /**
     * Queries all active {@code Resonance Tag}s in {@code dimensionId} within {@code radiusBlocks}
     * matching {@code matchTag} (case-insensitive; blank = any tag when {@code matchColor >= 0})
     * and {@code matchColor} ({@code < 0} = any color).
     */
    public static QueryResult queryNearest(
            String dimensionId,
            NodeAddr excludeSelf,
            Vec3d sensorWorldPos,
            String matchTag,
            int matchColor,
            double radiusBlocks
    ) {
        if (dimensionId == null || sensorWorldPos == null) {
            return QueryResult.NONE;
        }
        Map<NodeAddr, TagRecord> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null || dimMap.isEmpty()) {
            return QueryResult.NONE;
        }

        String filterTag = normalizeTag(matchTag);
        boolean filterByColor = matchColor >= 0;
        int targetColor = filterByColor ? clampColorIndex(matchColor) : -1;
        if (filterTag.isEmpty() && !filterByColor) {
            return QueryResult.NONE;
        }

        double rad = clampRadius(radiusBlocks);
        double radSq = rad * rad;

        int matches = 0;
        double bestDistSq = Double.POSITIVE_INFINITY;
        Vec3d bestPos = Vec3d.ZERO;

        for (TagRecord rec : dimMap.values()) {
            if (excludeSelf != null && excludeSelf.equals(rec.addr())) {
                continue;
            }
            if (!filterTag.isEmpty() && !filterTag.equalsIgnoreCase(rec.tagName())) {
                continue;
            }
            if (filterByColor && rec.colorIndex() != targetColor) {
                continue;
            }
            double dx = rec.worldPos().x() - sensorWorldPos.x();
            double dy = rec.worldPos().y() - sensorWorldPos.y();
            double dz = rec.worldPos().z() - sensorWorldPos.z();
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq <= radSq) {
                matches++;
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    bestPos = rec.worldPos();
                }
            }
        }

        if (matches == 0) {
            return QueryResult.NONE;
        }
        return new QueryResult(true, matches, Math.sqrt(bestDistSq), bestPos);
    }
}

package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Pure-Java event-driven registry backing {@code Hull / Perimeter Breach Detector}
 * ({@code chip:breach_detector}).
 *
 * <p>Operates at {@code 0} polling TPS while stationary: NeoForge {@code BlockEvent.BreakEvent}
 * and {@code ExplosionEvent.Detonate} invoke {@link #notifyBreach} only when a block is actually
 * broken or detonated, matching registered detectors within their configured radius.
 */
public final class BreachDetectorRegistry {

    public static final double MIN_RADIUS = 2.0;
    public static final double MAX_RADIUS = 24.0;
    public static final double DEFAULT_RADIUS = 8.0;

    public record Listener(
            NodeAddr addr,
            Vec3d worldPos,
            double radiusBlocks,
            Consumer<List<Vec3d>> onBreaches
    ) {}

    private static final Map<String, Map<NodeAddr, Listener>> BY_DIMENSION = new ConcurrentHashMap<>();

    private BreachDetectorRegistry() {}

    public static double clampRadius(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_RADIUS;
        }
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, raw));
    }

    public static void registerOrUpdate(
            String dimensionId,
            NodeAddr addr,
            Vec3d worldPos,
            double radiusBlocks,
            Consumer<Vec3d> onBreach
    ) {
        if (onBreach == null) {
            return;
        }
        registerBatchOrUpdate(dimensionId, addr, worldPos, radiusBlocks, hits -> {
            for (Vec3d hit : hits) {
                onBreach.accept(hit);
            }
        });
    }

    public static void registerBatchOrUpdate(
            String dimensionId,
            NodeAddr addr,
            Vec3d worldPos,
            double radiusBlocks,
            Consumer<List<Vec3d>> onBreaches
    ) {
        if (dimensionId == null || dimensionId.isEmpty() || addr == null || worldPos == null || onBreaches == null) {
            return;
        }
        BY_DIMENSION
                .computeIfAbsent(dimensionId, k -> new ConcurrentHashMap<>())
                .put(addr, new Listener(addr, worldPos, clampRadius(radiusBlocks), onBreaches));
    }

    public static void unregister(String dimensionId, NodeAddr addr) {
        if (dimensionId == null || addr == null) {
            return;
        }
        Map<NodeAddr, Listener> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap != null) {
            dimMap.remove(addr);
        }
    }

    /**
     * Dispatches a single breach at {@code breachWorldPos} to every registered detector in
     * {@code dimensionId} whose radius covers that coordinate. Returns count of notified detectors.
     */
    public static int notifyBreach(String dimensionId, Vec3d breachWorldPos) {
        if (dimensionId == null || breachWorldPos == null) {
            return 0;
        }
        return notifyBreaches(dimensionId, List.of(breachWorldPos));
    }

    /**
     * Dispatches a batch of breached block coordinates (e.g. from a multi-block explosion) to every
     * registered detector in {@code dimensionId}, passing each detector only the subset within its
     * radius in a single callback. Returns count of notified detectors.
     */
    public static int notifyBreaches(String dimensionId, java.util.Collection<Vec3d> breachWorldPositions) {
        if (dimensionId == null || breachWorldPositions == null || breachWorldPositions.isEmpty()) {
            return 0;
        }
        Map<NodeAddr, Listener> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null || dimMap.isEmpty()) {
            return 0;
        }

        record PendingDispatch(Consumer<List<Vec3d>> callback, List<Vec3d> hits) {}
        List<PendingDispatch> matched = null;
        for (Listener listener : dimMap.values()) {
            double r = listener.radiusBlocks();
            double rSq = r * r;
            List<Vec3d> hitsForListener = null;
            for (Vec3d breachWorldPos : breachWorldPositions) {
                if (breachWorldPos == null) {
                    continue;
                }
                double dx = breachWorldPos.x() - listener.worldPos().x();
                double dy = breachWorldPos.y() - listener.worldPos().y();
                double dz = breachWorldPos.z() - listener.worldPos().z();
                if (dx * dx + dy * dy + dz * dz <= rSq) {
                    if (hitsForListener == null) {
                        hitsForListener = new ArrayList<>();
                    }
                    hitsForListener.add(breachWorldPos);
                }
            }
            if (hitsForListener != null) {
                if (matched == null) {
                    matched = new ArrayList<>();
                }
                matched.add(new PendingDispatch(listener.onBreaches(), hitsForListener));
            }
        }
        if (matched == null) {
            return 0;
        }
        for (PendingDispatch pd : matched) {
            pd.callback().accept(pd.hits());
        }
        return matched.size();
    }

    public static boolean hasListenersInDimension(String dimensionId) {
        if (dimensionId == null) {
            return false;
        }
        Map<NodeAddr, Listener> dimMap = BY_DIMENSION.get(dimensionId);
        return dimMap != null && !dimMap.isEmpty();
    }

    public static void clearDimension(String dimensionId) {
        if (dimensionId != null) {
            BY_DIMENSION.remove(dimensionId);
        }
    }

    public static void clearAll() {
        BY_DIMENSION.clear();
    }
}

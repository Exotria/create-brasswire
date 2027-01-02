package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * Pure-Java per-dimension event-driven acoustic bus backing {@code Wired Sculk Acoustic Sensor}
 * ({@code wire_sculk_sensor}).
 *
 * <p>Delivers Vanilla {@code GameEvent} vibrations and Brasswire inaudible Infrasound/Ultrasound
 * pings to registered sensors within range, invoking an optional Wool-occlusion check callback
 * before activating each listener.
 */
public final class SculkAcousticRegistry {

    public record Listener(
            NodeAddr addr,
            Vec3d worldPos,
            double radiusBlocks,
            Consumer<SculkAcousticLogic.AcousticEvent> onHear
    ) {}

    private static final Map<String, Map<NodeAddr, Listener>> BY_DIMENSION = new ConcurrentHashMap<>();

    private SculkAcousticRegistry() {}

    public static void registerOrUpdate(
            String dimensionId,
            NodeAddr addr,
            Vec3d worldPos,
            double radiusBlocks,
            Consumer<SculkAcousticLogic.AcousticEvent> onHear
    ) {
        if (dimensionId == null || dimensionId.isEmpty() || addr == null || worldPos == null || onHear == null) {
            return;
        }
        BY_DIMENSION
                .computeIfAbsent(dimensionId, k -> new ConcurrentHashMap<>())
                .put(addr, new Listener(addr, worldPos, SculkAcousticLogic.clampRadius(radiusBlocks), onHear));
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

    public static boolean hasListeners(String dimensionId) {
        if (dimensionId == null) {
            return false;
        }
        Map<NodeAddr, Listener> dimMap = BY_DIMENSION.get(dimensionId);
        return dimMap != null && !dimMap.isEmpty();
    }

    /**
     * Emits an acoustic event to all registered listeners in {@code dimensionId} within range
     * whose line-of-sight is not occluded (e.g. by Wool blocks via {@code occlusionTest}).
     */
    public static int emitAcoustic(
            String dimensionId,
            String soundName,
            Vec3d eventWorldPos,
            double frequencyHz,
            TargetRef source,
            double wardenHeartbeatHz,
            double wardenAgitation,
            BiPredicate<Vec3d, Vec3d> occlusionTest
    ) {
        if (dimensionId == null || eventWorldPos == null) {
            return 0;
        }
        Map<NodeAddr, Listener> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null || dimMap.isEmpty()) {
            return 0;
        }

        List<Listener> inRange = null;
        for (Listener listener : dimMap.values()) {
            double dx = eventWorldPos.x() - listener.worldPos().x();
            double dy = eventWorldPos.y() - listener.worldPos().y();
            double dz = eventWorldPos.z() - listener.worldPos().z();
            double r = listener.radiusBlocks();
            if (dx * dx + dy * dy + dz * dz <= r * r) {
                if (inRange == null) {
                    inRange = new ArrayList<>();
                }
                inRange.add(listener);
            }
        }
        if (inRange == null) {
            return 0;
        }

        int delivered = 0;
        for (Listener listener : inRange) {
            if (occlusionTest != null && occlusionTest.test(listener.worldPos(), eventWorldPos)) {
                continue;
            }
            double dx = eventWorldPos.x() - listener.worldPos().x();
            double dy = eventWorldPos.y() - listener.worldPos().y();
            double dz = eventWorldPos.z() - listener.worldPos().z();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            listener.onHear().accept(new SculkAcousticLogic.AcousticEvent(
                    soundName == null ? "" : soundName,
                    eventWorldPos,
                    dist,
                    frequencyHz,
                    source == null ? TargetRef.EMPTY : source,
                    wardenHeartbeatHz,
                    wardenAgitation
            ));
            delivered++;
        }
        return delivered;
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

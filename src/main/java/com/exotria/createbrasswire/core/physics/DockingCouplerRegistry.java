package com.exotria.createbrasswire.core.physics;

import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java per-dimension registry pairing facing {@code Electromagnetic Docking Couplers}
 * and bridging up to {@value DockingAndWinchMath#UMBILICAL_CHANNELS} typed {@code ANY} signals
 * cleanly across mated docks with zero synchronous recursion.
 */
public final class DockingCouplerRegistry {

    public record CouplerNode(
            NodeAddr addr,
            Vec3d worldPos,
            Vec3d worldNormal,
            boolean lockEnabled,
            TargetRef selfTarget,
            WireValue[] txChannels,
            Runnable onNotify
    ) {}

    public record DockMatch(
            boolean docked,
            NodeAddr partnerAddr,
            TargetRef partnerTarget,
            Vec3d partnerPos,
            double alignment,
            WireValue[] rxChannels
    ) {
        public static final DockMatch UNDOCKED = new DockMatch(
                false, null, TargetRef.EMPTY, Vec3d.ZERO, 0.0, emptyChannels());
    }

    private static final Map<String, Map<NodeAddr, CouplerNode>> BY_DIMENSION = new ConcurrentHashMap<>();

    private DockingCouplerRegistry() {}

    public static WireValue[] emptyChannels() {
        WireValue[] arr = new WireValue[DockingAndWinchMath.UMBILICAL_CHANNELS];
        Arrays.fill(arr, WireValue.ZERO);
        return arr;
    }

    public static void registerOrUpdate(
            String dimensionId,
            NodeAddr addr,
            Vec3d worldPos,
            Vec3d worldNormal,
            boolean lockEnabled,
            TargetRef selfTarget,
            WireValue[] txChannels,
            Runnable onNotify
    ) {
        if (dimensionId == null || dimensionId.isEmpty() || addr == null || worldPos == null || worldNormal == null) {
            return;
        }
        WireValue[] copy = emptyChannels();
        if (txChannels != null) {
            for (int i = 0; i < Math.min(copy.length, txChannels.length); i++) {
                copy[i] = txChannels[i] == null ? WireValue.ZERO : txChannels[i];
            }
        }
        Map<NodeAddr, CouplerNode> dimMap = BY_DIMENSION.computeIfAbsent(dimensionId, k -> new ConcurrentHashMap<>());
        CouplerNode prev = dimMap.get(addr);
        CouplerNode next = new CouplerNode(
                addr, worldPos, worldNormal, lockEnabled,
                selfTarget == null ? TargetRef.EMPTY : selfTarget,
                copy, onNotify
        );
        dimMap.put(addr, next);

        boolean txChanged = prev == null
                || prev.lockEnabled() != next.lockEnabled()
                || !Arrays.equals(prev.txChannels(), next.txChannels());
        if (txChanged) {
            notifyNearbyPartners(dimMap, next);
        }
    }

    public static void unregister(String dimensionId, NodeAddr addr) {
        if (dimensionId == null || addr == null) {
            return;
        }
        Map<NodeAddr, CouplerNode> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null) {
            return;
        }
        CouplerNode removed = dimMap.remove(addr);
        if (removed != null) {
            notifyNearbyPartners(dimMap, removed);
        }
    }

    /** Finds the best opposing partner within {@value DockingAndWinchMath#DOCK_MAX_GAP} blocks when both locks are active. */
    public static DockMatch resolveDock(String dimensionId, NodeAddr selfAddr) {
        if (dimensionId == null || selfAddr == null) {
            return DockMatch.UNDOCKED;
        }
        Map<NodeAddr, CouplerNode> dimMap = BY_DIMENSION.get(dimensionId);
        if (dimMap == null) {
            return DockMatch.UNDOCKED;
        }
        CouplerNode self = dimMap.get(selfAddr);
        if (self == null || !self.lockEnabled()) {
            return DockMatch.UNDOCKED;
        }

        double maxGapSq = DockingAndWinchMath.DOCK_MAX_GAP * DockingAndWinchMath.DOCK_MAX_GAP;
        CouplerNode best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        double bestAlign = 0.0;

        for (CouplerNode cand : dimMap.values()) {
            if (selfAddr.equals(cand.addr()) || !cand.lockEnabled()) {
                continue;
            }
            double dx = cand.worldPos().x() - self.worldPos().x();
            double dy = cand.worldPos().y() - self.worldPos().y();
            double dz = cand.worldPos().z() - self.worldPos().z();
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq > maxGapSq) {
                continue;
            }
            double align = DockingAndWinchMath.computeFaceAlignment(self.worldNormal(), cand.worldNormal());
            if (align < DockingAndWinchMath.DOCK_MIN_OPPOSING_DOT) {
                continue;
            }
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = cand;
                bestAlign = align;
            }
        }

        if (best == null) {
            return DockMatch.UNDOCKED;
        }
        return new DockMatch(true, best.addr(), best.selfTarget(), best.worldPos(), bestAlign, best.txChannels().clone());
    }

    private static void notifyNearbyPartners(Map<NodeAddr, CouplerNode> dimMap, CouplerNode source) {
        double notifyRangeSq = (DockingAndWinchMath.DOCK_MAX_GAP + 1.0) * (DockingAndWinchMath.DOCK_MAX_GAP + 1.0);
        for (CouplerNode peer : dimMap.values()) {
            if (source.addr().equals(peer.addr()) || peer.onNotify() == null) {
                continue;
            }
            double dx = peer.worldPos().x() - source.worldPos().x();
            double dy = peer.worldPos().y() - source.worldPos().y();
            double dz = peer.worldPos().z() - source.worldPos().z();
            if (dx * dx + dy * dy + dz * dz <= notifyRangeSq) {
                peer.onNotify().run();
            }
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
}

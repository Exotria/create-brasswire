package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.port.NodeEdgeAnchor.Surface;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java IC-style 3D brass terminal lug pin-rail layout solver for full {@code 16x16} blocks
 * and high-density multi-port faceplates (zero per-tick runtime cost; computed only on wire
 * connect/disconnect).
 *
 * <p>Implements the locked-in Priority 0 #4 full-block pin geometry rules:
 * <ul>
 *   <li><b>Corner Keep-Out Zones:</b> Reserves a {@code 2–3 px} dead zone at all four corners so
 *       lugs and cables never clip beveled block corners.</li>
 *   <li><b>Discrete 3D Terminal Lugs:</b> Places {@code 3} or {@code 4} evenly spaced protruding
 *       brass terminal lugs along the middle of each edge ({@code 12} or {@code 16} pins/face).</li>
 *   <li><b>Smart Side Selection + Non-Crossing Edge Sort:</b> Assigns each wire to an open lug on
 *       its best-aligned edge and sorts wires along each edge to eliminate "X" crossings.</li>
 *   <li><b>Perimeter Spillover Routing:</b> When the preferred edge is full, spills to the closest
 *       corner-adjacent lug on a neighboring edge with a {@code 1–2 px} perpendicular exit plus a
 *       staggered {@code 1 px}-stepped corner wrap waypoint toward the destination edge.</li>
 *   <li><b>Elevated Bus Overflow:</b> When all {@code 12–16} perimeter lugs are occupied, steps
 *       overflow cables out along the face normal into insulated elevated bus tiers ({@code +1.5 px}/tier).</li>
 * </ul>
 */
public final class PinRailLayout {

    /** Standard full 16x16 Brasswire block face: 3 lugs/edge (12 pins), 2.5px corner keep-out. */
    public static final PinRailSpec FULL_BLOCK_12 = new PinRailSpec(
            3,
            2.5 / 16.0,
            0.75 / 16.0,
            1.5 / 16.0,
            1.0 / 16.0,
            1.5 / 16.0,
            1.5 / 16.0,
            14.5 / 16.0
    );

    /** High-density 16x16 multi-port faceplate: 4 lugs/edge (16 pins), 2.5px corner keep-out. */
    public static final PinRailSpec FACEPLATE_16 = new PinRailSpec(
            4,
            2.5 / 16.0,
            0.75 / 16.0,
            1.5 / 16.0,
            1.0 / 16.0,
            1.5 / 16.0,
            1.5 / 16.0,
            14.5 / 16.0
    );

    /** The four edges of a 2D block face in counter-clockwise order. */
    public enum Edge {
        BOTTOM(0.0, -1.0, 1.0, 0.0),
        RIGHT(1.0, 0.0, 0.0, 1.0),
        TOP(0.0, 1.0, -1.0, 0.0),
        LEFT(-1.0, 0.0, 0.0, -1.0);

        final double outU;
        final double outV;
        final double tanU;
        final double tanV;

        Edge(double outU, double outV, double tanU, double tanV) {
            this.outU = outU;
            this.outV = outV;
            this.tanU = tanU;
            this.tanV = tanV;
        }

        public Edge nextCcw() {
            return values()[(ordinal() + 1) % 4];
        }

        public Edge prevCcw() {
            return values()[(ordinal() + 3) % 4];
        }

        public Edge opposite() {
            return values()[(ordinal() + 2) % 4];
        }
    }

    /**
     * Geometry specification (in block units, where {@code 1/16 = 1 px}) for a 16x16 pin rail.
     */
    public record PinRailSpec(
            int lugsPerEdge,
            double cornerKeepOut,
            double lugProtrusion,
            double spilloverExit,
            double spilloverStagger,
            double busTierStep,
            double depthLow,
            double depthHigh
    ) {
        public PinRailSpec {
            lugsPerEdge = Math.max(1, Math.min(6, lugsPerEdge));
            cornerKeepOut = Math.max(0.0, Math.min(0.4, cornerKeepOut));
            lugProtrusion = Math.max(0.0, lugProtrusion);
            spilloverExit = Math.max(0.0, spilloverExit);
            spilloverStagger = Math.max(0.0, spilloverStagger);
            busTierStep = Math.max(0.5 / 16.0, busTierStep);
        }

        public int totalLugs() {
            return lugsPerEdge * 4;
        }
    }

    /** A single discrete 3D brass terminal lug socket on a face edge. */
    public record TerminalLug(
            Edge edge,
            int indexOnEdge,
            double u,
            double v,
            Vec3d blockLocalPos
    ) {}

    /**
     * Solved wire attachment result on a full-block pin rail.
     *
     * @param preferredEdge Edge best aligned with the wire's destination
     * @param assignedEdge  Actual edge whose lug was claimed (differs on perimeter spillover)
     * @param lugIndex      Index {@code 0..lugsPerEdge-1} along {@code assignedEdge}
     * @param busTier       {@code 0} for primary surface rail; {@code >= 1} for elevated bus overflow
     * @param anchor        Exact block-local socket position (including lug protrusion & bus tier elevation)
     * @param exitWaypoints Receiver/node-local wrap waypoints when spilling from an adjacent edge
     */
    public record RoutedPin(
            Edge preferredEdge,
            Edge assignedEdge,
            int lugIndex,
            int busTier,
            Vec3d anchor,
            List<Vec3d> exitWaypoints
    ) {
        public boolean isSpillover() {
            return preferredEdge != assignedEdge;
        }

        public boolean isElevatedBus() {
            return busTier > 0;
        }
    }

    private PinRailLayout() {}

    /**
     * Returns all {@code 4 * lugsPerEdge} discrete 3D terminal lug positions on {@code surface}
     * outside the corner keep-out dead zones.
     */
    public static List<TerminalLug> lugPositions(Surface surface, PinRailSpec spec) {
        Surface surf = surface == null ? Surface.WALL_SOUTH : surface;
        PinRailSpec s = spec == null ? FULL_BLOCK_12 : spec;
        List<TerminalLug> result = new ArrayList<>(s.totalLugs());
        for (Edge edge : Edge.values()) {
            for (int idx = 0; idx < s.lugsPerEdge(); idx++) {
                double[] uv = lugUV(edge, idx, s);
                Vec3d pos = toBlockLocal(surf, s, uv[0], uv[1], 0);
                result.add(new TerminalLug(edge, idx, uv[0], uv[1], pos));
            }
        }
        return List.copyOf(result);
    }

    /**
     * Assigns every destination in {@code destinationRelList} to a discrete lug (with perimeter
     * spillover and elevated bus overflow when saturated) and sorts same-edge wires to prevent
     * crossings. Returns a list index-aligned with {@code destinationRelList}.
     */
    public static List<RoutedPin> layoutWires(
            Surface surface,
            PinRailSpec spec,
            List<Vec3d> destinationRelList
    ) {
        if (destinationRelList == null || destinationRelList.isEmpty()) {
            return List.of();
        }
        Surface surf = surface == null ? Surface.WALL_SOUTH : surface;
        PinRailSpec s = spec == null ? FULL_BLOCK_12 : spec;
        int n = destinationRelList.size();

        // Extract 2D destinations and preferred edges
        double[] destU = new double[n];
        double[] destV = new double[n];
        Edge[] preferred = new Edge[n];
        for (int i = 0; i < n; i++) {
            Vec3d d = destinationRelList.get(i);
            destU[i] = d != null && Double.isFinite(d.x()) ? extractU(surf, d.x(), d.y(), d.z()) : 0.5;
            destV[i] = d != null && Double.isFinite(d.y()) ? extractV(surf, d.x(), d.y(), d.z()) : -1.0;
            preferred[i] = selectPreferredEdge(destU[i], destV[i]);
        }

        // Track occupancy per (tier, edge, lugIndex)
        // Primary tier (tier 0) gets filled first; overflow wraps into busTier 1, 2, ...
        record SlotKey(int tier, Edge edge) {}
        Map<SlotKey, List<Integer>> bucketWires = new java.util.LinkedHashMap<>();
        Map<SlotKey, boolean[]> occupied = new java.util.HashMap<>();

        Edge[] assignedEdge = new Edge[n];
        int[] assignedTier = new int[n];
        int[] assignedLug = new int[n];
        int[] spilloverRank = new int[n];
        Map<Edge, Integer> spillCountsPerEdge = new EnumMap<>(Edge.class);

        // Process wires grouped by preferred edge so direct wires claim their own edge before spillovers steal it
        for (int i = 0; i < n; i++) {
            Edge pref = preferred[i];
            int tier = 0;
            Edge chosen = null;
            int lug = -1;

            // 1. Try preferred edge on tier 0
            lug = claimBestLugOnEdge(pref, destU[i], destV[i], s, occupied.computeIfAbsent(new SlotKey(0, pref), k -> new boolean[s.lugsPerEdge()]));
            if (lug >= 0) {
                chosen = pref;
                tier = 0;
            } else {
                // 2. Try perimeter spillover on tier 0 (closest adjacent edge first, then other adjacent, then opposite)
                Edge[] spillOrder = spilloverEdgeOrder(pref, destU[i], destV[i]);
                for (Edge candidate : spillOrder) {
                    boolean[] occ = occupied.computeIfAbsent(new SlotKey(0, candidate), k -> new boolean[s.lugsPerEdge()]);
                    lug = claimCornerAdjacentLug(candidate, pref, s, occ);
                    if (lug >= 0) {
                        chosen = candidate;
                        tier = 0;
                        break;
                    }
                }
            }

            // 3. Elevated bus overflow (tier >= 1) once all 12-16 primary lugs are saturated
            if (chosen == null) {
                tier = 1;
                while (chosen == null) {
                    boolean[] occ = occupied.computeIfAbsent(new SlotKey(tier, pref), k -> new boolean[s.lugsPerEdge()]);
                    lug = claimBestLugOnEdge(pref, destU[i], destV[i], s, occ);
                    if (lug >= 0) {
                        chosen = pref;
                    } else {
                        tier++;
                    }
                }
            }

            assignedEdge[i] = chosen;
            assignedTier[i] = tier;
            assignedLug[i] = lug;
            if (chosen != pref) {
                int rank = spillCountsPerEdge.getOrDefault(chosen, 0);
                spillCountsPerEdge.put(chosen, rank + 1);
                spilloverRank[i] = rank;
            }
            bucketWires.computeIfAbsent(new SlotKey(tier, chosen), k -> new ArrayList<>()).add(i);
        }

        // Re-sort direct (non-spillover) wires within each (tier, edge) bucket monotonically along
        // the edge's tangent axis so parallel cables never cross each other!
        for (Map.Entry<SlotKey, List<Integer>> entry : bucketWires.entrySet()) {
            Edge edge = entry.getKey().edge();
            List<Integer> directIndices = new ArrayList<>();
            List<Integer> directLugs = new ArrayList<>();
            for (int wi : entry.getValue()) {
                if (preferred[wi] == edge) {
                    directIndices.add(wi);
                    directLugs.add(assignedLug[wi]);
                }
            }
            if (directIndices.size() > 1) {
                directLugs.sort(Integer::compareTo);
                directIndices.sort(Comparator.comparingDouble(wi ->
                        (destU[wi] - 0.5) * edge.tanU + (destV[wi] - 0.5) * edge.tanV
                ));
                for (int k = 0; k < directIndices.size(); k++) {
                    assignedLug[directIndices.get(k)] = directLugs.get(k);
                }
            }
        }

        RoutedPin[] out = new RoutedPin[n];
        for (int i = 0; i < n; i++) {
            Edge edge = assignedEdge[i];
            int lug = assignedLug[i];
            int tier = assignedTier[i];
            double[] uv = lugUV(edge, lug, s);
            Vec3d anchor = toBlockLocal(surf, s, uv[0], uv[1], tier);
            List<Vec3d> waypoints = buildSpilloverWaypoints(
                    surf, s, preferred[i], edge, uv[0], uv[1], tier, spilloverRank[i]
            );
            out[i] = new RoutedPin(preferred[i], edge, lug, tier, anchor, waypoints);
        }
        return List.of(out);
    }

    private static Edge selectPreferredEdge(double u, double v) {
        double du = u - 0.5;
        double dv = v - 0.5;
        if (Math.abs(du) > Math.abs(dv)) {
            return du >= 0.0 ? Edge.RIGHT : Edge.LEFT;
        }
        return dv > 0.0 ? Edge.TOP : Edge.BOTTOM;
    }

    private static Edge[] spilloverEdgeOrder(Edge pref, double u, double v) {
        double tangentSign = (u - 0.5) * pref.tanU + (v - 0.5) * pref.tanV;
        Edge first = tangentSign >= 0.0 ? pref.nextCcw() : pref.prevCcw();
        Edge second = tangentSign >= 0.0 ? pref.prevCcw() : pref.nextCcw();
        return new Edge[]{first, second, pref.opposite()};
    }

    private static int claimBestLugOnEdge(Edge edge, double destU, double destV, PinRailSpec spec, boolean[] occ) {
        int best = -1;
        double bestDist = Double.POSITIVE_INFINITY;
        for (int i = 0; i < occ.length; i++) {
            if (occ[i]) {
                continue;
            }
            double[] uv = lugUV(edge, i, spec);
            double d = Math.hypot(uv[0] - destU, uv[1] - destV);
            if (d < bestDist - 1e-9) {
                bestDist = d;
                best = i;
            }
        }
        if (best >= 0) {
            occ[best] = true;
        }
        return best;
    }

    private static int claimCornerAdjacentLug(Edge spillEdge, Edge prefEdge, PinRailSpec spec, boolean[] occ) {
        // Choose the end of spillEdge nearest to prefEdge:
        // If spillEdge is prefEdge.nextCcw(), index 0 is closest to the shared corner;
        // if spillEdge is prefEdge.prevCcw(), index (len-1) is closest to the shared corner.
        boolean startFromZero = (spillEdge == prefEdge.nextCcw());
        int len = occ.length;
        for (int step = 0; step < len; step++) {
            int idx = startFromZero ? step : (len - 1 - step);
            if (!occ[idx]) {
                occ[idx] = true;
                return idx;
            }
        }
        return -1;
    }

    private static List<Vec3d> buildSpilloverWaypoints(
            Surface surf,
            PinRailSpec s,
            Edge prefEdge,
            Edge assignedEdge,
            double lugU,
            double lugV,
            int tier,
            int spillRank
    ) {
        if (prefEdge == assignedEdge) {
            return List.of();
        }
        double exitDist = s.spilloverExit() + spillRank * s.spilloverStagger();
        // 1. Perpendicular exit out from the assigned lug
        double wp1U = lugU + assignedEdge.outU * exitDist;
        double wp1V = lugV + assignedEdge.outV * exitDist;
        // 2. 90-degree wrap around the shared corner toward the preferred edge
        double cornerU = (prefEdge.outU != 0.0)
                ? (prefEdge.outU > 0.0 ? 1.0 + exitDist : -exitDist)
                : wp1U;
        double cornerV = (prefEdge.outV != 0.0)
                ? (prefEdge.outV > 0.0 ? 1.0 + exitDist : -exitDist)
                : wp1V;
        return List.of(
                toBlockLocal(surf, s, wp1U, wp1V, tier),
                toBlockLocal(surf, s, cornerU, cornerV, tier)
        );
    }

    private static double[] lugUV(Edge edge, int idx, PinRailSpec s) {
        // Spread lugs evenly inside [keepOut + margin, 1 - keepOut - margin]
        double lo = s.cornerKeepOut();
        double hi = 1.0 - s.cornerKeepOut();
        double t = s.lugsPerEdge() == 1
                ? 0.5
                : (lo + (hi - lo) * ((idx + 0.5) / s.lugsPerEdge()));
        double edgePos = 1.0 + s.lugProtrusion();
        double edgeNeg = -s.lugProtrusion();
        return switch (edge) {
            case BOTTOM -> new double[]{t, edgeNeg};
            case RIGHT -> new double[]{edgePos, t};
            case TOP -> new double[]{1.0 - t, edgePos};
            case LEFT -> new double[]{edgeNeg, 1.0 - t};
        };
    }

    private static double extractU(Surface surface, double x, double y, double z) {
        return switch (surface) {
            case FLOOR, CEILING, WALL_NORTH, WALL_SOUTH -> x;
            case WALL_WEST, WALL_EAST -> z;
        };
    }

    private static double extractV(Surface surface, double x, double y, double z) {
        return switch (surface) {
            case FLOOR, CEILING -> z;
            case WALL_NORTH, WALL_SOUTH, WALL_WEST, WALL_EAST -> y;
        };
    }

    private static Vec3d toBlockLocal(Surface surface, PinRailSpec s, double bu, double bv, int busTier) {
        double lift = busTier * s.busTierStep();
        return switch (surface) {
            case FLOOR -> new Vec3d(bu, s.depthLow() + lift, bv);
            case CEILING -> new Vec3d(bu, s.depthHigh() - lift, bv);
            case WALL_NORTH -> new Vec3d(bu, bv, s.depthHigh() - lift);
            case WALL_SOUTH -> new Vec3d(bu, bv, s.depthLow() + lift);
            case WALL_WEST -> new Vec3d(s.depthHigh() - lift, bv, bu);
            case WALL_EAST -> new Vec3d(s.depthLow() + lift, bv, bu);
        };
    }
}

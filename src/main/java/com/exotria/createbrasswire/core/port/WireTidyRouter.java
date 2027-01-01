package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Pure-Java one-time, bounded 3D Manhattan/A* conduit router for the Toolgun's {@code Tidy / Dress} mode.
 *
 * <p>Heavily prefers cells hugging adjacent solid block faces and inside wall/floor creases while
 * penalizing open air and solid interiors, then collapses collinear steps into crisp 90-degree
 * corner waypoints (stored as receiver-relative {@link Vec3d} offsets) with optional parallel
 * braiding offsets. Zero per-tick re-pathing cost; falls back cleanly to a 2-bend L-path when
 * obstacles exceed the bounded search budget.
 */
public final class WireTidyRouter {

    public static final int DEFAULT_MAX_EXPANSIONS = 192;
    public static final int MAX_ROUTE_STEPS = 32;

    private static final int[][] DIRS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    public record RouteResult(List<Vec3d> waypoints, boolean usedFallback) {}

    private record SearchState(GridPos pos, int lastDir, double g, double f) {}

    private WireTidyRouter() {}

    /**
     * Computes baked receiver-relative 90-degree conduit waypoints from {@code receiverPos} to
     * {@code sourcePos}.
     *
     * @param receiverPos receiver block grid coordinates
     * @param sourcePos   source block grid coordinates
     * @param isSolid     predicate returning {@code true} for solid blocks that wires should hug, not clip
     * @param braidIndex  0-based index for parallel wires sharing the same conduit edge
     */
    public static RouteResult route(
            GridPos receiverPos,
            GridPos sourcePos,
            Predicate<GridPos> isSolid,
            int braidIndex
    ) {
        return route(receiverPos, sourcePos, isSolid, braidIndex, DEFAULT_MAX_EXPANSIONS);
    }

    public static RouteResult route(
            GridPos receiverPos,
            GridPos sourcePos,
            Predicate<GridPos> isSolid,
            int braidIndex,
            int maxExpansions
    ) {
        if (receiverPos == null || sourcePos == null || receiverPos.equals(sourcePos)) {
            return new RouteResult(List.of(), false);
        }
        Predicate<GridPos> solid = isSolid == null ? p -> false : isSolid;
        int dist = manhattan(receiverPos, sourcePos);
        if (dist <= 1) {
            return new RouteResult(List.of(), false);
        }

        // Bounding box padded by 2 blocks around endpoints so bounded A* stays tightly local
        int minX = Math.min(receiverPos.x(), sourcePos.x()) - 2;
        int maxX = Math.max(receiverPos.x(), sourcePos.x()) + 2;
        int minY = Math.min(receiverPos.y(), sourcePos.y()) - 2;
        int maxY = Math.max(receiverPos.y(), sourcePos.y()) + 2;
        int minZ = Math.min(receiverPos.z(), sourcePos.z()) - 2;
        int maxZ = Math.max(receiverPos.z(), sourcePos.z()) + 2;

        PriorityQueue<SearchState> open = new PriorityQueue<>(Comparator.comparingDouble(SearchState::f));
        Map<GridPos, Double> bestG = new HashMap<>();
        Map<GridPos, GridPos> parent = new HashMap<>();
        Set<GridPos> closed = new HashSet<>();

        open.add(new SearchState(receiverPos, -1, 0.0, dist * 0.75));
        bestG.put(receiverPos, 0.0);

        int expansions = 0;
        boolean found = false;
        int budget = Math.max(16, maxExpansions);

        while (!open.isEmpty() && expansions < budget) {
            SearchState cur = open.poll();
            if (!closed.add(cur.pos())) {
                continue;
            }
            if (cur.pos().equals(sourcePos)) {
                found = true;
                break;
            }
            expansions++;

            for (int d = 0; d < DIRS.length; d++) {
                int nx = cur.pos().x() + DIRS[d][0];
                int ny = cur.pos().y() + DIRS[d][1];
                int nz = cur.pos().z() + DIRS[d][2];
                if (nx < minX || nx > maxX || ny < minY || ny > maxY || nz < minZ || nz > maxZ) {
                    continue;
                }
                GridPos next = new GridPos(nx, ny, nz);
                if (closed.contains(next)) {
                    continue;
                }

                double stepCost = stepCost(next, sourcePos, solid);
                if (cur.lastDir() >= 0 && cur.lastDir() != d) {
                    stepCost += 0.35; // Prefer crisp minimal-bend runs
                }
                double ng = cur.g() + stepCost;
                if (ng > MAX_ROUTE_STEPS * 3.0) {
                    continue;
                }
                Double prevG = bestG.get(next);
                if (prevG == null || ng < prevG - 1e-6) {
                    bestG.put(next, ng);
                    parent.put(next, cur.pos());
                    double h = manhattan(next, sourcePos) * 0.75;
                    open.add(new SearchState(next, d, ng, ng + h));
                }
            }
        }

        if (!found) {
            return new RouteResult(buildFallbackLPath(receiverPos, sourcePos, solid, braidIndex), true);
        }

        // Reconstruct grid path from receiverPos -> sourcePos
        List<GridPos> rawPath = new ArrayList<>();
        GridPos cursor = sourcePos;
        while (cursor != null && rawPath.size() <= MAX_ROUTE_STEPS + 2) {
            rawPath.add(cursor);
            if (cursor.equals(receiverPos)) {
                break;
            }
            cursor = parent.get(cursor);
        }
        if (rawPath.isEmpty() || !rawPath.get(rawPath.size() - 1).equals(receiverPos)) {
            return new RouteResult(buildFallbackLPath(receiverPos, sourcePos, solid, braidIndex), true);
        }
        Collections.reverse(rawPath);

        List<GridPos> corners = extractCorners(rawPath);
        if (corners.isEmpty()) {
            return new RouteResult(List.of(), false);
        }
        List<Vec3d> waypoints = projectCornersToSurface(receiverPos, corners, solid, braidIndex);
        return new RouteResult(waypoints, false);
    }

    private static double stepCost(GridPos cell, GridPos goal, Predicate<GridPos> solid) {
        if (cell.equals(goal)) {
            return 0.75;
        }
        if (solid.test(cell)) {
            return 12.0; // Strongly avoid clipping through solid walls/pillars
        }
        int adjSolids = countAdjacentSolids(cell, solid);
        if (adjSolids >= 2) {
            return 0.75; // Wall/floor crease — ideal conduit run
        }
        if (adjSolids == 1) {
            return 1.0; // Surface-hugging along a wall, floor, or ceiling
        }
        return 2.6; // Open air penalty
    }

    private static int countAdjacentSolids(GridPos cell, Predicate<GridPos> solid) {
        int count = 0;
        for (int[] d : DIRS) {
            if (solid.test(new GridPos(cell.x() + d[0], cell.y() + d[1], cell.z() + d[2]))) {
                count++;
            }
        }
        return count;
    }

    /** Extracts strictly interior 90-degree turn vertices (excluding start and end blocks). */
    private static List<GridPos> extractCorners(List<GridPos> path) {
        List<GridPos> corners = new ArrayList<>();
        if (path.size() <= 2) {
            return corners;
        }
        int prevDx = path.get(1).x() - path.get(0).x();
        int prevDy = path.get(1).y() - path.get(0).y();
        int prevDz = path.get(1).z() - path.get(0).z();

        for (int i = 1; i < path.size() - 1; i++) {
            GridPos cur = path.get(i);
            GridPos nxt = path.get(i + 1);
            int dx = nxt.x() - cur.x();
            int dy = nxt.y() - cur.y();
            int dz = nxt.z() - cur.z();
            if (dx != prevDx || dy != prevDy || dz != prevDz) {
                corners.add(cur);
                prevDx = dx;
                prevDy = dy;
                prevDz = dz;
                if (corners.size() >= WireConnection.MAX_WAYPOINTS) {
                    break;
                }
            }
        }
        return corners;
    }

    /**
     * Converts interior grid corners into receiver-relative {@link Vec3d} coordinates hugged cleanly
     * against adjacent solid faces, with subtle deterministic braiding offset for parallel wires.
     */
    private static List<Vec3d> projectCornersToSurface(
            GridPos receiverPos,
            List<GridPos> corners,
            Predicate<GridPos> solid,
            int braidIndex
    ) {
        List<Vec3d> out = new ArrayList<>(corners.size());
        // Alternating braid offset: 0, +0.035, -0.035, +0.07, -0.07...
        double braid = braidOffset(braidIndex);

        for (GridPos c : corners) {
            double ox = 0.5;
            double oy = 0.5;
            double oz = 0.5;
            double clearance = 0.06;

            boolean solidNegY = solid.test(new GridPos(c.x(), c.y() - 1, c.z()));
            boolean solidPosY = solid.test(new GridPos(c.x(), c.y() + 1, c.z()));
            boolean solidNegX = solid.test(new GridPos(c.x() - 1, c.y(), c.z()));
            boolean solidPosX = solid.test(new GridPos(c.x() + 1, c.y(), c.z()));
            boolean solidNegZ = solid.test(new GridPos(c.x(), c.y(), c.z() - 1));
            boolean solidPosZ = solid.test(new GridPos(c.x(), c.y(), c.z() + 1));

            if (solidNegY) oy = clearance;
            else if (solidPosY) oy = 1.0 - clearance;

            if (solidNegX) ox = clearance;
            else if (solidPosX) ox = 1.0 - clearance;

            if (solidNegZ) oz = clearance;
            else if (solidPosZ) oz = 1.0 - clearance;

            // Apply braid along an unclamped free axis so parallel cables lay side-by-side cleanly
            if (!solidNegX && !solidPosX) {
                ox = clamp01(ox + braid);
            } else if (!solidNegZ && !solidPosZ) {
                oz = clamp01(oz + braid);
            } else if (!solidNegY && !solidPosY) {
                oy = clamp01(oy + braid);
            }

            out.add(new Vec3d(
                    (c.x() - receiverPos.x()) + ox,
                    (c.y() - receiverPos.y()) + oy,
                    (c.z() - receiverPos.z()) + oz
            ));
        }
        return out;
    }

    /** Clean 1- or 2-bend orthogonal L-path fallback when bounded A* hits the expansion cap. */
    private static List<Vec3d> buildFallbackLPath(
            GridPos receiverPos,
            GridPos sourcePos,
            Predicate<GridPos> solid,
            int braidIndex
    ) {
        int dx = sourcePos.x() - receiverPos.x();
        int dy = sourcePos.y() - receiverPos.y();
        int dz = sourcePos.z() - receiverPos.z();
        List<GridPos> bends = new ArrayList<>(2);
        GridPos cur = receiverPos;
        if (dx != 0 && (dy != 0 || dz != 0)) {
            cur = new GridPos(sourcePos.x(), cur.y(), cur.z());
            bends.add(cur);
        }
        if (dy != 0 && dz != 0) {
            cur = new GridPos(cur.x(), sourcePos.y(), cur.z());
            bends.add(cur);
        }
        if (bends.isEmpty()) {
            return List.of();
        }
        return projectCornersToSurface(receiverPos, bends, solid, braidIndex);
    }

    private static double braidOffset(int braidIndex) {
        if (braidIndex <= 0) return 0.0;
        int ring = (braidIndex + 1) / 2;
        double sign = (braidIndex % 2 == 1) ? 1.0 : -1.0;
        return sign * Math.min(0.18, ring * 0.035);
    }

    private static double clamp01(double v) {
        return Math.max(0.06, Math.min(0.94, v));
    }

    private static int manhattan(GridPos a, GridPos b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());
    }
}

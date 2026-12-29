package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;

/**
 * Pure-Java perimeter edge anchoring and anti-crowding layout engine for all Brasswire surface
 * nodes (both 4x2x4 3x3 micro-chips and 16x16x2 flush Wire Screens).
 *
 * <p>In Smart anchor mode, wires attach to the closest point along the node's outer edge/bezel
 * toward their destination (or adjacent routing waypoint) so chip function icons, buttons,
 * indicator lamps, and screen displays stay unobstructed. When multiple inputs or outputs share
 * the same node, {@link #closestEdgeAnchor(Surface, PerimeterBox, Vec3d, List)} automatically
 * steps to the next closest unoccupied spot along the perimeter so cables fan out cleanly
 * instead of crowding on top of each other.
 */
public final class NodeEdgeAnchor {

    private static final double[] CHIP_MIN_PX = {1.0, 6.0, 11.0};
    private static final double[] CHIP_MAX_PX = {5.0, 10.0, 15.0};

    /** Full-face Wire Screen 1px brass bezel perimeter (15px span, 1.5px spacing = 40 spots). */
    public static final PerimeterBox WIRE_SCREEN_BOX = new PerimeterBox(
            0.5 / 16.0,
            15.5 / 16.0,
            0.5 / 16.0,
            15.5 / 16.0,
            1.5 / 16.0,
            14.5 / 16.0,
            1.5 / 16.0
    );

    private static final PerimeterBox[] CHIP_SLOT_BOXES = new PerimeterBox[9];

    static {
        for (int slot = 0; slot < 9; slot++) {
            int col = slot % 3;
            int row = slot / 3;
            CHIP_SLOT_BOXES[slot] = new PerimeterBox(
                    CHIP_MIN_PX[col] / 16.0,
                    CHIP_MAX_PX[col] / 16.0,
                    CHIP_MIN_PX[row] / 16.0,
                    CHIP_MAX_PX[row] / 16.0,
                    1.0 / 16.0,
                    15.0 / 16.0,
                    1.0 / 16.0
            );
        }
    }

    /**
     * Mounting orientation of a flush Brasswire node inside its blockspace.
     */
    public enum Surface {
        FLOOR,
        CEILING,
        WALL_NORTH,
        WALL_SOUTH,
        WALL_WEST,
        WALL_EAST
    }

    /**
     * 2D surface-plane perimeter rectangle {@code [uMin, uMax] x [vMin, vMax]}, normal-axis depth
     * for low/high surfaces, and target spacing between adjacent cable pins along the perimeter.
     */
    public record PerimeterBox(
            double uMin,
            double uMax,
            double vMin,
            double vMax,
            double depthLow,
            double depthHigh,
            double spacing
    ) {}

    private NodeEdgeAnchor() {}

    /**
     * Returns the 4x4 outer perimeter box for a 3x3 micro-chip {@code slot} (clamped to {@code 0..8}).
     */
    public static PerimeterBox chipSlotBox(int slot) {
        int clamped = Math.max(0, Math.min(8, slot));
        return CHIP_SLOT_BOXES[clamped];
    }

    /**
     * Convenience overload with no existing anchors (always picks the exact closest edge point).
     */
    public static Vec3d closestEdgeAnchor(Surface surface, PerimeterBox box, Vec3d targetRelToBlock) {
        return closestEdgeAnchor(surface, box, targetRelToBlock, List.of());
    }

    /**
     * Computes the block-local {@code [0, 1]^3} anchor on the closest unoccupied spot along
     * {@code box}'s outer perimeter to {@code targetRelToBlock} (measured from the node's block origin).
     *
     * <p>When {@code existingAnchors} already occupy the closest spot, evaluates evenly spaced
     * candidate positions walking outward in both directions around the closed perimeter loop and
     * chooses the candidate with:
     * <ol>
     *     <li>Lowest crowding count (number of existing anchors within clearance radius),</li>
     *     <li>Smallest Euclidean distance to the destination projection,</li>
     *     <li>Largest clearance from the nearest existing anchor (prevents needless wire crossings),</li>
     *     <li>Smallest perimeter offset from the ideal closest point (symmetric fan).</li>
     * </ol>
     */
    public static Vec3d closestEdgeAnchor(
            Surface surface,
            PerimeterBox box,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        if (surface == null || box == null) {
            return new Vec3d(0.5, 0.5, 0.5);
        }
        double centerU = 0.5 * (box.uMin() + box.uMax());
        double centerV = 0.5 * (box.vMin() + box.vMax());
        double rx = targetRelToBlock != null && Double.isFinite(targetRelToBlock.x()) ? targetRelToBlock.x() : centerU;
        double ry = targetRelToBlock != null && Double.isFinite(targetRelToBlock.y()) ? targetRelToBlock.y() : centerV;
        double rz = targetRelToBlock != null && Double.isFinite(targetRelToBlock.z()) ? targetRelToBlock.z() : centerU;

        double destU = extractU(surface, rx, ry, rz);
        double destV = extractV(surface, rx, ry, rz);

        double[] ideal = projectOntoPerimeter(box, destU, destV);
        if (existingAnchors == null || existingAnchors.isEmpty()) {
            return toBlockLocal(surface, box, ideal[0], ideal[1]);
        }

        // Project existing anchors into the same 2D surface plane
        double[] existU = new double[existingAnchors.size()];
        double[] existV = new double[existingAnchors.size()];
        int existCount = 0;
        for (Vec3d a : existingAnchors) {
            if (a != null && Double.isFinite(a.x()) && Double.isFinite(a.y()) && Double.isFinite(a.z())) {
                existU[existCount] = extractU(surface, a.x(), a.y(), a.z());
                existV[existCount] = extractV(surface, a.x(), a.y(), a.z());
                existCount++;
            }
        }
        if (existCount == 0) {
            return toBlockLocal(surface, box, ideal[0], ideal[1]);
        }

        double w = box.uMax() - box.uMin();
        double h = box.vMax() - box.vMin();
        double perimeter = 2.0 * (w + h);
        if (perimeter <= 1e-9) {
            return toBlockLocal(surface, box, ideal[0], ideal[1]);
        }

        double targetStep = Math.max(1e-4, box.spacing());
        int candidateCount = Math.max(4, (int) Math.round(perimeter / targetStep));
        double ds = perimeter / candidateCount;
        // 0.68 * ds keeps full-step and corner-adjacent spots (~0.707 * ds) distinct while blocking crowding
        double clearance = ds * 0.68;
        double clearanceSqr = clearance * clearance;

        double s0 = perimeterParam(box, ideal[0], ideal[1], w, h);

        double bestU = ideal[0];
        double bestV = ideal[1];
        int bestCrowd = Integer.MAX_VALUE;
        double bestDestDistSqr = Double.POSITIVE_INFINITY;
        double bestMinExistDistSqr = -1.0;

        int maxHalf = candidateCount / 2;
        for (int k = 0; k <= maxHalf; k++) {
            int signs = (k == 0 || (k * 2 == candidateCount)) ? 1 : 2;
            for (int si = 0; si < signs; si++) {
                double signedOffset = (si == 0 ? k : -k) * ds;
                double s = wrapPerimeter(s0 + signedOffset, perimeter);
                double[] pt = samplePerimeter(box, s, w, h);
                double cu = pt[0];
                double cv = pt[1];

                int crowd = 0;
                double minExistDistSqr = Double.POSITIVE_INFINITY;
                for (int i = 0; i < existCount; i++) {
                    double du = cu - existU[i];
                    double dv = cv - existV[i];
                    double d2 = du * du + dv * dv;
                    if (d2 < clearanceSqr) {
                        crowd++;
                    }
                    if (d2 < minExistDistSqr) {
                        minExistDistSqr = d2;
                    }
                }

                double ddu = cu - destU;
                double ddv = cv - destV;
                double destDistSqr = ddu * ddu + ddv * ddv;

                if (isBetterCandidate(crowd, destDistSqr, minExistDistSqr,
                        bestCrowd, bestDestDistSqr, bestMinExistDistSqr)) {
                    bestCrowd = crowd;
                    bestDestDistSqr = destDistSqr;
                    bestMinExistDistSqr = minExistDistSqr;
                    bestU = cu;
                    bestV = cv;
                }
            }
        }

        return toBlockLocal(surface, box, bestU, bestV);
    }

    private static boolean isBetterCandidate(
            int crowd, double destDistSqr, double minExistDistSqr,
            int bestCrowd, double bestDestDistSqr, double bestMinExistDistSqr
    ) {
        if (crowd != bestCrowd) {
            return crowd < bestCrowd;
        }
        double distDiff = destDistSqr - bestDestDistSqr;
        if (distDiff < -1e-9) {
            return true;
        }
        if (distDiff > 1e-9) {
            return false;
        }
        // On exact destination-distance ties, prefer the spot with more breathing room from existing wires
        return minExistDistSqr > bestMinExistDistSqr + 1e-9;
    }

    private static double[] projectOntoPerimeter(PerimeterBox box, double u, double v) {
        double uMin = box.uMin();
        double uMax = box.uMax();
        double vMin = box.vMin();
        double vMax = box.vMax();

        if (u > uMin && u < uMax && v > vMin && v < vMax) {
            // Destination projects inside the face: push out to the nearest edge.
            // Prefer vMin (bottom edge on walls) on exact dead-center ties.
            double dBottom = v - vMin;
            double dTop = vMax - v;
            double dLeft = u - uMin;
            double dRight = uMax - u;
            if (dBottom <= dTop && dBottom <= dLeft && dBottom <= dRight) {
                return new double[]{u, vMin};
            }
            if (dTop <= dLeft && dTop <= dRight) {
                return new double[]{u, vMax};
            }
            if (dLeft <= dRight) {
                return new double[]{uMin, v};
            }
            return new double[]{uMax, v};
        }
        return new double[]{clamp(u, uMin, uMax), clamp(v, vMin, vMax)};
    }

    private static double perimeterParam(PerimeterBox box, double u, double v, double w, double h) {
        double eps = 1e-7;
        if (Math.abs(v - box.vMin()) <= eps) {
            return clamp(u - box.uMin(), 0.0, w);
        }
        if (Math.abs(u - box.uMax()) <= eps) {
            return w + clamp(v - box.vMin(), 0.0, h);
        }
        if (Math.abs(v - box.vMax()) <= eps) {
            return w + h + clamp(box.uMax() - u, 0.0, w);
        }
        return 2.0 * w + h + clamp(box.vMax() - v, 0.0, h);
    }

    private static double[] samplePerimeter(PerimeterBox box, double s, double w, double h) {
        if (s <= w) {
            return new double[]{box.uMin() + s, box.vMin()};
        }
        double s1 = s - w;
        if (s1 <= h) {
            return new double[]{box.uMax(), box.vMin() + s1};
        }
        double s2 = s1 - h;
        if (s2 <= w) {
            return new double[]{box.uMax() - s2, box.vMax()};
        }
        double s3 = s2 - w;
        return new double[]{box.uMin(), box.vMax() - Math.min(h, s3)};
    }

    private static double wrapPerimeter(double s, double perimeter) {
        double m = s % perimeter;
        return m < 0.0 ? m + perimeter : m;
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

    private static Vec3d toBlockLocal(Surface surface, PerimeterBox box, double bu, double bv) {
        return switch (surface) {
            case FLOOR -> new Vec3d(bu, box.depthLow(), bv);
            case CEILING -> new Vec3d(bu, box.depthHigh(), bv);
            case WALL_NORTH -> new Vec3d(bu, bv, box.depthHigh());
            case WALL_SOUTH -> new Vec3d(bu, bv, box.depthLow());
            case WALL_WEST -> new Vec3d(box.depthHigh(), bv, bu);
            case WALL_EAST -> new Vec3d(box.depthLow(), bv, bu);
        };
    }

    private static double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }
}

package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java {@code VoxelShape} surface-snapping, multi-wire face-rail fan-out, surface-normal
 * inference, and normal exit-stub planner for Smart Mode wire attachment on vanilla, modded, and
 * full-block Create machines.
 *
 * <p>Contains zero Minecraft imports so all raycast, slab, chest, stair, fan-out, and stub
 * invariants run headlessly in fast JUnit 5 tests.
 */
public final class SmartSurfaceAnchor {

    public static final double SUBGRID_STEP = 1.0 / 16.0;
    public static final double LUG_RAIL_SPACING = 2.0 / 16.0;
    public static final double MIN_LUG_SEPARATION = 1.6 / 16.0;
    public static final double CORNER_INSET = 1.5 / 16.0;
    public static final double NORMAL_EXIT_STUB_LEN = 2.5 / 16.0;

    // 2-piece universal brass terminal lug profile along the outward surface normal (in blocks)
    public static final double LUG_FLANGE_START = 0.002;
    public static final double LUG_FLANGE_END = 0.018;
    public static final double LUG_COLLAR_END = 0.046;

    private static final double FACE_TOL = 0.035;
    private static final double INTERIOR_PROBE = 0.025;

    private SmartSurfaceAnchor() {
    }

    public record Box3d(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public static final Box3d UNIT_CUBE = new Box3d(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);

        public Vec3d center() {
            return new Vec3d(
                    0.5 * (minX + maxX),
                    0.5 * (minY + maxY),
                    0.5 * (minZ + maxZ)
            );
        }

        public double volume() {
            double dx = Math.max(0.0, maxX - minX);
            double dy = Math.max(0.0, maxY - minY);
            double dz = Math.max(0.0, maxZ - minZ);
            return dx * dy * dz;
        }

        public boolean containsPoint(Vec3d p, double eps) {
            return p.x() > minX + eps && p.x() < maxX - eps
                    && p.y() > minY + eps && p.y() < maxY - eps
                    && p.z() > minZ + eps && p.z() < maxZ - eps;
        }
    }

    public record SurfaceHit(Vec3d point, Vec3d normal) {
    }

    public record ExitStubPlan(
            Vec3d lugAnchor,
            Vec3d normal,
            Vec3d stubStart,
            Vec3d bendStart,
            Vec3d stubCorner,
            Vec3d bendEnd,
            boolean hasBend
    ) {
    }

    private record RayHit(Box3d box, Vec3d point, Vec3d normal, double t) {
    }

    /**
     * Raycasts from {@code targetRelToBlock} toward the volume-weighted centroid of {@code boxes},
     * snaps to a clean {@code 1/16} sub-grid with corner keep-out, and fans multiple wires on the
     * same face along clean {@code 2 px} rails without Z-fighting.
     */
    public static SurfaceHit snapToBoxes(
            List<Box3d> boxes,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        List<Box3d> safeBoxes = (boxes == null || boxes.isEmpty()) ? List.of(Box3d.UNIT_CUBE) : boxes;
        Vec3d centroid = computeCentroid(safeBoxes);
        Vec3d rawDir = targetRelToBlock != null ? targetRelToBlock.subtract(centroid) : new Vec3d(0.0, 1.0, 0.0);
        if (rawDir.length() < 1e-6) {
            rawDir = new Vec3d(0.0, 1.0, 0.0);
        }
        Vec3d dir = rawDir.normalize();

        // Raycast inward from well outside the block toward the centroid to pick the true outer surface
        Vec3d rayOrigin = centroid.add(dir.scale(2.5));
        Vec3d rayDir = dir.scale(-1.0);
        RayHit best = null;
        for (Box3d box : safeBoxes) {
            RayHit hit = intersectRayBox(rayOrigin, rayDir, box);
            if (hit != null && (best == null || hit.t() < best.t())) {
                best = hit;
            }
        }
        if (best == null) {
            best = fallbackFaceHit(safeBoxes, centroid, dir);
        }

        Vec3d n = best.normal();
        Box3d hb = best.box();
        double uMin, uMax, vMin, vMax, planeW, uRaw, vRaw;
        if (Math.abs(n.x()) > 0.5) {
            uMin = hb.minZ();
            uMax = hb.maxZ();
            vMin = hb.minY();
            vMax = hb.maxY();
            planeW = n.x() > 0.0 ? hb.maxX() : hb.minX();
            uRaw = best.point().z();
            vRaw = best.point().y();
        } else if (Math.abs(n.z()) > 0.5) {
            uMin = hb.minX();
            uMax = hb.maxX();
            vMin = hb.minY();
            vMax = hb.maxY();
            planeW = n.z() > 0.0 ? hb.maxZ() : hb.minZ();
            uRaw = best.point().x();
            vRaw = best.point().y();
        } else {
            uMin = hb.minX();
            uMax = hb.maxX();
            vMin = hb.minZ();
            vMax = hb.maxZ();
            planeW = n.y() > 0.0 ? hb.maxY() : hb.minY();
            uRaw = best.point().x();
            vRaw = best.point().z();
        }

        double uSpan = Math.max(0.0, uMax - uMin);
        double vSpan = Math.max(0.0, vMax - vMin);
        double insetU = uSpan >= 4.0 * SUBGRID_STEP ? CORNER_INSET : uSpan * 0.15;
        double insetV = vSpan >= 4.0 * SUBGRID_STEP ? CORNER_INSET : vSpan * 0.15;
        double safeUMin = uMin + insetU;
        double safeUMax = uMax - insetU;
        double safeVMin = vMin + insetV;
        double safeVMax = vMax - insetV;
        if (safeUMin > safeUMax) {
            safeUMin = safeUMax = 0.5 * (uMin + uMax);
        }
        if (safeVMin > safeVMax) {
            safeVMin = safeVMax = 0.5 * (vMin + vMax);
        }

        double uCenter = 0.5 * (uMin + uMax);
        double vCenter = 0.5 * (vMin + vMax);
        double uPref = clamp(snap16(uRaw), safeUMin, safeUMax);
        double vPref = clamp(snap16(vRaw), safeVMin, safeVMax);
        if (Math.abs(uRaw - uCenter) <= 1.5 * SUBGRID_STEP && Math.abs(vRaw - vCenter) <= 1.5 * SUBGRID_STEP) {
            uPref = clamp(snap16(uCenter), safeUMin, safeUMax);
            vPref = clamp(snap16(vCenter), safeVMin, safeVMax);
        }

        // Gather existing anchors resting on this same face plane
        List<double[]> sameFace = new ArrayList<>();
        if (existingAnchors != null) {
            for (Vec3d ex : existingAnchors) {
                if (ex == null) {
                    continue;
                }
                double eu, ev, ew;
                if (Math.abs(n.x()) > 0.5) {
                    eu = ex.z(); ev = ex.y(); ew = ex.x();
                } else if (Math.abs(n.z()) > 0.5) {
                    eu = ex.x(); ev = ex.y(); ew = ex.z();
                } else {
                    eu = ex.x(); ev = ex.z(); ew = ex.y();
                }
                if (Math.abs(ew - planeW) <= FACE_TOL) {
                    sameFace.add(new double[]{eu, ev});
                }
            }
        }

        List<Double> railUs = buildRailStations(uCenter, safeUMin, safeUMax, LUG_RAIL_SPACING);
        List<Double> railVs = new ArrayList<>();
        railVs.add(vPref);
        for (double rv : buildRailStations(vCenter, safeVMin, safeVMax, LUG_RAIL_SPACING)) {
            if (Math.abs(rv - vPref) > 0.5 * SUBGRID_STEP) {
                railVs.add(rv);
            }
        }

        double bestU = uPref;
        double bestV = vPref;
        boolean found = false;

        // First try primary rail (vPref), then spill cleanly onto secondary rails
        double minSepSq = MIN_LUG_SEPARATION * MIN_LUG_SEPARATION;
        for (int vi = 0; vi < railVs.size() && !found; vi++) {
            double rv = railVs.get(vi);
            double bestScore = Double.POSITIVE_INFINITY;
            double bestCenterSq = Double.POSITIVE_INFINITY;
            double candU = uPref;
            double candV = rv;

            for (double ru : railUs) {
                if (isOccupied(ru, rv, sameFace, minSepSq)) {
                    continue;
                }
                double du = ru - uRaw;
                double dv = rv - vRaw;
                double score = du * du + dv * dv;
                double cu = ru - uCenter;
                double cv = rv - vCenter;
                double centerSq = cu * cu + cv * cv;
                if (!found
                        || score < bestScore - 1e-9
                        || (Math.abs(score - bestScore) <= 1e-9
                                && (centerSq < bestCenterSq - 1e-9
                                        || (Math.abs(centerSq - bestCenterSq) <= 1e-9
                                                && (ru < candU - 1e-9
                                                        || (Math.abs(ru - candU) <= 1e-9 && rv < candV - 1e-9)))))) {
                    found = true;
                    bestScore = score;
                    bestCenterSq = centerSq;
                    candU = ru;
                    candV = rv;
                }
            }
            if (found) {
                bestU = candU;
                bestV = candV;
            }
        }

        // Preserve exact snapped preference if unoccupied on first wire
        if (sameFace.isEmpty()) {
            bestU = uPref;
            bestV = vPref;
        }

        Vec3d point = reconstructPoint(n, planeW, bestU, bestV);
        return new SurfaceHit(point, n);
    }

    /**
     * Infers the outward unit axis normal for a block-local anchor sitting on an exterior face of
     * {@code boxes}. Returns {@code null} for legacy interior anchors (e.g., {@code (0.5, 0.5, 0.5)}
     * inside a solid cube) or hidden mating faces between stacked boxes.
     */
    public static Vec3d inferSurfaceNormal(List<Box3d> boxes, Vec3d localAnchor) {
        if (localAnchor == null) {
            return null;
        }
        List<Box3d> safeBoxes = (boxes == null || boxes.isEmpty()) ? List.of(Box3d.UNIT_CUBE) : boxes;
        Vec3d bestNormal = null;
        double bestDist = FACE_TOL + 1e-6;

        for (Box3d box : safeBoxes) {
            double[] faceDists = {
                    Math.abs(localAnchor.x() - box.maxX()),
                    Math.abs(localAnchor.x() - box.minX()),
                    Math.abs(localAnchor.y() - box.maxY()),
                    Math.abs(localAnchor.y() - box.minY()),
                    Math.abs(localAnchor.z() - box.maxZ()),
                    Math.abs(localAnchor.z() - box.minZ())
            };
            Vec3d[] normals = {
                    new Vec3d(1, 0, 0),
                    new Vec3d(-1, 0, 0),
                    new Vec3d(0, 1, 0),
                    new Vec3d(0, -1, 0),
                    new Vec3d(0, 0, 1),
                    new Vec3d(0, 0, -1)
            };
            boolean[] inside2d = {
                    inRange(localAnchor.y(), box.minY(), box.maxY(), FACE_TOL) && inRange(localAnchor.z(), box.minZ(), box.maxZ(), FACE_TOL),
                    inRange(localAnchor.y(), box.minY(), box.maxY(), FACE_TOL) && inRange(localAnchor.z(), box.minZ(), box.maxZ(), FACE_TOL),
                    inRange(localAnchor.x(), box.minX(), box.maxX(), FACE_TOL) && inRange(localAnchor.z(), box.minZ(), box.maxZ(), FACE_TOL),
                    inRange(localAnchor.x(), box.minX(), box.maxX(), FACE_TOL) && inRange(localAnchor.z(), box.minZ(), box.maxZ(), FACE_TOL),
                    inRange(localAnchor.x(), box.minX(), box.maxX(), FACE_TOL) && inRange(localAnchor.y(), box.minY(), box.maxY(), FACE_TOL),
                    inRange(localAnchor.x(), box.minX(), box.maxX(), FACE_TOL) && inRange(localAnchor.y(), box.minY(), box.maxY(), FACE_TOL)
            };
            for (int i = 0; i < 6; i++) {
                if (!inside2d[i] || faceDists[i] >= bestDist) {
                    continue;
                }
                Vec3d probe = localAnchor.add(normals[i].scale(INTERIOR_PROBE));
                boolean blockedBySibling = false;
                for (Box3d other : safeBoxes) {
                    if (other.containsPoint(probe, 1e-4)) {
                        blockedBySibling = true;
                        break;
                    }
                }
                if (!blockedBySibling) {
                    bestDist = faceDists[i];
                    bestNormal = normals[i];
                }
            }
        }
        return bestNormal;
    }

    /**
     * Plans a straight {@code ~2.5 px} normal exit stub and optional smooth Bezier bend fillet
     * exiting a brass terminal lug so wires never clip diagonally across stairs or machine bevels.
     */
    public static ExitStubPlan computeNormalExitStub(Vec3d anchor, Vec3d unitNormal, Vec3d nextPoint) {
        Vec3d n = unitNormal.normalize();
        Vec3d toNext = nextPoint.subtract(anchor);
        double segLen = toNext.length();
        double stubLen = Math.min(NORMAL_EXIT_STUB_LEN, segLen * 0.30);

        if (stubLen < 0.055) {
            double collarExit = Math.min(LUG_COLLAR_END * 0.91, Math.max(0.012, segLen * 0.25));
            Vec3d start = anchor.add(n.scale(collarExit));
            return new ExitStubPlan(anchor, n, start, start, start, start, false);
        }

        Vec3d stubStart = anchor.add(n.scale(0.042));
        Vec3d stubCorner = anchor.add(n.scale(stubLen));
        Vec3d fromCorner = nextPoint.subtract(stubCorner);
        if (fromCorner.length() < 1e-5) {
            return new ExitStubPlan(anchor, n, stubStart, stubStart, stubCorner, stubStart, false);
        }
        Vec3d dirToNext = fromCorner.normalize();
        if (n.dot(dirToNext) >= 0.985) {
            return new ExitStubPlan(anchor, n, stubStart, stubStart, stubCorner, stubStart, false);
        }

        double fillet = Math.min(0.032, Math.min(stubLen * 0.35, fromCorner.length() * 0.35));
        Vec3d bendStart = stubCorner.subtract(n.scale(fillet));
        Vec3d bendEnd = stubCorner.add(dirToNext.scale(fillet));
        return new ExitStubPlan(anchor, n, stubStart, bendStart, stubCorner, bendEnd, true);
    }

    private static Vec3d computeCentroid(List<Box3d> boxes) {
        double wx = 0.0, wy = 0.0, wz = 0.0, totalVol = 0.0;
        for (Box3d b : boxes) {
            double v = b.volume();
            Vec3d c = b.center();
            wx += c.x() * v;
            wy += c.y() * v;
            wz += c.z() * v;
            totalVol += v;
        }
        if (totalVol > 1e-9) {
            return new Vec3d(wx / totalVol, wy / totalVol, wz / totalVol);
        }
        double sx = 0.0, sy = 0.0, sz = 0.0;
        for (Box3d b : boxes) {
            Vec3d c = b.center();
            sx += c.x();
            sy += c.y();
            sz += c.z();
        }
        double inv = 1.0 / boxes.size();
        return new Vec3d(sx * inv, sy * inv, sz * inv);
    }

    private static RayHit intersectRayBox(Vec3d origin, Vec3d dir, Box3d box) {
        double tMin = Double.NEGATIVE_INFINITY;
        double tMax = Double.POSITIVE_INFINITY;
        Vec3d hitNormal = new Vec3d(0, 1, 0);

        double[] orig = {origin.x(), origin.y(), origin.z()};
        double[] d = {dir.x(), dir.y(), dir.z()};
        double[] bMin = {box.minX(), box.minY(), box.minZ()};
        double[] bMax = {box.maxX(), box.maxY(), box.maxZ()};

        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(d[axis]) < 1e-9) {
                if (orig[axis] < bMin[axis] || orig[axis] > bMax[axis]) {
                    return null;
                }
            } else {
                double invD = 1.0 / d[axis];
                double t1 = (bMin[axis] - orig[axis]) * invD;
                double t2 = (bMax[axis] - orig[axis]) * invD;
                double nSign = -1.0;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                    nSign = 1.0;
                }
                if (t1 > tMin) {
                    tMin = t1;
                    hitNormal = switch (axis) {
                        case 0 -> new Vec3d(nSign, 0, 0);
                        case 1 -> new Vec3d(0, nSign, 0);
                        default -> new Vec3d(0, 0, nSign);
                    };
                }
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) {
                    return null;
                }
            }
        }
        if (tMin <= 0.0) {
            return null;
        }
        return new RayHit(box, origin.add(dir.scale(tMin)), hitNormal, tMin);
    }

    private static RayHit fallbackFaceHit(List<Box3d> boxes, Vec3d centroid, Vec3d dir) {
        double ax = Math.abs(dir.x());
        double ay = Math.abs(dir.y());
        double az = Math.abs(dir.z());
        Vec3d normal;
        if (ax >= ay && ax >= az) {
            normal = new Vec3d(dir.x() >= 0 ? 1 : -1, 0, 0);
        } else if (ay >= ax && ay >= az) {
            normal = new Vec3d(0, dir.y() >= 0 ? 1 : -1, 0);
        } else {
            normal = new Vec3d(0, 0, dir.z() >= 0 ? 1 : -1);
        }
        Box3d chosen = boxes.get(0);
        double bestProj = Double.NEGATIVE_INFINITY;
        for (Box3d b : boxes) {
            double proj = b.center().dot(normal);
            if (proj > bestProj) {
                bestProj = proj;
                chosen = b;
            }
        }
        double px = normal.x() > 0 ? chosen.maxX() : (normal.x() < 0 ? chosen.minX() : clamp(centroid.x(), chosen.minX(), chosen.maxX()));
        double py = normal.y() > 0 ? chosen.maxY() : (normal.y() < 0 ? chosen.minY() : clamp(centroid.y(), chosen.minY(), chosen.maxY()));
        double pz = normal.z() > 0 ? chosen.maxZ() : (normal.z() < 0 ? chosen.minZ() : clamp(centroid.z(), chosen.minZ(), chosen.maxZ()));
        return new RayHit(chosen, new Vec3d(px, py, pz), normal, 0.0);
    }

    private static List<Double> buildRailStations(double center, double safeMin, double safeMax, double step) {
        List<Double> stations = new ArrayList<>();
        double snappedCenter = clamp(snap16(center), safeMin, safeMax);
        stations.add(snappedCenter);
        for (int k = 1; k <= 8; k++) {
            double pos = snappedCenter + k * step;
            double neg = snappedCenter - k * step;
            boolean addedAny = false;
            if (pos <= safeMax + 1e-6) {
                stations.add(clamp(pos, safeMin, safeMax));
                addedAny = true;
            }
            if (neg >= safeMin - 1e-6) {
                stations.add(clamp(neg, safeMin, safeMax));
                addedAny = true;
            }
            if (!addedAny) {
                break;
            }
        }
        return stations;
    }

    private static boolean isOccupied(double u, double v, List<double[]> sameFace, double minSepSq) {
        for (double[] ex : sameFace) {
            double du = u - ex[0];
            double dv = v - ex[1];
            if (du * du + dv * dv < minSepSq) {
                return true;
            }
        }
        return false;
    }

    private static Vec3d reconstructPoint(Vec3d n, double planeW, double u, double v) {
        if (Math.abs(n.x()) > 0.5) {
            return new Vec3d(planeW, v, u);
        }
        if (Math.abs(n.z()) > 0.5) {
            return new Vec3d(u, v, planeW);
        }
        return new Vec3d(u, planeW, v);
    }

    private static double snap16(double v) {
        return Math.rint(v * 16.0) / 16.0;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static boolean inRange(double v, double lo, double hi, double tol) {
        return v >= lo - tol && v <= hi + tol;
    }
}

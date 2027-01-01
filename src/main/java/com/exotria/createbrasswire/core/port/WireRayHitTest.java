package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;

/**
 * Pure-Java ray-to-polyline distance helper used to pick an existing rendered wire span in 3D
 * space (e.g., right-clicking a hanging catenary cable directly with Vanilla dye, or future
 * Restyler / Conceal / Tidy single-wire targeting).
 */
public final class WireRayHitTest {

    private WireRayHitTest() {}

    /**
     * Computes the squared minimum distance between a finite ray segment {@code [rayStart, rayEnd]}
     * and a wire segment {@code [segA, segB]}, returning the ray parameter {@code t in [0, 1]} via
     * {@link SegmentHit}.
     */
    public record SegmentHit(double distSq, double rayT) {}

    /**
     * Exact closest-approach between two 3D line segments {@code P(s) = p0 + s*(p1-p0)} and
     * {@code Q(t) = q0 + t*(q1-q0)} for {@code s, t in [0, 1]}.
     */
    public static SegmentHit segmentToSegment(Vec3d rayStart, Vec3d rayEnd, Vec3d segA, Vec3d segB) {
        double ux = rayEnd.x() - rayStart.x();
        double uy = rayEnd.y() - rayStart.y();
        double uz = rayEnd.z() - rayStart.z();

        double vx = segB.x() - segA.x();
        double vy = segB.y() - segA.y();
        double vz = segB.z() - segA.z();

        double wx = rayStart.x() - segA.x();
        double wy = rayStart.y() - segA.y();
        double wz = rayStart.z() - segA.z();

        double a = ux * ux + uy * uy + uz * uz; // |u|^2
        double b = ux * vx + uy * vy + uz * vz; // u . v
        double c = vx * vx + vy * vy + vz * vz; // |v|^2
        double d = ux * wx + uy * wy + uz * wz; // u . w
        double e = vx * wx + vy * wy + vz * wz; // v . w
        double denom = a * c - b * b;

        double sc, sN, sD = denom;
        double tc, tN, tD = denom;
        final double EPS = 1e-9;

        if (denom < EPS) {
            sN = 0.0;
            sD = 1.0;
            tN = e;
            tD = c;
        } else {
            sN = b * e - c * d;
            tN = a * e - b * d;
            if (sN < 0.0) {
                sN = 0.0;
                tN = e;
                tD = c;
            } else if (sN > sD) {
                sN = sD;
                tN = e + b;
                tD = c;
            }
        }

        if (tN < 0.0) {
            tN = 0.0;
            if (-d < 0.0) {
                sN = 0.0;
            } else if (-d > a) {
                sN = sD;
            } else {
                sN = -d;
                sD = a;
            }
        } else if (tN > tD) {
            tN = tD;
            if ((-d + b) < 0.0) {
                sN = 0.0;
            } else if ((-d + b) > a) {
                sN = sD;
            } else {
                sN = -d + b;
                sD = a;
            }
        }

        sc = (Math.abs(sN) < EPS || Math.abs(sD) < EPS) ? 0.0 : (sN / sD);
        tc = (Math.abs(tN) < EPS || Math.abs(tD) < EPS) ? 0.0 : (tN / tD);
        sc = Math.max(0.0, Math.min(1.0, sc));
        tc = Math.max(0.0, Math.min(1.0, tc));

        double dx = wx + sc * ux - tc * vx;
        double dy = wy + sc * uy - tc * vy;
        double dz = wz + sc * uz - tc * vz;
        return new SegmentHit(dx * dx + dy * dy + dz * dz, sc);
    }

    /**
     * Tests a ray segment {@code [rayStart, rayEnd]} against a sampled wire polyline and returns
     * the closest hit within {@code maxHitRadius}, or {@code null} if missed.
     */
    public static SegmentHit hitPolyline(Vec3d rayStart, Vec3d rayEnd, List<Vec3d> polyline, double maxHitRadius) {
        if (polyline == null || polyline.size() < 2 || maxHitRadius <= 0.0) {
            return null;
        }
        double maxDistSq = maxHitRadius * maxHitRadius;
        SegmentHit best = null;
        for (int i = 0; i < polyline.size() - 1; i++) {
            SegmentHit hit = segmentToSegment(rayStart, rayEnd, polyline.get(i), polyline.get(i + 1));
            if (hit.distSq() <= maxDistSq) {
                if (best == null || hit.rayT() < best.rayT() - 1e-4
                        || (Math.abs(hit.rayT() - best.rayT()) <= 1e-4 && hit.distSq() < best.distSq())) {
                    best = hit;
                }
            }
        }
        return best;
    }
}

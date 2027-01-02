package com.exotria.createbrasswire.core.spline;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java Catmull-Rom / Cardinal cubic spline evaluator with constant-speed arc-length
 * re-parameterization for {@link SplineTrackData}.
 */
public final class SplineTrackMath {

    /** Sub-samples per spline segment for building the arc-length lookup table. */
    public static final int ARC_SAMPLES_PER_SEGMENT = 16;

    public record SampleResult(
            Vec3d localOffset,
            Vec3d tangent,
            double pitchDeg,
            double yawDeg,
            double totalLength
    ) {
        public static final SampleResult ZERO = new SampleResult(Vec3d.ZERO, new Vec3d(0.0, 0.0, 1.0), 0.0, 0.0, 0.0);
    }

    private SplineTrackMath() {}

    /**
     * Evaluates the spline at normalized arc-length parameter {@code t} using optional live
     * overrides for {@code tension} and {@code closedLoop}.
     */
    public static SampleResult evaluate(
            SplineTrackData data,
            double t,
            double tensionOverride,
            Boolean closedLoopOverride
    ) {
        if (data == null || data.waypoints().isEmpty()) {
            return SampleResult.ZERO;
        }
        List<Vec3d> pts = data.waypoints();
        if (pts.size() == 1) {
            return new SampleResult(pts.get(0), new Vec3d(0.0, 0.0, 1.0), 0.0, 0.0, 0.0);
        }

        double tension = Double.isFinite(tensionOverride) && tensionOverride >= 0.0
                ? SplineTrackData.sanitizeTension(tensionOverride)
                : data.tension();
        boolean closed = closedLoopOverride != null ? closedLoopOverride : data.closedLoop();
        if (pts.size() < 3) {
            closed = false;
        }

        int segCount = closed ? pts.size() : pts.size() - 1;
        int totalSamples = segCount * ARC_SAMPLES_PER_SEGMENT;
        double[] cumLen = new double[totalSamples + 1];
        Vec3d prev = evaluateRawPoint(pts, segCount, closed, tension, 0, 0.0);
        cumLen[0] = 0.0;
        for (int s = 1; s <= totalSamples; s++) {
            int seg = Math.min(segCount - 1, (s - 1) / ARC_SAMPLES_PER_SEGMENT);
            double u = ((s - 1) % ARC_SAMPLES_PER_SEGMENT + 1) / (double) ARC_SAMPLES_PER_SEGMENT;
            Vec3d curr = evaluateRawPoint(pts, segCount, closed, tension, seg, u);
            cumLen[s] = cumLen[s - 1] + distance(prev, curr);
            prev = curr;
        }
        double totalLength = cumLen[totalSamples];

        double clampedT = normalizeParameter(t, closed);
        if (totalLength < 1e-9) {
            return new SampleResult(pts.get(0), new Vec3d(0.0, 0.0, 1.0), 0.0, 0.0, 0.0);
        }

        double targetDist = clampedT * totalLength;
        // Binary search cumulative arc-length table for constant-speed parameterization
        int lo = 0;
        int hi = totalSamples;
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (cumLen[mid] <= targetDist) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        double segLen = cumLen[hi] - cumLen[lo];
        double frac = segLen > 1e-12 ? (targetDist - cumLen[lo]) / segLen : 0.0;
        double globalU = (lo + frac) / (double) ARC_SAMPLES_PER_SEGMENT;

        int segIdx = Math.min(segCount - 1, Math.max(0, (int) Math.floor(globalU)));
        double localU = Math.max(0.0, Math.min(1.0, globalU - segIdx));

        Vec3d pos = evaluateRawPoint(pts, segCount, closed, tension, segIdx, localU);
        Vec3d rawDeriv = evaluateRawDerivative(pts, segCount, closed, tension, segIdx, localU);
        Vec3d tangent = normalizeOrDefault(rawDeriv);
        double yawDeg = computeYawDeg(tangent);
        double pitchDeg = computePitchDeg(tangent);
        return new SampleResult(pos, tangent, pitchDeg, yawDeg, totalLength);
    }

    /** Samples evenly spaced polyline points in container-relative space for 3D guide rendering. */
    public static List<Vec3d> samplePolyline(
            SplineTrackData data,
            int stepsPerSegment,
            double tensionOverride,
            Boolean closedLoopOverride
    ) {
        if (data == null || data.waypoints().size() < 2) {
            return List.of();
        }
        List<Vec3d> pts = data.waypoints();
        double tension = Double.isFinite(tensionOverride) && tensionOverride >= 0.0
                ? SplineTrackData.sanitizeTension(tensionOverride)
                : data.tension();
        boolean closed = closedLoopOverride != null ? closedLoopOverride : data.closedLoop();
        if (pts.size() < 3) {
            closed = false;
        }
        int segCount = closed ? pts.size() : pts.size() - 1;
        int steps = Math.max(2, Math.min(32, stepsPerSegment));
        List<Vec3d> out = new ArrayList<>(segCount * steps + 1);
        for (int seg = 0; seg < segCount; seg++) {
            for (int k = 0; k < steps; k++) {
                double u = k / (double) steps;
                out.add(evaluateRawPoint(pts, segCount, closed, tension, seg, u));
            }
        }
        out.add(evaluateRawPoint(pts, segCount, closed, tension, segCount - 1, 1.0));
        return out;
    }

    private static double normalizeParameter(double rawT, boolean closedLoop) {
        if (!Double.isFinite(rawT)) {
            return 0.0;
        }
        if (closedLoop) {
            double wrapped = rawT % 1.0;
            return wrapped < 0.0 ? wrapped + 1.0 : wrapped;
        }
        return Math.max(0.0, Math.min(1.0, rawT));
    }

    private static Vec3d controlPoint(List<Vec3d> pts, int idx, boolean closed) {
        int n = pts.size();
        if (closed) {
            int wrapped = ((idx % n) + n) % n;
            return pts.get(wrapped);
        }
        if (idx < 0) {
            // Phantom reflection preserves natural endpoint tangent
            Vec3d p0 = pts.get(0);
            Vec3d p1 = pts.get(1);
            return new Vec3d(2.0 * p0.x() - p1.x(), 2.0 * p0.y() - p1.y(), 2.0 * p0.z() - p1.z());
        }
        if (idx >= n) {
            Vec3d pn = pts.get(n - 1);
            Vec3d prev = pts.get(n - 2);
            return new Vec3d(2.0 * pn.x() - prev.x(), 2.0 * pn.y() - prev.y(), 2.0 * pn.z() - prev.z());
        }
        return pts.get(idx);
    }

    private static Vec3d evaluateRawPoint(
            List<Vec3d> pts,
            int segCount,
            boolean closed,
            double tension,
            int seg,
            double u
    ) {
        Vec3d p1 = controlPoint(pts, seg, closed);
        Vec3d p2 = controlPoint(pts, seg + 1, closed);
        if (tension <= 1e-4) {
            return lerp(p1, p2, u);
        }
        Vec3d p0 = controlPoint(pts, seg - 1, closed);
        Vec3d p3 = controlPoint(pts, seg + 2, closed);

        // Cardinal Catmull-Rom Hermite basis (tension=0.5 gives exact Catmull-Rom)
        double m1x = tension * (p2.x() - p0.x());
        double m1y = tension * (p2.y() - p0.y());
        double m1z = tension * (p2.z() - p0.z());

        double m2x = tension * (p3.x() - p1.x());
        double m2y = tension * (p3.y() - p1.y());
        double m2z = tension * (p3.z() - p1.z());

        double u2 = u * u;
        double u3 = u2 * u;
        double h00 = 2.0 * u3 - 3.0 * u2 + 1.0;
        double h10 = u3 - 2.0 * u2 + u;
        double h01 = -2.0 * u3 + 3.0 * u2;
        double h11 = u3 - u2;

        return new Vec3d(
                h00 * p1.x() + h10 * m1x + h01 * p2.x() + h11 * m2x,
                h00 * p1.y() + h10 * m1y + h01 * p2.y() + h11 * m2y,
                h00 * p1.z() + h10 * m1z + h01 * p2.z() + h11 * m2z
        );
    }

    private static Vec3d evaluateRawDerivative(
            List<Vec3d> pts,
            int segCount,
            boolean closed,
            double tension,
            int seg,
            double u
    ) {
        Vec3d p1 = controlPoint(pts, seg, closed);
        Vec3d p2 = controlPoint(pts, seg + 1, closed);
        if (tension <= 1e-4) {
            return new Vec3d(p2.x() - p1.x(), p2.y() - p1.y(), p2.z() - p1.z());
        }
        Vec3d p0 = controlPoint(pts, seg - 1, closed);
        Vec3d p3 = controlPoint(pts, seg + 2, closed);

        double m1x = tension * (p2.x() - p0.x());
        double m1y = tension * (p2.y() - p0.y());
        double m1z = tension * (p2.z() - p0.z());

        double m2x = tension * (p3.x() - p1.x());
        double m2y = tension * (p3.y() - p1.y());
        double m2z = tension * (p3.z() - p1.z());

        double u2 = u * u;
        double dh00 = 6.0 * u2 - 6.0 * u;
        double dh10 = 3.0 * u2 - 4.0 * u + 1.0;
        double dh01 = -6.0 * u2 + 6.0 * u;
        double dh11 = 3.0 * u2 - 2.0 * u;

        return new Vec3d(
                dh00 * p1.x() + dh10 * m1x + dh01 * p2.x() + dh11 * m2x,
                dh00 * p1.y() + dh10 * m1y + dh01 * p2.y() + dh11 * m2y,
                dh00 * p1.z() + dh10 * m1z + dh01 * p2.z() + dh11 * m2z
        );
    }

    private static Vec3d lerp(Vec3d a, Vec3d b, double u) {
        return new Vec3d(
                a.x() + (b.x() - a.x()) * u,
                a.y() + (b.y() - a.y()) * u,
                a.z() + (b.z() - a.z()) * u
        );
    }

    private static double distance(Vec3d a, Vec3d b) {
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double dz = b.z() - a.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static Vec3d normalizeOrDefault(Vec3d v) {
        double len = Math.sqrt(v.x() * v.x() + v.y() * v.y() + v.z() * v.z());
        if (!Double.isFinite(len) || len < 1e-9) {
            return new Vec3d(0.0, 0.0, 1.0);
        }
        return new Vec3d(v.x() / len, v.y() / len, v.z() / len);
    }

    /** Minecraft-convention look yaw in degrees (+Z = 0, -X = +90, -Z = 180, +X = -90). */
    public static double computeYawDeg(Vec3d unitTangent) {
        return Math.toDegrees(Math.atan2(-unitTangent.x(), unitTangent.z()));
    }

    /** Minecraft-convention look pitch in degrees (+Y up = -90, horizon = 0, -Y down = +90). */
    public static double computePitchDeg(Vec3d unitTangent) {
        double horiz = Math.hypot(unitTangent.x(), unitTangent.z());
        return Math.toDegrees(Math.atan2(-unitTangent.y(), horiz));
    }
}

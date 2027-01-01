package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java 3D geometry helper generating Create-style brass conduit elbows and inline clamp
 * couplings at interior wire waypoints so routed cables flow smoothly through physical fittings
 * instead of meeting as sharp line segments.
 */
public final class WireElbowMath {

    /** Warm brushed Create brass for the curved elbow body. */
    public static final int ELBOW_BRASS_RGB = 0xD4A24C;
    /** Deeper riveted/threaded bronze-brass for the two compression end collars. */
    public static final int COLLAR_BRASS_RGB = 0x9B6D26;

    /** Cosine threshold above which two segments are treated as a straight inline clamp (~11 deg). */
    public static final double COLLINEAR_DOT_THRESHOLD = 0.98;
    /** Number of smooth quadratic Bezier sub-segments forming a curved brass elbow. */
    public static final int ELBOW_CURVE_SEGMENTS = 4;

    private WireElbowMath() {}

    /**
     * Computed 3D fitting geometry for a single interior waypoint {@code corner}.
     *
     * @param entry          point on incoming segment where the brass fitting begins
     * @param corner         original waypoint vertex (quadratic Bezier control point)
     * @param exit           point on outgoing segment where the brass fitting ends
     * @param dirIn          unit vector pointing INTO the corner along the incoming segment
     * @param dirOut         unit vector pointing OUT OF the corner along the outgoing segment
     * @param trimDistance   distance trimmed back from {@code corner} along each leg
     * @param inlineClamp    true when segments are nearly collinear (renders as straight sleeve)
     * @param elbowSamples   ordered centerline points from {@code entry} to {@code exit}
     */
    public record ElbowFitting(
            Vec3d entry,
            Vec3d corner,
            Vec3d exit,
            Vec3d dirIn,
            Vec3d dirOut,
            double trimDistance,
            boolean inlineClamp,
            List<Vec3d> elbowSamples
    ) {}

    /**
     * Computes the trim distance along each leg entering/leaving a waypoint, clamped safely so
     * short segments never invert or collide with neighboring fittings.
     */
    public static double computeTrimDistance(double wireRadius, double lenIn, double lenOut) {
        double minLeg = Math.min(lenIn, lenOut);
        if (minLeg < 1e-4) {
            return 0.0;
        }
        double desired = Math.max(0.055, wireRadius * 4.2);
        return Math.min(desired, minLeg * 0.34);
    }

    /**
     * Computes the brass elbow fitting (curved conduit elbow or inline clamp) at {@code corner}
     * between {@code prev} and {@code next}, or {@code null} if either adjacent segment is degenerate.
     */
    public static ElbowFitting computeFitting(Vec3d prev, Vec3d corner, Vec3d next, double wireRadius) {
        if (prev == null || corner == null || next == null) {
            return null;
        }
        Vec3d inVec = corner.subtract(prev);
        Vec3d outVec = next.subtract(corner);
        double lenIn = inVec.length();
        double lenOut = outVec.length();
        double trim = computeTrimDistance(wireRadius, lenIn, lenOut);
        if (trim < 1e-4) {
            return null;
        }

        Vec3d dirIn = inVec.scale(1.0 / lenIn);
        Vec3d dirOut = outVec.scale(1.0 / lenOut);

        Vec3d entry = corner.subtract(dirIn.scale(trim));
        Vec3d exit = corner.add(dirOut.scale(trim));

        double dot = dirIn.dot(dirOut);
        boolean inlineClamp = dot >= COLLINEAR_DOT_THRESHOLD;

        List<Vec3d> samples;
        if (inlineClamp) {
            samples = List.of(entry, exit);
        } else {
            samples = new ArrayList<>(ELBOW_CURVE_SEGMENTS + 1);
            for (int i = 0; i <= ELBOW_CURVE_SEGMENTS; i++) {
                double t = (double) i / (double) ELBOW_CURVE_SEGMENTS;
                samples.add(sampleQuadraticBezier(entry, corner, exit, t));
            }
        }
        return new ElbowFitting(entry, corner, exit, dirIn, dirOut, trim, inlineClamp, samples);
    }

    /** Evaluates {@code (1-t)^2 * p0 + 2(1-t)t * p1 + t^2 * p2}. */
    public static Vec3d sampleQuadraticBezier(Vec3d p0, Vec3d p1, Vec3d p2, double t) {
        double u = 1.0 - t;
        double w0 = u * u;
        double w1 = 2.0 * u * t;
        double w2 = t * t;
        return new Vec3d(
                w0 * p0.x() + w1 * p1.x() + w2 * p2.x(),
                w0 * p0.y() + w1 * p1.y() + w2 * p2.y(),
                w0 * p0.z() + w1 * p1.z() + w2 * p2.z()
        );
    }

    /** Outer radius of the brass elbow body relative to the wire core radius. */
    public static double elbowBodyRadius(double wireRadius) {
        return Math.max(0.016, wireRadius * 1.48);
    }

    /** Outer radius of the threaded brass compression collars at both mouths of the fitting. */
    public static double collarRadius(double wireRadius) {
        return Math.max(0.021, wireRadius * 1.85);
    }

    /** Axial length of each compression collar at the fitting mouths. */
    public static double collarLength(double wireRadius, double trimDistance) {
        return Math.min(Math.max(0.018, wireRadius * 1.4), trimDistance * 0.48);
    }
}

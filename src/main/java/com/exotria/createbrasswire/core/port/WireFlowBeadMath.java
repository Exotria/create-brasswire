package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java geometry and color math for hover wire-flow <b>Signal Beads</b>.
 *
 * <p>Samples the exact wire polyline (catenary sag, same-block jumpers, and brass-elbow waypoint
 * trims) in <b>Source → Receiver</b> direction so incoming input wires visually glide into a
 * hovered chip while outgoing output wires glide out of it.
 */
public final class WireFlowBeadMath {

    /** Exact integer cycle duration (ms) so bead phase wraps seamlessly without jitter. */
    public static final long CYCLE_PERIOD_MS = 720L;
    public static final double MAX_PITCH = 0.85;
    public static final double MIN_PITCH = 0.14;

    public record BeadSegment(Vec3d start, Vec3d end) {}

    public record FlowBead(List<BeadSegment> casing, List<BeadSegment> core) {}

    private WireFlowBeadMath() {}

    /**
     * Converts a renderer polyline ordered {@code Receiver (0) -> Waypoints -> Source (n-1)} into
     * a densely sampled path ordered strictly {@code Source (0) -> Receiver (last)}.
     */
    public static List<Vec3d> sampleFlowPath(
            List<Vec3d> recvToSrcPoints,
            float sag,
            double camDistSqr,
            boolean sameBlockJumper,
            double wireRadius
    ) {
        if (recvToSrcPoints == null || recvToSrcPoints.size() < 2) {
            return List.of();
        }
        List<Vec3d> clean = new ArrayList<>(recvToSrcPoints.size());
        clean.add(recvToSrcPoints.get(0));
        for (int i = 1; i < recvToSrcPoints.size(); i++) {
            Vec3d p = recvToSrcPoints.get(i);
            if (p != null && p.subtract(clean.get(clean.size() - 1)).lengthSquared() > 1e-12) {
                clean.add(p);
            }
        }
        int n = clean.size();
        if (n < 2) {
            return List.of();
        }

        List<Vec3d> recvToSrcSamples = new ArrayList<>();
        if (n == 2) {
            Vec3d a = clean.get(0);
            Vec3d b = clean.get(1);
            double dist = a.distanceTo(b);
            if (dist < 1e-5) {
                return List.of();
            }
            int segs = WireCurveMath.chooseSegmentSubdivisions(dist, sag, camDistSqr, sameBlockJumper, false);
            double bend = WireCurveMath.computeVerticalBend(dist, sag, sameBlockJumper);
            for (int i = 0; i <= segs; i++) {
                double t = (double) i / segs;
                appendUnique(recvToSrcSamples, sampleCurve(a, b, bend, t), 1e-10);
            }
        } else {
            WireElbowMath.ElbowFitting[] fittings = new WireElbowMath.ElbowFitting[n];
            for (int i = 1; i < n - 1; i++) {
                fittings[i] = WireElbowMath.computeFitting(
                        clean.get(i - 1),
                        clean.get(i),
                        clean.get(i + 1),
                        wireRadius
                );
            }
            double seatOverlap = wireRadius * 0.55;
            for (int s = 0; s < n - 1; s++) {
                Vec3d spanA = clean.get(s);
                if (s > 0 && fittings[s] != null) {
                    WireElbowMath.ElbowFitting f = fittings[s];
                    spanA = f.exit().subtract(f.dirOut().scale(Math.min(seatOverlap, f.trimDistance() * 0.4)));
                }
                Vec3d spanB = clean.get(s + 1);
                if (s + 1 < n - 1 && fittings[s + 1] != null) {
                    WireElbowMath.ElbowFitting f = fittings[s + 1];
                    spanB = f.entry().add(f.dirIn().scale(Math.min(seatOverlap, f.trimDistance() * 0.4)));
                }
                double dist = spanA.distanceTo(spanB);
                if (dist >= 1e-5) {
                    int segs = WireCurveMath.chooseSegmentSubdivisions(dist, sag, camDistSqr, false, true);
                    double bend = WireCurveMath.computeVerticalBend(dist, sag, false);
                    for (int i = 0; i <= segs; i++) {
                        double t = (double) i / segs;
                        appendUnique(recvToSrcSamples, sampleCurve(spanA, spanB, bend, t), 1e-10);
                    }
                }
                if (s + 1 < n - 1 && fittings[s + 1] != null) {
                    for (Vec3d sample : fittings[s + 1].elbowSamples()) {
                        appendUnique(recvToSrcSamples, sample, 1e-10);
                    }
                }
            }
        }

        if (recvToSrcSamples.size() < 2) {
            return List.of();
        }
        Collections.reverse(recvToSrcSamples);
        return recvToSrcSamples;
    }

    /**
     * Computes animated {@link FlowBead} slices along a {@code Source -> Receiver} sampled path.
     */
    public static List<FlowBead> computeBeads(List<Vec3d> flowPath, long timeMs) {
        if (flowPath == null || flowPath.size() < 2) {
            return List.of();
        }
        double[] cum = new double[flowPath.size()];
        for (int i = 1; i < flowPath.size(); i++) {
            cum[i] = cum[i - 1] + flowPath.get(i).distanceTo(flowPath.get(i - 1));
        }
        double totalLen = cum[cum.length - 1];
        if (totalLen < 0.025) {
            return List.of();
        }

        double pitch = Math.min(MAX_PITCH, Math.max(MIN_PITCH, totalLen * 0.85));
        double coreHalf = Math.min(0.042, Math.max(0.014, pitch * 0.11));
        double casingHalf = coreHalf * 1.32;
        double phase = (Math.floorMod(timeMs, CYCLE_PERIOD_MS) / (double) CYCLE_PERIOD_MS) * pitch;

        List<FlowBead> beads = new ArrayList<>();
        for (double center = phase - pitch; center <= totalLen + casingHalf; center += pitch) {
            List<BeadSegment> casing = sliceArcInterval(
                    flowPath, cum, Math.max(0.0, center - casingHalf), Math.min(totalLen, center + casingHalf));
            List<BeadSegment> core = sliceArcInterval(
                    flowPath, cum, Math.max(0.0, center - coreHalf), Math.min(totalLen, center + coreHalf));
            if (!core.isEmpty()) {
                beads.add(new FlowBead(casing, core));
            }
        }
        return beads;
    }

    /**
     * Brightens a wire's own color for the glowing bead core without shifting its hue, gently
     * lifting near-black dyed wires into crisp silver so flow stays readable on every dye color.
     */
    public static int computeBeadHighlightRgb(int baseRgb) {
        int r = (baseRgb >> 16) & 0xFF;
        int g = (baseRgb >> 8) & 0xFF;
        int b = baseRgb & 0xFF;
        int maxC = Math.max(r, Math.max(g, b));
        int lift = Math.max(0, 68 - maxC);
        int hr = highlightChannel(r, lift);
        int hg = highlightChannel(g, lift);
        int hb = highlightChannel(b, lift);
        return (hr << 16) | (hg << 8) | hb;
    }

    /**
     * Darker self-hue ferrule sleeve drawn behind each bead core so pure-brightness highlights
     * stay crisp even against bright white or yellow wires in noon sunlight.
     */
    public static int computeBeadCasingRgb(int baseRgb) {
        int r = clampByte(Math.round(((baseRgb >> 16) & 0xFF) * 0.55f));
        int g = clampByte(Math.round(((baseRgb >> 8) & 0xFF) * 0.55f));
        int b = clampByte(Math.round((baseRgb & 0xFF) * 0.55f));
        return (r << 16) | (g << 8) | b;
    }

    private static int highlightChannel(int c, int lift) {
        int lc = Math.min(255, c + lift);
        return clampByte(Math.round(lc + (255 - lc) * 0.58f));
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static List<BeadSegment> sliceArcInterval(List<Vec3d> path, double[] cum, double s0, double s1) {
        if (s1 - s0 < 0.003) {
            return List.of();
        }
        List<BeadSegment> segs = new ArrayList<>();
        for (int i = 0; i < path.size() - 1; i++) {
            double segStart = cum[i];
            double segEnd = cum[i + 1];
            double segLen = segEnd - segStart;
            if (segLen < 1e-7 || segEnd <= s0) {
                continue;
            }
            if (segStart >= s1) {
                break;
            }
            double u0 = Math.max(0.0, (s0 - segStart) / segLen);
            double u1 = Math.min(1.0, (s1 - segStart) / segLen);
            if (u1 - u0 > 1e-5) {
                Vec3d a = path.get(i);
                Vec3d b = path.get(i + 1);
                segs.add(new BeadSegment(lerp(a, b, u0), lerp(a, b, u1)));
            }
        }
        return segs;
    }

    private static Vec3d sampleCurve(Vec3d start, Vec3d end, double verticalBend, double t) {
        return new Vec3d(
                start.x() + (end.x() - start.x()) * t,
                start.y() + (end.y() - start.y()) * t - verticalBend * 4.0 * t * (1.0 - t),
                start.z() + (end.z() - start.z()) * t
        );
    }

    private static Vec3d lerp(Vec3d a, Vec3d b, double u) {
        return new Vec3d(
                a.x() + (b.x() - a.x()) * u,
                a.y() + (b.y() - a.y()) * u,
                a.z() + (b.z() - a.z()) * u
        );
    }

    private static void appendUnique(List<Vec3d> out, Vec3d candidate, double minDistSq) {
        if (candidate == null) {
            return;
        }
        if (out.isEmpty() || candidate.subtract(out.get(out.size() - 1)).lengthSquared() > minDistSq) {
            out.add(candidate);
        }
    }
}

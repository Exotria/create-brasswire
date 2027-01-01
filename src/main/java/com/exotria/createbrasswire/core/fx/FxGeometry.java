package com.exotria.createbrasswire.core.fx;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Pure-Java geometry helpers for FX Emitter {@code Trail} ribbons and {@code Tesla Arc} bolts.
 */
public final class FxGeometry {

    public static final int MAX_TRAIL_POINTS = 64;
    public static final double DEFAULT_MIN_STEP_DIST = 0.05;

    private FxGeometry() {}

    public record TrailSample(Vec3d pos, long timeMs) {}

    /**
     * Bounded, time-pruned client ribbon buffer for a single active FX Emitter trail slot.
     */
    public static final class TrailBuffer {
        private final Deque<TrailSample> samples = new ArrayDeque<>(MAX_TRAIL_POINTS);

        public void record(Vec3d pos, long nowMs, double minStepDist) {
            if (pos == null) {
                return;
            }
            double minSq = Math.max(0.0, minStepDist) * Math.max(0.0, minStepDist);
            TrailSample last = samples.peekLast();
            if (last != null) {
                double dx = pos.x() - last.pos().x();
                double dy = pos.y() - last.pos().y();
                double dz = pos.z() - last.pos().z();
                if (dx * dx + dy * dy + dz * dz < minSq) {
                    return;
                }
            }
            while (samples.size() >= MAX_TRAIL_POINTS) {
                samples.pollFirst();
            }
            samples.addLast(new TrailSample(pos, nowMs));
        }

        public void prune(long nowMs, double lifetimeSec) {
            long maxAgeMs = Math.max(50L, Math.round(FxEmitterSpec.clampLifetimeSec(lifetimeSec) * 1000.0));
            while (!samples.isEmpty() && (nowMs - samples.peekFirst().timeMs()) > maxAgeMs) {
                samples.pollFirst();
            }
        }

        public boolean isEmpty() {
            return samples.isEmpty();
        }

        public int size() {
            return samples.size();
        }

        public List<TrailSample> snapshot() {
            return new ArrayList<>(samples);
        }

        public void clear() {
            samples.clear();
        }
    }

    /**
     * Generates a deterministic jagged 3D Tesla Arc polyline from {@code start} to {@code end}.
     *
     * <p>Endpoints are exact; interior vertices displace along a perpendicular orthonormal basis
     * modulated by {@code sin(pi * t)} so the bolt anchors cleanly to both electrodes and crackles
     * most intensely in the middle.
     */
    public static List<Vec3d> generateTeslaArc(Vec3d start, Vec3d end, double intensity, long seed) {
        if (start == null || end == null) {
            return List.of();
        }
        double dx = end.x() - start.x();
        double dy = end.y() - start.y();
        double dz = end.z() - start.z();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!Double.isFinite(dist) || dist < 1e-4) {
            return List.of(start, end);
        }

        double clampedInt = FxEmitterSpec.clampArcIntensity(intensity);
        int segments = Math.max(4, Math.min(24, (int) Math.round(dist * 2.5)));

        // Orthonormal basis (u, v) perpendicular to arc direction dir
        double invLen = 1.0 / dist;
        double dirX = dx * invLen;
        double dirY = dy * invLen;
        double dirZ = dz * invLen;

        // Pick a helper axis not parallel to dir
        double refX = Math.abs(dirY) < 0.9 ? 0.0 : 1.0;
        double refY = Math.abs(dirY) < 0.9 ? 1.0 : 0.0;
        double refZ = 0.0;

        // u = normalize(dir x ref)
        double ux = dirY * refZ - dirZ * refY;
        double uy = dirZ * refX - dirX * refZ;
        double uz = dirX * refY - dirY * refX;
        double uLen = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen < 1e-6) {
            ux = 1.0; uy = 0.0; uz = 0.0;
        } else {
            ux /= uLen; uy /= uLen; uz /= uLen;
        }

        // v = dir x u
        double vx = dirY * uz - dirZ * uy;
        double vy = dirZ * ux - dirX * uz;
        double vz = dirX * uy - dirY * ux;

        double maxJitter = Math.min(0.65, dist * 0.14) * (0.55 + 0.35 * clampedInt);

        List<Vec3d> pts = new ArrayList<>(segments + 1);
        pts.add(start);
        long state = mix64(seed ^ 0x9E3779B97F4A7C15L);
        for (int i = 1; i < segments; i++) {
            double t = (double) i / segments;
            double env = Math.sin(Math.PI * t);
            state = mix64(state + i * 0xBF58476D1CE4E5B9L);
            double r1 = signedUnit(state);
            state = mix64(state + 0x94D049BB133111EBL);
            double r2 = signedUnit(state);

            double offU = r1 * maxJitter * env;
            double offV = r2 * maxJitter * env;

            double px = start.x() + dx * t + ux * offU + vx * offV;
            double py = start.y() + dy * t + uy * offU + vy * offV;
            double pz = start.z() + dz * t + uz * offU + vz * offV;
            pts.add(new Vec3d(px, py, pz));
        }
        pts.add(end);
        return pts;
    }

    /**
     * Number of layered electric strands to render for a given intensity ({@code 1..3}).
     */
    public static int boltCountForIntensity(double intensity) {
        double c = FxEmitterSpec.clampArcIntensity(intensity);
        if (c >= 2.2) return 3;
        if (c >= 1.4) return 2;
        return 1;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static double signedUnit(long bits) {
        // Maps top 53 bits to [-1.0, +1.0]
        double u = ((bits >>> 11) * 0x1.0p-53);
        return u * 2.0 - 1.0;
    }
}

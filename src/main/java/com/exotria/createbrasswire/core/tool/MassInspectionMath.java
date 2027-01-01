package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;
import java.util.Locale;

/**
 * Pure-Java Center-of-Mass, total mass, and principal moment-of-inertia estimator for the
 * Brass Toolgun's Mass Center / Total Mass Inspector sub-tool.
 *
 * <p>Supports exact weighted block sampling (when a sublevel or contraption fits within the
 * bounded scan cap) as well as uniform-cuboid fallback for giant airships so inspection always
 * stays O(1)-fast on the server thread.
 */
public final class MassInspectionMath {

    public static final int MAX_SAMPLED_BLOCKS = 4096;

    private MassInspectionMath() {}

    public record BlockSample(Vec3d localPos, double massKg) {}

    public record MassEstimate(
            Vec3d centerOfMassLocal,
            Vec3d boundsSize,
            int blockCount,
            double totalMassKg,
            Vec3d inertiaDiagonal,
            boolean exactSampled
    ) {
        public String formatSummary() {
            return String.format(
                    Locale.ROOT,
                    "Mass: %.1ft (%d blks) | CoM(%.2f, %.2f, %.2f) | I(%.0f, %.0f, %.0f)",
                    totalMassKg / 1000.0,
                    blockCount,
                    centerOfMassLocal.x(), centerOfMassLocal.y(), centerOfMassLocal.z(),
                    inertiaDiagonal.x(), inertiaDiagonal.y(), inertiaDiagonal.z()
            );
        }
    }

    /**
     * Computes exact mass-weighted Center of Mass and principal inertia diagonal
     * {@code (Ixx, Iyy, Izz)} around the Center of Mass from sampled solid blocks.
     */
    public static MassEstimate fromSamples(List<BlockSample> samples, Vec3d boundsSize) {
        Vec3d size = sanitizePositive(boundsSize);
        if (samples == null || samples.isEmpty()) {
            return new MassEstimate(Vec3d.ZERO, size, 0, 0.0, Vec3d.ZERO, true);
        }
        double totalMass = 0.0;
        double sumX = 0.0;
        double sumY = 0.0;
        double sumZ = 0.0;
        int validCount = 0;

        for (BlockSample s : samples) {
            if (s == null || s.localPos() == null || !Double.isFinite(s.massKg()) || s.massKg() <= 0.0) {
                continue;
            }
            double m = s.massKg();
            Vec3d p = s.localPos();
            if (!Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())) {
                continue;
            }
            totalMass += m;
            sumX += p.x() * m;
            sumY += p.y() * m;
            sumZ += p.z() * m;
            validCount++;
        }

        if (validCount == 0 || totalMass <= 0.0) {
            return new MassEstimate(Vec3d.ZERO, size, 0, 0.0, Vec3d.ZERO, true);
        }

        double cx = sumX / totalMass;
        double cy = sumY / totalMass;
        double cz = sumZ / totalMass;

        // Parallel-axis theorem for unit-cube blocks (1/6 * m each + m * r^2)
        double ixx = 0.0;
        double iyy = 0.0;
        double izz = 0.0;
        for (BlockSample s : samples) {
            if (s == null || s.localPos() == null || !Double.isFinite(s.massKg()) || s.massKg() <= 0.0) {
                continue;
            }
            double m = s.massKg();
            double dx = s.localPos().x() - cx;
            double dy = s.localPos().y() - cy;
            double dz = s.localPos().z() - cz;
            double cubeSelf = m / 6.0;
            ixx += cubeSelf + m * (dy * dy + dz * dz);
            iyy += cubeSelf + m * (dx * dx + dz * dz);
            izz += cubeSelf + m * (dx * dx + dy * dy);
        }

        return new MassEstimate(
                new Vec3d(cx, cy, cz),
                size,
                validCount,
                totalMass,
                new Vec3d(ixx, iyy, izz),
                true
        );
    }

    /**
     * Uniform-cuboid fallback when a sublevel bounding box exceeds {@link #MAX_SAMPLED_BLOCKS}.
     */
    public static MassEstimate fromBoundsFallback(Vec3d localCenter, Vec3d boundsSize, double avgDensityKgPerBlock) {
        Vec3d center = localCenter == null ? Vec3d.ZERO : localCenter;
        Vec3d size = sanitizePositive(boundsSize);
        double density = (Double.isFinite(avgDensityKgPerBlock) && avgDensityKgPerBlock > 0.0)
                ? avgDensityKgPerBlock : 1000.0;
        double volume = Math.max(1.0, size.x() * size.y() * size.z());
        double mass = volume * density;
        double ixx = (mass / 12.0) * (size.y() * size.y() + size.z() * size.z());
        double iyy = (mass / 12.0) * (size.x() * size.x() + size.z() * size.z());
        double izz = (mass / 12.0) * (size.x() * size.x() + size.y() * size.y());
        return new MassEstimate(
                center,
                size,
                (int) Math.min(Integer.MAX_VALUE, Math.round(volume)),
                mass,
                new Vec3d(ixx, iyy, izz),
                false
        );
    }

    /**
     * Maps Minecraft block hardness ({@code destroySpeed}) to a plausible engineering mass in kg
     * (clamped so unbreakable/obsidian blocks stay sensible without exploding inertia).
     */
    public static double estimateBlockMassKg(float destroySpeed) {
        if (!Float.isFinite(destroySpeed) || destroySpeed < 0.0f) {
            return 2500.0; // Unbreakable / bedrock-tier block
        }
        if (destroySpeed < 0.3f) {
            return 250.0; // Light frame / glass / wool / brasswire micro-chips
        }
        double clamped = Math.min(12.0, destroySpeed);
        return 450.0 + clamped * 350.0;
    }

    private static Vec3d sanitizePositive(Vec3d v) {
        if (v == null) {
            return new Vec3d(1.0, 1.0, 1.0);
        }
        double x = (Double.isFinite(v.x()) && v.x() > 0.0) ? v.x() : 1.0;
        double y = (Double.isFinite(v.y()) && v.y() > 0.0) ? v.y() : 1.0;
        double z = (Double.isFinite(v.z()) && v.z() > 0.0) ? v.z() : 1.0;
        return new Vec3d(x, y, z);
    }
}

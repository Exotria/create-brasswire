package com.exotria.createbrasswire.core.physics;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java physics math for {@code Electromagnetic Docking Coupler} (PD-lock alignment & cycle
 * safety) and {@code Wired Brass Winch} (taut cable reel + {@code [Adv]} Hooke's-law Spring /
 * Elastic tether mode).
 */
public final class DockingAndWinchMath {

    public static final double DOCK_MAX_GAP = 2.25;
    public static final double DOCK_MIN_OPPOSING_DOT = 0.70; // faces opposing within ~45 deg
    public static final double DOCK_MAX_PD_FORCE = 0.45;
    public static final int UMBILICAL_CHANNELS = 8;

    public static final double WINCH_MIN_LENGTH = 0.5;
    public static final double WINCH_MAX_LENGTH = 32.0;
    public static final double WINCH_DEFAULT_LENGTH = 4.0;
    public static final double WINCH_DEFAULT_REEL_SPEED = 0.25;
    public static final double WINCH_DEFAULT_STIFFNESS = 0.08;
    public static final double WINCH_DEFAULT_DAMPING = 0.25;
    public static final double WINCH_MAX_IMPULSE = 0.75;

    public record WinchStepResult(
            double nextLength,
            double tension,
            Vec3d impulse
    ) {}

    private DockingAndWinchMath() {}

    /** Returns {@code [0, 1]} face alignment score where {@code 1.0} means perfectly face-to-face. */
    public static double computeFaceAlignment(Vec3d normalA, Vec3d normalB) {
        if (normalA == null || normalB == null) {
            return 0.0;
        }
        double dot = -(normalA.x() * normalB.x() + normalA.y() * normalB.y() + normalA.z() * normalB.z());
        return Math.max(0.0, Math.min(1.0, dot));
    }

    /**
     * Computes a bounded PD-lock restorative vector pulling partner B toward the ideal mated point
     * {@code posA + normalA * 1.0}, optionally perturbed by nearby Dynamo {@code fieldNoise}.
     */
    public static Vec3d computeDockingPdForce(
            Vec3d posA,
            Vec3d normalA,
            Vec3d posB,
            Vec3d relVelB,
            double fieldNoise,
            long gameTick
    ) {
        if (posA == null || normalA == null || posB == null) {
            return Vec3d.ZERO;
        }
        Vec3d target = new Vec3d(
                posA.x() + normalA.x(),
                posA.y() + normalA.y(),
                posA.z() + normalA.z()
        );
        Vec3d vel = relVelB == null ? Vec3d.ZERO : relVelB;
        double kp = 0.35;
        double kd = 0.28;
        double fx = (target.x() - posB.x()) * kp - vel.x() * kd;
        double fy = (target.y() - posB.y()) * kp - vel.y() * kd;
        double fz = (target.z() - posB.z()) * kp - vel.z() * kd;

        double noise = Double.isFinite(fieldNoise) ? Math.max(0.0, Math.min(1.0, fieldNoise)) : 0.0;
        if (noise > 0.01) {
            double jitter = noise * 0.06;
            fx += jitter * Math.sin(gameTick * 1.1);
            fy += jitter * 0.5 * Math.cos(gameTick * 1.5);
            fz += jitter * Math.cos(gameTick * 0.9);
        }

        double mag = Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (mag > DOCK_MAX_PD_FORCE) {
            double s = DOCK_MAX_PD_FORCE / mag;
            fx *= s;
            fy *= s;
            fz *= s;
        }
        return new Vec3d(fx, fy, fz);
    }

    public static double clampWinchLength(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return WINCH_DEFAULT_LENGTH;
        }
        return Math.max(WINCH_MIN_LENGTH, Math.min(WINCH_MAX_LENGTH, raw));
    }

    public static double clampReelSpeed(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return WINCH_DEFAULT_REEL_SPEED;
        }
        return Math.max(0.02, Math.min(1.0, raw));
    }

    public static double clampStiffness(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return WINCH_DEFAULT_STIFFNESS;
        }
        return Math.max(0.01, Math.min(0.45, raw));
    }

    public static double clampDamping(double raw) {
        if (!Double.isFinite(raw) || raw < 0.0) {
            return WINCH_DEFAULT_DAMPING;
        }
        return Math.max(0.0, Math.min(0.90, raw));
    }

    /**
     * Advances the {@code Wired Brass Winch} cable reel and computes the bounded tether impulse
     * applied to an attached load at {@code loadPos} with velocity {@code loadVel}.
     *
     * <p>In standard mode ({@code elasticMode == false}), behaves as a length-controlled taut cable
     * (zero pull when slack {@code dist <= currentLength}). In {@code [Adv] Spring / Elastic} mode
     * ({@code elasticMode == true}), applies Hooke's-law elastic restoring force around
     * {@code nextLength} with radial velocity damping.
     */
    public static WinchStepResult stepWinch(
            Vec3d anchorPos,
            Vec3d loadPos,
            Vec3d loadVel,
            double currentLength,
            double targetLength,
            double reelSpeed,
            boolean elasticMode,
            double stiffness,
            double damping
    ) {
        double target = clampWinchLength(targetLength);
        double speed = clampReelSpeed(reelSpeed);
        double nextLen;
        double diff = target - currentLength;
        if (Math.abs(diff) <= speed) {
            nextLen = target;
        } else {
            nextLen = clampWinchLength(currentLength + Math.copySign(speed, diff));
        }

        if (anchorPos == null || loadPos == null) {
            return new WinchStepResult(nextLen, 0.0, Vec3d.ZERO);
        }

        double dx = anchorPos.x() - loadPos.x();
        double dy = anchorPos.y() - loadPos.y();
        double dz = anchorPos.z() - loadPos.z();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 1e-4) {
            return new WinchStepResult(nextLen, 0.0, Vec3d.ZERO);
        }
        // Unit vector pointing FROM load TOWARD anchor
        double nx = dx / dist;
        double ny = dy / dist;
        double nz = dz / dist;

        double stretch = dist - nextLen;
        if (stretch <= 0.0) {
            return new WinchStepResult(nextLen, 0.0, Vec3d.ZERO);
        }

        Vec3d vel = loadVel == null ? Vec3d.ZERO : loadVel;
        // Outward radial velocity (positive when moving away from anchor)
        double outwardVel = -(vel.x() * nx + vel.y() * ny + vel.z() * nz);

        double pullMag;
        if (elasticMode) {
            double k = clampStiffness(stiffness);
            double c = clampDamping(damping);
            pullMag = k * stretch + c * Math.max(0.0, outwardVel);
        } else {
            // Taut non-elastic cable: crisp proportional pull + stop outward radial velocity
            pullMag = 0.22 * stretch + 0.65 * Math.max(0.0, outwardVel);
        }

        double clampedMag = Math.max(0.0, Math.min(WINCH_MAX_IMPULSE, pullMag));
        double tension = Math.max(0.0, Math.min(1.0, clampedMag / WINCH_MAX_IMPULSE));
        return new WinchStepResult(nextLen, tension, new Vec3d(nx * clampedMag, ny * clampedMag, nz * clampedMag));
    }
}

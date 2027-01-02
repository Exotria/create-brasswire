package com.exotria.createbrasswire.core.physics;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.Locale;

/**
 * Pure-Java physics math for {@code Survival Linear Thruster}, {@code Survival Vector Thruster}
 * (streamlined — no overheat mechanic, data-driven fluid fuel curves, ±40° gimbal cone), and
 * Create SU/RPM-powered {@code Brass Flywheel Gyro / Reaction Wheel}.
 */
public final class ThrusterAndGyroMath {

    public static final int THRUSTER_TANK_CAPACITY_MB = 2000;
    public static final double THRUSTER_MAX_BURN_MB_PER_TICK = 4.0; // up to 80 mB/s at 100% throttle
    public static final double VECTOR_MAX_GIMBAL_DEG = 40.0;
    public static final double THRUSTER_DEADZONE = 0.02;

    public static final double GYRO_MAX_MOMENTUM = 100.0;
    public static final double GYRO_REF_RPM = 128.0;

    public record FuelProfile(double thrustMultiplier, double burnMultiplier, boolean hydroJet) {
        public static final FuelProfile NONE = new FuelProfile(0.0, 0.0, false);
    }

    public record ThrusterStep(
            boolean thrusting,
            double burnMbThisTick,
            double burnRateMbPerSec,
            Vec3d thrustVector
    ) {
        public static final ThrusterStep IDLE = new ThrusterStep(false, 0.0, 0.0, Vec3d.ZERO);
    }

    public record GyroStep(
            double nextMomentum,
            double normalizedMomentum,
            boolean saturated,
            Vec3d appliedTorque
    ) {}

    private ThrusterAndGyroMath() {}

    /**
     * Classifies a fluid registry ID (and optional tag match) into a survival thruster fuel profile.
     * Supports Lava (standard), high-energy Biofuel/Fuel/Ethanol/Honey, and Water (hydro-jet for submarines!).
     */
    public static FuelProfile resolveFuelProfile(String fluidId) {
        if (fluidId == null || fluidId.isBlank()) {
            return FuelProfile.NONE;
        }
        String low = fluidId.toLowerCase(Locale.ROOT);
        if (low.contains("lava")) {
            return new FuelProfile(1.0, 1.0, false);
        }
        if (low.contains("fuel") || low.contains("ethanol") || low.contains("diesel")
                || low.contains("biodiesel") || low.contains("gasoline") || low.contains("blaze")) {
            return new FuelProfile(1.45, 0.75, false);
        }
        if (low.contains("honey") || low.contains("oil")) {
            return new FuelProfile(1.15, 0.90, false);
        }
        if (low.contains("water")) {
            return new FuelProfile(0.45, 0.50, true);
        }
        return FuelProfile.NONE;
    }

    public static double clampThrottle(double raw) {
        if (!Double.isFinite(raw) || Math.abs(raw) < THRUSTER_DEADZONE) {
            return 0.0;
        }
        return Math.max(-1.0, Math.min(1.0, raw));
    }

    /**
     * Clamps a commanded {@code ForceVec (Vec3)} for a Vector Thruster into a {@code ±40°}
     * gimbal cone around {@code mountAxis} and normalizes magnitude to {@code [0, 1]}.
     */
    public static Vec3d clampToGimbalCone(Vec3d command, Vec3d mountAxis) {
        if (command == null || mountAxis == null) {
            return Vec3d.ZERO;
        }
        double cx = Double.isFinite(command.x()) ? command.x() : 0.0;
        double cy = Double.isFinite(command.y()) ? command.y() : 0.0;
        double cz = Double.isFinite(command.z()) ? command.z() : 0.0;
        double mag = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (mag < THRUSTER_DEADZONE) {
            return Vec3d.ZERO;
        }
        double clampedMag = Math.min(1.0, mag);

        double axLen = Math.sqrt(mountAxis.x() * mountAxis.x() + mountAxis.y() * mountAxis.y() + mountAxis.z() * mountAxis.z());
        if (axLen < 1e-9) {
            return Vec3d.ZERO;
        }
        double ax = mountAxis.x() / axLen;
        double ay = mountAxis.y() / axLen;
        double az = mountAxis.z() / axLen;

        double ux = cx / mag;
        double uy = cy / mag;
        double uz = cz / mag;

        double dot = ux * ax + uy * ay + uz * az;
        double sign = dot >= 0.0 ? 1.0 : -1.0;
        double absDot = Math.abs(dot);
        double minCos = Math.cos(Math.toRadians(VECTOR_MAX_GIMBAL_DEG));

        if (absDot >= minCos) {
            return new Vec3d(ux * clampedMag, uy * clampedMag, uz * clampedMag);
        }

        // Project onto cone surface at VECTOR_MAX_GIMBAL_DEG around sign*mountAxis
        double projX = ux - dot * ax;
        double projY = uy - dot * ay;
        double projZ = uz - dot * az;
        double pLen = Math.sqrt(projX * projX + projY * projY + projZ * projZ);
        if (pLen < 1e-9) {
            return new Vec3d(ax * sign * clampedMag, ay * sign * clampedMag, az * sign * clampedMag);
        }
        double sinMax = Math.sin(Math.toRadians(VECTOR_MAX_GIMBAL_DEG));
        double rx = ax * sign * minCos + (projX / pLen) * sinMax;
        double ry = ay * sign * minCos + (projY / pLen) * sinMax;
        double rz = az * sign * minCos + (projZ / pLen) * sinMax;
        return new Vec3d(rx * clampedMag, ry * clampedMag, rz * clampedMag);
    }

    /** Computes survival thruster output vector and proportional fuel consumption for 1 tick. */
    public static ThrusterStep stepThruster(
            Vec3d normalizedCommandVec,
            FuelProfile fuel,
            int availableFuelMb
    ) {
        if (normalizedCommandVec == null || fuel == null || fuel.thrustMultiplier() <= 0.0 || availableFuelMb <= 0) {
            return ThrusterStep.IDLE;
        }
        double mag = Math.sqrt(
                normalizedCommandVec.x() * normalizedCommandVec.x()
                        + normalizedCommandVec.y() * normalizedCommandVec.y()
                        + normalizedCommandVec.z() * normalizedCommandVec.z()
        );
        if (mag < THRUSTER_DEADZONE) {
            return ThrusterStep.IDLE;
        }
        double clampedMag = Math.min(1.0, mag);
        double burnPerTick = THRUSTER_MAX_BURN_MB_PER_TICK * clampedMag * fuel.burnMultiplier();
        double scale = availableFuelMb >= burnPerTick ? 1.0 : (availableFuelMb / Math.max(1e-6, burnPerTick));
        double effMult = fuel.thrustMultiplier() * scale;
        double actualBurn = burnPerTick * scale;
        return new ThrusterStep(
                true,
                actualBurn,
                actualBurn * 20.0,
                new Vec3d(
                        normalizedCommandVec.x() * effMult,
                        normalizedCommandVec.y() * effMult,
                        normalizedCommandVec.z() * effMult
                )
        );
    }

    /**
     * Advances the Create SU/RPM-powered {@code Brass Flywheel Gyro / Reaction Wheel} by 1 tick.
     * Onboard Create shaft RPM charges stored angular momentum up to {@value #GYRO_MAX_MOMENTUM};
     * commanded torque or attitude stabilization drains momentum proportionally and sets
     * {@code saturated = true} when demand exceeds stored spin.
     */
    public static GyroStep stepFlywheelGyro(
            double prevMomentum,
            double shaftRpm,
            boolean overStressed,
            Vec3d torqueCmd,
            double stabilizeStrength
    ) {
        double mom = Double.isFinite(prevMomentum) ? Math.max(0.0, Math.min(GYRO_MAX_MOMENTUM, prevMomentum)) : 0.0;
        double absRpm = (!overStressed && Double.isFinite(shaftRpm)) ? Math.abs(shaftRpm) : 0.0;

        // Charge flywheel toward RPM-proportional equilibrium (128+ RPM reaches 100% capacity)
        double rpmCap = Math.min(GYRO_MAX_MOMENTUM, (absRpm / GYRO_REF_RPM) * GYRO_MAX_MOMENTUM);
        if (absRpm > 0.5 && mom < rpmCap) {
            mom = Math.min(rpmCap, mom + 0.65 * (absRpm / GYRO_REF_RPM) + 0.15);
        } else if (absRpm <= 0.5) {
            // Gentle bearing friction spin-down when unpowered
            mom = Math.max(0.0, mom - 0.12);
        }

        double stab = Double.isFinite(stabilizeStrength) ? Math.max(0.0, Math.min(1.0, stabilizeStrength)) : 0.0;
        double tx = torqueCmd != null && Double.isFinite(torqueCmd.x()) ? Math.max(-1.0, Math.min(1.0, torqueCmd.x())) : 0.0;
        double ty = torqueCmd != null && Double.isFinite(torqueCmd.y()) ? Math.max(-1.0, Math.min(1.0, torqueCmd.y())) : 0.0;
        double tz = torqueCmd != null && Double.isFinite(torqueCmd.z()) ? Math.max(-1.0, Math.min(1.0, torqueCmd.z())) : 0.0;
        double cmdMag = Math.sqrt(tx * tx + ty * ty + tz * tz);
        double totalDemand = Math.min(1.5, cmdMag + stab * 0.5);

        double drain = totalDemand * 0.85;
        boolean saturated = false;
        double authority = 1.0;

        if (drain > 1e-6) {
            if (mom >= drain) {
                mom -= drain;
            } else {
                authority = mom / drain;
                mom = 0.0;
                saturated = true;
            }
        }
        if (mom <= 1.0 && totalDemand > 0.05) {
            saturated = true;
        }

        return new GyroStep(
                mom,
                mom / GYRO_MAX_MOMENTUM,
                saturated,
                new Vec3d(tx * authority, ty * authority, tz * authority)
        );
    }
}

package com.exotria.createbrasswire.core.drone;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java flight control, PD hover damping, ultrasonic whisker avoidance, battery charge, and
 * fail-safe feather-glide math for Priority 5C {@code Programmable Clockwork Drones} &amp;
 * {@code Brass Drone Dock}.
 *
 * <p>Zero hardcoded cheat AI: drones strictly execute wired {@code TargetPos} / {@code FacePos}
 * commands (from their onboard circuit or offboard wireless mainframe / {@code Brass Drone Dock})
 * through an honest, bounded PD rotorcraft hover damper, and expose live ultrasonic whisker
 * distances ({@code FrontDist}, {@code LeftDist}, {@code RightDist}, {@code UpDist}) so players
 * can wire genuine obstacle-dodging circuits.
 */
public final class ClockworkDroneLogic {

    public static final int MAX_CHARGE = 1000;
    public static final int FLIGHT_DRAIN_PER_4HZ = 1;
    public static final int DOCK_RECHARGE_PER_4HZ = 25;
    public static final double MAX_FLIGHT_SPEED = 0.42;          // blocks/tick
    public static final double FEATHER_GLIDE_VY = -0.06;         // safe descent on 0% charge
    public static final double WHISKER_MAX_RANGE = 6.0;
    public static final double DOCK_SNAP_RADIUS = 1.35;
    public static final double FACEPLATE_CULL_DIST = 28.0;

    private ClockworkDroneLogic() {}

    public enum NoseAttachment {
        NONE(0, "Empty Bezel"),
        TOUCHSCREEN(1, "Mounted WireTouchscreen"),
        COURIER_CLAMP(2, "1-Stack Courier Clamp"),
        MINI_RANGER(3, "Mini Ranger + Searchlight"),
        LEVIATHAN_PROBE(4, "Leviathan Resonance Probe");

        private final int id;
        private final String displayName;

        NoseAttachment(int id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public int id() { return id; }
        public String displayName() { return displayName; }

        public static NoseAttachment fromId(int id) {
            NoseAttachment[] v = values();
            if (id < 0 || id >= v.length) return NONE;
            return v[id];
        }
    }

    public enum TouchButtonState {
        FOLLOW(0, "FOLLOW"),
        HOLD(1, "HOLD"),
        RECALL(2, "RECALL");

        private final int id;
        private final String label;

        TouchButtonState(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public int id() { return id; }
        public String label() { return label; }

        public TouchButtonState next() {
            TouchButtonState[] v = values();
            return v[(ordinal() + 1) % v.length];
        }

        public static TouchButtonState fromId(int id) {
            TouchButtonState[] v = values();
            if (id < 0 || id >= v.length) return FOLLOW;
            return v[id];
        }
    }

    public record WhiskerReadings(double front, double left, double right, double up) {
        public static final WhiskerReadings CLEAR = new WhiskerReadings(
                WHISKER_MAX_RANGE, WHISKER_MAX_RANGE, WHISKER_MAX_RANGE, WHISKER_MAX_RANGE);
    }

    public record FlightStepResult(
            Vec3d nextVelocity,
            float targetYawDeg,
            int nextCharge,
            boolean featherGliding
    ) {}

    /**
     * Computes one tick of honest PD hover/tracking velocity toward {@code targetPos} while
     * enforcing bounded rotor thrust and fail-safe feather-gliding on {@code 0%} charge or
     * signal loss.
     */
    public static FlightStepResult computeFlightStep(
            Vec3d myPos,
            Vec3d myVel,
            Vec3d targetPos,
            Vec3d facePos,
            int currentCharge,
            boolean hasSignal,
            boolean drainTick
    ) {
        int charge = Math.max(0, Math.min(MAX_CHARGE, currentCharge));
        if (!hasSignal || charge <= 0 || targetPos == null) {
            Vec3d vel = myVel == null ? Vec3d.ZERO : myVel;
            Vec3d glide = new Vec3d(vel.x() * 0.85, Math.max(FEATHER_GLIDE_VY, vel.y() - 0.015), vel.z() * 0.85);
            return new FlightStepResult(glide, 0.0f, charge, true);
        }

        Vec3d pos = myPos == null ? Vec3d.ZERO : myPos;
        Vec3d vel = myVel == null ? Vec3d.ZERO : myVel;

        // Smooth PD hover controller (kp = 0.14, kd = 0.35)
        double ex = targetPos.x() - pos.x();
        double ey = targetPos.y() - pos.y();
        double ez = targetPos.z() - pos.z();

        double ax = ex * 0.14 - vel.x() * 0.35;
        double ay = ey * 0.16 - vel.y() * 0.40;
        double az = ez * 0.14 - vel.z() * 0.35;

        double vx = vel.x() + ax;
        double vy = vel.y() + ay;
        double vz = vel.z() + az;

        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (speed > MAX_FLIGHT_SPEED) {
            double s = MAX_FLIGHT_SPEED / speed;
            vx *= s;
            vy *= s;
            vz *= s;
        }

        // Compute facing yaw toward facePos (or targetPos if facePos unset)
        Vec3d lookTarget = (facePos != null && !facePos.equals(Vec3d.ZERO)) ? facePos : targetPos;
        double ldx = lookTarget.x() - pos.x();
        double ldz = lookTarget.z() - pos.z();
        float yaw = (ldx * ldx + ldz * ldz > 1e-4)
                ? (float) (Math.toDegrees(Math.atan2(-ldx, ldz)))
                : 0.0f;

        int nextCharge = drainTick ? Math.max(0, charge - FLIGHT_DRAIN_PER_4HZ) : charge;
        return new FlightStepResult(new Vec3d(vx, vy, vz), yaw, nextCharge, false);
    }

    /**
     * Pure-Java whisker-avoidance offset vector: gently biases a target point away from close
     * walls/pillars ({@code < 1.6m}) when wired into a drone's flight loop.
     */
    public static Vec3d computeWhiskerDeflection(WhiskerReadings whiskers, double headingYawDeg) {
        if (whiskers == null) return Vec3d.ZERO;
        double rad = Math.toRadians(headingYawDeg);
        double fwdX = -Math.sin(rad);
        double fwdZ = Math.cos(rad);
        double rightX = -fwdZ;
        double rightZ = fwdX;

        double pushBack = Math.max(0.0, 1.6 - whiskers.front()) * 0.8;
        double pushRight = (Math.max(0.0, 1.6 - whiskers.left()) - Math.max(0.0, 1.6 - whiskers.right())) * 0.7;
        double pushDown = -Math.max(0.0, 1.2 - whiskers.up()) * 0.5;

        return new Vec3d(
                -fwdX * pushBack + rightX * pushRight,
                pushDown,
                -fwdZ * pushBack + rightZ * pushRight
        );
    }

    public static int stepDockRecharge(int currentCharge) {
        return Math.min(MAX_CHARGE, Math.max(0, currentCharge) + DOCK_RECHARGE_PER_4HZ);
    }

    public static boolean isWithinDockSnap(Vec3d dronePos, Vec3d dockTopPos) {
        if (dronePos == null || dockTopPos == null) return false;
        double dx = dronePos.x() - dockTopPos.x();
        double dy = dronePos.y() - dockTopPos.y();
        double dz = dronePos.z() - dockTopPos.z();
        return (dx * dx + dy * dy + dz * dz) <= (DOCK_SNAP_RADIUS * DOCK_SNAP_RADIUS);
    }
}

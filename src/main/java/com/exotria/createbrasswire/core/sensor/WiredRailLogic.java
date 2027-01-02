package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java math and {@code HoldTicks}-latched telemetry state for the Redstone-silent
 * bidirectional {@code Wired Brass Rail}.
 */
public final class WiredRailLogic {

    public static final double MAX_LAUNCH_SPEED = 0.40; // ~8 m/s (Vanilla minecart cruising speed)
    public static final double THROTTLE_DEADZONE = 0.02;

    private WiredRailLogic() {}

    public static double clampThrottle(double raw) {
        if (!Double.isFinite(raw)) {
            return 0.0;
        }
        return Math.max(-1.0, Math.min(1.0, raw));
    }

    /** Returns {@code -1} (Left), {@code 0} (Straight), or {@code +1} (Right). */
    public static int parseTurnCommand(double raw) {
        if (!Double.isFinite(raw) || Math.abs(raw) < 0.5) {
            return 0;
        }
        return raw < 0.0 ? -1 : 1;
    }

    /** Returns {@code -1} (Left platform), {@code 0} (Default/Above), or {@code +1} (Right platform). */
    public static int parseEjectSide(double raw) {
        if (!Double.isFinite(raw) || Math.abs(raw) < 0.5) {
            return 0;
        }
        return raw < 0.0 ? -1 : 1;
    }

    /**
     * Resolves the Vanilla {@code RailShape} enum name for a horizontal rail arrow facing
     * ({@code "north"}, {@code "south"}, {@code "east"}, {@code "west"}) and turn command
     * ({@code -1} Left, {@code 0} Straight, {@code +1} Right).
     */
    public static String resolveSwitchedShapeName(String forwardFacing, int turnCmd) {
        int cmd = Integer.compare(turnCmd, 0);
        String dir = forwardFacing == null ? "north" : forwardFacing.toLowerCase(java.util.Locale.ROOT);
        return switch (dir) {
            case "north" -> cmd < 0 ? "SOUTH_WEST" : (cmd > 0 ? "SOUTH_EAST" : "NORTH_SOUTH");
            case "south" -> cmd < 0 ? "NORTH_EAST" : (cmd > 0 ? "NORTH_WEST" : "NORTH_SOUTH");
            case "east" -> cmd < 0 ? "NORTH_WEST" : (cmd > 0 ? "SOUTH_WEST" : "EAST_WEST");
            case "west" -> cmd < 0 ? "SOUTH_EAST" : (cmd > 0 ? "NORTH_EAST" : "EAST_WEST");
            default -> "NORTH_SOUTH";
        };
    }

    /** Computes signed horizontal launch velocity along the rail's brass forward arrow. */
    public static Vec3d computeLaunchVelocity(double forwardX, double forwardZ, double throttle) {
        double t = clampThrottle(throttle);
        if (Math.abs(t) <= THROTTLE_DEADZONE) {
            return Vec3d.ZERO;
        }
        double speed = t * MAX_LAUNCH_SPEED;
        return new Vec3d(forwardX * speed, 0.0, forwardZ * speed);
    }

    /**
     * Computes the dismount offset relative to the rail center for {@code ejectSide}
     * ({@code -1} Left, {@code 0} Above, {@code +1} Right relative to forward arrow).
     */
    public static Vec3d computeEjectOffset(double forwardX, double forwardZ, int ejectSide) {
        if (ejectSide == 0) {
            return new Vec3d(0.0, 0.75, 0.0);
        }
        // In MC coordinates (N=(0,-1), E=(1,0), S=(0,1), W=(-1,0)):
        // Right of forward (fx, fz) is (-fz, fx); Left is (fz, -fx).
        double sideX = ejectSide > 0 ? -forwardZ : forwardZ;
        double sideZ = ejectSide > 0 ? forwardX : -forwardX;
        return new Vec3d(sideX * 1.05, 0.25, sideZ * 1.05);
    }

    public record CartTelemetry(
            TargetRef cart,
            String cartType,
            double speed,
            Vec3d velocity,
            double fillRatio,
            boolean hasPassenger,
            TargetRef passenger,
            String passengerName,
            String passengerType,
            boolean isPlayer,
            boolean isHostile
    ) {}

    /** Mutable {@code HoldTicks}-latched state for a {@code Wired Brass Rail}. */
    public static final class RailLatchState {
        private boolean cartOnTile = false;
        private int holdRemaining = 0;
        private TargetRef cart = TargetRef.EMPTY;
        private String cartType = "";
        private double speed = 0.0;
        private Vec3d velocity = Vec3d.ZERO;
        private double fillRatio = 0.0;
        private boolean hasPassenger = false;
        private TargetRef passenger = TargetRef.EMPTY;
        private String passengerName = "";
        private String passengerType = "";
        private boolean isPlayer = false;
        private boolean isHostile = false;

        public void recordCart(CartTelemetry t, int holdTicks) {
            if (t == null) {
                return;
            }
            cartOnTile = true;
            holdRemaining = ContactSensorLogic.clampHoldTicks(holdTicks);
            cart = t.cart() == null ? TargetRef.EMPTY : t.cart();
            cartType = t.cartType() == null ? "" : t.cartType();
            speed = Double.isFinite(t.speed()) ? Math.max(0.0, t.speed()) : 0.0;
            velocity = t.velocity() == null ? Vec3d.ZERO : t.velocity();
            fillRatio = Double.isFinite(t.fillRatio()) ? Math.max(0.0, Math.min(1.0, t.fillRatio())) : 0.0;
            hasPassenger = t.hasPassenger();
            passenger = t.passenger() == null ? TargetRef.EMPTY : t.passenger();
            passengerName = t.passengerName() == null ? "" : t.passengerName();
            passengerType = t.passengerType() == null ? "" : t.passengerType();
            isPlayer = t.isPlayer();
            isHostile = t.isHostile();
        }

        public boolean tickVacant(int deltaTicks) {
            boolean wasActive = isOutputActive();
            cartOnTile = false;
            if (holdRemaining > 0) {
                holdRemaining = Math.max(0, holdRemaining - Math.max(1, deltaTicks));
            }
            if (holdRemaining == 0) {
                clearFields();
                return wasActive;
            }
            return false;
        }

        public boolean clearLatch() {
            boolean had = isOutputActive() || !cartType.isEmpty() || cart.isValid();
            cartOnTile = false;
            holdRemaining = 0;
            clearFields();
            return had;
        }

        private void clearFields() {
            cart = TargetRef.EMPTY;
            cartType = "";
            speed = 0.0;
            velocity = Vec3d.ZERO;
            fillRatio = 0.0;
            hasPassenger = false;
            passenger = TargetRef.EMPTY;
            passengerName = "";
            passengerType = "";
            isPlayer = false;
            isHostile = false;
        }

        public boolean isOutputActive() { return cartOnTile || holdRemaining > 0; }
        public int holdRemaining() { return holdRemaining; }
        public TargetRef cart() { return cart; }
        public String cartType() { return cartType; }
        public double speed() { return speed; }
        public Vec3d velocity() { return velocity; }
        public double fillRatio() { return fillRatio; }
        public boolean hasPassenger() { return hasPassenger; }
        public TargetRef passenger() { return passenger; }
        public String passengerName() { return passengerName; }
        public String passengerType() { return passengerType; }
        public boolean isPlayer() { return isPlayer; }
        public boolean isHostile() { return isHostile; }
    }
}

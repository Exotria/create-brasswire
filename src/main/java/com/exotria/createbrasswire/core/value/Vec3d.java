package com.exotria.createbrasswire.core.value;

/**
 * Lightweight immutable 3D vector sanitized against NaN/Infinity for pure-Java core evaluation.
 */
public record Vec3d(double x, double y, double z) {
    public static final Vec3d ZERO = new Vec3d(0.0, 0.0, 0.0);

    public Vec3d {
        x = WireValue.sanitize(x);
        y = WireValue.sanitize(y);
        z = WireValue.sanitize(z);
    }

    public double lengthSquared() {
        return x * x + y * y + z * z;
    }

    public double length() {
        return Math.sqrt(lengthSquared());
    }

    public Vec3d add(Vec3d other) {
        return new Vec3d(x + other.x, y + other.y, z + other.z);
    }

    public Vec3d subtract(Vec3d other) {
        return new Vec3d(x - other.x, y - other.y, z - other.z);
    }

    public Vec3d scale(double factor) {
        double f = WireValue.sanitize(factor);
        return new Vec3d(x * f, y * f, z * f);
    }

    public Vec3d normalize() {
        double len = length();
        if (len <= 1e-12) {
            return ZERO;
        }
        return new Vec3d(x / len, y / len, z / len);
    }

    public double dot(Vec3d other) {
        return WireValue.sanitize(x * other.x + y * other.y + z * other.z);
    }

    public Vec3d cross(Vec3d other) {
        return new Vec3d(
                y * other.z - z * other.y,
                z * other.x - x * other.z,
                x * other.y - y * other.x
        );
    }

    public double distanceTo(Vec3d other) {
        return subtract(other).length();
    }
}

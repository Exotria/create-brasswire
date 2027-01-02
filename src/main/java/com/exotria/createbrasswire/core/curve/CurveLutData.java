package com.exotria.createbrasswire.core.curve;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-Java 1D transfer-curve / lookup-table (LUT) engine for the Tier 2 {@code Brass Curve / LUT Chip}.
 *
 * <p>Stores {@code 2..8} normalized {@code (x, y)} control points in {@code [0, 1]^2} sorted ascending
 * by {@code x}, mapped between arbitrary finite {@code [inMin, inMax]} and {@code [outMin, outMax]}
 * ranges with {@link Interpolation#LINEAR}, {@link Interpolation#SMOOTH} (cubic smoothstep), or
 * {@link Interpolation#STEP} (staircase hold) evaluation.
 */
public final class CurveLutData {

    public static final int MIN_POINTS = 2;
    public static final int MAX_POINTS = 8;

    public enum Interpolation {
        LINEAR(0, "Linear"),
        SMOOTH(1, "Smooth"),
        STEP(2, "Step");

        private final int id;
        private final String label;

        Interpolation(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public int id() {
            return id;
        }

        public String label() {
            return label;
        }

        public Interpolation next() {
            Interpolation[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static Interpolation byId(int raw) {
            for (Interpolation m : values()) {
                if (m.id == raw) {
                    return m;
                }
            }
            return LINEAR;
        }
    }

    public enum Preset {
        LINEAR("Linear"),
        EXPO("Expo"),
        S_CURVE("S-Curve"),
        DYNAMO_BELL("Bell"),
        DEADBAND("Deadband"),
        INVERT("Invert");

        private final String label;

        Preset(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public Preset next() {
            Preset[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public List<Point> points() {
            return switch (this) {
                case LINEAR -> List.of(new Point(0.0, 0.0), new Point(1.0, 1.0));
                case EXPO -> List.of(
                        new Point(0.0, 0.0),
                        new Point(0.35, 0.10),
                        new Point(0.70, 0.42),
                        new Point(1.0, 1.0)
                );
                case S_CURVE -> List.of(
                        new Point(0.0, 0.0),
                        new Point(0.25, 0.12),
                        new Point(0.50, 0.50),
                        new Point(0.75, 0.88),
                        new Point(1.0, 1.0)
                );
                case DYNAMO_BELL -> List.of(
                        new Point(0.0, 0.0),
                        new Point(0.25, 0.28),
                        new Point(0.50, 1.0),
                        new Point(0.75, 0.28),
                        new Point(1.0, 0.0)
                );
                case DEADBAND -> List.of(
                        new Point(0.0, 0.0),
                        new Point(0.35, 0.50),
                        new Point(0.65, 0.50),
                        new Point(1.0, 1.0)
                );
                case INVERT -> List.of(new Point(0.0, 1.0), new Point(1.0, 0.0));
            };
        }
    }

    public record Point(double x, double y) {
        public Point {
            x = clamp01(x);
            y = clamp01(y);
        }
    }

    private final List<Point> points;
    private final Interpolation interpolation;
    private final double inMin;
    private final double inMax;
    private final double outMin;
    private final double outMax;

    public CurveLutData(
            List<Point> points,
            Interpolation interpolation,
            double inMin,
            double inMax,
            double outMin,
            double outMax
    ) {
        this.points = sanitizePoints(points);
        this.interpolation = interpolation == null ? Interpolation.LINEAR : interpolation;
        double safeInMin = WireValue.sanitize(inMin);
        double safeInMax = WireValue.sanitize(inMax);
        if (Math.abs(safeInMax - safeInMin) < 1e-9) {
            safeInMax = safeInMin + 1.0;
        }
        this.inMin = safeInMin;
        this.inMax = safeInMax;
        this.outMin = WireValue.sanitize(outMin);
        this.outMax = WireValue.sanitize(outMax);
    }

    public static CurveLutData createDefault() {
        return new CurveLutData(Preset.LINEAR.points(), Interpolation.LINEAR, 0.0, 1.0, 0.0, 1.0);
    }

    public List<Point> points() {
        return points;
    }

    public Interpolation interpolation() {
        return interpolation;
    }

    public double inMin() {
        return inMin;
    }

    public double inMax() {
        return inMax;
    }

    public double outMin() {
        return outMin;
    }

    public double outMax() {
        return outMax;
    }

    /** Normalizes raw input onto {@code [0.0, 1.0]} across {@code [inMin, inMax]} (supporting reversed ranges). */
    public double normalizeInput(double rawInput) {
        double safe = WireValue.sanitize(rawInput);
        double span = inMax - inMin;
        if (Math.abs(span) < 1e-9) {
            return 0.0;
        }
        return clamp01((safe - inMin) / span);
    }

    /** Evaluates normalized {@code u in [0, 1]} to normalized {@code v in [0, 1]}. */
    public double evaluateNormalized(double uRaw) {
        double u = clamp01(uRaw);
        int n = points.size();
        if (n == 0) {
            return u;
        }
        if (u <= points.get(0).x()) {
            return points.get(0).y();
        }
        if (u >= points.get(n - 1).x()) {
            return points.get(n - 1).y();
        }
        for (int i = 0; i < n - 1; i++) {
            Point a = points.get(i);
            Point b = points.get(i + 1);
            if (u >= a.x() && u <= b.x()) {
                double dx = b.x() - a.x();
                if (dx <= 1e-9) {
                    return b.y();
                }
                double t = clamp01((u - a.x()) / dx);
                return switch (interpolation) {
                    case STEP -> a.y();
                    case LINEAR -> a.y() + (b.y() - a.y()) * t;
                    case SMOOTH -> {
                        double s = t * t * (3.0 - 2.0 * t);
                        yield a.y() + (b.y() - a.y()) * s;
                    }
                };
            }
        }
        return points.get(n - 1).y();
    }

    /** Evaluates raw input through the curve and scales onto {@code [outMin, outMax]}. */
    public double evaluate(double rawInput) {
        double v = evaluateNormalized(normalizeInput(rawInput));
        return WireValue.sanitize(outMin + v * (outMax - outMin));
    }

    public CurveLutData withMovedPoint(int index, double newX, double newY) {
        if (index < 0 || index >= points.size()) {
            return this;
        }
        List<Point> copy = new ArrayList<>(points);
        double clampedX = clamp01(newX);
        // Keep endpoints pinned at x=0 and x=1 for predictable full-domain coverage
        if (index == 0) {
            clampedX = 0.0;
        } else if (index == copy.size() - 1) {
            clampedX = 1.0;
        } else {
            double lo = copy.get(index - 1).x() + 0.02;
            double hi = copy.get(index + 1).x() - 0.02;
            clampedX = Math.max(lo, Math.min(hi, clampedX));
        }
        copy.set(index, new Point(clampedX, clamp01(newY)));
        return new CurveLutData(copy, interpolation, inMin, inMax, outMin, outMax);
    }

    public CurveLutData withAddedPoint(double x, double y) {
        if (points.size() >= MAX_POINTS) {
            return this;
        }
        double cx = Math.max(0.02, Math.min(0.98, clamp01(x)));
        for (Point p : points) {
            if (Math.abs(p.x() - cx) < 0.02) {
                return this;
            }
        }
        List<Point> copy = new ArrayList<>(points);
        copy.add(new Point(cx, clamp01(y)));
        return new CurveLutData(copy, interpolation, inMin, inMax, outMin, outMax);
    }

    public CurveLutData withRemovedPoint(int index) {
        // Never remove endpoints (0 or last) or drop below MIN_POINTS
        if (points.size() <= MIN_POINTS || index <= 0 || index >= points.size() - 1) {
            return this;
        }
        List<Point> copy = new ArrayList<>(points);
        copy.remove(index);
        return new CurveLutData(copy, interpolation, inMin, inMax, outMin, outMax);
    }

    public CurveLutData withPreset(Preset preset) {
        if (preset == null) {
            return this;
        }
        Interpolation interp = (preset == Preset.S_CURVE || preset == Preset.DYNAMO_BELL)
                ? Interpolation.SMOOTH
                : Interpolation.LINEAR;
        return new CurveLutData(preset.points(), interp, inMin, inMax, outMin, outMax);
    }

    public CurveLutData withInterpolation(Interpolation next) {
        return new CurveLutData(points, next, inMin, inMax, outMin, outMax);
    }

    public CurveLutData withRanges(double nextInMin, double nextInMax, double nextOutMin, double nextOutMax) {
        return new CurveLutData(points, interpolation, nextInMin, nextInMax, nextOutMin, nextOutMax);
    }

    public boolean isDefault() {
        if (interpolation != Interpolation.LINEAR
                || Math.abs(inMin) > 1e-6
                || Math.abs(inMax - 1.0) > 1e-6
                || Math.abs(outMin) > 1e-6
                || Math.abs(outMax - 1.0) > 1e-6
                || points.size() != 2) {
            return false;
        }
        return Math.abs(points.get(0).x()) < 1e-6 && Math.abs(points.get(0).y()) < 1e-6
                && Math.abs(points.get(1).x() - 1.0) < 1e-6 && Math.abs(points.get(1).y() - 1.0) < 1e-6;
    }

    private static List<Point> sanitizePoints(List<Point> raw) {
        if (raw == null || raw.size() < MIN_POINTS) {
            return Preset.LINEAR.points();
        }
        List<Point> sorted = new ArrayList<>(Math.min(MAX_POINTS, raw.size()));
        for (Point p : raw) {
            if (p != null && sorted.size() < MAX_POINTS) {
                sorted.add(p);
            }
        }
        if (sorted.size() < MIN_POINTS) {
            return Preset.LINEAR.points();
        }
        sorted.sort(Comparator.comparingDouble(Point::x));
        // Ensure first endpoint is at x=0 and last endpoint is at x=1
        sorted.set(0, new Point(0.0, sorted.get(0).y()));
        int last = sorted.size() - 1;
        sorted.set(last, new Point(1.0, sorted.get(last).y()));
        return List.copyOf(sorted);
    }

    public static double clamp01(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, v));
    }
}

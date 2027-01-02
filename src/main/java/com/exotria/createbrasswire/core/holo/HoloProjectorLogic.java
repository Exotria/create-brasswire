package com.exotria.createbrasswire.core.holo;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java math and state logic for Priority 5A {@code Brass Hologram Emitter (Holo-Projector)}
 * &amp; {@code Topographic Holo-Table} ({@code holo_projector}).
 *
 * <p>Supports 4 client-rendered modes:
 * <ol>
 *   <li>{@link HoloMode#PRIMITIVE}: 3D wireframe primitives gliding along {@code Offset (Vec3)} / {@code Yaw} / {@code Pitch} / {@code Scale}.</li>
 *   <li>{@link HoloMode#BILLBOARD_TEXT}: 3D floating world-space labels with optional {@code FaceCamera} billboarding.</li>
 *   <li>{@link HoloMode#TOPO_TABLE}: 3D amber wireframe terrain relief from client-side heightmaps + live {@code Vec3} pins.</li>
 *   <li>{@link HoloMode#FLIGHT_PLAYBACK}: 60-second Black-Box flight-recorder 3D trajectory &amp; scrub playback.</li>
 * </ol>
 */
public final class HoloProjectorLogic {

    public static final double MAX_OFFSET_RADIUS = 16.0;
    public static final double MIN_SCALE = 0.1;
    public static final double MAX_SCALE = 4.0;
    public static final int DEFAULT_HOLO_RGB = 0xF5B942; // Warm Brass Amber
    public static final int DEFAULT_TEXT_RGB = 0x5CE6C8; // Crisp Telemetry Cyan
    public static final int MAX_FLIGHT_POINTS = 120;
    public static final double BASE_TOPO_WORLD_RADIUS = 32.0;
    public static final double LENS_TOPO_WORLD_RADIUS = 64.0;

    private HoloProjectorLogic() {}

    public enum HoloMode {
        PRIMITIVE(0, "Primitive"),
        BILLBOARD_TEXT(1, "Billboard Text"),
        TOPO_TABLE(2, "Topo Holo-Table"),
        FLIGHT_PLAYBACK(3, "Flight Playback");

        public final int id;
        public final String displayName;

        HoloMode(int id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public static HoloMode fromId(int id) {
            return switch (Math.floorMod(id, 4)) {
                case 1 -> BILLBOARD_TEXT;
                case 2 -> TOPO_TABLE;
                case 3 -> FLIGHT_PLAYBACK;
                default -> PRIMITIVE;
            };
        }
    }

    public enum PrimitiveShape {
        CUBE(0),
        OCTAHEDRON(1),
        PYRAMID(2),
        RING(3),
        AXES(4);

        public final int id;

        PrimitiveShape(int id) {
            this.id = id;
        }

        public static PrimitiveShape fromId(int id) {
            return switch (Math.floorMod(id, 5)) {
                case 1 -> OCTAHEDRON;
                case 2 -> PYRAMID;
                case 3 -> RING;
                case 4 -> AXES;
                default -> CUBE;
            };
        }
    }

    public static HoloMode resolveMode(int rawMode, boolean modeWired, int storedMode, boolean hasText) {
        if (modeWired) {
            return HoloMode.fromId(rawMode);
        }
        if (storedMode > 0) {
            return HoloMode.fromId(storedMode);
        }
        if (hasText) {
            return HoloMode.BILLBOARD_TEXT;
        }
        return HoloMode.PRIMITIVE;
    }

    public static Vec3d clampOffset(Vec3d raw) {
        if (raw == null) {
            return new Vec3d(0.0, 1.25, 0.0);
        }
        double len = Math.sqrt(raw.x() * raw.x() + raw.y() * raw.y() + raw.z() * raw.z());
        if (!Double.isFinite(len) || len <= MAX_OFFSET_RADIUS) {
            return Double.isFinite(len) ? raw : new Vec3d(0.0, 1.25, 0.0);
        }
        double scale = MAX_OFFSET_RADIUS / len;
        return new Vec3d(raw.x() * scale, raw.y() * scale, raw.z() * scale);
    }

    public static double clampScale(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return 1.0;
        }
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, raw));
    }

    public static int parseColorRgb(WireValue val, int fallbackRgb) {
        if (val == null) {
            return fallbackRgb;
        }
        if (val.type() == PortType.VECTOR) {
            Vec3d v = val.asVector();
            int r = clampByte(v.x() <= 1.0 ? v.x() * 255.0 : v.x());
            int g = clampByte(v.y() <= 1.0 ? v.y() * 255.0 : v.y());
            int b = clampByte(v.z() <= 1.0 ? v.z() * 255.0 : v.z());
            return (r << 16) | (g << 8) | b;
        }
        if (val.type() == PortType.STRING) {
            String s = val.asString().trim().toLowerCase(Locale.ROOT);
            if (s.startsWith("#") && s.length() == 7) {
                try {
                    return Integer.parseInt(s.substring(1), 16) & 0xFFFFFF;
                } catch (NumberFormatException ignored) {
                    return fallbackRgb;
                }
            }
            return switch (s) {
                case "amber", "brass", "gold" -> 0xF5B942;
                case "cyan", "aqua" -> 0x5CE6C8;
                case "emerald", "green" -> 0x52E67A;
                case "red", "crimson" -> 0xF25454;
                case "violet", "purple" -> 0xB87AFF;
                case "white" -> 0xF4F7FA;
                default -> fallbackRgb;
            };
        }
        double n = val.asNumber();
        if (!Double.isFinite(n) || n <= 0.0) {
            return fallbackRgb;
        }
        int iv = (int) Math.rint(n);
        if (iv <= 6) {
            return switch (iv) {
                case 1 -> 0xF5B942;
                case 2 -> 0x5CE6C8;
                case 3 -> 0x52E67A;
                case 4 -> 0xF25454;
                case 5 -> 0xB87AFF;
                case 6 -> 0xF4F7FA;
                default -> fallbackRgb;
            };
        }
        return iv & 0xFFFFFF;
    }

    private static int clampByte(double v) {
        if (!Double.isFinite(v)) return 0;
        return Math.max(0, Math.min(255, (int) Math.rint(v)));
    }

    public record TopoGrid(int gridN, double[] normalizedY, double minHeight, double maxHeight) {}

    /**
     * Normalizes a {@code gridN × gridN} terrain height array into {@code [0 .. reliefHeight]}
     * for 3D amber wireframe rendering on the Topographic Holo-Table.
     */
    public static TopoGrid buildTopoGrid(double[] rawHeights, int gridN, double reliefHeight) {
        int n = Math.max(2, gridN);
        int expected = n * n;
        double minH = Double.POSITIVE_INFINITY;
        double maxH = Double.NEGATIVE_INFINITY;
        double[] src = new double[expected];
        for (int i = 0; i < expected; i++) {
            double h = (rawHeights != null && i < rawHeights.length && Double.isFinite(rawHeights[i]))
                    ? rawHeights[i] : 64.0;
            src[i] = h;
            if (h < minH) minH = h;
            if (h > maxH) maxH = h;
        }
        double span = Math.max(4.0, maxH - minH);
        double[] norm = new double[expected];
        double scaleH = Math.max(0.1, reliefHeight);
        for (int i = 0; i < expected; i++) {
            norm[i] = ((src[i] - minH) / span) * scaleH;
        }
        return new TopoGrid(n, norm, minH, maxH);
    }

    /** Projects a world-space {@code Vec3} pin onto the local Topographic Holo-Table surface coordinates. */
    public static Vec3d projectWorldPinToTable(
            Vec3d tableOrigin,
            Vec3d worldPin,
            double worldRadius,
            double tableHalfWidth,
            double minHeight,
            double maxHeight,
            double reliefHeight
    ) {
        if (tableOrigin == null || worldPin == null || worldRadius <= 0.0) {
            return Vec3d.ZERO;
        }
        double nx = Math.max(-1.0, Math.min(1.0, (worldPin.x() - tableOrigin.x()) / worldRadius));
        double nz = Math.max(-1.0, Math.min(1.0, (worldPin.z() - tableOrigin.z()) / worldRadius));
        double span = Math.max(4.0, maxHeight - minHeight);
        double ny = Math.max(0.0, Math.min(1.25, (worldPin.y() - minHeight) / span));
        return new Vec3d(nx * tableHalfWidth, ny * reliefHeight, nz * tableHalfWidth);
    }

    /** Bounded 120-point flight-recorder ring buffer with scrub interpolation for Holo-Table playback. */
    public static final class FlightTrackBuffer {
        private final Deque<Vec3d> points = new ArrayDeque<>();
        private final int capacity;

        public FlightTrackBuffer() {
            this(MAX_FLIGHT_POINTS);
        }

        public FlightTrackBuffer(int capacity) {
            this.capacity = Math.max(4, capacity);
        }

        public void record(Vec3d pos) {
            if (pos == null) return;
            Vec3d last = points.peekLast();
            if (last != null) {
                double dx = pos.x() - last.x();
                double dy = pos.y() - last.y();
                double dz = pos.z() - last.z();
                if ((dx * dx + dy * dy + dz * dz) < 0.04) {
                    return; // deduplicate stationary samples
                }
            }
            while (points.size() >= capacity) {
                points.removeFirst();
            }
            points.addLast(pos);
        }

        public int size() {
            return points.size();
        }

        public List<Vec3d> snapshot() {
            return new ArrayList<>(points);
        }

        public Vec3d sampleScrub(double t) {
            if (points.isEmpty()) {
                return Vec3d.ZERO;
            }
            List<Vec3d> list = snapshot();
            if (list.size() == 1) {
                return list.getFirst();
            }
            double clamped = Double.isFinite(t) ? Math.max(0.0, Math.min(1.0, t)) : 0.0;
            double scaled = clamped * (list.size() - 1);
            int idx = Math.min(list.size() - 2, (int) Math.floor(scaled));
            double frac = scaled - idx;
            Vec3d a = list.get(idx);
            Vec3d b = list.get(idx + 1);
            return new Vec3d(
                    a.x() + (b.x() - a.x()) * frac,
                    a.y() + (b.y() - a.y()) * frac,
                    a.z() + (b.z() - a.z()) * frac
            );
        }

        public void clear() {
            points.clear();
        }
    }
}

package com.exotria.createbrasswire.core.spline;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable pure-Java configuration for a {@code Brass Spline / Waypoint Track Chip}
 * ({@code chip:spline_track}).
 *
 * <p>All control points are stored strictly as container-relative {@link Vec3d} offsets from the
 * host board center so spline tracks survive Create Schematics, moving Contraptions, and Sable
 * airships cleanly.
 */
public record SplineTrackData(
        List<Vec3d> waypoints,
        double tension,
        boolean closedLoop,
        boolean showRibbonDefault,
        RibbonStyle ribbonStyle,
        int ribbonColorRgb,
        float ribbonWidth,
        boolean usingDefaultDemo
) {
    public static final int MIN_WAYPOINTS = 2;
    public static final int MAX_WAYPOINTS = 16;
    public static final double MAX_OFFSET_MAGNITUDE = 256.0;
    public static final double DEFAULT_TENSION = 0.5;
    public static final float MIN_RIBBON_WIDTH = 0.02f;
    public static final float MAX_RIBBON_WIDTH = 0.25f;
    public static final float DEFAULT_RIBBON_WIDTH = 0.07f;
    public static final int DEFAULT_COLOR_RGB = 0x4CE0D8;

    public static final int[] COLOR_PRESETS = {
            0x4CE0D8, // Phosphor Cyan
            0xF2B84B, // Warm Brass Amber
            0x5AE68A, // Signal Emerald
            0xF06868, // Caution Coral
            0xC080F0, // Resonance Violet
            0xE8EEF2  // Crisp Ivory
    };

    public enum RibbonStyle {
        PHOSPHOR_LASER(0, "Laser"),
        GLOWING_RIBBON(1, "Ribbon"),
        DOTTED_TRAJECTORY(2, "Dotted"),
        BRASS_GUIDE_RAIL(3, "Brass Rail");

        private final int id;
        private final String label;

        RibbonStyle(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public int id() {
            return id;
        }

        public String label() {
            return label;
        }

        public RibbonStyle next() {
            RibbonStyle[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static RibbonStyle byId(int id) {
            for (RibbonStyle s : values()) {
                if (s.id == id) {
                    return s;
                }
            }
            return PHOSPHOR_LASER;
        }
    }

    public SplineTrackData {
        List<Vec3d> cleaned = new ArrayList<>();
        if (waypoints != null) {
            for (Vec3d wp : waypoints) {
                if (cleaned.size() >= MAX_WAYPOINTS) {
                    break;
                }
                cleaned.add(sanitizeWaypoint(wp));
            }
        }
        waypoints = Collections.unmodifiableList(cleaned);
        tension = sanitizeTension(tension);
        ribbonStyle = ribbonStyle == null ? RibbonStyle.PHOSPHOR_LASER : ribbonStyle;
        ribbonColorRgb = ribbonColorRgb & 0xFFFFFF;
        ribbonWidth = sanitizeWidth(ribbonWidth);
    }

    public static SplineTrackData createDefault() {
        return new SplineTrackData(
                List.of(
                        new Vec3d(0.0, 1.0, 0.0),
                        new Vec3d(0.0, 2.5, 2.0),
                        new Vec3d(0.0, 1.0, 4.0)
                ),
                DEFAULT_TENSION,
                false,
                false,
                RibbonStyle.PHOSPHOR_LASER,
                DEFAULT_COLOR_RGB,
                DEFAULT_RIBBON_WIDTH,
                true
        );
    }

    public static Vec3d sanitizeWaypoint(Vec3d raw) {
        if (raw == null) {
            return Vec3d.ZERO;
        }
        return new Vec3d(
                clampCoord(raw.x()),
                clampCoord(raw.y()),
                clampCoord(raw.z())
        );
    }

    private static double clampCoord(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        return Math.max(-MAX_OFFSET_MAGNITUDE, Math.min(MAX_OFFSET_MAGNITUDE, v));
    }

    public static double sanitizeTension(double raw) {
        if (!Double.isFinite(raw)) {
            return DEFAULT_TENSION;
        }
        return Math.max(0.0, Math.min(1.0, raw));
    }

    public static float sanitizeWidth(float raw) {
        if (!Float.isFinite(raw)) {
            return DEFAULT_RIBBON_WIDTH;
        }
        return Math.max(MIN_RIBBON_WIDTH, Math.min(MAX_RIBBON_WIDTH, raw));
    }

    public boolean isValidTrack() {
        return waypoints.size() >= MIN_WAYPOINTS;
    }

    public boolean isDefault() {
        return usingDefaultDemo
                && Math.abs(tension - DEFAULT_TENSION) < 1e-6
                && !closedLoop
                && !showRibbonDefault
                && ribbonStyle == RibbonStyle.PHOSPHOR_LASER
                && ribbonColorRgb == DEFAULT_COLOR_RGB;
    }

    public SplineTrackData appendWaypoint(Vec3d relativeOffset) {
        List<Vec3d> next = usingDefaultDemo ? new ArrayList<>() : new ArrayList<>(waypoints);
        if (next.size() >= MAX_WAYPOINTS) {
            return this;
        }
        next.add(sanitizeWaypoint(relativeOffset));
        return new SplineTrackData(
                next, tension, closedLoop, showRibbonDefault, ribbonStyle, ribbonColorRgb, ribbonWidth, false
        );
    }

    public SplineTrackData removeWaypoint(int index) {
        if (index < 0 || index >= waypoints.size()) {
            return this;
        }
        List<Vec3d> next = new ArrayList<>(waypoints);
        next.remove(index);
        return new SplineTrackData(
                next, tension, closedLoop, showRibbonDefault, ribbonStyle, ribbonColorRgb, ribbonWidth, false
        );
    }

    public SplineTrackData moveWaypoint(int index, int delta) {
        int target = index + delta;
        if (index < 0 || index >= waypoints.size() || target < 0 || target >= waypoints.size() || index == target) {
            return this;
        }
        List<Vec3d> next = new ArrayList<>(waypoints);
        Vec3d moved = next.remove(index);
        next.add(target, moved);
        return new SplineTrackData(
                next, tension, closedLoop, showRibbonDefault, ribbonStyle, ribbonColorRgb, ribbonWidth, false
        );
    }

    public SplineTrackData clearWaypoints() {
        return new SplineTrackData(
                List.of(), tension, closedLoop, showRibbonDefault, ribbonStyle, ribbonColorRgb, ribbonWidth, false
        );
    }

    public SplineTrackData withParams(
            double nextTension,
            boolean nextClosedLoop,
            boolean nextShowRibbon,
            RibbonStyle nextStyle,
            int nextColorRgb,
            float nextWidth
    ) {
        return new SplineTrackData(
                waypoints, nextTension, nextClosedLoop, nextShowRibbon, nextStyle, nextColorRgb, nextWidth, usingDefaultDemo
        );
    }
}

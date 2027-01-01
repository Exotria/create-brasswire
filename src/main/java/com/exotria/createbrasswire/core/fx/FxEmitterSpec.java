package com.exotria.createbrasswire.core.fx;

import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure-Java specification, curated survival-safe particle presets, port definitions, and
 * safety clamping helpers for the Consolidated FX Emitter 3x3 chip ({@code Particles},
 * {@code Trail}, and {@code Tesla Arc} modes).
 */
public final class FxEmitterSpec {

    public static final String DEFAULT_PARTICLE_ID = "minecraft:dust";
    public static final int DEFAULT_PARTICLE_RGB = 0xFBBF24;
    public static final int DEFAULT_TRAIL_RGB = 0x38BDF8;
    public static final int DEFAULT_ARC_RGB = 0x60A5FA;

    public static final double MIN_RATE_HZ = 0.5;
    public static final double MAX_RATE_HZ = 20.0;
    public static final double DEFAULT_RATE_HZ = 5.0;

    public static final double MIN_SIZE = 0.1;
    public static final double MAX_SIZE = 4.0;
    public static final double DEFAULT_SIZE = 1.0;

    public static final double MIN_SPREAD = 0.0;
    public static final double MAX_SPREAD = 4.0;
    public static final double DEFAULT_SPREAD = 0.15;

    public static final double MIN_WIDTH = 0.02;
    public static final double MAX_WIDTH = 1.0;
    public static final double DEFAULT_WIDTH = 0.14;

    public static final double MIN_LIFETIME_SEC = 0.1;
    public static final double MAX_LIFETIME_SEC = 8.0;
    public static final double DEFAULT_LIFETIME_SEC = 1.5;

    public static final double MIN_ARC_INTENSITY = 0.5;
    public static final double MAX_ARC_INTENSITY = 3.0;
    public static final double DEFAULT_ARC_INTENSITY = 1.0;

    public static final int MAX_PARTICLE_ID_LEN = 96;

    private FxEmitterSpec() {}

    public enum FxMode {
        PARTICLES("particles", "Particles", "fx_particles"),
        TRAIL("trail", "Trail", "fx_trail"),
        TESLA_ARC("tesla_arc", "Tesla Arc", "fx_tesla");

        private final String serializedName;
        private final String displayName;
        private final String spriteKey;

        FxMode(String serializedName, String displayName, String spriteKey) {
            this.serializedName = serializedName;
            this.displayName = displayName;
            this.spriteKey = spriteKey;
        }

        public String serializedName() { return serializedName; }
        public String displayName() { return displayName; }
        public String spriteKey() { return spriteKey; }

        public FxMode next() {
            FxMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static FxMode byName(String name) {
            if (name == null) return PARTICLES;
            for (FxMode m : values()) {
                if (m.serializedName.equalsIgnoreCase(name)) return m;
            }
            return PARTICLES;
        }
    }

    public record ParticlePreset(String id, String displayName, boolean colorable) {}

    /**
     * Curated survival-safe particle presets pinned to the top of the Searchable Particle Browser.
     */
    public static final List<ParticlePreset> CURATED_PRESETS = List.of(
            new ParticlePreset("minecraft:dust", "Colored Dust (RGB)", true),
            new ParticlePreset("minecraft:electric_spark", "Electric Spark", false),
            new ParticlePreset("minecraft:flame", "Flame", false),
            new ParticlePreset("minecraft:soul_fire_flame", "Soul Flame", false),
            new ParticlePreset("minecraft:smoke", "Smoke", false),
            new ParticlePreset("minecraft:campfire_cosy_smoke", "Steam Plume", false),
            new ParticlePreset("minecraft:cloud", "Cloud Puff", false),
            new ParticlePreset("minecraft:end_rod", "Brass Spark", false),
            new ParticlePreset("minecraft:glow", "Glow Mote", false),
            new ParticlePreset("minecraft:scrape", "Copper Scrape", false),
            new ParticlePreset("minecraft:wax_on", "Golden Glint", false),
            new ParticlePreset("minecraft:crit", "Crit Spark", false),
            new ParticlePreset("minecraft:enchant", "Glyph Spark", false),
            new ParticlePreset("minecraft:note", "Musical Note", false),
            new ParticlePreset("minecraft:bubble", "Bubble", false),
            new ParticlePreset("minecraft:snowflake", "Frost Flake", false),
            new ParticlePreset("minecraft:portal", "Phase Drift", false),
            new ParticlePreset("minecraft:sculk_charge_pop", "Acoustic Pop", false)
    );

    private static final Set<String> CURATED_ID_SET;
    static {
        Set<String> set = new LinkedHashSet<>();
        for (ParticlePreset p : CURATED_PRESETS) {
            set.add(p.id());
        }
        CURATED_ID_SET = Collections.unmodifiableSet(set);
    }

    public static final List<PortSpec> PARTICLE_PORTS = List.of(
            PortSpec.numberInput("Active", 0.0),
            PortSpec.numberInput("Rate", DEFAULT_RATE_HZ),
            PortSpec.targetInput("Target"),
            PortSpec.vectorInput("Pos"),
            PortSpec.vectorInput("Velocity"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(DEFAULT_PARTICLE_RGB)),
            PortSpec.numberInput("Size", DEFAULT_SIZE),
            PortSpec.numberInput("Spread", DEFAULT_SPREAD),
            PortSpec.stringInput("ParticleId")
    );

    public static final List<PortSpec> TRAIL_PORTS = List.of(
            PortSpec.numberInput("Active", 0.0),
            PortSpec.targetInput("Target"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(DEFAULT_TRAIL_RGB)),
            PortSpec.numberInput("Width", DEFAULT_WIDTH),
            PortSpec.numberInput("Lifetime", DEFAULT_LIFETIME_SEC)
    );

    public static final List<PortSpec> TESLA_ARC_PORTS = List.of(
            PortSpec.numberInput("Active", 0.0),
            PortSpec.vectorInput("StartPos"),
            PortSpec.vectorInput("EndPos"),
            PortSpec.targetInput("Target"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(DEFAULT_ARC_RGB)),
            PortSpec.numberInput("Intensity", DEFAULT_ARC_INTENSITY)
    );

    public static List<PortSpec> portsForMode(FxMode mode) {
        if (mode == null) return PARTICLE_PORTS;
        return switch (mode) {
            case PARTICLES -> PARTICLE_PORTS;
            case TRAIL -> TRAIL_PORTS;
            case TESLA_ARC -> TESLA_ARC_PORTS;
        };
    }

    public static boolean isCuratedSurvivalSafe(String particleId) {
        return particleId != null && CURATED_ID_SET.contains(particleId.toLowerCase(Locale.ROOT));
    }

    /**
     * Normalizes a raw particle ID string into a safe {@code namespace:path} resource location string,
     * falling back to {@link #DEFAULT_PARTICLE_ID} if blank or invalid.
     */
    public static String sanitizeParticleId(String raw) {
        if (raw == null) {
            return DEFAULT_PARTICLE_ID;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty() || trimmed.length() > MAX_PARTICLE_ID_LEN) {
            return DEFAULT_PARTICLE_ID;
        }
        if (!trimmed.contains(":")) {
            trimmed = "minecraft:" + trimmed;
        }
        int colon = trimmed.indexOf(':');
        if (colon <= 0 || colon == trimmed.length() - 1 || trimmed.indexOf(':', colon + 1) >= 0) {
            return DEFAULT_PARTICLE_ID;
        }
        String ns = trimmed.substring(0, colon);
        String path = trimmed.substring(colon + 1);
        if (!isValidNamespace(ns) || !isValidPath(path)) {
            return DEFAULT_PARTICLE_ID;
        }
        return trimmed;
    }

    /**
     * Resolves the effective particle ID enforcing survival-safe gating when full registry access is disabled.
     */
    public static String resolveAllowedParticleId(String rawId, boolean allowFullRegistry) {
        String clean = sanitizeParticleId(rawId);
        if (allowFullRegistry || isCuratedSurvivalSafe(clean)) {
            return clean;
        }
        return DEFAULT_PARTICLE_ID;
    }

    public static double clampRateHz(double raw) {
        return clampFinite(raw, MIN_RATE_HZ, MAX_RATE_HZ, DEFAULT_RATE_HZ);
    }

    public static double clampSize(double raw) {
        return clampFinite(raw, MIN_SIZE, MAX_SIZE, DEFAULT_SIZE);
    }

    public static double clampSpread(double raw) {
        return clampFinite(raw, MIN_SPREAD, MAX_SPREAD, DEFAULT_SPREAD);
    }

    public static double clampWidth(double raw) {
        return clampFinite(raw, MIN_WIDTH, MAX_WIDTH, DEFAULT_WIDTH);
    }

    public static double clampLifetimeSec(double raw) {
        return clampFinite(raw, MIN_LIFETIME_SEC, MAX_LIFETIME_SEC, DEFAULT_LIFETIME_SEC);
    }

    public static double clampArcIntensity(double raw) {
        return clampFinite(raw, MIN_ARC_INTENSITY, MAX_ARC_INTENSITY, DEFAULT_ARC_INTENSITY);
    }

    /**
     * Clamps a target point to stay within {@code maxRadius} blocks of {@code origin}.
     */
    public static Vec3d clampPointWithinRadius(Vec3d origin, Vec3d target, double maxRadius) {
        if (origin == null || target == null) {
            return origin != null ? origin : Vec3d.ZERO;
        }
        double cap = Math.max(1.0, Double.isFinite(maxRadius) ? maxRadius : 32.0);
        double dx = sanitizeNum(target.x()) - origin.x();
        double dy = sanitizeNum(target.y()) - origin.y();
        double dz = sanitizeNum(target.z()) - origin.z();
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq <= cap * cap) {
            return new Vec3d(origin.x() + dx, origin.y() + dy, origin.z() + dz);
        }
        double inv = cap / Math.sqrt(distSq);
        return new Vec3d(origin.x() + dx * inv, origin.y() + dy * inv, origin.z() + dz * inv);
    }

    /**
     * Clamps a particle velocity vector to prevent extreme launch speeds.
     */
    public static Vec3d clampVelocity(Vec3d vel) {
        if (vel == null) {
            return Vec3d.ZERO;
        }
        double vx = clampFinite(vel.x(), -4.0, 4.0, 0.0);
        double vy = clampFinite(vel.y(), -4.0, 4.0, 0.0);
        double vz = clampFinite(vel.z(), -4.0, 4.0, 0.0);
        return new Vec3d(vx, vy, vz);
    }

    public static int decodeColor(WireValue value, int fallbackRgb) {
        return WireColor.decodeRgb(value, fallbackRgb);
    }

    private static boolean isValidNamespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.')) {
                return false;
            }
        }
        return !s.isEmpty();
    }

    private static boolean isValidPath(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == '/')) {
                return false;
            }
        }
        return !s.isEmpty();
    }

    private static double sanitizeNum(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }

    private static double clampFinite(double v, double lo, double hi, double def) {
        if (!Double.isFinite(v)) return def;
        return Math.max(lo, Math.min(hi, v));
    }
}

package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.Locale;

/**
 * Pure-Java spectrum classifier, 4-slot overlapping vibration buffer, and Warden heartbeat math
 * for {@code Wired Sculk Acoustic Sensor} ({@code wire_sculk_sensor}).
 *
 * <p>Covers three physical acoustic bands:
 * <ul>
 *   <li><b>Infrasound ({@code < 20 Hz}):</b> explosions, Warden heartbeats/roars, heavy machinery.</li>
 *   <li><b>Audible ({@code 20..20,000 Hz}):</b> footsteps, doors, chimes, combat, bells.</li>
 *   <li><b>Ultrasound ({@code > 20,000 Hz}):</b> sculk shrieks, ultrasonic rangefinder pings, bats.</li>
 * </ul>
 */
public final class SculkAcousticLogic {

    public static final int MAX_SLOTS = 4;
    public static final int DEFAULT_EVENT_TTL_TICKS = 20;
    public static final double MIN_RADIUS = 4.0;
    public static final double MAX_RADIUS = 24.0;
    public static final double DEFAULT_RADIUS = 16.0;
    public static final double INFRASOUND_CEILING_HZ = 20.0;
    public static final double ULTRASOUND_FLOOR_HZ = 20_000.0;

    public record AcousticEvent(
            String soundName,
            Vec3d worldPos,
            double distance,
            double frequencyHz,
            TargetRef source,
            double wardenHeartbeatHz,
            double wardenAgitation
    ) {}

    private SculkAcousticLogic() {}

    public static double clampRadius(double raw) {
        if (!Double.isFinite(raw) || raw <= 0.0) {
            return DEFAULT_RADIUS;
        }
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, raw));
    }

    /** Estimates realistic physical frequency (Hz) from a Minecraft {@code GameEvent} or custom ID. */
    public static double classifyFrequencyHz(String eventId) {
        if (eventId == null || eventId.isEmpty()) {
            return 440.0;
        }
        String low = eventId.toLowerCase(Locale.ROOT);
        // Infrasound (< 20 Hz)
        if (low.contains("heartbeat")) return 1.5;
        if (low.contains("explode") || low.contains("lightning")) return 12.0;
        if (low.contains("roar") || low.contains("sonic_boom")) return 16.0;
        if (low.contains("piston") || low.contains("prime_fuse")) return 18.0;

        // Ultrasound (> 20,000 Hz)
        if (low.contains("ultrasonic")) return 40_000.0;
        if (low.contains("shriek") || low.contains("sculk")) return 28_500.0;
        if (low.contains("flap") || low.contains("reson")) return 24_000.0;

        // Audible spectrum (20..20,000 Hz)
        if (low.contains("step") || low.contains("swim") || low.contains("splash")) return 140.0;
        if (low.contains("block_place") || low.contains("block_destroy") || low.contains("hit_ground")) return 220.0;
        if (low.contains("door") || low.contains("container") || low.contains("activate")) return 380.0;
        if (low.contains("instrument") || low.contains("note_block")) return 520.0;
        if (low.contains("projectile") || low.contains("shoot")) return 980.0;
        if (low.contains("damage") || low.contains("death")) return 640.0;
        return 440.0;
    }

    public static boolean isInfrasound(double freqHz) {
        return Double.isFinite(freqHz) && freqHz > 0.0 && freqHz < INFRASOUND_CEILING_HZ;
    }

    public static boolean isUltrasound(double freqHz) {
        return Double.isFinite(freqHz) && freqHz > ULTRASOUND_FLOOR_HZ;
    }

    /** Maps Vanilla Warden anger ({@code 0..150}) to normalized agitation ({@code 0..1}). */
    public static double computeWardenAgitation(int angerLevel) {
        return Math.max(0.0, Math.min(1.0, angerLevel / 150.0));
    }

    /** Maps Warden agitation ({@code 0..1}) to heartbeat rate ({@code 0.8..3.2 Hz} infrasound). */
    public static double computeWardenHeartbeatHz(double agitation) {
        double a = Math.max(0.0, Math.min(1.0, agitation));
        return 0.8 + a * 2.4;
    }

    /** Checks whether an acoustic event passes frequency band and optional substring name filter. */
    public static boolean matchesFilter(
            String soundName,
            double freqHz,
            double minFreqHz,
            double maxFreqHz,
            String nameFilter
    ) {
        double lo = Double.isFinite(minFreqHz) ? Math.max(0.0, minFreqHz) : 0.0;
        double hi = (Double.isFinite(maxFreqHz) && maxFreqHz > 0.0) ? maxFreqHz : 100_000.0;
        if (freqHz < lo || freqHz > hi) {
            return false;
        }
        if (nameFilter != null && !nameFilter.isBlank()) {
            String needle = nameFilter.trim().toLowerCase(Locale.ROOT);
            String hay = soundName == null ? "" : soundName.toLowerCase(Locale.ROOT);
            return hay.contains(needle);
        }
        return true;
    }

    /** 4-slot concurrent overlapping acoustic capture buffer with per-slot TTL decay. */
    public static final class FourSlotBuffer {
        private final AcousticEvent[] slots = new AcousticEvent[MAX_SLOTS];
        private final int[] ttls = new int[MAX_SLOTS];

        /** Pushes a new acoustic event into slot 0 (shifting older active events down to 1..3). */
        public void push(AcousticEvent event, int ttlTicks) {
            if (event == null) {
                return;
            }
            int ttl = Math.max(1, ttlTicks);
            for (int i = MAX_SLOTS - 1; i > 0; i--) {
                slots[i] = slots[i - 1];
                ttls[i] = ttls[i - 1];
            }
            slots[0] = event;
            ttls[0] = ttl;
        }

        /** Decays TTLs by {@code deltaTicks}. Returns {@code true} if any slot expired. */
        public boolean tickDecay(int deltaTicks) {
            int step = Math.max(1, deltaTicks);
            boolean changed = false;
            for (int i = 0; i < MAX_SLOTS; i++) {
                if (ttls[i] > 0) {
                    ttls[i] = Math.max(0, ttls[i] - step);
                    if (ttls[i] == 0) {
                        slots[i] = null;
                        changed = true;
                    }
                }
            }
            return changed;
        }

        public int activeCount() {
            int c = 0;
            for (int i = 0; i < MAX_SLOTS; i++) {
                if (slots[i] != null && ttls[i] > 0) {
                    c++;
                }
            }
            return c;
        }

        public boolean isActive() {
            return activeCount() > 0;
        }

        public AcousticEvent getSlot(int index) {
            if (index < 0 || index >= MAX_SLOTS) {
                return null;
            }
            return ttls[index] > 0 ? slots[index] : null;
        }
    }
}

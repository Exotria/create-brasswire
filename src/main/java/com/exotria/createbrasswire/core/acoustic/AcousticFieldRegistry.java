package com.exotria.createbrasswire.core.acoustic;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java per-dimension acoustic field &amp; subterranean telegraph registry for
 * {@code Multi-Purpose Brass Speaker / Klaxon} ({@code wire_speaker}).
 *
 * <p>Supports:
 * <ul>
 *   <li>Three-band acoustic spectrum: Infrasound ({@code < 20 Hz}), Audible ({@code 20..20,000 Hz}),
 *       and Ultrasound ({@code > 20,000 Hz})</li>
 *   <li><b>Active Noise Cancellation (180° Phase Inversion)</b>: vector-sums phasors across matching
 *       emitters ({@code ±2%} frequency match) so opposing phases cancel cleanly to zero</li>
 *   <li><b>Ultrasonic Mob Repeller Bands</b>: maps ultrasonic kHz windows to mob families</li>
 *   <li><b>Subterranean Infrasonic Telegraph</b>: penetrates solid stone up to {@code 256m}</li>
 * </ul>
 */
public final class AcousticFieldRegistry {

    public static final double INFRASOUND_MAX_HZ = 20.0;
    public static final double ULTRASOUND_MIN_HZ = 20_000.0;
    public static final double SHATTER_MIN_HZ = 38_000.0;
    public static final double TELEGRAPH_MAX_RANGE = 256.0;

    private static final Map<String, Map<String, Emitter>> EMITTERS_BY_DIM = new HashMap<>();

    private AcousticFieldRegistry() {}

    public enum Band {
        SILENT("silent"),
        INFRASOUND("infrasound"),
        AUDIBLE("audible"),
        ULTRASOUND("ultrasound");

        public final String id;

        Band(String id) {
            this.id = id;
        }
    }

    public enum RepelFamily {
        NONE,
        CREEPER,
        UNDEAD,
        ARTHROPOD,
        PASSIVE
    }

    public record Emitter(
            String nodeId,
            Vec3d pos,
            double frequencyHz,
            double amplitude,
            double phaseDeg,
            double radius,
            String telegraphKey,
            String telegraphMessage
    ) {}

    public record TelegraphSample(boolean active, String message, double signalStrength) {
        public static final TelegraphSample EMPTY = new TelegraphSample(false, "", 0.0);
    }

    public static Band classifyBand(double frequencyHz, double amplitude) {
        if (!Double.isFinite(frequencyHz) || !Double.isFinite(amplitude) || amplitude <= 0.01 || frequencyHz <= 0.0) {
            return Band.SILENT;
        }
        if (frequencyHz < INFRASOUND_MAX_HZ) {
            return Band.INFRASOUND;
        }
        if (frequencyHz > ULTRASOUND_MIN_HZ) {
            return Band.ULTRASOUND;
        }
        return Band.AUDIBLE;
    }

    /** Maps ultrasonic frequencies ({@code > 20 kHz}) to repelled mob families. */
    public static RepelFamily classifyRepelFamily(double frequencyHz) {
        if (!Double.isFinite(frequencyHz) || frequencyHz < 22_000.0 || frequencyHz >= SHATTER_MIN_HZ) {
            return RepelFamily.NONE;
        }
        if (frequencyHz < 26_000.0) return RepelFamily.CREEPER;
        if (frequencyHz < 30_000.0) return RepelFamily.UNDEAD;
        if (frequencyHz < 34_000.0) return RepelFamily.ARTHROPOD;
        return RepelFamily.PASSIVE;
    }

    /** True when frequency &amp; amplitude satisfy short-cone {@code #create_brasswire:brittle} shattering. */
    public static boolean canShatterBrittle(double frequencyHz, double amplitude) {
        return Double.isFinite(frequencyHz) && Double.isFinite(amplitude)
                && frequencyHz >= SHATTER_MIN_HZ && amplitude >= 0.85;
    }

    /** True when ultrasonic frequency is tuned into the Workshop Ultrasonic Bath cleaning window ({@code 26..36 kHz}). */
    public static boolean isUltrasonicCleanerActive(double frequencyHz, double amplitude) {
        return Double.isFinite(frequencyHz) && Double.isFinite(amplitude)
                && frequencyHz >= 26_000.0 && frequencyHz <= 36_000.0 && amplitude >= 0.5;
    }

    public static void upsertEmitter(String dimId, Emitter emitter) {
        if (dimId == null || emitter == null || emitter.nodeId() == null) return;
        EMITTERS_BY_DIM.computeIfAbsent(dimId, k -> new HashMap<>()).put(emitter.nodeId(), emitter);
    }

    public static void removeEmitter(String dimId, String nodeId) {
        if (dimId == null || nodeId == null) return;
        Map<String, Emitter> map = EMITTERS_BY_DIM.get(dimId);
        if (map != null) {
            map.remove(nodeId);
            if (map.isEmpty()) {
                EMITTERS_BY_DIM.remove(dimId);
            }
        }
    }

    public static void clearDimension(String dimId) {
        if (dimId != null) EMITTERS_BY_DIM.remove(dimId);
    }

    public static void clearAll() {
        EMITTERS_BY_DIM.clear();
    }

    /**
     * Computes phasor-summed net acoustic amplitude at {@code pos} for {@code targetFreqHz}.
     * Two equal-amplitude emitters matching frequency within {@code ±2%} at {@code 180°} phase
     * difference destructively interfere to {@code ~0.0} (Active Noise Cancellation!).
     */
    public static double computeNetAmplitudeAt(String dimId, Vec3d pos, double targetFreqHz) {
        if (dimId == null || pos == null || !Double.isFinite(targetFreqHz) || targetFreqHz <= 0.0) {
            return 0.0;
        }
        Map<String, Emitter> map = EMITTERS_BY_DIM.get(dimId);
        if (map == null || map.isEmpty()) {
            return 0.0;
        }
        double sumReal = 0.0;
        double sumImag = 0.0;
        for (Emitter e : map.values()) {
            if (e.amplitude() <= 0.01) continue;
            double freqDiff = Math.abs(e.frequencyHz() - targetFreqHz) / targetFreqHz;
            if (freqDiff > 0.025) continue;
            double dist = pos.distanceTo(e.pos());
            if (dist > e.radius() + 1e-6) continue;
            double atten = Math.max(0.0, 1.0 - (dist / Math.max(1.0, e.radius())));
            double localAmp = e.amplitude() * atten;
            double rad = Math.toRadians(e.phaseDeg());
            sumReal += localAmp * Math.cos(rad);
            sumImag += localAmp * Math.sin(rad);
        }
        return Math.hypot(sumReal, sumImag);
    }

    /**
     * Receives the strongest long-range ({@code <= 256m}) Infrasonic Subterranean Telegraph signal
     * matching {@code telegraphKey} from any other emitter in {@code dimId}.
     */
    public static TelegraphSample receiveTelegraph(String dimId, String selfNodeId, Vec3d listenerPos, String telegraphKey) {
        if (dimId == null || listenerPos == null || telegraphKey == null || telegraphKey.isBlank()) {
            return TelegraphSample.EMPTY;
        }
        String normKey = telegraphKey.trim().toLowerCase(Locale.ROOT);
        Map<String, Emitter> map = EMITTERS_BY_DIM.get(dimId);
        if (map == null || map.isEmpty()) {
            return TelegraphSample.EMPTY;
        }
        double bestStrength = 0.0;
        String bestMsg = "";
        for (Emitter e : map.values()) {
            if (e.nodeId().equals(selfNodeId)) continue;
            if (classifyBand(e.frequencyHz(), e.amplitude()) != Band.INFRASOUND) continue;
            if (e.telegraphKey() == null || !e.telegraphKey().trim().toLowerCase(Locale.ROOT).equals(normKey)) continue;
            double dist = listenerPos.distanceTo(e.pos());
            if (dist > TELEGRAPH_MAX_RANGE + 1e-6) continue;
            double strength = Math.max(0.0, Math.min(1.0, (1.0 - dist / TELEGRAPH_MAX_RANGE) * e.amplitude()));
            if (strength > bestStrength) {
                bestStrength = strength;
                bestMsg = e.telegraphMessage() != null ? e.telegraphMessage() : "";
            }
        }
        return bestStrength > 0.01 ? new TelegraphSample(true, bestMsg, bestStrength) : TelegraphSample.EMPTY;
    }
}

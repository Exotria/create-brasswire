package com.exotria.createbrasswire.core.phonograph;

/**
 * Pure-Java playback, turntable-scratch, beat-envelope, and hidden Makers B-side
 * {@code SubCarrier} math for the {@code Brass Phonograph / Record Lathe}.
 */
public final class PhonographLogic {

    public static final double MIN_SPEED = -2.0;
    public static final double MAX_SPEED = 2.0;
    public static final double DEFAULT_SPEED = 1.0;

    public record PlaybackStep(
            double nextProgress,
            boolean playing,
            boolean finishedPulse
    ) {}

    private PhonographLogic() {}

    public static double sanitizeSpeed(double raw) {
        if (!Double.isFinite(raw)) {
            return DEFAULT_SPEED;
        }
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, raw));
    }

    public static double clampProgress(double raw) {
        if (!Double.isFinite(raw)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, raw));
    }

    /**
     * Advances playback by 1 server tick (1/20 s) supporting forward/reverse {@code speed (-2..+2)},
     * {@code loop}, and positional turntable {@code scrub (0..1)} mode.
     */
    public static PlaybackStep stepPlayback(
            double currentProgress,
            double durationSeconds,
            boolean playHigh,
            boolean loopHigh,
            double speedInput,
            boolean scrubWired,
            double scrubInput
    ) {
        if (!Double.isFinite(durationSeconds) || durationSeconds <= 1e-4) {
            return new PlaybackStep(0.0, false, false);
        }

        if (scrubWired) {
            double p = clampProgress(scrubInput);
            return new PlaybackStep(p, false, false);
        }

        if (!playHigh) {
            return new PlaybackStep(clampProgress(currentProgress), false, false);
        }

        double speed = sanitizeSpeed(speedInput);
        if (Math.abs(speed) < 1e-4) {
            return new PlaybackStep(clampProgress(currentProgress), false, false);
        }

        double deltaProgress = (speed / 20.0) / durationSeconds;
        double next = clampProgress(currentProgress) + deltaProgress;

        if (next >= 1.0) {
            if (loopHigh) {
                double wrapped = next % 1.0;
                return new PlaybackStep(wrapped, true, true);
            }
            return new PlaybackStep(1.0, false, true);
        }
        if (next <= 0.0 && speed < 0.0) {
            if (loopHigh) {
                double wrapped = ((next % 1.0) + 1.0) % 1.0;
                return new PlaybackStep(wrapped, true, true);
            }
            return new PlaybackStep(0.0, false, true);
        }
        return new PlaybackStep(next, true, false);
    }

    /**
     * Deterministic center-label tint preserved when polishing a Vanilla music disc into a
     * {@code Resurfaced Vinyl Disc}.
     */
    public static int labelColorForDiscId(String discId) {
        if (discId == null || discId.isBlank()) {
            return VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
        }
        String key = discId.toLowerCase();
        if (key.contains("13")) return 0xF5D042;       // Gold
        if (key.contains("cat")) return 0x52D868;      // Emerald green
        if (key.contains("blocks")) return 0xE87A42;   // Orange-coral
        if (key.contains("chirp")) return 0xD93838;    // Crimson
        if (key.contains("far")) return 0x86E064;      // Lime
        if (key.contains("mall")) return 0xA86CE8;     // Amethyst violet
        if (key.contains("mellohi")) return 0xD882E0;  // Lavender-magenta
        if (key.contains("stal")) return 0x3B4046;     // Obsidian charcoal
        if (key.contains("strad")) return 0xEAECEF;    // Pearl white
        if (key.contains("ward")) return 0x2FA89A;     // Deep teal
        if (key.contains("11")) return 0x5A5E66;       // Cracked slate
        if (key.contains("wait")) return 0x5CA8E8;     // Sky blue
        if (key.contains("otherside")) return 0x4CE0C4;// Cyan-emerald
        if (key.contains("pigstep")) return 0xC83E4D;  // Piglin crimson-gold
        if (key.contains("relic")) return 0xC96F4B;    // Trail-ruins terracotta
        if (key.contains("creator")) return 0x4DB89E;  // Oxidized copper
        if (key.contains("precipice")) return 0x52A8B8;// Trial chamber turquoise
        if (key.endsWith(":5") || key.contains("music_disc_5")) return 0x2C7A8C; // Sculk echo blue
        return VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
    }

    /**
     * Smooth rhythmic beat envelope ({@code 0.0..1.0}) synthesized from a Vanilla disc's BPM so
     * un-wiped Vanilla discs can drive wired stage lights and kinetic displays.
     */
    public static double beatEnvelope(String discId, double elapsedSeconds) {
        if (!Double.isFinite(elapsedSeconds) || elapsedSeconds < 0.0) {
            return 0.0;
        }
        double bpm = bpmForDisc(discId);
        double phase = (elapsedSeconds * (bpm / 60.0)) % 1.0;
        // Sharp punchy kick-like attack decaying exponentially over each beat
        double decay = Math.exp(-5.0 * phase);
        double shimmer = 0.15 * (0.5 + 0.5 * Math.sin(elapsedSeconds * Math.PI * 2.0 * (bpm / 30.0)));
        return Math.max(0.0, Math.min(1.0, decay * 0.85 + shimmer));
    }

    /**
     * Hidden Makers B-side {@code SubCarrier} waveform emitted when playing un-wiped Vanilla discs
     * (especially rare lore discs: {@code 5}, {@code relic}, {@code creator}, {@code 11}, {@code 13},
     * {@code pigstep}). Returns {@code 0.0} for standard blank/resurfaced discs.
     */
    public static double subCarrierSignal(String discId, double elapsedSeconds) {
        if (discId == null || discId.isBlank() || !Double.isFinite(elapsedSeconds)) {
            return 0.0;
        }
        String key = discId.toLowerCase();
        // Rare Makers B-side discs carry distinct rich harmonic carrier signatures
        if (key.endsWith(":5") || key.contains("music_disc_5")) {
            return 24.0 + 8.0 * Math.sin(elapsedSeconds * 1.8) + 3.0 * Math.cos(elapsedSeconds * 5.4);
        }
        if (key.contains("otherside")) {
            return 28.0 + 6.5 * Math.sin(elapsedSeconds * 2.0) + 2.0 * Math.cos(elapsedSeconds * 6.0);
        }
        if (key.contains("relic")) {
            return 32.0 + 6.0 * Math.sin(elapsedSeconds * 2.2) + 2.0 * Math.sin(elapsedSeconds * 6.6);
        }
        if (key.contains("creator")) {
            return 40.0 + 7.0 * Math.cos(elapsedSeconds * 2.5) + 2.5 * Math.sin(elapsedSeconds * 7.5);
        }
        if (key.contains("precipice")) {
            return 44.0 + 7.5 * Math.sin(elapsedSeconds * 2.8) + 2.0 * Math.cos(elapsedSeconds * 8.4);
        }
        if (key.contains("pigstep")) {
            return 48.0 + 9.0 * Math.sin(elapsedSeconds * 3.1);
        }
        if (key.contains("11") || key.contains("13")) {
            return 16.0 + 10.0 * Math.sin(elapsedSeconds * 1.3) * Math.cos(elapsedSeconds * 4.1);
        }
        // Standard discs carry a subtle baseline carrier proportional to hash
        int h = Math.abs(key.hashCode() % 12) + 8;
        return h + 1.5 * Math.sin(elapsedSeconds * 2.0);
    }

    private static double bpmForDisc(String discId) {
        if (discId == null) return 110.0;
        String key = discId.toLowerCase();
        if (key.contains("pigstep")) return 132.0;
        if (key.contains("otherside")) return 124.0;
        if (key.contains("creator")) return 118.0;
        if (key.contains("precipice")) return 128.0;
        if (key.contains("cat")) return 116.0;
        if (key.contains("stal")) return 104.0;
        if (key.contains("relic")) return 108.0;
        return 112.0;
    }
}

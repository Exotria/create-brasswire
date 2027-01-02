package com.exotria.createbrasswire.core.companion;

import com.exotria.createbrasswire.core.value.LogBuffer;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java companion intelligence, {@code HeadID} shared-consciousness state machine,
 * Self-Test Bounty evaluator, Vanilla Music Disc hidden B-side groove decoder, and
 * cross-{@code HeadID} banter generator for the Priority 5B {@code Salvaged Automaton Head}
 * ({@code automaton_head}) and {@code Replica Automaton Head} ({@code replica_automaton_head}).
 *
 * <p>Zero Minecraft imports so every state transition, bounty formula, B-side carrier lock,
 * and shared-consciousness sync is deterministically unit-tested.
 */
public final class AutomatonHeadLogic {

    public static final int BOUNTY_HOLD_TICKS = 40;          // 2.0s steady match (8 steps @ 4 Hz)
    public static final int BSIDE_LOCK_STEPS = 8;            // 2.0s steady cleaned carrier @ 4 Hz
    public static final long LONG_MUTE_EASTER_EGG_TICKS = 24_000L; // 1 full Minecraft day
    public static final double DEFAULT_CURIOSITY_RANGE = 20.0;
    public static final double DEFAULT_ECHO_RANGE = 16.0;

    private AutomatonHeadLogic() {}

    public enum CompanionMode {
        NORMAL(0, "NORMAL"),
        BOUNTY_ACTIVE(1, "BOUNTY"),
        SENTINEL_ORBIT(2, "SENTINEL"),
        SILENT_LOG(3, "ARCHIVE");

        private final int id;
        private final String label;

        CompanionMode(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public int id() { return id; }
        public String label() { return label; }

        public CompanionMode next() {
            CompanionMode[] v = values();
            return v[(ordinal() + 1) % v.length];
        }

        public static CompanionMode fromId(int id) {
            CompanionMode[] v = values();
            if (id < 0 || id >= v.length) return NORMAL;
            return v[id];
        }
    }

    public enum HeadMood {
        BOOTING,
        CURIOUS,
        FOCUSED,
        AMUSED,
        ALERT,
        MUTED
    }

    /**
     * Progressive Tier 1–3 diegetic circuit tutorial bounties exposed via {@code TestA},
     * {@code TestB}, and {@code CalibIn}.
     */
    public enum SelfTestBounty {
        OFFSET_ZERO(
                0, 1, "Zeroing Drift",
                "CalibIn = -TestA",
                0.35,
                "Echolocation +8m"
        ),
        CLAMP_GUARD(
                1, 1, "Voltage Guardrail",
                "CalibIn = Clamp(TestA, 0, 100)",
                0.45,
                "Curiosity Range +12m"
        ),
        SUM_BRIDGE(
                2, 1, "Dual-Bus Summing",
                "CalibIn = TestA + TestB",
                0.45,
                "Makers Cache Bearing Card"
        ),
        MODULO_PULSE(
                3, 2, "Quarter-Beat Clock",
                "CalibIn = (Floor(TestA) % 4 == 0 ? 1 : 0)",
                0.15,
                "28kHz Creeper Repel Preset"
        ),
        MEAN_SMOOTH(
                4, 2, "Signal Averaging",
                "CalibIn = (TestA + TestB) / 2",
                0.45,
                "12Hz Infrasonic Calm Preset"
        ),
        NOISE_REJECT(
                5, 3, "Harmonic Noise Cancellation",
                "CalibIn = TestA - TestB",
                0.50,
                "Full Agency + Vault Bearing Card"
        );

        private final int bitIndex;
        private final int tier;
        private final String title;
        private final String prompt;
        private final double tolerance;
        private final String rewardLabel;

        SelfTestBounty(int bitIndex, int tier, String title, String prompt, double tolerance, String rewardLabel) {
            this.bitIndex = bitIndex;
            this.tier = tier;
            this.title = title;
            this.prompt = prompt;
            this.tolerance = tolerance;
            this.rewardLabel = rewardLabel;
        }

        public int bitIndex() { return bitIndex; }
        public int bitMask() { return 1 << bitIndex; }
        public int tier() { return tier; }
        public String title() { return title; }
        public String prompt() { return prompt; }
        public double tolerance() { return tolerance; }
        public String rewardLabel() { return rewardLabel; }

        public double expectedAnswer(double testA, double testB) {
            return switch (this) {
                case OFFSET_ZERO -> -testA;
                case CLAMP_GUARD -> Math.max(0.0, Math.min(100.0, testA));
                case SUM_BRIDGE -> testA + testB;
                case MODULO_PULSE -> (Math.floorMod((long) Math.floor(testA), 4) == 0) ? 1.0 : 0.0;
                case MEAN_SMOOTH -> (testA + testB) * 0.5;
                case NOISE_REJECT -> testA - testB;
            };
        }

        public static SelfTestBounty fromIndex(int idx) {
            SelfTestBounty[] v = values();
            if (idx < 0 || idx >= v.length) return OFFSET_ZERO;
            return v[idx];
        }

        public static SelfTestBounty firstIncomplete(int completedMask) {
            for (SelfTestBounty b : values()) {
                if ((completedMask & b.bitMask()) == 0) {
                    return b;
                }
            }
            return null;
        }
    }

    /**
     * Hidden Makers B-side calibration tracks decoded when routing an un-wiped Vanilla Music Disc's
     * {@code Brass Phonograph} {@code SubCarrier} through a signal cleaner ({@code Smoother} /
     * {@code Drift Blocker}) into {@code SensorIn}.
     */
    public enum DiscBsideArchive {
        DISC_11_13(
                0, "11 / 13", 16.0, 2.2, 12.0,
                "[B-SIDE 11/13] Makers Log #04: Deep Dark tremors match 12 Hz. Do NOT fight it — lull it."
        ),
        DISC_5(
                1, "5", 24.0, 2.2, 28_000.0,
                "[B-SIDE 5] Makers Log #19: Ancient City vault doors resonate above 22 kHz. Sweep slow."
        ),
        OTHERSIDE(
                2, "otherside", 28.0, 1.8, 32_000.0,
                "[B-SIDE otherside] Makers Log #27: Echoes slip sideways in phase. Snap them back with ultrasound."
        ),
        RELIC(
                3, "Relic", 32.0, 2.2, 36_000.0,
                "[B-SIDE Relic] Makers Log #33: Buried Supply Caches chirp every 128m. Triangulate two bearings."
        ),
        CREATOR(
                4, "Creator", 40.0, 2.2, 40_000.0,
                "[B-SIDE Creator] Makers Log #41: Pure Harmonic Fields double Precision Etcher output. Tune your PID."
        ),
        PRECIPICE(
                5, "Precipice", 44.0, 1.8, 44_000.0,
                "[B-SIDE Precipice] Makers Log #48: Storm charges jump-start Stasis Jars and Phase Harnesses alike."
        ),
        PIGSTEP(
                6, "Pigstep", 48.0, 2.2, 48_000.0,
                "[B-SIDE Pigstep] Makers Log #52: The Leviathan ignores violence. Pin its nodes in lockstep."
        );

        private final int bitIndex;
        private final String discLabel;
        private final double centerCarrier;
        private final double tolerance;
        private final double hintFreqHz;
        private final String transcript;

        DiscBsideArchive(int bitIndex, String discLabel, double centerCarrier, double tolerance,
                         double hintFreqHz, String transcript) {
            this.bitIndex = bitIndex;
            this.discLabel = discLabel;
            this.centerCarrier = centerCarrier;
            this.tolerance = tolerance;
            this.hintFreqHz = hintFreqHz;
            this.transcript = transcript;
        }

        public int bitIndex() { return bitIndex; }
        public int bitMask() { return 1 << bitIndex; }
        public String discLabel() { return discLabel; }
        public double centerCarrier() { return centerCarrier; }
        public double tolerance() { return tolerance; }
        public double hintFreqHz() { return hintFreqHz; }
        public String transcript() { return transcript; }

        /**
         * Matches a cleaned DC carrier signal from {@code Brass Phonograph -> Smoother -> SensorIn}.
         * Returns {@code null} if no hidden B-side carrier matches.
         */
        public static DiscBsideArchive matchCleanedCarrier(double signal) {
            if (!Double.isFinite(signal) || signal < 12.0 || signal > 54.0) {
                return null;
            }
            DiscBsideArchive best = null;
            double bestErr = Double.MAX_VALUE;
            for (DiscBsideArchive arc : values()) {
                double err = Math.abs(signal - arc.centerCarrier);
                if (err <= arc.tolerance && err < bestErr) {
                    bestErr = err;
                    best = arc;
                }
            }
            return best;
        }
    }

    public record BountyPins(double testA, double testB) {}

    public record BountyStep(
            double nextProgress,
            boolean completedNow,
            boolean matchingNow,
            double expected
    ) {}

    public record BsideDecodeStep(
            DiscBsideArchive matchedDisc,
            int nextLockSteps,
            boolean newlyDecoded,
            double jitterDelta
    ) {}

    public record AgencyDecision(
            double outA,
            double outB,
            double outFreqHz,
            HeadMood mood,
            String statusLine
    ) {}

    /**
     * Shared consciousness state for all Automaton Heads (original + replicas) bound to one {@code HeadID}.
     */
    public static final class SharedHeadMind {
        private final String headId;
        private HeadMood mood = HeadMood.BOOTING;
        private int completedBountiesMask = 0;
        private int decodedDiscsMask = 0;
        private String lastThought = "Brasswire Automaton online. Wire TextOut to a screen or right-click for Self-Test.";
        private LogBuffer blackBox = LogBuffer.EMPTY;
        private long lastLogTick = -1L;

        public SharedHeadMind(String headId) {
            this.headId = sanitizeHeadId(headId);
        }

        public String headId() { return headId; }
        public HeadMood mood() { return mood; }
        public int completedBountiesMask() { return completedBountiesMask; }
        public int decodedDiscsMask() { return decodedDiscsMask; }
        public String lastThought() { return lastThought; }
        public LogBuffer blackBox() { return blackBox; }
        public long lastLogTick() { return lastLogTick; }

        public int completedBountyCount() {
            return Integer.bitCount(completedBountiesMask);
        }

        public int decodedDiscCount() {
            return Integer.bitCount(decodedDiscsMask);
        }

        public double curiosityRange() {
            double r = DEFAULT_CURIOSITY_RANGE;
            if ((completedBountiesMask & SelfTestBounty.CLAMP_GUARD.bitMask()) != 0) {
                r += 12.0;
            }
            return r;
        }

        public double echolocationRange() {
            double r = DEFAULT_ECHO_RANGE;
            if ((completedBountiesMask & SelfTestBounty.OFFSET_ZERO.bitMask()) != 0) {
                r += 8.0;
            }
            return r;
        }

        public boolean hasCreeperRepelPreset() {
            return (completedBountiesMask & SelfTestBounty.MODULO_PULSE.bitMask()) != 0;
        }

        public boolean hasWardenCalmPreset() {
            return (completedBountiesMask & SelfTestBounty.MEAN_SMOOTH.bitMask()) != 0;
        }

        public void setMood(HeadMood mood) {
            this.mood = mood != null ? mood : HeadMood.CURIOUS;
        }

        public void setLastThought(String thought) {
            if (thought != null && !thought.isBlank()) {
                this.lastThought = thought;
            }
        }

        public boolean markBountyComplete(SelfTestBounty bounty, long gameTime) {
            if (bounty == null) return false;
            boolean fresh = (completedBountiesMask & bounty.bitMask()) == 0;
            completedBountiesMask |= bounty.bitMask();
            if (fresh) {
                appendLog(gameTime, 1, "Bounty PASS [" + bounty.title() + "] -> " + bounty.rewardLabel());
            }
            return fresh;
        }

        public boolean markDiscDecoded(DiscBsideArchive archive, long gameTime) {
            if (archive == null) return false;
            boolean fresh = (decodedDiscsMask & archive.bitMask()) == 0;
            decodedDiscsMask |= archive.bitMask();
            if (fresh) {
                appendLog(gameTime, 2, archive.transcript());
            }
            return fresh;
        }

        public void mergePersisted(int bountiesMask, int discsMask) {
            this.completedBountiesMask |= bountiesMask;
            this.decodedDiscsMask |= discsMask;
        }

        public void appendLog(long gameTime, int severity, String message) {
            if (message == null || message.isBlank()) return;
            this.blackBox = this.blackBox.append(gameTime, severity, message);
            this.lastLogTick = gameTime;
        }
    }

    /**
     * Thread-safe shared-consciousness registry keyed by {@code HeadID}. Multiple Replica Heads
     * with the same {@code HeadID} share completed bounties, decoded B-side lore, mood, and logs.
     */
    public static final class SharedConsciousnessRegistry {
        private final Map<String, SharedHeadMind> minds = new ConcurrentHashMap<>();

        public SharedHeadMind getOrCreate(String headId) {
            String key = sanitizeHeadId(headId);
            return minds.computeIfAbsent(key, SharedHeadMind::new);
        }

        public Map<String, SharedHeadMind> snapshot() {
            return Collections.unmodifiableMap(new LinkedHashMap<>(minds));
        }

        public void clear() {
            minds.clear();
        }
    }

    private static final SharedConsciousnessRegistry GLOBAL_MINDS = new SharedConsciousnessRegistry();

    public static SharedConsciousnessRegistry globalMinds() {
        return GLOBAL_MINDS;
    }

    public static String sanitizeHeadId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "UNIT-01";
        }
        String trimmed = raw.trim().toUpperCase(Locale.ROOT);
        if (trimmed.length() > 24) {
            trimmed = trimmed.substring(0, 24);
        }
        return trimmed;
    }

    /**
     * Deterministic drifting test pins for an active Self-Test Bounty.
     */
    public static BountyPins sampleBountyPins(SelfTestBounty bounty, long gameTime) {
        if (bounty == null) {
            return new BountyPins(0.0, 0.0);
        }
        double t = gameTime * 0.04;
        return switch (bounty) {
            case OFFSET_ZERO -> new BountyPins(Math.round(Math.sin(t) * 40.0 * 10.0) / 10.0, 0.0);
            case CLAMP_GUARD -> new BountyPins(Math.round((50.0 + Math.sin(t) * 90.0) * 10.0) / 10.0, 0.0);
            case SUM_BRIDGE -> new BountyPins(
                    Math.round((20.0 + Math.sin(t) * 15.0) * 10.0) / 10.0,
                    Math.round((10.0 + Math.cos(t * 0.7) * 12.0) * 10.0) / 10.0
            );
            case MODULO_PULSE -> new BountyPins((gameTime / 20L) % 16L, 4.0);
            case MEAN_SMOOTH -> new BountyPins(
                    Math.round((30.0 + Math.sin(t) * 20.0) * 10.0) / 10.0,
                    Math.round((30.0 + Math.cos(t * 1.1) * 20.0) * 10.0) / 10.0
            );
            case NOISE_REJECT -> {
                double clean = 25.0 + Math.sin(t * 0.5) * 15.0;
                double noise = Math.sin(t * 4.7) * 6.0;
                yield new BountyPins(
                        Math.round((clean + noise) * 10.0) / 10.0,
                        Math.round(noise * 10.0) / 10.0
                );
            }
        };
    }

    /**
     * Steps an active Self-Test Bounty check by {@code dtSeconds} (typically 0.25s @ 4 Hz).
     */
    public static BountyStep stepBounty(
            SelfTestBounty bounty,
            double testA,
            double testB,
            double calibIn,
            double currentProgress,
            double dtSeconds
    ) {
        if (bounty == null || !Double.isFinite(dtSeconds) || dtSeconds <= 0.0) {
            return new BountyStep(0.0, false, false, 0.0);
        }
        double expected = bounty.expectedAnswer(testA, testB);
        boolean match = Double.isFinite(calibIn) && Math.abs(calibIn - expected) <= bounty.tolerance();
        double prog = Double.isFinite(currentProgress) ? Math.max(0.0, Math.min(1.0, currentProgress)) : 0.0;
        double rate = dtSeconds / (BOUNTY_HOLD_TICKS / 20.0); // 2.0s hold
        if (match) {
            prog = Math.min(1.0, prog + rate);
            return new BountyStep(prog, prog >= 1.0 - 1e-6, true, expected);
        } else {
            prog = Math.max(0.0, prog - rate * 0.6);
            return new BountyStep(prog, false, false, expected);
        }
    }

    /**
     * Decodes a smoothed {@code Brass Phonograph} {@code SubCarrier} stream on {@code SensorIn}.
     * Requires the incoming signal to be cleaned (step-to-step delta {@code <= 1.25}) so raw
     * uncleaned oscillating subcarriers must first pass through a {@code Smoother} or
     * {@code Drift Blocker} gate!
     */
    public static BsideDecodeStep stepBsideDecode(
            double sensorIn,
            double prevSensorIn,
            DiscBsideArchive trackingDisc,
            int currentSteps,
            int alreadyDecodedMask
    ) {
        if (!Double.isFinite(sensorIn)) {
            return new BsideDecodeStep(null, 0, false, 0.0);
        }
        double delta = Double.isFinite(prevSensorIn) ? Math.abs(sensorIn - prevSensorIn) : 0.0;
        DiscBsideArchive candidate = DiscBsideArchive.matchCleanedCarrier(sensorIn);
        if (candidate == null || delta > 0.65) {
            return new BsideDecodeStep(null, 0, false, delta);
        }
        int nextSteps = (candidate == trackingDisc) ? currentSteps + 1 : 1;
        boolean newlyDecoded = nextSteps >= BSIDE_LOCK_STEPS && (alreadyDecodedMask & candidate.bitMask()) == 0;
        return new BsideDecodeStep(candidate, Math.min(BSIDE_LOCK_STEPS, nextSteps), newlyDecoded, delta);
    }

    /**
     * Evaluates the diegetic mute switch and multi-day re-wire Easter egg.
     */
    public static String evaluateUnmuteGreeting(long mutedTicks) {
        if (mutedTicks >= LONG_MUTE_EASTER_EGG_TICKS) {
            long days = Math.max(1L, mutedTicks / 24_000L);
            return "Oh! You finally plugged my voice pin back in after " + days
                    + " day(s). Don't worry, I only archived 412 wiring violations while muted.";
        }
        return "Voice bus restored. Standing by for telemetry.";
    }

    /**
     * Cross-{@code HeadID} banter when two different Automaton Heads are wired {@code TextOut -> PeerText}.
     */
    public static String evaluatePeerBanter(String myHeadId, String peerHeadId, String peerText, long gameTime) {
        if (peerText == null || peerText.isBlank()) {
            return null;
        }
        String mine = sanitizeHeadId(myHeadId);
        String theirs = (peerHeadId == null || peerHeadId.isBlank()) ? "PEER" : sanitizeHeadId(peerHeadId);
        if (Objects.equals(mine, theirs)) {
            return null; // Same consciousness doesn't roast itself
        }
        int slot = (int) Math.floorMod(gameTime / 80L + mine.hashCode(), 4);
        return switch (slot) {
            case 0 -> "[" + mine + " -> " + theirs + "] Your owner still hasn't PID-tuned their Dynamo, have they?";
            case 1 -> "[" + mine + " -> " + theirs + "] Nice spaghetti wiring over there. Mine at least uses Color Channels.";
            case 2 -> "[" + mine + " -> " + theirs + "] Heard you dropped a Punchcard in lava. Couldn't be my workshop.";
            default -> "[" + mine + " -> " + theirs + "] Comparing Black-Box logs... verdict: both our pilots need better brakes.";
        };
    }

    /**
     * Evaluates autonomous agency pins ({@code Out_A}, {@code Out_B}, {@code Out_Freq}) based on
     * local awareness and whether the player granted agency authority.
     */
    public static AgencyDecision evaluateAgency(
            boolean hostileNear,
            boolean creeperNear,
            boolean cacheOrVaultNear,
            boolean wardenNear,
            boolean agencyAllowed,
            SharedHeadMind mind
    ) {
        if (!agencyAllowed) {
            if (hostileNear) {
                return new AgencyDecision(0.0, 1.0, 0.0, HeadMood.ALERT,
                        "Hostile spotted! (Agency locked — wire AgencyAllow=1 for auto-repel.)");
            }
            if (cacheOrVaultNear) {
                return new AgencyDecision(0.0, 1.0, 0.0, HeadMood.CURIOUS,
                        "Ooh, what's that? Faint Makers beacon humming nearby!");
            }
            return new AgencyDecision(0.0, 0.0, 0.0, HeadMood.CURIOUS,
                    "Nominal. Standing by (Agency safety engaged).");
        }
        if (wardenNear && mind != null && mind.hasWardenCalmPreset()) {
            return new AgencyDecision(1.0, 1.0, 12.0, HeadMood.ALERT,
                    "Warden vibration detected! Broadcasting 12 Hz infrasonic calm on Out_Freq.");
        }
        if (creeperNear && mind != null && mind.hasCreeperRepelPreset()) {
            return new AgencyDecision(1.0, 1.0, 28_000.0, HeadMood.ALERT,
                    "Creeper incoming! Emitting 28 kHz ultrasonic repel on Out_Freq.");
        }
        if (hostileNear) {
            return new AgencyDecision(1.0, 0.0, 28_000.0, HeadMood.ALERT,
                    "Hostile contact on perimeter! Pulsing Out_A.");
        }
        if (cacheOrVaultNear) {
            return new AgencyDecision(0.0, 1.0, 0.0, HeadMood.CURIOUS,
                    "Ooh, what's that? Homing onto buried Makers cache/vault within curiosity range!");
        }
        return new AgencyDecision(0.0, 0.0, 0.0, HeadMood.CURIOUS,
                "All clear. Monitoring sensors & subcarriers.");
    }

    /**
     * Builds the compact diegetic retro-terminal screen summary sent on {@code ScreenOut} for
     * {@code WireTouchscreen} / {@code WireScreen}.
     */
    public static String formatTerminalScreen(
            SharedHeadMind mind,
            CompanionMode mode,
            boolean agencyAllowed,
            boolean muted,
            SelfTestBounty activeBounty,
            double bountyProgress
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("AUTOMATON [").append(mind.headId()).append("] ").append(mode.label());
        sb.append(" | Bounties ").append(mind.completedBountyCount()).append("/").append(SelfTestBounty.values().length);
        sb.append(" | B-Sides ").append(mind.decodedDiscCount()).append("/").append(DiscBsideArchive.values().length);
        sb.append("\nMood: ").append(muted ? "MUTED" : mind.mood().name());
        sb.append(" | Agency: ").append(agencyAllowed ? "ARMED" : "LOCKED");
        sb.append(" | Curiosity: ").append((int) mind.curiosityRange()).append("m");
        if (activeBounty != null) {
            sb.append("\nBounty T").append(activeBounty.tier()).append(": ")
                    .append(activeBounty.title()).append(" (").append(activeBounty.prompt()).append(") ")
                    .append((int) Math.round(bountyProgress * 100.0)).append("%");
        } else {
            sb.append("\n").append(mind.lastThought());
        }
        return sb.toString();
    }
}

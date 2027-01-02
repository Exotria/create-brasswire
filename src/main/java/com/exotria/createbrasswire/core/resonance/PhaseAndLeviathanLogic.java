package com.exotria.createbrasswire.core.resonance;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java logic for Priority 5B's final two pillars:
 * <ol>
 *   <li><b>Out-of-Phase Mobs ("Harmonic Echoes") &amp; 3-Tier Breadcrumb Trail</b> — deterministic
 *       phase-shifted Echo signatures visible via Periscope / WireHUD / Holo-Table that inject static
 *       into oscilloscopes and snap into physical space for {@code Phase Shards} &amp;
 *       {@code Harmonic Filaments} when matched by a {@code WireSpeaker}.</li>
 *   <li><b>Endgame Capstone: "The Harmonic Leviathan" &amp; {@code Phase-Shift Harness}</b> —
 *       zero-collision, non-hostile, pausable 3-phase engineering puzzle ({@code CARRIER_LOCK} ->
 *       {@code NODE_PINNING} -> {@code HARMONIC_COLLAPSE} -> {@code Phase Core}) plus survival
 *       Phase-Shift Harness charge drain, Storm-Charge recharging, and 32m anchor tether safety.</li>
 * </ol>
 */
public final class PhaseAndLeviathanLogic {

    // Harmonic Echo tuning
    public static final double ECHO_FREQ_MIN_HZ = 24_000.0;
    public static final double ECHO_FREQ_MAX_HZ = 44_000.0;
    public static final double ECHO_MATCH_TOLERANCE_HZ = 650.0;
    public static final double ECHO_MIN_AMPLITUDE = 0.65;
    public static final double ECHO_STABILIZE_SECONDS = 3.0;

    // Harmonic Leviathan 3-phase tuning
    public static final int LEVIATHAN_REQUIRED_NODES = 3;
    public static final double LEVIATHAN_CARRIER_SECONDS = 4.0;
    public static final double LEVIATHAN_PIN_SECONDS = 4.0;
    public static final double LEVIATHAN_ORBIT_RADIUS = 18.0;

    // Phase-Shift Harness tuning
    public static final int HARNESS_MAX_CHARGE = 1000;
    public static final int STORM_CHARGE_REFILL = 250;
    public static final int SONIC_CHARGE_REFILL = 150;
    public static final double HARNESS_MAX_TETHER_RADIUS = 32.0;
    public static final double HARNESS_AIR_DRAIN_PER_SEC = 6.0;
    public static final double HARNESS_SOLID_DRAIN_PER_SEC = 28.0;

    private PhaseAndLeviathanLogic() {}

    public enum LeviathanStage {
        DORMANT(0, "DORMANT"),
        CARRIER_LOCK(1, "PHASE 1: CARRIER LOCK"),
        NODE_PINNING(2, "PHASE 2: NODE PINNING"),
        HARMONIC_COLLAPSE(3, "PHASE 3: HARMONIC COLLAPSE"),
        CRYSTALLIZED(4, "CRYSTALLIZED");

        private final int id;
        private final String label;

        LeviathanStage(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public int id() { return id; }
        public String label() { return label; }

        public static LeviathanStage fromId(int id) {
            LeviathanStage[] v = values();
            if (id < 0 || id >= v.length) return DORMANT;
            return v[id];
        }
    }

    public record HarmonicEchoSample(
            long echoId,
            Vec3d position,
            double frequencyHz,
            double staticSpike,
            int breadcrumbTier
    ) {}

    public record EchoStabilizeStep(
            double nextProgress,
            boolean stabilizedNow,
            boolean matchingNow
    ) {}

    public record LeviathanStep(
            LeviathanStage nextStage,
            double nextProgress,
            boolean collapsedNow,
            List<Vec3d> nodePositions,
            String statusText
    ) {}

    public record HarnessTickResult(
            int nextCharge,
            boolean stayPhased,
            boolean snapBackToAnchor,
            double tetherDistance,
            String warning
    ) {}

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    /**
     * Deterministically samples the active Harmonic Echo transiting a 64×64 sector around {@code origin}.
     * Zero mob entity spam: echoes drift smoothly along phase orbitals and inject oscilloscope static.
     */
    public static HarmonicEchoSample sampleNearbyEcho(long worldSeed, Vec3d origin, long gameTime) {
        if (origin == null) {
            return new HarmonicEchoSample(0L, Vec3d.ZERO, 30_000.0, 0.0, 1);
        }
        int sx = Math.floorDiv((int) Math.floor(origin.x()), 64);
        int sz = Math.floorDiv((int) Math.floor(origin.z()), 64);
        long window = Math.floorDiv(Math.max(0L, gameTime), 1200L); // Smooth 60s transit windows
        long id = mix64(worldSeed ^ ((long) sx * 341873128712L) ^ ((long) sz * 132897987541L) ^ (window * 0x9e3779b97f4a7c15L));

        double angle = ((gameTime % 1200L) / 1200.0) * Math.PI * 2.0 + (Math.floorMod((int) id, 360) * Math.PI / 180.0);
        double radius = 6.0 + Math.floorMod((int) (id >>> 8), 10);
        double ex = origin.x() + Math.cos(angle) * radius;
        double ey = origin.y() + 1.5 + Math.sin(angle * 2.0) * 2.5;
        double ez = origin.z() + Math.sin(angle) * radius;

        // Ultrasonic frequency rounded to 200 Hz increments between 24 kHz and 44 kHz
        double freqHz = ECHO_FREQ_MIN_HZ + Math.floorMod((int) (id >>> 16), 101) * 200.0;
        double pulse = Math.abs(Math.sin(gameTime * 0.17 + (id & 0xFF)));
        double staticSpike = Math.round(pulse * 100.0) / 100.0;
        int tier = (pulse > 0.85) ? 3 : (pulse > 0.45 ? 2 : 1);

        return new HarmonicEchoSample(id, new Vec3d(ex, ey, ez), freqHz, staticSpike, tier);
    }

    /**
     * Advances Echo materialization when an uncancelled {@code WireSpeaker} matches the Echo's
     * phase frequency within {@link #ECHO_MATCH_TOLERANCE_HZ}.
     */
    public static EchoStabilizeStep stepEchoStabilization(
            double netAmplitudeAtEchoFreq,
            double currentProgress,
            double dtSeconds
    ) {
        if (!Double.isFinite(dtSeconds) || dtSeconds <= 0.0) {
            return new EchoStabilizeStep(clamp01(currentProgress), false, false);
        }
        boolean matched = Double.isFinite(netAmplitudeAtEchoFreq) && netAmplitudeAtEchoFreq >= ECHO_MIN_AMPLITUDE;
        double prog = clamp01(currentProgress);
        double rate = dtSeconds / ECHO_STABILIZE_SECONDS;
        if (matched) {
            prog = Math.min(1.0, prog + rate);
            return new EchoStabilizeStep(prog, prog >= 1.0 - 1e-6, true);
        } else {
            prog = Math.max(0.0, prog - rate * 0.5);
            return new EchoStabilizeStep(prog, false, false);
        }
    }

    /**
     * Computes the 3 orbiting Resonance Node coordinates around the Leviathan theater center
     * so Clockwork Drones or multi-point beacons can track and pin them in real time.
     */
    public static List<Vec3d> computeLeviathanNodes(Vec3d center, long gameTime, int nodeCount) {
        int count = Math.max(3, Math.min(6, nodeCount));
        Vec3d c = center == null ? Vec3d.ZERO : center;
        List<Vec3d> nodes = new ArrayList<>(count);
        double baseAngle = (gameTime * 0.015) % (Math.PI * 2.0);
        for (int i = 0; i < count; i++) {
            double theta = baseAngle + (Math.PI * 2.0 * i / count);
            double x = c.x() + Math.cos(theta) * LEVIATHAN_ORBIT_RADIUS;
            double y = c.y() + 8.0 + Math.sin(theta * 2.0 + i) * 3.0;
            double z = c.z() + Math.sin(theta) * LEVIATHAN_ORBIT_RADIUS;
            nodes.add(new Vec3d(x, y, z));
        }
        return nodes;
    }

    /**
     * Advances the pausable, multiplayer-safe 3-phase Harmonic Leviathan engineering puzzle.
     * Pausing inputs never resets completed phases — pilots can refine drone/dish circuits safely!
     */
    public static LeviathanStep stepLeviathan(
            LeviathanStage currentStage,
            double currentProgress,
            boolean carrierLocked,
            int pinnedNodes,
            boolean sonicCollapsePulse,
            Vec3d theaterCenter,
            long gameTime,
            double dtSeconds
    ) {
        LeviathanStage stage = currentStage == null ? LeviathanStage.DORMANT : currentStage;
        double prog = clamp01(currentProgress);
        List<Vec3d> nodes = computeLeviathanNodes(theaterCenter, gameTime, LEVIATHAN_REQUIRED_NODES);

        if (stage == LeviathanStage.DORMANT) {
            if (carrierLocked) {
                return new LeviathanStep(LeviathanStage.CARRIER_LOCK, 0.0, false, nodes,
                        "Transit detected — hold Carrier Lock via Resonant Dish + Warden Heart Jar!");
            }
            return new LeviathanStep(LeviathanStage.DORMANT, 0.0, false, nodes,
                    "Theater dormant — apply CarrierLock=1 to engage Leviathan transit.");
        }

        if (stage == LeviathanStage.CARRIER_LOCK) {
            if (carrierLocked) {
                prog = Math.min(1.0, prog + dtSeconds / LEVIATHAN_CARRIER_SECONDS);
                if (prog >= 1.0 - 1e-6) {
                    return new LeviathanStep(LeviathanStage.NODE_PINNING, 0.0, false, nodes,
                            "Carrier locked! Pin all 3 orbiting Resonance Nodes simultaneously.");
                }
            }
            // Pausable: does not decay below current progress when players pause to retune!
            return new LeviathanStep(LeviathanStage.CARRIER_LOCK, prog, false, nodes,
                    "Phase 1: Locking Leviathan carrier (" + (int) Math.round(prog * 100.0) + "%).");
        }

        if (stage == LeviathanStage.NODE_PINNING) {
            if (pinnedNodes >= LEVIATHAN_REQUIRED_NODES) {
                prog = Math.min(1.0, prog + dtSeconds / LEVIATHAN_PIN_SECONDS);
                if (prog >= 1.0 - 1e-6) {
                    return new LeviathanStep(LeviathanStage.HARMONIC_COLLAPSE, 1.0, false, nodes,
                            "100% Node Alignment! Fire Warden Heart Jar SonicPulse to crystallize Phase Core!");
                }
            }
            return new LeviathanStep(LeviathanStage.NODE_PINNING, prog, false, nodes,
                    "Phase 2: Nodes pinned " + Math.max(0, pinnedNodes) + "/" + LEVIATHAN_REQUIRED_NODES
                            + " (" + (int) Math.round(prog * 100.0) + "%).");
        }

        if (stage == LeviathanStage.HARMONIC_COLLAPSE) {
            if (sonicCollapsePulse) {
                return new LeviathanStep(LeviathanStage.CRYSTALLIZED, 1.0, true, nodes,
                        "Harmonic Collapse complete — Phase Core crystallized!");
            }
            return new LeviathanStep(LeviathanStage.HARMONIC_COLLAPSE, 1.0, false, nodes,
                    "Phase 3 Ready: Pulse SonicCollapse=1 (or trigger Warden Heart Jar) to crystallize Phase Core.");
        }

        return new LeviathanStep(LeviathanStage.CRYSTALLIZED, 1.0, false, nodes,
                "Transit complete. Toggle Enable off/on to engage next repeatable transit.");
    }

    /**
     * Evaluates one tick of survival {@code Phase-Shift Harness} phasing: enforces the 32m anchor
     * tether and accelerated charge drain when passing through solid hull blocks.
     */
    public static HarnessTickResult stepPhaseHarness(
            int currentCharge,
            Vec3d anchorPos,
            Vec3d playerPos,
            boolean insideSolidBlock,
            double dtSeconds
    ) {
        double dist = (anchorPos != null && playerPos != null)
                ? Math.sqrt(
                Math.pow(playerPos.x() - anchorPos.x(), 2)
                        + Math.pow(playerPos.y() - anchorPos.y(), 2)
                        + Math.pow(playerPos.z() - anchorPos.z(), 2))
                : 0.0;
        double drainRate = insideSolidBlock ? HARNESS_SOLID_DRAIN_PER_SEC : HARNESS_AIR_DRAIN_PER_SEC;
        int drain = Math.max(1, (int) Math.ceil(drainRate * Math.max(0.05, dtSeconds)));
        int nextCharge = Math.max(0, currentCharge - drain);

        if (dist > HARNESS_MAX_TETHER_RADIUS) {
            return new HarnessTickResult(nextCharge, false, true, dist,
                    "Phase Anchor tether limit (32m) exceeded — snapping safely back to anchor!");
        }
        if (nextCharge <= 0) {
            return new HarnessTickResult(0, false, true, dist,
                    "Resonant Cell depleted — returning safely to Phase Anchor!");
        }
        String warn = insideSolidBlock ? "SOLID HULL — ACCELERATED DRAIN" : "";
        return new HarnessTickResult(nextCharge, true, false, dist, warn);
    }

    public static int rechargeHarness(int currentCharge, int refillAmount) {
        int base = Math.max(0, Math.min(HARNESS_MAX_CHARGE, currentCharge));
        return Math.min(HARNESS_MAX_CHARGE, base + Math.max(0, refillAmount));
    }

    private static double clamp01(double v) {
        if (!Double.isFinite(v)) return 0.0;
        return Math.max(0.0, Math.min(1.0, v));
    }
}

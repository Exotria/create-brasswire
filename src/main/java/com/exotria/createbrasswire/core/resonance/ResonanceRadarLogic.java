package com.exotria.createbrasswire.core.resonance;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java deterministic 3D Resonance Cell Grid, dual-axis {@code Resonant Dish} structure radar
 * (*Voices of the Void* signal loop), and {@code Brass Seismic Thumper} math for Priority 5B.
 *
 * <p>Zero chunk force-loading: latent resonant veins and distant Makers Cache / Harmonic Vault
 * carrier beacons are derived deterministically from {@code (worldSeed, cellCoord)} and cross-checked
 * against a sparse depleted/looted cell-ID ledger.
 */
public final class ResonanceRadarLogic {

    public static final int VEIN_CELL_SIZE = 32;
    public static final int BEACON_SECTOR_SIZE = 128;
    public static final double DEFAULT_DISH_RANGE = 512.0;
    public static final double BEAM_HALF_ANGLE_DEG = 22.0;
    public static final double LOCK_THRESHOLD = 0.72;
    public static final double FREQ_MATCH_TOLERANCE_HZ = 250.0;

    private static final String[] GHOST_MESSAGES = {
            "CARRIER DRIFT // DO NOT ANSWER",
            "ECHO-7: THE BELL STILL HUMS BELOW",
            "PHASE MARGIN 0.004 — RECALIBRATE",
            "MAKERS ARCHIVE // SECTOR SIGNAL LOST",
            "UNKNOWN HARMONIC TRANSIT DETECTED"
    };

    private ResonanceRadarLogic() {}

    public enum BeaconKind {
        NONE("NONE"),
        MAKERS_CACHE("MAKERS_CACHE"),
        HARMONIC_VAULT("HARMONIC_VAULT"),
        OPEN_RADIO("OPEN_RADIO"),
        GHOST_PING("GHOST_PING");

        public final String tag;

        BeaconKind(String tag) {
            this.tag = tag;
        }
    }

    public record LatentVein(long cellId, Vec3d worldPos, double resonanceFreqHz) {}

    public record BeaconTarget(
            long sectorId,
            BeaconKind kind,
            Vec3d worldPos,
            double carrierFreqHz,
            String message
    ) {}

    public record DishSweepResult(
            double signalStrength,
            double noisySignal,
            boolean locked,
            boolean ghostPing,
            Vec3d bearingVec,
            BeaconKind kind,
            double targetFreqHz,
            String decodedMessage
    ) {
        public static final DishSweepResult EMPTY = new DishSweepResult(
                0.0, 0.0, false, false, Vec3d.ZERO, BeaconKind.NONE, 0.0, "");
    }

    /** Packs 3D integer cell coordinates into a compact 64-bit key for sparse {@code LongSet} storage. */
    public static long packCellId(int cx, int cy, int cz) {
        long lx = ((long) cx) & 0x3FFFFFL;
        long ly = ((long) cy) & 0xFFFFFL;
        long lz = ((long) cz) & 0x3FFFFFL;
        return (lx << 42) | (ly << 22) | lz;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    /**
     * Deterministically checks whether subterranean cell {@code (cx, cy, cz)} contains a Latent
     * Resonant Vein (zero worldgen mutation or chunk loading required).
     */
    public static LatentVein sampleVeinCell(long worldSeed, int cx, int cy, int cz) {
        if (cy * VEIN_CELL_SIZE > 48 || cy * VEIN_CELL_SIZE < -56) {
            return null;
        }
        long cellId = packCellId(cx, cy, cz);
        long h = mix64(worldSeed ^ (cellId * 0x9e3779b97f4a7c15L));
        int roll = Math.floorMod((int) h, 100);
        if (roll >= 22) { // ~22% of deep subterranean 32^3 cells contain a latent vein
            return null;
        }
        double ox = 6.0 + Math.floorMod((int) (h >>> 8), 20);
        double oy = 6.0 + Math.floorMod((int) (h >>> 16), 20);
        double oz = 6.0 + Math.floorMod((int) (h >>> 24), 20);
        // Ultrasonic crystallization frequency in 24,000 .. 64,000 Hz (rounded to 100 Hz steps)
        double freqHz = 24000.0 + (Math.floorMod((int) (h >>> 32), 401) * 100.0);
        return new LatentVein(
                cellId,
                new Vec3d(cx * VEIN_CELL_SIZE + ox, cy * VEIN_CELL_SIZE + oy, cz * VEIN_CELL_SIZE + oz),
                freqHz
        );
    }

    /** Finds the nearest non-depleted Latent Resonant Vein within {@code radiusBlocks} of {@code origin}. */
    public static LatentVein findNearestVein(
            long worldSeed,
            Vec3d origin,
            int radiusBlocks,
            java.util.function.LongPredicate isDepleted
    ) {
        if (origin == null || radiusBlocks <= 0) {
            return null;
        }
        int cx0 = Math.floorDiv((int) Math.floor(origin.x()), VEIN_CELL_SIZE);
        int cy0 = Math.floorDiv((int) Math.floor(origin.y()), VEIN_CELL_SIZE);
        int cz0 = Math.floorDiv((int) Math.floor(origin.z()), VEIN_CELL_SIZE);
        int span = Math.max(1, (radiusBlocks / VEIN_CELL_SIZE) + 1);

        LatentVein best = null;
        double bestDistSq = (double) radiusBlocks * radiusBlocks;
        for (int dx = -span; dx <= span; dx++) {
            for (int dy = -span; dy <= span; dy++) {
                for (int dz = -span; dz <= span; dz++) {
                    LatentVein v = sampleVeinCell(worldSeed, cx0 + dx, cy0 + dy, cz0 + dz);
                    if (v == null || (isDepleted != null && isDepleted.test(v.cellId()))) {
                        continue;
                    }
                    double dSq = distSq(origin, v.worldPos());
                    if (dSq <= bestDistSq) {
                        bestDistSq = dSq;
                        best = v;
                    }
                }
            }
        }
        return best;
    }

    /** Deterministically generates buried Makers Cache &amp; Harmonic Vault beacons in 128×128 sectors. */
    public static List<BeaconTarget> scanSectorBeacons(
            long worldSeed,
            Vec3d dishPos,
            double maxRange,
            java.util.function.LongPredicate isLooted
    ) {
        if (dishPos == null || maxRange <= 0.0) {
            return List.of();
        }
        int sx0 = Math.floorDiv((int) Math.floor(dishPos.x()), BEACON_SECTOR_SIZE);
        int sz0 = Math.floorDiv((int) Math.floor(dishPos.z()), BEACON_SECTOR_SIZE);
        int span = Math.max(1, Math.min(8, (int) Math.ceil(maxRange / BEACON_SECTOR_SIZE)));
        double maxRangeSq = maxRange * maxRange;

        List<BeaconTarget> list = new ArrayList<>();
        for (int dx = -span; dx <= span; dx++) {
            for (int dz = -span; dz <= span; dz++) {
                int sx = sx0 + dx;
                int sz = sz0 + dz;
                long sectorId = packCellId(sx, 0, sz);
                if (isLooted != null && isLooted.test(sectorId)) {
                    continue;
                }
                long h = mix64((worldSeed ^ 0x517cc1b727220a95L) + sectorId * 0x9e3779b97f4a7c15L);
                int roll = Math.floorMod((int) h, 100);
                if (roll >= 35) {
                    continue;
                }
                BeaconKind kind = (roll < 22) ? BeaconKind.MAKERS_CACHE : BeaconKind.HARMONIC_VAULT;
                double wx = sx * BEACON_SECTOR_SIZE + 16.0 + Math.floorMod((int) (h >>> 8), 96);
                double wz = sz * BEACON_SECTOR_SIZE + 16.0 + Math.floorMod((int) (h >>> 16), 96);
                double wy = 8.0 + Math.floorMod((int) (h >>> 24), 40);
                Vec3d pos = new Vec3d(wx, wy, wz);
                if (distSq(dishPos, pos) > maxRangeSq) {
                    continue;
                }
                double freq = (kind == BeaconKind.MAKERS_CACHE)
                        ? 400.0 + Math.floorMod((int) (h >>> 32), 600)
                        : 26000.0 + Math.floorMod((int) (h >>> 32), 300) * 100.0;
                String msg = String.format(Locale.ROOT, "%s @ (%.0f, %.0f, %.0f) [%.0fHz]",
                        kind.tag, wx, wy, wz, freq);
                list.add(new BeaconTarget(sectorId, kind, pos, freq, msg));
            }
        }
        return list;
    }

    /** Unit vector for dish aiming given compass azimuth ({@code 0 = North -Z, 90 = East +X}) and elevation ({@code -90..90}). */
    public static Vec3d dishAimVector(double azimuthDeg, double elevationDeg) {
        double az = Math.toRadians(Double.isFinite(azimuthDeg) ? azimuthDeg : 0.0);
        double el = Math.toRadians(Double.isFinite(elevationDeg) ? Math.max(-90.0, Math.min(90.0, elevationDeg)) : 0.0);
        double cosEl = Math.cos(el);
        return new Vec3d(Math.sin(az) * cosEl, Math.sin(el), -Math.cos(az) * cosEl);
    }

    public static double computeBeamAlignment(Vec3d dishPos, double azimuthDeg, double elevationDeg, Vec3d targetPos, boolean hasLens) {
        if (dishPos == null || targetPos == null) return 0.0;
        double dx = targetPos.x() - dishPos.x();
        double dy = targetPos.y() - dishPos.y();
        double dz = targetPos.z() - dishPos.z();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4) return 1.0;
        Vec3d aim = dishAimVector(azimuthDeg, elevationDeg);
        double dot = (aim.x() * dx + aim.y() * dy + aim.z() * dz) / len;
        double angleDeg = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
        double halfBeam = hasLens ? BEAM_HALF_ANGLE_DEG * 1.35 : BEAM_HALF_ANGLE_DEG;
        if (angleDeg >= halfBeam) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, 1.0 - (angleDeg / halfBeam)));
    }

    /** Evaluates the strongest aligned beacon or eerie ambient Ghost Ping for the Resonant Dish. */
    public static DishSweepResult evaluateDishSweep(
            Vec3d dishPos,
            double azimuthDeg,
            double elevationDeg,
            double maxRange,
            boolean hasLens,
            long gameTick,
            List<BeaconTarget> candidates
    ) {
        BeaconTarget best = null;
        double bestStrength = 0.0;
        Vec3d bestDir = Vec3d.ZERO;

        if (candidates != null) {
            for (BeaconTarget t : candidates) {
                double dist = Math.sqrt(distSq(dishPos, t.worldPos()));
                if (dist > maxRange) continue;
                double align = computeBeamAlignment(dishPos, azimuthDeg, elevationDeg, t.worldPos(), hasLens);
                if (align <= 0.0) continue;
                double rangeFactor = Math.max(0.25, 1.0 - (dist / Math.max(1.0, maxRange)) * 0.65);
                double strength = align * rangeFactor;
                if (strength > bestStrength) {
                    bestStrength = strength;
                    best = t;
                    double inv = 1.0 / Math.max(1e-4, dist);
                    bestDir = new Vec3d(
                            (t.worldPos().x() - dishPos.x()) * inv,
                            (t.worldPos().y() - dishPos.y()) * inv,
                            (t.worldPos().z() - dishPos.z()) * inv
                    );
                }
            }
        }

        // Synthesize realistic VotV-style carrier noise + drift for Oscilloscope cleaning
        double noiseScale = hasLens ? 0.12 : 0.25;
        double interference = Math.sin(gameTick * 0.35) * noiseScale + Math.cos(gameTick * 0.11) * (noiseScale * 0.5);

        if (best != null) {
            boolean locked = bestStrength >= LOCK_THRESHOLD;
            double noisy = Math.max(0.0, Math.min(1.5, bestStrength + interference));
            String msg = locked ? best.message() : "WEAK CARRIER — ALIGN DISH";
            return new DishSweepResult(bestStrength, noisy, locked, false, bestDir, best.kind(), best.carrierFreqHz(), msg);
        }

        // Eerie periodic ambient Ghost Ping (~3% of azimuth windows on slow cycle)
        long ghostCycle = Math.floorDiv(gameTick, 600L);
        int ghostAz = Math.floorMod((int) mix64(ghostCycle ^ 0x47484f5354L), 360);
        double azDiff = Math.abs((((azimuthDeg - ghostAz) % 360.0) + 540.0) % 360.0 - 180.0);
        if (azDiff <= 8.0 && Math.abs(elevationDeg) <= 25.0) {
            double ghostStr = 0.55 * (1.0 - azDiff / 8.0);
            String ghostMsg = GHOST_MESSAGES[Math.floorMod((int) ghostCycle, GHOST_MESSAGES.length)];
            return new DishSweepResult(
                    ghostStr,
                    Math.max(0.0, ghostStr + interference),
                    false,
                    true,
                    dishAimVector(ghostAz, 0.0),
                    BeaconKind.GHOST_PING,
                    14.2,
                    ghostMsg
            );
        }

        return new DishSweepResult(0.0, Math.max(0.0, interference * 0.5), false, false, Vec3d.ZERO, BeaconKind.NONE, 0.0, "");
    }

    public static boolean frequenciesMatch(double actualHz, double targetHz) {
        return Double.isFinite(actualHz) && Double.isFinite(targetHz)
                && Math.abs(actualHz - targetHz) <= FREQ_MATCH_TOLERANCE_HZ;
    }

    private static double distSq(Vec3d a, Vec3d b) {
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }
}

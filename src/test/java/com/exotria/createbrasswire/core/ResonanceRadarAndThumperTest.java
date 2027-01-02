package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.BeaconKind;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.BeaconTarget;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.DishSweepResult;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.LatentVein;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ResonanceRadarAndThumperTest {

    @Test
    void deterministicVeinGridFindsVeinsAndRespectsSparseDepletionSet() {
        Set<Long> depleted = new HashSet<>();
        LatentVein found = null;
        for (int x = 0; x < 16 && found == null; x++) {
            found = ResonanceRadarLogic.findNearestVein(123456789L, new Vec3d(x * 32, 0, 0), 64, depleted::contains);
        }
        assertNotNull(found, "Deterministic 3D cell grid should produce latent veins within search span");
        assertTrue(found.resonanceFreqHz() >= 24000.0 && found.resonanceFreqHz() <= 64000.0);

        // Marking cell depleted hides that exact vein permanently
        long depletedId = found.cellId();
        depleted.add(depletedId);
        LatentVein next = ResonanceRadarLogic.findNearestVein(123456789L, found.worldPos(), 16, depleted::contains);
        assertTrue(next == null || next.cellId() != depletedId);
    }

    @Test
    void dualAxisDishLocksWhenAlignedAndDecodesBeaconMessage() {
        Vec3d dish = new Vec3d(0, 64, 0);
        // Target directly East (+X = azimuth 90 deg, elevation 0 deg)
        BeaconTarget target = new BeaconTarget(
                99L, BeaconKind.HARMONIC_VAULT, new Vec3d(100, 64, 0), 34200.0, "HARMONIC_VAULT @ (100, 64, 0)");

        DishSweepResult aligned = ResonanceRadarLogic.evaluateDishSweep(
                dish, 90.0, 0.0, 512.0, false, 100L, List.of(target));
        assertTrue(aligned.locked());
        assertEquals(BeaconKind.HARMONIC_VAULT, aligned.kind());
        assertEquals(34200.0, aligned.targetFreqHz(), 1e-4);
        assertEquals(1.0, aligned.bearingVec().x(), 1e-3);
        assertTrue(aligned.decodedMessage().contains("HARMONIC_VAULT"));

        // Pointing away (West = 270 deg) loses lock cleanly
        DishSweepResult away = ResonanceRadarLogic.evaluateDishSweep(
                dish, 270.0, 0.0, 512.0, false, 100L, List.of(target));
        assertFalse(away.locked());
    }

    @Test
    void sectorBeaconScannerProducesCachesAndVaultsAndSkipsLootedSectors() {
        List<BeaconTarget> initial = ResonanceRadarLogic.scanSectorBeacons(987654321L, new Vec3d(0, 64, 0), 512.0, id -> false);
        assertFalse(initial.isEmpty());
        long lootedId = initial.getFirst().sectorId();
        List<BeaconTarget> afterLoot = ResonanceRadarLogic.scanSectorBeacons(987654321L, new Vec3d(0, 64, 0), 512.0, id -> id == lootedId);
        assertEquals(initial.size() - 1, afterLoot.size());
    }
}

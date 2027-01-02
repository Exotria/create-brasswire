package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic.DropStatus;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic.RecallDecision;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic.RecallStatus;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic.SupplyDropPlan;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Priority 5C {@code Orbital / Pneumatic Supply Drop Pods}
 * ({@code brass_signal_flare} + {@code brass_launch_mortar}) and
 * {@code Emergency Recall / Phase-Locked Ejector Pod} ({@code brass_recall_pod}).
 */
class SupplyAndRecallTest {

    @Test
    void supplyDropRejectsUnloadedChunksEmptyBaysAndOutOfRangeSafely() {
        Vec3d mortar = new Vec3d(0, 64, 0);

        SupplyDropPlan empty = SupplyAndRecallLogic.planSupplyDrop(mortar, new Vec3d(50, 64, 0), 256, 0, true, 100);
        assertEquals(DropStatus.FAULT_EMPTY_BAY, empty.status());

        SupplyDropPlan unloaded = SupplyAndRecallLogic.planSupplyDrop(mortar, new Vec3d(100, 64, 0), 256, 16, false, 100);
        assertEquals(DropStatus.FAULT_TARGET_UNLOADED, unloaded.status(),
                "Supply mortar must NEVER force-load unloaded chunks");

        SupplyDropPlan tooFar = SupplyAndRecallLogic.planSupplyDrop(mortar, new Vec3d(800, 64, 0), 256, 16, true, 100);
        assertEquals(DropStatus.FAULT_OUT_OF_RANGE, tooFar.status());

        SupplyDropPlan ok = SupplyAndRecallLogic.planSupplyDrop(mortar, new Vec3d(128, 64, 0), 256, 32, true, 100);
        assertEquals(DropStatus.LAUNCHED, ok.status());
        assertTrue(ok.flightTicks() >= 30 && ok.flightTicks() <= 90);
    }

    @Test
    void emergencyRecallEnforcesCrystalFuelCooldownAndPrivacyConsent() {
        RecallDecision noFuel = SupplyAndRecallLogic.evaluateRecall(false, true, true, true, 200);
        assertEquals(RecallStatus.FAULT_NO_CRYSTAL, noFuel.status());
        assertFalse(noFuel.shouldTeleport());

        RecallDecision muted = SupplyAndRecallLogic.evaluateRecall(true, true, true, false, 200);
        assertEquals(RecallStatus.FAULT_PRIVACY_MUTED, muted.status());
        assertFalse(muted.shouldTeleport());

        RecallDecision cooldown = SupplyAndRecallLogic.evaluateRecall(true, true, true, true, 10);
        assertEquals(RecallStatus.FAULT_COOLDOWN, cooldown.status());

        RecallDecision ok = SupplyAndRecallLogic.evaluateRecall(true, true, true, true, 200);
        assertEquals(RecallStatus.SUCCESS, ok.status());
        assertTrue(ok.shouldTeleport());
        assertTrue(ok.consumeCrystal());
    }
}

package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.weather.LightningHarvesterLogic;
import com.exotria.createbrasswire.core.weather.LightningHarvesterLogic.HarvesterStep;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LightningHarvesterTest {

    @Test
    void thunderstormChargesAndLightningStrikeTriggersBurstAndBottling() {
        HarvesterStep ambient = LightningHarvesterLogic.step(0.0, false, true, true, true, false, 1.0);
        assertEquals(20.0, ambient.nextCharge(), 1e-4);
        assertFalse(ambient.bottleReady());

        HarvesterStep strike = LightningHarvesterLogic.step(ambient.nextCharge(), false, true, true, true, true, 1.0);
        assertEquals(440.0, strike.nextCharge(), 1e-4);
        assertTrue(strike.bottleReady());
        assertTrue(strike.surgePower() > 400.0);

        double afterBottle = LightningHarvesterLogic.deductBottleCharge(strike.nextCharge());
        assertEquals(190.0, afterBottle, 1e-4);
    }

    @Test
    void groundingBleedsExcessChargeSafelyAndPreventsOverload() {
        HarvesterStep overload = LightningHarvesterLogic.step(960.0, false, true, true, true, false, 1.0);
        assertTrue(overload.overloaded());

        HarvesterStep grounded = LightningHarvesterLogic.step(960.0, true, true, true, true, true, 1.0);
        assertFalse(grounded.overloaded());
        assertEquals(840.0, grounded.nextCharge(), 1e-4);
        assertEquals(0.0, grounded.surgePower(), 1e-4);
    }

    @Test
    void coveredOrClearSkyDecaysSlowly() {
        HarvesterStep covered = LightningHarvesterLogic.step(100.0, false, false, true, true, true, 2.0);
        assertEquals(97.0, covered.nextCharge(), 1e-4);
    }
}

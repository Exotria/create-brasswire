package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleConfigPolicyTest {

    @Test
    void slotIndexAndModuleMatchingRejectStaleOrMalformedRequests() {
        assertTrue(ModuleConfigPolicy.isValidSlotIndex(0, 9));
        assertTrue(ModuleConfigPolicy.isValidSlotIndex(8, 9));
        assertFalse(ModuleConfigPolicy.isValidSlotIndex(-1, 9));
        assertFalse(ModuleConfigPolicy.isValidSlotIndex(9, 9));
        assertFalse(ModuleConfigPolicy.isValidSlotIndex(0, 0));

        assertTrue(ModuleConfigPolicy.matchesSlotModule("label_plate", "label_plate"));
        assertTrue(ModuleConfigPolicy.matchesSlotModule("LABEL_PLATE", "  label_plate  "));
        assertFalse(ModuleConfigPolicy.matchesSlotModule("gate", "button"));
        assertFalse(ModuleConfigPolicy.matchesSlotModule("", "gate"));
        assertFalse(ModuleConfigPolicy.matchesSlotModule("gate", "   "));
        assertFalse(ModuleConfigPolicy.matchesSlotModule(null, "gate"));
        assertFalse(ModuleConfigPolicy.matchesSlotModule("gate", null));
    }

    @Test
    void configReachChecksAllowGuiMarginAndRejectInvalidDistances() {
        // Default tool reach (10.0) gets +2.0 GUI margin -> 12.0 blocks
        assertEquals(12.0, ModuleConfigPolicy.computeAllowedConfigReach(10.0), 1e-6);
        assertTrue(ModuleConfigPolicy.isWithinConfigReach(12.0 * 12.0, 10.0));
        assertFalse(ModuleConfigPolicy.isWithinConfigReach(12.01 * 12.01, 10.0));

        // Precision Lens reach (24.0) gets +2.0 GUI margin -> 26.0 blocks
        assertEquals(26.0, ModuleConfigPolicy.computeAllowedConfigReach(24.0), 1e-6);
        assertTrue(ModuleConfigPolicy.isWithinConfigReach(25.5 * 25.5, 24.0));
        assertFalse(ModuleConfigPolicy.isWithinConfigReach(26.5 * 26.5, 24.0));

        // Floor minimum reach and non-finite fallback
        assertEquals(8.0, ModuleConfigPolicy.computeAllowedConfigReach(2.0), 1e-6);
        assertEquals(12.0, ModuleConfigPolicy.computeAllowedConfigReach(Double.NaN), 1e-6);

        assertFalse(ModuleConfigPolicy.isWithinConfigReach(-1.0, 10.0));
        assertFalse(ModuleConfigPolicy.isWithinConfigReach(Double.NaN, 10.0));
        assertFalse(ModuleConfigPolicy.isWithinConfigReach(Double.POSITIVE_INFINITY, 10.0));
    }

    @Test
    void sanitizersClampPulseValuesColorsAndLabels() {
        assertEquals(1, ModuleConfigPolicy.sanitizeButtonPulseTicks(0));
        assertEquals(1, ModuleConfigPolicy.sanitizeButtonPulseTicks(-12));
        assertEquals(10, ModuleConfigPolicy.sanitizeButtonPulseTicks(10));
        assertEquals(400, ModuleConfigPolicy.sanitizeButtonPulseTicks(9999));

        assertEquals(3.5, ModuleConfigPolicy.sanitizeFiniteOrDefault(3.5, 1.0), 1e-9);
        assertEquals(1.0, ModuleConfigPolicy.sanitizeFiniteOrDefault(Double.NaN, 1.0), 1e-9);
        assertEquals(0.0, ModuleConfigPolicy.sanitizeFiniteOrDefault(Double.NEGATIVE_INFINITY, 0.0), 1e-9);

        assertEquals(0xD9A441, ModuleConfigPolicy.sanitizeRgb24(0xFFD9A441));
        assertEquals("", ModuleConfigPolicy.sanitizeLabel(null));
        assertEquals("FUEL", ModuleConfigPolicy.sanitizeLabel("  FUEL  "));
        String longLabel = "A".repeat(80);
        assertEquals(ModuleConfigPolicy.MAX_LABEL_LEN, ModuleConfigPolicy.sanitizeLabel(longLabel).length());
    }
}

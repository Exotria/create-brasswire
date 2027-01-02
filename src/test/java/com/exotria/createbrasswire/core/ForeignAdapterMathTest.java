package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.BookshelfMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.BrewingMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.CrafterMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.EnergyMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.FluidMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.FurnaceMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.ItemMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.SlotSample;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.StressMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.TankSample;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForeignAdapterMathTest {

    @Test
    void energyMetricsHandleZeroNegativeNormalAndOverCapValues() {
        EnergyMetrics zeroMax = ForeignAdapterMath.computeEnergyMetrics(500, 0);
        assertEquals(500, zeroMax.energy());
        assertEquals(0, zeroMax.maxEnergy());
        assertEquals(0.0, zeroMax.fillRatio(), 1e-9);

        EnergyMetrics half = ForeignAdapterMath.computeEnergyMetrics(2500, 5000);
        assertEquals(2500, half.energy());
        assertEquals(5000, half.maxEnergy());
        assertEquals(0.5, half.fillRatio(), 1e-9);

        EnergyMetrics full = ForeignAdapterMath.computeEnergyMetrics(10000, 10000);
        assertEquals(1.0, full.fillRatio(), 1e-9);

        EnergyMetrics negative = ForeignAdapterMath.computeEnergyMetrics(-100, -50);
        assertEquals(0, negative.energy());
        assertEquals(0, negative.maxEnergy());
        assertEquals(0.0, negative.fillRatio(), 1e-9);

        EnergyMetrics overCap = ForeignAdapterMath.computeEnergyMetrics(1500, 1000);
        assertEquals(1500, overCap.energy());
        assertEquals(1000, overCap.maxEnergy());
        assertEquals(1.0, overCap.fillRatio(), 1e-9);
    }

    @Test
    void fluidMetricsSumAcrossTanksWithoutOverflowAndPickFirstNonEmptyFluid() {
        FluidMetrics emptyList = ForeignAdapterMath.computeFluidMetrics(List.of());
        assertEquals("", emptyList.fluidId());
        assertEquals(0L, emptyList.amount());
        assertEquals(0L, emptyList.capacity());
        assertEquals(0.0, emptyList.fillRatio(), 1e-9);

        FluidMetrics allEmpty = ForeignAdapterMath.computeFluidMetrics(List.of(
                new TankSample("", 0, 4000),
                new TankSample("minecraft:water", 0, 4000)
        ));
        assertEquals("", allEmpty.fluidId());
        assertEquals(0L, allEmpty.amount());
        assertEquals(8000L, allEmpty.capacity());
        assertEquals(0.0, allEmpty.fillRatio(), 1e-9);

        FluidMetrics single = ForeignAdapterMath.computeFluidMetrics(List.of(
                new TankSample("minecraft:water", 2000, 8000)
        ));
        assertEquals("minecraft:water", single.fluidId());
        assertEquals(2000L, single.amount());
        assertEquals(8000L, single.capacity());
        assertEquals(0.25, single.fillRatio(), 1e-9);

        // Tank 0 empty, Tank 1 lava, Tank 2 water with large capacities exceeding int max
        FluidMetrics multi = ForeignAdapterMath.computeFluidMetrics(List.of(
                new TankSample("", 0, 1_500_000_000),
                new TankSample("minecraft:lava", 1_500_000_000, 1_500_000_000),
                new TankSample("minecraft:water", 500_000_000, 1_000_000_000)
        ));
        assertEquals("minecraft:lava", multi.fluidId());
        assertEquals(2_000_000_000L, multi.amount());
        assertEquals(4_000_000_000L, multi.capacity());
        assertEquals(0.5, multi.fillRatio(), 1e-9);
    }

    @Test
    void itemMetricsComputeComparatorWeightedFullnessDeepStorageAndFirstItemSum() {
        ItemMetrics empty = ForeignAdapterMath.computeItemMetrics(List.of());
        assertEquals(ItemMetrics.EMPTY, empty);

        assertEquals(16, ForeignAdapterMath.effectiveSlotCapacity(16, 64));
        assertEquals(1, ForeignAdapterMath.effectiveSlotCapacity(1, 64));
        assertEquals(32, ForeignAdapterMath.effectiveSlotCapacity(64, 32));
        assertEquals(2048, ForeignAdapterMath.effectiveSlotCapacity(64, 2048));
        assertEquals(1, ForeignAdapterMath.effectiveSlotCapacity(0, 0));

        // 4 slots: 32/64 (0.5), 8/16 (0.5), 1/1 (1.0), empty (0.0) -> avg = 2.0 / 4 = 0.5
        ItemMetrics mixed = ForeignAdapterMath.computeItemMetrics(List.of(
                new SlotSample("minecraft:iron_ingot", 32, ForeignAdapterMath.effectiveSlotCapacity(64, 64)),
                new SlotSample("minecraft:ender_pearl", 8, ForeignAdapterMath.effectiveSlotCapacity(16, 64)),
                new SlotSample("minecraft:wooden_sword", 1, ForeignAdapterMath.effectiveSlotCapacity(1, 64)),
                new SlotSample("", 0, 1)
        ));
        assertEquals(0.5, mixed.fillRatio(), 1e-9);
        assertEquals(41L, mixed.totalItems());
        assertEquals(1, mixed.emptySlots());
        assertEquals("minecraft:iron_ingot", mixed.firstItemId());
        assertEquals(32, mixed.firstItemCount());

        // Deep storage + summing multiple stacks of the leading item
        ItemMetrics deep = ForeignAdapterMath.computeItemMetrics(List.of(
                new SlotSample("minecraft:cobblestone", 1024, ForeignAdapterMath.effectiveSlotCapacity(64, 2048)),
                new SlotSample("minecraft:stone", 64, ForeignAdapterMath.effectiveSlotCapacity(64, 64)),
                new SlotSample("minecraft:cobblestone", 512, ForeignAdapterMath.effectiveSlotCapacity(64, 2048))
        ));
        assertEquals((0.5 + 1.0 + 0.25) / 3.0, deep.fillRatio(), 1e-9);
        assertEquals(1600L, deep.totalItems());
        assertEquals(0, deep.emptySlots());
        assertEquals("minecraft:cobblestone", deep.firstItemId());
        assertEquals(1536, deep.firstItemCount());
    }

    @Test
    void analogClampingAndNormalizationStayWithinBounds() {
        assertEquals(0, ForeignAdapterMath.clampAnalog(-1));
        assertEquals(0, ForeignAdapterMath.clampAnalog(0));
        assertEquals(7, ForeignAdapterMath.clampAnalog(7));
        assertEquals(15, ForeignAdapterMath.clampAnalog(15));
        assertEquals(15, ForeignAdapterMath.clampAnalog(20));

        assertEquals(0.0, ForeignAdapterMath.normalizeAnalog(-1), 1e-9);
        assertEquals(0.0, ForeignAdapterMath.normalizeAnalog(0), 1e-9);
        assertEquals(7.0 / 15.0, ForeignAdapterMath.normalizeAnalog(7), 1e-9);
        assertEquals(1.0, ForeignAdapterMath.normalizeAnalog(15), 1e-9);
        assertEquals(1.0, ForeignAdapterMath.normalizeAnalog(20), 1e-9);
    }

    @Test
    void buildUniversalPortsCoversAll16CombinationsWithoutDuplicatesOrAmbiguity() {
        for (int mask = 0; mask < 16; mask++) {
            boolean hasEnergy = (mask & 1) != 0;
            boolean hasFluid = (mask & 2) != 0;
            boolean hasItem = (mask & 4) != 0;
            boolean hasAnalog = (mask & 8) != 0;
            int capCount = (hasEnergy ? 1 : 0) + (hasFluid ? 1 : 0) + (hasItem ? 1 : 0);

            List<PortSpec> ports = ForeignAdapterMath.buildUniversalPorts(hasEnergy, hasFluid, hasItem, hasAnalog);

            if (mask == 0) {
                assertTrue(ports.isEmpty());
                continue;
            }

            Set<String> ids = new HashSet<>();
            for (PortSpec spec : ports) {
                assertEquals(PortDirection.OUTPUT, spec.direction(), "mask=" + mask + " port=" + spec.id());
                assertTrue(ids.add(spec.id()), "Duplicate port id " + spec.id() + " for mask=" + mask);
            }

            if (capCount == 1) {
                assertTrue(ids.contains("FillRatio"), "Expected single FillRatio for mask=" + mask);
                assertFalse(ids.contains("EnergyFillRatio"));
                assertFalse(ids.contains("FluidFillRatio"));
                assertFalse(ids.contains("ItemFillRatio"));
            } else if (capCount > 1) {
                assertFalse(ids.contains("FillRatio"), "Unexpected ambiguous FillRatio for mask=" + mask);
                assertEquals(hasEnergy, ids.contains("EnergyFillRatio"));
                assertEquals(hasFluid, ids.contains("FluidFillRatio"));
                assertEquals(hasItem, ids.contains("ItemFillRatio"));
            }

            if (hasAnalog) {
                PortSpec analogSpec = ports.stream().filter(p -> p.id().equals("AnalogSignal")).findFirst().orElseThrow();
                PortSpec normSpec = ports.stream().filter(p -> p.id().equals("Normalized")).findFirst().orElseThrow();
                boolean expectAdvanced = capCount > 0;
                assertEquals(expectAdvanced, analogSpec.advanced(), "AnalogSignal advanced flag mismatch for mask=" + mask);
                assertEquals(expectAdvanced, normSpec.advanced(), "Normalized advanced flag mismatch for mask=" + mask);
            }
        }
    }

    @Test
    void crafterMetricsComputeCountsBitmaskAndHandleShortOrNullArrays() {
        CrafterMetrics empty = ForeignAdapterMath.computeCrafterMetrics(null, null, false);
        assertEquals(0, empty.filledSlots());
        assertEquals(0, empty.disabledSlots());
        assertEquals(0, empty.occupiedMask());
        assertFalse(empty.triggered());

        // Slots 0, 1, 6, 8 filled -> 1 + 2 + 64 + 256 = 323 (0b101000011)
        boolean[] filled = {true, true, false, false, false, false, true, false, true};
        boolean[] disabled = {false, false, true, true, false, true, false, false, false};
        CrafterMetrics metrics = ForeignAdapterMath.computeCrafterMetrics(filled, disabled, true);
        assertEquals(4, metrics.filledSlots());
        assertEquals(3, metrics.disabledSlots());
        assertEquals(323, metrics.occupiedMask());
        assertTrue(metrics.triggered());

        CrafterMetrics shortArr = ForeignAdapterMath.computeCrafterMetrics(new boolean[]{true}, new boolean[]{false, true}, false);
        assertEquals(1, shortArr.filledSlots());
        assertEquals(1, shortArr.disabledSlots());
        assertEquals(1, shortArr.occupiedMask());
    }

    @Test
    void bookshelfMetricsComputeCountAndSixBitMask() {
        BookshelfMetrics empty = ForeignAdapterMath.computeBookshelfMetrics(null);
        assertEquals(0, empty.bookCount());
        assertEquals(0, empty.occupiedMask());

        BookshelfMetrics full = ForeignAdapterMath.computeBookshelfMetrics(
                new boolean[]{true, true, true, true, true, true});
        assertEquals(6, full.bookCount());
        assertEquals(63, full.occupiedMask());

        // Slots 0, 2, 5 -> 1 + 4 + 32 = 37
        BookshelfMetrics sparse = ForeignAdapterMath.computeBookshelfMetrics(
                new boolean[]{true, false, true, false, false, true});
        assertEquals(3, sparse.bookCount());
        assertEquals(37, sparse.occupiedMask());
    }

    @Test
    void furnaceMetricsConvertTicksToSecondsAndGuardZeroCookTotal() {
        FurnaceMetrics idle = ForeignAdapterMath.computeFurnaceMetrics(0, 0, 0, false);
        assertEquals(0.0, idle.burnTimeSeconds(), 1e-9);
        assertEquals(0.0, idle.cookProgress(), 1e-9);
        assertFalse(idle.lit());

        FurnaceMetrics burning = ForeignAdapterMath.computeFurnaceMetrics(200, 100, 200, true);
        assertEquals(10.0, burning.burnTimeSeconds(), 1e-9);
        assertEquals(0.5, burning.cookProgress(), 1e-9);
        assertTrue(burning.lit());

        FurnaceMetrics burnImpliesLit = ForeignAdapterMath.computeFurnaceMetrics(40, 25, 0, false);
        assertEquals(2.0, burnImpliesLit.burnTimeSeconds(), 1e-9);
        assertEquals(0.0, burnImpliesLit.cookProgress(), 1e-9);
        assertTrue(burnImpliesLit.lit());
    }

    @Test
    void brewingMetricsInvertCountdownProgressAndClampFuel() {
        BrewingMetrics idle = ForeignAdapterMath.computeBrewingMetrics(0, -1);
        assertEquals(0.0, idle.brewProgress(), 1e-9);
        assertEquals(0, idle.fuel());
        assertFalse(idle.active());

        BrewingMetrics started = ForeignAdapterMath.computeBrewingMetrics(400, 25);
        assertEquals(0.0, started.brewProgress(), 1e-9);
        assertEquals(20, started.fuel());
        assertTrue(started.active());

        BrewingMetrics halfway = ForeignAdapterMath.computeBrewingMetrics(200, 10);
        assertEquals(0.5, halfway.brewProgress(), 1e-9);
        assertEquals(10, halfway.fuel());
        assertTrue(halfway.active());

        BrewingMetrics nearlyDone = ForeignAdapterMath.computeBrewingMetrics(1, 5);
        assertEquals(399.0 / 400.0, nearlyDone.brewProgress(), 1e-9);
        assertEquals(5, nearlyDone.fuel());
        assertTrue(nearlyDone.active());
    }

    @Test
    void lecternPageConvertsZeroBasedIndexAndClampsToTotalPages() {
        assertEquals(0, ForeignAdapterMath.computeLecternPage(false, 2, 5));
        assertEquals(1, ForeignAdapterMath.computeLecternPage(true, 0, 5));
        assertEquals(5, ForeignAdapterMath.computeLecternPage(true, 4, 5));
        assertEquals(5, ForeignAdapterMath.computeLecternPage(true, 9, 5));
        assertEquals(1, ForeignAdapterMath.computeLecternPage(true, -3, 5));
        assertEquals(3, ForeignAdapterMath.computeLecternPage(true, 2, 0));
    }

    @Test
    void stressMetricsComputeHeadroomOverstressAndSanitizeInputs() {
        StressMetrics idle = ForeignAdapterMath.computeStressMetrics(0, 0, false);
        assertEquals(0.0, idle.currentStress(), 1e-9);
        assertEquals(0.0, idle.maxStress(), 1e-9);
        assertEquals(0.0, idle.stressRatio(), 1e-9);
        assertFalse(idle.overstressed());
        assertEquals(0.0, idle.remainingStress(), 1e-9);

        StressMetrics headroom = ForeignAdapterMath.computeStressMetrics(256, 1024, false);
        assertEquals(0.25, headroom.stressRatio(), 1e-9);
        assertFalse(headroom.overstressed());
        assertEquals(768.0, headroom.remainingStress(), 1e-9);

        StressMetrics flagged = ForeignAdapterMath.computeStressMetrics(512, 1024, true);
        assertEquals(0.5, flagged.stressRatio(), 1e-9);
        assertTrue(flagged.overstressed());
        assertEquals(512.0, flagged.remainingStress(), 1e-9);

        StressMetrics overloaded = ForeignAdapterMath.computeStressMetrics(1500, 1024, false);
        assertEquals(1.0, overloaded.stressRatio(), 1e-9);
        assertTrue(overloaded.overstressed());
        assertEquals(-476.0, overloaded.remainingStress(), 1e-9);

        StressMetrics invalid = ForeignAdapterMath.computeStressMetrics(Double.NaN, -50, false);
        assertEquals(0.0, invalid.currentStress(), 1e-9);
        assertEquals(0.0, invalid.maxStress(), 1e-9);
        assertEquals(0.0, invalid.stressRatio(), 1e-9);
        assertFalse(invalid.overstressed());
        assertEquals(0.0, invalid.remainingStress(), 1e-9);
    }

    @Test
    void boilerLevelRespectsActiveStateBottlenecksAndMaxCap() {
        assertEquals(0, ForeignAdapterMath.computeBoilerLevel(false, 10, 18, 18));
        assertEquals(0, ForeignAdapterMath.computeBoilerLevel(true, 0, 18, 18));
        assertEquals(4, ForeignAdapterMath.computeBoilerLevel(true, 4, 18, 18));
        assertEquals(6, ForeignAdapterMath.computeBoilerLevel(true, 12, 6, 18));
        assertEquals(9, ForeignAdapterMath.computeBoilerLevel(true, 12, 18, 9));
        assertEquals(18, ForeignAdapterMath.computeBoilerLevel(true, 24, 24, 24));
    }

    @Test
    void normalizeDegreesWrapsIntoHalfOpenUnitCircleAndSanitizesNaN() {
        assertEquals(0.0, ForeignAdapterMath.normalizeDegrees(0.0), 1e-9);
        assertEquals(90.0, ForeignAdapterMath.normalizeDegrees(90.0), 1e-9);
        assertEquals(0.0, ForeignAdapterMath.normalizeDegrees(360.0), 1e-9);
        assertEquals(90.0, ForeignAdapterMath.normalizeDegrees(450.0), 1e-9);
        assertEquals(270.0, ForeignAdapterMath.normalizeDegrees(-90.0), 1e-9);
        assertEquals(0.0, ForeignAdapterMath.normalizeDegrees(-360.0), 1e-9);
        assertEquals(0.0, ForeignAdapterMath.normalizeDegrees(Double.NaN), 1e-9);
        assertEquals(0.0, ForeignAdapterMath.normalizeDegrees(Double.POSITIVE_INFINITY), 1e-9);
    }

    @Test
    void ticksToSecondsClampsNegativesAndScalesAtTwentyTps() {
        assertEquals(0.0, ForeignAdapterMath.ticksToSeconds(-10), 1e-9);
        assertEquals(0.0, ForeignAdapterMath.ticksToSeconds(0), 1e-9);
        assertEquals(10.0, ForeignAdapterMath.ticksToSeconds(200), 1e-9);
    }

    @Test
    void observerStageMetricsPrioritizeStandardPropertiesAndComputeNormalizedRipeness() {
        assertEquals(0, ForeignAdapterMath.stagePropertyPriority("age"));
        assertTrue(ForeignAdapterMath.stagePropertyPriority("age") < ForeignAdapterMath.stagePropertyPriority("honey_level"));
        assertTrue(ForeignAdapterMath.stagePropertyPriority("honey_level") < ForeignAdapterMath.stagePropertyPriority("level"));
        assertEquals(-1, ForeignAdapterMath.stagePropertyPriority("facing"));
        assertEquals(-1, ForeignAdapterMath.stagePropertyPriority(""));
        assertEquals(-1, ForeignAdapterMath.stagePropertyPriority(null));

        // Wheat crop age 0..7
        var unripe = ForeignAdapterMath.computeStageMetrics(0, 0, 7);
        assertEquals(0.0, unripe.stageRatio(), 1e-9);
        assertFalse(unripe.atMaxStage());

        var mid = ForeignAdapterMath.computeStageMetrics(3, 0, 7);
        assertEquals(3.0 / 7.0, mid.stageRatio(), 1e-9);
        assertFalse(mid.atMaxStage());

        var ripe = ForeignAdapterMath.computeStageMetrics(7, 0, 7);
        assertEquals(1.0, ripe.stageRatio(), 1e-9);
        assertTrue(ripe.atMaxStage());

        // Cauldron level 1..3 (non-zero min)
        var cauldronHalf = ForeignAdapterMath.computeStageMetrics(2, 1, 3);
        assertEquals(0.5, cauldronHalf.stageRatio(), 1e-9);
        assertFalse(cauldronHalf.atMaxStage());

        // Degenerate range
        var invalid = ForeignAdapterMath.computeStageMetrics(5, 5, 5);
        assertEquals(0.0, invalid.stageRatio(), 1e-9);
        assertFalse(invalid.atMaxStage());
    }

    @Test
    void thresholdSwitchMetricsComputeRangeRatioAndFallbackDisplayLevelSafely() {
        var normal = ForeignAdapterMath.computeThresholdSwitchMetrics(true, 32, 0, 64, 0.5f);
        assertTrue(normal.powered());
        assertEquals(0.5, normal.fillRatio(), 1e-9);
        assertEquals(32, normal.currentLevel());

        // Fallback to displayLevel when min==max
        var fallback = ForeignAdapterMath.computeThresholdSwitchMetrics(false, 12, 0, 0, 0.75f);
        assertFalse(fallback.powered());
        assertEquals(0.75, fallback.fillRatio(), 1e-9);
        assertEquals(12, fallback.currentLevel());

        // NaN/negative sanitization
        var bad = ForeignAdapterMath.computeThresholdSwitchMetrics(false, -10, 0, 0, Float.NaN);
        assertEquals(0.0, bad.fillRatio(), 1e-9);
        assertEquals(0, bad.currentLevel());
    }
}

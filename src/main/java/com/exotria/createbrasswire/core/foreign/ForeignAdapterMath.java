package com.exotria.createbrasswire.core.foreign;

import com.exotria.createbrasswire.core.port.PortSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java math and port-schema helpers for read-only foreign block adapters
 * (Universal NeoForge capabilities and generic analog comparator fallback).
 *
 * <p>Kept strictly free of Minecraft/NeoForge imports so it can be unit-tested headlessly.
 */
public final class ForeignAdapterMath {

    public static final int BREWING_DURATION_TICKS = 400;
    public static final int MAX_BREWING_FUEL = 20;

    public record EnergyMetrics(int energy, int maxEnergy, double fillRatio) {}

    public record TankSample(String fluidId, int amount, int capacity) {}

    public record FluidMetrics(String fluidId, long amount, long capacity, double fillRatio) {}

    public record SlotSample(String itemId, int count, int maxStackSize) {}

    public record ItemMetrics(
            double fillRatio,
            long totalItems,
            int emptySlots,
            String firstItemId,
            int firstItemCount
    ) {
        public static final ItemMetrics EMPTY = new ItemMetrics(0.0, 0L, 0, "", 0);
    }

    public record CrafterMetrics(int filledSlots, int disabledSlots, int occupiedMask, boolean triggered) {}

    public record BookshelfMetrics(int bookCount, int occupiedMask) {}

    public record FurnaceMetrics(double burnTimeSeconds, double cookProgress, boolean lit) {}

    public record BrewingMetrics(double brewProgress, int fuel, boolean active) {}

    public record StressMetrics(
            double currentStress,
            double maxStress,
            double stressRatio,
            boolean overstressed,
            double remainingStress
    ) {}

    public record StageMetrics(double stageRatio, boolean atMaxStage) {
        public static final StageMetrics NONE = new StageMetrics(0.0, false);
    }

    public record ThresholdSwitchMetrics(boolean powered, double fillRatio, int currentLevel) {}

    private ForeignAdapterMath() {}

    /**
     * Safely computes {@code numerator / denominator} clamped to {@code [0.0, 1.0]}.
     * Returns {@code 0.0} for non-finite, zero, or negative inputs.
     */
    public static double clampRatio(double numerator, double denominator) {
        if (!Double.isFinite(numerator) || !Double.isFinite(denominator)
                || denominator <= 0.0 || numerator <= 0.0) {
            return 0.0;
        }
        return Math.min(1.0, numerator / denominator);
    }

    /** Clamps a vanilla analog redstone/comparator signal to {@code [0, 15]}. */
    public static int clampAnalog(int signal) {
        return Math.max(0, Math.min(15, signal));
    }

    /** Normalizes a vanilla analog signal {@code [0..15]} to {@code [0.0..1.0]}. */
    public static double normalizeAnalog(int signal) {
        return clampAnalog(signal) / 15.0;
    }

    /**
     * Computes the effective capacity of an inventory slot.
     * Deep-storage slots ({@code slotLimit > 64}, e.g., drawers or bulk vaults) use {@code slotLimit}
     * directly rather than being artificially capped by the item's vanilla stack size.
     */
    public static int effectiveSlotCapacity(int stackMaxSize, int slotLimit) {
        if (slotLimit > 64) {
            return slotLimit;
        }
        if (stackMaxSize > 0 && slotLimit > 0) {
            return Math.min(stackMaxSize, slotLimit);
        }
        return Math.max(1, Math.max(stackMaxSize, slotLimit));
    }

    public static EnergyMetrics computeEnergyMetrics(int stored, int max) {
        int safeStored = Math.max(0, stored);
        int safeMax = Math.max(0, max);
        double ratio = clampRatio(safeStored, safeMax);
        return new EnergyMetrics(safeStored, safeMax, ratio);
    }

    public static FluidMetrics computeFluidMetrics(List<TankSample> tanks) {
        if (tanks == null || tanks.isEmpty()) {
            return new FluidMetrics("", 0L, 0L, 0.0);
        }
        long totalAmount = 0L;
        long totalCapacity = 0L;
        String firstFluidId = "";

        for (TankSample tank : tanks) {
            if (tank == null) {
                continue;
            }
            int amt = Math.max(0, tank.amount());
            int cap = Math.max(0, tank.capacity());
            totalAmount += amt;
            totalCapacity += cap;
            if (firstFluidId.isEmpty() && amt > 0 && tank.fluidId() != null && !tank.fluidId().isBlank()) {
                firstFluidId = tank.fluidId();
            }
        }
        double ratio = clampRatio(totalAmount, totalCapacity);
        return new FluidMetrics(firstFluidId, totalAmount, totalCapacity, ratio);
    }

    public static ItemMetrics computeItemMetrics(List<SlotSample> slots) {
        if (slots == null || slots.isEmpty()) {
            return ItemMetrics.EMPTY;
        }
        long totalItems = 0L;
        int emptySlots = 0;
        double fillSum = 0.0;
        String firstItemId = "";
        long firstItemCount = 0L;

        for (SlotSample slot : slots) {
            if (slot == null || slot.count() <= 0 || slot.itemId() == null || slot.itemId().isBlank()) {
                emptySlots++;
                continue;
            }
            int count = slot.count();
            int cap = Math.max(1, slot.maxStackSize());
            totalItems += count;
            fillSum += Math.min(1.0, (double) count / cap);
            if (firstItemId.isEmpty()) {
                firstItemId = slot.itemId();
                firstItemCount = count;
            } else if (firstItemId.equals(slot.itemId())) {
                firstItemCount += count;
            }
        }

        double fillRatio = clampRatio(fillSum, slots.size());
        int clampedFirstCount = (int) Math.min(Integer.MAX_VALUE, firstItemCount);
        return new ItemMetrics(fillRatio, totalItems, emptySlots, firstItemId, clampedFirstCount);
    }

    /**
     * Builds the read-only output port schema for a universal foreign block adapter.
     *
     * <p>When only one storage capability is present, its fill ratio port is named {@code FillRatio}.
     * When multiple capabilities coexist on the same block, ratios are disambiguated as
     * {@code EnergyFillRatio}, {@code FluidFillRatio}, and {@code ItemFillRatio}. Analog ports are
     * promoted to Simple mode when standalone, or tucked into Advanced mode when paired with a
     * richer storage capability.
     */
    public static List<PortSpec> buildUniversalPorts(
            boolean hasEnergy,
            boolean hasFluid,
            boolean hasItem,
            boolean hasAnalog
    ) {
        int capCount = (hasEnergy ? 1 : 0) + (hasFluid ? 1 : 0) + (hasItem ? 1 : 0);
        boolean disambiguateRatio = capCount > 1;
        List<PortSpec> ports = new ArrayList<>();

        if (hasEnergy) {
            ports.add(PortSpec.numberOutput("Energy"));
            ports.add(PortSpec.numberOutput("MaxEnergy"));
            ports.add(PortSpec.numberOutput(disambiguateRatio ? "EnergyFillRatio" : "FillRatio"));
        }
        if (hasFluid) {
            ports.add(PortSpec.stringOutput("FluidId"));
            ports.add(PortSpec.numberOutput("Amount"));
            ports.add(PortSpec.numberOutput("Capacity"));
            ports.add(PortSpec.numberOutput(disambiguateRatio ? "FluidFillRatio" : "FillRatio"));
        }
        if (hasItem) {
            ports.add(PortSpec.numberOutput(disambiguateRatio ? "ItemFillRatio" : "FillRatio"));
            ports.add(PortSpec.numberOutput("TotalItems"));
            ports.add(PortSpec.numberOutput("EmptySlots"));
            ports.add(PortSpec.stringOutput("FirstItemId").asAdvanced());
            ports.add(PortSpec.itemFilterOutput("FirstItem").asAdvanced());
        }
        if (hasAnalog) {
            PortSpec analog = PortSpec.numberOutput("AnalogSignal");
            PortSpec normalized = PortSpec.numberOutput("Normalized");
            if (capCount == 0) {
                ports.add(analog);
                ports.add(normalized);
            } else {
                ports.add(analog.asAdvanced());
                ports.add(normalized.asAdvanced());
            }
        }
        return List.copyOf(ports);
    }

    /** Computes Crafter slot counts and 9-bit occupied mask safely across {@code 0..8}. */
    public static CrafterMetrics computeCrafterMetrics(boolean[] filled, boolean[] disabled, boolean triggered) {
        int filledSlots = 0;
        int disabledSlots = 0;
        int occupiedMask = 0;
        for (int i = 0; i < 9; i++) {
            boolean isFilled = filled != null && i < filled.length && filled[i];
            boolean isDisabled = disabled != null && i < disabled.length && disabled[i];
            if (isFilled) {
                filledSlots++;
                occupiedMask |= (1 << i);
            }
            if (isDisabled) {
                disabledSlots++;
            }
        }
        return new CrafterMetrics(filledSlots, disabledSlots, occupiedMask, triggered);
    }

    /** Computes Chiseled Bookshelf book count and 6-bit occupied mask safely across {@code 0..5}. */
    public static BookshelfMetrics computeBookshelfMetrics(boolean[] occupied) {
        int bookCount = 0;
        int occupiedMask = 0;
        for (int i = 0; i < 6; i++) {
            if (occupied != null && i < occupied.length && occupied[i]) {
                bookCount++;
                occupiedMask |= (1 << i);
            }
        }
        return new BookshelfMetrics(bookCount, occupiedMask);
    }

    /** Computes Furnace / Blast Furnace / Smoker burn time (seconds), cook progress, and lit state. */
    public static FurnaceMetrics computeFurnaceMetrics(int burnTicks, int cookTime, int cookTotal, boolean stateLit) {
        double burnSeconds = Math.max(0, burnTicks) / 20.0;
        double progress = clampRatio(cookTime, cookTotal);
        boolean lit = stateLit || burnTicks > 0;
        return new FurnaceMetrics(burnSeconds, progress, lit);
    }

    /** Computes Brewing Stand normalized progress (0.0 -> 1.0 as brewTime counts down from 400 -> 0). */
    public static BrewingMetrics computeBrewingMetrics(int brewTimeTicks, int fuel) {
        boolean active = brewTimeTicks > 0;
        double progress = active
                ? clampRatio(BREWING_DURATION_TICKS - Math.min(BREWING_DURATION_TICKS, brewTimeTicks), BREWING_DURATION_TICKS)
                : 0.0;
        int safeFuel = Math.max(0, Math.min(MAX_BREWING_FUEL, fuel));
        return new BrewingMetrics(progress, safeFuel, active);
    }

    /** Converts a 0-based lectern page index into a 1-based page number clamped to {@code totalPages}. */
    public static int computeLecternPage(boolean hasBook, int zeroBasedPage, int totalPages) {
        if (!hasBook) {
            return 0;
        }
        int page = Math.max(1, zeroBasedPage + 1);
        return totalPages > 0 ? Math.min(totalPages, page) : page;
    }

    /** Computes Create Stressometer metrics including signed headroom ({@code maxStress - currentStress}). */
    public static StressMetrics computeStressMetrics(double currentStress, double maxStress, boolean networkOverstressed) {
        double safeCurrent = Double.isFinite(currentStress) ? Math.max(0.0, currentStress) : 0.0;
        double safeMax = Double.isFinite(maxStress) ? Math.max(0.0, maxStress) : 0.0;
        double ratio = clampRatio(safeCurrent, safeMax);
        boolean overstressed = networkOverstressed || (safeCurrent > 0.0 && safeCurrent > safeMax);
        double remaining = safeMax - safeCurrent;
        return new StressMetrics(safeCurrent, safeMax, ratio, overstressed, remaining);
    }

    /** Computes effective Create Steam Boiler level clamped to {@code [0, 18]}. */
    public static int computeBoilerLevel(boolean active, int activeHeat, int maxHeatForSize, int maxHeatForWater) {
        if (!active || activeHeat <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(18, Math.min(activeHeat, Math.min(maxHeatForSize, maxHeatForWater))));
    }

    /** Wraps an angle in degrees into {@code [0.0, 360.0)}, returning {@code 0.0} for non-finite inputs. */
    public static double normalizeDegrees(double degrees) {
        if (!Double.isFinite(degrees)) {
            return 0.0;
        }
        double wrapped = degrees % 360.0;
        if (wrapped < 0.0) {
            wrapped += 360.0;
        }
        return wrapped == 0.0 ? 0.0 : wrapped;
    }

    /** Converts a non-negative tick count to seconds at 20 TPS. */
    public static double ticksToSeconds(int ticks) {
        return Math.max(0, ticks) / 20.0;
    }

    /**
     * Returns priority index ({@code 0} = highest, {@code -1} = unrecognized) for standard Vanilla
     * integer growth/fill stage properties observed through an {@code ObserverBlock}.
     */
    public static int stagePropertyPriority(String propertyName) {
        if (propertyName == null || propertyName.isBlank()) {
            return -1;
        }
        return switch (propertyName) {
            case "age" -> 0;
            case "honey_level" -> 1;
            case "level" -> 2;
            case "charges" -> 3;
            case "moisture" -> 4;
            case "bites" -> 5;
            default -> -1;
        };
    }

    /** Computes normalized {@code [0.0..1.0]} growth/fill ratio and {@code atMaxStage} for an integer stage property. */
    public static StageMetrics computeStageMetrics(int current, int min, int max) {
        if (max <= min) {
            return StageMetrics.NONE;
        }
        double ratio = clampRatio(current - min, max - min);
        return new StageMetrics(ratio, current >= max);
    }

    /** Computes Create Threshold Switch normalized fill ratio and sanitized level metrics. */
    public static ThresholdSwitchMetrics computeThresholdSwitchMetrics(
            boolean powered,
            int currentLevel,
            int minLevel,
            int maxLevel,
            float displayLevel
    ) {
        double ratio;
        if (maxLevel > minLevel) {
            ratio = clampRatio(currentLevel - minLevel, maxLevel - minLevel);
        } else if (Float.isFinite(displayLevel) && displayLevel > 0.0f) {
            ratio = clampRatio(displayLevel, 1.0);
        } else {
            ratio = 0.0;
        }
        return new ThresholdSwitchMetrics(powered, ratio, Math.max(0, currentLevel));
    }
}

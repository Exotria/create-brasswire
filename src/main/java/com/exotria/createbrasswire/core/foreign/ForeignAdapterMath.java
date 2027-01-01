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
}

package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.EnergyMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.FluidMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.ItemMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.SlotSample;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.TankSample;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only {@link com.exotria.createbrasswire.api.IWireNode} adapter wrapping standard NeoForge
 * {@code EnergyStorage}, {@code FluidHandler}, and {@code ItemHandler} capabilities plus the
 * vanilla {@code hasAnalogOutputSignal()} comparator catch-all fallback.
 *
 * <p>Uses same-tick snapshot memoization per capability domain so reading multiple output ports
 * during one poll or inspection pass scans inventories and tanks only once per game tick, without
 * holding stale capability references across ticks.
 */
public final class UniversalCapabilityWireNode extends AbstractReadOnlyForeignNode {

    private final boolean hasEnergy;
    private final boolean hasFluid;
    private final boolean hasItem;
    private final boolean hasAnalog;
    @Nullable
    private final Direction preferredSide;

    private long cachedEnergyTick = Long.MIN_VALUE;
    private EnergyMetrics cachedEnergy = new EnergyMetrics(0, 0, 0.0);

    private long cachedFluidTick = Long.MIN_VALUE;
    private FluidMetrics cachedFluid = new FluidMetrics("", 0L, 0L, 0.0);

    private long cachedItemTick = Long.MIN_VALUE;
    private ItemMetrics cachedItem = ItemMetrics.EMPTY;

    public UniversalCapabilityWireNode(
            Level level,
            BlockPos pos,
            @Nullable String inspectTitle,
            boolean hasEnergy,
            boolean hasFluid,
            boolean hasItem,
            boolean hasAnalog,
            @Nullable Direction preferredSide
    ) {
        super(
                level,
                pos,
                inspectTitle,
                ForeignAdapterMath.buildUniversalPorts(hasEnergy, hasFluid, hasItem, hasAnalog),
                POLL_STANDARD_TICKS
        );
        this.hasEnergy = hasEnergy;
        this.hasFluid = hasFluid;
        this.hasItem = hasItem;
        this.hasAnalog = hasAnalog;
        this.preferredSide = preferredSide;
    }

    /**
     * Resolves a sided NeoForge block capability deterministically by probing unsided ({@code null})
     * FIRST (so {@code SidedInvWrapper} exposes all slots and client/server agree on ports and
     * values), then {@code preferredSide}, then remaining faces.
     */
    @Nullable
    public static <T> T resolveBestCapability(
            Level level,
            BlockPos pos,
            BlockCapability<T, Direction> capability,
            @Nullable Direction preferredSide
    ) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        T unsided = level.getCapability(capability, pos, null);
        if (unsided != null) {
            return unsided;
        }
        if (preferredSide != null) {
            T sided = level.getCapability(capability, pos, preferredSide);
            if (sided != null) {
                return sided;
            }
        }
        for (Direction dir : Direction.values()) {
            if (dir == preferredSide) {
                continue;
            }
            T found = level.getCapability(capability, pos, dir);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Override
    @Nullable
    protected WireValue readOutput(String portId) {
        return switch (portId) {
            case "Energy" -> hasEnergy ? WireValue.ofNumber(sampleEnergy().energy()) : null;
            case "MaxEnergy" -> hasEnergy ? WireValue.ofNumber(sampleEnergy().maxEnergy()) : null;
            case "EnergyFillRatio" -> hasEnergy ? WireValue.ofNumber(sampleEnergy().fillRatio()) : null;

            case "FluidId" -> hasFluid ? WireValue.ofString(sampleFluid().fluidId()) : null;
            case "Amount" -> hasFluid ? WireValue.ofNumber(sampleFluid().amount()) : null;
            case "Capacity" -> hasFluid ? WireValue.ofNumber(sampleFluid().capacity()) : null;
            case "FluidFillRatio" -> hasFluid ? WireValue.ofNumber(sampleFluid().fillRatio()) : null;

            case "ItemFillRatio" -> hasItem ? WireValue.ofNumber(sampleItem().fillRatio()) : null;
            case "TotalItems" -> hasItem ? WireValue.ofNumber(sampleItem().totalItems()) : null;
            case "EmptySlots" -> hasItem ? WireValue.ofNumber(sampleItem().emptySlots()) : null;
            case "FirstItemId" -> hasItem ? WireValue.ofString(sampleItem().firstItemId()) : null;
            case "FirstItem" -> {
                if (!hasItem) {
                    yield null;
                }
                ItemMetrics metrics = sampleItem();
                yield WireValue.ofItemFilter(MatchSpec.ofItem(metrics.firstItemId(), metrics.firstItemCount()));
            }

            case "FillRatio" -> {
                if (hasEnergy && !hasFluid && !hasItem) {
                    yield WireValue.ofNumber(sampleEnergy().fillRatio());
                }
                if (hasFluid && !hasEnergy && !hasItem) {
                    yield WireValue.ofNumber(sampleFluid().fillRatio());
                }
                if (hasItem && !hasEnergy && !hasFluid) {
                    yield WireValue.ofNumber(sampleItem().fillRatio());
                }
                yield null;
            }

            case "AnalogSignal" -> hasAnalog ? WireValue.ofNumber(readAnalogSignal()) : null;
            case "Normalized" -> hasAnalog ? WireValue.ofNumber(ForeignAdapterMath.normalizeAnalog(readAnalogSignal())) : null;
            default -> null;
        };
    }

    private EnergyMetrics sampleEnergy() {
        long tick = level.getGameTime();
        if (tick == cachedEnergyTick) {
            return cachedEnergy;
        }
        IEnergyStorage storage = resolveBestCapability(level, pos, Capabilities.EnergyStorage.BLOCK, preferredSide);
        if (storage == null) {
            cachedEnergy = new EnergyMetrics(0, 0, 0.0);
        } else {
            cachedEnergy = ForeignAdapterMath.computeEnergyMetrics(
                    storage.getEnergyStored(),
                    storage.getMaxEnergyStored()
            );
        }
        cachedEnergyTick = tick;
        return cachedEnergy;
    }

    private FluidMetrics sampleFluid() {
        long tick = level.getGameTime();
        if (tick == cachedFluidTick) {
            return cachedFluid;
        }
        IFluidHandler handler = resolveBestCapability(level, pos, Capabilities.FluidHandler.BLOCK, preferredSide);
        if (handler == null) {
            cachedFluid = new FluidMetrics("", 0L, 0L, 0.0);
        } else {
            int tankCount = handler.getTanks();
            List<TankSample> samples = new ArrayList<>(Math.max(0, tankCount));
            for (int i = 0; i < tankCount; i++) {
                FluidStack stack = handler.getFluidInTank(i);
                int capacity = handler.getTankCapacity(i);
                String fluidId = stack.isEmpty() ? "" : BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString();
                int amount = stack.isEmpty() ? 0 : stack.getAmount();
                samples.add(new TankSample(fluidId, amount, capacity));
            }
            cachedFluid = ForeignAdapterMath.computeFluidMetrics(samples);
        }
        cachedFluidTick = tick;
        return cachedFluid;
    }

    private ItemMetrics sampleItem() {
        long tick = level.getGameTime();
        if (tick == cachedItemTick) {
            return cachedItem;
        }
        IItemHandler handler = resolveBestCapability(level, pos, Capabilities.ItemHandler.BLOCK, preferredSide);
        if (handler == null) {
            cachedItem = ItemMetrics.EMPTY;
        } else {
            int slotCount = handler.getSlots();
            List<SlotSample> samples = new ArrayList<>(Math.max(0, slotCount));
            for (int i = 0; i < slotCount; i++) {
                ItemStack stack = handler.getStackInSlot(i);
                if (stack.isEmpty()) {
                    samples.add(new SlotSample("", 0, 1));
                } else {
                    String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                    int effectiveCap = ForeignAdapterMath.effectiveSlotCapacity(
                            stack.getMaxStackSize(),
                            handler.getSlotLimit(i)
                    );
                    samples.add(new SlotSample(itemId, stack.getCount(), effectiveCap));
                }
            }
            cachedItem = ForeignAdapterMath.computeItemMetrics(samples);
        }
        cachedItemTick = tick;
        return cachedItem;
    }

    private int readAnalogSignal() {
        BlockState state = level.getBlockState(pos);
        if (!state.hasAnalogOutputSignal()) {
            return 0;
        }
        return ForeignAdapterMath.clampAnalog(state.getAnalogOutputSignal(level, pos));
    }
}

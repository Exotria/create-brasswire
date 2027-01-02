package com.exotria.createbrasswire.compat.create;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.content.foreign.AbstractReadOnlyForeignNode;
import com.exotria.createbrasswire.content.foreign.UniversalCapabilityWireNode;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.FluidMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.ItemMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.SlotSample;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.StressMetrics;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.TankSample;
import com.exotria.createbrasswire.core.foreign.ForeignAdapterMath.ThresholdSwitchMetrics;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.pulley.PulleyBlockEntity;
import com.simibubi.create.content.fluids.tank.BoilerData;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlockEntity;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.content.redstone.smartObserver.SmartObserverBlock;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.observer.TrackObserver;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Dedicated Create 6.0 ({@code 6.0.10-280}) read-only {@link com.exotria.createbrasswire.api.IWireNode}
 * adapters registered at {@code EventPriority.LOW} (zero Mixins, zero reflection).
 *
 * <p>Only invoked behind {@code ModList.get().isLoaded("create")} so {@code ForeignBlockAdapters}
 * never loads Create classes eagerly.
 */
public final class CreateBlockAdapters {

    private static final List<PortSpec> ANALOG_LEVER_PORTS = List.of(
            PortSpec.numberOutput("Signal"),
            PortSpec.numberOutput("Normalized")
    );

    private static final List<PortSpec> VALVE_HANDLE_PORTS = List.of(
            PortSpec.numberOutput("Angle"),
            PortSpec.numberOutput("Active"),
            PortSpec.numberOutput("Speed")
    );

    private static final List<PortSpec> SPEEDOMETER_PORTS = List.of(
            PortSpec.numberOutput("Speed"),
            PortSpec.numberOutput("AbsSpeed"),
            PortSpec.numberOutput("Moving").asAdvanced()
    );

    private static final List<PortSpec> STRESSOMETER_PORTS = List.of(
            PortSpec.numberOutput("CurrentStress"),
            PortSpec.numberOutput("MaxStress"),
            PortSpec.numberOutput("StressRatio"),
            PortSpec.numberOutput("Overstressed"),
            PortSpec.numberOutput("RemainingStress").asAdvanced()
    );

    private static final List<PortSpec> ENCASED_FAN_PORTS = List.of(
            PortSpec.numberOutput("RPM"),
            PortSpec.numberOutput("AirFlowRange"),
            PortSpec.numberOutput("IsPushing")
    );

    private static final List<PortSpec> REDSTONE_LINK_PORTS = List.of(
            PortSpec.numberOutput("Signal"),
            PortSpec.numberOutput("Normalized"),
            PortSpec.numberOutput("IsReceiver"),
            PortSpec.stringOutput("Freq1"),
            PortSpec.stringOutput("Freq2")
    );

    private static final List<PortSpec> FLUID_TANK_PORTS = List.of(
            PortSpec.numberOutput("FillRatio"),
            PortSpec.stringOutput("FluidId"),
            PortSpec.numberOutput("BoilerLevel"),
            PortSpec.numberOutput("WaterSupply"),
            PortSpec.numberOutput("HeatLevel"),
            PortSpec.numberOutput("Active")
    );

    private static final List<PortSpec> BASIN_PORTS = List.of(
            PortSpec.numberOutput("FillRatio"),
            PortSpec.stringOutput("FluidId"),
            PortSpec.numberOutput("HeatLevel"),
            PortSpec.numberOutput("Active")
    );

    private static final List<PortSpec> BLAZE_BURNER_PORTS = List.of(
            PortSpec.numberOutput("HeatLevel"),
            PortSpec.numberOutput("BurnTime")
    );

    private static final List<PortSpec> BEARING_PORTS = List.of(
            PortSpec.numberOutput("Angle"),
            PortSpec.numberOutput("Running"),
            PortSpec.numberOutput("Assembled")
    );

    private static final List<PortSpec> PULLEY_PORTS = List.of(
            PortSpec.numberOutput("Extension"),
            PortSpec.numberOutput("Moving")
    );

    private static final List<PortSpec> ITEM_VAULT_PORTS = List.of(
            PortSpec.numberOutput("FillRatio"),
            PortSpec.numberOutput("TotalItems")
    );

    private static final List<PortSpec> TRAIN_PORTS = List.of(
            PortSpec.numberOutput("TrainPresent"),
            PortSpec.stringOutput("TrainName"),
            PortSpec.numberOutput("TrainSpeed")
    );

    private static final List<PortSpec> LOGISTICS_PORTS = List.of(
            PortSpec.numberOutput("StockCount"),
            PortSpec.numberOutput("TargetCount"),
            PortSpec.numberOutput("Satisfied")
    );

    private static final List<PortSpec> SCHEMATICANNON_PORTS = List.of(
            PortSpec.stringOutput("Status"),
            PortSpec.stringOutput("StatusDetail"),
            PortSpec.numberOutput("Progress"),
            PortSpec.stringOutput("MissingItem"),
            PortSpec.numberOutput("FuelLevel"),
            PortSpec.numberOutput("BlocksPlaced"),
            PortSpec.numberOutput("BlocksToPlace"),
            PortSpec.numberOutput("Running")
    );

    private static final List<PortSpec> PACKAGER_PORTS = List.of(
            PortSpec.stringOutput("Address"),
            PortSpec.numberOutput("Busy"),
            PortSpec.numberOutput("QueuedPackages"),
            PortSpec.numberOutput("TotalStock")
    );

    private static final List<PortSpec> ORE_PROCESSOR_PORTS = List.of(
            PortSpec.numberOutput("OreFreq"),
            PortSpec.numberOutput("RPM"),
            PortSpec.numberOutput("Busy")
    );

    private static final List<PortSpec> SMART_OBSERVER_PORTS = List.of(
            PortSpec.numberOutput("Powered"),
            PortSpec.itemFilterOutput("Filter")
    );

    private static final List<PortSpec> THRESHOLD_SWITCH_PORTS = List.of(
            PortSpec.numberOutput("Powered"),
            PortSpec.numberOutput("FillRatio"),
            PortSpec.numberOutput("CurrentLevel")
    );

    private CreateBlockAdapters() {}

    public static void register(RegisterCapabilitiesEvent event) {
        registerAnalogLever(event);
        registerValveHandle(event);
        registerSpeedometer(event);
        registerStressometer(event);
        registerEncasedFan(event);
        registerRedstoneLink(event);
        registerSmartObserver(event);
        registerThresholdSwitch(event);
        registerFluidTank(event, AllBlockEntityTypes.FLUID_TANK.get());
        registerFluidTank(event, AllBlockEntityTypes.CREATIVE_FLUID_TANK.get());
        registerBasin(event);
        registerBlazeBurner(event);
        registerBearing(event, AllBlockEntityTypes.MECHANICAL_BEARING.get());
        registerBearing(event, AllBlockEntityTypes.WINDMILL_BEARING.get());
        registerPulley(event, AllBlockEntityTypes.ROPE_PULLEY.get());
        registerPulley(event, AllBlockEntityTypes.ELEVATOR_PULLEY.get());
        registerItemVault(event);
        registerTrainStation(event);
        registerTrackObserver(event);
        registerFactoryPanel(event);
        registerPackagerLink(event);
        registerSchematicannon(event);
        registerPackager(event, AllBlockEntityTypes.PACKAGER.get());
        registerPackager(event, AllBlockEntityTypes.REPACKAGER.get());
        registerMillstone(event);
        registerCrushingWheelController(event);

        CreateBrasswire.LOGGER.info(
                "[Brasswire] Registered Create 6.0 dedicated read-only IWireNode adapters (20 block entity families)"
        );
    }

    private static void registerAnalogLever(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.ANALOG_LEVER.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            ANALOG_LEVER_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> {
                                int sig = ForeignAdapterMath.clampAnalog(be.getState());
                                return switch (portId) {
                                    case "Signal" -> WireValue.ofNumber(sig);
                                    case "Normalized" -> WireValue.ofNumber(ForeignAdapterMath.normalizeAnalog(sig));
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    private static void registerValveHandle(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.VALVE_HANDLE.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            VALVE_HANDLE_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> switch (portId) {
                                case "Angle" -> WireValue.ofNumber(be.angleInput != null ? be.angleInput.getValue() : 0);
                                case "Active" -> WireValue.ofBoolean(be.inUse > 0);
                                case "Speed" -> WireValue.ofNumber(be.getGeneratedSpeed());
                                default -> null;
                            }
                    );
                }
        );
    }

    private static void registerSpeedometer(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.SPEEDOMETER.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            SPEEDOMETER_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> {
                                float speed = be.getSpeed();
                                return switch (portId) {
                                    case "Speed" -> WireValue.ofNumber(speed);
                                    case "AbsSpeed" -> WireValue.ofNumber(Math.abs(speed));
                                    case "Moving" -> WireValue.ofBoolean(Math.abs(speed) > 1e-4f);
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    private static void registerStressometer(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.STRESSOMETER.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            STRESSOMETER_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> {
                                StressMetrics m = ForeignAdapterMath.computeStressMetrics(
                                        be.getNetworkStress(),
                                        be.getNetworkCapacity(),
                                        be.isOverStressed()
                                );
                                return switch (portId) {
                                    case "CurrentStress" -> WireValue.ofNumber(m.currentStress());
                                    case "MaxStress" -> WireValue.ofNumber(m.maxStress());
                                    case "StressRatio" -> WireValue.ofNumber(m.stressRatio());
                                    case "Overstressed" -> WireValue.ofBoolean(m.overstressed());
                                    case "RemainingStress" -> WireValue.ofNumber(m.remainingStress());
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    private static void registerEncasedFan(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.ENCASED_FAN.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            ENCASED_FAN_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> switch (portId) {
                                case "RPM" -> WireValue.ofNumber(be.getSpeed());
                                case "AirFlowRange" -> WireValue.ofNumber(
                                        be.airCurrent != null ? be.airCurrent.maxDistance : 0.0);
                                case "IsPushing" -> WireValue.ofBoolean(
                                        be.airCurrent != null
                                                && be.airCurrent.maxDistance > 0.0f
                                                && be.airCurrent.pushing);
                                default -> null;
                            }
                    );
                }
        );
    }

    private static void registerRedstoneLink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.REDSTONE_LINK.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            REDSTONE_LINK_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> {
                                BlockState s = level.getBlockState(be.getBlockPos());
                                boolean receiver = s.hasProperty(RedstoneLinkBlock.RECEIVER)
                                        && s.getValue(RedstoneLinkBlock.RECEIVER);
                                int sig = ForeignAdapterMath.clampAnalog(
                                        receiver ? be.getReceivedSignal() : be.getSignal());
                                return switch (portId) {
                                    case "Signal" -> WireValue.ofNumber(sig);
                                    case "Normalized" -> WireValue.ofNumber(ForeignAdapterMath.normalizeAnalog(sig));
                                    case "IsReceiver" -> WireValue.ofBoolean(receiver);
                                    case "Freq1" -> WireValue.ofString(readLinkFreqId(be.getBehaviour(LinkBehaviour.TYPE), true));
                                    case "Freq2" -> WireValue.ofString(readLinkFreqId(be.getBehaviour(LinkBehaviour.TYPE), false));
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    private static String readLinkFreqId(@Nullable LinkBehaviour link, boolean first) {
        if (link == null) {
            return "";
        }
        Couple<RedstoneLinkNetworkHandler.Frequency> key = link.getNetworkKey();
        if (key == null) {
            return "";
        }
        RedstoneLinkNetworkHandler.Frequency freq = first ? key.getFirst() : key.getSecond();
        if (freq == null) {
            return "";
        }
        ItemStack stack = freq.getStack();
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static <T extends FluidTankBlockEntity> void registerFluidTank(
            RegisterCapabilitiesEvent event,
            BlockEntityType<T> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                type,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            FLUID_TANK_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> {
                                FluidTankBlockEntity ctrl = be.getControllerBE();
                                if (ctrl == null) {
                                    ctrl = be;
                                }
                                FluidTank inv = ctrl.getTankInventory();
                                FluidStack fs = inv != null ? inv.getFluid() : FluidStack.EMPTY;
                                int cap = inv != null ? inv.getCapacity() : 0;
                                BoilerData boiler = ctrl.boiler;
                                return switch (portId) {
                                    case "FillRatio" -> WireValue.ofNumber(
                                            ForeignAdapterMath.clampRatio(fs.isEmpty() ? 0 : fs.getAmount(), cap));
                                    case "FluidId" -> WireValue.ofString(
                                            fs.isEmpty() ? "" : BuiltInRegistries.FLUID.getKey(fs.getFluid()).toString());
                                    case "BoilerLevel" -> WireValue.ofNumber(
                                            boiler != null
                                                    ? ForeignAdapterMath.computeBoilerLevel(
                                                            boiler.isActive(),
                                                            boiler.activeHeat,
                                                            boiler.getMaxHeatLevelForBoilerSize(ctrl.getTotalTankSize()),
                                                            boiler.getMaxHeatLevelForWaterSupply())
                                                    : 0);
                                    case "WaterSupply" -> WireValue.ofNumber(boiler != null ? boiler.waterSupply : 0.0);
                                    case "HeatLevel" -> WireValue.ofNumber(boiler != null ? boiler.activeHeat : 0);
                                    case "Active" -> WireValue.ofBoolean(boiler != null && boiler.isActive());
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    private static void registerBasin(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.BASIN.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new BasinWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerBlazeBurner(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.HEATER.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            BLAZE_BURNER_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> switch (portId) {
                                case "HeatLevel" -> WireValue.ofNumber(be.getHeatLevelFromBlock().ordinal());
                                case "BurnTime" -> WireValue.ofNumber(
                                        ForeignAdapterMath.ticksToSeconds(be.getRemainingBurnTime()));
                                default -> null;
                            }
                    );
                }
        );
    }

    private static <T extends MechanicalBearingBlockEntity> void registerBearing(
            RegisterCapabilitiesEvent event,
            BlockEntityType<T> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                type,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            BEARING_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> switch (portId) {
                                case "Angle" -> WireValue.ofNumber(
                                        ForeignAdapterMath.normalizeDegrees(be.getInterpolatedAngle(1.0f)));
                                case "Running" -> WireValue.ofBoolean(be.isRunning());
                                case "Assembled" -> WireValue.ofBoolean(be.getMovedContraption() != null);
                                default -> null;
                            }
                    );
                }
        );
    }

    private static <T extends PulleyBlockEntity> void registerPulley(
            RegisterCapabilitiesEvent event,
            BlockEntityType<T> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                type,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            PULLEY_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> switch (portId) {
                                case "Extension" -> WireValue.ofNumber(Math.max(0.0, be.offset));
                                case "Moving" -> WireValue.ofBoolean(
                                        be.running && Math.abs(be.getMovementSpeed()) > 1e-4f);
                                default -> null;
                            }
                    );
                }
        );
    }

    private static void registerItemVault(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.ITEM_VAULT.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return new ItemVaultWireNode(level, be.getBlockPos(), be);
                }
        );
    }

    private static void registerTrainStation(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.TRACK_STATION.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            TRAIN_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> {
                                GlobalStation station = be.getStation();
                                Train train = station != null ? station.getPresentTrain() : null;
                                return switch (portId) {
                                    case "TrainPresent" -> WireValue.ofBoolean(train != null);
                                    case "TrainName" -> WireValue.ofString(
                                            train != null && train.name != null ? train.name.getString() : "");
                                    case "TrainSpeed" -> WireValue.ofNumber(
                                            train != null ? train.speed * 20.0 : 0.0);
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    private static void registerTrackObserver(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.TRACK_OBSERVER.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            TRAIN_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> {
                                TrackObserver obs = be.getObserver();
                                UUID trainId = obs != null ? obs.getCurrentTrain() : null;
                                Train train = (trainId != null && !level.isClientSide && Create.RAILWAYS != null)
                                        ? Create.RAILWAYS.trains.get(trainId)
                                        : null;
                                boolean present = obs != null && (obs.isActivated() || trainId != null);
                                return switch (portId) {
                                    case "TrainPresent" -> WireValue.ofBoolean(present);
                                    case "TrainName" -> WireValue.ofString(
                                            train != null && train.name != null ? train.name.getString() : "");
                                    case "TrainSpeed" -> WireValue.ofNumber(
                                            train != null ? train.speed * 20.0 : 0.0);
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    private static void registerFactoryPanel(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.FACTORY_PANEL.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            LOGISTICS_PORTS,
                            AbstractReadOnlyForeignNode.POLL_SLOW_TICKS,
                            portId -> {
                                FactoryPanelBehaviour panel = findFirstActivePanel(be);
                                if (panel == null) {
                                    return WireValue.ZERO;
                                }
                                return switch (portId) {
                                    case "StockCount" -> WireValue.ofNumber(panel.getLevelInStorage());
                                    case "TargetCount" -> WireValue.ofNumber(panel.count);
                                    case "Satisfied" -> WireValue.ofBoolean(panel.satisfied);
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }

    @Nullable
    private static FactoryPanelBehaviour findFirstActivePanel(FactoryPanelBlockEntity be) {
        if (be.panels == null) {
            return null;
        }
        for (FactoryPanelBehaviour panel : be.panels.values()) {
            if (panel != null && panel.isActive()) {
                return panel;
            }
        }
        return null;
    }

    private static void registerPackagerLink(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.PACKAGER_LINK.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            LOGISTICS_PORTS,
                            AbstractReadOnlyForeignNode.POLL_SLOW_TICKS,
                            portId -> readPackagerLinkPort(level, be, portId)
                    );
                }
        );
    }

    @Nullable
    private static WireValue readPackagerLinkPort(Level level, PackagerLinkBlockEntity be, String portId) {
        if ("TargetCount".equals(portId)) {
            return WireValue.ZERO;
        }
        if (!(level instanceof ServerLevel serverLevel) || be.behaviour == null || be.behaviour.freqId == null) {
            return WireValue.ZERO;
        }
        UUID freqId = be.behaviour.freqId;
        InventorySummary summary = LevelWireGraphHost.get(serverLevel)
                .getCachedStorageSnapshot(freqId, () -> LogisticsManager.getSummaryOfNetwork(freqId, true));
        return switch (portId) {
            case "StockCount" -> WireValue.ofNumber(summary != null ? summary.getTotalCount() : 0);
            case "Satisfied" -> WireValue.ofBoolean(summary != null && !summary.isEmpty());
            default -> null;
        };
    }

    private static String blockTitle(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock().getName().getString();
    }

    private static final class BasinWireNode extends AbstractReadOnlyForeignNode {
        private final BasinBlockEntity basin;
        private long cachedTick = Long.MIN_VALUE;
        private FluidMetrics cachedFluid = new FluidMetrics("", 0L, 0L, 0.0);

        BasinWireNode(Level level, BlockPos pos, BasinBlockEntity basin) {
            super(level, pos, blockTitle(level, pos), BASIN_PORTS, POLL_STANDARD_TICKS);
            this.basin = basin;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            return switch (portId) {
                case "FillRatio" -> WireValue.ofNumber(sampleFluid().fillRatio());
                case "FluidId" -> WireValue.ofString(sampleFluid().fluidId());
                case "HeatLevel" -> WireValue.ofNumber(
                        BasinBlockEntity.getHeatLevelOf(level.getBlockState(pos.below())).ordinal());
                case "Active" -> WireValue.ofBoolean(!basin.isEmpty());
                default -> null;
            };
        }

        private FluidMetrics sampleFluid() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return cachedFluid;
            }
            IFluidHandler handler = UniversalCapabilityWireNode.resolveBestCapability(
                    level, pos, Capabilities.FluidHandler.BLOCK, null);
            if (handler == null) {
                cachedFluid = new FluidMetrics("", 0L, 0L, 0.0);
            } else {
                int tankCount = handler.getTanks();
                List<TankSample> samples = new ArrayList<>(Math.max(0, tankCount));
                for (int i = 0; i < tankCount; i++) {
                    FluidStack stack = handler.getFluidInTank(i);
                    int capacity = handler.getTankCapacity(i);
                    String id = stack.isEmpty() ? "" : BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString();
                    int amount = stack.isEmpty() ? 0 : stack.getAmount();
                    samples.add(new TankSample(id, amount, capacity));
                }
                cachedFluid = ForeignAdapterMath.computeFluidMetrics(samples);
            }
            cachedTick = tick;
            return cachedFluid;
        }
    }

    private static final class ItemVaultWireNode extends AbstractReadOnlyForeignNode {
        private final ItemVaultBlockEntity vault;
        private long cachedTick = Long.MIN_VALUE;
        private ItemMetrics cachedItem = ItemMetrics.EMPTY;

        ItemVaultWireNode(Level level, BlockPos pos, ItemVaultBlockEntity vault) {
            super(level, pos, blockTitle(level, pos), ITEM_VAULT_PORTS, POLL_STANDARD_TICKS);
            this.vault = vault;
        }

        @Override
        @Nullable
        protected WireValue readOutput(String portId) {
            return switch (portId) {
                case "FillRatio" -> WireValue.ofNumber(sampleItem().fillRatio());
                case "TotalItems" -> WireValue.ofNumber(sampleItem().totalItems());
                default -> null;
            };
        }

        private ItemMetrics sampleItem() {
            long tick = level.getGameTime();
            if (tick == cachedTick) {
                return cachedItem;
            }
            ItemVaultBlockEntity ctrl = vault.getControllerBE();
            BlockPos queryPos = ctrl != null ? ctrl.getBlockPos() : vault.getBlockPos();
            IItemHandler handler = UniversalCapabilityWireNode.resolveBestCapability(
                    level, queryPos, Capabilities.ItemHandler.BLOCK, null);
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
                        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                        int cap = ForeignAdapterMath.effectiveSlotCapacity(
                                stack.getMaxStackSize(),
                                handler.getSlotLimit(i)
                        );
                        samples.add(new SlotSample(id, stack.getCount(), cap));
                    }
                }
                cachedItem = ForeignAdapterMath.computeItemMetrics(samples);
            }
            cachedTick = tick;
            return cachedItem;
        }
    }

    private static void registerSchematicannon(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.SCHEMATICANNON.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            SCHEMATICANNON_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> readSchematicannonPort(be, portId)
                    );
                }
        );
    }

    private static WireValue readSchematicannonPort(
            com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity be,
            String portId
    ) {
        if (be.isRemoved()) {
            return null;
        }
        return switch (portId) {
            case "Status" -> WireValue.ofString(
                    com.exotria.createbrasswire.core.logistics.CreateBridgeLogic.formatSchematicannonStatus(
                            be.state != null ? be.state.name() : "STOPPED"
                    )
            );
            case "StatusDetail" -> WireValue.ofString(be.statusMsg == null ? "" : be.statusMsg);
            case "Progress" -> WireValue.ofNumber(
                    com.exotria.createbrasswire.core.logistics.CreateBridgeLogic.clampProgress(be.schematicProgress)
            );
            case "MissingItem" -> {
                if (be.missingItem == null || be.missingItem.isEmpty()) {
                    yield WireValue.EMPTY_STRING;
                }
                yield WireValue.ofString(BuiltInRegistries.ITEM.getKey(be.missingItem.getItem()).toString());
            }
            case "FuelLevel" -> WireValue.ofNumber(be.remainingFuel);
            case "BlocksPlaced" -> WireValue.ofNumber(be.blocksPlaced);
            case "BlocksToPlace" -> WireValue.ofNumber(be.blocksToPlace);
            case "Running" -> WireValue.ofBoolean(
                    be.state == com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity.State.RUNNING
            );
            default -> null;
        };
    }

    private static <T extends com.simibubi.create.content.logistics.packager.PackagerBlockEntity> void registerPackager(
            RegisterCapabilitiesEvent event,
            BlockEntityType<T> type
    ) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                type,
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            PACKAGER_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> readPackagerPort(be, portId)
                    );
                }
        );
    }

    private static WireValue readPackagerPort(
            com.simibubi.create.content.logistics.packager.PackagerBlockEntity be,
            String portId
    ) {
        if (be.isRemoved()) {
            return null;
        }
        return switch (portId) {
            case "Address" -> WireValue.ofString(be.signBasedAddress == null ? "" : be.signBasedAddress);
            case "Busy" -> WireValue.ofBoolean(
                    be.animationTicks > 0 || (be.heldBox != null && !be.heldBox.isEmpty())
            );
            case "QueuedPackages" -> WireValue.ofNumber(
                    be.queuedExitingPackages == null ? 0 : be.queuedExitingPackages.size()
            );
            case "TotalStock" -> {
                InventorySummary summary = be.getAvailableItems();
                yield WireValue.ofNumber(summary == null ? 0 : summary.getTotalCount());
            }
            default -> null;
        };
    }

    private static void registerMillstone(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.MILLSTONE.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            ORE_PROCESSOR_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> switch (portId) {
                                case "OreFreq" -> WireValue.ofNumber(firstResonantFreq(be.inputInv));
                                case "RPM" -> WireValue.ofNumber(Math.abs(be.getSpeed()));
                                case "Busy" -> WireValue.ofBoolean(be.timer > 0);
                                default -> null;
                            }
                    );
                }
        );
    }

    private static void registerCrushingWheelController(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.CRUSHING_WHEEL_CONTROLLER.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            ORE_PROCESSOR_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> switch (portId) {
                                case "OreFreq" -> WireValue.ofNumber(firstResonantFreq(be.inventory));
                                case "RPM" -> WireValue.ofNumber(Math.abs(be.crushingspeed) * 50.0);
                                case "Busy" -> WireValue.ofBoolean(be.isOccupied());
                                default -> null;
                            }
                    );
                }
        );
    }

    private static double firstResonantFreq(@Nullable IItemHandler inv) {
        if (inv == null) {
            return 0.0;
        }
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof com.exotria.createbrasswire.content.create.RawResonantOreItem) {
                return com.exotria.createbrasswire.content.create.RawResonantOreItem.getFrequency(stack);
            }
        }
        return 0.0;
    }

    private static void registerSmartObserver(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.SMART_OBSERVER.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            SMART_OBSERVER_PORTS,
                            AbstractReadOnlyForeignNode.POLL_FAST_TICKS,
                            portId -> switch (portId) {
                                case "Powered" -> {
                                    BlockState s = level.getBlockState(be.getBlockPos());
                                    boolean powered = (s.hasProperty(SmartObserverBlock.POWERED)
                                            && s.getValue(SmartObserverBlock.POWERED))
                                            || be.turnOffTicks > 0;
                                    yield WireValue.ofBoolean(powered);
                                }
                                case "Filter" -> {
                                    FilteringBehaviour filtering = be.getBehaviour(FilteringBehaviour.TYPE);
                                    ItemStack stack = filtering != null ? filtering.getFilter() : ItemStack.EMPTY;
                                    if (stack == null || stack.isEmpty()) {
                                        yield WireValue.EMPTY_ITEM_FILTER;
                                    }
                                    String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                                    yield WireValue.ofItemFilter(MatchSpec.ofItem(itemId, Math.max(1, stack.getCount())));
                                }
                                default -> null;
                            }
                    );
                }
        );
    }

    private static void registerThresholdSwitch(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                BrasswireCapabilities.WIRE_NODE,
                AllBlockEntityTypes.THRESHOLD_SWITCH.get(),
                (be, side) -> {
                    Level level = be.getLevel();
                    if (level == null || be.isRemoved()) {
                        return null;
                    }
                    return AbstractReadOnlyForeignNode.of(
                            level,
                            be.getBlockPos(),
                            blockTitle(level, be.getBlockPos()),
                            THRESHOLD_SWITCH_PORTS,
                            AbstractReadOnlyForeignNode.POLL_STANDARD_TICKS,
                            portId -> {
                                ThresholdSwitchMetrics m = ForeignAdapterMath.computeThresholdSwitchMetrics(
                                        be.isPowered(),
                                        be.getStockLevel(),
                                        be.getMinLevel(),
                                        be.getMaxLevel(),
                                        be.getLevelForDisplay()
                                );
                                return switch (portId) {
                                    case "Powered" -> WireValue.ofBoolean(m.powered());
                                    case "FillRatio" -> WireValue.ofNumber(m.fillRatio());
                                    case "CurrentLevel" -> WireValue.ofNumber(m.currentLevel());
                                    default -> null;
                                };
                            }
                    );
                }
        );
    }
}

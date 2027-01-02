package com.exotria.createbrasswire.compat.create.contraption;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.create.WireDisplaySourceBlock;
import com.exotria.createbrasswire.content.create.WireDisplayTargetBlock;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlock;
import com.exotria.createbrasswire.content.create.WireRedstoneLinkBlock;
import com.exotria.createbrasswire.content.fx.FxEmitterBlock;
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.gate.module.ButtonSlotModule;
import com.exotria.createbrasswire.content.gate.module.ChipModuleHost;
import com.exotria.createbrasswire.content.gate.module.ChipSlotModule;
import com.exotria.createbrasswire.content.gate.module.VehicleSensorSlotModule;
import com.exotria.createbrasswire.content.io.ConstantValueBlock;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlock;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.content.io.WireButtonBlock;
import com.exotria.createbrasswire.content.io.WireIndicatorBlock;
import com.exotria.createbrasswire.content.io.WireRgbLampBlock;
import com.exotria.createbrasswire.content.io.WireRgbLampBlockEntity;
import com.exotria.createbrasswire.content.sable.SableVehicleSensorBlock;
import com.exotria.createbrasswire.content.screen.WireScreenBlock;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
import com.exotria.createbrasswire.core.display.DisplayTextFormatter;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Lightweight in-memory {@link WireNode} representing one occupied chip slot ({@code 0..8}) of a
 * Brasswire block running on a moving Create contraption.
 *
 * <p>All 3x3 board chips ({@code GATE}, {@code CONSTANT}, {@code BUTTON}, {@code INDICATOR},
 * {@code REDSTONE_BRIDGE}, {@code FX_EMITTER}, and {@code SABLE_VEHICLE_SENSOR}) execute directly
 * through the shared {@link ChipSlotModule} SPI so stationary panels and moving contraptions stay
 * in 100% parity without duplicate NBT/evaluation logic.
 */
public final class ContraptionWireNode implements WireNode {

    public enum NodeKind {
        GATE,
        CONSTANT,
        BUTTON,
        INDICATOR,
        REDSTONE_BRIDGE,
        FX_EMITTER,
        DISPLAY_SOURCE,
        DISPLAY_TARGET,
        REDSTONE_LINK,
        LOGISTICS_BRIDGE,
        VEHICLE_SENSOR,
        BLACK_BOX_LOGGER,
        ANALOG_CONTROL,
        TERMINAL_POST,
        KEYPAD,
        MINI_DIGITS,
        MICRO_DIAL,
        MICRO_BARGRAPH,
        MICRO_SCOPE,
        ANNUNCIATOR_LAMP,
        ANNUNCIATOR_CHIME,
        POD_CONTROLLER,
        PACKAGER_ROUTER,
        SCHEMATICANNON_CONTROLLER,
        MANIFEST_CHIP,
        BLOCK_READER,
        CAM_SEQUENCER,
        CURVE_LUT,
        FILTER_COUPLER,
        SPLINE_TRACK,
        CHRONOMETER,
        WEATHER_SENSOR,
        ACCELEROMETER,
        TARGET_INSPECT,
        RESONANCE_TAG,
        TAG_SENSOR,
        GPS_COMPASS,
        WIRELESS_TRANSCEIVER,
        BREACH_DETECTOR,
        ZONE_CENSUS,
        SUBLEVEL_PROXIMITY,
        ULTRASONIC_RANGEFINDER,
        APPLY_FORCE,
        APPLY_ANG_FORCE,
        KEEP_UPRIGHT,
        SABLE_DIRECTORY,
        MEMORY_BANK,
        BATCH_READER,
        ACTION_BROADCASTER,
        BRASS_IC,
        WIRE_SCREEN,
        WIRE_RGB_LAMP
    }

    private static final List<PortSpec> REDSTONE_PORTS = List.of(
            PortSpec.numberInput("OutStrength", 0.0),
            PortSpec.numberOutput("InStrength"),
            PortSpec.numberOutput("InActive")
    );
    private static final List<PortSpec> DISPLAY_SOURCE_PORTS = List.of(
            PortSpec.anyInput("In"),
            PortSpec.stringInput("Label")
    );
    private static final List<PortSpec> DISPLAY_TARGET_PORTS = List.of(
            PortSpec.stringOutput("Text"),
            PortSpec.numberOutput("Number"),
            PortSpec.numberOutput("Valid"),
            PortSpec.numberOutput("Updated")
    );
    private static final List<PortSpec> LOGISTICS_PORTS = List.of(
            PortSpec.numberInput("RequestCount", 0.0),
            PortSpec.stringInput("Address"),
            PortSpec.numberInput("Trigger", 0.0),
            PortSpec.numberOutput("Count"),
            PortSpec.numberOutput("NetworkReady"),
            PortSpec.numberOutput("ContributingLinks")
    );
    public static final List<PortSpec> VEHICLE_SENSOR_PORTS = List.of(
            PortSpec.numberOutput("InSubLevel"),
            PortSpec.vectorOutput("Position"),
            PortSpec.vectorOutput("Velocity"),
            PortSpec.numberOutput("Speed"),
            PortSpec.numberOutput("Pitch"),
            PortSpec.numberOutput("Yaw"),
            PortSpec.numberOutput("Roll"),
            PortSpec.numberOutput("Heading"),
            PortSpec.vectorOutput("AngVel"),
            PortSpec.vectorOutput("LocalVelocity"),
            PortSpec.targetOutput("SubLevel")
    );

    private final class ContraptionModuleHost implements ChipModuleHost {
        @Override @Nullable public Level hostLevel() { return hostLevelRef; }
        @Override public BlockPos hostPos() { return localBlockPos; }
        @Override @Nullable public BlockState hostBlockState() { return actorState; }
        @Override public int occupiedSlotCount() { return 1; }
        @Override public boolean isContraptionHost() { return true; }
        @Override public String getSlotLabel(int slotIndex) { return label; }
        @Override public void setSlotLabelInternal(int slotIndex, String sanitizedLabel) { label = sanitizedLabel; }
        @Override public boolean setSlotOutput(int slotIndex, String portId, WireValue newValue) { return setOutput(portId, newValue); }
        @Override public WireValue getSlotOutput(int slotIndex, String portId) { return ContraptionWireNode.this.getOutputValue(portId); }
        @Override public Map<String, WireValue> getSlotConstantOverrides(int slotIndex) { return Collections.unmodifiableMap(constants); }

        @Override
        public void replaceConstantsAndPrunePorts(
                int slotIndex,
                @Nullable Map<String, WireValue> newConstants,
                List<PortSpec> validPorts,
                boolean clearOutputsAndPruneConnections
        ) {
            if (clearOutputsAndPruneConnections) {
                outputs.clear();
                connections.keySet().removeIf(portId -> findInputIn(validPorts, portId) == null);
                cachedInputs.keySet().removeIf(portId -> findInputIn(validPorts, portId) == null);
            }
            constants.clear();
            if (newConstants != null) {
                constants.putAll(newConstants);
            }
        }

        @Override public void markPersistenceDirty() { dirtyNbt = true; }
        @Override public void syncVisualsThrottled() { dirtyNbt = true; }
        @Override public void syncClientsImmediate() { dirtyNbt = true; }
        @Override public void registerAndScheduleSlot(int slotIndex) { dirtyNbt = true; }
        @Override public void notifySlotOutputsChanged(int slotIndex) { dirtyNbt = true; outputNotifyPending = true; }
        @Override public void requestHostActiveTick() {}
        @Override public void refreshHostPollSchedule() {}
        @Override public void notifyHostRedstoneNeighbors(boolean allSides) {}
        @Override public boolean hasSlotInputConnection(int slotIndex, String portId) { return connections.containsKey(portId); }
        @Override public int maxDelayTicks() { return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200; }
        @Override public int maxStringLength() { return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024; }
        @Override public int redstoneMinTransitionTicks() { return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.redstoneMinTransitionTicks.get() : 2; }
        @Override public boolean allowAllParticlesInSurvival() { return BrasswireConfig.SERVER_SPEC.isLoaded() && BrasswireConfig.SERVER.fxAllowAllParticlesInSurvival.get(); }
    }

    private final NodeAddr addr;
    private final NodeKind kind;
    private final boolean multiSlotBacked;
    private final BlockPos localBlockPos;
    @Nullable
    private final BlockState actorState;
    @Nullable
    private final ChipSlotModule slotModule;
    private final ContraptionModuleHost moduleHost = new ContraptionModuleHost();

    @Nullable
    private Level hostLevelRef;
    private String label = "";
    private boolean outputNotifyPending = false;

    private final Map<String, WireConnection> connections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constants = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    // Display source state (Create block-specific)
    private String displayPrefix = "";
    private int displayDecimals = 2;
    private DisplayTextFormatter.TemplateMode displayTemplate = DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE;
    private String displayFormatted = "0.00";
    private boolean displayActive = false;

    // Wireless Redstone Link state (Create block-specific)
    private boolean linkReceiving = true;
    private ItemStack linkFreqFirst = ItemStack.EMPTY;
    private ItemStack linkFreqSecond = ItemStack.EMPTY;
    private AnalogScaler inputScaler = AnalogScaler.DEFAULT_RAW_EXACT;
    private AnalogScaler outputScaler = AnalogScaler.DEFAULT_RAW;
    private int linkReceivedStrength = 0;
    private int linkTransmittedStrength = 0;
    private int linkPendingTransmit = 0;
    private boolean linkHasPendingTransmit = false;
    private final TransitionRateLimiter linkRateLimiter = new TransitionRateLimiter();
    private ContraptionLinkEndpoint linkEndpoint;

    // Wire screen state (full-panel block)
    private WireScreenLayout.ScreenConfig screenConfig = WireScreenLayout.ScreenConfig.DEFAULT;
    private WireScreenLayout.ScreenSnapshot screenSnapshot = WireScreenLayout.ScreenSnapshot.EMPTY;

    // Wire RGB lamp state (full-block hardware)
    private boolean lampLit = false;
    private int lampTintRgb = WireRgbLampBlockEntity.DEFAULT_LAMP_RGB;
    private int lampTargetLight = 0;

    private boolean dirtyNbt = false;

    private ContraptionWireNode(
            NodeAddr addr,
            NodeKind kind,
            boolean multiSlotBacked,
            BlockPos localBlockPos,
            @Nullable BlockState actorState,
            @Nullable ChipSlotModule slotModule
    ) {
        this.addr = addr;
        this.kind = kind;
        this.multiSlotBacked = multiSlotBacked;
        this.localBlockPos = localBlockPos.immutable();
        this.actorState = actorState;
        this.slotModule = slotModule;
    }

    public NodeAddr addr() {
        return addr;
    }

    public NodeKind kind() {
        return kind;
    }

    public boolean isMultiSlotBacked() {
        return multiSlotBacked;
    }

    public boolean isDirtyNbt() {
        return dirtyNbt;
    }

    public void clearDirtyNbt() {
        dirtyNbt = false;
    }

    public void setHostLevel(@Nullable Level level) {
        this.hostLevelRef = level;
    }

    public boolean isButtonToggle() {
        return slotModule instanceof ButtonSlotModule bm && bm.isToggle();
    }

    public boolean isButtonActive() {
        return slotModule instanceof ButtonSlotModule bm && bm.isActive();
    }

    /**
     * Parses all occupied slots of a Brasswire actor from its {@link BlockState} and saved BE NBT.
     */
    public static List<ContraptionWireNode> fromActorNbt(
            BlockPos localPos,
            BlockState state,
            CompoundTag nbt,
            HolderLookup.Provider registries
    ) {
        if (state == null || nbt == null) {
            return List.of();
        }
        Block block = state.getBlock();
        List<ContraptionWireNode> result = new ArrayList<>();

        // Unified 3x3 WireGateBlock hosting any mix of polymorphic ChipSlotModules
        if (block instanceof WireGateBlock) {
            if (nbt.contains("Slots", Tag.TAG_LIST)) {
                ListTag list = nbt.getList("Slots", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag st = list.getCompound(i);
                    int slot = ChipGridGeometry.clampSlot(st.getInt("Slot"));
                    ChipSlotKind ck = ChipSlotKind.byName(st.getString("Kind"));
                    if (ck == ChipSlotKind.LABEL_PLATE) {
                        continue;
                    }
                    ChipSlotModule mod = ChipSlotModule.create(ck);
                    ContraptionWireNode node = new ContraptionWireNode(
                            NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), slot),
                            nodeKindForSlotKind(ck),
                            true,
                            localPos,
                            state,
                            mod
                    );
                    node.loadCommonSlotTag(st);
                    mod.loadModuleNbt(node.moduleHost, slot, st);
                    result.add(node);
                }
            }
            return result;
        }

        // Legacy single-slot blocks backed by shared ChipSlotModules
        if (block instanceof ConstantValueBlock) {
            ChipSlotModule mod = ChipSlotModule.create(ChipSlotKind.CONSTANT);
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.CONSTANT,
                    false,
                    localPos,
                    state,
                    mod
            );
            node.loadCommonSlotTag(nbt);
            CompoundTag normalized = new CompoundTag();
            if (nbt.contains("Slots", Tag.TAG_COMPOUND)) {
                normalized.put("ConstSlots", nbt.getCompound("Slots").copy());
            } else if (nbt.contains("ConstSlots", Tag.TAG_COMPOUND)) {
                normalized.put("ConstSlots", nbt.getCompound("ConstSlots").copy());
            }
            mod.loadModuleNbt(node.moduleHost, 0, normalized);
            result.add(node);
            return result;
        }
        if (block instanceof WireButtonBlock) {
            ChipSlotModule mod = ChipSlotModule.create(ChipSlotKind.BUTTON);
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.BUTTON,
                    false,
                    localPos,
                    state,
                    mod
            );
            node.loadCommonSlotTag(nbt);
            mod.loadModuleNbt(node.moduleHost, 0, nbt);
            result.add(node);
            return result;
        }
        if (block instanceof WireIndicatorBlock) {
            ChipSlotModule mod = ChipSlotModule.create(ChipSlotKind.INDICATOR);
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.INDICATOR,
                    false,
                    localPos,
                    state,
                    mod
            );
            node.loadCommonSlotTag(nbt);
            mod.loadModuleNbt(node.moduleHost, 0, nbt);
            result.add(node);
            return result;
        }

        // Full-block Wire Screen
        if (block instanceof WireScreenBlock) {
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.WIRE_SCREEN,
                    false,
                    localPos,
                    state,
                    null
            );
            node.loadCommonSlotTag(nbt);
            WireScreenBlockEntity.migrateLegacyPortMaps(node.connections, node.cachedInputs, node.constants);
            node.screenConfig = WireScreenBlockEntity.readConfigTag(nbt, nbt.getString("Label"));
            node.screenSnapshot = WireScreenBlockEntity.readSnapshotTag(nbt, node.screenConfig.theme().primaryRgb());
            result.add(node);
            return result;
        }

        // Full-block Wire RGB Lamp
        if (block instanceof WireRgbLampBlock) {
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.WIRE_RGB_LAMP,
                    false,
                    localPos,
                    state,
                    null
            );
            node.loadCommonSlotTag(nbt);
            node.lampLit = nbt.getBoolean("Lit");
            node.lampTintRgb = nbt.contains("TintRgb") ? (nbt.getInt("TintRgb") & 0xFFFFFF) : WireRgbLampBlockEntity.DEFAULT_LAMP_RGB;
            node.lampTargetLight = Math.max(0, Math.min(15, nbt.getInt("TargetLight")));
            result.add(node);
            return result;
        }

        // Legacy multi-slot bridge, FX, & sensor blocks
        ChipSlotKind legacyModuleKind = classifyLegacyMultiSlotModule(block);
        if (legacyModuleKind != null && nbt.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = nbt.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int slot = ChipGridGeometry.clampSlot(st.getInt("Slot"));
                ChipSlotModule mod = ChipSlotModule.create(legacyModuleKind);
                ContraptionWireNode node = new ContraptionWireNode(
                        NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), slot),
                        nodeKindForSlotKind(legacyModuleKind),
                        true,
                        localPos,
                        state,
                        mod
                );
                node.loadCommonSlotTag(st);
                mod.loadModuleNbt(node.moduleHost, slot, st);
                result.add(node);
            }
            return result;
        }

        // Create-specific multi-slot bridge blocks
        NodeKind multiKind = classifyCreateMultiSlotBlock(block);
        if (multiKind != null && nbt.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = nbt.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int slot = ChipGridGeometry.clampSlot(st.getInt("Slot"));
                ContraptionWireNode node = new ContraptionWireNode(
                        NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), slot),
                        multiKind,
                        true,
                        localPos,
                        state,
                        null
                );
                node.loadCommonSlotTag(st);
                node.loadCreateBridgeSpecific(st, registries);
                result.add(node);
            }
        }
        return result;
    }

    private static NodeKind nodeKindForSlotKind(ChipSlotKind ck) {
        return switch (ck) {
            case CONSTANT -> NodeKind.CONSTANT;
            case BUTTON -> NodeKind.BUTTON;
            case INDICATOR -> NodeKind.INDICATOR;
            case REDSTONE_BRIDGE -> NodeKind.REDSTONE_BRIDGE;
            case FX_EMITTER -> NodeKind.FX_EMITTER;
            case SABLE_VEHICLE_SENSOR -> NodeKind.VEHICLE_SENSOR;
            case BLACK_BOX_LOGGER -> NodeKind.BLACK_BOX_LOGGER;
            case MICRO_SLIDER, MICRO_LEVER, MICRO_ROTARY -> NodeKind.ANALOG_CONTROL;
            case TERMINAL_POST -> NodeKind.TERMINAL_POST;
            case KEYPAD -> NodeKind.KEYPAD;
            case MINI_DIGITS -> NodeKind.MINI_DIGITS;
            case MICRO_DIAL -> NodeKind.MICRO_DIAL;
            case MICRO_BARGRAPH -> NodeKind.MICRO_BARGRAPH;
            case MICRO_SCOPE -> NodeKind.MICRO_SCOPE;
            case ANNUNCIATOR_LAMP -> NodeKind.ANNUNCIATOR_LAMP;
            case ANNUNCIATOR_CHIME -> NodeKind.ANNUNCIATOR_CHIME;
            case POD_CONTROLLER -> NodeKind.POD_CONTROLLER;
            case PACKAGER_ROUTER -> NodeKind.PACKAGER_ROUTER;
            case SCHEMATICANNON_CONTROLLER -> NodeKind.SCHEMATICANNON_CONTROLLER;
            case MANIFEST_CHIP -> NodeKind.MANIFEST_CHIP;
            case BLOCK_READER -> NodeKind.BLOCK_READER;
            case CAM_SEQUENCER -> NodeKind.CAM_SEQUENCER;
            case CURVE_LUT -> NodeKind.CURVE_LUT;
            case FILTER_COUPLER -> NodeKind.FILTER_COUPLER;
            case SPLINE_TRACK -> NodeKind.SPLINE_TRACK;
            case CHRONOMETER -> NodeKind.CHRONOMETER;
            case WEATHER_SENSOR -> NodeKind.WEATHER_SENSOR;
            case ACCELEROMETER -> NodeKind.ACCELEROMETER;
            case TARGET_INSPECT -> NodeKind.TARGET_INSPECT;
            case RESONANCE_TAG -> NodeKind.RESONANCE_TAG;
            case TAG_SENSOR -> NodeKind.TAG_SENSOR;
            case GPS_COMPASS -> NodeKind.GPS_COMPASS;
            case WIRELESS_TRANSCEIVER -> NodeKind.WIRELESS_TRANSCEIVER;
            case BREACH_DETECTOR -> NodeKind.BREACH_DETECTOR;
            case ZONE_CENSUS -> NodeKind.ZONE_CENSUS;
            case SUBLEVEL_PROXIMITY -> NodeKind.SUBLEVEL_PROXIMITY;
            case ULTRASONIC_RANGEFINDER -> NodeKind.ULTRASONIC_RANGEFINDER;
            case APPLY_FORCE -> NodeKind.APPLY_FORCE;
            case APPLY_ANG_FORCE -> NodeKind.APPLY_ANG_FORCE;
            case KEEP_UPRIGHT -> NodeKind.KEEP_UPRIGHT;
            case SABLE_DIRECTORY -> NodeKind.SABLE_DIRECTORY;
            case MEMORY_BANK -> NodeKind.MEMORY_BANK;
            case BATCH_READER -> NodeKind.BATCH_READER;
            case ACTION_BROADCASTER -> NodeKind.ACTION_BROADCASTER;
            case BRASS_IC -> NodeKind.BRASS_IC;
            default -> NodeKind.GATE;
        };
    }

    @Nullable
    private static ChipSlotKind classifyLegacyMultiSlotModule(Block block) {
        if (block instanceof RedstoneBridgeBlock) return ChipSlotKind.REDSTONE_BRIDGE;
        if (block instanceof FxEmitterBlock) return ChipSlotKind.FX_EMITTER;
        if (block instanceof SableVehicleSensorBlock) return ChipSlotKind.SABLE_VEHICLE_SENSOR;
        return null;
    }

    @Nullable
    private static NodeKind classifyCreateMultiSlotBlock(Block block) {
        if (block instanceof WireDisplaySourceBlock) return NodeKind.DISPLAY_SOURCE;
        if (block instanceof WireDisplayTargetBlock) return NodeKind.DISPLAY_TARGET;
        if (block instanceof WireRedstoneLinkBlock) return NodeKind.REDSTONE_LINK;
        if (block instanceof WireLogisticsBridgeBlock) return NodeKind.LOGISTICS_BRIDGE;
        return null;
    }

    private void loadCommonSlotTag(CompoundTag t) {
        label = t.getString("Label");
        AbstractWireBlockEntity.readConnectionsTag(t, "Connections", connections);
        AbstractWireBlockEntity.readValueMapTag(t, "CachedInputs", cachedInputs);
        AbstractWireBlockEntity.readValueMapTag(t, "Constants", constants);
        AbstractWireBlockEntity.readValueMapTag(t, "Outputs", outputs);
    }

    private void loadCreateBridgeSpecific(CompoundTag t, HolderLookup.Provider registries) {
        switch (kind) {
            case DISPLAY_SOURCE -> {
                displayPrefix = t.getString("Prefix");
                displayDecimals = t.contains("Decimals") ? Math.max(0, Math.min(4, t.getInt("Decimals"))) : 2;
                displayTemplate = DisplayTextFormatter.TemplateMode.byName(t.getString("Template"));
                displayFormatted = t.contains("Formatted") ? t.getString("Formatted") : "0.00";
                displayActive = t.getBoolean("Active");
            }
            case REDSTONE_LINK -> {
                linkReceiving = !t.contains("Receiving") || t.getBoolean("Receiving");
                if (registries != null) {
                    linkFreqFirst = t.contains("Freq1") ? ItemStack.parseOptional(registries, t.getCompound("Freq1")) : ItemStack.EMPTY;
                    linkFreqSecond = t.contains("Freq2") ? ItemStack.parseOptional(registries, t.getCompound("Freq2")) : ItemStack.EMPTY;
                }
                inputScaler = RedstoneBridgeBlockEntity.readScaler(t.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
                outputScaler = RedstoneBridgeBlockEntity.readScaler(t.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
                linkReceivedStrength = Math.max(0, Math.min(15, t.getInt("Received")));
                linkTransmittedStrength = Math.max(0, Math.min(15, t.getInt("Transmitted")));
                linkPendingTransmit = linkTransmittedStrength;
            }
            default -> {}
        }
    }

    /**
     * Writes live node state back into the owning NBT tag (either the slot CompoundTag in
     * {@code Slots} or the root actor tag for legacy single-slot blocks).
     */
    public void writeBackToTag(CompoundTag target) {
        if (target == null) {
            return;
        }
        if (!connections.isEmpty()) {
            target.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(connections));
        } else {
            target.remove("Connections");
        }
        if (!cachedInputs.isEmpty()) {
            target.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
        } else {
            target.remove("CachedInputs");
        }
        if (!outputs.isEmpty()) {
            target.put("Outputs", AbstractWireBlockEntity.writeValueMapTag(outputs));
        }
        if (slotModule != null) {
            // Preserve legacy ConstantValueBlock's root "Slots" compound without adding "ConstSlots"
            if (multiSlotBacked || kind != NodeKind.CONSTANT) {
                slotModule.saveModuleNbt(target, false);
            }
        } else {
            switch (kind) {
                case DISPLAY_SOURCE -> {
                    target.putString("Formatted", displayFormatted);
                    target.putBoolean("Active", displayActive);
                }
                case REDSTONE_LINK -> {
                    target.putInt("Received", linkReceivedStrength);
                    target.putInt("Transmitted", linkTransmittedStrength);
                }
                case WIRE_SCREEN -> WireScreenBlockEntity.writeSnapshotTag(target, screenSnapshot);
                case WIRE_RGB_LAMP -> {
                    target.putBoolean("Lit", lampLit);
                    target.putInt("TintRgb", lampTintRgb);
                    target.putInt("TargetLight", lampTargetLight);
                }
                default -> {}
            }
        }
        dirtyNbt = false;
    }

    // ---- Moving contraption live hooks ----

    public boolean tickButtonTimer() {
        if (slotModule instanceof ButtonSlotModule bm) {
            outputNotifyPending = false;
            bm.onActiveTick(moduleHost, addr.slot());
            boolean notify = outputNotifyPending;
            outputNotifyPending = false;
            return notify;
        }
        return false;
    }

    public boolean pressButton() {
        if (slotModule instanceof ButtonSlotModule bm) {
            outputNotifyPending = false;
            bm.press(moduleHost, addr.slot());
            boolean notify = outputNotifyPending;
            outputNotifyPending = false;
            return notify;
        }
        return false;
    }

    public boolean toggleButtonMode() {
        if (slotModule instanceof ButtonSlotModule bm) {
            return bm.toggleMode(moduleHost, addr.slot());
        }
        return false;
    }

    /**
     * Updates live telemetry outputs for a {@link NodeKind#VEHICLE_SENSOR} mounted on a moving contraption.
     */
    public boolean updateContraptionTelemetry(
            Vec3d globalPos,
            Vec3d velocityBlocksPerTick,
            OrientationMath.EulerAngles orientation,
            Vec3d angularVelDegPerSec
    ) {
        if (slotModule instanceof VehicleSensorSlotModule vm) {
            outputNotifyPending = false;
            boolean changed = vm.applyTelemetry(
                    moduleHost, addr.slot(), true, globalPos, velocityBlocksPerTick, orientation, angularVelDegPerSec);
            outputNotifyPending = false;
            return changed;
        }
        return false;
    }

    // ---- Moving Create Redstone Link network binding ----

    public void attachRedstoneLink(Level level, BlockPos initialWorldPos, Runnable onReceiveChanged) {
        if (kind != NodeKind.REDSTONE_LINK || level == null || level.isClientSide) {
            return;
        }
        if (linkEndpoint == null) {
            linkEndpoint = new ContraptionLinkEndpoint(level, initialWorldPos, onReceiveChanged);
            Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, linkEndpoint);
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, linkEndpoint);
        }
    }

    public void updateRedstoneLinkLocation(Level level, Vec3 worldPos) {
        if (linkEndpoint == null || level == null || level.isClientSide) {
            return;
        }
        if (worldPos != null) {
            Vec3 global = SableHelper.projectToGlobal(level, worldPos);
            linkEndpoint.location = BlockPos.containing(global);
        }
        if (linkHasPendingTransmit && !linkReceiving) {
            commitLinkTransmit(level, linkPendingTransmit);
        }
    }

    public void detachRedstoneLink(Level level) {
        if (linkEndpoint != null) {
            linkEndpoint.alive = false;
            if (level != null && !level.isClientSide) {
                Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, linkEndpoint);
            }
            linkEndpoint = null;
        }
    }

    private void commitLinkTransmit(Level level, int target) {
        if (level == null || level.isClientSide || linkEndpoint == null) {
            return;
        }
        int clamped = Math.max(0, Math.min(15, target));
        if (clamped == linkTransmittedStrength) {
            linkHasPendingTransmit = false;
            return;
        }
        int minTicks = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.redstoneMinTransitionTicks.get() : 2;
        long now = level.getGameTime();
        if (!linkRateLimiter.canTransition(now, minTicks)) {
            linkPendingTransmit = clamped;
            linkHasPendingTransmit = true;
            return;
        }
        linkTransmittedStrength = clamped;
        linkPendingTransmit = clamped;
        linkHasPendingTransmit = false;
        linkRateLimiter.recordTransition(now);
        dirtyNbt = true;
        Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, linkEndpoint);
    }

    private final class ContraptionLinkEndpoint implements IRedstoneLinkable {
        private final Level level;
        private final Runnable onReceiveChanged;
        private BlockPos location;
        private boolean alive = true;

        ContraptionLinkEndpoint(Level level, BlockPos initialLocation, Runnable onReceiveChanged) {
            this.level = level;
            this.location = initialLocation;
            this.onReceiveChanged = onReceiveChanged;
        }

        @Override
        public int getTransmittedStrength() {
            return !linkReceiving ? linkTransmittedStrength : 0;
        }

        @Override
        public void setReceivedStrength(int power) {
            if (!linkReceiving || !alive || level.isClientSide) {
                return;
            }
            int clamped = Math.max(0, Math.min(15, power));
            linkReceivedStrength = clamped;
            double scaled = inputScaler.toWireNumber(clamped);
            boolean c1 = setOutput("InStrength", WireValue.ofNumber(scaled));
            boolean c2 = setOutput("InActive", WireValue.ofBoolean(clamped > 0));
            if (c1 || c2) {
                dirtyNbt = true;
                if (onReceiveChanged != null) {
                    onReceiveChanged.run();
                }
            }
        }

        @Override public boolean isListening() { return alive && linkReceiving; }
        @Override public boolean isAlive() { return alive; }

        @Override
        public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
            return Couple.create(
                    RedstoneLinkNetworkHandler.Frequency.of(linkFreqFirst),
                    RedstoneLinkNetworkHandler.Frequency.of(linkFreqSecond)
            );
        }

        @Override public BlockPos getLocation() { return location; }
    }

    // ---- WireNode implementation ----

    @Override
    public List<PortSpec> getPorts() {
        if (slotModule != null) {
            return slotModule.getPorts();
        }
        return switch (kind) {
            case REDSTONE_LINK -> REDSTONE_PORTS;
            case DISPLAY_SOURCE -> DISPLAY_SOURCE_PORTS;
            case DISPLAY_TARGET -> DISPLAY_TARGET_PORTS;
            case LOGISTICS_BRIDGE -> LOGISTICS_PORTS;
            case WIRE_SCREEN -> WireScreenLayout.buildPorts(screenConfig, connections.keySet(), constants.keySet());
            case WIRE_RGB_LAMP -> WireRgbLampBlockEntity.PORTS;
            default -> List.of();
        };
    }

    @Override
    public WireValue getOutputValue(String portId) {
        WireValue v = outputs.get(portId);
        if (v != null) {
            return v;
        }
        PortSpec spec = findPort(portId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(connections);
    }

    public void removeConnectionInternal(String inputPortId) {
        if (connections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            dirtyNbt = true;
        }
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return cachedInputs.get(inputPortId);
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) {
            cachedInputs.remove(inputPortId);
        } else {
            cachedInputs.put(inputPortId, value);
        }
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return constants.get(inputPortId);
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        if (slotModule != null) {
            boolean changed = slotModule.evaluate(moduleHost, addr.slot(), context);
            if (changed) {
                dirtyNbt = true;
            }
            return changed;
        }
        return switch (kind) {
            case DISPLAY_SOURCE -> {
                WireValue inVal = context.getInput("In");
                String dynLabel = context.getInput("Label").asString();
                String next = DisplayTextFormatter.format(inVal, dynLabel, displayPrefix, displayDecimals, displayTemplate);
                boolean nextActive = context.isConnected("In") && inVal.asBoolean();
                if (!Objects.equals(displayFormatted, next) || displayActive != nextActive) {
                    displayFormatted = next;
                    displayActive = nextActive;
                    dirtyNbt = true;
                }
                yield false;
            }
            case REDSTONE_LINK -> {
                if (!linkReceiving && linkEndpoint != null) {
                    double desired = context.getInput("OutStrength").asNumber();
                    int nextStrength = outputScaler.toRedstoneStrength(desired, linkTransmittedStrength);
                    commitLinkTransmit(linkEndpoint.level, nextStrength);
                }
                double scaledIn = inputScaler.toWireNumber(linkReceiving ? linkReceivedStrength : 0);
                boolean c1 = setOutput("InStrength", WireValue.ofNumber(scaledIn));
                boolean c2 = setOutput("InActive", WireValue.ofBoolean(linkReceiving && linkReceivedStrength > 0));
                if (c1 || c2) dirtyNbt = true;
                yield c1 || c2;
            }
            case WIRE_SCREEN -> {
                WireValue[] vals = new WireValue[WireScreenLayout.MAX_INPUT_CHANNELS];
                boolean[] active = new boolean[WireScreenLayout.MAX_INPUT_CHANNELS];
                for (int ch = 1; ch <= WireScreenLayout.MAX_INPUT_CHANNELS; ch++) {
                    String pid = WireScreenLayout.inputPortId(ch);
                    vals[ch - 1] = context.getInput(pid);
                    active[ch - 1] = context.isConnected(pid);
                }
                WireScreenLayout.ScreenSnapshot next = WireScreenLayout.compute(
                        screenConfig,
                        vals,
                        active,
                        null,
                        "",
                        false,
                        context.hasAnyUnloadedInput(),
                        context.getInput("Text"),
                        context.isConnected("Text"),
                        context.isConnected("Color"),
                        context.getInput("Color"),
                        context.isConnected("TargetMin"),
                        context.getInput("TargetMin"),
                        context.isConnected("TargetMax"),
                        context.getInput("TargetMax"),
                        context.isConnected("SignalClarity"),
                        context.getInput("SignalClarity")
                );
                boolean alarm = next.resolvedMode() == WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID
                        && next.annunciator().anyAlarm();
                boolean alarmChanged = setOutput("AnyAlarm", WireValue.ofNumber(alarm ? 1.0 : 0.0));
                if (!next.visuallyEquals(screenSnapshot) || alarmChanged) {
                    screenSnapshot = next;
                    dirtyNbt = true;
                }
                yield alarmChanged;
            }
            case WIRE_RGB_LAMP -> {
                boolean activeConn = context.isConnected("Active");
                boolean lightConn = context.isConnected("Light");
                boolean activeVal = activeConn && context.getInput("Active").asBoolean();
                double rawLight = lightConn ? context.getInput("Light").asNumber() : 15.0;
                int nextLight = WireRgbLampBlockEntity.resolveTargetLightLevel(activeConn, activeVal, lightConn, rawLight);
                boolean nextLit = nextLight > 0 || (activeConn && activeVal);
                int nextColor = context.isConnected("Color")
                        ? WireColor.decodeRgb(context.getInput("Color"), WireRgbLampBlockEntity.DEFAULT_LAMP_RGB)
                        : WireRgbLampBlockEntity.DEFAULT_LAMP_RGB;
                if (lampLit != nextLit || lampTintRgb != nextColor || lampTargetLight != nextLight) {
                    lampLit = nextLit;
                    lampTintRgb = nextColor;
                    lampTargetLight = nextLight;
                    dirtyNbt = true;
                }
                yield false;
            }
            default -> false;
        };
    }

    private boolean setOutput(String portId, WireValue newValue) {
        WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
        WireValue prev = outputs.put(portId, sanitized);
        return !Objects.equals(prev, sanitized);
    }

    private static PortSpec findInputIn(List<PortSpec> ports, String id) {
        for (PortSpec p : ports) {
            if (p.direction() == PortDirection.INPUT && p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }
}

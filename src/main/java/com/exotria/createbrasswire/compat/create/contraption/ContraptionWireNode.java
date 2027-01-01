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
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.io.ConstantValueBlock;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlock;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.content.io.WireButtonBlock;
import com.exotria.createbrasswire.content.io.WireIndicatorBlock;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
import com.exotria.createbrasswire.core.display.DisplayTextFormatter;
import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.GateStateCodec;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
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
 * <p>Backed by the actor's {@code MovementContext.blockEntityData} NBT so live gate states,
 * button states, indicator values, analog outputs, wireless Redstone Links, and Vehicle Sensor
 * telemetry evaluate smoothly while moving and serialize back cleanly upon disassembly.
 */
public final class ContraptionWireNode implements WireNode {

    public enum NodeKind {
        GATE,
        CONSTANT,
        BUTTON,
        INDICATOR,
        REDSTONE_BRIDGE,
        DISPLAY_SOURCE,
        DISPLAY_TARGET,
        REDSTONE_LINK,
        LOGISTICS_BRIDGE,
        VEHICLE_SENSOR,
        WIRE_SCREEN
    }

    private static final List<PortSpec> BUTTON_PORTS = List.of(PortSpec.numberOutput("Out"));
    private static final List<PortSpec> INDICATOR_PORTS = List.of(
            PortSpec.anyInput("Value"),
            PortSpec.input("Color", com.exotria.createbrasswire.core.value.PortType.ANY,
                    WireValue.ofNumber(com.exotria.createbrasswire.core.value.WireColor.DEFAULT_INDICATOR_RGB))
    );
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
            PortSpec.vectorOutput("AngVel")
    );

    private final NodeAddr addr;
    private final NodeKind kind;
    private final boolean multiSlotBacked;

    private final Map<String, WireConnection> connections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constants = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    // Gate state
    private String gateId = GateRegistry.DEFAULT_GATE_ID;
    private final GateState gateState = new GateState();

    // Constant state
    private final WireValue[] constSlots = new WireValue[]{
            WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO
    };

    // Button state
    private boolean buttonToggle = false;
    private boolean buttonActive = false;
    private int buttonPulseDuration = 10;
    private int buttonRemainingTicks = 0;
    private double buttonOnValue = 1.0;
    private double buttonOffValue = 0.0;

    // Indicator state
    private WireValue indicatorValue = WireValue.ZERO;
    private int indicatorTint = 0x4ADE80;

    // Redstone bridge / link state
    private AnalogScaler inputScaler = AnalogScaler.DEFAULT_RAW_EXACT;
    private AnalogScaler outputScaler = AnalogScaler.DEFAULT_RAW;
    private int redstoneLastIn = 0;
    private int redstoneEmitted = 0;

    // Display source state
    private String displayPrefix = "";
    private int displayDecimals = 2;
    private DisplayTextFormatter.TemplateMode displayTemplate = DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE;
    private String displayFormatted = "0.00";
    private boolean displayActive = false;

    // Wireless Redstone Link state
    private boolean linkReceiving = true;
    private ItemStack linkFreqFirst = ItemStack.EMPTY;
    private ItemStack linkFreqSecond = ItemStack.EMPTY;
    private int linkReceivedStrength = 0;
    private int linkTransmittedStrength = 0;
    private int linkPendingTransmit = 0;
    private boolean linkHasPendingTransmit = false;
    private final TransitionRateLimiter linkRateLimiter = new TransitionRateLimiter();
    private ContraptionLinkEndpoint linkEndpoint;

    // Vehicle sensor state
    private boolean sensorBlocksPerSecond = true;

    // Wire screen state
    private com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenMode screenMode =
            com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenMode.SINGLE_VALUE;
    private com.exotria.createbrasswire.core.screen.WireScreenLayout.PhosphorTheme screenTheme =
            com.exotria.createbrasswire.core.screen.WireScreenLayout.PhosphorTheme.WHITE;
    private String screenTitle = "";
    private String screenLabelA = "A";
    private String screenLabelB = "B";
    private String screenLabelC = "C";
    private String screenLabelD = "D";
    private int screenDecimals = 2;
    private double screenBarMin = 0.0;
    private double screenBarMax = 100.0;
    private com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenSnapshot screenSnapshot =
            com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenSnapshot.EMPTY;

    private boolean dirtyNbt = false;

    private ContraptionWireNode(NodeAddr addr, NodeKind kind, boolean multiSlotBacked) {
        this.addr = addr;
        this.kind = kind;
        this.multiSlotBacked = multiSlotBacked;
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

    public boolean isButtonToggle() {
        return buttonToggle;
    }

    public boolean isButtonActive() {
        return buttonActive;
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
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;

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
                    NodeKind nk = switch (ck) {
                        case CONSTANT -> NodeKind.CONSTANT;
                        case BUTTON -> NodeKind.BUTTON;
                        case INDICATOR -> NodeKind.INDICATOR;
                        case REDSTONE_BRIDGE -> NodeKind.REDSTONE_BRIDGE;
                        default -> NodeKind.GATE;
                    };
                    ContraptionWireNode node = new ContraptionWireNode(
                            NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), slot),
                            nk,
                            true
                    );
                    node.loadCommonSlotTag(st);
                    if (nk == NodeKind.REDSTONE_BRIDGE) {
                        node.loadMultiSlotSpecific(st, registries);
                    } else {
                        node.loadGateBoardTag(st, maxDelay);
                    }
                    result.add(node);
                }
            }
            return result;
        }

        // Legacy single-slot blocks
        if (block instanceof ConstantValueBlock) {
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.CONSTANT,
                    false
            );
            node.loadCommonSlotTag(nbt);
            node.loadLegacyConstant(nbt);
            result.add(node);
            return result;
        }
        if (block instanceof WireButtonBlock) {
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.BUTTON,
                    false
            );
            node.loadCommonSlotTag(nbt);
            node.buttonToggle = nbt.getBoolean("Toggle");
            node.buttonActive = nbt.getBoolean("Active");
            node.buttonPulseDuration = nbt.contains("PulseDur") ? Math.max(1, nbt.getInt("PulseDur")) : 10;
            node.buttonRemainingTicks = Math.max(0, nbt.getInt("RemPulse"));
            node.setOutput("Out", WireValue.ofBoolean(node.buttonActive));
            result.add(node);
            return result;
        }
        if (block instanceof WireIndicatorBlock) {
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.INDICATOR,
                    false
            );
            node.loadCommonSlotTag(nbt);
            if (nbt.contains("Displayed", Tag.TAG_COMPOUND)) {
                node.indicatorValue = WireValueCodecs.fromTag(nbt.getCompound("Displayed"));
            }
            node.indicatorTint = nbt.contains("TintRgb") ? (nbt.getInt("TintRgb") & 0xFFFFFF) : 0x4ADE80;
            result.add(node);
            return result;
        }
        if (block instanceof com.exotria.createbrasswire.content.screen.WireScreenBlock) {
            ContraptionWireNode node = new ContraptionWireNode(
                    NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), 0),
                    NodeKind.WIRE_SCREEN,
                    false
            );
            node.loadCommonSlotTag(nbt);
            node.screenMode = com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenMode.byName(nbt.getString("ScreenMode"));
            node.screenTheme = com.exotria.createbrasswire.core.screen.WireScreenLayout.PhosphorTheme.byName(nbt.getString("Theme"));
            node.screenTitle = nbt.getString("Label");
            node.screenLabelA = nbt.contains("LabelA") ? nbt.getString("LabelA") : "A";
            node.screenLabelB = nbt.contains("LabelB") ? nbt.getString("LabelB") : "B";
            node.screenLabelC = nbt.contains("LabelC") ? nbt.getString("LabelC") : "C";
            node.screenLabelD = nbt.contains("LabelD") ? nbt.getString("LabelD") : "D";
            node.screenDecimals = nbt.contains("Decimals") ? Math.max(0, Math.min(4, nbt.getInt("Decimals"))) : 2;
            node.screenBarMin = nbt.contains("BarMin") ? nbt.getDouble("BarMin") : 0.0;
            node.screenBarMax = nbt.contains("BarMax") ? nbt.getDouble("BarMax") : 100.0;
            node.screenSnapshot = com.exotria.createbrasswire.content.screen.WireScreenBlockEntity.readSnapshotTag(
                    nbt, node.screenTheme.primaryRgb()
            );
            result.add(node);
            return result;
        }

        // Multi-slot bridge & sensor blocks
        NodeKind multiKind = classifyMultiSlotBlock(block);
        if (multiKind != null && nbt.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = nbt.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int slot = ChipGridGeometry.clampSlot(st.getInt("Slot"));
                ContraptionWireNode node = new ContraptionWireNode(
                        NodeAddr.of(localPos.getX(), localPos.getY(), localPos.getZ(), slot),
                        multiKind,
                        true
                );
                node.loadCommonSlotTag(st);
                node.loadMultiSlotSpecific(st, registries);
                result.add(node);
            }
        }
        return result;
    }

    private static NodeKind classifyMultiSlotBlock(Block block) {
        if (block instanceof RedstoneBridgeBlock) return NodeKind.REDSTONE_BRIDGE;
        if (block instanceof WireDisplaySourceBlock) return NodeKind.DISPLAY_SOURCE;
        if (block instanceof WireDisplayTargetBlock) return NodeKind.DISPLAY_TARGET;
        if (block instanceof WireRedstoneLinkBlock) return NodeKind.REDSTONE_LINK;
        if (block instanceof WireLogisticsBridgeBlock) return NodeKind.LOGISTICS_BRIDGE;
        if (block instanceof com.exotria.createbrasswire.content.sable.SableVehicleSensorBlock) return NodeKind.VEHICLE_SENSOR;
        return null;
    }

    private void loadCommonSlotTag(CompoundTag t) {
        AbstractWireBlockEntity.readConnectionsTag(t, "Connections", connections);
        AbstractWireBlockEntity.readValueMapTag(t, "CachedInputs", cachedInputs);
        AbstractWireBlockEntity.readValueMapTag(t, "Constants", constants);
        AbstractWireBlockEntity.readValueMapTag(t, "Outputs", outputs);
    }

    private void loadGateBoardTag(CompoundTag t, int maxDelay) {
        switch (kind) {
            case GATE -> {
                String loaded = t.getString("GateId");
                gateId = GateRegistry.contains(loaded) ? loaded : GateRegistry.DEFAULT_GATE_ID;
                if (t.contains("GateState", Tag.TAG_COMPOUND)) {
                    GateStateCodec.fromTag(gateState, t.getCompound("GateState"), maxDelay);
                }
            }
            case CONSTANT -> {
                if (t.contains("ConstSlots", Tag.TAG_COMPOUND)) {
                    CompoundTag cs = t.getCompound("ConstSlots");
                    for (int i = 0; i < constSlots.length; i++) {
                        String k = "S" + i;
                        constSlots[i] = cs.contains(k, Tag.TAG_COMPOUND)
                                ? WireValueCodecs.fromTag(cs.getCompound(k))
                                : WireValue.ZERO;
                    }
                }
                for (int i = 0; i < constSlots.length; i++) {
                    setOutput("Out" + (i + 1), constSlots[i]);
                }
            }
            case BUTTON -> {
                buttonToggle = t.getBoolean("Toggle");
                buttonActive = t.getBoolean("Active");
                buttonPulseDuration = t.contains("PulseDur") ? Math.max(1, t.getInt("PulseDur")) : 10;
                buttonRemainingTicks = Math.max(0, t.getInt("RemPulse"));
                buttonOnValue = t.contains("OnVal") ? t.getDouble("OnVal") : 1.0;
                buttonOffValue = t.contains("OffVal") ? t.getDouble("OffVal") : 0.0;
                setOutput("Out", WireValue.ofNumber(buttonActive ? buttonOnValue : buttonOffValue));
            }
            case INDICATOR -> {
                if (t.contains("Displayed", Tag.TAG_COMPOUND)) {
                    indicatorValue = WireValueCodecs.fromTag(t.getCompound("Displayed"));
                }
                indicatorTint = t.contains("TintRgb") ? (t.getInt("TintRgb") & 0xFFFFFF) : 0x4ADE80;
            }
            default -> {}
        }
    }

    private void loadLegacyConstant(CompoundTag t) {
        if (t.contains("Slots", Tag.TAG_COMPOUND)) {
            CompoundTag cs = t.getCompound("Slots");
            for (int i = 0; i < constSlots.length; i++) {
                String k = "S" + i;
                constSlots[i] = cs.contains(k, Tag.TAG_COMPOUND)
                        ? WireValueCodecs.fromTag(cs.getCompound(k))
                        : WireValue.ZERO;
            }
        }
        for (int i = 0; i < constSlots.length; i++) {
            setOutput("Out" + (i + 1), constSlots[i]);
        }
    }

    private void loadMultiSlotSpecific(CompoundTag t, HolderLookup.Provider registries) {
        switch (kind) {
            case REDSTONE_BRIDGE -> {
                inputScaler = RedstoneBridgeBlockEntity.readScaler(t.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
                outputScaler = RedstoneBridgeBlockEntity.readScaler(t.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
                redstoneLastIn = Math.max(0, Math.min(15, t.getInt("LastIn")));
                redstoneEmitted = Math.max(0, Math.min(15, t.getInt("Emitted")));
            }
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
            case VEHICLE_SENSOR -> sensorBlocksPerSecond = !t.contains("BlocksPerSec") || t.getBoolean("BlocksPerSec");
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
        switch (kind) {
            case GATE -> {
                CompoundTag stateTag = GateStateCodec.toTag(gateState);
                if (!stateTag.isEmpty()) {
                    target.put("GateState", stateTag);
                } else {
                    target.remove("GateState");
                }
            }
            case BUTTON -> {
                target.putBoolean("Toggle", buttonToggle);
                target.putBoolean("Active", buttonActive);
                target.putInt("RemPulse", buttonRemainingTicks);
            }
            case INDICATOR -> {
                target.put("Displayed", WireValueCodecs.toTag(indicatorValue));
                target.putInt("TintRgb", indicatorTint);
            }
            case REDSTONE_BRIDGE -> {
                target.putInt("LastIn", redstoneLastIn);
                target.putInt("Emitted", redstoneEmitted);
            }
            case DISPLAY_SOURCE -> {
                target.putString("Formatted", displayFormatted);
                target.putBoolean("Active", displayActive);
            }
            case REDSTONE_LINK -> {
                target.putInt("Received", linkReceivedStrength);
                target.putInt("Transmitted", linkTransmittedStrength);
            }
            case WIRE_SCREEN -> com.exotria.createbrasswire.content.screen.WireScreenBlockEntity.writeSnapshotTag(target, screenSnapshot);
            default -> {}
        }
        dirtyNbt = false;
    }

    // ---- Moving contraption live hooks ----

    public boolean tickButtonTimer() {
        if (kind == NodeKind.BUTTON && !buttonToggle && buttonActive && buttonRemainingTicks > 0) {
            buttonRemainingTicks--;
            if (buttonRemainingTicks == 0) {
                buttonActive = false;
                dirtyNbt = true;
                return setOutput("Out", WireValue.ofNumber(buttonOffValue));
            }
        }
        return false;
    }

    public boolean pressButton() {
        if (kind != NodeKind.BUTTON) {
            return false;
        }
        if (buttonToggle) {
            buttonActive = !buttonActive;
            buttonRemainingTicks = 0;
        } else {
            buttonActive = true;
            buttonRemainingTicks = buttonPulseDuration;
        }
        dirtyNbt = true;
        return setOutput("Out", WireValue.ofNumber(buttonActive ? buttonOnValue : buttonOffValue));
    }

    public boolean toggleButtonMode() {
        if (kind != NodeKind.BUTTON) {
            return false;
        }
        buttonToggle = !buttonToggle;
        buttonActive = false;
        buttonRemainingTicks = 0;
        dirtyNbt = true;
        setOutput("Out", WireValue.ofNumber(buttonOffValue));
        return buttonToggle;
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
        if (kind != NodeKind.VEHICLE_SENSOR) {
            return false;
        }
        double unitScale = sensorBlocksPerSecond ? 20.0 : 1.0;
        Vec3d scaledVel = new Vec3d(
                velocityBlocksPerTick.x() * unitScale,
                velocityBlocksPerTick.y() * unitScale,
                velocityBlocksPerTick.z() * unitScale
        );
        double speed = Math.sqrt(
                scaledVel.x() * scaledVel.x()
                        + scaledVel.y() * scaledVel.y()
                        + scaledVel.z() * scaledVel.z()
        );
        boolean changed = false;
        changed |= setOutputApprox("InSubLevel", WireValue.ONE);
        changed |= setOutputApprox("Position", WireValue.ofVector(globalPos));
        changed |= setOutputApprox("Velocity", WireValue.ofVector(scaledVel));
        changed |= setOutputApprox("Speed", WireValue.ofNumber(speed));
        changed |= setOutputApprox("Pitch", WireValue.ofNumber(orientation.pitchDeg()));
        changed |= setOutputApprox("Yaw", WireValue.ofNumber(orientation.yawDeg()));
        changed |= setOutputApprox("Roll", WireValue.ofNumber(orientation.rollDeg()));
        changed |= setOutputApprox("Heading", WireValue.ofNumber(orientation.headingDeg()));
        changed |= setOutputApprox("AngVel", WireValue.ofVector(angularVelDegPerSec));
        if (changed) {
            dirtyNbt = true;
        }
        return changed;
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

        @Override
        public boolean isListening() {
            return alive && linkReceiving;
        }

        @Override
        public boolean isAlive() {
            return alive;
        }

        @Override
        public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
            return Couple.create(
                    RedstoneLinkNetworkHandler.Frequency.of(linkFreqFirst),
                    RedstoneLinkNetworkHandler.Frequency.of(linkFreqSecond)
            );
        }

        @Override
        public BlockPos getLocation() {
            return location;
        }
    }

    // ---- WireNode implementation ----

    @Override
    public List<PortSpec> getPorts() {
        return switch (kind) {
            case GATE -> GateRegistry.get(gateId).ports();
            case CONSTANT -> {
                List<PortSpec> list = new ArrayList<>(constSlots.length);
                for (int i = 0; i < constSlots.length; i++) {
                    list.add(PortSpec.output("Out" + (i + 1), constSlots[i].type()));
                }
                yield list;
            }
            case BUTTON -> BUTTON_PORTS;
            case INDICATOR -> INDICATOR_PORTS;
            case REDSTONE_BRIDGE, REDSTONE_LINK -> REDSTONE_PORTS;
            case DISPLAY_SOURCE -> DISPLAY_SOURCE_PORTS;
            case DISPLAY_TARGET -> DISPLAY_TARGET_PORTS;
            case LOGISTICS_BRIDGE -> LOGISTICS_PORTS;
            case VEHICLE_SENSOR -> VEHICLE_SENSOR_PORTS;
            case WIRE_SCREEN -> com.exotria.createbrasswire.content.screen.WireScreenBlockEntity.PORTS;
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
        return switch (kind) {
            case GATE -> evaluateGate(context);
            case CONSTANT -> {
                boolean changed = false;
                for (int i = 0; i < constSlots.length; i++) {
                    changed |= setOutput("Out" + (i + 1), constSlots[i]);
                }
                yield changed;
            }
            case BUTTON -> setOutput("Out", WireValue.ofNumber(buttonActive ? buttonOnValue : buttonOffValue));
            case INDICATOR -> {
                WireValue nextVal = context.getInput("Value");
                int nextTint = context.isConnected("Color")
                        ? com.exotria.createbrasswire.core.value.WireColor.decodeRgb(
                                context.getInput("Color"),
                                com.exotria.createbrasswire.core.value.WireColor.DEFAULT_INDICATOR_RGB)
                        : com.exotria.createbrasswire.core.value.WireColor.DEFAULT_INDICATOR_RGB;
                if (!Objects.equals(indicatorValue, nextVal) || indicatorTint != nextTint) {
                    indicatorValue = nextVal;
                    indicatorTint = nextTint;
                    dirtyNbt = true;
                }
                yield false;
            }
            case REDSTONE_BRIDGE -> {
                double desired = context.getInput("OutStrength").asNumber();
                int nextEmit = outputScaler.toRedstoneStrength(desired, redstoneEmitted);
                if (nextEmit != redstoneEmitted) {
                    redstoneEmitted = nextEmit;
                    dirtyNbt = true;
                }
                double scaledIn = inputScaler.toWireNumber(redstoneLastIn);
                boolean c1 = setOutput("InStrength", WireValue.ofNumber(scaledIn));
                boolean c2 = setOutput("InActive", WireValue.ofBoolean(redstoneLastIn > 0));
                if (c1 || c2) dirtyNbt = true;
                yield c1 || c2;
            }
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
                com.exotria.createbrasswire.core.screen.WireScreenLayout.ScreenSnapshot next =
                        com.exotria.createbrasswire.core.screen.WireScreenLayout.compute(
                                screenMode,
                                screenTheme,
                                screenTitle,
                                screenLabelA,
                                screenLabelB,
                                screenLabelC,
                                screenLabelD,
                                screenDecimals,
                                screenBarMin,
                                screenBarMax,
                                context.getInput("ValA"),
                                context.getInput("ValB"),
                                context.getInput("ValC"),
                                context.getInput("ValD"),
                                context.getInput("Text"),
                                context.isConnected("Text"),
                                context.isConnected("Color"),
                                context.getInput("Color")
                        );
                if (!next.visuallyEquals(screenSnapshot)) {
                    screenSnapshot = next;
                    dirtyNbt = true;
                }
                yield false;
            }
            case DISPLAY_TARGET, LOGISTICS_BRIDGE, VEHICLE_SENSOR -> false;
        };
    }

    private boolean evaluateGate(WireEvaluationContext context) {
        WireGateOp op = GateRegistry.get(gateId);
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        int maxStr = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024;
        Map<String, WireValue> nextOutputs = new LinkedHashMap<>();
        GateEvalContext gateCtx = new GateEvalContext(context, gateState, nextOutputs, maxDelay, maxStr);
        op.evaluate(gateCtx);
        boolean changed = false;
        for (PortSpec spec : op.ports()) {
            if (spec.direction() == PortDirection.OUTPUT) {
                WireValue val = nextOutputs.getOrDefault(spec.id(), spec.defaultValue());
                if (setOutput(spec.id(), val)) {
                    changed = true;
                }
            }
        }
        if (changed) {
            dirtyNbt = true;
        }
        return changed;
    }

    private boolean setOutput(String portId, WireValue newValue) {
        WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
        WireValue prev = outputs.put(portId, sanitized);
        return !Objects.equals(prev, sanitized);
    }

    private boolean setOutputApprox(String portId, WireValue newValue) {
        WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
        WireValue prev = outputs.get(portId);
        if (prev != null && approxEqual(prev, sanitized)) {
            return false;
        }
        outputs.put(portId, sanitized);
        return true;
    }

    private static boolean approxEqual(WireValue a, WireValue b) {
        if (a.type() != b.type()) {
            return false;
        }
        if (a.type() == PortType.NUMBER) {
            return Math.abs(a.asNumber() - b.asNumber()) < 1e-4;
        }
        if (a.type() == PortType.VECTOR) {
            Vec3d va = a.asVector();
            Vec3d vb = b.asVector();
            return Math.abs(va.x() - vb.x()) < 1e-4
                    && Math.abs(va.y() - vb.y()) < 1e-4
                    && Math.abs(va.z() - vb.z()) < 1e-4;
        }
        return Objects.equals(a, b);
    }
}

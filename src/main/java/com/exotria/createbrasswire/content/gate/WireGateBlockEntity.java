package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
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
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 multi-slot circuit surface block entity hosting up to 9 independent chips of any mix of
 * {@link ChipSlotKind#GATE}, {@link ChipSlotKind#CONSTANT}, {@link ChipSlotKind#BUTTON},
 * and {@link ChipSlotKind#INDICATOR} in a single blockspace.
 */
public class WireGateBlockEntity extends AbstractWireBlockEntity
        implements ClipboardCloneable, com.exotria.createbrasswire.api.IToolgunLinkable {

    private static final List<PortSpec> BUTTON_PORTS = List.of(PortSpec.numberOutput("Out"));
    private static final List<PortSpec> INDICATOR_PORTS = List.of(
            PortSpec.anyInput("Value"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(com.exotria.createbrasswire.core.value.WireColor.DEFAULT_INDICATOR_RGB))
    );

    public final class ChipSlot implements WireNode {
        private int slotIndex;
        private boolean occupied = false;
        private ChipSlotKind kind = ChipSlotKind.GATE;
        private String label = "";

        // Gate fields
        private String gateId = GateRegistry.DEFAULT_GATE_ID;
        private final GateState gateState = new GateState();

        // Constant fields
        private final WireValue[] constSlots = new WireValue[]{
                WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO
        };

        // Button fields
        private boolean buttonToggle = false;
        private boolean buttonActive = false;
        private int buttonPulseDuration = 10;
        private int buttonRemainingTicks = 0;
        private double buttonOnValue = 1.0;
        private double buttonOffValue = 0.0;
        private int buttonColorRgb = 0xE11D48; // Crimson Red default

        // Indicator fields
        private WireValue indicatorValue = WireValue.ZERO;
        private int indicatorTint = 0x4ADE80;

        // Label Plate fields (non-wireable decorative 3x3 slot)
        private com.exotria.createbrasswire.core.port.LabelPlateIcon labelPlateIcon =
                com.exotria.createbrasswire.core.port.LabelPlateIcon.TEXT;
        private int labelPlateColorRgb = com.exotria.createbrasswire.core.port.LabelPlateIcon.DEFAULT_COLOR_RGB;

        // Shared wire maps
        private final Map<String, WireConnection> slotConnections = new LinkedHashMap<>();
        private final Map<String, WireValue> slotCachedInputs = new LinkedHashMap<>();
        private final Map<String, WireValue> slotConstants = new LinkedHashMap<>();
        private final Map<String, WireValue> slotOutputs = new LinkedHashMap<>();

        ChipSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public int getSlotIndex() {
            return slotIndex;
        }

        public boolean isOccupied() {
            return occupied;
        }

        public ChipSlotKind getKind() {
            return kind;
        }

        public String getGateId() {
            return gateId;
        }

        public WireGateOp getGateOp() {
            return GateRegistry.get(gateId);
        }

        public String getLabel() {
            return label;
        }

        public WireValue getConstantSlot(int idx) {
            return (idx >= 0 && idx < constSlots.length) ? constSlots[idx] : WireValue.ZERO;
        }

        public boolean isButtonToggle() {
            return buttonToggle;
        }

        public boolean isButtonActive() {
            return buttonActive;
        }

        public int getButtonPulseDuration() {
            return buttonPulseDuration;
        }

        public double getButtonOnValue() {
            return buttonOnValue;
        }

        public double getButtonOffValue() {
            return buttonOffValue;
        }

        public int getButtonColorRgb() {
            return buttonColorRgb;
        }

        public WireValue getIndicatorValue() {
            return indicatorValue;
        }

        public int getIndicatorTint() {
            return indicatorTint;
        }

        public com.exotria.createbrasswire.core.port.LabelPlateIcon getLabelPlateIcon() {
            return labelPlateIcon;
        }

        public int getLabelPlateColorRgb() {
            return labelPlateColorRgb;
        }

        public Map<String, WireValue> getConstantOverrides() {
            return Collections.unmodifiableMap(slotConstants);
        }

        public boolean isPidGate() {
            return occupied && kind == ChipSlotKind.GATE
                    && com.exotria.createbrasswire.core.gate.PidControllerMath.GATE_ID.equals(gateId);
        }

        public double getPidNeedleNormalized() {
            return isPidGate() ? com.exotria.createbrasswire.core.gate.PidControllerMath.getNeedle(gateState) : 0.0;
        }

        public boolean isPidSaturated() {
            return isPidGate() && com.exotria.createbrasswire.core.gate.PidControllerMath.isSaturated(gateState);
        }

        public com.exotria.createbrasswire.core.gate.PidControllerMath.TuneStatus getPidTuneStatus() {
            return isPidGate()
                    ? com.exotria.createbrasswire.core.gate.PidControllerMath.getTuneStatus(gateState)
                    : com.exotria.createbrasswire.core.gate.PidControllerMath.TuneStatus.IDLE;
        }

        public double getPidSuggestedKp() {
            return isPidGate() ? com.exotria.createbrasswire.core.gate.PidControllerMath.getSuggestedKp(gateState) : 0.0;
        }

        public double getPidSuggestedKi() {
            return isPidGate() ? com.exotria.createbrasswire.core.gate.PidControllerMath.getSuggestedKi(gateState) : 0.0;
        }

        public double getPidSuggestedKd() {
            return isPidGate() ? com.exotria.createbrasswire.core.gate.PidControllerMath.getSuggestedKd(gateState) : 0.0;
        }

        public void triggerPidAutoTune() {
            if (!isPidGate()) {
                return;
            }
            com.exotria.createbrasswire.core.gate.PidControllerMath.requestAutoTune(gateState);
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        void resetAs(ChipSlotKind newKind) {
            clear();
            this.occupied = true;
            this.kind = newKind == null ? ChipSlotKind.GATE : newKind;
            if (this.kind == ChipSlotKind.CONSTANT) {
                syncConstOutputs();
            } else if (this.kind == ChipSlotKind.BUTTON) {
                setOutput("Out", WireValue.ofNumber(buttonOffValue));
            }
        }

        void clear() {
            occupied = false;
            kind = ChipSlotKind.GATE;
            label = "";
            gateId = GateRegistry.DEFAULT_GATE_ID;
            gateState.clear();
            for (int i = 0; i < constSlots.length; i++) {
                constSlots[i] = WireValue.ZERO;
            }
            buttonToggle = false;
            buttonActive = false;
            buttonPulseDuration = 10;
            buttonRemainingTicks = 0;
            buttonOnValue = 1.0;
            buttonOffValue = 0.0;
            buttonColorRgb = 0xE11D48;
            indicatorValue = WireValue.ZERO;
            indicatorTint = 0x4ADE80;
            labelPlateIcon = com.exotria.createbrasswire.core.port.LabelPlateIcon.TEXT;
            labelPlateColorRgb = com.exotria.createbrasswire.core.port.LabelPlateIcon.DEFAULT_COLOR_RGB;
            slotConnections.clear();
            slotCachedInputs.clear();
            slotConstants.clear();
            slotOutputs.clear();
        }

        public SlotVisual toVisual() {
            if (!occupied) {
                return SlotVisual.EMPTY;
            }
            return switch (kind) {
                case GATE -> SlotVisual.of("gate_" + gateId);
                case CONSTANT -> SlotVisual.of(resolveConstantSprite());
                case BUTTON -> SlotVisual.button(buttonActive, buttonColorRgb);
                case INDICATOR -> SlotVisual.indicator(indicatorValue.asBoolean(), indicatorTint);
                case LABEL_PLATE -> SlotVisual.tinted(labelPlateIcon.spriteKey(), labelPlateColorRgb);
            };
        }

        private String resolveConstantSprite() {
            PortType first = constSlots[0].type();
            boolean mixed = false;
            for (int i = 1; i < constSlots.length; i++) {
                if (!constSlots[i].equals(WireValue.ZERO) && constSlots[i].type() != first) {
                    mixed = true;
                    break;
                }
            }
            if (mixed) {
                return "const_multi";
            }
            return switch (first) {
                case STRING -> "const_str";
                case VECTOR -> "const_vec";
                default -> "const_num";
            };
        }

        public com.exotria.createbrasswire.core.tool.ChipTier getChipTier() {
            return com.exotria.createbrasswire.core.tool.ChipCatalog.tierForWireGateSlot(kind.serializedName(), gateId);
        }

        public String getCatalogEntryId() {
            return switch (kind) {
                case GATE -> "gate:" + gateId;
                case CONSTANT -> "chip:constant";
                case BUTTON -> "chip:button";
                case INDICATOR -> "chip:indicator";
                case LABEL_PLATE -> "chip:label_plate";
            };
        }

        public boolean isStateful() {
            if (!occupied) {
                return false;
            }
            return switch (kind) {
                case GATE -> com.exotria.createbrasswire.core.tool.ChipStatePolicy.isGateStateful(gateId, label, slotConstants);
                case CONSTANT -> com.exotria.createbrasswire.core.tool.ChipStatePolicy.isConstantStateful(label, java.util.Arrays.asList(constSlots));
                case BUTTON -> com.exotria.createbrasswire.core.tool.ChipStatePolicy.isButtonStateful(
                        label, buttonToggle, buttonPulseDuration, buttonOnValue, buttonOffValue, buttonColorRgb);
                case INDICATOR -> com.exotria.createbrasswire.core.tool.ChipStatePolicy.isIndicatorStateful(label);
                case LABEL_PLATE -> com.exotria.createbrasswire.core.tool.ChipStatePolicy.isLabelPlateStateful(
                        label, labelPlateIcon.id(), labelPlateColorRgb);
            };
        }

        public com.exotria.createbrasswire.content.tool.SavedChipData createSavedChipData() {
            if (!occupied || !isStateful()) {
                return null;
            }
            CompoundTag cfg = saveToTag();
            // Strip world-specific wire links & live transient caches so preserved chips re-place cleanly
            cfg.remove("Slot");
            cfg.remove("Connections");
            cfg.remove("CachedInputs");
            cfg.remove("Outputs");
            cfg.remove("GateState");
            return com.exotria.createbrasswire.content.tool.SavedChipData.of(getCatalogEntryId(), label, cfg);
        }

        void applySavedChipData(com.exotria.createbrasswire.content.tool.SavedChipData data, int maxDelay) {
            if (data == null || data.isEmpty()) {
                return;
            }
            CompoundTag cfg = data.configTagCopy();
            if (!cfg.isEmpty()) {
                loadFromTag(cfg, maxDelay);
            } else if (!data.label().isEmpty()) {
                this.label = WireValue.truncateString(data.label().trim(), 48);
            }
        }

        public ItemStack createDropItem() {
            if (!occupied) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = switch (kind) {
                case GATE -> new ItemStack(ModItems.WIRE_GATE.get());
                case CONSTANT -> new ItemStack(ModItems.CONSTANT_VALUE.get());
                case BUTTON -> new ItemStack(ModItems.WIRE_BUTTON.get());
                case INDICATOR -> new ItemStack(ModItems.WIRE_INDICATOR.get());
                case LABEL_PLATE -> new ItemStack(ModItems.CHIP_LABEL_PLATE.get());
            };
            com.exotria.createbrasswire.content.tool.SavedChipData saved = createSavedChipData();
            if (saved != null && !saved.isEmpty()) {
                stack.set(com.exotria.createbrasswire.registry.ModDataComponents.SAVED_CHIP_CONFIG.get(), saved);
            }
            return stack;
        }

        @Override
        public List<PortSpec> getPorts() {
            return switch (kind) {
                case GATE -> getGateOp().ports();
                case CONSTANT -> {
                    List<PortSpec> list = new ArrayList<>(constSlots.length);
                    for (int i = 0; i < constSlots.length; i++) {
                        list.add(PortSpec.output("Out" + (i + 1), constSlots[i].type()));
                    }
                    yield list;
                }
                case BUTTON -> BUTTON_PORTS;
                case INDICATOR -> INDICATOR_PORTS;
                case LABEL_PLATE -> List.of();
            };
        }

        @Override
        public WireValue getOutputValue(String portId) {
            WireValue v = slotOutputs.get(portId);
            if (v != null) {
                return v;
            }
            PortSpec spec = findPort(portId, PortDirection.OUTPUT);
            return spec != null ? spec.defaultValue() : WireValue.ZERO;
        }

        private boolean setOutput(String portId, WireValue newValue) {
            WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
            WireValue prev = slotOutputs.put(portId, sanitized);
            return !Objects.equals(prev, sanitized);
        }

        private void syncConstOutputs() {
            for (int i = 0; i < constSlots.length; i++) {
                setOutput("Out" + (i + 1), constSlots[i]);
            }
        }

        @Override
        public Map<String, WireConnection> getInputConnections() {
            return Collections.unmodifiableMap(slotConnections);
        }

        @Override
        public WireValue getCachedInputValue(String inputPortId) {
            return slotCachedInputs.get(inputPortId);
        }

        @Override
        public void setCachedInputValue(String inputPortId, WireValue value) {
            if (value == null) {
                slotCachedInputs.remove(inputPortId);
            } else {
                slotCachedInputs.put(inputPortId, value);
            }
        }

        @Override
        public WireValue getConstantOverride(String inputPortId) {
            return slotConstants.get(inputPortId);
        }

        @Override
        public boolean evaluate(WireEvaluationContext context) {
            return switch (kind) {
                case GATE -> evaluateGate(context);
                case CONSTANT -> {
                    boolean changed = false;
                    for (int i = 0; i < constSlots.length; i++) {
                        if (setOutput("Out" + (i + 1), constSlots[i])) {
                            changed = true;
                        }
                    }
                    yield changed;
                }
                case BUTTON -> setOutput("Out", WireValue.ofNumber(buttonActive ? buttonOnValue : buttonOffValue));
                case INDICATOR -> {
                    WireValue nextVal = context.getInput("Value");
                    int nextColor = context.isConnected("Color")
                            ? com.exotria.createbrasswire.core.value.WireColor.decodeRgb(
                                    context.getInput("Color"),
                                    com.exotria.createbrasswire.core.value.WireColor.DEFAULT_INDICATOR_RGB)
                            : com.exotria.createbrasswire.core.value.WireColor.DEFAULT_INDICATOR_RGB;
                    boolean litChanged = indicatorValue.asBoolean() != nextVal.asBoolean();
                    boolean tintChanged = indicatorTint != nextColor;
                    boolean valueChanged = !Objects.equals(indicatorValue, nextVal);
                    indicatorValue = nextVal;
                    indicatorTint = nextColor;
                    if (litChanged || tintChanged) {
                        syncToClientsImmediate();
                    } else if (valueChanged) {
                        setChanged();
                        syncVisualThrottled();
                    }
                    yield false;
                }
                case LABEL_PLATE -> false;
            };
        }

        public void configureLabelPlate(String iconId, int colorRgb, String newLabel) {
            if (!occupied || kind != ChipSlotKind.LABEL_PLATE) {
                return;
            }
            this.labelPlateIcon = com.exotria.createbrasswire.core.port.LabelPlateIcon.byId(iconId);
            this.labelPlateColorRgb = colorRgb & 0xFFFFFF;
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            syncToClientsImmediate();
        }

        private boolean evaluateGate(WireEvaluationContext context) {
            WireGateOp op = getGateOp();
            boolean pid = isPidGate();
            int prevNeedleBin = pid ? (int) Math.round(getPidNeedleNormalized() * 16.0) : 0;
            boolean prevSat = pid && isPidSaturated();
            var prevTune = pid ? getPidTuneStatus() : null;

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

            if (pid) {
                var nextTune = getPidTuneStatus();
                int nextNeedleBin = (int) Math.round(getPidNeedleNormalized() * 16.0);
                boolean nextSat = isPidSaturated();
                if (nextTune != prevTune) {
                    syncToClientsImmediate();
                } else if (nextNeedleBin != prevNeedleBin || nextSat != prevSat) {
                    setChanged();
                    syncVisualThrottled();
                }
            }
            return changed;
        }

        public void configureGate(String newGateId, Map<String, WireValue> newConstants, String newLabel) {
            if (!occupied || kind != ChipSlotKind.GATE) {
                return;
            }
            String validId = GateRegistry.contains(newGateId) ? newGateId : GateRegistry.DEFAULT_GATE_ID;
            boolean gateChanged = !Objects.equals(this.gateId, validId);
            this.gateId = validId;
            if (gateChanged) {
                gateState.clear();
                slotOutputs.clear();
                WireGateOp op = getGateOp();
                slotConnections.keySet().removeIf(portId -> findPortIn(op.ports(), portId, PortDirection.INPUT) == null);
                slotCachedInputs.keySet().removeIf(portId -> findPortIn(op.ports(), portId, PortDirection.INPUT) == null);
            }
            slotConstants.clear();
            if (newConstants != null) {
                WireGateOp op = getGateOp();
                for (Map.Entry<String, WireValue> e : newConstants.entrySet()) {
                    if (findPortIn(op.ports(), e.getKey(), PortDirection.INPUT) != null && e.getValue() != null) {
                        slotConstants.put(e.getKey(), e.getValue());
                    }
                }
            }
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            registerInHost();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        public void configureConstant(List<WireValue> values, String newLabel) {
            if (!occupied || kind != ChipSlotKind.CONSTANT) {
                return;
            }
            for (int i = 0; i < constSlots.length; i++) {
                WireValue v = (values != null && i < values.size() && values.get(i) != null)
                        ? values.get(i)
                        : WireValue.ZERO;
                constSlots[i] = v;
            }
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            syncConstOutputs();
            notifyOutputsChanged(slotIndex);
            syncToClientsImmediate();
        }

        public void configureButton(
                boolean toggle,
                int pulseTicks,
                double onVal,
                double offVal,
                int colorRgb,
                String newLabel
        ) {
            if (!occupied || kind != ChipSlotKind.BUTTON) {
                return;
            }
            this.buttonToggle = toggle;
            this.buttonPulseDuration = Math.max(1, Math.min(400, pulseTicks));
            this.buttonOnValue = Double.isFinite(onVal) ? onVal : 1.0;
            this.buttonOffValue = Double.isFinite(offVal) ? offVal : 0.0;
            this.buttonColorRgb = colorRgb & 0xFFFFFF;
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            if (this.buttonToggle) {
                this.buttonRemainingTicks = 0;
            }
            applyButtonOutput();
        }

        boolean toggleButtonMode() {
            buttonToggle = !buttonToggle;
            buttonActive = false;
            buttonRemainingTicks = 0;
            applyButtonOutput();
            return buttonToggle;
        }

        boolean pressButton() {
            if (buttonToggle) {
                buttonActive = !buttonActive;
                buttonRemainingTicks = 0;
            } else {
                buttonActive = true;
                buttonRemainingTicks = buttonPulseDuration;
                requestActiveTick();
            }
            applyButtonOutput();
            return buttonActive;
        }

        boolean hasActivePulse() {
            return occupied && kind == ChipSlotKind.BUTTON && !buttonToggle && buttonActive && buttonRemainingTicks > 0;
        }

        boolean tickButton() {
            if (hasActivePulse()) {
                buttonRemainingTicks--;
                if (buttonRemainingTicks == 0) {
                    buttonActive = false;
                    applyButtonOutput();
                    return false;
                }
                return true;
            }
            return false;
        }

        private void applyButtonOutput() {
            if (setOutput("Out", WireValue.ofNumber(buttonActive ? buttonOnValue : buttonOffValue))) {
                notifyOutputsChanged(slotIndex);
            }
            syncToClientsImmediate();
        }

        public void setConnection(String inputPortId, WireConnection conn) {
            if (conn == null) {
                slotConnections.remove(inputPortId);
                slotCachedInputs.remove(inputPortId);
            } else {
                slotConnections.put(inputPortId, conn);
            }
            registerInHost();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        public boolean removeConnection(String inputPortId) {
            WireConnection removed = slotConnections.remove(inputPortId);
            slotCachedInputs.remove(inputPortId);
            if (removed != null) {
                registerInHost();
                markDirtyAndSchedule(slotIndex);
                syncToClientsImmediate();
                return true;
            }
            return false;
        }

        public void removeConnectionInternal(String inputPortId) {
            if (slotConnections.remove(inputPortId) != null) {
                slotCachedInputs.remove(inputPortId);
                setChanged();
                syncToClientsImmediate();
            }
        }

        public String getInspectTitle() {
            String slotPrefix = getOccupiedCount() > 1 ? "[#" + (slotIndex + 1) + "] " : "";
            if (kind == ChipSlotKind.LABEL_PLATE) {
                return label.isEmpty()
                        ? slotPrefix + "Label Plate (" + labelPlateIcon.displayName() + ")"
                        : slotPrefix + label;
            }
            String base = switch (kind) {
                case GATE -> "Gate: " + getGateOp().displayName();
                case CONSTANT -> "Constant Value";
                case BUTTON -> "Button (" + (buttonToggle ? "Toggle" : "Momentary") + ")";
                case INDICATOR -> "Indicator [" + indicatorValue.formatCompact() + "]";
                case LABEL_PLATE -> "Label Plate";
            };
            return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
        }

        public void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            switch (kind) {
                case GATE -> {
                    WireGateOp op = getGateOp();
                    lines.add(Component.literal("Gate: " + op.displayName() + slotTag).withStyle(ChatFormatting.GOLD));
                    lines.add(Component.literal("Category: " + op.category().displayName()).withStyle(ChatFormatting.DARK_GRAY));
                }
                case CONSTANT -> lines.add(Component.literal("Constant Value" + slotTag).withStyle(ChatFormatting.GOLD));
                case BUTTON -> {
                    lines.add(Component.literal(
                            "Wire Button (" + (buttonToggle ? "Toggle" : buttonPulseDuration + "t") + ")" + slotTag
                                    + " - " + (buttonActive ? "ON" : "OFF"))
                            .withStyle(buttonActive ? ChatFormatting.GREEN : ChatFormatting.GOLD));
                    lines.add(Component.literal(
                            "Out: " + WireValue.ofNumber(buttonActive ? buttonOnValue : buttonOffValue).formatCompact()
                                    + " [" + WireValue.ofNumber(buttonOffValue).formatCompact()
                                    + " / " + WireValue.ofNumber(buttonOnValue).formatCompact() + "]")
                            .withStyle(ChatFormatting.AQUA));
                }
                case INDICATOR -> lines.add(Component.literal(
                        "Wire Indicator" + slotTag + ": " + indicatorValue.formatCompact())
                        .withStyle(indicatorValue.asBoolean() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
                case LABEL_PLATE -> lines.add(Component.literal(
                        (label.isEmpty() ? "Label Plate" : label) + slotTag + " [" + labelPlateIcon.displayName() + "]")
                        .withStyle(ChatFormatting.GOLD));
            }
            if (!label.isEmpty() && kind != ChipSlotKind.LABEL_PLATE) {
                lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            }
            if (kind == ChipSlotKind.GATE || kind == ChipSlotKind.CONSTANT) {
                StringBuilder sb = new StringBuilder();
                int shown = 0;
                for (PortSpec spec : getPorts()) {
                    if (spec.direction() == PortDirection.OUTPUT && shown < 2) {
                        if (shown > 0) sb.append(" | ");
                        sb.append(spec.displayName()).append(": ").append(getOutputValue(spec.id()).formatCompact());
                        shown++;
                    }
                }
                if (sb.length() > 0) {
                    lines.add(Component.literal(sb.toString()).withStyle(ChatFormatting.AQUA));
                }
                if (isPidGate()) {
                    double needle = getPidNeedleNormalized();
                    String stateTxt = isPidSaturated()
                            ? (needle >= 0 ? "SATURATED +" : "SATURATED -")
                            : (Math.abs(needle) < 0.05 ? "LOCKED" : String.format(java.util.Locale.ROOT, "ERR %+.0f%%", needle * 100.0));
                    ChatFormatting fmt = isPidSaturated()
                            ? ChatFormatting.RED
                            : (Math.abs(needle) < 0.05 ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
                    lines.add(Component.literal("Regulator: " + stateTxt).withStyle(fmt));

                    var tune = getPidTuneStatus();
                    if (tune == com.exotria.createbrasswire.core.gate.PidControllerMath.TuneStatus.TESTING) {
                        lines.add(Component.literal("Auto-Tune: Running Step-Test...").withStyle(ChatFormatting.GOLD));
                    } else if (tune == com.exotria.createbrasswire.core.gate.PidControllerMath.TuneStatus.READY) {
                        lines.add(Component.literal(String.format(java.util.Locale.ROOT,
                                "Auto-Tune: Kp=%.3g Ki=%.3g Kd=%.3g",
                                getPidSuggestedKp(), getPidSuggestedKi(), getPidSuggestedKd()))
                                .withStyle(ChatFormatting.GREEN));
                    } else if (tune == com.exotria.createbrasswire.core.gate.PidControllerMath.TuneStatus.NO_RESPONSE) {
                        lines.add(Component.literal("Auto-Tune: No plant response").withStyle(ChatFormatting.RED));
                    }
                }
            }
        }

        CompoundTag saveToTag() {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            t.putString("Kind", kind.serializedName());
            if (!label.isEmpty()) {
                t.putString("Label", label);
            }
            switch (kind) {
                case GATE -> {
                    t.putString("GateId", gateId);
                    CompoundTag stateTag = GateStateCodec.toTag(gateState);
                    if (!stateTag.isEmpty()) {
                        t.put("GateState", stateTag);
                    }
                }
                case CONSTANT -> {
                    CompoundTag cs = new CompoundTag();
                    for (int i = 0; i < constSlots.length; i++) {
                        cs.put("S" + i, WireValueCodecs.toTag(constSlots[i]));
                    }
                    t.put("ConstSlots", cs);
                }
                case BUTTON -> {
                    t.putBoolean("Toggle", buttonToggle);
                    t.putBoolean("Active", buttonActive);
                    t.putInt("PulseDur", buttonPulseDuration);
                    t.putInt("RemPulse", buttonRemainingTicks);
                    t.putDouble("OnVal", buttonOnValue);
                    t.putDouble("OffVal", buttonOffValue);
                    t.putInt("BtnRgb", buttonColorRgb);
                }
                case INDICATOR -> {
                    t.put("Displayed", WireValueCodecs.toTag(indicatorValue));
                    t.putInt("TintRgb", indicatorTint);
                }
                case LABEL_PLATE -> {
                    t.putString("PlateIcon", labelPlateIcon.id());
                    t.putInt("PlateRgb", labelPlateColorRgb);
                }
            }
            if (!slotConnections.isEmpty()) {
                t.put("Connections", writeConnectionsTag(slotConnections));
            }
            if (!slotCachedInputs.isEmpty()) {
                t.put("CachedInputs", writeValueMapTag(slotCachedInputs));
            }
            if (!slotConstants.isEmpty()) {
                t.put("Constants", writeValueMapTag(slotConstants));
            }
            if (!slotOutputs.isEmpty()) {
                t.put("Outputs", writeValueMapTag(slotOutputs));
            }
            return t;
        }

        void loadFromTag(CompoundTag t, int maxDelay) {
            clear();
            occupied = true;
            kind = ChipSlotKind.byName(t.getString("Kind"));
            label = t.getString("Label");
            switch (kind) {
                case GATE -> {
                    String loadedId = t.getString("GateId");
                    gateId = GateRegistry.contains(loadedId) ? loadedId : GateRegistry.DEFAULT_GATE_ID;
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
                    syncConstOutputs();
                }
                case BUTTON -> {
                    buttonToggle = t.getBoolean("Toggle");
                    buttonActive = t.getBoolean("Active");
                    buttonPulseDuration = t.contains("PulseDur") ? Math.max(1, Math.min(400, t.getInt("PulseDur"))) : 10;
                    buttonRemainingTicks = Math.max(0, t.getInt("RemPulse"));
                    buttonOnValue = t.contains("OnVal") ? t.getDouble("OnVal") : 1.0;
                    buttonOffValue = t.contains("OffVal") ? t.getDouble("OffVal") : 0.0;
                    buttonColorRgb = t.contains("BtnRgb") ? (t.getInt("BtnRgb") & 0xFFFFFF) : 0xE11D48;
                    setOutput("Out", WireValue.ofNumber(buttonActive ? buttonOnValue : buttonOffValue));
                }
                case INDICATOR -> {
                    if (t.contains("Displayed", Tag.TAG_COMPOUND)) {
                        indicatorValue = WireValueCodecs.fromTag(t.getCompound("Displayed"));
                    }
                    indicatorTint = t.contains("TintRgb") ? (t.getInt("TintRgb") & 0xFFFFFF) : 0x4ADE80;
                }
                case LABEL_PLATE -> {
                    labelPlateIcon = com.exotria.createbrasswire.core.port.LabelPlateIcon.byId(t.getString("PlateIcon"));
                    labelPlateColorRgb = t.contains("PlateRgb")
                            ? (t.getInt("PlateRgb") & 0xFFFFFF)
                            : com.exotria.createbrasswire.core.port.LabelPlateIcon.DEFAULT_COLOR_RGB;
                }
            }
            readConnectionsTag(t, "Connections", slotConnections);
            readValueMapTag(t, "CachedInputs", slotCachedInputs);
            readValueMapTag(t, "Constants", slotConstants);
            readValueMapTag(t, "Outputs", slotOutputs);
        }
    }

    private final ChipSlot[] slots = new ChipSlot[ChipGridGeometry.MAX_SLOTS];

    public WireGateBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_GATE.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i] = new ChipSlot(i);
        }
        // Default center chip if instantiated directly (overridden immediately by ChipBlockItem on placement)
        slots[4].resetAs(ChipSlotKind.GATE);
    }

    public ChipSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    public void initSingleSlot(int slot, ChipSlotKind kind) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        slots[clamped].resetAs(kind);
        syncSlotsToGraph();
        syncToClientsImmediate();
    }

    public void initSingleSlotWithGate(int slot, String gateId) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        slots[clamped].resetAs(ChipSlotKind.GATE);
        slots[clamped].gateId = GateRegistry.contains(gateId) ? gateId : GateRegistry.DEFAULT_GATE_ID;
        syncSlotsToGraph();
        syncToClientsImmediate();
    }

    public boolean addChipSlot(int slot, ChipSlotKind kind) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) {
            return false;
        }
        slots[clamped].resetAs(kind);
        syncSlotsToGraph();
        syncToClientsImmediate();
        return true;
    }

    public boolean addGateSlot(int slot, String gateId) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) {
            return false;
        }
        slots[clamped].resetAs(ChipSlotKind.GATE);
        slots[clamped].gateId = GateRegistry.contains(gateId) ? gateId : GateRegistry.DEFAULT_GATE_ID;
        syncSlotsToGraph();
        syncToClientsImmediate();
        return true;
    }

    @Override
    public com.exotria.createbrasswire.core.tool.ChipTier getSlotChipTier(int slot) {
        return getSlot(slot).getChipTier();
    }

    @Override
    public boolean isSlotStateful(int slot) {
        return getSlot(slot).isStateful();
    }

    @Override
    public com.exotria.createbrasswire.content.tool.SavedChipData createSavedChipData(int slot) {
        return getSlot(slot).createSavedChipData();
    }

    @Override
    public com.exotria.createbrasswire.content.tool.SavedChipData createCopyableChipData(int slot) {
        if (!isSlotOccupied(slot)) {
            return null;
        }
        ChipSlot cs = getSlot(slot);
        CompoundTag cfg = cs.saveToTag();
        cfg.remove("Slot");
        cfg.remove("Connections");
        cfg.remove("CachedInputs");
        cfg.remove("Outputs");
        cfg.remove("GateState");
        return com.exotria.createbrasswire.content.tool.SavedChipData.of(cs.getCatalogEntryId(), cs.label, cfg);
    }

    @Override
    public boolean applyCopiedChipData(int slot, com.exotria.createbrasswire.content.tool.SavedChipData data) {
        if (data == null || data.isEmpty() || !isSlotOccupied(slot)) {
            return false;
        }
        CompoundTag cfg = data.configTagCopy();
        if (cfg.isEmpty() || !cfg.contains("Kind")) {
            return false;
        }
        ChipSlot cs = getSlot(slot);
        ChipSlotKind copiedKind = ChipSlotKind.byName(cfg.getString("Kind"));
        if (cs.getKind() != copiedKind) {
            return false;
        }
        // Preserve existing wire connections while pasting gate/constants/label/button/plate settings
        Map<String, WireConnection> existingConns = new LinkedHashMap<>(cs.slotConnections);
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        cs.loadFromTag(cfg, maxDelay);
        for (Map.Entry<String, WireConnection> entry : existingConns.entrySet()) {
            if (cs.hasInputPort(entry.getKey())) {
                cs.slotConnections.put(entry.getKey(), entry.getValue());
            }
        }
        syncSlotsToGraph();
        syncToClientsImmediate();
        return true;
    }

    @Override
    public void applySavedChipData(int slot, com.exotria.createbrasswire.content.tool.SavedChipData data) {
        if (data == null || data.isEmpty() || !isSlotOccupied(slot)) {
            return;
        }
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        getSlot(slot).applySavedChipData(data, maxDelay);
        syncSlotsToGraph();
        syncToClientsImmediate();
    }

    @Override
    public String getSlotCustomLabel(int slot) {
        return isSlotOccupied(slot) ? getSlot(slot).label : "";
    }

    @Override
    public void setSlotCustomLabel(int slot, String newLabel) {
        if (!isSlotOccupied(slot)) {
            return;
        }
        getSlot(slot).label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
        setChanged();
        syncToClientsImmediate();
    }

    public boolean applyRulerToConstantSlot(int slot, com.exotria.createbrasswire.core.tool.ToolgunRulerMath.Measurement m) {
        if (m == null || !isSlotOccupied(slot)) {
            return false;
        }
        ChipSlot cs = getSlot(slot);
        if (cs.getKind() != ChipSlotKind.CONSTANT) {
            return false;
        }
        cs.constSlots[0] = WireValue.ofVector(m.roundedDelta());
        cs.constSlots[1] = WireValue.ofNumber(m.roundedDistance());
        cs.constSlots[2] = WireValue.ofVector(m.pitchYawVector());
        cs.syncConstOutputs();
        markDirtyAndSchedule(slot);
        syncToClientsImmediate();
        return true;
    }

    @Override
    public boolean onToolgunLink(
            net.minecraft.world.level.Level level,
            BlockPos pos,
            int slot,
            com.exotria.createbrasswire.core.value.TargetRef target,
            Player player
    ) {
        if (target == null || !target.isValid() || !isSlotOccupied(slot)) {
            return false;
        }
        ChipSlot cs = getSlot(slot);
        if (cs.getKind() != ChipSlotKind.CONSTANT) {
            return false;
        }
        cs.constSlots[0] = WireValue.ofTarget(target);
        cs.syncConstOutputs();
        markDirtyAndSchedule(slot);
        syncToClientsImmediate();
        return true;
    }

    /**
     * Exports all occupied 3x3 slots, their configurations, and internal same-block jumpers
     * ({@code sourceOffset == ZERO}) into a portable {@link com.exotria.createbrasswire.content.tool.CircuitBlueprintData}.
     */
    public com.exotria.createbrasswire.content.tool.CircuitBlueprintData exportBoardBlueprint() {
        int mask = getOccupiedMask();
        if (mask == 0) {
            return com.exotria.createbrasswire.content.tool.CircuitBlueprintData.EMPTY;
        }
        List<com.exotria.createbrasswire.core.tool.ChipTier> tiers = new ArrayList<>();
        ListTag slotList = new ListTag();
        int jumperCount = 0;
        String boardName = "";

        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            ChipSlot cs = slots[i];
            if (!cs.isOccupied()) {
                continue;
            }
            tiers.add(cs.getChipTier());
            if (boardName.isEmpty() && !cs.label.isEmpty()) {
                boardName = cs.label;
            }
            CompoundTag t = cs.saveToTag();
            // Strip transient runtime state and external world links; keep only internal same-block jumpers
            t.remove("Connections");
            t.remove("CachedInputs");
            t.remove("Outputs");
            t.remove("GateState");
            Map<String, WireConnection> internalJumpers = com.exotria.createbrasswire.core.tool.CircuitDuplicatorMath
                    .filterInternalJumpers(cs.slotConnections, mask, ChipGridGeometry.MAX_SLOTS);
            if (!internalJumpers.isEmpty()) {
                t.put("Connections", writeConnectionsTag(internalJumpers));
                jumperCount += internalJumpers.size();
            }
            slotList.add(t);
        }

        CompoundTag boardTag = new CompoundTag();
        boardTag.put("Slots", slotList);
        if (boardName.isEmpty()) {
            boardName = tiers.size() + "-Chip Board";
        }
        var cost = com.exotria.createbrasswire.core.tool.CircuitDuplicatorMath.computeCost(tiers, jumperCount);
        return com.exotria.createbrasswire.content.tool.CircuitBlueprintData.of(boardName, boardTag, cost);
    }

    /**
     * Stamps a copied {@link com.exotria.createbrasswire.content.tool.CircuitBlueprintData} onto
     * this freshly placed 3x3 board, restoring all slots, configs, and internal jumpers.
     */
    public boolean importBoardBlueprint(CompoundTag boardTag) {
        if (boardTag == null || !boardTag.contains("Slots", Tag.TAG_LIST)) {
            return false;
        }
        ListTag slotList = boardTag.getList("Slots", Tag.TAG_COMPOUND);
        if (slotList.isEmpty()) {
            return false;
        }
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        for (int i = 0; i < slotList.size(); i++) {
            CompoundTag st = slotList.getCompound(i);
            int idx = ChipGridGeometry.clampSlot(st.getInt("Slot"));
            slots[idx].loadFromTag(st, maxDelay);
        }
        syncSlotsToGraph();
        syncToClientsImmediate();
        return true;
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        initSingleSlot(slot, ChipSlotKind.GATE);
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        return addChipSlot(slot, ChipSlotKind.GATE);
    }

    @Override
    public ItemStack removeChipSlot(int slot) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (!slots[clamped].isOccupied()) {
            return ItemStack.EMPTY;
        }
        ItemStack drop = slots[clamped].createDropItem();
        slots[clamped].clear();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), clamped));
        }
        syncToClientsImmediate();
        return drop;
    }

    @Override
    public ItemStack getDropForSlot(int slot) {
        return getSlot(slot).createDropItem();
    }

    private void syncSlotsToGraph() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost host = LevelWireGraphHost.get(sl);
            for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), i);
                if (slots[i].isOccupied()) {
                    host.engine().registerNode(addr, slots[i]);
                    host.engine().scheduleDirty(addr);
                } else {
                    host.engine().unregisterNode(addr);
                }
            }
        }
    }

    @Override
    public void onLoad() {
        if (level instanceof ServerLevel) {
            // Reset volatile PID runtime accumulators on server chunk/world load so parked
            // airships and machines never lunge from stale integral windup or interrupted step-tests.
            for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
                if (slots[i].isPidGate()) {
                    com.exotria.createbrasswire.core.gate.PidControllerMath.resetVolatileRuntimeState(slots[i].gateState);
                }
            }
        }
        super.onLoad();
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].hasActivePulse()) {
                requestActiveTick();
                break;
            }
        }
    }

    @Override
    public boolean onScheduledActiveTick() {
        boolean anyStillActive = false;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].tickButton()) {
                anyStillActive = true;
            }
        }
        return anyStillActive;
    }

    public boolean toggleButtonMode(int slot) {
        ChipSlot cs = getSlot(slot);
        return cs.isOccupied() && cs.getKind() == ChipSlotKind.BUTTON && cs.toggleButtonMode();
    }

    public boolean pressButton(int slot) {
        ChipSlot cs = getSlot(slot);
        return cs.isOccupied() && cs.getKind() == ChipSlotKind.BUTTON && cs.pressButton();
    }

    public void configureSlot(int slot, String newGateId, Map<String, WireValue> newConstants, String newLabel) {
        getSlot(slot).configureGate(newGateId, newConstants, newLabel);
    }

    public void triggerPidAutoTune(int slot) {
        getSlot(slot).triggerPidAutoTune();
    }

    public void configureConstantSlot(int slot, List<WireValue> values, String newLabel) {
        getSlot(slot).configureConstant(values, newLabel);
    }

    public void configureButtonSlot(
            int slot,
            boolean toggle,
            int pulseTicks,
            double onVal,
            double offVal,
            int colorRgb,
            String newLabel
    ) {
        getSlot(slot).configureButton(toggle, pulseTicks, onVal, offVal, colorRgb, newLabel);
    }

    public void configureLabelPlateSlot(int slot, String iconId, int colorRgb, String newLabel) {
        getSlot(slot).configureLabelPlate(iconId, colorRgb, newLabel);
    }

    // ---- Multi-slot container overrides ----

    @Override
    public int getSlotCount() {
        return ChipGridGeometry.MAX_SLOTS;
    }

    @Override
    public boolean isSlotOccupied(int slot) {
        return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied();
    }

    @Override
    public WireNode getNodeForSlot(int slot) {
        return isSlotOccupied(slot) ? slots[slot] : null;
    }

    @Override
    public SlotVisual getSlotVisual(int slot) {
        return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY;
    }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (isSlotOccupied(slot)) {
            slots[slot].setConnection(inputPortId, connection);
        }
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        return isSlotOccupied(slot) && slots[slot].removeConnection(inputPortId);
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS) {
            slots[slot].removeConnectionInternal(inputPortId);
        }
    }

    @Override
    protected boolean remapSlots(int[] oldToNewSlot) {
        if (com.exotria.createbrasswire.core.port.OffsetTransformUtil.isIdentitySlotRemap(oldToNewSlot)) {
            return false;
        }
        ChipSlot[] relocated = new ChipSlot[ChipGridGeometry.MAX_SLOTS];
        for (int oldIdx = 0; oldIdx < ChipGridGeometry.MAX_SLOTS; oldIdx++) {
            int newIdx = oldToNewSlot[oldIdx];
            ChipSlot cs = slots[oldIdx];
            cs.slotIndex = newIdx;
            com.exotria.createbrasswire.core.port.OffsetTransformUtil.remapSameBlockSourceSlots(cs.slotConnections, oldToNewSlot);
            relocated[newIdx] = cs;
        }
        System.arraycopy(relocated, 0, slots, 0, ChipGridGeometry.MAX_SLOTS);
        registerInHost();
        return true;
    }

    @Override
    protected boolean transformAllSlotConnections(
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.port.GridPos> offsetTransform,
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> centeredVecTransform
    ) {
        boolean changed = false;
        for (ChipSlot cs : slots) {
            if (cs.isOccupied() && com.exotria.createbrasswire.core.port.OffsetTransformUtil.transformConnectionMap(cs.slotConnections, offsetTransform, centeredVecTransform)) {
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public String getInspectTitle(int slot) {
        return getSlot(slot).getInspectTitle();
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        ChipSlot cs = getSlot(slot);
        if (cs.isOccupied()) {
            cs.appendJade(lines);
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].getPorts();
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].evaluate(context);
    }

    @Override
    public String getInspectTitle() {
        return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].getInspectTitle();
    }

    private static PortSpec findPortIn(List<PortSpec> ports, String id, PortDirection dir) {
        for (PortSpec p : ports) {
            if (p.direction() == dir && p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    // ---- Create Clipboard ----

    @Override
    public String getClipboardKey() {
        return "create_brasswire_gate";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        ChipSlot cs = slots[resolveAimedSlot(null)];
        if (cs.getKind() == ChipSlotKind.GATE) {
            tag.putString("GateId", cs.gateId);
            tag.putString("Label", cs.label);
            if (!cs.slotConstants.isEmpty()) {
                tag.put("Constants", writeValueMapTag(cs.slotConstants));
            }
            return true;
        }
        if (cs.getKind() == ChipSlotKind.LABEL_PLATE) {
            tag.putString("PlateIcon", cs.labelPlateIcon.id());
            tag.putInt("PlateRgb", cs.labelPlateColorRgb);
            tag.putString("Label", cs.label);
            return true;
        }
        return false;
    }

    @Override
    public boolean readFromClipboard(
            HolderLookup.Provider registries,
            CompoundTag tag,
            Player player,
            Direction side,
            boolean simulate
    ) {
        int targetSlot = resolveAimedSlot(player);
        if (tag.contains("PlateIcon")) {
            if (slots[targetSlot].getKind() != ChipSlotKind.LABEL_PLATE) {
                return false;
            }
            if (simulate) {
                return true;
            }
            int rgb = tag.contains("PlateRgb")
                    ? tag.getInt("PlateRgb")
                    : com.exotria.createbrasswire.core.port.LabelPlateIcon.DEFAULT_COLOR_RGB;
            configureLabelPlateSlot(targetSlot, tag.getString("PlateIcon"), rgb, tag.getString("Label"));
            return true;
        }
        if (!tag.contains("GateId")) {
            return false;
        }
        String id = tag.getString("GateId");
        if (!GateRegistry.contains(id)) {
            return false;
        }
        if (slots[targetSlot].getKind() != ChipSlotKind.GATE) {
            return false;
        }
        if (simulate) {
            return true;
        }
        Map<String, WireValue> constants = new LinkedHashMap<>();
        readValueMapTag(tag, "Constants", constants);
        configureSlot(targetSlot, id, constants, tag.getString("Label"));
        return true;
    }

    // ---- NBT persistence ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag slotList = new ListTag();
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied()) {
                slotList.add(slots[i].saveToTag());
            }
        }
        tag.put("Slots", slotList);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag slotList = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < slotList.size(); i++) {
                CompoundTag st = slotList.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) {
                    slots[idx].loadFromTag(st, maxDelay);
                }
            }
        } else if (tag.contains("GateId")) {
            // Backwards compatibility with v0.1.0 worlds
            slots[4].loadFromTag(tag, maxDelay);
        }
        if (getOccupiedMask() == 0) {
            slots[4].resetAs(ChipSlotKind.GATE);
        }
    }
}

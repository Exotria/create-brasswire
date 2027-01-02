package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.api.IToolgunLinkable;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.gate.module.ButtonSlotModule;
import com.exotria.createbrasswire.content.gate.module.ChipModuleHost;
import com.exotria.createbrasswire.content.gate.module.ChipSlotModule;
import com.exotria.createbrasswire.content.gate.module.ConstantSlotModule;
import com.exotria.createbrasswire.content.gate.module.GateSlotModule;
import com.exotria.createbrasswire.content.gate.module.IndicatorSlotModule;
import com.exotria.createbrasswire.content.gate.module.LabelPlateSlotModule;
import com.exotria.createbrasswire.content.gate.module.RedstoneBridgeSlotModule;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.content.tool.CircuitBlueprintData;
import com.exotria.createbrasswire.content.tool.SavedChipData;
import com.exotria.createbrasswire.content.analog.IAnalogControlHost;
import com.exotria.createbrasswire.content.analog.IAnalogControlSlot;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig;
import com.exotria.createbrasswire.core.gate.PidControllerMath;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.LabelPlateIcon;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.CircuitDuplicatorMath;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.tool.ToolgunRulerMath;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * 3x3 multi-slot circuit surface block entity hosting up to 9 independent polymorphic
 * {@link ChipSlotModule} instances in a single blockspace.
 *
 * <p>{@link ChipSlot} owns shared wiring maps and delegates per-kind behavior, NBT, Clipboard,
 * Jade, and evaluation cleanly to its active {@link ChipSlotModule}.
 */
public class WireGateBlockEntity extends AbstractWireBlockEntity
        implements ClipboardCloneable, IToolgunLinkable, com.exotria.createbrasswire.content.fx.IFxEmitterHost, IAnalogControlHost {

    private final class BoardModuleHost implements ChipModuleHost {
        @Override
        @Nullable
        public Level hostLevel() {
            return level;
        }

        @Override
        public BlockPos hostPos() {
            return worldPosition;
        }

        @Override
        @Nullable
        public BlockState hostBlockState() {
            return getBlockState();
        }

        @Override
        public int occupiedSlotCount() {
            return getOccupiedCount();
        }

        @Override
        public String getSlotLabel(int slotIndex) {
            return getSlot(slotIndex).label;
        }

        @Override
        public void setSlotLabelInternal(int slotIndex, String sanitizedLabel) {
            getSlot(slotIndex).label = ModuleConfigPolicy.sanitizeLabel(sanitizedLabel);
        }

        @Override
        public boolean setSlotOutput(int slotIndex, String portId, WireValue newValue) {
            return getSlot(slotIndex).setOutput(portId, newValue);
        }

        @Override
        public WireValue getSlotOutput(int slotIndex, String portId) {
            return getSlot(slotIndex).getOutputValue(portId);
        }

        @Override
        public Map<String, WireValue> getSlotConstantOverrides(int slotIndex) {
            return getSlot(slotIndex).getConstantOverrides();
        }

        @Override
        public void replaceConstantsAndPrunePorts(
                int slotIndex,
                @Nullable Map<String, WireValue> newConstants,
                List<PortSpec> validPorts,
                boolean clearOutputsAndPruneConnections
        ) {
            ChipSlot cs = getSlot(slotIndex);
            if (clearOutputsAndPruneConnections) {
                cs.slotOutputs.clear();
                cs.slotConnections.keySet().removeIf(portId -> findPortIn(validPorts, portId, PortDirection.INPUT) == null);
                cs.slotCachedInputs.keySet().removeIf(portId -> findPortIn(validPorts, portId, PortDirection.INPUT) == null);
                invalidateWireCapability();
            }
            cs.slotConstants.clear();
            if (newConstants != null) {
                for (Map.Entry<String, WireValue> e : newConstants.entrySet()) {
                    if (findPortIn(validPorts, e.getKey(), PortDirection.INPUT) != null && e.getValue() != null) {
                        cs.slotConstants.put(e.getKey(), e.getValue());
                    }
                }
            }
        }

        @Override
        public void notifyPortsChanged() {
            invalidateWireCapability();
        }

        @Override
        public void markPersistenceDirty() {
            setChanged();
        }

        @Override
        public void syncVisualsThrottled() {
            WireGateBlockEntity.this.syncVisualThrottled();
        }

        @Override
        public void syncClientsImmediate() {
            WireGateBlockEntity.this.syncToClientsImmediate();
        }

        @Override
        public void registerAndScheduleSlot(int slotIndex) {
            registerInHost();
            markDirtyAndSchedule(slotIndex);
        }

        @Override
        public void notifySlotOutputsChanged(int slotIndex) {
            notifyOutputsChanged(slotIndex);
        }

        @Override
        public void requestHostActiveTick() {
            requestActiveTick();
        }

        @Override
        public void refreshHostPollSchedule() {
            refreshPollSchedule();
        }

        @Override
        public void notifyHostRedstoneNeighbors(boolean allSides) {
            notifyRedstoneNeighbors(allSides);
        }

        @Override
        public boolean hasSlotInputConnection(int slotIndex, String portId) {
            return ModuleConfigPolicy.isValidSlotIndex(slotIndex, ChipGridGeometry.MAX_SLOTS)
                    && slots[slotIndex].slotConnections.containsKey(portId);
        }

        @Override
        public int maxDelayTicks() {
            return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        }

        @Override
        public int maxStringLength() {
            return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024;
        }

        @Override
        public int redstoneMinTransitionTicks() {
            return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.redstoneMinTransitionTicks.get() : 2;
        }

        @Override
        public boolean allowAllParticlesInSurvival() {
            return BrasswireConfig.SERVER_SPEC.isLoaded() && BrasswireConfig.SERVER.fxAllowAllParticlesInSurvival.get();
        }
    }

    public final class ChipSlot implements WireNode {
        private int slotIndex;
        private boolean occupied = false;
        private String label = "";
        private ChipSlotModule module = ChipSlotModule.create(ChipSlotKind.GATE);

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

        public ChipSlotModule getModule() {
            return module;
        }

        public ChipSlotKind getKind() {
            return module.kind();
        }

        public String getLabel() {
            return label;
        }

        public Map<String, WireValue> getConstantOverrides() {
            return Collections.unmodifiableMap(slotConstants);
        }

        // ---- Backwards-compatible typed delegating getters for existing screens/renderers ----

        public String getGateId() {
            return module instanceof GateSlotModule gm ? gm.getGateId() : com.exotria.createbrasswire.core.gate.GateRegistry.DEFAULT_GATE_ID;
        }

        public WireGateOp getGateOp() {
            return module instanceof GateSlotModule gm ? gm.getGateOp() : com.exotria.createbrasswire.core.gate.GateRegistry.get(com.exotria.createbrasswire.core.gate.GateRegistry.DEFAULT_GATE_ID);
        }

        public WireValue getConstantSlot(int idx) {
            return module instanceof ConstantSlotModule cm ? cm.getConstantSlot(idx) : WireValue.ZERO;
        }

        public boolean isButtonToggle() {
            return module instanceof ButtonSlotModule bm && bm.isToggle();
        }

        public boolean isButtonActive() {
            return module instanceof ButtonSlotModule bm && bm.isActive();
        }

        public int getButtonPulseDuration() {
            return module instanceof ButtonSlotModule bm ? bm.getPulseDuration() : 10;
        }

        public double getButtonOnValue() {
            return module instanceof ButtonSlotModule bm ? bm.getOnValue() : 1.0;
        }

        public double getButtonOffValue() {
            return module instanceof ButtonSlotModule bm ? bm.getOffValue() : 0.0;
        }

        public int getButtonColorRgb() {
            return module instanceof ButtonSlotModule bm ? bm.getColorRgb() : 0xE11D48;
        }

        public com.exotria.createbrasswire.core.analog.ControlHardwareModifiers getButtonHardwareModifiers() {
            return module instanceof ButtonSlotModule bm
                    ? bm.getHardwareModifiers()
                    : com.exotria.createbrasswire.core.analog.ControlHardwareModifiers.NONE;
        }

        public boolean isButtonGuardOpen() {
            return module instanceof ButtonSlotModule bm && bm.isGuardOpen();
        }

        public WireValue getIndicatorValue() {
            return module instanceof IndicatorSlotModule im ? im.getIndicatorValue() : WireValue.ZERO;
        }

        public int getIndicatorTint() {
            return module instanceof IndicatorSlotModule im ? im.getIndicatorTint() : WireColor.DEFAULT_INDICATOR_RGB;
        }

        public LabelPlateIcon getLabelPlateIcon() {
            return module instanceof LabelPlateSlotModule lm ? lm.getIcon() : LabelPlateIcon.TEXT;
        }

        public int getLabelPlateColorRgb() {
            return module instanceof LabelPlateSlotModule lm ? lm.getColorRgb() : LabelPlateIcon.DEFAULT_COLOR_RGB;
        }

        public RedstoneBridgeBlockEntity.DirectionMode getRedstoneDirectionMode() {
            return module instanceof RedstoneBridgeSlotModule rm
                    ? rm.getDirectionMode()
                    : RedstoneBridgeBlockEntity.DirectionMode.DIRECTIONAL_SPLIT;
        }

        public boolean isRedstoneComparatorMode() {
            return module instanceof RedstoneBridgeSlotModule rm && rm.isComparatorMode();
        }

        public boolean isRedstoneStrongPower() {
            return module instanceof RedstoneBridgeSlotModule rm && rm.isStrongPower();
        }

        public int getRedstoneInputSidesMask() {
            return module instanceof RedstoneBridgeSlotModule rm ? rm.getInputSidesMask() : RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK;
        }

        public int getRedstoneOutputSidesMask() {
            return module instanceof RedstoneBridgeSlotModule rm ? rm.getOutputSidesMask() : RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK;
        }

        public AnalogScaler getRedstoneInputScaler() {
            return module instanceof RedstoneBridgeSlotModule rm ? rm.getInputScaler() : AnalogScaler.DEFAULT_RAW_EXACT;
        }

        public AnalogScaler getRedstoneOutputScaler() {
            return module instanceof RedstoneBridgeSlotModule rm ? rm.getOutputScaler() : AnalogScaler.DEFAULT_RAW;
        }

        public int getRedstoneLastInputStrength() {
            return module instanceof RedstoneBridgeSlotModule rm ? rm.getLastInputStrength() : 0;
        }

        public int getRedstoneEmittedStrength() {
            return module instanceof RedstoneBridgeSlotModule rm ? rm.getEmittedStrength() : 0;
        }

        public boolean isPidGate() {
            return occupied && module instanceof GateSlotModule gm && gm.isPidGate();
        }

        public double getPidNeedleNormalized() {
            return (occupied && module instanceof GateSlotModule gm) ? gm.getPidNeedleNormalized() : 0.0;
        }

        public boolean isPidSaturated() {
            return occupied && module instanceof GateSlotModule gm && gm.isPidSaturated();
        }

        public PidControllerMath.TuneStatus getPidTuneStatus() {
            return (occupied && module instanceof GateSlotModule gm) ? gm.getPidTuneStatus() : PidControllerMath.TuneStatus.IDLE;
        }

        public double getPidSuggestedKp() {
            return (occupied && module instanceof GateSlotModule gm) ? gm.getPidSuggestedKp() : 0.0;
        }

        public double getPidSuggestedKi() {
            return (occupied && module instanceof GateSlotModule gm) ? gm.getPidSuggestedKi() : 0.0;
        }

        public double getPidSuggestedKd() {
            return (occupied && module instanceof GateSlotModule gm) ? gm.getPidSuggestedKd() : 0.0;
        }

        public void triggerPidAutoTune() {
            if (occupied && module instanceof GateSlotModule gm) {
                gm.triggerPidAutoTune(moduleHost, slotIndex);
            }
        }

        // ---- Lifecycle & state mutation ----

        void resetAs(ChipSlotKind newKind) {
            clear();
            this.occupied = true;
            this.module = ChipSlotModule.create(newKind);
            this.module.onInitDefaults(moduleHost, slotIndex);
        }

        void clear() {
            occupied = false;
            label = "";
            module = ChipSlotModule.create(ChipSlotKind.GATE);
            slotConnections.clear();
            slotCachedInputs.clear();
            slotConstants.clear();
            slotOutputs.clear();
        }

        public SlotVisual toVisual() {
            return occupied ? module.toVisual() : SlotVisual.EMPTY;
        }

        public ChipTier getChipTier() {
            return module.chipTier();
        }

        public String getCatalogEntryId() {
            return module.catalogEntryId();
        }

        public boolean isStateful() {
            return occupied && module.isStateful(label, slotConstants);
        }

        public SavedChipData createSavedChipData() {
            if (!occupied || !isStateful()) {
                return null;
            }
            CompoundTag cfg = buildCleanConfigTag();
            return SavedChipData.of(getCatalogEntryId(), label, cfg);
        }

        CompoundTag buildCleanConfigTag() {
            CompoundTag cfg = saveToTag(false);
            // Strip world-specific wire links & live transient caches so preserved/copied chips re-place cleanly
            cfg.remove("Slot");
            cfg.remove("Connections");
            cfg.remove("CachedInputs");
            cfg.remove("Outputs");
            module.stripTransientSavedChipKeys(cfg);
            return cfg;
        }

        void applySavedChipData(SavedChipData data) {
            if (data == null || data.isEmpty()) {
                return;
            }
            CompoundTag cfg = data.configTagCopy();
            if (!cfg.isEmpty()) {
                inferLegacyKindIfMissing(cfg);
                loadFromTag(cfg);
            } else if (!data.label().isEmpty()) {
                this.label = ModuleConfigPolicy.sanitizeLabel(data.label());
            }
        }

        public ItemStack createDropItem() {
            if (!occupied) {
                return ItemStack.EMPTY;
            }
            if (!module.hasDedicatedBlockItem()) {
                SavedChipData saved = createSavedChipData();
                if (saved != null && !saved.isEmpty()) {
                    ItemStack preserved = new ItemStack(module.dropItem());
                    preserved.set(ModDataComponents.SAVED_CHIP_CONFIG.get(), saved);
                    if (module instanceof com.exotria.createbrasswire.content.gate.module.ManifestChipSlotModule mm
                            && !mm.getCompiledManifest().isEmpty()) {
                        preserved.set(ModDataComponents.COMPILED_MANIFEST.get(), mm.getCompiledManifest());
                    }
                    return preserved;
                }
                return new ItemStack(com.exotria.createbrasswire.content.tool.ToolgunMagazine.blankChipItem(module.chipTier()));
            }
            ItemStack stack = new ItemStack(module.dropItem());
            SavedChipData saved = createSavedChipData();
            if (saved != null && !saved.isEmpty()) {
                stack.set(ModDataComponents.SAVED_CHIP_CONFIG.get(), saved);
            }
            if (module instanceof com.exotria.createbrasswire.content.gate.module.ManifestChipSlotModule mm
                    && !mm.getCompiledManifest().isEmpty()) {
                stack.set(ModDataComponents.COMPILED_MANIFEST.get(), mm.getCompiledManifest());
            }
            return stack;
        }

        @Override
        public List<PortSpec> getPorts() {
            return module.getPorts();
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

        boolean setOutput(String portId, WireValue newValue) {
            WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
            WireValue prev = slotOutputs.put(portId, sanitized);
            return !Objects.equals(prev, sanitized);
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
            return occupied && module.evaluate(moduleHost, slotIndex, context);
        }

        int requiredPollIntervalTicks() {
            return occupied ? module.requiredPollIntervalTicks(moduleHost) : 0;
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
            return module.formatInspectTitle(slotPrefix, label);
        }

        public void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            module.appendJade(moduleHost, slotIndex, slotTag, label, lines);
        }

        CompoundTag saveToTag() {
            return saveToTag(false);
        }

        CompoundTag saveToTag(boolean clientSync) {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            t.putString("Kind", module.kind().serializedName());
            if (!label.isEmpty()) {
                t.putString("Label", label);
            }
            module.saveModuleNbt(t, clientSync);
            if (!slotConnections.isEmpty()) {
                t.put("Connections", writeConnectionsTag(slotConnections));
            }
            if (!slotConstants.isEmpty()) {
                t.put("Constants", writeValueMapTag(slotConstants));
            }
            if (!clientSync) {
                if (!slotCachedInputs.isEmpty()) {
                    t.put("CachedInputs", writeValueMapTag(slotCachedInputs));
                }
                if (!slotOutputs.isEmpty()) {
                    t.put("Outputs", writeValueMapTag(slotOutputs));
                }
            }
            return t;
        }

        void loadFromTag(CompoundTag t) {
            clear();
            occupied = true;
            ChipSlotKind loadedKind = ChipSlotKind.byName(t.getString("Kind"));
            module = ChipSlotModule.create(loadedKind);
            label = t.getString("Label");
            module.loadModuleNbt(moduleHost, slotIndex, t);
            readConnectionsTag(t, "Connections", slotConnections);
            readValueMapTag(t, "CachedInputs", slotCachedInputs);
            readValueMapTag(t, "Constants", slotConstants);
            readValueMapTag(t, "Outputs", slotOutputs);
        }
    }

    private final BoardModuleHost moduleHost = new BoardModuleHost();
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

    /** Wakes the board's active tick scheduler for event-driven modules such as Pod / Seat Controllers. */
    public void wakeSlot(int slot) {
        if (ModuleConfigPolicy.isValidSlotIndex(slot, ChipGridGeometry.MAX_SLOTS) && slots[slot].isOccupied()) {
            requestActiveTick();
        }
    }

    /** Applies a validated generic {@code ModuleConfigPayload} update to the specified slot. */
    public boolean applyClientModuleConfig(int slot, String moduleId, CompoundTag config, ServerPlayer sender) {
        if (!ModuleConfigPolicy.isValidSlotIndex(slot, ChipGridGeometry.MAX_SLOTS)) {
            return false;
        }
        ChipSlot cs = slots[slot];
        if (!cs.isOccupied() || config == null) {
            return false;
        }
        if (!ModuleConfigPolicy.matchesSlotModule(cs.module.moduleId(), moduleId)) {
            return false;
        }
        return cs.module.applyClientConfig(moduleHost, slot, config, sender);
    }

    // ---- IAnalogControlHost (delegates to polymorphic IAnalogControlSlot modules) ----

    @Nullable
    private IAnalogControlSlot getAnalogSlot(int slot) {
        if (!ModuleConfigPolicy.isValidSlotIndex(slot, ChipGridGeometry.MAX_SLOTS)) {
            return null;
        }
        ChipSlot cs = slots[slot];
        if (!cs.isOccupied() || !(cs.module instanceof IAnalogControlSlot analogSlot)) {
            return null;
        }
        return analogSlot;
    }

    @Override
    public boolean isAnalogControlSlot(int slot) {
        return getAnalogSlot(slot) != null;
    }

    @Override
    @Nullable
    public AnalogControlSpec getAnalogControlSpec(int slot) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        return analog != null ? analog.getAnalogSpec(moduleHost, slot) : null;
    }

    @Override
    public double getAnalogControlValue(int slot) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        return analog != null ? analog.getAnalogValue() : 0.0;
    }

    @Override
    public boolean isAnalogControlLocked(int slot) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        return analog != null && analog.isAnalogLocked();
    }

    @Override
    public void setAnalogControlValue(int slot, double value, boolean isDragRelease, @Nullable ServerPlayer sender) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        if (analog != null && !analog.isAnalogLocked()) {
            analog.setAnalogValue(moduleHost, slot, value, isDragRelease, sender);
        }
    }

    @Override
    public void setClientDragPreview(int slot, double value) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        if (analog != null && !analog.isAnalogLocked()) {
            SlotVisual before = slots[slot].toVisual();
            analog.setClientDragPreview(moduleHost, slot, value);
            if (level != null && level.isClientSide && !before.equals(slots[slot].toVisual())) {
                refreshClientModel();
            }
        }
    }

    @Override
    public com.exotria.createbrasswire.core.analog.ControlHardwareModifiers getAnalogHardwareModifiers(int slot) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        return analog != null
                ? analog.getHardwareModifiers()
                : com.exotria.createbrasswire.core.analog.ControlHardwareModifiers.NONE;
    }

    @Override
    public boolean isAnalogGuardClosed(int slot) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        return analog != null && analog.isGuardClosed();
    }

    @Override
    public boolean applyAnalogControlConfig(
            int slot,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            @Nullable ServerPlayer sender
    ) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        if (analog == null) {
            return false;
        }
        return analog.applyAnalogConfig(moduleHost, slot, min, max, step, defaultValue, centerDetent, label, sender);
    }

    @Override
    public boolean applyAnalogControlConfig(
            int slot,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            com.exotria.createbrasswire.core.analog.ControlHardwareModifiers modifiers,
            @Nullable ServerPlayer sender
    ) {
        IAnalogControlSlot analog = getAnalogSlot(slot);
        if (analog == null) {
            return false;
        }
        return analog.applyAnalogConfig(
                moduleHost, slot, min, max, step, defaultValue, centerDetent, label, modifiers, sender);
    }

    /** Delegates direct block activation (guard flip, keyed lock, button press) to the slot module. */
    public net.minecraft.world.InteractionResult activateSlotModule(int slot, Player player) {
        if (!ModuleConfigPolicy.isValidSlotIndex(slot, ChipGridGeometry.MAX_SLOTS) || !slots[slot].isOccupied()) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        return slots[slot].module.onActivate(moduleHost, slot, player);
    }

    public void initSingleSlot(int slot, ChipSlotKind kind) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        slots[clamped].resetAs(kind);
        syncSlotsToGraph();
        slots[clamped].module.onAddedToBoard(moduleHost, clamped);
        syncToClientsImmediate();
    }

    public void initSingleSlotWithGate(int slot, String gateId) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        slots[clamped].resetAs(ChipSlotKind.GATE);
        if (slots[clamped].module instanceof GateSlotModule gm) {
            gm.setGateIdDirect(gateId);
        }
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
        slots[clamped].module.onAddedToBoard(moduleHost, clamped);
        syncToClientsImmediate();
        return true;
    }

    public boolean addGateSlot(int slot, String gateId) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) {
            return false;
        }
        slots[clamped].resetAs(ChipSlotKind.GATE);
        if (slots[clamped].module instanceof GateSlotModule gm) {
            gm.setGateIdDirect(gateId);
        }
        syncSlotsToGraph();
        syncToClientsImmediate();
        return true;
    }

    @Override
    public ChipTier getSlotChipTier(int slot) {
        return getSlot(slot).getChipTier();
    }

    @Override
    public boolean isSlotStateful(int slot) {
        return getSlot(slot).isStateful();
    }

    @Override
    public SavedChipData createSavedChipData(int slot) {
        return getSlot(slot).createSavedChipData();
    }

    @Override
    public SavedChipData createCopyableChipData(int slot) {
        if (!isSlotOccupied(slot)) {
            return null;
        }
        ChipSlot cs = getSlot(slot);
        return SavedChipData.of(cs.getCatalogEntryId(), cs.label, cs.buildCleanConfigTag());
    }

    @Override
    public boolean applyCopiedChipData(int slot, SavedChipData data) {
        if (data == null || data.isEmpty() || !isSlotOccupied(slot)) {
            return false;
        }
        CompoundTag cfg = data.configTagCopy();
        if (cfg.isEmpty()) {
            return false;
        }
        inferLegacyKindIfMissing(cfg);
        if (!cfg.contains("Kind")) {
            return false;
        }
        ChipSlot cs = getSlot(slot);
        ChipSlotKind copiedKind = ChipSlotKind.byName(cfg.getString("Kind"));
        if (cs.getKind() != copiedKind) {
            return false;
        }
        // Preserve existing wire connections while pasting copied module settings
        Map<String, WireConnection> existingConns = new LinkedHashMap<>(cs.slotConnections);
        cs.loadFromTag(cfg);
        for (Map.Entry<String, WireConnection> entry : existingConns.entrySet()) {
            if (cs.hasInputPort(entry.getKey())) {
                cs.slotConnections.put(entry.getKey(), entry.getValue());
            }
        }
        syncSlotsToGraph();
        cs.module.onAddedToBoard(moduleHost, slot);
        if (cs.module.isRedstoneBridge()) {
            notifyRedstoneNeighbors(true);
        }
        syncToClientsImmediate();
        return true;
    }

    @Override
    public void applySavedChipData(int slot, SavedChipData data) {
        if (data == null || data.isEmpty() || !isSlotOccupied(slot)) {
            return;
        }
        ChipSlot cs = getSlot(slot);
        cs.applySavedChipData(data);
        syncSlotsToGraph();
        cs.module.onAddedToBoard(moduleHost, slot);
        if (cs.module.isRedstoneBridge()) {
            notifyRedstoneNeighbors(true);
        }
        syncToClientsImmediate();
    }

    private static void inferLegacyKindIfMissing(CompoundTag cfg) {
        if (cfg.contains("Kind")) {
            return;
        }
        if (cfg.contains("DirMode")) {
            cfg.putString("Kind", ChipSlotKind.REDSTONE_BRIDGE.serializedName());
        } else if (cfg.contains("Mode")) {
            cfg.putString("Kind", ChipSlotKind.FX_EMITTER.serializedName());
        } else if (cfg.contains("BlocksPerSec")) {
            cfg.putString("Kind", ChipSlotKind.SABLE_VEHICLE_SENSOR.serializedName());
        }
    }

    // ---- IFxEmitterHost ----

    @Override
    public boolean hasAnyFxEmitter() {
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied() && slots[i].module instanceof com.exotria.createbrasswire.content.gate.module.FxEmitterSlotModule) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Nullable
    public com.exotria.createbrasswire.content.fx.IFxEmitterHost.SlotView getFxSlotView(int slot) {
        if (slot < 0 || slot >= ChipGridGeometry.MAX_SLOTS) {
            return null;
        }
        ChipSlot cs = slots[slot];
        if (cs.isOccupied() && cs.module instanceof com.exotria.createbrasswire.content.gate.module.FxEmitterSlotModule fxm) {
            return fxm.toSlotView(cs.label);
        }
        return null;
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
        getSlot(slot).label = ModuleConfigPolicy.sanitizeLabel(newLabel);
        setChanged();
        syncToClientsImmediate();
    }

    public boolean applyRulerToConstantSlot(int slot, ToolgunRulerMath.Measurement m) {
        return isSlotOccupied(slot) && getSlot(slot).module.applyRulerMeasurement(moduleHost, slot, m);
    }

    @Override
    public boolean onToolgunLink(Level level, BlockPos pos, int slot, TargetRef target, Player player) {
        return isSlotOccupied(slot) && getSlot(slot).module.onToolgunLink(moduleHost, slot, target, player);
    }

    /**
     * Exports all occupied 3x3 slots, their configurations, and internal same-block jumpers
     * ({@code sourceOffset == ZERO}) into a portable {@link CircuitBlueprintData}.
     */
    public CircuitBlueprintData exportBoardBlueprint() {
        int mask = getOccupiedMask();
        if (mask == 0) {
            return CircuitBlueprintData.EMPTY;
        }
        List<ChipTier> tiers = new ArrayList<>();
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
            CompoundTag t = cs.saveToTag(false);
            // Strip transient runtime state and external world links; keep only internal same-block jumpers
            t.remove("Connections");
            t.remove("CachedInputs");
            t.remove("Outputs");
            cs.module.stripTransientSavedChipKeys(t);
            Map<String, WireConnection> internalJumpers = CircuitDuplicatorMath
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
        var cost = CircuitDuplicatorMath.computeCost(tiers, jumperCount);
        return CircuitBlueprintData.of(boardName, boardTag, cost);
    }

    /**
     * Stamps a copied {@link CircuitBlueprintData} onto this freshly placed 3x3 board, restoring
     * all slots, configs, and internal jumpers.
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
        for (int i = 0; i < slotList.size(); i++) {
            CompoundTag st = slotList.getCompound(i);
            int idx = ChipGridGeometry.clampSlot(st.getInt("Slot"));
            slots[idx].loadFromTag(st);
        }
        syncSlotsToGraph();
        boolean anyBridge = false;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied()) {
                slots[i].module.onAddedToBoard(moduleHost, i);
                if (slots[i].module.isRedstoneBridge()) {
                    anyBridge = true;
                }
            }
        }
        if (anyBridge) {
            notifyRedstoneNeighbors(true);
        }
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
        ChipSlotModule removedModule = slots[clamped].module;
        ItemStack drop = slots[clamped].createDropItem();
        slots[clamped].clear();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), clamped));
        }
        removedModule.onRemovedFromBoard(moduleHost, clamped);
        invalidateWireCapability();
        syncToClientsImmediate();
        return drop;
    }

    /** Drops any physical slotted items held inside 3x3 modules (e.g., Cam-Drum Sequencer punchcard cartridge) on block break. */
    public void dropExtraSlotContents() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (int i = 0; i < slots.length; i++) {
            if (slots[i].isOccupied() && slots[i].module instanceof com.exotria.createbrasswire.content.gate.module.CamSequencerSlotModule cam) {
                cam.dropCartridgeIfPresent(level, worldPosition);
            }
        }
    }

    @Override
    public ItemStack getDropForSlot(int slot) {
        return getSlot(slot).createDropItem();
    }

    @Override
    public ItemStack getCloneItemForSlot(int slot) {
        ChipSlot cs = getSlot(slot);
        if (!cs.isOccupied()) {
            return ItemStack.EMPTY;
        }
        if (!cs.module.hasDedicatedBlockItem()) {
            ItemStack picked = new ItemStack(cs.module.dropItem());
            SavedChipData saved = createCopyableChipData(slot);
            if (saved != null && !saved.isEmpty()) {
                picked.set(ModDataComponents.SAVED_CHIP_CONFIG.get(), saved);
            }
            return picked;
        }
        return cs.createDropItem();
    }

    private void syncSlotsToGraph() {
        invalidateWireCapability();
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
            for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
                if (slots[i].isOccupied()) {
                    slots[i].module.onServerLoad(moduleHost, i);
                }
            }
        }
        super.onLoad();
        if (level != null && !level.isClientSide) {
            refreshPollSchedule();
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel) {
            for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
                if (slots[i].isOccupied()) {
                    slots[i].module.onServerUnload(moduleHost, i);
                }
            }
        }
        super.setRemoved();
    }

    @Override
    public boolean onScheduledActiveTick() {
        boolean anyStillActive = false;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied() && slots[i].module.onActiveTick(moduleHost, i)) {
                anyStillActive = true;
            }
        }
        return anyStillActive;
    }

    @Override
    public void onScheduledPoll(long gameTime) {
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied() && slots[i].requiredPollIntervalTicks() > 0) {
                slots[i].module.onScheduledPoll(moduleHost, i, gameTime);
            }
        }
    }

    private void refreshPollSchedule() {
        if (level == null || level.isClientSide) {
            return;
        }
        int minInterval = 0;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            int interval = slots[i].requiredPollIntervalTicks();
            if (interval > 0 && (minInterval == 0 || interval < minInterval)) {
                minInterval = interval;
            }
        }
        if (minInterval > 0) {
            registerScheduledPoll(minInterval);
        } else {
            unregisterScheduledPoll();
        }
    }

    // ---- Board-level Analog Redstone Bridge aggregation (strongest signal wins) ----

    public boolean hasAnyRedstoneBridge() {
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied() && slots[i].module.isRedstoneBridge()) {
                return true;
            }
        }
        return false;
    }

    public boolean canConnectRedstoneOnSide(BlockState state, Direction querySide) {
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied() && slots[i].module.canConnectRedstoneOnSide(state, querySide)) {
                return true;
            }
        }
        return false;
    }

    public int getEmittedSignal(BlockState state, Direction querySide) {
        int max = 0;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied()) {
                max = RedstoneSideConfig.combineStrongestSignal(
                        max, slots[i].module.getRedstoneEmittedSignal(state, querySide));
            }
        }
        return max;
    }

    public int getEmittedDirectSignal(BlockState state, Direction querySide) {
        int max = 0;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied() && slots[i].module.isRedstoneStrongPower()) {
                max = RedstoneSideConfig.combineStrongestSignal(
                        max, slots[i].module.getRedstoneEmittedSignal(state, querySide));
            }
        }
        return max;
    }

    public void pollRedstoneInput() {
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied() && slots[i].module.isRedstoneBridge()) {
                slots[i].module.pollRedstoneInput(moduleHost, i);
            }
        }
    }

    private void notifyRedstoneNeighbors(boolean allSides) {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        level.updateNeighborsAt(worldPosition, state.getBlock());
        boolean anyStrong = false;
        int combinedOutMask = allSides ? RedstoneSideConfig.MASK_ALL : RedstoneSideConfig.MASK_NONE;
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            ChipSlot cs = slots[i];
            if (cs.isOccupied() && cs.module.isRedstoneBridge()) {
                if (cs.module.isRedstoneStrongPower()) {
                    anyStrong = true;
                }
                combinedOutMask |= cs.module.redstoneActiveOutputSidesMask();
            }
        }
        for (RedstoneSideConfig.RelativeSide rel : RedstoneSideConfig.RelativeSide.values()) {
            if (!RedstoneSideConfig.hasSide(combinedOutMask, rel)) {
                continue;
            }
            Direction dir = RedstoneBridgeBlockEntity.resolveWorldDirection(state, rel);
            BlockPos adj = worldPosition.relative(dir);
            if (level.isLoaded(adj)) {
                level.neighborChanged(adj, state.getBlock(), worldPosition);
                if (anyStrong || allSides) {
                    level.updateNeighborsAt(adj, state.getBlock());
                }
            }
        }
    }

    // ---- Backwards-compatible typed configuration entrypoints ----

    public boolean toggleButtonMode(int slot) {
        ChipSlot cs = getSlot(slot);
        return cs.isOccupied() && cs.module instanceof ButtonSlotModule bm && bm.toggleMode(moduleHost, slot);
    }

    public boolean pressButton(int slot) {
        ChipSlot cs = getSlot(slot);
        return cs.isOccupied() && cs.module instanceof ButtonSlotModule bm && bm.press(moduleHost, slot);
    }

    public void configureSlot(int slot, String newGateId, Map<String, WireValue> newConstants, String newLabel) {
        ChipSlot cs = getSlot(slot);
        if (cs.isOccupied() && cs.module instanceof GateSlotModule gm) {
            gm.configure(moduleHost, slot, newGateId, newConstants, newLabel);
        }
    }

    public void triggerPidAutoTune(int slot) {
        getSlot(slot).triggerPidAutoTune();
    }

    public void configureConstantSlot(int slot, List<WireValue> values, String newLabel) {
        ChipSlot cs = getSlot(slot);
        if (cs.isOccupied() && cs.module instanceof ConstantSlotModule cm) {
            cm.configure(moduleHost, slot, values, newLabel);
        }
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
        ChipSlot cs = getSlot(slot);
        if (cs.isOccupied() && cs.module instanceof ButtonSlotModule bm) {
            bm.configure(moduleHost, slot, toggle, pulseTicks, onVal, offVal, colorRgb, newLabel);
        }
    }

    public void configureLabelPlateSlot(int slot, String iconId, int colorRgb, String newLabel) {
        ChipSlot cs = getSlot(slot);
        if (cs.isOccupied() && cs.module instanceof LabelPlateSlotModule lm) {
            lm.configure(moduleHost, slot, iconId, colorRgb, newLabel);
        }
    }

    public void configureRedstoneBridgeSlot(
            int slot,
            RedstoneBridgeBlockEntity.DirectionMode mode,
            boolean comparator,
            boolean strong,
            int inputSidesMask,
            int outputSidesMask,
            AnalogScaler inScaler,
            AnalogScaler outScaler,
            String newLabel
    ) {
        ChipSlot cs = getSlot(slot);
        if (cs.isOccupied() && cs.module instanceof RedstoneBridgeSlotModule rm) {
            rm.configure(moduleHost, slot, mode, comparator, strong, inputSidesMask, outputSidesMask, inScaler, outScaler, newLabel);
        }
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
        if (OffsetTransformUtil.isIdentitySlotRemap(oldToNewSlot)) {
            return false;
        }
        ChipSlot[] relocated = new ChipSlot[ChipGridGeometry.MAX_SLOTS];
        for (int oldIdx = 0; oldIdx < ChipGridGeometry.MAX_SLOTS; oldIdx++) {
            int newIdx = oldToNewSlot[oldIdx];
            ChipSlot cs = slots[oldIdx];
            cs.slotIndex = newIdx;
            OffsetTransformUtil.remapSameBlockSourceSlots(cs.slotConnections, oldToNewSlot);
            relocated[newIdx] = cs;
        }
        System.arraycopy(relocated, 0, slots, 0, ChipGridGeometry.MAX_SLOTS);
        invalidateWireCapability();
        registerInHost();
        return true;
    }

    @Override
    protected boolean transformAllSlotConnections(
            UnaryOperator<GridPos> offsetTransform,
            UnaryOperator<Vec3d> centeredVecTransform
    ) {
        boolean changed = false;
        for (ChipSlot cs : slots) {
            if (cs.isOccupied() && OffsetTransformUtil.transformConnectionMap(cs.slotConnections, offsetTransform, centeredVecTransform)) {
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
    public String getExtraStatusBadge(int slot) {
        ChipSlot cs = getSlot(slot);
        return cs.isOccupied() ? cs.module.extraStatusBadge(moduleHost) : "";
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
        return cs.isOccupied() && cs.module.writeClipboard(tag, cs.label, cs.slotConstants);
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
        ChipSlot cs = slots[targetSlot];
        return cs.isOccupied() && cs.module.readClipboard(moduleHost, targetSlot, tag, player, simulate);
    }

    // ---- NBT persistence ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        boolean clientSync = isWritingClientUpdateTag();
        ListTag slotList = new ListTag();
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied()) {
                slotList.add(slots[i].saveToTag(clientSync));
            }
        }
        tag.put("Slots", slotList);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag slotList = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < slotList.size(); i++) {
                CompoundTag st = slotList.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) {
                    slots[idx].loadFromTag(st);
                }
            }
        } else if (tag.contains("GateId")) {
            // Backwards compatibility with v0.1.0 worlds
            slots[4].loadFromTag(tag);
        }
        if (getOccupiedMask() == 0) {
            slots[4].resetAs(ChipSlotKind.GATE);
        }
    }
}

package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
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
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Multi-slot block entity backing {@link WireGateBlock}, hosting up to 4 independent
 * {@link GateSlot} logic nodes in a single blockspace (plus Create Clipboard copy/paste).
 */
public class WireGateBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    /**
     * Independent wire logic node occupying one of the 4 quadrants (0..3) of a {@link WireGateBlock}.
     */
    public final class GateSlot implements WireNode {
        private final int slotIndex;
        private String gateId = GateRegistry.DEFAULT_GATE_ID;
        private String label = "";
        private final GateState gateState = new GateState();
        private final Map<String, WireConnection> slotConnections = new LinkedHashMap<>();
        private final Map<String, WireValue> slotCachedInputs = new LinkedHashMap<>();
        private final Map<String, WireValue> slotConstants = new LinkedHashMap<>();
        private final Map<String, WireValue> slotOutputs = new LinkedHashMap<>();

        GateSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public int getSlotIndex() {
            return slotIndex;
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

        public GateState getGateState() {
            return gateState;
        }

        public Map<String, WireValue> getConstantOverrides() {
            return Collections.unmodifiableMap(slotConstants);
        }

        @Override
        public List<PortSpec> getPorts() {
            return getGateOp().ports();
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
            WireGateOp op = getGateOp();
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
            return changed;
        }

        public void configure(String newGateId, Map<String, WireValue> newConstants, String newLabel) {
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
            WireGateOp op = getGateOp();
            String slotPrefix = WireGateBlock.getOccupiedCount(getBlockState()) > 1
                    ? "[#" + (slotIndex + 1) + "] "
                    : "";
            if (!label.isEmpty()) {
                return slotPrefix + label + " (" + op.displayName() + ")";
            }
            return slotPrefix + "Wire Gate: " + op.displayName();
        }

        CompoundTag saveToTag() {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            t.putString("GateId", gateId);
            if (!label.isEmpty()) {
                t.putString("Label", label);
            }
            CompoundTag stateTag = GateStateCodec.toTag(gateState);
            if (!stateTag.isEmpty()) {
                t.put("GateState", stateTag);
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
            String loadedId = t.getString("GateId");
            this.gateId = GateRegistry.contains(loadedId) ? loadedId : GateRegistry.DEFAULT_GATE_ID;
            this.label = t.getString("Label");
            if (t.contains("GateState", Tag.TAG_COMPOUND)) {
                GateStateCodec.fromTag(gateState, t.getCompound("GateState"), maxDelay);
            } else {
                gateState.clear();
            }
            readConnectionsTag(t, "Connections", slotConnections);
            readValueMapTag(t, "CachedInputs", slotCachedInputs);
            readValueMapTag(t, "Constants", slotConstants);
            readValueMapTag(t, "Outputs", slotOutputs);
        }

        void clear() {
            gateId = GateRegistry.DEFAULT_GATE_ID;
            label = "";
            gateState.clear();
            slotConnections.clear();
            slotCachedInputs.clear();
            slotConstants.clear();
            slotOutputs.clear();
        }
    }

    private final GateSlot[] slots = new GateSlot[WireGateBlock.MAX_SLOTS];

    public WireGateBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_GATE.get(), pos, state);
        for (int i = 0; i < WireGateBlock.MAX_SLOTS; i++) {
            slots[i] = new GateSlot(i);
        }
    }

    public GateSlot getSlot(int slot) {
        int clamped = Math.max(0, Math.min(WireGateBlock.MAX_SLOTS - 1, slot));
        return slots[clamped];
    }

    public void syncOccupiedSlotsFromState(BlockState state) {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost host = LevelWireGraphHost.get(sl);
            for (int i = 0; i < WireGateBlock.MAX_SLOTS; i++) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), i);
                if (WireGateBlock.isSlotOccupied(state, i)) {
                    host.engine().registerNode(addr, slots[i]);
                    host.engine().scheduleDirty(addr);
                } else {
                    host.engine().unregisterNode(addr);
                }
            }
        }
        syncToClientsImmediate();
    }

    // ---- Multi-slot container overrides ----

    @Override
    public int getSlotCount() {
        return WireGateBlock.MAX_SLOTS;
    }

    @Override
    public boolean isSlotOccupied(int slot) {
        return WireGateBlock.isSlotOccupied(getBlockState(), slot);
    }

    @Override
    public WireNode getNodeForSlot(int slot) {
        if (slot < 0 || slot >= WireGateBlock.MAX_SLOTS || !isSlotOccupied(slot)) {
            return null;
        }
        return slots[slot];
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
        if (slot >= 0 && slot < WireGateBlock.MAX_SLOTS) {
            slots[slot].removeConnectionInternal(inputPortId);
        }
    }

    @Override
    public String getInspectTitle(int slot) {
        return getSlot(slot).getInspectTitle();
    }

    @Override
    public void appendJadeSummary(java.util.List<net.minecraft.network.chat.Component> lines, int slot) {
        GateSlot gs = getSlot(slot);
        WireGateOp op = gs.getGateOp();
        int occupied = WireGateBlock.getOccupiedCount(getBlockState());
        String slotInfo = occupied > 1 ? " [#" + (gs.getSlotIndex() + 1) + "/" + occupied + "]" : "";
        lines.add(net.minecraft.network.chat.Component.literal("Gate: " + op.displayName() + slotInfo)
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        lines.add(net.minecraft.network.chat.Component.literal("Category: " + op.category().displayName())
                .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        if (!gs.getLabel().isEmpty()) {
            lines.add(net.minecraft.network.chat.Component.literal("Label: " + gs.getLabel())
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (PortSpec spec : op.ports()) {
            if (spec.direction() == PortDirection.OUTPUT && shown < 2) {
                if (shown > 0) sb.append(" | ");
                sb.append(spec.displayName()).append(": ").append(gs.getOutputValue(spec.id()).formatCompact());
                shown++;
            }
        }
        if (sb.length() > 0) {
            lines.add(net.minecraft.network.chat.Component.literal(sb.toString())
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }
    }

    @Override
    public Vec3 getWireAnchorLocal(int slot) {
        return WireGateBlock.getSlotAnchorLocal(getBlockState(), slot);
    }

    public void configureSlot(int slot, String newGateId, Map<String, WireValue> newConstants, String newLabel) {
        if (slot >= 0 && slot < WireGateBlock.MAX_SLOTS && isSlotOccupied(slot)) {
            slots[slot].configure(newGateId, newConstants, newLabel);
        }
    }

    // ---- Legacy slot-0 delegation (safety fallback) ----

    @Override
    public List<PortSpec> getPorts() {
        return slots[0].getPorts();
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return slots[0].evaluate(context);
    }

    @Override
    public String getInspectTitle() {
        return slots[0].getInspectTitle();
    }

    private static PortSpec findPortIn(List<PortSpec> ports, String id, PortDirection dir) {
        for (PortSpec p : ports) {
            if (p.direction() == dir && p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    // ---- Create Clipboard copy/paste ----

    @Override
    public String getClipboardKey() {
        return "create_brasswire_gate";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        int slot = findFirstOccupiedSlot();
        GateSlot gs = slots[slot];
        tag.putString("GateId", gs.gateId);
        tag.putString("Label", gs.label);
        if (!gs.slotConstants.isEmpty()) {
            tag.put("Constants", writeValueMapTag(gs.slotConstants));
        }
        return true;
    }

    @Override
    public boolean readFromClipboard(
            HolderLookup.Provider registries,
            CompoundTag tag,
            Player player,
            Direction side,
            boolean simulate
    ) {
        if (!tag.contains("GateId")) {
            return false;
        }
        String id = tag.getString("GateId");
        if (!GateRegistry.contains(id)) {
            return false;
        }
        if (simulate) {
            return true;
        }
        int targetSlot = findFirstOccupiedSlot();
        Map<String, WireValue> constants = new LinkedHashMap<>();
        readValueMapTag(tag, "Constants", constants);
        configureSlot(targetSlot, id, constants, tag.getString("Label"));
        return true;
    }

    private int findFirstOccupiedSlot() {
        for (int i = 0; i < WireGateBlock.MAX_SLOTS; i++) {
            if (isSlotOccupied(i)) {
                return i;
            }
        }
        return 0;
    }

    // ---- NBT persistence ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag slotList = new ListTag();
        for (int i = 0; i < WireGateBlock.MAX_SLOTS; i++) {
            if (isSlotOccupied(i)) {
                slotList.add(slots[i].saveToTag());
            }
        }
        tag.put("Slots", slotList);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        for (int i = 0; i < WireGateBlock.MAX_SLOTS; i++) {
            slots[i].clear();
        }
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag slotList = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < slotList.size(); i++) {
                CompoundTag st = slotList.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < WireGateBlock.MAX_SLOTS) {
                    slots[idx].loadFromTag(st, maxDelay);
                }
            }
        } else if (tag.contains("GateId")) {
            // Backwards compatibility with v0.1.0 single-slot worlds
            slots[0].loadFromTag(tag, maxDelay);
        }
    }
}

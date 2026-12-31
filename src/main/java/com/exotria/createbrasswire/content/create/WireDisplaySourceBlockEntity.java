package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.display.DisplayTextFormatter;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 multi-slot Create Display Source bridge block entity (up to 9 chips per face).
 */
public class WireDisplaySourceBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    private static final int MIN_NOTIFY_INTERVAL_TICKS = 4;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("In"),
            PortSpec.stringInput("Label")
    );

    public final class SourceSlot implements WireNode {
        private final int slotIndex;
        private boolean occupied = false;
        private String label = "";
        private String staticPrefix = "";
        private int decimals = 2;
        private DisplayTextFormatter.TemplateMode templateMode = DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE;
        private String formattedLine = "0.00";
        private boolean active = false;

        private final Map<String, WireConnection> conns = new LinkedHashMap<>();
        private final Map<String, WireValue> cached = new LinkedHashMap<>();
        private final Map<String, WireValue> consts = new LinkedHashMap<>();

        SourceSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public boolean isOccupied() { return occupied; }
        public String getLabel() { return label; }
        public String getStaticPrefix() { return staticPrefix; }
        public int getDecimals() { return decimals; }
        public DisplayTextFormatter.TemplateMode getTemplateMode() { return templateMode; }
        public String getFormattedLine() { return formattedLine; }

        void reset() {
            clear();
            occupied = true;
        }

        void clear() {
            occupied = false;
            label = "";
            staticPrefix = "";
            decimals = 2;
            templateMode = DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE;
            formattedLine = "0.00";
            active = false;
            conns.clear();
            cached.clear();
            consts.clear();
        }

        public SlotVisual toVisual() {
            if (!occupied) return SlotVisual.EMPTY;
            return SlotVisual.of(active || !conns.isEmpty() ? "ds_active" : "ds_idle");
        }

        void configure(String prefix, int dec, DisplayTextFormatter.TemplateMode mode, String newLabel) {
            this.staticPrefix = WireValue.truncateString(prefix == null ? "" : prefix.trim(), 32);
            this.decimals = Math.max(0, Math.min(4, dec));
            this.templateMode = mode == null ? DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE : mode;
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        @Override public List<PortSpec> getPorts() { return PORTS; }
        @Override public WireValue getOutputValue(String id) { return WireValue.ZERO; }
        @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(conns); }
        @Override public WireValue getCachedInputValue(String id) { return cached.get(id); }
        @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cached.remove(id); else cached.put(id, v); }
        @Override public WireValue getConstantOverride(String id) { return consts.get(id); }

        @Override
        public boolean evaluate(WireEvaluationContext context) {
            WireValue inVal = context.getInput("In");
            String dynLabel = context.getInput("Label").asString();
            String next = DisplayTextFormatter.format(inVal, dynLabel, staticPrefix, decimals, templateMode);
            boolean nextActive = context.isConnected("In") && inVal.asBoolean();
            if (!Objects.equals(formattedLine, next) || active != nextActive) {
                formattedLine = next;
                active = nextActive;
                setChanged();
                syncVisualThrottled();
                scheduleGathererNotify();
            }
            return false;
        }

        void setConnection(String inPort, WireConnection conn) {
            if (conn == null) { conns.remove(inPort); cached.remove(inPort); }
            else conns.put(inPort, conn);
            registerInHost();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        boolean removeConnection(String inPort) {
            WireConnection rem = conns.remove(inPort);
            cached.remove(inPort);
            if (rem != null) {
                registerInHost();
                markDirtyAndSchedule(slotIndex);
                syncToClientsImmediate();
                return true;
            }
            return false;
        }

        void removeConnectionInternal(String inPort) {
            if (conns.remove(inPort) != null) {
                cached.remove(inPort);
                setChanged();
                syncToClientsImmediate();
            }
        }

        String getInspectTitle() {
            String p = getOccupiedCount() > 1 ? "[#" + (slotIndex + 1) + "] " : "";
            return label.isEmpty() ? p + "Display Source" : p + label + " [Display Source]";
        }

        void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            if (!label.isEmpty()) lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal("Display" + slotTag + ": " + WireValue.truncateString(formattedLine, 36))
                    .withStyle(ChatFormatting.GOLD));
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            if (!label.isEmpty()) t.putString("Label", label);
            if (!staticPrefix.isEmpty()) t.putString("Prefix", staticPrefix);
            t.putInt("Decimals", decimals);
            t.putString("Template", templateMode.serializedName());
            t.putString("Formatted", formattedLine);
            t.putBoolean("Active", active);
            if (!conns.isEmpty()) t.put("Connections", writeConnectionsTag(conns));
            if (!cached.isEmpty()) t.put("CachedInputs", writeValueMapTag(cached));
            if (!consts.isEmpty()) t.put("Constants", writeValueMapTag(consts));
            return t;
        }

        void load(CompoundTag t) {
            clear();
            occupied = true;
            label = t.getString("Label");
            staticPrefix = t.getString("Prefix");
            decimals = t.contains("Decimals") ? Math.max(0, Math.min(4, t.getInt("Decimals"))) : 2;
            templateMode = DisplayTextFormatter.TemplateMode.byName(t.getString("Template"));
            formattedLine = t.contains("Formatted") ? t.getString("Formatted") : "0.00";
            active = t.getBoolean("Active");
            readConnectionsTag(t, "Connections", conns);
            readValueMapTag(t, "CachedInputs", cached);
            readValueMapTag(t, "Constants", consts);
        }
    }

    private final SourceSlot[] slots = new SourceSlot[ChipGridGeometry.MAX_SLOTS];
    private long lastNotifyTick = Long.MIN_VALUE;
    private boolean pendingNotify = false;

    public WireDisplaySourceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_DISPLAY_SOURCE.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) slots[i] = new SourceSlot(i);
        slots[4].reset();
    }

    public SourceSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    public String getFormattedLine() {
        StringBuilder sb = new StringBuilder();
        for (SourceSlot ss : slots) {
            if (ss.isOccupied()) {
                if (sb.length() > 0) sb.append(" | ");
                sb.append(ss.formattedLine);
            }
        }
        return sb.length() > 0 ? sb.toString() : "0.00";
    }

    private void scheduleGathererNotify() {
        if (level != null && !level.isClientSide) {
            long now = level.getGameTime();
            if (lastNotifyTick == Long.MIN_VALUE || now - lastNotifyTick >= MIN_NOTIFY_INTERVAL_TICKS) {
                lastNotifyTick = now;
                pendingNotify = false;
                DisplayLinkBlock.notifyGatherers(level, worldPosition);
            } else {
                pendingNotify = true;
                requestActiveTick();
            }
        }
    }

    @Override
    public boolean onScheduledActiveTick() {
        if (!pendingNotify || level == null || level.isClientSide) {
            return false;
        }
        long now = level.getGameTime();
        if (lastNotifyTick == Long.MIN_VALUE || now - lastNotifyTick >= MIN_NOTIFY_INTERVAL_TICKS) {
            pendingNotify = false;
            lastNotifyTick = now;
            DisplayLinkBlock.notifyGatherers(level, worldPosition);
            return false;
        }
        return true;
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (SourceSlot ss : slots) ss.clear();
        slots[clamped].reset();
        registerInHost();
        syncToClientsImmediate();
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) return false;
        slots[clamped].reset();
        registerInHost();
        syncToClientsImmediate();
        return true;
    }

    @Override
    public ItemStack removeChipSlot(int slot) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (!slots[clamped].isOccupied()) return ItemStack.EMPTY;
        slots[clamped].clear();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), clamped));
        }
        scheduleGathererNotify();
        syncToClientsImmediate();
        return new ItemStack(ModItems.WIRE_DISPLAY_SOURCE.get());
    }

    public void configureSlot(int slot, String staticPrefix, int decimals, DisplayTextFormatter.TemplateMode mode, String label) {
        SourceSlot ss = getSlot(slot);
        if (ss.isOccupied()) ss.configure(staticPrefix, decimals, mode, label);
    }

    @Override public int getSlotCount() { return ChipGridGeometry.MAX_SLOTS; }
    @Override public boolean isSlotOccupied(int slot) { return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied(); }
    @Override public WireNode getNodeForSlot(int slot) { return isSlotOccupied(slot) ? slots[slot] : null; }
    @Override public SlotVisual getSlotVisual(int slot) { return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY; }

    @Override
    protected boolean transformAllSlotConnections(
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.port.GridPos> offsetTransform,
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> centeredVecTransform
    ) {
        boolean changed = false;
        for (SourceSlot ss : slots) {
            if (ss.isOccupied() && com.exotria.createbrasswire.core.port.OffsetTransformUtil.transformConnectionMap(ss.conns, offsetTransform, centeredVecTransform)) {
                changed = true;
            }
        }
        return changed;
    }
    @Override public void setConnection(int slot, String inPort, WireConnection conn) { if (isSlotOccupied(slot)) slots[slot].setConnection(inPort, conn); }
    @Override public boolean removeConnection(int slot, String inPort) { return isSlotOccupied(slot) && slots[slot].removeConnection(inPort); }
    @Override public void removeConnectionInternal(int slot, String inPort) { if (slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS) slots[slot].removeConnectionInternal(inPort); }
    @Override public String getInspectTitle(int slot) { return getSlot(slot).getInspectTitle(); }
    @Override public void appendJadeSummary(List<Component> lines, int slot) { if (isSlotOccupied(slot)) slots[slot].appendJade(lines); }
    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public boolean evaluate(WireEvaluationContext context) { return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].evaluate(context); }

    @Override public String getClipboardKey() { return "create_brasswire_display_source"; }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        SourceSlot ss = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
        tag.putString("Prefix", ss.staticPrefix);
        tag.putInt("Decimals", ss.decimals);
        tag.putString("Template", ss.templateMode.serializedName());
        tag.putString("Label", ss.label);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("Template")) return false;
        if (!simulate) {
            int s = ChipGridGeometry.firstOccupiedSlot(getOccupiedMask());
            configureSlot(s, tag.getString("Prefix"), tag.getInt("Decimals"),
                    DisplayTextFormatter.TemplateMode.byName(tag.getString("Template")), tag.getString("Label"));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (SourceSlot ss : slots) {
            if (ss.isOccupied()) list.add(ss.save());
        }
        tag.put("Slots", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (SourceSlot ss : slots) ss.clear();
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) slots[idx].load(st);
            }
        } else if (tag.contains("Template")) {
            slots[4].load(tag);
        }
        if (getOccupiedMask() == 0) slots[4].reset();
    }
}

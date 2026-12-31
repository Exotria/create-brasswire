package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.display.DisplayTextParser;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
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

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 multi-slot Create Display Target bridge block entity (up to 9 independent parser chips per face).
 */
public class WireDisplayTargetBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringOutput("Text"),
            PortSpec.numberOutput("Number"),
            PortSpec.numberOutput("Valid"),
            PortSpec.numberOutput("Updated")
    );

    public final class TargetSlot implements WireNode {
        private final int slotIndex;
        private boolean occupied = false;
        private String label = "";
        private int selectedLine = 0;
        private int tokenIndex = 0;
        private String regexPattern = "";
        private boolean pulsePendingClear = false;
        private final Map<String, WireValue> outs = new LinkedHashMap<>();

        TargetSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public boolean isOccupied() { return occupied; }
        public String getLabel() { return label; }
        public int getSelectedLine() { return selectedLine; }
        public int getTokenIndex() { return tokenIndex; }
        public String getRegexPattern() { return regexPattern; }

        void reset() {
            clear();
            occupied = true;
        }

        void clear() {
            occupied = false;
            label = "";
            selectedLine = 0;
            tokenIndex = 0;
            regexPattern = "";
            pulsePendingClear = false;
            outs.clear();
        }

        public String getActiveText() {
            if (selectedLine < 0) {
                StringBuilder sb = new StringBuilder();
                for (String line : lines) {
                    if (!line.isEmpty()) {
                        if (sb.length() > 0) sb.append(" ");
                        sb.append(line);
                    }
                }
                return sb.toString();
            }
            return lines[Math.max(0, Math.min(3, selectedLine))];
        }

        public SlotVisual toVisual() {
            if (!occupied) return SlotVisual.EMPTY;
            boolean valid = getOutputValue("Valid").asBoolean() || !getActiveText().isEmpty();
            return SlotVisual.of(valid ? "dt_valid" : "dt_idle");
        }

        void configure(int selLine, int tokIdx, String regex, String newLabel) {
            this.selectedLine = selLine < 0 ? -1 : Math.min(3, selLine);
            this.tokenIndex = Math.max(0, Math.min(7, tokIdx));
            this.regexPattern = WireValue.truncateString(regex == null ? "" : regex.trim(), DisplayTextParser.MAX_REGEX_LENGTH);
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            recomputeOutputs(false);
            syncToClientsImmediate();
        }

        void recomputeOutputs(boolean triggerPulse) {
            if (!occupied) return;
            int maxLen = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024;
            String activeText = WireValue.truncateString(getActiveText(), maxLen);
            DisplayTextParser.ParseResult parsed = DisplayTextParser.parse(activeText, tokenIndex, regexPattern);

            boolean changed = false;
            changed |= setOut("Text", WireValue.ofString(activeText));
            changed |= setOut("Number", WireValue.ofNumber(parsed.number()));
            changed |= setOut("Valid", WireValue.ofBoolean(parsed.valid()));
            if (triggerPulse) {
                changed |= setOut("Updated", WireValue.ONE);
                pulsePendingClear = true;
                requestActiveTick();
            }
            if (changed) {
                notifyOutputsChanged(slotIndex);
                syncVisualThrottled();
            }
        }

        void tickSlot() {
            if (occupied && pulsePendingClear) {
                pulsePendingClear = false;
                if (setOut("Updated", WireValue.ZERO)) {
                    notifyOutputsChanged(slotIndex);
                }
            }
        }

        private boolean setOut(String id, WireValue val) {
            WireValue clean = val == null ? WireValue.ZERO : val;
            return !Objects.equals(outs.put(id, clean), clean);
        }

        @Override public List<PortSpec> getPorts() { return PORTS; }

        @Override
        public WireValue getOutputValue(String portId) {
            WireValue v = outs.get(portId);
            if (v != null) return v;
            PortSpec spec = findPort(portId, PortDirection.OUTPUT);
            return spec != null ? spec.defaultValue() : WireValue.ZERO;
        }

        @Override public Map<String, WireConnection> getInputConnections() { return Collections.emptyMap(); }
        @Override public WireValue getCachedInputValue(String id) { return null; }
        @Override public void setCachedInputValue(String id, WireValue v) {}
        @Override public WireValue getConstantOverride(String id) { return null; }
        @Override public boolean evaluate(WireEvaluationContext context) { return false; }

        String getInspectTitle() {
            String p = getOccupiedCount() > 1 ? "[#" + (slotIndex + 1) + "] " : "";
            return label.isEmpty() ? p + "Display Target" : p + label + " [Display Target]";
        }

        void appendJade(List<Component> outLines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            if (!label.isEmpty()) outLines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            String text = getActiveText();
            outLines.add(Component.literal("Text" + slotTag + ": " + (text.isEmpty() ? "(empty)" : WireValue.truncateString(text, 32)))
                    .withStyle(ChatFormatting.GOLD));
            if (getOutputValue("Valid").asBoolean()) {
                outLines.add(Component.literal("Number: " + getOutputValue("Number").formatCompact())
                        .withStyle(ChatFormatting.AQUA));
            }
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            if (!label.isEmpty()) t.putString("Label", label);
            t.putInt("SelectedLine", selectedLine);
            t.putInt("TokenIndex", tokenIndex);
            if (!regexPattern.isEmpty()) t.putString("Regex", regexPattern);
            if (!outs.isEmpty()) t.put("Outputs", writeValueMapTag(outs));
            return t;
        }

        void load(CompoundTag t) {
            clear();
            occupied = true;
            label = t.getString("Label");
            selectedLine = t.contains("SelectedLine") ? t.getInt("SelectedLine") : 0;
            tokenIndex = Math.max(0, Math.min(7, t.getInt("TokenIndex")));
            regexPattern = t.getString("Regex");
            readValueMapTag(t, "Outputs", outs);
        }
    }

    private final String[] lines = new String[]{"", "", "", ""};
    private final TargetSlot[] slots = new TargetSlot[ChipGridGeometry.MAX_SLOTS];

    public WireDisplayTargetBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_DISPLAY_TARGET.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) slots[i] = new TargetSlot(i);
        slots[4].reset();
    }

    public TargetSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (TargetSlot ts : slots) ts.clear();
        slots[clamped].reset();
        registerInHost();
        syncToClientsImmediate();
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) return false;
        slots[clamped].reset();
        slots[clamped].recomputeOutputs(false);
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
        syncToClientsImmediate();
        return new ItemStack(ModItems.WIRE_DISPLAY_TARGET.get());
    }

    public void configureSlot(int slot, int selectedLine, int tokenIndex, String regexPattern, String label) {
        TargetSlot ts = getSlot(slot);
        if (ts.isOccupied()) {
            ts.configure(selectedLine, tokenIndex, regexPattern, label);
        }
    }

    public void acceptDisplayLines(int startLine, List<String> incoming) {
        if (level == null || level.isClientSide) return;
        int maxLen = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024;
        int base = Math.max(0, Math.min(3, startLine));
        if (incoming.isEmpty()) {
            lines[base] = "";
        } else {
            for (int i = 0; i < incoming.size() && (base + i) < lines.length; i++) {
                lines[base + i] = WireValue.truncateString(incoming.get(i) == null ? "" : incoming.get(i).trim(), maxLen);
            }
        }
        for (TargetSlot ts : slots) {
            ts.recomputeOutputs(true);
        }
    }

    @Override
    public boolean onScheduledActiveTick() {
        for (TargetSlot ts : slots) ts.tickSlot();
        return false;
    }

    @Override public int getSlotCount() { return ChipGridGeometry.MAX_SLOTS; }
    @Override public boolean isSlotOccupied(int slot) { return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied(); }
    @Override public WireNode getNodeForSlot(int slot) { return isSlotOccupied(slot) ? slots[slot] : null; }
    @Override public SlotVisual getSlotVisual(int slot) { return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY; }
    @Override public String getInspectTitle(int slot) { return getSlot(slot).getInspectTitle(); }
    @Override public void appendJadeSummary(List<Component> outLines, int slot) { if (isSlotOccupied(slot)) slots[slot].appendJade(outLines); }
    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public boolean evaluate(WireEvaluationContext context) { return false; }

    @Override public String getClipboardKey() { return "create_brasswire_display_target"; }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        TargetSlot ts = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
        tag.putInt("SelectedLine", ts.selectedLine);
        tag.putInt("TokenIndex", ts.tokenIndex);
        tag.putString("Regex", ts.regexPattern);
        tag.putString("Label", ts.label);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("SelectedLine")) return false;
        if (!simulate) {
            int s = ChipGridGeometry.firstOccupiedSlot(getOccupiedMask());
            configureSlot(s, tag.getInt("SelectedLine"), tag.getInt("TokenIndex"), tag.getString("Regex"), tag.getString("Label"));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isEmpty()) tag.putString("Line" + i, lines[i]);
        }
        ListTag list = new ListTag();
        for (TargetSlot ts : slots) {
            if (ts.isOccupied()) list.add(ts.save());
        }
        tag.put("Slots", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        Arrays.fill(lines, "");
        for (int i = 0; i < lines.length; i++) lines[i] = tag.getString("Line" + i);
        for (TargetSlot ts : slots) ts.clear();
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) slots[idx].load(st);
            }
        } else if (tag.contains("SelectedLine")) {
            slots[4].load(tag);
        }
        if (getOccupiedMask() == 0) slots[4].reset();
    }
}

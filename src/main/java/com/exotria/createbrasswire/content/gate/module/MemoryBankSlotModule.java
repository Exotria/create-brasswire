package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.memory.MemoryBankLogic;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tier 2 3x3 {@code High-Speed Memory (RAM / ROM Chip)} ({@code chip:memory_bank}).
 *
 * <p>Stores {@code 64..256} indexed typed {@link WireValue} cells with {@code 0} idle tick cost,
 * dual-port O(1) read ({@code DataOut} &amp; {@code [Adv] DataOut2}), rising-edge {@code Write} /
 * {@code [Adv] Push} / {@code Clear}, {@code ROM} write-lock mode, and an on-demand GUI table editor
 * with Clipboard import/export.
 */
public final class MemoryBankSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Address", 0.0),
            PortSpec.anyInput("DataIn"),
            PortSpec.numberInput("Write", 0.0),
            PortSpec.numberInput("Clear", 0.0),
            PortSpec.numberInput("ReadAddr2", 0.0).asAdvanced(),
            PortSpec.numberInput("Push", 0.0).asAdvanced(),

            PortSpec.anyOutput("DataOut"),
            PortSpec.numberOutput("UsedCells"),
            PortSpec.numberOutput("Capacity"),
            PortSpec.anyOutput("DataOut2").asAdvanced(),
            PortSpec.numberOutput("IsRom").asAdvanced(),
            PortSpec.numberOutput("LastWrittenAddr").asAdvanced()
    );

    private final Map<Integer, WireValue> cells = new TreeMap<>();
    private int capacity = MemoryBankLogic.DEFAULT_CAPACITY;
    private boolean readOnly = false;
    private int lastWrittenAddr = -1;
    private boolean lastWriteHigh = false;
    private boolean lastPushHigh = false;
    private boolean lastClearHigh = false;
    private int syncedUsedCount = 0;

    public int getCapacity() { return capacity; }
    public boolean isReadOnly() { return readOnly; }
    public Map<Integer, WireValue> getCellsView() { return Collections.unmodifiableMap(cells); }
    public String formatTableText() { return MemoryBankLogic.formatClipboardTable(cells, capacity); }

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.MEMORY_BANK; }

    @Override
    public String catalogEntryId() { return "chip:memory_bank"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_2; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return readOnly
                ? SlotVisual.of("memory_bank_rom")
                : SlotVisual.of("memory_bank_ram");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return !cells.isEmpty() || readOnly || capacity != MemoryBankLogic.DEFAULT_CAPACITY
                || ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        int addr = MemoryBankLogic.clampAddress(context.getInput("Address").asNumber(), capacity);
        int addr2 = MemoryBankLogic.clampAddress(context.getInput("ReadAddr2").asNumber(), capacity);
        WireValue dataIn = context.getInput("DataIn");

        boolean writeHigh = context.getInput("Write").asBoolean();
        boolean pushHigh = context.getInput("Push").asBoolean();
        boolean clearHigh = context.getInput("Clear").asBoolean();

        boolean risingWrite = writeHigh && !lastWriteHigh;
        boolean risingPush = pushHigh && !lastPushHigh;
        boolean risingClear = clearHigh && !lastClearHigh;
        lastWriteHigh = writeHigh;
        lastPushHigh = pushHigh;
        lastClearHigh = clearHigh;

        boolean mutated = false;
        if (!readOnly) {
            if (risingClear && !cells.isEmpty()) {
                cells.clear();
                lastWrittenAddr = -1;
                mutated = true;
            }
            if (risingWrite) {
                cells.put(addr, dataIn != null ? dataIn : WireValue.ZERO);
                lastWrittenAddr = addr;
                mutated = true;
            } else if (risingPush) {
                int freeIdx = MemoryBankLogic.findNextFreeAddress(cells, capacity);
                if (freeIdx >= 0) {
                    cells.put(freeIdx, dataIn != null ? dataIn : WireValue.ZERO);
                    lastWrittenAddr = freeIdx;
                    mutated = true;
                }
            }
        }

        if (mutated) {
            syncedUsedCount = cells.size();
            host.markPersistenceDirty();
        }

        WireValue out1 = cells.getOrDefault(addr, WireValue.ZERO);
        WireValue out2 = cells.getOrDefault(addr2, WireValue.ZERO);

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "DataOut", out1);
        changed |= host.setSlotOutput(slotIndex, "UsedCells", WireValue.ofNumber(cells.size()));
        changed |= host.setSlotOutput(slotIndex, "Capacity", WireValue.ofNumber(capacity));
        changed |= host.setSlotOutput(slotIndex, "DataOut2", out2);
        changed |= host.setSlotOutput(slotIndex, "IsRom", WireValue.ofNumber(readOnly ? 1.0 : 0.0));
        changed |= host.setSlotOutput(slotIndex, "LastWrittenAddr", WireValue.ofNumber(lastWrittenAddr));
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("MemCap", capacity);
        tag.putBoolean("MemRom", readOnly);
        tag.putInt("MemUsed", cells.size());
        if (!clientSync) {
            // Keep bulk memory table strictly server-side (never broadcast in chunk getUpdateTag!)
            tag.putInt("MemLastAddr", lastWrittenAddr);
            if (!cells.isEmpty()) {
                tag.putString("MemTable", MemoryBankLogic.formatClipboardTable(cells, capacity));
            }
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        capacity = tag.contains("MemCap", Tag.TAG_INT)
                ? MemoryBankLogic.clampCapacity(tag.getInt("MemCap"))
                : MemoryBankLogic.DEFAULT_CAPACITY;
        readOnly = tag.getBoolean("MemRom");
        syncedUsedCount = tag.getInt("MemUsed");
        if (tag.contains("MemLastAddr", Tag.TAG_INT)) {
            lastWrittenAddr = tag.getInt("MemLastAddr");
        }
        if (tag.contains("MemTable", Tag.TAG_STRING)) {
            cells.clear();
            cells.putAll(MemoryBankLogic.parseClipboardTable(tag.getString("MemTable"), capacity));
            syncedUsedCount = cells.size();
        }
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("MemLastAddr");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        boolean changed = false;
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            changed = true;
        }
        if (config.contains("Capacity", Tag.TAG_INT)) {
            int nextCap = MemoryBankLogic.clampCapacity(config.getInt("Capacity"));
            if (nextCap != capacity) {
                capacity = nextCap;
                cells.keySet().removeIf(k -> k < 0 || k >= capacity);
                changed = true;
            }
        }
        if (config.contains("ReadOnly", Tag.TAG_BYTE)) {
            boolean nextRom = config.getBoolean("ReadOnly");
            if (nextRom != readOnly) {
                readOnly = nextRom;
                changed = true;
            }
        }
        if (config.contains("TableText", Tag.TAG_STRING)) {
            cells.clear();
            cells.putAll(MemoryBankLogic.parseClipboardTable(config.getString("TableText"), capacity));
            syncedUsedCount = cells.size();
            changed = true;
        }
        if (changed) {
            host.markPersistenceDirty();
            host.syncVisualsThrottled();
            host.registerAndScheduleSlot(slotIndex);
        }
        return changed;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String mode = readOnly ? "ROM" : "RAM";
        return (label == null || label.isEmpty())
                ? slotPrefix + "Memory Bank [" + mode + "]"
                : slotPrefix + "Memory [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String header = label.isEmpty() ? "Memory Bank" : "Memory (" + label + ")";
        lines.add(Component.literal(slotTag + header + (readOnly ? " [ROM]" : " [RAM]")).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal(String.format(Locale.ROOT, "Cells: %d / %d", syncedUsedCount, capacity))
                .withStyle(ChatFormatting.AQUA));
    }
}

package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.log.BlackBoxLogic;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Decoupled 3x3 panel module implementing the {@code Black-Box Logger} ({@link LogBuffer} ring
 * buffer recorder with optional 4-channel Auto-Watch fault capture and physicalized persistence).
 */
public final class BlackBoxLoggerSlotModule implements ChipSlotModule {

    private LogBuffer buffer = LogBuffer.EMPTY;
    private int capacity = BlackBoxLogic.DEFAULT_CAPACITY;
    private boolean autoWatchEnabled = false;
    private final String[] watchLabels = new String[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];
    private final byte[] watchSeverities = new byte[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];

    private boolean prevTrigger = false;
    private boolean prevClear = false;
    private final boolean[] prevFaults = new boolean[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];
    private boolean pulseActive = false;

    // Lightweight summary synced to clients so chunk packets never carry the full ring buffer
    private int syncedCount = 0;
    private boolean syncedHasCrit = false;
    private String syncedLastMsg = "";

    public BlackBoxLoggerSlotModule() {
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            watchLabels[i] = BlackBoxLogic.DEFAULT_WATCH_LABELS.get(i);
            watchSeverities[i] = BlackBoxLogic.DEFAULT_WATCH_SEVERITY;
        }
    }

    public LogBuffer getBuffer() {
        return buffer;
    }

    public int getCapacity() {
        return capacity;
    }

    public boolean isAutoWatchEnabled() {
        return autoWatchEnabled;
    }

    public String getWatchLabel(int channel) {
        int idx = Math.max(0, Math.min(BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS - 1, channel));
        return watchLabels[idx];
    }

    public byte getWatchSeverity(int channel) {
        int idx = Math.max(0, Math.min(BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS - 1, channel));
        return watchSeverities[idx];
    }

    public int getDisplayEntryCount() {
        return !buffer.isEmpty() ? buffer.size() : syncedCount;
    }

    public boolean isDisplayHasCrit() {
        return buffer.hasCrit() || syncedHasCrit;
    }

    public String getDisplayLastMessage() {
        return !buffer.isEmpty() ? buffer.latestMessage() : syncedLastMsg;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.BLACK_BOX_LOGGER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:black_box_logger";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
    }

    @Override
    public Item dropItem() {
        return ModItems.BLACK_BOX_LOGGER.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return BlackBoxLogic.portsFor(autoWatchEnabled);
    }

    @Override
    public SlotVisual toVisual() {
        if (isDisplayHasCrit()) {
            return SlotVisual.of("black_box_crit");
        }
        if (getDisplayEntryCount() > 0) {
            return SlotVisual.of("black_box_active");
        }
        return SlotVisual.of("black_box_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isBlackBoxStateful(
                label,
                getDisplayEntryCount(),
                capacity,
                autoWatchEnabled,
                watchLabels,
                watchSeverities
        );
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex, false);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex, false);
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex, false);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean triggerHigh = context.getInput("Trigger").asBoolean();
        String message = context.getInput("Message").asString();
        double severityRaw = context.getInput("Severity").asNumber();
        boolean clearHigh = context.getInput("Clear").asBoolean();

        boolean[] faultHighs = new boolean[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];
        if (autoWatchEnabled) {
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                faultHighs[i] = context.getInput("Fault_" + (i + 1)).asBoolean();
            }
        }

        BlackBoxLogic.StepResult result = BlackBoxLogic.evaluateStep(
                buffer,
                capacity,
                context.currentTick(),
                triggerHigh,
                prevTrigger,
                message,
                severityRaw,
                clearHigh,
                prevClear,
                autoWatchEnabled,
                faultHighs,
                prevFaults,
                watchLabels,
                watchSeverities
        );

        prevTrigger = result.nextPrevTrigger();
        prevClear = result.nextPrevClear();
        System.arraycopy(result.nextPrevFaults(), 0, prevFaults, 0, BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS);

        boolean summaryChanged = updateBufferAndSummary(result.buffer());
        boolean outputsChanged = publishOutputs(host, slotIndex, result.appendedAny() || pulseActive);

        if (result.appendedAny()) {
            pulseActive = true;
            host.requestHostActiveTick();
        }
        if (result.appendedAny() || result.cleared()) {
            host.markPersistenceDirty();
            if (summaryChanged) {
                host.syncVisualsThrottled();
            }
        }
        return outputsChanged;
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        if (!pulseActive) {
            return false;
        }
        pulseActive = false;
        if (host.setSlotOutput(slotIndex, "NewLogEntry", WireValue.ZERO)) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        return false;
    }

    private boolean updateBufferAndSummary(LogBuffer next) {
        this.buffer = next == null ? LogBuffer.EMPTY : next;
        int nextCount = this.buffer.size();
        boolean nextCrit = this.buffer.hasCrit();
        String nextLast = this.buffer.latestMessage();
        boolean changed = (nextCount != syncedCount)
                || (nextCrit != syncedHasCrit)
                || !Objects.equals(nextLast, syncedLastMsg);
        syncedCount = nextCount;
        syncedHasCrit = nextCrit;
        syncedLastMsg = nextLast;
        return changed;
    }

    private boolean publishOutputs(ChipModuleHost host, int slotIndex, boolean pulseHigh) {
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Log", WireValue.ofLogBuffer(buffer));
        changed |= host.setSlotOutput(slotIndex, "LastEntry", WireValue.ofString(buffer.latestMessage()));
        changed |= host.setSlotOutput(slotIndex, "EntryCount", WireValue.ofNumber(buffer.size()));
        changed |= host.setSlotOutput(slotIndex, "HasCrit", WireValue.ofBoolean(buffer.hasCrit()));
        changed |= host.setSlotOutput(slotIndex, "NewLogEntry", WireValue.ofBoolean(pulseHigh));
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("Capacity", capacity);
        tag.putBoolean("AutoWatch", autoWatchEnabled);
        ListTag labelList = new ListTag();
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            labelList.add(StringTag.valueOf(watchLabels[i]));
        }
        tag.put("WatchLabels", labelList);
        tag.putByteArray("WatchSeverities", watchSeverities.clone());
        tag.putInt("LogCount", getDisplayEntryCount());
        tag.putBoolean("HasCrit", isDisplayHasCrit());
        tag.putString("LastMsg", getDisplayLastMessage());

        if (!clientSync) {
            tag.put("LogData", WireValueCodecs.toTag(WireValue.ofLogBuffer(buffer)));
            tag.putBoolean("PrevTrigger", prevTrigger);
            tag.putBoolean("PrevClear", prevClear);
            int faultMask = 0;
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                if (prevFaults[i]) {
                    faultMask |= (1 << i);
                }
            }
            tag.putInt("PrevFaultMask", faultMask);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        if (tag.contains("Capacity")) {
            capacity = BlackBoxLogic.clampCapacity(tag.getInt("Capacity"));
        } else {
            capacity = BlackBoxLogic.DEFAULT_CAPACITY;
        }
        autoWatchEnabled = tag.getBoolean("AutoWatch");

        if (tag.contains("WatchLabels", Tag.TAG_LIST)) {
            ListTag list = tag.getList("WatchLabels", Tag.TAG_STRING);
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                String raw = i < list.size() ? list.getString(i) : "";
                watchLabels[i] = BlackBoxLogic.sanitizeWatchLabel(raw, i);
            }
        }
        if (tag.contains("WatchSeverities", Tag.TAG_BYTE_ARRAY)) {
            byte[] arr = tag.getByteArray("WatchSeverities");
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                watchSeverities[i] = i < arr.length
                        ? BlackBoxLogic.clampSeverity(arr[i])
                        : BlackBoxLogic.DEFAULT_WATCH_SEVERITY;
            }
        }

        if (tag.contains("LogData", Tag.TAG_COMPOUND)) {
            LogBuffer decoded = WireValueCodecs.fromTag(tag.getCompound("LogData")).asLogBuffer();
            updateBufferAndSummary(BlackBoxLogic.trimToCapacity(decoded, capacity));
        } else {
            syncedCount = Math.max(0, tag.getInt("LogCount"));
            syncedHasCrit = tag.getBoolean("HasCrit");
            syncedLastMsg = tag.getString("LastMsg");
        }

        prevTrigger = tag.getBoolean("PrevTrigger");
        prevClear = tag.getBoolean("PrevClear");
        int faultMask = tag.getInt("PrevFaultMask");
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            prevFaults[i] = (faultMask & (1 << i)) != 0;
        }
        pulseActive = false;

        publishOutputs(host, slotIndex, false);
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        // Keep LogData & summary so recovered flight-recorder chips retain their entire log buffer
        tag.remove("PrevTrigger");
        tag.remove("PrevClear");
        tag.remove("PrevFaultMask");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        if (config.contains("Label")) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        if (config.contains("Capacity")) {
            capacity = BlackBoxLogic.clampCapacity(config.getInt("Capacity"));
            updateBufferAndSummary(BlackBoxLogic.trimToCapacity(buffer, capacity));
        }
        if (config.contains("WatchLabels", Tag.TAG_LIST)) {
            ListTag list = config.getList("WatchLabels", Tag.TAG_STRING);
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                String raw = i < list.size() ? list.getString(i) : "";
                watchLabels[i] = BlackBoxLogic.sanitizeWatchLabel(raw, i);
            }
        }
        if (config.contains("WatchSeverities", Tag.TAG_BYTE_ARRAY)) {
            byte[] arr = config.getByteArray("WatchSeverities");
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                watchSeverities[i] = i < arr.length
                        ? BlackBoxLogic.clampSeverity(arr[i])
                        : BlackBoxLogic.DEFAULT_WATCH_SEVERITY;
            }
        }
        if (config.contains("AutoWatch")) {
            boolean nextAutoWatch = config.getBoolean("AutoWatch");
            if (nextAutoWatch != autoWatchEnabled) {
                autoWatchEnabled = nextAutoWatch;
                host.replaceConstantsAndPrunePorts(slotIndex, null, getPorts(), false);
                host.notifyPortsChanged();
            }
        }
        if (config.getBoolean("ClearNow")) {
            updateBufferAndSummary(LogBuffer.EMPTY);
        }

        publishOutputs(host, slotIndex, pulseActive);
        host.notifySlotOutputsChanged(slotIndex);
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putString("Label", label);
        tag.putInt("Capacity", capacity);
        tag.putBoolean("AutoWatch", autoWatchEnabled);
        ListTag labelList = new ListTag();
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            labelList.add(StringTag.valueOf(watchLabels[i]));
        }
        tag.put("WatchLabels", labelList);
        tag.putByteArray("WatchSeverities", watchSeverities.clone());
        return true;
    }

    @Override
    public boolean readClipboard(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag tag,
            @Nullable Player player,
            boolean simulate
    ) {
        if (!tag.contains("Capacity") && !tag.contains("AutoWatch")) {
            return false;
        }
        if (!simulate) {
            applyClientConfig(host, slotIndex, tag, null);
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = label == null || label.isBlank() ? "Black-Box Logger" : label;
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (isDisplayHasCrit()) {
            return "CRIT";
        }
        return autoWatchEnabled ? "Auto-Watch" : "";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String title = (label == null || label.isBlank()) ? "Black-Box Logger" : label;
        lines.add(Component.literal(slotTag + title).withStyle(ChatFormatting.GOLD));
        int count = getDisplayEntryCount();
        ChatFormatting countColor = isDisplayHasCrit() ? ChatFormatting.RED : ChatFormatting.AQUA;
        String meta = "Logs: " + count + " / " + capacity
                + (isDisplayHasCrit() ? " [CRIT]" : "")
                + (autoWatchEnabled ? " [Auto-Watch]" : "");
        lines.add(Component.literal(meta).withStyle(countColor));
        String last = getDisplayLastMessage();
        if (!last.isBlank()) {
            String snippet = last.length() > 36 ? last.substring(0, 33) + "..." : last;
            lines.add(Component.literal("Last: " + snippet).withStyle(ChatFormatting.GRAY));
        }
    }
}

package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath;
import com.exotria.createbrasswire.core.sensor.CompactSensorMath.ClockReading;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 1 3x3 {@code Brass Chronometer} module ({@code chip:chronometer}).
 *
 * <p>Emits {@code WorldTime}, {@code TimeOfDay (0..23999)}, {@code Hour (0..23)}, {@code Minute (0..59)},
 * {@code Alarm (0/1)}, and {@code [Adv] DayCount}, with live rotating brass clock hands rendered
 * in {@link com.exotria.createbrasswire.client.render.MiniReadoutRenderer} (zero chunk remeshes).
 */
public final class ChronometerSlotModule implements ChipSlotModule {

    private static final int POLL_INTERVAL_TICKS = 10;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("AlarmTime", -1.0),
            PortSpec.numberInput("AlarmWindow", 200.0).asAdvanced(),

            PortSpec.numberOutput("WorldTime"),
            PortSpec.numberOutput("TimeOfDay"),
            PortSpec.numberOutput("Hour"),
            PortSpec.numberOutput("Minute"),
            PortSpec.numberOutput("Alarm"),
            PortSpec.numberOutput("DayCount").asAdvanced()
    );

    private double alarmTimeInput = -1.0;
    private double alarmWindowInput = 200.0;
    private int lastHour = 6;
    private int lastMinute = 0;
    private boolean lastAlarm = false;

    public int getLastHour() { return lastHour; }
    public int getLastMinute() { return lastMinute; }
    public boolean isLastAlarm() { return lastAlarm; }

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.CHRONOMETER; }

    @Override
    public String catalogEntryId() { return "chip:chronometer"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_1; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.of("chronometer_bg");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        alarmTimeInput = context.getInput("AlarmTime").asNumber();
        alarmWindowInput = context.getInput("AlarmWindow").asNumber();
        if (host.hostLevel() instanceof ServerLevel sl) {
            return sampleAndEmit(host, slotIndex, sl);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return host.isContraptionHost() ? 0 : POLL_INTERVAL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            if (sampleAndEmit(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean sampleAndEmit(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        long worldTime = sl.getGameTime();
        long dayTime = sl.getDayTime();
        ClockReading clk = CompactSensorMath.computeClock(dayTime, alarmTimeInput, alarmWindowInput);

        boolean visualChanged = (lastHour != clk.hour24()) || (lastMinute / 5 != clk.minute() / 5) || (lastAlarm != clk.alarmActive());
        lastHour = clk.hour24();
        lastMinute = clk.minute();
        lastAlarm = clk.alarmActive();

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "WorldTime", WireValue.ofNumber(worldTime));
        changed |= host.setSlotOutput(slotIndex, "TimeOfDay", WireValue.ofNumber(clk.timeOfDay()));
        changed |= host.setSlotOutput(slotIndex, "Hour", WireValue.ofNumber(clk.hour24()));
        changed |= host.setSlotOutput(slotIndex, "Minute", WireValue.ofNumber(clk.minute()));
        changed |= host.setSlotOutput(slotIndex, "Alarm", WireValue.ofBoolean(clk.alarmActive()));
        changed |= host.setSlotOutput(slotIndex, "DayCount", WireValue.ofNumber(clk.dayCount()));

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("Hr", lastHour);
        tag.putInt("Min", lastMinute);
        tag.putBoolean("Alm", lastAlarm);
        if (!clientSync) {
            tag.putDouble("AlmT", alarmTimeInput);
            tag.putDouble("AlmW", alarmWindowInput);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        lastHour = Math.max(0, Math.min(23, tag.getInt("Hr")));
        lastMinute = Math.max(0, Math.min(59, tag.getInt("Min")));
        lastAlarm = tag.getBoolean("Alm");
        alarmTimeInput = tag.contains("AlmT") ? tag.getDouble("AlmT") : -1.0;
        alarmWindowInput = tag.contains("AlmW") ? tag.getDouble("AlmW") : 200.0;
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return slotPrefix + ((label == null || label.isBlank()) ? "Brass Chronometer" : label);
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return String.format(Locale.ROOT, "[%02d:%02d%s]", lastHour, lastMinute, lastAlarm ? " !" : "");
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Brass Chronometer" : label;
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(String.format(Locale.ROOT, "[%02d:%02d]", lastHour, lastMinute))
                        .withStyle(lastAlarm ? ChatFormatting.RED : ChatFormatting.AQUA)));
    }
}

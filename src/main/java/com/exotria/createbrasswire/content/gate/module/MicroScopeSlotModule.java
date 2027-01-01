package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.readout.MiniReadoutMath;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * 3x3 Micro-Scope (sparkline) module: records a bounded 16-sample event-driven waveform
 * serialized as a compact <=16-byte array for zero-remesh in-world rendering.
 */
public final class MicroScopeSlotModule implements ChipSlotModule {

    private static final long MIN_SAMPLE_GAP_TICKS = 2L;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Value", 0.0),
            PortSpec.numberInput("Min", 0.0),
            PortSpec.numberInput("Max", 100.0),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(MiniReadoutMath.DEFAULT_SCOPE_RGB))
    );

    private final MiniReadoutMath.ScopeBuffer buffer = new MiniReadoutMath.ScopeBuffer();
    private double lastValue = 0.0;
    private long lastSampleTick = Long.MIN_VALUE / 4;
    private int tintRgb = MiniReadoutMath.DEFAULT_SCOPE_RGB;

    public byte[] getSamplesCopy() {
        return buffer.snapshotBytes();
    }

    public int getTintRgb() {
        return tintRgb;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MICRO_SCOPE;
    }

    @Override
    public String catalogEntryId() {
        return "chip:micro_scope";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_GATE.get();
    }

    @Override
    public boolean hasDedicatedBlockItem() {
        return false;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.of("micro_scope_bg");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isReadoutStateful(label, constants);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        double nextVal = context.getInput("Value").asNumber();
        double min = context.getInput("Min").asNumber();
        double max = context.getInput("Max").asNumber();
        int nextColor = context.isConnected("Color")
                ? WireColor.decodeRgb(context.getInput("Color"), MiniReadoutMath.DEFAULT_SCOPE_RGB)
                : MiniReadoutMath.DEFAULT_SCOPE_RGB;

        boolean colorChanged = nextColor != tintRgb;
        tintRgb = nextColor;

        Level level = host.hostLevel();
        long now = level != null ? level.getGameTime() : 0L;
        boolean valueChanged = Double.compare(lastValue, nextVal) != 0;
        boolean pushedSample = false;

        if (buffer.count() == 0 || (valueChanged && (now - lastSampleTick >= MIN_SAMPLE_GAP_TICKS || now < lastSampleTick))) {
            byte[] prev = buffer.snapshotBytes();
            double norm = MiniReadoutMath.normalize01(nextVal, min, max);
            buffer.push(norm);
            lastSampleTick = now;
            pushedSample = buffer.differsFrom(prev);
        }
        lastValue = nextVal;

        if (pushedSample || colorChanged) {
            host.syncVisualsThrottled();
        } else if (valueChanged) {
            host.markPersistenceDirty();
        }
        return false;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putByteArray("Samples", buffer.snapshotBytes());
        tag.putInt("TintRgb", tintRgb);
        if (!clientSync) {
            tag.putDouble("LastVal", lastValue);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        if (tag.contains("Samples")) {
            buffer.loadBytes(tag.getByteArray("Samples"));
        } else {
            buffer.clear();
        }
        lastValue = tag.contains("LastVal") ? tag.getDouble("LastVal") : 0.0;
        tintRgb = tag.contains("TintRgb")
                ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("TintRgb"))
                : MiniReadoutMath.DEFAULT_SCOPE_RGB;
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
            host.syncClientsImmediate();
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Micro-Scope [" + buffer.count() + " pts]";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(
                "Micro-Scope" + slotTag + ": " + MiniReadoutMath.formatMini3Digit(lastValue)
                        + " (" + buffer.count() + "/" + MiniReadoutMath.SCOPE_SAMPLES + " pts)")
                .withStyle(ChatFormatting.AQUA));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

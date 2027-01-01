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

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * 3x3 Micro-Dial (analog needle gauge) module with configurable {@code Min}/{@code Max} bounds
 * and quantized needle sync so chunk meshes stay untouched on live telemetry updates.
 */
public final class MicroDialSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Value", 0.0),
            PortSpec.numberInput("Min", 0.0),
            PortSpec.numberInput("Max", 100.0),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(MiniReadoutMath.DEFAULT_DIAL_RGB))
    );

    private double lastValue = 0.0;
    private int quantStep = 0;
    private int tintRgb = MiniReadoutMath.DEFAULT_DIAL_RGB;

    public double getNormalizedValue() {
        return quantStep / (double) MiniReadoutMath.DIAL_QUANT_STEPS;
    }

    public int getTintRgb() {
        return tintRgb;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MICRO_DIAL;
    }

    @Override
    public String catalogEntryId() {
        return "chip:micro_dial";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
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
        return SlotVisual.of("micro_dial_bg");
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
        double norm = MiniReadoutMath.normalize01(nextVal, min, max);
        int nextStep = MiniReadoutMath.quantizeDialStep(norm);
        int nextColor = context.isConnected("Color")
                ? WireColor.decodeRgb(context.getInput("Color"), MiniReadoutMath.DEFAULT_DIAL_RGB)
                : MiniReadoutMath.DEFAULT_DIAL_RGB;

        boolean visualChanged = nextStep != quantStep || nextColor != tintRgb;
        boolean numChanged = Double.compare(lastValue, nextVal) != 0;
        lastValue = nextVal;
        quantStep = nextStep;
        tintRgb = nextColor;

        if (visualChanged) {
            host.syncVisualsThrottled();
        } else if (numChanged) {
            host.markPersistenceDirty();
        }
        return false;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putByte("DialStep", (byte) quantStep);
        tag.putInt("TintRgb", tintRgb);
        if (!clientSync) {
            tag.putDouble("LastVal", lastValue);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        lastValue = tag.contains("LastVal") ? tag.getDouble("LastVal") : 0.0;
        quantStep = tag.contains("DialStep")
                ? Math.max(0, Math.min(MiniReadoutMath.DIAL_QUANT_STEPS, tag.getByte("DialStep") & 0xFF))
                : 0;
        tintRgb = tag.contains("TintRgb")
                ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("TintRgb"))
                : MiniReadoutMath.DEFAULT_DIAL_RGB;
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
        int pct = (int) Math.round(getNormalizedValue() * 100.0);
        String base = "Micro-Dial [" + pct + "%]";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        int pct = (int) Math.round(getNormalizedValue() * 100.0);
        lines.add(Component.literal("Micro-Dial" + slotTag + ": " + pct + "%").withStyle(ChatFormatting.GOLD));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

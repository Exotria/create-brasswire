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
 * 3x3 Micro-Bargraph module: 8-segment vertical meter with classic emerald-to-crimson ramp
 * (or solid custom tint when {@code Color} is wired).
 */
public final class MicroBargraphSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Value", 0.0),
            PortSpec.numberInput("Min", 0.0),
            PortSpec.numberInput("Max", 100.0),
            PortSpec.input("Color", PortType.ANY, WireValue.ZERO)
    );

    private double lastValue = 0.0;
    private int litSegments = 0;
    private boolean customColor = false;
    private int tintRgb = 0x22C55E;

    public int getLitSegments() {
        return litSegments;
    }

    public boolean hasCustomColor() {
        return customColor;
    }

    public int getTintRgb() {
        return tintRgb;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MICRO_BARGRAPH;
    }

    @Override
    public String catalogEntryId() {
        return "chip:micro_bargraph";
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
        return SlotVisual.of("micro_bargraph_bg");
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
        int nextSegs = MiniReadoutMath.bargraphSegments(norm);
        boolean nextCustom = context.isConnected("Color");
        int nextColor = nextCustom
                ? WireColor.decodeRgb(context.getInput("Color"), 0x22C55E)
                : 0x22C55E;

        boolean visualChanged = nextSegs != litSegments || nextCustom != customColor || nextColor != tintRgb;
        boolean numChanged = Double.compare(lastValue, nextVal) != 0;
        lastValue = nextVal;
        litSegments = nextSegs;
        customColor = nextCustom;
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
        tag.putByte("Segments", (byte) litSegments);
        tag.putBoolean("CustomColor", customColor);
        if (customColor) {
            tag.putInt("TintRgb", tintRgb);
        }
        if (!clientSync) {
            tag.putDouble("LastVal", lastValue);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        lastValue = tag.contains("LastVal") ? tag.getDouble("LastVal") : 0.0;
        litSegments = tag.contains("Segments")
                ? Math.max(0, Math.min(MiniReadoutMath.BARGRAPH_SEGMENTS, tag.getByte("Segments") & 0xFF))
                : 0;
        customColor = tag.getBoolean("CustomColor");
        tintRgb = tag.contains("TintRgb")
                ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("TintRgb"))
                : 0x22C55E;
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
        String base = "Micro-Bargraph [" + litSegments + "/" + MiniReadoutMath.BARGRAPH_SEGMENTS + "]";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(
                "Micro-Bargraph" + slotTag + ": " + litSegments + "/" + MiniReadoutMath.BARGRAPH_SEGMENTS)
                .withStyle(ChatFormatting.GREEN));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

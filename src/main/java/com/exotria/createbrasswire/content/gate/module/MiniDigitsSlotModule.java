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
 * 3x3 Mini 3-Digit Indicator module: shows a compact numeric readout (e.g. {@code 42}, {@code 1.2},
 * {@code 12k}) rendered directly on the chip face via {@code MiniReadoutRenderer} with zero chunk
 * remeshes when values change.
 */
public final class MiniDigitsSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Value", 0.0),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(MiniReadoutMath.DEFAULT_DIGITS_RGB))
    );

    private double lastValue = 0.0;
    private String formatted = "0";
    private int tintRgb = MiniReadoutMath.DEFAULT_DIGITS_RGB;

    public double getLastValue() {
        return lastValue;
    }

    public String getFormattedText() {
        return formatted;
    }

    public int getTintRgb() {
        return tintRgb;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MINI_DIGITS;
    }

    @Override
    public String catalogEntryId() {
        return "chip:mini_digits";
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
        return SlotVisual.of("mini_digits_bg");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isReadoutStateful(label, constants);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        double nextVal = context.getInput("Value").asNumber();
        String nextText = MiniReadoutMath.formatMini3Digit(nextVal);
        int nextColor = context.isConnected("Color")
                ? WireColor.decodeRgb(context.getInput("Color"), MiniReadoutMath.DEFAULT_DIGITS_RGB)
                : MiniReadoutMath.DEFAULT_DIGITS_RGB;

        boolean visualChanged = !nextText.equals(formatted) || nextColor != tintRgb;
        boolean numChanged = Double.compare(lastValue, nextVal) != 0;
        lastValue = nextVal;
        formatted = nextText;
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
        tag.putString("DisplayText", formatted);
        tag.putInt("TintRgb", tintRgb);
        if (!clientSync) {
            tag.putDouble("LastVal", lastValue);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        lastValue = tag.contains("LastVal") ? tag.getDouble("LastVal") : 0.0;
        if (tag.contains("DisplayText")) {
            String raw = tag.getString("DisplayText");
            formatted = raw.length() > 4 ? raw.substring(0, 4) : raw;
        } else {
            formatted = MiniReadoutMath.formatMini3Digit(lastValue);
        }
        tintRgb = tag.contains("TintRgb")
                ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("TintRgb"))
                : MiniReadoutMath.DEFAULT_DIGITS_RGB;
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
        String base = "Mini-Digits [" + formatted + "]";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal("Mini 3-Digit" + slotTag + ": " + formatted).withStyle(ChatFormatting.GOLD));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

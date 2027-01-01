package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 panel status lamp module displaying truthy state and dynamic RGB tinting.
 *
 * <p>Preserves {@code Slice 2.5-B} client-sync hygiene: non-visual value drift only marks disk
 * persistence dirty, and {@code LogBufferValue} payloads collapse to a boolean in client sync tags.
 */
public final class IndicatorSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Value"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(WireColor.DEFAULT_INDICATOR_RGB))
    );

    private WireValue indicatorValue = WireValue.ZERO;
    private int indicatorTint = WireColor.DEFAULT_INDICATOR_RGB;

    public WireValue getIndicatorValue() {
        return indicatorValue;
    }

    public int getIndicatorTint() {
        return indicatorTint;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.INDICATOR;
    }

    @Override
    public String catalogEntryId() {
        return "chip:indicator";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_INDICATOR.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.indicator(indicatorValue.asBoolean(), indicatorTint);
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isIndicatorStateful(label);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        WireValue nextVal = context.getInput("Value");
        int nextColor = context.isConnected("Color")
                ? WireColor.decodeRgb(context.getInput("Color"), WireColor.DEFAULT_INDICATOR_RGB)
                : WireColor.DEFAULT_INDICATOR_RGB;
        boolean litChanged = indicatorValue.asBoolean() != nextVal.asBoolean();
        boolean tintChanged = indicatorTint != nextColor;
        boolean valueChanged = !Objects.equals(indicatorValue, nextVal);
        indicatorValue = nextVal;
        indicatorTint = nextColor;
        if (litChanged || tintChanged) {
            host.syncClientsImmediate();
        } else if (valueChanged) {
            host.markPersistenceDirty();
        }
        return false;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        WireValue displayedToWrite = (clientSync && indicatorValue instanceof WireValue.LogBufferValue)
                ? WireValue.ofBoolean(indicatorValue.asBoolean())
                : indicatorValue;
        tag.put("Displayed", WireValueCodecs.toTag(displayedToWrite));
        tag.putInt("TintRgb", indicatorTint);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        indicatorValue = tag.contains("Displayed", Tag.TAG_COMPOUND)
                ? WireValueCodecs.fromTag(tag.getCompound("Displayed"))
                : WireValue.ZERO;
        indicatorTint = tag.contains("TintRgb")
                ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("TintRgb"))
                : WireColor.DEFAULT_INDICATOR_RGB;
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
        String base = "Indicator [" + indicatorValue.formatCompact() + "]";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(
                "Wire Indicator" + slotTag + ": " + indicatorValue.formatCompact())
                .withStyle(indicatorValue.asBoolean() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

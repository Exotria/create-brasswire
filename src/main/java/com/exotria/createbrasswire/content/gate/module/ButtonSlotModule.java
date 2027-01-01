package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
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
 * 3x3 panel module implementing momentary pulse or latching toggle pushbuttons with custom
 * on/off numeric values and RGB button cap tinting.
 */
public final class ButtonSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(PortSpec.numberOutput("Out"));

    private boolean toggle = false;
    private boolean active = false;
    private int pulseDuration = 10;
    private int remainingTicks = 0;
    private double onValue = 1.0;
    private double offValue = 0.0;
    private int colorRgb = 0xE11D48; // Crimson Red default

    public boolean isToggle() {
        return toggle;
    }

    public boolean isActive() {
        return active;
    }

    public int getPulseDuration() {
        return pulseDuration;
    }

    public double getOnValue() {
        return onValue;
    }

    public double getOffValue() {
        return offValue;
    }

    public int getColorRgb() {
        return colorRgb;
    }

    public boolean hasActivePulse() {
        return !toggle && active && remainingTicks > 0;
    }

    public void configure(
            ChipModuleHost host,
            int slotIndex,
            boolean newToggle,
            int pulseTicks,
            double newOnVal,
            double newOffVal,
            int newColorRgb,
            String newLabel
    ) {
        this.toggle = newToggle;
        this.pulseDuration = ModuleConfigPolicy.sanitizeButtonPulseTicks(pulseTicks);
        this.onValue = ModuleConfigPolicy.sanitizeFiniteOrDefault(newOnVal, 1.0);
        this.offValue = ModuleConfigPolicy.sanitizeFiniteOrDefault(newOffVal, 0.0);
        this.colorRgb = ModuleConfigPolicy.sanitizeRgb24(newColorRgb);
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));
        if (this.toggle) {
            this.remainingTicks = 0;
        }
        applyOutput(host, slotIndex);
    }

    public boolean toggleMode(ChipModuleHost host, int slotIndex) {
        toggle = !toggle;
        active = false;
        remainingTicks = 0;
        applyOutput(host, slotIndex);
        return toggle;
    }

    public boolean press(ChipModuleHost host, int slotIndex) {
        if (toggle) {
            active = !active;
            remainingTicks = 0;
        } else {
            active = true;
            remainingTicks = pulseDuration;
            host.requestHostActiveTick();
        }
        applyOutput(host, slotIndex);
        return active;
    }

    private void applyOutput(ChipModuleHost host, int slotIndex) {
        if (host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(active ? onValue : offValue))) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        host.syncClientsImmediate();
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.BUTTON;
    }

    @Override
    public String catalogEntryId() {
        return "chip:button";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_BUTTON.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.button(active, colorRgb);
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isButtonStateful(label, toggle, pulseDuration, onValue, offValue, colorRgb);
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(offValue));
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (hasActivePulse()) {
            host.requestHostActiveTick();
        }
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        return host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(active ? onValue : offValue));
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        if (!hasActivePulse()) {
            return false;
        }
        remainingTicks--;
        if (remainingTicks == 0) {
            active = false;
            applyOutput(host, slotIndex);
            return false;
        }
        return true;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Toggle", toggle);
        tag.putBoolean("Active", active);
        tag.putInt("PulseDur", pulseDuration);
        tag.putInt("RemPulse", remainingTicks);
        tag.putDouble("OnVal", onValue);
        tag.putDouble("OffVal", offValue);
        tag.putInt("BtnRgb", colorRgb);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        toggle = tag.getBoolean("Toggle");
        active = tag.getBoolean("Active");
        pulseDuration = tag.contains("PulseDur")
                ? ModuleConfigPolicy.sanitizeButtonPulseTicks(tag.getInt("PulseDur"))
                : 10;
        remainingTicks = Math.max(0, tag.getInt("RemPulse"));
        onValue = tag.contains("OnVal") ? ModuleConfigPolicy.sanitizeFiniteOrDefault(tag.getDouble("OnVal"), 1.0) : 1.0;
        offValue = tag.contains("OffVal") ? ModuleConfigPolicy.sanitizeFiniteOrDefault(tag.getDouble("OffVal"), 0.0) : 0.0;
        colorRgb = tag.contains("BtnRgb") ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("BtnRgb")) : 0xE11D48;
        host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(active ? onValue : offValue));
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        boolean nextToggle = config.getBoolean("Toggle");
        int nextPulse = config.contains("PulseDur") ? config.getInt("PulseDur") : pulseDuration;
        double nextOn = config.contains("OnVal") ? config.getDouble("OnVal") : onValue;
        double nextOff = config.contains("OffVal") ? config.getDouble("OffVal") : offValue;
        int nextRgb = config.contains("BtnRgb") ? config.getInt("BtnRgb") : colorRgb;
        String nextLabel = config.contains("Label") ? config.getString("Label") : host.getSlotLabel(slotIndex);
        configure(host, slotIndex, nextToggle, nextPulse, nextOn, nextOff, nextRgb, nextLabel);
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Button (" + (toggle ? "Toggle" : "Momentary") + ")";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(
                "Wire Button (" + (toggle ? "Toggle" : pulseDuration + "t") + ")" + slotTag
                        + " - " + (active ? "ON" : "OFF"))
                .withStyle(active ? ChatFormatting.GREEN : ChatFormatting.GOLD));
        lines.add(Component.literal(
                "Out: " + WireValue.ofNumber(active ? onValue : offValue).formatCompact()
                        + " [" + WireValue.ofNumber(offValue).formatCompact()
                        + " / " + WireValue.ofNumber(onValue).formatCompact() + "]")
                .withStyle(ChatFormatting.AQUA));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

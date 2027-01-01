package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.LabelPlateIcon;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Non-wireable decorative 3x3 icon plaque and custom nameplate module (zero ports / zero TPS cost).
 */
public final class LabelPlateSlotModule implements ChipSlotModule {

    private LabelPlateIcon icon = LabelPlateIcon.TEXT;
    private int colorRgb = LabelPlateIcon.DEFAULT_COLOR_RGB;

    public LabelPlateIcon getIcon() {
        return icon;
    }

    public int getColorRgb() {
        return colorRgb;
    }

    public void configure(ChipModuleHost host, int slotIndex, String iconId, int newColorRgb, String newLabel) {
        this.icon = LabelPlateIcon.byId(iconId);
        this.colorRgb = ModuleConfigPolicy.sanitizeRgb24(newColorRgb);
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));
        host.syncClientsImmediate();
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.LABEL_PLATE;
    }

    @Override
    public String catalogEntryId() {
        return "chip:label_plate";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.CHIP_LABEL_PLATE.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return List.of();
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.tinted(icon.spriteKey(), colorRgb);
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isLabelPlateStateful(label, icon.id(), colorRgb);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        return false;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putString("PlateIcon", icon.id());
        tag.putInt("PlateRgb", colorRgb);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        icon = LabelPlateIcon.byId(tag.getString("PlateIcon"));
        colorRgb = tag.contains("PlateRgb")
                ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("PlateRgb"))
                : LabelPlateIcon.DEFAULT_COLOR_RGB;
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        String iconId = config.contains("PlateIcon") ? config.getString("PlateIcon") : icon.id();
        int rgb = config.contains("PlateRgb") ? config.getInt("PlateRgb") : colorRgb;
        String lbl = config.contains("Label") ? config.getString("Label") : host.getSlotLabel(slotIndex);
        configure(host, slotIndex, iconId, rgb, lbl);
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putString("PlateIcon", icon.id());
        tag.putInt("PlateRgb", colorRgb);
        tag.putString("Label", label);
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
        if (!tag.contains("PlateIcon")) {
            return false;
        }
        if (simulate) {
            return true;
        }
        int rgb = tag.contains("PlateRgb") ? tag.getInt("PlateRgb") : LabelPlateIcon.DEFAULT_COLOR_RGB;
        configure(host, slotIndex, tag.getString("PlateIcon"), rgb, tag.getString("Label"));
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return label.isEmpty()
                ? slotPrefix + "Label Plate (" + icon.displayName() + ")"
                : slotPrefix + label;
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(
                (label.isEmpty() ? "Label Plate" : label) + slotTag + " [" + icon.displayName() + "]")
                .withStyle(ChatFormatting.GOLD));
    }
}

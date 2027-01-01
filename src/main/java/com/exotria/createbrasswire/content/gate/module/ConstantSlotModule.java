package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.tool.ToolgunRulerMath;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 3x3 panel module emitting up to 4 typed constant values (Number, String, Vector3, or Target).
 */
public final class ConstantSlotModule implements ChipSlotModule {

    private final WireValue[] constSlots = new WireValue[]{
            WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO
    };

    public WireValue getConstantSlot(int idx) {
        return (idx >= 0 && idx < constSlots.length) ? constSlots[idx] : WireValue.ZERO;
    }

    public void syncOutputs(ChipModuleHost host, int slotIndex) {
        for (int i = 0; i < constSlots.length; i++) {
            host.setSlotOutput(slotIndex, "Out" + (i + 1), constSlots[i]);
        }
    }

    public void configure(ChipModuleHost host, int slotIndex, @Nullable List<WireValue> values, String newLabel) {
        for (int i = 0; i < constSlots.length; i++) {
            WireValue v = (values != null && i < values.size() && values.get(i) != null)
                    ? values.get(i)
                    : WireValue.ZERO;
            constSlots[i] = v;
        }
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));
        syncOutputs(host, slotIndex);
        host.notifyPortsChanged();
        host.notifySlotOutputsChanged(slotIndex);
        host.syncClientsImmediate();
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.CONSTANT;
    }

    @Override
    public String catalogEntryId() {
        return "chip:constant";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.CONSTANT_VALUE.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        List<PortSpec> list = new ArrayList<>(constSlots.length);
        for (int i = 0; i < constSlots.length; i++) {
            list.add(PortSpec.output("Out" + (i + 1), constSlots[i].type()));
        }
        return list;
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.of(resolveConstantSprite());
    }

    private String resolveConstantSprite() {
        PortType first = constSlots[0].type();
        boolean mixed = false;
        for (int i = 1; i < constSlots.length; i++) {
            if (!constSlots[i].equals(WireValue.ZERO) && constSlots[i].type() != first) {
                mixed = true;
                break;
            }
        }
        if (mixed) {
            return "const_multi";
        }
        return switch (first) {
            case STRING -> "const_str";
            case VECTOR -> "const_vec";
            default -> "const_num";
        };
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isConstantStateful(label, Arrays.asList(constSlots));
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        syncOutputs(host, slotIndex);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean changed = false;
        for (int i = 0; i < constSlots.length; i++) {
            if (host.setSlotOutput(slotIndex, "Out" + (i + 1), constSlots[i])) {
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        CompoundTag cs = new CompoundTag();
        for (int i = 0; i < constSlots.length; i++) {
            cs.put("S" + i, WireValueCodecs.toTag(constSlots[i]));
        }
        tag.put("ConstSlots", cs);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        Arrays.fill(constSlots, WireValue.ZERO);
        if (tag.contains("ConstSlots", Tag.TAG_COMPOUND)) {
            CompoundTag cs = tag.getCompound("ConstSlots");
            for (int i = 0; i < constSlots.length; i++) {
                String k = "S" + i;
                constSlots[i] = cs.contains(k, Tag.TAG_COMPOUND)
                        ? WireValueCodecs.fromTag(cs.getCompound(k))
                        : WireValue.ZERO;
            }
        }
        syncOutputs(host, slotIndex);
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        List<WireValue> values = new ArrayList<>(constSlots.length);
        CompoundTag cs = config.contains("ConstSlots", Tag.TAG_COMPOUND)
                ? config.getCompound("ConstSlots")
                : new CompoundTag();
        for (int i = 0; i < constSlots.length; i++) {
            String k = "S" + i;
            values.add(cs.contains(k, Tag.TAG_COMPOUND)
                    ? WireValueCodecs.fromTag(cs.getCompound(k))
                    : WireValue.ZERO);
        }
        configure(host, slotIndex, values, config.getString("Label"));
        return true;
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (target == null || !target.isValid()) {
            return false;
        }
        constSlots[0] = WireValue.ofTarget(target);
        syncOutputs(host, slotIndex);
        host.notifyPortsChanged();
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public boolean applyRulerMeasurement(ChipModuleHost host, int slotIndex, ToolgunRulerMath.Measurement m) {
        if (m == null) {
            return false;
        }
        constSlots[0] = WireValue.ofVector(m.roundedDelta());
        constSlots[1] = WireValue.ofNumber(m.roundedDistance());
        constSlots[2] = WireValue.ofVector(m.pitchYawVector());
        syncOutputs(host, slotIndex);
        host.notifyPortsChanged();
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Constant Value";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal("Constant Value" + slotTag).withStyle(ChatFormatting.GOLD));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (PortSpec spec : getPorts()) {
            if (spec.direction() == PortDirection.OUTPUT && shown < 2) {
                if (shown > 0) sb.append(" | ");
                sb.append(spec.displayName()).append(": ").append(host.getSlotOutput(slotIndex, spec.id()).formatCompact());
                shown++;
            }
        }
        if (sb.length() > 0) {
            lines.add(Component.literal(sb.toString()).withStyle(ChatFormatting.AQUA));
        }
    }
}

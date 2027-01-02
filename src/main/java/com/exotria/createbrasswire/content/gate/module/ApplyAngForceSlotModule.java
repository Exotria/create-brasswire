package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.physics.CreativePhysicsLogic;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Creative / Admin-only 3x3 {@code ApplyAngForce} micro-chip ({@code chip:apply_ang_force}).
 */
public final class ApplyAngForceSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.vectorInput("TorqueVec"),
            PortSpec.numberInput("Enable", 1.0),

            PortSpec.vectorOutput("AppliedTorque"),
            PortSpec.numberOutput("Active")
    );

    private Vec3d appliedTorque = Vec3d.ZERO;
    private boolean active = false;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.APPLY_ANG_FORCE; }

    @Override
    public String catalogEntryId() { return "chip:apply_ang_force"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_3; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return active
                ? new SlotVisual(true, "creative_ang_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("creative_ang_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean enabled = context.getInput("Enable").asBoolean()
                && (!BrasswireConfig.SERVER_SPEC.isLoaded() || BrasswireConfig.SERVER.enableCreativePhysicsChips.get());
        double maxTorque = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.maxCreativeTorqueMagnitude.get()
                : CreativePhysicsLogic.DEFAULT_MAX_TORQUE;

        Vec3d clamped = enabled
                ? CreativePhysicsLogic.clampVector(context.getInput("TorqueVec").asVector(), maxTorque)
                : Vec3d.ZERO;
        boolean nowActive = enabled && clamped.lengthSquared() > 1e-6;

        boolean visChanged = nowActive != active;
        active = nowActive;
        appliedTorque = clamped;
        if (visChanged) {
            host.syncVisualsThrottled();
        }
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "AppliedTorque", WireValue.ofVector(appliedTorque));
        changed |= host.setSlotOutput(slotIndex, "Active", WireValue.ofNumber(active ? 1.0 : 0.0));
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("AngActive", active);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        active = tag.getBoolean("AngActive");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("AngActive");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            return true;
        }
        return false;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return (label == null || label.isEmpty())
                ? slotPrefix + "ApplyAngForce [Creative]"
                : slotPrefix + "ApplyAngForce [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(slotTag + "ApplyAngForce [Creative]").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.literal(String.format(Locale.ROOT,
                        active ? "Torque: %.1f" : "Idle", Math.sqrt(appliedTorque.lengthSquared())))
                .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GRAY));
    }
}

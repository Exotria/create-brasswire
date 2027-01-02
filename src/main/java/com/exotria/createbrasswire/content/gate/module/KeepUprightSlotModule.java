package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Creative / Admin-only zero-fuel {@code Keep Upright (Gyro)} 3x3 micro-chip ({@code chip:keep_upright}).
 */
public final class KeepUprightSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberInput("Strength", 1.0),

            PortSpec.vectorOutput("CorrectiveTorque"),
            PortSpec.numberOutput("LevelErrorDeg"),
            PortSpec.numberOutput("Active")
    );

    private boolean enabled = true;
    private double strength = 1.0;
    private double levelErrorDeg = 0.0;
    private boolean active = false;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.KEEP_UPRIGHT; }

    @Override
    public String catalogEntryId() { return "chip:keep_upright"; }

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
                ? new SlotVisual(true, "creative_upright_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("creative_upright_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        enabled = context.getInput("Enable").asBoolean();
        strength = Math.max(0.0, Math.min(1.0, context.getInput("Strength").asNumber()));
        if (host.hostLevel() instanceof ServerLevel sl) {
            return sampleAndCompute(host, slotIndex, sl);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return (enabled && !host.isContraptionHost()) ? 2 : 0;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            if (sampleAndCompute(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean sampleAndCompute(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        boolean allowed = enabled
                && (!BrasswireConfig.SERVER_SPEC.isLoaded() || BrasswireConfig.SERVER.enableCreativePhysicsChips.get());
        double maxTorque = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.maxCreativeTorqueMagnitude.get()
                : CreativePhysicsLogic.DEFAULT_MAX_TORQUE;

        SableHelper.TelemetrySnapshot snap = SableHelper.sampleTelemetry(sl, host.hostPos());
        double pitch = snap.orientation().pitchDeg();
        double roll = snap.orientation().rollDeg();
        levelErrorDeg = Math.hypot(pitch, roll);

        Vec3d torque = allowed
                ? CreativePhysicsLogic.computeKeepUprightTorque(pitch, roll, strength, maxTorque)
                : Vec3d.ZERO;
        boolean nowActive = allowed && strength > 1e-6;
        if (nowActive != active) {
            active = nowActive;
            host.syncVisualsThrottled();
        }
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "CorrectiveTorque", WireValue.ofVector(torque));
        changed |= host.setSlotOutput(slotIndex, "LevelErrorDeg", WireValue.ofNumber(levelErrorDeg));
        changed |= host.setSlotOutput(slotIndex, "Active", WireValue.ofNumber(active ? 1.0 : 0.0));
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("UprightActive", active);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        active = tag.getBoolean("UprightActive");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("UprightActive");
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
                ? slotPrefix + "Keep Upright [Creative]"
                : slotPrefix + "Keep Upright [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(slotTag + "Keep Upright Gyro [Creative]").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.literal(String.format(Locale.ROOT,
                        active ? "Level Error: %.1f°" : "Disabled", levelErrorDeg))
                .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GRAY));
    }
}

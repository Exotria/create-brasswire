package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Tier 1 3x3 {@code Target Inspector} ({@code chip:target_inspect}) — pure {@code O(1)} entity
 * UUID hash lookup via {@link ServerLevel#getEntity(java.util.UUID)} with zero AABB world scans.
 *
 * <p>Sleeps at {@code 0} TPS whenever {@code In} holds no target, polls at {@code 4 Hz} only while
 * tracking a valid target, and respects multiplayer fairness by automatically dropping remote
 * tracking if a player enters Spectator mode or turns Invisible.
 */
public final class TargetInspectorSlotModule implements ChipSlotModule {

    private static final int ACTIVE_POLL_TICKS = 5;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.targetInput("In"),

            PortSpec.numberOutput("Valid"),
            PortSpec.stringOutput("Name"),
            PortSpec.stringOutput("Type"),
            PortSpec.vectorOutput("Position"),
            PortSpec.vectorOutput("Velocity"),
            PortSpec.vectorOutput("LookDir"),
            PortSpec.numberOutput("Health"),
            PortSpec.numberOutput("IsPlayer"),
            PortSpec.numberOutput("IsHostile")
    );

    private TargetRef trackedTarget = TargetRef.EMPTY;
    private boolean valid = false;
    private String lastName = "";

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.TARGET_INSPECT; }

    @Override
    public String catalogEntryId() { return "chip:target_inspect"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_1; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return valid
                ? new SlotVisual(true, "target_inspect_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("target_inspect_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        WireValue in = context.getInput("In");
        TargetRef next = (in instanceof WireValue.TargetValue tv && tv.ref() != null)
                ? tv.ref()
                : TargetRef.EMPTY;
        boolean targetChanged = !next.equals(trackedTarget);
        trackedTarget = next;
        if (targetChanged) {
            host.refreshHostPollSchedule();
        }
        if (host.hostLevel() instanceof ServerLevel sl) {
            return inspectNow(host, slotIndex, sl);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (host.isContraptionHost() || trackedTarget == null || !trackedTarget.isValid()) {
            return 0;
        }
        return ACTIVE_POLL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            if (inspectNow(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean inspectNow(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        if (trackedTarget == null || trackedTarget.kind() != TargetRef.Kind.ENTITY || trackedTarget.uuid() == null) {
            return clearOutputs(host, slotIndex);
        }
        Entity ent = sl.getEntity(trackedTarget.uuid());
        if (ent == null || !ent.isAlive() || ent.isRemoved()) {
            return clearOutputs(host, slotIndex);
        }
        // Multiplayer fairness: drop remote tracking on Spectator or Invisible players
        if (ent instanceof Player p && (p.isSpectator() || p.isInvisible())) {
            return clearOutputs(host, slotIndex);
        }

        String name = ent.getName().getString();
        String typeId = BuiltInRegistries.ENTITY_TYPE.getKey(ent.getType()).toString();
        Vec3 pos = ent.position();
        Vec3 vel = ent.getDeltaMovement();
        Vec3 look = ent.getLookAngle();
        double health = (ent instanceof LivingEntity living) ? living.getHealth() : 0.0;
        boolean isPlayer = ent instanceof Player;
        boolean isHostile = ent instanceof Enemy;

        boolean visualChanged = !valid;
        valid = true;
        lastName = name;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Valid", WireValue.ONE);
        changed |= host.setSlotOutput(slotIndex, "Name", WireValue.ofString(name));
        changed |= host.setSlotOutput(slotIndex, "Type", WireValue.ofString(typeId));
        changed |= host.setSlotOutput(slotIndex, "Position", WireValue.ofVector(new Vec3d(pos.x, pos.y, pos.z)));
        changed |= host.setSlotOutput(slotIndex, "Velocity", WireValue.ofVector(new Vec3d(vel.x * 20.0, vel.y * 20.0, vel.z * 20.0)));
        changed |= host.setSlotOutput(slotIndex, "LookDir", WireValue.ofVector(new Vec3d(look.x, look.y, look.z)));
        changed |= host.setSlotOutput(slotIndex, "Health", WireValue.ofNumber(health));
        changed |= host.setSlotOutput(slotIndex, "IsPlayer", WireValue.ofBoolean(isPlayer));
        changed |= host.setSlotOutput(slotIndex, "IsHostile", WireValue.ofBoolean(isHostile));

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    private boolean clearOutputs(ChipModuleHost host, int slotIndex) {
        boolean visualChanged = valid;
        valid = false;
        lastName = "";

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Valid", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Name", WireValue.EMPTY_STRING);
        changed |= host.setSlotOutput(slotIndex, "Type", WireValue.EMPTY_STRING);
        changed |= host.setSlotOutput(slotIndex, "Position", WireValue.ZERO_VECTOR);
        changed |= host.setSlotOutput(slotIndex, "Velocity", WireValue.ZERO_VECTOR);
        changed |= host.setSlotOutput(slotIndex, "LookDir", WireValue.ZERO_VECTOR);
        changed |= host.setSlotOutput(slotIndex, "Health", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "IsPlayer", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "IsHostile", WireValue.ZERO);

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Valid", valid);
        if (!lastName.isEmpty()) {
            tag.putString("LastName", lastName);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        valid = tag.getBoolean("Valid");
        lastName = tag.getString("LastName");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return slotPrefix + ((label == null || label.isBlank()) ? "Target Inspector" : label);
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return valid ? "[" + lastName + "]" : "[No Target]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Target Inspector" : label;
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(valid ? "[" + lastName + "]" : "[Idle]")
                        .withStyle(valid ? ChatFormatting.GREEN : ChatFormatting.GRAY)));
    }
}

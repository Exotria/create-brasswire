package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.bus.LocalGroupBusRegistry;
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
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Tier 2 3x3 {@code Action Group Broadcaster} ({@code chip:action_broadcaster}).
 *
 * <p>Pushes a single {@code CommandIn (ANY)} value in lockstep to all identically named local group
 * members within {@code Radius (4..64m)}—and when {@code CommandIn} is unwired, acts cleanly as a
 * receiver emitting {@code GroupOut (ANY)}, {@code MemberCount}, and {@code Active}.
 */
public final class ActionBroadcasterSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringInput("GroupName"),
            PortSpec.anyInput("CommandIn"),
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberInput("Radius", LocalGroupBusRegistry.DEFAULT_RADIUS).asAdvanced(),

            PortSpec.anyOutput("GroupOut"),
            PortSpec.numberOutput("MemberCount"),
            PortSpec.numberOutput("Active")
    );

    private String groupName = "action";
    private int lastMembers = 0;
    private boolean active = false;

    @Override public ChipSlotKind kind() { return ChipSlotKind.ACTION_BROADCASTER; }
    @Override public String catalogEntryId() { return "chip:action_broadcaster"; }
    @Override public ChipTier chipTier() { return ChipTier.TIER_2; }
    @Override public Item dropItem() { return ModItems.WIRE_GATE.get(); }
    @Override public boolean hasDedicatedBlockItem() { return false; }
    @Override public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return active
                ? new SlotVisual(true, "action_broadcaster_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("action_broadcaster_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    private static String nodeKey(ChipModuleHost host, int slotIndex) {
        var p = host.hostPos();
        return "action:" + p.getX() + "," + p.getY() + "," + p.getZ() + "#" + slotIndex;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        if (!(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        String rawGroup = context.getInput("GroupName").asString().trim();
        if (rawGroup.isEmpty()) {
            rawGroup = host.getSlotLabel(slotIndex).trim();
        }
        groupName = rawGroup.isEmpty() ? "action" : rawGroup;
        double radius = LocalGroupBusRegistry.clampRadius(context.getInput("Radius").asNumber());
        boolean enable = context.getInput("Enable").asBoolean();
        boolean hasCommand = host.hasSlotInputConnection(slotIndex, "CommandIn")
                || host.getSlotConstantOverrides(slotIndex).containsKey("CommandIn");
        boolean broadcasting = enable && hasCommand;
        WireValue cmd = context.getInput("CommandIn");

        Vec3 gPos = SableHelper.projectToGlobal(sl, host.hostPos());
        Vec3d pos3 = new Vec3d(gPos.x, gPos.y, gPos.z);
        String dim = sl.dimension().location().toString();

        LocalGroupBusRegistry.upsertActionMember(dim, new LocalGroupBusRegistry.ActionEntry(
                nodeKey(host, slotIndex), groupName, pos3, radius, broadcasting, cmd,
                () -> host.registerAndScheduleSlot(slotIndex)
        ));

        LocalGroupBusRegistry.ActionSample sample = LocalGroupBusRegistry.sampleActionGroup(dim, groupName, pos3, radius);
        boolean visChanged = (sample.active() != active);
        active = sample.active();
        lastMembers = sample.memberCount();
        if (visChanged) {
            host.syncVisualsThrottled();
        }

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "GroupOut", sample.value());
        changed |= host.setSlotOutput(slotIndex, "MemberCount", WireValue.ofNumber(lastMembers));
        changed |= host.setSlotOutput(slotIndex, "Active", WireValue.ofNumber(active ? 1.0 : 0.0));
        return changed;
    }

    @Override
    public void onServerUnload(ChipModuleHost host, int slotIndex) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            LocalGroupBusRegistry.removeActionMember(sl.dimension().location().toString(), nodeKey(host, slotIndex));
        }
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        onServerUnload(host, slotIndex);
    }

    @Override public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putString("ActionGroup", groupName);
        tag.putBoolean("ActionActive", active);
        tag.putInt("ActionMembers", lastMembers);
    }

    @Override public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        if (tag.contains("ActionGroup", Tag.TAG_STRING)) groupName = tag.getString("ActionGroup");
        active = tag.getBoolean("ActionActive");
        lastMembers = tag.getInt("ActionMembers");
    }

    @Override public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("ActionActive");
        tag.remove("ActionMembers");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            host.registerAndScheduleSlot(slotIndex);
            return true;
        }
        return false;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return slotPrefix + "Action Group [" + groupName + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(slotTag + "Action Group ('" + groupName + "')").withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("Members: " + lastMembers + (active ? " · LIVE" : " · IDLE"))
                .withStyle(active ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }
}

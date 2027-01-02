package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.ResonanceTagRegistry;
import com.exotria.createbrasswire.core.sensor.ResonanceTagRegistry.QueryResult;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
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
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 3x3 {@code Tag Sensor} ({@code chip:tag_sensor}) querying {@link ResonanceTagRegistry}
 * in {@code O(active tags)} with zero chunk/entity scans.
 */
public final class TagSensorSlotModule implements ChipSlotModule {

    private static final int POLL_INTERVAL_TICKS = 4;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringInput("MatchTag"),
            PortSpec.numberInput("Radius", ResonanceTagRegistry.DEFAULT_RADIUS),
            PortSpec.numberInput("MatchColor", -1.0).asAdvanced(),

            PortSpec.numberOutput("Detected"),
            PortSpec.numberOutput("MatchCount"),
            PortSpec.numberOutput("Distance"),
            PortSpec.vectorOutput("WorldPos"),
            PortSpec.vectorOutput("LocalOffset")
    );

    private String wiredMatchTag = "";
    private double radius = ResonanceTagRegistry.DEFAULT_RADIUS;
    private int matchColor = -1;
    private boolean detected = false;
    private int matchCount = 0;
    private double lastDist = 0.0;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.TAG_SENSOR; }

    @Override
    public String catalogEntryId() { return "chip:tag_sensor"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_2; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return detected
                ? new SlotVisual(true, "tag_sensor_detected", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("tag_sensor_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    private String resolveFilterTag(ChipModuleHost host, int slotIndex) {
        String w = ResonanceTagRegistry.normalizeTag(wiredMatchTag);
        return w.isEmpty() ? ResonanceTagRegistry.normalizeTag(host.getSlotLabel(slotIndex)) : w;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        wiredMatchTag = ResonanceTagRegistry.normalizeTag(context.getInput("MatchTag").asString());
        radius = ResonanceTagRegistry.clampRadius(context.getInput("Radius").asNumber());
        double colRaw = context.getInput("MatchColor").asNumber();
        matchColor = (Double.isFinite(colRaw) && colRaw >= 0.0)
                ? ResonanceTagRegistry.clampColorIndex((int) Math.rint(colRaw))
                : -1;
        if (host.hostLevel() instanceof ServerLevel sl) {
            return pollTags(host, slotIndex, sl);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return host.isContraptionHost() ? 0 : POLL_INTERVAL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            if (pollTags(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean pollTags(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        String dim = sl.dimension().location().toString();
        NodeAddr self = NodeAddr.of(PosUtil.toGrid(host.hostPos()), slotIndex);
        Vec3 myCenterLocal = Vec3.atCenterOf(host.hostPos());
        Vec3 myWorld = SableHelper.projectToGlobal(sl, myCenterLocal);
        QueryResult res = ResonanceTagRegistry.queryNearest(
                dim,
                self,
                new Vec3d(myWorld.x, myWorld.y, myWorld.z),
                resolveFilterTag(host, slotIndex),
                matchColor,
                radius
        );

        Vec3d localOff = Vec3d.ZERO;
        if (res.detected()) {
            Vec3 targetInMyFrame = SableHelper.projectGlobalToLocal(
                    sl, host.hostPos(),
                    new Vec3(res.closestWorldPos().x(), res.closestWorldPos().y(), res.closestWorldPos().z()));
            localOff = new Vec3d(
                    targetInMyFrame.x - myCenterLocal.x,
                    targetInMyFrame.y - myCenterLocal.y,
                    targetInMyFrame.z - myCenterLocal.z
            );
        }

        boolean visualChanged = detected != res.detected();
        detected = res.detected();
        matchCount = res.matchCount();
        lastDist = res.closestDistance();

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Detected", WireValue.ofBoolean(res.detected()));
        changed |= host.setSlotOutput(slotIndex, "MatchCount", WireValue.ofNumber(res.matchCount()));
        changed |= host.setSlotOutput(slotIndex, "Distance", WireValue.ofNumber(res.closestDistance()));
        changed |= host.setSlotOutput(slotIndex, "WorldPos", WireValue.ofVector(res.closestWorldPos()));
        changed |= host.setSlotOutput(slotIndex, "LocalOffset", WireValue.ofVector(localOff));

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Det", detected);
        tag.putInt("Cnt", matchCount);
        tag.putDouble("Dist", lastDist);
        if (!clientSync) {
            tag.putDouble("Rad", radius);
            tag.putInt("Col", matchColor);
            if (!wiredMatchTag.isEmpty()) {
                tag.putString("Tag", wiredMatchTag);
            }
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        detected = tag.getBoolean("Det");
        matchCount = Math.max(0, tag.getInt("Cnt"));
        lastDist = Math.max(0.0, tag.getDouble("Dist"));
        radius = tag.contains("Rad") ? ResonanceTagRegistry.clampRadius(tag.getDouble("Rad")) : ResonanceTagRegistry.DEFAULT_RADIUS;
        matchColor = tag.contains("Col") ? tag.getInt("Col") : -1;
        wiredMatchTag = ResonanceTagRegistry.normalizeTag(tag.getString("Tag"));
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
        return slotPrefix + ((label == null || label.isBlank()) ? "Tag Sensor" : label);
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return detected ? String.format(Locale.ROOT, "[%d · %.1fm]", matchCount, lastDist) : "[Searching]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Tag Sensor" : label;
        String filter = resolveFilterTag(host, slotIndex);
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(detected ? String.format(Locale.ROOT, "[Found %d · %.1fm]", matchCount, lastDist) : "[Clear]")
                        .withStyle(detected ? ChatFormatting.GREEN : ChatFormatting.GRAY)));
        if (!filter.isEmpty()) {
            lines.add(Component.literal("Match: \"" + filter + "\"").withStyle(ChatFormatting.AQUA));
        }
    }
}

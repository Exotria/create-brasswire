package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.ProximityAndRangeMath;
import com.exotria.createbrasswire.core.sensor.ProximityAndRangeMath.ProximityCandidate;
import com.exotria.createbrasswire.core.sensor.ProximityAndRangeMath.ProximityResult;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Tier 2 3x3 {@code Sublevel / Contraption Proximity Sensor} ({@code chip:sublevel_proximity}).
 *
 * <p>Detects nearby Sable SubLevels (via {@link SableCompanion#getAllIntersecting}) and moving
 * Create {@link AbstractContraptionEntity} instances within {@code Radius (2..48m)}, excluding
 * its own containing sublevel. Outputs {@code Detected}, {@code ClosestSubLevel (Target)},
 * {@code Distance}, {@code RelativePos (Vec3)}, and {@code [Adv] Count}.
 */
public final class SublevelProximitySlotModule implements ChipSlotModule {

    private static final int POLL_INTERVAL_TICKS = 6; // ~3.3 Hz staggered
    private static final int MAX_CONTRAPTIONS = 32;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Radius", ProximityAndRangeMath.PROX_DEFAULT_RADIUS),

            PortSpec.numberOutput("Detected"),
            PortSpec.targetOutput("ClosestSubLevel"),
            PortSpec.numberOutput("Distance"),
            PortSpec.vectorOutput("RelativePos"),
            PortSpec.numberOutput("Count").asAdvanced()
    );

    private double radius = ProximityAndRangeMath.PROX_DEFAULT_RADIUS;
    private boolean detected = false;
    private int lastCount = 0;
    private double lastDistance = 0.0;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.SUBLEVEL_PROXIMITY; }

    @Override
    public String catalogEntryId() { return "chip:sublevel_proximity"; }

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
                ? new SlotVisual(true, "sublevel_proximity_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("sublevel_proximity_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        radius = ProximityAndRangeMath.clampProximityRadius(context.getInput("Radius").asNumber());
        if (host.hostLevel() instanceof ServerLevel sl) {
            return pollProximity(host, slotIndex, sl);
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
            if (pollProximity(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean pollProximity(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        Vec3 selfGlobal = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(host.hostPos()));
        Vec3d sensorPos = new Vec3d(selfGlobal.x, selfGlobal.y, selfGlobal.z);
        String dimId = sl.dimension().location().toString();

        AABB searchAabb = new AABB(
                selfGlobal.x - radius, selfGlobal.y - radius, selfGlobal.z - radius,
                selfGlobal.x + radius, selfGlobal.y + radius, selfGlobal.z + radius
        );

        List<ProximityCandidate> candidates = new ArrayList<>();

        // 1. Nearby Sable SubLevels (excluding our own containing sublevel)
        SubLevelAccess selfSub = SableHelper.getContaining(sl, host.hostPos());
        UUID selfSubId = selfSub != null ? selfSub.getUniqueId() : null;
        try {
            Iterable<? extends SubLevelAccess> subs = SableCompanion.INSTANCE.getAllIntersecting(
                    sl, new BoundingBox3d(searchAabb));
            if (subs != null) {
                for (SubLevelAccess sub : subs) {
                    if (sub == null) {
                        continue;
                    }
                    UUID id = sub.getUniqueId();
                    if (selfSubId != null && selfSubId.equals(id)) {
                        continue;
                    }
                    BoundingBox3dc bb = sub.boundingBox();
                    if (bb == null) {
                        continue;
                    }
                    Vector3d centerLocal = bb.center();
                    Pose3dc pose = sub.logicalPose();
                    Vec3 globalCenter = pose != null
                            ? pose.transformPosition(new Vec3(centerLocal.x, centerLocal.y, centerLocal.z))
                            : new Vec3(centerLocal.x, centerLocal.y, centerLocal.z);
                    String label = sub.getName() != null ? sub.getName() : "SubLevel";
                    candidates.add(new ProximityCandidate(
                            TargetRef.ofSublevel(id, dimId, label),
                            new Vec3d(globalCenter.x, globalCenter.y, globalCenter.z)
                    ));
                }
            }
        } catch (Throwable ignored) {
            // Sable optional runtime safety fallback
        }

        // 2. Nearby Create moving Contraptions
        List<AbstractContraptionEntity> contraptions = new ArrayList<>();
        sl.getEntities(
                EntityTypeTest.forClass(AbstractContraptionEntity.class),
                searchAabb,
                e -> e.isAlive() && !e.isRemoved(),
                contraptions,
                MAX_CONTRAPTIONS
        );
        for (AbstractContraptionEntity ce : contraptions) {
            Vec3 pos = ce.getBoundingBox().getCenter();
            candidates.add(new ProximityCandidate(
                    TargetRef.ofEntity(ce.getUUID(), dimId, ce.getName().getString()),
                    new Vec3d(pos.x, pos.y, pos.z)
            ));
        }

        ProximityResult res = ProximityAndRangeMath.selectClosest(sensorPos, radius, candidates);
        Vec3d relOut = Vec3d.ZERO;
        if (res.detected()) {
            Vec3 localTarget = SableHelper.projectGlobalToLocal(sl, host.hostPos(),
                    new Vec3(res.closestWorldPos().x(), res.closestWorldPos().y(), res.closestWorldPos().z()));
            Vec3 selfLocal = Vec3.atCenterOf(host.hostPos());
            relOut = new Vec3d(localTarget.x - selfLocal.x, localTarget.y - selfLocal.y, localTarget.z - selfLocal.z);
        }

        boolean visualChanged = detected != res.detected();
        detected = res.detected();
        lastCount = res.count();
        lastDistance = res.distance();

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Detected", WireValue.ofBoolean(detected));
        changed |= host.setSlotOutput(slotIndex, "ClosestSubLevel", WireValue.ofTarget(res.closestTarget()));
        changed |= host.setSlotOutput(slotIndex, "Distance", WireValue.ofNumber(lastDistance));
        changed |= host.setSlotOutput(slotIndex, "RelativePos", WireValue.ofVector(relOut.x(), relOut.y(), relOut.z()));
        changed |= host.setSlotOutput(slotIndex, "Count", WireValue.ofNumber(lastCount));
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("ProxDetected", detected);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        detected = tag.getBoolean("ProxDetected");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("ProxDetected");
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
                ? slotPrefix + "Sublevel Proximity"
                : slotPrefix + "Proximity [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String header = label.isEmpty() ? "Sublevel / Contraption Sensor" : "Proximity (" + label + ")";
        lines.add(Component.literal(slotTag + header).withStyle(ChatFormatting.GOLD));
        if (detected) {
            lines.add(Component.literal(String.format(Locale.ROOT,
                            "Detected: %d | Nearest: %.1fm", lastCount, lastDistance))
                    .withStyle(ChatFormatting.AQUA));
        } else {
            lines.add(Component.literal(String.format(Locale.ROOT, "Clear (Radius %.0fm)", radius))
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}

package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.ProximityAndRangeMath;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 3x3 {@code Compact Ultrasonic Rangefinder} ({@code chip:ultrasonic_rangefinder}).
 *
 * <p>Short-range ({@code 1..16} block) fixed-axis acoustic raycast shooting straight out of the
 * board's mounting face normal at {@code 5 Hz} staggered—built for compact drone obstacle avoidance
 * and automatic landing gear flare.
 */
public final class UltrasonicRangefinderSlotModule implements ChipSlotModule {

    private static final int POLL_INTERVAL_TICKS = 4; // 5 Hz staggered

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("MaxRange", ProximityAndRangeMath.ULTRA_DEFAULT_RANGE),
            PortSpec.numberInput("DetectFluids", 0.0).asAdvanced(),

            PortSpec.numberOutput("Distance"),
            PortSpec.numberOutput("Hit"),
            PortSpec.vectorOutput("HitPos"),
            PortSpec.vectorOutput("HitNormal").asAdvanced()
    );

    private double maxRange = ProximityAndRangeMath.ULTRA_DEFAULT_RANGE;
    private boolean detectFluids = false;
    private boolean hit = false;
    private double lastDistance = ProximityAndRangeMath.ULTRA_DEFAULT_RANGE;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.ULTRASONIC_RANGEFINDER; }

    @Override
    public String catalogEntryId() { return "chip:ultrasonic_rangefinder"; }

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
        return hit
                ? new SlotVisual(true, "ultrasonic_hit", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("ultrasonic_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        maxRange = ProximityAndRangeMath.clampUltrasonicRange(context.getInput("MaxRange").asNumber());
        detectFluids = context.getInput("DetectFluids").asBoolean();
        if (host.hostLevel() instanceof ServerLevel sl) {
            return ping(host, slotIndex, sl);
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
            if (ping(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean ping(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        Direction localOut = resolveSurfaceOutwardNormal(host.hostBlockState());
        Vec3 localDir = new Vec3(localOut.getStepX(), localOut.getStepY(), localOut.getStepZ());
        Vec3 globalDir = SableHelper.localDirToGlobal(sl, host.hostPos(), localDir).normalize();
        Vec3 origin = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(host.hostPos()));
        // Start just past the thin board's own block boundary so the board never self-hits
        Vec3 start = origin.add(globalDir.scale(0.52));
        Vec3 end = start.add(globalDir.scale(maxRange));

        BlockHitResult res = sl.clip(new ClipContext(
                start,
                end,
                ClipContext.Block.COLLIDER,
                detectFluids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE,
                CollisionContext.empty()
        ));

        boolean didHit = res.getType() == HitResult.Type.BLOCK;
        double dist;
        Vec3 hitPos;
        Vec3 hitNormal;
        if (didHit) {
            hitPos = res.getLocation();
            dist = Math.min(maxRange, start.distanceTo(hitPos));
            Direction face = res.getDirection();
            hitNormal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        } else {
            dist = maxRange;
            hitPos = end;
            hitNormal = Vec3.ZERO;
        }

        boolean visualChanged = hit != didHit;
        hit = didHit;
        lastDistance = dist;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Distance", WireValue.ofNumber(dist));
        changed |= host.setSlotOutput(slotIndex, "Hit", WireValue.ofBoolean(didHit));
        changed |= host.setSlotOutput(slotIndex, "HitPos", WireValue.ofVector(hitPos.x, hitPos.y, hitPos.z));
        changed |= host.setSlotOutput(slotIndex, "HitNormal", WireValue.ofVector(hitNormal.x, hitNormal.y, hitNormal.z));
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    private static Direction resolveSurfaceOutwardNormal(@Nullable BlockState state) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return Direction.UP;
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) {
            return Direction.UP;
        }
        if (face == AttachFace.CEILING) {
            return Direction.DOWN;
        }
        return state.getValue(AbstractWireBlock.FACING);
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("UltraHit", hit);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        hit = tag.getBoolean("UltraHit");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("UltraHit");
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
                ? slotPrefix + "Ultrasonic Rangefinder"
                : slotPrefix + "Ultrasonic [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String header = label.isEmpty() ? "Ultrasonic Rangefinder" : "Ultrasonic (" + label + ")";
        lines.add(Component.literal(slotTag + header).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal(String.format(Locale.ROOT,
                        hit ? "Echo: %.2fm (Max %.0fm)" : "Clear (>%.0fm)", lastDistance, maxRange))
                .withStyle(hit ? ChatFormatting.AQUA : ChatFormatting.GRAY));
    }
}

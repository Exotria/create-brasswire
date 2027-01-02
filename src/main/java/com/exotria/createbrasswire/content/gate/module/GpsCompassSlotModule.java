package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.GpsNavigationMath;
import com.exotria.createbrasswire.core.sensor.GpsNavigationMath.NavSolution;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Tier 1 3x3 {@code GPS / Compass Navigation Chip} ({@code chip:gps_compass}).
 *
 * <p>Outputs Sable-aware {@code Position}, {@code Velocity (m/s)}, and {@code Facing}, plus
 * Compass / Lodestone / Toolgun-linked / wired waypoint navigation ({@code TargetPos},
 * {@code Direction}, {@code Heading}, {@code Distance}, {@code Valid}). Right-click with any
 * Vanilla Compass or Lodestone Compass to lock its target coordinates (Shift+Right-click clears).
 */
public final class GpsCompassSlotModule implements ChipSlotModule {

    private static final int ACTIVE_POLL_TICKS = 4;
    private static final int STATIC_POLL_TICKS = 20;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.vectorInput("Waypoint").asAdvanced(),

            PortSpec.vectorOutput("Position"),
            PortSpec.vectorOutput("Velocity"),
            PortSpec.vectorOutput("Facing"),
            PortSpec.vectorOutput("TargetPos"),
            PortSpec.vectorOutput("Direction"),
            PortSpec.numberOutput("Heading"),
            PortSpec.numberOutput("Distance"),
            PortSpec.numberOutput("Valid")
    );

    private boolean hasStoredTarget = false;
    private Vec3d storedTarget = Vec3d.ZERO;
    private String storedTargetDim = "";
    private boolean hasWiredWaypoint = false;
    private Vec3d wiredWaypoint = Vec3d.ZERO;
    private boolean validNav = false;
    private double lastHeading = 0.0;
    private double lastDistance = 0.0;
    private boolean inSubLevel = false;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.GPS_COMPASS; }

    @Override
    public String catalogEntryId() { return "chip:gps_compass"; }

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
        return validNav
                ? new SlotVisual(true, "gps_compass_locked", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("gps_compass_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || hasStoredTarget;
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            ItemStack held = player.getMainHandItem();
            if (held.is(Items.COMPASS)) {
                LodestoneTracker tracker = held.get(DataComponents.LODESTONE_TRACKER);
                if (tracker != null && tracker.target().isPresent()) {
                    GlobalPos gp = tracker.target().get();
                    storedTarget = new Vec3d(gp.pos().getX() + 0.5, gp.pos().getY() + 0.5, gp.pos().getZ() + 0.5);
                    storedTargetDim = gp.dimension().location().toString();
                } else {
                    BlockPos spawn = sl.getSharedSpawnPos();
                    storedTarget = new Vec3d(spawn.getX() + 0.5, spawn.getY() + 0.5, spawn.getZ() + 0.5);
                    storedTargetDim = sl.dimension().location().toString();
                }
                hasStoredTarget = true;
                sampleAndEmit(host, slotIndex, sl);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                sl.playSound(null, host.hostPos(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.BLOCKS, 0.5f, 1.25f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.gps_target_set",
                        String.format(Locale.ROOT, "%.0f, %.0f, %.0f", storedTarget.x(), storedTarget.y(), storedTarget.z())), true);
                return InteractionResult.SUCCESS;
            }
            if (player.isShiftKeyDown() && hasStoredTarget) {
                hasStoredTarget = false;
                storedTarget = Vec3d.ZERO;
                storedTargetDim = "";
                sampleAndEmit(host, slotIndex, sl);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                player.displayClientMessage(Component.translatable("message.create_brasswire.gps_target_cleared"), true);
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.sidedSuccess(host.hostLevel() != null && host.hostLevel().isClientSide);
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        if (target == null || target.kind() != TargetRef.Kind.BLOCK || target.blockPos() == null) {
            return false;
        }
        BlockPos bp = PosUtil.toBlock(target.blockPos());
        Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(bp));
        storedTarget = new Vec3d(global.x, global.y, global.z);
        storedTargetDim = target.dimensionId().isEmpty() ? sl.dimension().location().toString() : target.dimensionId();
        hasStoredTarget = true;
        sampleAndEmit(host, slotIndex, sl);
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        player.displayClientMessage(Component.translatable("message.create_brasswire.gps_target_set",
                String.format(Locale.ROOT, "%.0f, %.0f, %.0f", storedTarget.x(), storedTarget.y(), storedTarget.z())), true);
        return true;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        hasWiredWaypoint = host.hasSlotInputConnection(slotIndex, "Waypoint");
        wiredWaypoint = context.getInput("Waypoint").asVector();
        if (host.hostLevel() instanceof ServerLevel sl) {
            return sampleAndEmit(host, slotIndex, sl);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (host.isContraptionHost()) {
            return 0;
        }
        return inSubLevel ? ACTIVE_POLL_TICKS : STATIC_POLL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            if (sampleAndEmit(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean sampleAndEmit(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        SableHelper.TelemetrySnapshot snap = SableHelper.sampleTelemetry(sl, host.hostPos());
        boolean wasSub = inSubLevel;
        inSubLevel = snap.inSubLevel();
        if (wasSub != inSubLevel) {
            host.refreshHostPollSchedule();
        }
        Vec3d pos = snap.globalPosition();
        Vec3d velMps = new Vec3d(
                snap.velocityBlocksPerTick().x() * 20.0,
                snap.velocityBlocksPerTick().y() * 20.0,
                snap.velocityBlocksPerTick().z() * 20.0
        );

        Vec3 localFacing = resolveHostNormal(host.hostBlockState());
        Vec3 worldFacing = SableHelper.localDirToGlobal(sl, host.hostPos(), localFacing);
        Vec3d facingVec = new Vec3d(worldFacing.x, worldFacing.y, worldFacing.z);

        String myDim = sl.dimension().location().toString();
        boolean useTarget = false;
        Vec3d targetPos = Vec3d.ZERO;
        if (hasWiredWaypoint) {
            useTarget = true;
            targetPos = wiredWaypoint;
        } else if (hasStoredTarget && (storedTargetDim.isEmpty() || storedTargetDim.equals(myDim))) {
            useTarget = true;
            targetPos = storedTarget;
        }

        NavSolution nav = GpsNavigationMath.solve(pos, targetPos, useTarget);
        boolean visualChanged = validNav != nav.valid();
        validNav = nav.valid();
        lastHeading = nav.headingDeg();
        lastDistance = nav.distance();

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Position", WireValue.ofVector(pos));
        changed |= host.setSlotOutput(slotIndex, "Velocity", WireValue.ofVector(velMps));
        changed |= host.setSlotOutput(slotIndex, "Facing", WireValue.ofVector(facingVec));
        changed |= host.setSlotOutput(slotIndex, "TargetPos", WireValue.ofVector(nav.targetPos()));
        changed |= host.setSlotOutput(slotIndex, "Direction", WireValue.ofVector(nav.unitDirection()));
        changed |= host.setSlotOutput(slotIndex, "Heading", WireValue.ofNumber(nav.headingDeg()));
        changed |= host.setSlotOutput(slotIndex, "Distance", WireValue.ofNumber(nav.distance()));
        changed |= host.setSlotOutput(slotIndex, "Valid", WireValue.ofBoolean(nav.valid()));

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    private static Vec3 resolveHostNormal(@Nullable BlockState state) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return new Vec3(0.0, 1.0, 0.0);
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        Direction dir = switch (face) {
            case FLOOR -> Direction.UP;
            case CEILING -> Direction.DOWN;
            case WALL -> state.getValue(AbstractWireBlock.FACING);
        };
        return new Vec3(dir.getStepX(), dir.getStepY(), dir.getStepZ());
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Valid", validNav);
        tag.putDouble("Hdg", lastHeading);
        tag.putDouble("Dist", lastDistance);
        if (hasStoredTarget) {
            tag.putBoolean("HasT", true);
            tag.putDouble("TX", storedTarget.x());
            tag.putDouble("TY", storedTarget.y());
            tag.putDouble("TZ", storedTarget.z());
            if (!storedTargetDim.isEmpty()) {
                tag.putString("TDim", storedTargetDim);
            }
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        validNav = tag.getBoolean("Valid");
        lastHeading = tag.getDouble("Hdg");
        lastDistance = Math.max(0.0, tag.getDouble("Dist"));
        hasStoredTarget = tag.getBoolean("HasT");
        if (hasStoredTarget) {
            storedTarget = new Vec3d(tag.getDouble("TX"), tag.getDouble("TY"), tag.getDouble("TZ"));
            storedTargetDim = tag.getString("TDim");
        } else {
            storedTarget = Vec3d.ZERO;
            storedTargetDim = "";
        }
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
        return slotPrefix + ((label == null || label.isBlank()) ? "GPS / Compass" : label);
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return validNav ? String.format(Locale.ROOT, "[%.0f° · %.1fm]", lastHeading, lastDistance) : "[GPS]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "GPS / Compass" : label;
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(validNav
                                ? String.format(Locale.ROOT, "[%.0f° · %.1fm]", lastHeading, lastDistance)
                                : "[No Waypoint]")
                        .withStyle(validNav ? ChatFormatting.AQUA : ChatFormatting.GRAY)));
    }
}

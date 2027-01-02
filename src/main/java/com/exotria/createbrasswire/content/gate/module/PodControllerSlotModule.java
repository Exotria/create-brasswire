package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.seat.PodSeatManager;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.seat.PodControllerLogic;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tier 2 polymorphic 3x3 module linking a circuit board to any Create or Brasswire Seat block.
 *
 * <p>Provides event-driven mount locking, rising-edge ejection with clamped velocity, zero-mixin
 * Shift double-tap dismount protection, and live pilot telemetry while sleeping at zero CPU cost
 * when the linked seat is unoccupied.
 */
public final class PodControllerSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 2;
    private static final double VEC_EPSILON = 1e-4;
    private static final double SCALAR_EPSILON = 1e-3;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("AllowMount", 1.0),
            PortSpec.numberInput("Eject", 0.0),
            PortSpec.vectorInput("EjectDir").asAdvanced(),

            PortSpec.numberOutput("Occupied"),
            PortSpec.numberOutput("W"),
            PortSpec.numberOutput("A"),
            PortSpec.numberOutput("S"),
            PortSpec.numberOutput("D"),
            PortSpec.numberOutput("Space"),
            PortSpec.numberOutput("Shift"),
            PortSpec.numberOutput("Throttle"),
            PortSpec.numberOutput("Steer"),
            PortSpec.numberOutput("PrimaryClick"),
            PortSpec.numberOutput("SecondaryClick"),
            PortSpec.numberOutput("Scroll"),
            PortSpec.vectorOutput("LookVec"),
            PortSpec.vectorOutput("AimPos"),
            PortSpec.vectorOutput("EyeAngles"),

            PortSpec.numberOutput("AuxKey_1").asAdvanced(),
            PortSpec.numberOutput("AuxKey_2").asAdvanced(),
            PortSpec.numberOutput("AuxKey_3").asAdvanced(),
            PortSpec.numberOutput("AuxKey_4").asAdvanced(),
            PortSpec.targetOutput("Pilot").asAdvanced(),
            PortSpec.stringOutput("PilotName").asAdvanced(),
            PortSpec.numberOutput("Health").asAdvanced(),
            PortSpec.numberOutput("MaxHealth").asAdvanced(),
            PortSpec.vectorOutput("PilotPos").asAdvanced()
    );

    @Nullable
    private GridPos seatOffset = null;
    private String seatLabel = "";
    private boolean shiftDoubleTapProtect = true;
    private double aimRange = PodControllerLogic.DEFAULT_AIM_RANGE;
    private PodControllerLogic.SeatedKeybindMode keybindMode = PodControllerLogic.SeatedKeybindMode.AUTO;
    private int[] auxKeyCodes = PodControllerLogic.defaultAuxKeyCodes();
    private boolean allowMount = true;
    private boolean lastEjectInput = false;
    private boolean occupied = false;
    @Nullable
    private UUID activePilotUuid = null;

    public boolean hasLink() {
        return seatOffset != null && !seatOffset.isZero();
    }

    @Nullable
    public GridPos getSeatOffset() {
        return seatOffset;
    }

    public String getSeatLabel() {
        return seatLabel;
    }

    public boolean isShiftDoubleTapProtect() {
        return shiftDoubleTapProtect;
    }

    public double getAimRange() {
        return aimRange;
    }

    public PodControllerLogic.SeatedKeybindMode getKeybindMode() {
        return keybindMode;
    }

    public int[] getAuxKeyCodesCopy() {
        return java.util.Arrays.copyOf(auxKeyCodes, PodControllerLogic.AUX_KEY_COUNT);
    }

    public boolean hasWiredAuxKey(ServerLevel sl, BlockPos boardPos, int slotIndex) {
        var subs = com.exotria.createbrasswire.world.LevelWireGraphHost.get(sl).engine()
                .getSubscribers(com.exotria.createbrasswire.core.port.NodeAddr.of(PosUtil.toGrid(boardPos), slotIndex));
        for (var ref : subs) {
            if (ref.sourcePortId().startsWith("AuxKey_")) {
                return true;
            }
        }
        return false;
    }

    public boolean hasWiredScroll(ServerLevel sl, BlockPos boardPos, int slotIndex) {
        var subs = com.exotria.createbrasswire.world.LevelWireGraphHost.get(sl).engine()
                .getSubscribers(com.exotria.createbrasswire.core.port.NodeAddr.of(PosUtil.toGrid(boardPos), slotIndex));
        for (var ref : subs) {
            if ("Scroll".equals(ref.sourcePortId())) {
                return true;
            }
        }
        return false;
    }

    public boolean isAllowMount() {
        return allowMount;
    }

    public boolean isOccupied() {
        return occupied;
    }

    @Nullable
    private BlockPos resolveSeatPos(ChipModuleHost host) {
        if (!hasLink()) {
            return null;
        }
        return host.hostPos().offset(seatOffset.x(), seatOffset.y(), seatOffset.z());
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.POD_CONTROLLER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:pod_controller";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_GATE.get();
    }

    @Override
    public boolean hasDedicatedBlockItem() {
        return false;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        if (!hasLink()) {
            return SlotVisual.of("pod_unlinked");
        }
        if (!allowMount) {
            return new SlotVisual(true, "pod_locked", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true);
        }
        if (occupied) {
            return new SlotVisual(true, "pod_occupied", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true);
        }
        return SlotVisual.of("pod_linked");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isPodControllerStateful(label, hasLink(), shiftDoubleTapProtect, aimRange);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (host.isContraptionHost() || !hasLink() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        BlockPos seatPos = resolveSeatPos(host);
        if (seatPos != null) {
            PodSeatManager.registerLink(sl, seatPos, host.hostPos(), slotIndex);
            if (occupied) {
                host.requestHostActiveTick();
            }
        }
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        if (host.isContraptionHost() || !hasLink() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        BlockPos seatPos = resolveSeatPos(host);
        if (seatPos != null) {
            PodSeatManager.registerLink(sl, seatPos, host.hostPos(), slotIndex);
            host.requestHostActiveTick();
        }
    }

    @Override
    public void onServerUnload(ChipModuleHost host, int slotIndex) {
        onRemovedFromBoard(host, slotIndex);
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        if (host.isContraptionHost() || !hasLink() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        BlockPos seatPos = resolveSeatPos(host);
        if (seatPos != null) {
            PodSeatManager.unregisterLink(sl, seatPos, host.hostPos(), slotIndex);
        }
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        if (target == null || target.kind() != TargetRef.Kind.BLOCK || target.blockPos() == null) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.pod_not_seat"), true);
            return false;
        }
        String levelDim = sl.dimension().location().toString();
        if (!target.dimensionId().isEmpty() && !levelDim.equals(target.dimensionId())) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.pod_too_far"), true);
            return false;
        }
        BlockPos rawPos = PosUtil.toBlock(target.blockPos());
        if (!sl.isLoaded(rawPos)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.pod_not_seat"), true);
            return false;
        }
        BlockState seatState = sl.getBlockState(rawPos);
        if (!(seatState.getBlock() instanceof SeatBlock)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.pod_not_seat"), true);
            return false;
        }

        BlockPos primaryPos = PodSeatManager.resolvePrimarySeatPos(sl, rawPos);
        GridPos nextOffset = PosUtil.toGrid(primaryPos).subtract(PosUtil.toGrid(host.hostPos()));
        if (!PodControllerLogic.isLinkOffsetWithinRange(nextOffset)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.pod_too_far"), true);
            return false;
        }

        BlockPos oldPos = resolveSeatPos(host);
        if (oldPos != null) {
            PodSeatManager.unregisterLink(sl, oldPos, host.hostPos(), slotIndex);
        }

        seatOffset = nextOffset;
        seatLabel = ModuleConfigPolicy.sanitizeLabel(target.label());
        occupied = false;
        activePilotUuid = null;

        PodSeatManager.registerLink(sl, primaryPos, host.hostPos(), slotIndex);
        host.registerAndScheduleSlot(slotIndex);
        host.requestHostActiveTick();
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean nextAllow = context.getInput("AllowMount").asBoolean();
        if (nextAllow != allowMount) {
            allowMount = nextAllow;
            host.markPersistenceDirty();
            host.syncVisualsThrottled();
        }

        boolean ejectNow = context.getInput("Eject").asBoolean();
        boolean rising = ejectNow && !lastEjectInput;
        lastEjectInput = ejectNow;

        if (rising && hasLink() && !host.isContraptionHost() && host.hostLevel() instanceof ServerLevel sl) {
            Vec3d ejectDir = context.getInput("EjectDir").asVector();
            ejectOccupant(sl, host, ejectDir);
        }
        return false;
    }

    private void ejectOccupant(ServerLevel sl, ChipModuleHost host, Vec3d rawDir) {
        BlockPos seatPos = resolveSeatPos(host);
        if (seatPos == null || !sl.isLoaded(seatPos)) {
            return;
        }
        List<SeatEntity> seats = sl.getEntitiesOfClass(SeatEntity.class, new AABB(seatPos).inflate(0.25));
        Vec3d clamped = PodControllerLogic.clampEjectVelocity(rawDir);
        boolean ejectedAny = false;
        for (SeatEntity seat : seats) {
            List<Entity> passengers = new ArrayList<>(seat.getPassengers());
            for (Entity rider : passengers) {
                rider.stopRiding();
                if (clamped.lengthSquared() > 1e-6) {
                    rider.setDeltaMovement(clamped.x(), clamped.y(), clamped.z());
                    rider.hurtMarked = true;
                }
                ejectedAny = true;
            }
        }
        if (ejectedAny) {
            sl.playSound(null, seatPos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.7f, 1.15f);
            host.requestHostActiveTick();
        }
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        if (!hasLink() || host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            boolean wasOcc = occupied;
            occupied = false;
            activePilotUuid = null;
            boolean changed = clearAllOutputs(host, slotIndex);
            if (changed) {
                host.notifySlotOutputsChanged(slotIndex);
                host.markPersistenceDirty();
            }
            if (wasOcc) {
                host.syncVisualsThrottled();
            }
            return false;
        }

        BlockPos seatPos = resolveSeatPos(host);
        if (seatPos == null || !sl.isLoaded(seatPos)) {
            // Preserve last-known outputs across unloaded chunks rather than force-loading.
            return false;
        }

        Entity rider = findSeatRider(sl, seatPos);
        if (rider == null) {
            boolean wasOcc = occupied;
            occupied = false;
            activePilotUuid = null;
            boolean changed = clearAllOutputs(host, slotIndex);
            if (changed) {
                host.notifySlotOutputsChanged(slotIndex);
                host.markPersistenceDirty();
            }
            if (wasOcc) {
                host.syncVisualsThrottled();
            }
            return false;
        }

        boolean becameOcc = !occupied;
        occupied = true;
        activePilotUuid = rider.getUUID();

        int extMask = (rider instanceof ServerPlayer sp) ? PodSeatManager.getPilotExtendedInput(sp.getUUID()) : 0;
        byte mask = (byte) (extMask & PodControllerLogic.MASK_ALL);
        int scrollDelta = (rider instanceof ServerPlayer sp) ? PodSeatManager.consumePilotScroll(sp.getUUID()) : 0;

        // Re-sync client override/scroll state lazily when wires change while seated (every 10 ticks)
        if ((sl.getGameTime() & 7L) == 0L && rider instanceof ServerPlayer) {
            PodSeatManager.syncPilotClientState(sl, seatPos);
        }

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Occupied", WireValue.ONE);
        changed |= host.setSlotOutput(slotIndex, "W", WireValue.ofBoolean(PodControllerLogic.hasKey(mask, PodControllerLogic.BIT_W)));
        changed |= host.setSlotOutput(slotIndex, "A", WireValue.ofBoolean(PodControllerLogic.hasKey(mask, PodControllerLogic.BIT_A)));
        changed |= host.setSlotOutput(slotIndex, "S", WireValue.ofBoolean(PodControllerLogic.hasKey(mask, PodControllerLogic.BIT_S)));
        changed |= host.setSlotOutput(slotIndex, "D", WireValue.ofBoolean(PodControllerLogic.hasKey(mask, PodControllerLogic.BIT_D)));
        changed |= host.setSlotOutput(slotIndex, "Space", WireValue.ofBoolean(PodControllerLogic.hasKey(mask, PodControllerLogic.BIT_SPACE)));
        changed |= host.setSlotOutput(slotIndex, "Shift", WireValue.ofBoolean(PodControllerLogic.hasKey(mask, PodControllerLogic.BIT_SHIFT)));
        changed |= host.setSlotOutput(slotIndex, "Throttle", WireValue.ofNumber(PodControllerLogic.throttleAxis(mask)));
        changed |= host.setSlotOutput(slotIndex, "Steer", WireValue.ofNumber(PodControllerLogic.steerAxis(mask)));
        changed |= host.setSlotOutput(slotIndex, "PrimaryClick", WireValue.ofBoolean(PodControllerLogic.hasExtendedKey(extMask, PodControllerLogic.BIT_PRIMARY_CLICK)));
        changed |= host.setSlotOutput(slotIndex, "SecondaryClick", WireValue.ofBoolean(PodControllerLogic.hasExtendedKey(extMask, PodControllerLogic.BIT_SECONDARY_CLICK)));
        changed |= host.setSlotOutput(slotIndex, "Scroll", WireValue.ofNumber(scrollDelta));
        for (int i = 0; i < PodControllerLogic.AUX_KEY_COUNT; i++) {
            changed |= host.setSlotOutput(slotIndex, "AuxKey_" + (i + 1),
                    WireValue.ofBoolean(PodControllerLogic.hasExtendedKey(extMask, PodControllerLogic.auxBit(i))));
        }

        Vec3 look = rider.getLookAngle();
        Vec3d lookVec = new Vec3d(look.x, look.y, look.z);
        Vec3 eye = rider.getEyePosition();
        Vec3 end = eye.add(look.scale(aimRange));
        BlockHitResult hit = sl.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, rider));
        Vec3 aim = hit.getLocation();
        Vec3d aimPos = new Vec3d(aim.x, aim.y, aim.z);
        Vec3d eyeAngles = new Vec3d(rider.getXRot(), rider.getYRot(), 0.0);
        Vec3d pilotPos = new Vec3d(rider.getX(), rider.getY(), rider.getZ());

        changed |= setVecApprox(host, slotIndex, "LookVec", lookVec);
        changed |= setVecApprox(host, slotIndex, "AimPos", aimPos);
        changed |= setVecApprox(host, slotIndex, "EyeAngles", eyeAngles);

        TargetRef pilotRef = TargetRef.ofEntity(
                rider.getUUID(),
                sl.dimension().location().toString(),
                rider.getName().getString()
        );
        changed |= host.setSlotOutput(slotIndex, "Pilot", WireValue.ofTarget(pilotRef));
        changed |= host.setSlotOutput(slotIndex, "PilotName", WireValue.ofString(rider.getName().getString()));

        double health = 0.0;
        double maxHealth = 0.0;
        if (rider instanceof LivingEntity living) {
            health = living.getHealth();
            maxHealth = living.getMaxHealth();
        }
        changed |= setNumApprox(host, slotIndex, "Health", health);
        changed |= setNumApprox(host, slotIndex, "MaxHealth", maxHealth);
        changed |= setVecApprox(host, slotIndex, "PilotPos", pilotPos);

        if (changed) {
            host.notifySlotOutputsChanged(slotIndex);
            host.markPersistenceDirty();
        }
        if (becameOcc) {
            host.syncVisualsThrottled();
        }
        return true;
    }

    @Nullable
    private static Entity findSeatRider(ServerLevel sl, BlockPos seatPos) {
        List<SeatEntity> seats = sl.getEntitiesOfClass(SeatEntity.class, new AABB(seatPos).inflate(0.25));
        for (SeatEntity seat : seats) {
            for (Entity passenger : seat.getPassengers()) {
                if (passenger != null && !passenger.isRemoved()) {
                    return passenger;
                }
            }
        }
        return null;
    }

    private static boolean clearAllOutputs(ChipModuleHost host, int slotIndex) {
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Occupied", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "W", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "A", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "S", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "D", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Space", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Shift", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Throttle", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Steer", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "PrimaryClick", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "SecondaryClick", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Scroll", WireValue.ZERO);
        for (int i = 0; i < PodControllerLogic.AUX_KEY_COUNT; i++) {
            changed |= host.setSlotOutput(slotIndex, "AuxKey_" + (i + 1), WireValue.ZERO);
        }
        changed |= host.setSlotOutput(slotIndex, "LookVec", WireValue.ZERO_VECTOR);
        changed |= host.setSlotOutput(slotIndex, "AimPos", WireValue.ZERO_VECTOR);
        changed |= host.setSlotOutput(slotIndex, "EyeAngles", WireValue.ZERO_VECTOR);
        changed |= host.setSlotOutput(slotIndex, "Pilot", WireValue.EMPTY_TARGET);
        changed |= host.setSlotOutput(slotIndex, "PilotName", WireValue.EMPTY_STRING);
        changed |= host.setSlotOutput(slotIndex, "Health", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "MaxHealth", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "PilotPos", WireValue.ZERO_VECTOR);
        return changed;
    }

    private static boolean setNumApprox(ChipModuleHost host, int slotIndex, String portId, double value) {
        WireValue prev = host.getSlotOutput(slotIndex, portId);
        if (prev != null && Math.abs(prev.asNumber() - value) < SCALAR_EPSILON) {
            return false;
        }
        return host.setSlotOutput(slotIndex, portId, WireValue.ofNumber(value));
    }

    private static boolean setVecApprox(ChipModuleHost host, int slotIndex, String portId, Vec3d vec) {
        WireValue prev = host.getSlotOutput(slotIndex, portId);
        if (prev != null) {
            Vec3d pv = prev.asVector();
            if (Math.abs(pv.x() - vec.x()) < VEC_EPSILON
                    && Math.abs(pv.y() - vec.y()) < VEC_EPSILON
                    && Math.abs(pv.z() - vec.z()) < VEC_EPSILON) {
                return false;
            }
        }
        return host.setSlotOutput(slotIndex, portId, WireValue.ofVector(vec));
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("PodVer", SCHEMA_VERSION);
        if (seatOffset != null) {
            tag.putInt("SeatDX", seatOffset.x());
            tag.putInt("SeatDY", seatOffset.y());
            tag.putInt("SeatDZ", seatOffset.z());
        }
        if (!seatLabel.isEmpty()) {
            tag.putString("SeatLabel", seatLabel);
        }
        tag.putBoolean("ShiftProt", shiftDoubleTapProtect);
        tag.putDouble("AimRange", aimRange);
        tag.putInt("KeybindMode", keybindMode.id());
        tag.putIntArray("AuxKeys", auxKeyCodes);
        tag.putBoolean("AllowMount", allowMount);
        tag.putBoolean("Occupied", occupied);
        if (!clientSync) {
            if (lastEjectInput) {
                tag.putBoolean("LastEject", true);
            }
            if (activePilotUuid != null) {
                tag.putUUID("PilotUuid", activePilotUuid);
            }
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        // Default safely when reading older/partial tags
        if (tag.contains("SeatDX", Tag.TAG_INT)
                && tag.contains("SeatDY", Tag.TAG_INT)
                && tag.contains("SeatDZ", Tag.TAG_INT)) {
            GridPos loaded = new GridPos(tag.getInt("SeatDX"), tag.getInt("SeatDY"), tag.getInt("SeatDZ"));
            seatOffset = PodControllerLogic.isLinkOffsetWithinRange(loaded) ? loaded : null;
        } else {
            seatOffset = null;
        }
        seatLabel = tag.contains("SeatLabel", Tag.TAG_STRING)
                ? ModuleConfigPolicy.sanitizeLabel(tag.getString("SeatLabel"))
                : "";
        shiftDoubleTapProtect = !tag.contains("ShiftProt") || tag.getBoolean("ShiftProt");
        aimRange = tag.contains("AimRange")
                ? PodControllerLogic.sanitizeAimRange(tag.getDouble("AimRange"))
                : PodControllerLogic.DEFAULT_AIM_RANGE;
        keybindMode = tag.contains("KeybindMode", Tag.TAG_INT)
                ? PodControllerLogic.SeatedKeybindMode.byId(tag.getInt("KeybindMode"))
                : PodControllerLogic.SeatedKeybindMode.AUTO;
        auxKeyCodes = tag.contains("AuxKeys", Tag.TAG_INT_ARRAY)
                ? PodControllerLogic.sanitizeAuxKeyCodes(tag.getIntArray("AuxKeys"))
                : PodControllerLogic.defaultAuxKeyCodes();
        allowMount = !tag.contains("AllowMount") || tag.getBoolean("AllowMount");
        occupied = tag.getBoolean("Occupied");
        lastEjectInput = tag.getBoolean("LastEject");
        activePilotUuid = tag.hasUUID("PilotUuid") ? tag.getUUID("PilotUuid") : null;
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("SeatDX");
        tag.remove("SeatDY");
        tag.remove("SeatDZ");
        tag.remove("SeatLabel");
        tag.remove("AllowMount");
        tag.remove("Occupied");
        tag.remove("LastEject");
        tag.remove("PilotUuid");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        boolean syncPilot = false;
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        if (config.contains("ShiftProt")) {
            boolean nextProtect = config.getBoolean("ShiftProt");
            if (nextProtect != shiftDoubleTapProtect) {
                shiftDoubleTapProtect = nextProtect;
                syncPilot = true;
            }
        }
        if (config.contains("KeybindMode", Tag.TAG_INT)) {
            PodControllerLogic.SeatedKeybindMode nextMode =
                    PodControllerLogic.SeatedKeybindMode.byId(config.getInt("KeybindMode"));
            if (nextMode != keybindMode) {
                keybindMode = nextMode;
                syncPilot = true;
            }
        }
        if (config.contains("AuxKeys", Tag.TAG_INT_ARRAY)) {
            int[] nextKeys = PodControllerLogic.sanitizeAuxKeyCodes(config.getIntArray("AuxKeys"));
            if (!java.util.Arrays.equals(nextKeys, auxKeyCodes)) {
                auxKeyCodes = nextKeys;
                syncPilot = true;
            }
        }
        if (config.contains("AimRange")) {
            aimRange = PodControllerLogic.sanitizeAimRange(config.getDouble("AimRange"));
        }
        if (config.getBoolean("ClearLink")) {
            if (hasLink() && !host.isContraptionHost() && host.hostLevel() instanceof ServerLevel sl) {
                BlockPos seatPos = resolveSeatPos(host);
                if (seatPos != null) {
                    PodSeatManager.unregisterLink(sl, seatPos, host.hostPos(), slotIndex);
                }
            }
            seatOffset = null;
            seatLabel = "";
            occupied = false;
            activePilotUuid = null;
            if (clearAllOutputs(host, slotIndex)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
            syncPilot = false;
        }
        if (syncPilot && hasLink() && !host.isContraptionHost() && host.hostLevel() instanceof ServerLevel sl) {
            BlockPos seatPos = resolveSeatPos(host);
            if (seatPos != null) {
                PodSeatManager.syncPilotClientState(sl, seatPos);
            }
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        host.requestHostActiveTick();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = (label == null || label.isBlank()) ? "Pod Controller" : label;
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (!hasLink()) {
            return "[Unlinked]";
        }
        if (!allowMount) {
            return "[Locked]";
        }
        return occupied ? "[Occupied]" : "[Ready]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Pod Controller" : label;
        String status;
        ChatFormatting color;
        if (!hasLink()) {
            status = "Unlinked";
            color = ChatFormatting.GRAY;
        } else if (!allowMount) {
            status = "Locked";
            color = ChatFormatting.RED;
        } else if (occupied) {
            status = "Occupied";
            color = ChatFormatting.AQUA;
        } else {
            status = "Ready";
            color = ChatFormatting.GREEN;
        }
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[" + status + "]").withStyle(color)));
    }
}

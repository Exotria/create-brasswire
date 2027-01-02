package com.exotria.createbrasswire.content.seat;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.PodControllerSlotModule;
import com.exotria.createbrasswire.core.seat.PodControllerLogic;
import com.exotria.createbrasswire.network.PodControlStatePayload;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Server-authoritative seat registry linking Create &amp; Brasswire seats to {@link PodControllerSlotModule}s.
 *
 * <p>Handles event-driven mount locking, wakeups on mount/dismount/input changes, and delta-only
 * {@link PodControlStatePayload} delivery to seated pilots so unlinked seats pay zero cost.
 */
public final class PodSeatManager {

    public record ControllerKey(BlockPos boardPos, int slot) {}

    private static final class PilotStateSnapshot {
        final boolean active;
        final boolean protect;
        final boolean overrideKeybinds;
        final boolean captureScroll;
        final int[] auxKeyCodes;

        PilotStateSnapshot(boolean active, boolean protect, boolean overrideKeybinds, boolean captureScroll, int[] auxKeyCodes) {
            this.active = active;
            this.protect = protect;
            this.overrideKeybinds = overrideKeybinds;
            this.captureScroll = captureScroll;
            this.auxKeyCodes = auxKeyCodes;
        }

        boolean sameAs(PilotStateSnapshot other) {
            return other != null
                    && active == other.active
                    && protect == other.protect
                    && overrideKeybinds == other.overrideKeybinds
                    && captureScroll == other.captureScroll
                    && java.util.Arrays.equals(auxKeyCodes, other.auxKeyCodes);
        }
    }

    private static final Map<ServerLevel, Map<BlockPos, Set<ControllerKey>>> SEAT_LINKS = new WeakHashMap<>();
    private static final Map<UUID, Integer> PILOT_INPUTS = new HashMap<>();
    private static final Map<UUID, Integer> PILOT_SCROLL = new HashMap<>();
    private static final Map<UUID, PilotStateSnapshot> PILOT_CLIENT_STATE = new HashMap<>();

    private PodSeatManager() {}

    /** Resolves multi-block Brasswire seats to their canonical anchor block position. */
    public static BlockPos resolvePrimarySeatPos(Level level, BlockPos rawPos) {
        if (level != null && rawPos != null && level.isLoaded(rawPos)) {
            BlockState state = level.getBlockState(rawPos);
            if (state.getBlock() instanceof AbstractBrasswireSeatBlock seatBlock) {
                return seatBlock.resolvePrimaryPos(state, rawPos);
            }
        }
        return rawPos;
    }

    public static void registerLink(ServerLevel level, BlockPos primarySeatPos, BlockPos boardPos, int slot) {
        if (level == null || primarySeatPos == null || boardPos == null) {
            return;
        }
        BlockPos seatKey = primarySeatPos.immutable();
        ControllerKey controllerKey = new ControllerKey(boardPos.immutable(), slot);
        SEAT_LINKS.computeIfAbsent(level, ignored -> new HashMap<>())
                .computeIfAbsent(seatKey, ignored -> new HashSet<>())
                .add(controllerKey);
        syncPilotClientState(level, seatKey);
        wakeController(level, controllerKey);
    }

    public static void unregisterLink(ServerLevel level, BlockPos primarySeatPos, BlockPos boardPos, int slot) {
        if (level == null || primarySeatPos == null || boardPos == null) {
            return;
        }
        Map<BlockPos, Set<ControllerKey>> bySeat = SEAT_LINKS.get(level);
        if (bySeat == null) {
            return;
        }
        BlockPos seatKey = primarySeatPos.immutable();
        Set<ControllerKey> keys = bySeat.get(seatKey);
        if (keys == null) {
            return;
        }
        keys.remove(new ControllerKey(boardPos.immutable(), slot));
        if (keys.isEmpty()) {
            bySeat.remove(seatKey);
            if (bySeat.isEmpty()) {
                SEAT_LINKS.remove(level);
            }
        }
        syncPilotClientState(level, seatKey);
    }

    public static byte getPilotInput(UUID pilotUuid) {
        return (byte) (getPilotExtendedInput(pilotUuid) & PodControllerLogic.MASK_ALL);
    }

    public static int getPilotExtendedInput(UUID pilotUuid) {
        if (pilotUuid == null) {
            return 0;
        }
        return PILOT_INPUTS.getOrDefault(pilotUuid, 0) & PodControllerLogic.EXTENDED_MASK_ALL;
    }

    public static int consumePilotScroll(UUID pilotUuid) {
        if (pilotUuid == null) {
            return 0;
        }
        Integer delta = PILOT_SCROLL.remove(pilotUuid);
        return delta == null ? 0 : PodControllerLogic.clampScrollDelta(delta);
    }

    public static void updatePilotInput(ServerPlayer player, int rawExtendedMask, int rawScrollDelta) {
        if (player == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        Entity vehicle = player.getVehicle();
        if (!(vehicle instanceof SeatEntity seat)) {
            PILOT_INPUTS.remove(player.getUUID());
            PILOT_SCROLL.remove(player.getUUID());
            sendClientStateIfChanged(player, new PilotStateSnapshot(false, true, false, false, PodControllerLogic.defaultAuxKeyCodes()));
            return;
        }
        BlockPos primaryPos = resolvePrimarySeatPos(level, seat.blockPosition());
        List<ControllerKey> keys = getControllersSnapshot(level, primaryPos);
        if (keys.isEmpty()) {
            PILOT_INPUTS.remove(player.getUUID());
            PILOT_SCROLL.remove(player.getUUID());
            sendClientStateIfChanged(player, new PilotStateSnapshot(false, true, false, false, PodControllerLogic.defaultAuxKeyCodes()));
            return;
        }
        int cleanMask = rawExtendedMask & PodControllerLogic.EXTENDED_MASK_ALL;
        int cleanScroll = PodControllerLogic.clampScrollDelta(rawScrollDelta);
        Integer prev = PILOT_INPUTS.put(player.getUUID(), cleanMask);
        boolean scrollChanged = false;
        if (cleanScroll != 0) {
            int acc = PodControllerLogic.clampScrollDelta(PILOT_SCROLL.getOrDefault(player.getUUID(), 0) + cleanScroll);
            PILOT_SCROLL.put(player.getUUID(), acc);
            scrollChanged = true;
        }
        if (prev == null || prev != cleanMask || scrollChanged) {
            for (ControllerKey key : keys) {
                wakeController(level, key);
            }
        }
    }

    public static void syncPilotClientState(ServerLevel level, BlockPos primarySeatPos) {
        if (level == null || primarySeatPos == null || !level.isLoaded(primarySeatPos)) {
            return;
        }
        List<ControllerKey> keys = getControllersSnapshot(level, primarySeatPos);
        PilotStateSnapshot snap = buildClientSnapshot(level, keys);

        List<SeatEntity> seats = level.getEntitiesOfClass(
                SeatEntity.class, new AABB(primarySeatPos).inflate(0.25));
        for (SeatEntity seat : seats) {
            for (Entity passenger : seat.getPassengers()) {
                if (passenger instanceof ServerPlayer sp) {
                    if (!snap.active) {
                        PILOT_INPUTS.remove(sp.getUUID());
                        PILOT_SCROLL.remove(sp.getUUID());
                    }
                    sendClientStateIfChanged(sp, snap);
                }
            }
        }
    }

    public static void onEntityMount(EntityMountEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!(event.getEntityBeingMounted() instanceof SeatEntity seat)) {
            return;
        }
        BlockPos primaryPos = resolvePrimarySeatPos(level, seat.blockPosition());
        List<ControllerKey> keys = getControllersSnapshot(level, primaryPos);
        if (keys.isEmpty()) {
            return;
        }

        Entity rider = event.getEntityMounting();
        if (event.isMounting()) {
            if (isMountLocked(level, keys)) {
                event.setCanceled(true);
                if (rider instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("message.create_brasswire.pod_mount_locked"), true);
                }
                return;
            }
            for (ControllerKey key : keys) {
                wakeController(level, key);
            }
            if (rider instanceof ServerPlayer sp) {
                PILOT_INPUTS.put(sp.getUUID(), 0);
                PILOT_SCROLL.remove(sp.getUUID());
                sendClientStateIfChanged(sp, buildClientSnapshot(level, keys));
            }
        } else if (event.isDismounting()) {
            for (ControllerKey key : keys) {
                wakeController(level, key);
            }
            if (rider instanceof ServerPlayer sp) {
                PILOT_INPUTS.remove(sp.getUUID());
                PILOT_SCROLL.remove(sp.getUUID());
                sendClientStateIfChanged(sp, new PilotStateSnapshot(false, true, false, false, PodControllerLogic.defaultAuxKeyCodes()));
            }
        }
    }

    public static void onLevelUnload(ServerLevel level) {
        if (level != null) {
            SEAT_LINKS.remove(level);
        }
    }

    public static void onPlayerLogout(UUID uuid) {
        if (uuid != null) {
            PILOT_INPUTS.remove(uuid);
            PILOT_SCROLL.remove(uuid);
            PILOT_CLIENT_STATE.remove(uuid);
        }
    }

    private static PilotStateSnapshot buildClientSnapshot(ServerLevel level, List<ControllerKey> keys) {
        if (keys.isEmpty()) {
            return new PilotStateSnapshot(false, true, false, false, PodControllerLogic.defaultAuxKeyCodes());
        }
        boolean protect = false;
        boolean override = false;
        boolean captureScroll = false;
        int[] auxCodes = null;
        for (ControllerKey key : keys) {
            PodControllerSlotModule pod = resolveModule(level, key);
            if (pod == null) {
                continue;
            }
            if (pod.isShiftDoubleTapProtect()) {
                protect = true;
            }
            boolean anyAuxWired = pod.hasWiredAuxKey(level, key.boardPos(), key.slot());
            if (PodControllerLogic.shouldOverrideKeybinds(pod.getKeybindMode(), anyAuxWired, false)) {
                override = true;
            }
            if (pod.hasWiredScroll(level, key.boardPos(), key.slot())) {
                captureScroll = true;
            }
            if (auxCodes == null) {
                auxCodes = pod.getAuxKeyCodesCopy();
            }
        }
        return new PilotStateSnapshot(true, protect, override, captureScroll,
                auxCodes == null ? PodControllerLogic.defaultAuxKeyCodes() : auxCodes);
    }

    private static List<ControllerKey> getControllersSnapshot(ServerLevel level, BlockPos primaryPos) {
        Map<BlockPos, Set<ControllerKey>> bySeat = SEAT_LINKS.get(level);
        if (bySeat == null) {
            return List.of();
        }
        Set<ControllerKey> keys = bySeat.get(primaryPos);
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(keys);
    }

    private static boolean isMountLocked(ServerLevel level, List<ControllerKey> keys) {
        for (ControllerKey key : keys) {
            PodControllerSlotModule pod = resolveModule(level, key);
            if (pod != null && !pod.isAllowMount()) {
                return true;
            }
        }
        return false;
    }

    private static void wakeController(ServerLevel level, ControllerKey key) {
        if (!level.isLoaded(key.boardPos())) {
            return;
        }
        if (level.getBlockEntity(key.boardPos()) instanceof WireGateBlockEntity gateBe) {
            if (gateBe.getSlot(key.slot()).getModule() instanceof PodControllerSlotModule) {
                gateBe.wakeSlot(key.slot());
            }
        }
    }

    private static PodControllerSlotModule resolveModule(ServerLevel level, ControllerKey key) {
        if (!level.isLoaded(key.boardPos())) {
            return null;
        }
        if (level.getBlockEntity(key.boardPos()) instanceof WireGateBlockEntity gateBe
                && gateBe.getSlot(key.slot()).getModule() instanceof PodControllerSlotModule pod) {
            return pod;
        }
        return null;
    }

    private static void sendClientStateIfChanged(ServerPlayer player, PilotStateSnapshot next) {
        UUID id = player.getUUID();
        PilotStateSnapshot prev = PILOT_CLIENT_STATE.get(id);
        if (next.sameAs(prev)) {
            return;
        }
        if (!next.active) {
            PILOT_CLIENT_STATE.remove(id);
        } else {
            PILOT_CLIENT_STATE.put(id, next);
        }
        PacketDistributor.sendToPlayer(player, new PodControlStatePayload(
                next.active, next.protect, next.overrideKeybinds, next.captureScroll, next.auxKeyCodes));
    }
}

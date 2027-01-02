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

    private static final Map<ServerLevel, Map<BlockPos, Set<ControllerKey>>> SEAT_LINKS = new WeakHashMap<>();
    private static final Map<UUID, Byte> PILOT_INPUTS = new HashMap<>();
    private static final Map<UUID, Boolean> PILOT_CLIENT_ACTIVE = new HashMap<>();
    private static final Map<UUID, Boolean> PILOT_CLIENT_PROTECT = new HashMap<>();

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
        if (pilotUuid == null) {
            return 0;
        }
        return PILOT_INPUTS.getOrDefault(pilotUuid, (byte) 0);
    }

    public static void updatePilotInput(ServerPlayer player, byte rawKeyMask) {
        if (player == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        Entity vehicle = player.getVehicle();
        if (!(vehicle instanceof SeatEntity seat)) {
            PILOT_INPUTS.remove(player.getUUID());
            sendClientStateIfChanged(player, false, true);
            return;
        }
        BlockPos primaryPos = resolvePrimarySeatPos(level, seat.blockPosition());
        List<ControllerKey> keys = getControllersSnapshot(level, primaryPos);
        if (keys.isEmpty()) {
            PILOT_INPUTS.remove(player.getUUID());
            sendClientStateIfChanged(player, false, true);
            return;
        }
        byte clean = (byte) (rawKeyMask & PodControllerLogic.MASK_ALL);
        Byte prev = PILOT_INPUTS.put(player.getUUID(), clean);
        if (prev == null || prev != clean) {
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
        boolean active = !keys.isEmpty();
        boolean protect = active && computeShiftProtect(level, keys);

        List<SeatEntity> seats = level.getEntitiesOfClass(
                SeatEntity.class, new AABB(primarySeatPos).inflate(0.25));
        for (SeatEntity seat : seats) {
            for (Entity passenger : seat.getPassengers()) {
                if (passenger instanceof ServerPlayer sp) {
                    if (!active) {
                        PILOT_INPUTS.remove(sp.getUUID());
                    }
                    sendClientStateIfChanged(sp, active, protect);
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
                PILOT_INPUTS.put(sp.getUUID(), (byte) 0);
                sendClientStateIfChanged(sp, true, computeShiftProtect(level, keys));
            }
        } else if (event.isDismounting()) {
            for (ControllerKey key : keys) {
                wakeController(level, key);
            }
            if (rider instanceof ServerPlayer sp) {
                PILOT_INPUTS.remove(sp.getUUID());
                sendClientStateIfChanged(sp, false, true);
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
            PILOT_CLIENT_ACTIVE.remove(uuid);
            PILOT_CLIENT_PROTECT.remove(uuid);
        }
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

    private static boolean computeShiftProtect(ServerLevel level, List<ControllerKey> keys) {
        for (ControllerKey key : keys) {
            PodControllerSlotModule pod = resolveModule(level, key);
            if (pod != null && pod.isShiftDoubleTapProtect()) {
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

    private static void sendClientStateIfChanged(ServerPlayer player, boolean active, boolean protect) {
        UUID id = player.getUUID();
        Boolean prevActive = PILOT_CLIENT_ACTIVE.get(id);
        Boolean prevProtect = PILOT_CLIENT_PROTECT.get(id);
        if (prevActive != null && prevActive == active && prevProtect != null && prevProtect == protect) {
            return;
        }
        if (!active) {
            PILOT_CLIENT_ACTIVE.remove(id);
            PILOT_CLIENT_PROTECT.remove(id);
        } else {
            PILOT_CLIENT_ACTIVE.put(id, true);
            PILOT_CLIENT_PROTECT.put(id, protect);
        }
        PacketDistributor.sendToPlayer(player, new PodControlStatePayload(active, protect));
    }
}

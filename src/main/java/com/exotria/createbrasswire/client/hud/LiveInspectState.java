package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.network.InspectSubscribePayload;
import com.exotria.createbrasswire.network.InspectValuesPayload;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Objects;

/**
 * Client-side cache of the currently subscribed live node (and sub-slot) inspection snapshot.
 */
public final class LiveInspectState {

    private static BlockPos subscribedPos = null;
    private static int subscribedSlot = -1;
    private static InspectValuesPayload latestSnapshot = null;

    private LiveInspectState() {}

    public static void setTarget(BlockPos targetPos, int slot) {
        if (Objects.equals(subscribedPos, targetPos) && (targetPos == null || subscribedSlot == slot)) {
            return;
        }
        subscribedPos = targetPos == null ? null : targetPos.immutable();
        subscribedSlot = targetPos == null ? -1 : slot;
        if (subscribedPos == null) {
            latestSnapshot = null;
            PacketDistributor.sendToServer(new InspectSubscribePayload(false, BlockPos.ZERO, 0));
        } else {
            latestSnapshot = null;
            PacketDistributor.sendToServer(new InspectSubscribePayload(true, subscribedPos, subscribedSlot));
        }
    }

    public static void update(InspectValuesPayload payload) {
        if (subscribedPos != null && subscribedPos.equals(payload.pos()) && subscribedSlot == payload.slot()) {
            latestSnapshot = payload;
        }
    }

    public static InspectValuesPayload getLatest() {
        return latestSnapshot;
    }

    public static void clear() {
        subscribedPos = null;
        subscribedSlot = -1;
        latestSnapshot = null;
    }
}

package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.network.InspectSubscribePayload;
import com.exotria.createbrasswire.network.InspectValuesPayload;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Objects;

/**
 * Client-side cache of the currently subscribed live node inspection snapshot.
 */
public final class LiveInspectState {

    private static BlockPos subscribedPos = null;
    private static InspectValuesPayload latestSnapshot = null;

    private LiveInspectState() {}

    public static void setTarget(BlockPos targetPos) {
        if (Objects.equals(subscribedPos, targetPos)) {
            return;
        }
        subscribedPos = targetPos == null ? null : targetPos.immutable();
        if (subscribedPos == null) {
            latestSnapshot = null;
            PacketDistributor.sendToServer(new InspectSubscribePayload(false, BlockPos.ZERO));
        } else {
            PacketDistributor.sendToServer(new InspectSubscribePayload(true, subscribedPos));
        }
    }

    public static void update(InspectValuesPayload payload) {
        if (subscribedPos != null && subscribedPos.equals(payload.pos())) {
            latestSnapshot = payload;
        }
    }

    public static InspectValuesPayload getLatest() {
        return latestSnapshot;
    }

    public static void clear() {
        subscribedPos = null;
        latestSnapshot = null;
    }
}

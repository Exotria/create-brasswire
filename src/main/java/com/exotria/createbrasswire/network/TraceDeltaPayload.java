package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.client.ClientTraceState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Throttled S2C delta packet sent at {@code <= 5 Hz} containing ONLY changed live values, update
 * frequencies, and fault flags for the active {@link TraceTopologyPayload} revision.
 */
public record TraceDeltaPayload(
        int revision,
        List<NodeDelta> nodeDeltas,
        List<EdgeDelta> edgeDeltas
) implements CustomPacketPayload {

    public record NodeDelta(int nodeIndex, String primaryValue, int statusMask, int updatesPerSec) {}
    public record EdgeDelta(int edgeId, String valueText) {}

    public static final Type<TraceDeltaPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "trace_delta")
    );

    public static final StreamCodec<FriendlyByteBuf, TraceDeltaPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TraceDeltaPayload decode(FriendlyByteBuf buf) {
            int rev = buf.readVarInt();
            int nCount = Math.max(0, Math.min(48, buf.readVarInt()));
            List<NodeDelta> nodes = new ArrayList<>(nCount);
            for (int i = 0; i < nCount; i++) {
                nodes.add(new NodeDelta(
                        buf.readVarInt(),
                        buf.readUtf(48),
                        buf.readVarInt(),
                        buf.readVarInt()
                ));
            }
            int eCount = Math.max(0, Math.min(192, buf.readVarInt()));
            List<EdgeDelta> edges = new ArrayList<>(eCount);
            for (int i = 0; i < eCount; i++) {
                edges.add(new EdgeDelta(buf.readVarInt(), buf.readUtf(48)));
            }
            return new TraceDeltaPayload(rev, nodes, edges);
        }

        @Override
        public void encode(FriendlyByteBuf buf, TraceDeltaPayload p) {
            buf.writeVarInt(p.revision());
            int nCount = Math.min(48, p.nodeDeltas().size());
            buf.writeVarInt(nCount);
            for (int i = 0; i < nCount; i++) {
                NodeDelta d = p.nodeDeltas().get(i);
                buf.writeVarInt(d.nodeIndex());
                buf.writeUtf(d.primaryValue(), 48);
                buf.writeVarInt(d.statusMask());
                buf.writeVarInt(d.updatesPerSec());
            }
            int eCount = Math.min(192, p.edgeDeltas().size());
            buf.writeVarInt(eCount);
            for (int i = 0; i < eCount; i++) {
                EdgeDelta d = p.edgeDeltas().get(i);
                buf.writeVarInt(d.edgeId());
                buf.writeUtf(d.valueText(), 48);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TraceDeltaPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientTraceState.applyDelta(payload));
    }
}

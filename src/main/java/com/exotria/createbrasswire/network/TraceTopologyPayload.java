package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.client.ClientTraceState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Initial S2C bounded subgraph topology snapshot sent once when opening or re-centering the
 * Live Network Flowchart ({@code <= 28} nodes, {@code <= 3} hops upstream/downstream).
 */
public record TraceTopologyPayload(
        int revision,
        int centerIndex,
        int minColumn,
        int maxColumn,
        List<TraceNodeInfo> nodes,
        List<TraceEdgeInfo> edges
) implements CustomPacketPayload {

    public static final int FLAG_UNLOADED = 1 << 0;
    public static final int FLAG_CYCLE = 1 << 1;
    public static final int FLAG_THROTTLED = 1 << 2;
    public static final int FLAG_SUBLEVEL = 1 << 3;
    public static final int FLAG_OVERRIDDEN = 1 << 4;

    public record TraceNodeInfo(
            int index,
            BlockPos pos,
            int slot,
            int column,
            int row,
            String label,
            String subtitle,
            String primaryValue,
            int statusMask,
            int updatesPerSec,
            int truncatedUp,
            int truncatedDown
    ) {}

    public record TraceEdgeInfo(
            int edgeId,
            int sourceIndex,
            String sourcePort,
            int targetIndex,
            String targetPort,
            int colorRgb,
            boolean backEdge,
            String valueText
    ) {}

    public static final Type<TraceTopologyPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "trace_topology")
    );

    public static final StreamCodec<FriendlyByteBuf, TraceTopologyPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TraceTopologyPayload decode(FriendlyByteBuf buf) {
            int rev = buf.readVarInt();
            int center = buf.readVarInt();
            int minCol = buf.readVarInt();
            int maxCol = buf.readVarInt();

            int nodeCount = Math.max(0, Math.min(48, buf.readVarInt()));
            List<TraceNodeInfo> nodes = new ArrayList<>(nodeCount);
            for (int i = 0; i < nodeCount; i++) {
                nodes.add(new TraceNodeInfo(
                        buf.readVarInt(),
                        buf.readBlockPos(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readUtf(80),
                        buf.readUtf(64),
                        buf.readUtf(48),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarInt()
                ));
            }

            int edgeCount = Math.max(0, Math.min(192, buf.readVarInt()));
            List<TraceEdgeInfo> edges = new ArrayList<>(edgeCount);
            for (int i = 0; i < edgeCount; i++) {
                edges.add(new TraceEdgeInfo(
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readUtf(32),
                        buf.readVarInt(),
                        buf.readUtf(32),
                        buf.readInt(),
                        buf.readBoolean(),
                        buf.readUtf(48)
                ));
            }
            return new TraceTopologyPayload(rev, center, minCol, maxCol, nodes, edges);
        }

        @Override
        public void encode(FriendlyByteBuf buf, TraceTopologyPayload p) {
            buf.writeVarInt(p.revision());
            buf.writeVarInt(p.centerIndex());
            buf.writeVarInt(p.minColumn());
            buf.writeVarInt(p.maxColumn());

            int nodeCount = Math.min(48, p.nodes().size());
            buf.writeVarInt(nodeCount);
            for (int i = 0; i < nodeCount; i++) {
                TraceNodeInfo n = p.nodes().get(i);
                buf.writeVarInt(n.index());
                buf.writeBlockPos(n.pos());
                buf.writeVarInt(n.slot());
                buf.writeVarInt(n.column());
                buf.writeVarInt(n.row());
                buf.writeUtf(n.label(), 80);
                buf.writeUtf(n.subtitle(), 64);
                buf.writeUtf(n.primaryValue(), 48);
                buf.writeVarInt(n.statusMask());
                buf.writeVarInt(n.updatesPerSec());
                buf.writeVarInt(n.truncatedUp());
                buf.writeVarInt(n.truncatedDown());
            }

            int edgeCount = Math.min(192, p.edges().size());
            buf.writeVarInt(edgeCount);
            for (int i = 0; i < edgeCount; i++) {
                TraceEdgeInfo e = p.edges().get(i);
                buf.writeVarInt(e.edgeId());
                buf.writeVarInt(e.sourceIndex());
                buf.writeUtf(e.sourcePort(), 32);
                buf.writeVarInt(e.targetIndex());
                buf.writeUtf(e.targetPort(), 32);
                buf.writeInt(e.colorRgb());
                buf.writeBoolean(e.backEdge());
                buf.writeUtf(e.valueText(), 48);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TraceTopologyPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientTraceState.applyTopology(payload));
    }
}

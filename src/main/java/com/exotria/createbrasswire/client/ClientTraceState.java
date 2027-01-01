package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.network.TraceDeltaPayload;
import com.exotria.createbrasswire.network.TraceTopologyPayload;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-side live state for the Brass Toolgun's {@code Trace / Inspect} flowchart and
 * through-walls In-World Ping beacon.
 */
public final class ClientTraceState {

    public static final class LiveNode {
        public final int index;
        public final BlockPos pos;
        public final int slot;
        public final int column;
        public final int row;
        public final String label;
        public final String subtitle;
        public final int truncatedUp;
        public final int truncatedDown;

        public String primaryValue;
        public int statusMask;
        public int updatesPerSec;

        LiveNode(TraceTopologyPayload.TraceNodeInfo info) {
            this.index = info.index();
            this.pos = info.pos();
            this.slot = info.slot();
            this.column = info.column();
            this.row = info.row();
            this.label = info.label();
            this.subtitle = info.subtitle();
            this.truncatedUp = info.truncatedUp();
            this.truncatedDown = info.truncatedDown();
            this.primaryValue = info.primaryValue();
            this.statusMask = info.statusMask();
            this.updatesPerSec = info.updatesPerSec();
        }
    }

    public static final class LiveEdge {
        public final int edgeId;
        public final int sourceIndex;
        public final String sourcePort;
        public final int targetIndex;
        public final String targetPort;
        public final int colorRgb;
        public final boolean backEdge;
        public String valueText;

        LiveEdge(TraceTopologyPayload.TraceEdgeInfo info) {
            this.edgeId = info.edgeId();
            this.sourceIndex = info.sourceIndex();
            this.sourcePort = info.sourcePort();
            this.targetIndex = info.targetIndex();
            this.targetPort = info.targetPort();
            this.colorRgb = info.colorRgb() & 0xFFFFFF;
            this.backEdge = info.backEdge();
            this.valueText = info.valueText();
        }
    }

    public record LiveGraph(
            int revision,
            int centerIndex,
            int minColumn,
            int maxColumn,
            List<LiveNode> nodes,
            List<LiveEdge> edges
    ) {}

    public record WorldPing(BlockPos pos, int slot, String label, long startMs, long expireMs) {}

    public record MassOverlay(
            com.exotria.createbrasswire.core.value.Vec3d comWorld,
            com.exotria.createbrasswire.core.value.Vec3d boundsMin,
            com.exotria.createbrasswire.core.value.Vec3d boundsMax,
            String title,
            int blockCount,
            double totalMassKg,
            boolean isSubLevel,
            long startMs,
            long expireMs
    ) {}

    private static volatile LiveGraph currentGraph = null;
    private static volatile WorldPing activePing = null;
    private static volatile MassOverlay activeMassOverlay = null;

    private ClientTraceState() {}

    public static void applyTopology(TraceTopologyPayload payload) {
        List<LiveNode> nodes = new ArrayList<>(payload.nodes().size());
        for (TraceTopologyPayload.TraceNodeInfo n : payload.nodes()) {
            nodes.add(new LiveNode(n));
        }
        List<LiveEdge> edges = new ArrayList<>(payload.edges().size());
        for (TraceTopologyPayload.TraceEdgeInfo e : payload.edges()) {
            edges.add(new LiveEdge(e));
        }
        currentGraph = new LiveGraph(
                payload.revision(),
                payload.centerIndex(),
                payload.minColumn(),
                payload.maxColumn(),
                nodes,
                edges
        );
    }

    public static void applyDelta(TraceDeltaPayload delta) {
        LiveGraph g = currentGraph;
        if (g == null || g.revision() != delta.revision()) {
            return;
        }
        for (TraceDeltaPayload.NodeDelta nd : delta.nodeDeltas()) {
            if (nd.nodeIndex() >= 0 && nd.nodeIndex() < g.nodes().size()) {
                LiveNode ln = g.nodes().get(nd.nodeIndex());
                ln.primaryValue = nd.primaryValue();
                ln.statusMask = nd.statusMask();
                ln.updatesPerSec = nd.updatesPerSec();
            }
        }
        for (TraceDeltaPayload.EdgeDelta ed : delta.edgeDeltas()) {
            if (ed.edgeId() >= 0 && ed.edgeId() < g.edges().size()) {
                g.edges().get(ed.edgeId()).valueText = ed.valueText();
            }
        }
    }

    @Nullable
    public static LiveGraph getGraph() {
        return currentGraph;
    }

    public static void clearGraph() {
        currentGraph = null;
    }

    public static void ping(BlockPos pos, int slot, String label, long durationMs) {
        if (pos == null) {
            return;
        }
        long now = Util.getMillis();
        activePing = new WorldPing(pos.immutable(), Math.max(0, slot), label == null ? "" : label, now, now + durationMs);
    }

    @Nullable
    public static WorldPing getActivePing() {
        WorldPing p = activePing;
        if (p == null) {
            return null;
        }
        if (Util.getMillis() > p.expireMs()) {
            activePing = null;
            return null;
        }
        return p;
    }

    public static void setMassOverlay(
            com.exotria.createbrasswire.core.value.Vec3d comWorld,
            com.exotria.createbrasswire.core.value.Vec3d boundsMin,
            com.exotria.createbrasswire.core.value.Vec3d boundsMax,
            String title,
            int blockCount,
            double totalMassKg,
            boolean isSubLevel,
            long durationMs
    ) {
        if (comWorld == null) {
            return;
        }
        long now = Util.getMillis();
        activeMassOverlay = new MassOverlay(
                comWorld,
                boundsMin == null ? comWorld : boundsMin,
                boundsMax == null ? comWorld : boundsMax,
                title == null ? "" : title,
                blockCount,
                totalMassKg,
                isSubLevel,
                now,
                now + Math.max(1000L, durationMs)
        );
    }

    @Nullable
    public static MassOverlay getActiveMassOverlay() {
        MassOverlay m = activeMassOverlay;
        if (m == null) {
            return null;
        }
        if (Util.getMillis() > m.expireMs()) {
            activeMassOverlay = null;
            return null;
        }
        return m;
    }

    public static void clearAll() {
        currentGraph = null;
        activePing = null;
        activeMassOverlay = null;
    }
}

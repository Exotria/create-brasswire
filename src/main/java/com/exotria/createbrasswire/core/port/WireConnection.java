package com.exotria.createbrasswire.core.port;

import java.util.Objects;

/**
 * Connection owned by a receiving wire node pointing to an output port on a source node (and sub-slot).
 */
public record WireConnection(
        GridPos sourceOffset,
        int sourceSlot,
        String sourcePort,
        int colorRgb,
        WireLinkMode linkMode,
        String dimensionId,
        GridPos absoluteSourcePos
) {
    public WireConnection {
        sourceOffset = sourceOffset == null ? GridPos.ZERO : sourceOffset;
        sourceSlot = Math.max(0, sourceSlot);
        Objects.requireNonNull(sourcePort, "sourcePort");
        linkMode = linkMode == null ? WireLinkMode.LOCAL_RELATIVE : linkMode;
        dimensionId = dimensionId == null ? "" : dimensionId;
    }

    public static WireConnection local(GridPos receiverPos, GridPos sourcePos, String sourcePort, int colorRgb) {
        return local(NodeAddr.of(receiverPos), NodeAddr.of(sourcePos), sourcePort, colorRgb);
    }

    public static WireConnection local(NodeAddr receiver, NodeAddr source, String sourcePort, int colorRgb) {
        return new WireConnection(
                source.pos().subtract(receiver.pos()),
                source.slot(),
                sourcePort,
                colorRgb,
                WireLinkMode.LOCAL_RELATIVE,
                "",
                null
        );
    }

    public static WireConnection crossFrame(
            GridPos receiverPos,
            GridPos absoluteSourcePos,
            String dimensionId,
            String sourcePort,
            int colorRgb
    ) {
        return crossFrame(NodeAddr.of(receiverPos), NodeAddr.of(absoluteSourcePos), dimensionId, sourcePort, colorRgb);
    }

    public static WireConnection crossFrame(
            NodeAddr receiver,
            NodeAddr absoluteSource,
            String dimensionId,
            String sourcePort,
            int colorRgb
    ) {
        return new WireConnection(
                absoluteSource.pos().subtract(receiver.pos()),
                absoluteSource.slot(),
                sourcePort,
                colorRgb,
                WireLinkMode.CROSS_FRAME,
                dimensionId,
                absoluteSource.pos()
        );
    }

    /**
     * Resolves the source node's block position in the host's coordinate frame.
     */
    public GridPos resolveSourcePos(GridPos receiverPos) {
        if (linkMode == WireLinkMode.CROSS_FRAME && absoluteSourcePos != null) {
            return absoluteSourcePos;
        }
        return receiverPos.add(sourceOffset);
    }

    /**
     * Resolves the full source {@link NodeAddr} (block position + sub-slot index).
     */
    public NodeAddr resolveSourceAddr(GridPos receiverPos) {
        return new NodeAddr(resolveSourcePos(receiverPos), sourceSlot);
    }
}

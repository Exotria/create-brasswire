package com.exotria.createbrasswire.core.port;

import java.util.Objects;

/**
 * Connection owned by a receiving wire node pointing to an output port on a source node.
 */
public record WireConnection(
        GridPos sourceOffset,
        String sourcePort,
        int colorRgb,
        WireLinkMode linkMode,
        String dimensionId,
        GridPos absoluteSourcePos
) {
    public WireConnection {
        sourceOffset = sourceOffset == null ? GridPos.ZERO : sourceOffset;
        Objects.requireNonNull(sourcePort, "sourcePort");
        linkMode = linkMode == null ? WireLinkMode.LOCAL_RELATIVE : linkMode;
        dimensionId = dimensionId == null ? "" : dimensionId;
    }

    public static WireConnection local(GridPos receiverPos, GridPos sourcePos, String sourcePort, int colorRgb) {
        return new WireConnection(
                sourcePos.subtract(receiverPos),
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
        return new WireConnection(
                absoluteSourcePos.subtract(receiverPos),
                sourcePort,
                colorRgb,
                WireLinkMode.CROSS_FRAME,
                dimensionId,
                absoluteSourcePos
        );
    }

    /**
     * Resolves the source node's position in the host's coordinate frame.
     */
    public GridPos resolveSourcePos(GridPos receiverPos) {
        if (linkMode == WireLinkMode.CROSS_FRAME && absoluteSourcePos != null) {
            return absoluteSourcePos;
        }
        return receiverPos.add(sourceOffset);
    }
}

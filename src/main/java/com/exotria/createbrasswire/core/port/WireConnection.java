package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;
import java.util.Objects;

/**
 * Connection owned by a receiving wire node pointing to an output port on a source node (and sub-slot),
 * with optional visual styling (invisibility, thickness, sag), custom endpoint anchor offsets, and
 * receiver-relative cable-management routing waypoints.
 */
public record WireConnection(
        GridPos sourceOffset,
        int sourceSlot,
        String sourcePort,
        int colorRgb,
        WireLinkMode linkMode,
        String dimensionId,
        GridPos absoluteSourcePos,
        boolean invisible,
        float thickness,
        float sag,
        Vec3d receiverAnchor,
        Vec3d sourceAnchor,
        List<Vec3d> waypoints
) {
    public static final int MAX_WAYPOINTS = 16;

    public WireConnection {
        sourceOffset = sourceOffset == null ? GridPos.ZERO : sourceOffset;
        sourceSlot = Math.max(0, sourceSlot);
        Objects.requireNonNull(sourcePort, "sourcePort");
        linkMode = linkMode == null ? WireLinkMode.LOCAL_RELATIVE : linkMode;
        dimensionId = dimensionId == null ? "" : dimensionId;
        thickness = Float.isFinite(thickness) ? Math.max(0.5f, Math.min(4.0f, thickness)) : 1.0f;
        sag = Float.isFinite(sag) ? Math.max(0.0f, Math.min(1.5f, sag)) : 1.0f;
        if (waypoints == null || waypoints.isEmpty()) {
            waypoints = List.of();
        } else {
            waypoints = waypoints.size() > MAX_WAYPOINTS
                    ? List.copyOf(waypoints.subList(0, MAX_WAYPOINTS))
                    : List.copyOf(waypoints);
        }
    }

    /**
     * Backward-compatible 7-arg constructor using default wire style and no custom anchors/waypoints.
     */
    public WireConnection(
            GridPos sourceOffset,
            int sourceSlot,
            String sourcePort,
            int colorRgb,
            WireLinkMode linkMode,
            String dimensionId,
            GridPos absoluteSourcePos
    ) {
        this(sourceOffset, sourceSlot, sourcePort, colorRgb, linkMode, dimensionId, absoluteSourcePos,
                false, 1.0f, 1.0f, null, null, List.of());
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

    public WireConnection withVisuals(
            boolean invisible,
            float thickness,
            float sag,
            Vec3d receiverAnchor,
            Vec3d sourceAnchor,
            List<Vec3d> waypoints
    ) {
        return new WireConnection(
                sourceOffset,
                sourceSlot,
                sourcePort,
                colorRgb,
                linkMode,
                dimensionId,
                absoluteSourcePos,
                invisible,
                thickness,
                sag,
                receiverAnchor,
                sourceAnchor,
                waypoints
        );
    }

    public WireConnection withColor(int newColorRgb) {
        return new WireConnection(
                sourceOffset,
                sourceSlot,
                sourcePort,
                newColorRgb & 0xFFFFFF,
                linkMode,
                dimensionId,
                absoluteSourcePos,
                invisible,
                thickness,
                sag,
                receiverAnchor,
                sourceAnchor,
                waypoints
        );
    }

    public WireConnection withInvisible(boolean newInvisible) {
        return new WireConnection(
                sourceOffset,
                sourceSlot,
                sourcePort,
                colorRgb,
                linkMode,
                dimensionId,
                absoluteSourcePos,
                newInvisible,
                thickness,
                sag,
                receiverAnchor,
                sourceAnchor,
                waypoints
        );
    }

    public WireConnection withStyle(int newColorRgb, float newThickness, float newSag) {
        return new WireConnection(
                sourceOffset,
                sourceSlot,
                sourcePort,
                newColorRgb & 0xFFFFFF,
                linkMode,
                dimensionId,
                absoluteSourcePos,
                invisible,
                newThickness,
                newSag,
                receiverAnchor,
                sourceAnchor,
                waypoints
        );
    }

    public WireConnection withWaypointsAndSag(List<Vec3d> newWaypoints, float newSag) {
        return new WireConnection(
                sourceOffset,
                sourceSlot,
                sourcePort,
                colorRgb,
                linkMode,
                dimensionId,
                absoluteSourcePos,
                invisible,
                thickness,
                newSag,
                receiverAnchor,
                sourceAnchor,
                newWaypoints
        );
    }

    public WireConnection withSourceOffset(GridPos newSourceOffset) {
        return new WireConnection(
                newSourceOffset,
                sourceSlot,
                sourcePort,
                colorRgb,
                linkMode,
                dimensionId,
                absoluteSourcePos,
                invisible,
                thickness,
                sag,
                receiverAnchor,
                sourceAnchor,
                waypoints
        );
    }

    public WireConnection withCrossFramePositions(GridPos newSourceOffset, GridPos newAbsoluteSourcePos) {
        return new WireConnection(
                newSourceOffset,
                sourceSlot,
                sourcePort,
                colorRgb,
                linkMode,
                dimensionId,
                newAbsoluteSourcePos,
                invisible,
                thickness,
                sag,
                receiverAnchor,
                sourceAnchor,
                waypoints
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
     * Returns true when this connection spans farther than {@code maxSpan} blocks (used to mark
     * over-stretched wires red and inactive after external block moves instead of auto-snapping).
     */
    public boolean isOverstretched(GridPos receiverPos, double maxSpan) {
        if (receiverPos == null || !Double.isFinite(maxSpan) || maxSpan <= 0.0) {
            return false;
        }
        GridPos src = resolveSourcePos(receiverPos);
        double dx = src.x() - receiverPos.x();
        double dy = src.y() - receiverPos.y();
        double dz = src.z() - receiverPos.z();
        return (dx * dx + dy * dy + dz * dz) > (maxSpan * maxSpan) + 1e-6;
    }

    /**
     * Resolves the full source {@link NodeAddr} (block position + sub-slot index).
     */
    public NodeAddr resolveSourceAddr(GridPos receiverPos) {
        return new NodeAddr(resolveSourcePos(receiverPos), sourceSlot);
    }
}

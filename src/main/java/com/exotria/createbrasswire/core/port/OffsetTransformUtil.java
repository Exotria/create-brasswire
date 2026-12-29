package com.exotria.createbrasswire.core.port;

import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Pure-Java helpers for rotating or mirroring relative {@link WireConnection} offsets when
 * blocks are transformed by Create contraptions, bearings, or schematics.
 *
 * <p>{@link WireLinkMode#LOCAL_RELATIVE} connections have their {@code sourceOffset} rotated/mirrored
 * alongside the contraption structure; {@link WireLinkMode#CROSS_FRAME} connections keep their
 * pinned absolute world coordinates untouched.
 */
public final class OffsetTransformUtil {

    private OffsetTransformUtil() {}

    /**
     * Returns a transformed copy of {@code conn} if it is {@link WireLinkMode#LOCAL_RELATIVE},
     * or returns {@code conn} unchanged otherwise.
     */
    public static WireConnection transformConnection(WireConnection conn, UnaryOperator<GridPos> offsetTransform) {
        if (conn == null || offsetTransform == null) {
            return conn;
        }
        if (conn.linkMode() != WireLinkMode.LOCAL_RELATIVE) {
            return conn;
        }
        GridPos rotated = offsetTransform.apply(conn.sourceOffset());
        if (rotated == null || Objects.equals(rotated, conn.sourceOffset())) {
            return conn;
        }
        return new WireConnection(
                rotated,
                conn.sourceSlot(),
                conn.sourcePort(),
                conn.colorRgb(),
                conn.linkMode(),
                conn.dimensionId(),
                conn.absoluteSourcePos()
        );
    }

    /**
     * Transforms all {@link WireLinkMode#LOCAL_RELATIVE} connections in {@code map} in-place.
     *
     * @return {@code true} if at least one connection offset changed.
     */
    public static boolean transformConnectionMap(
            Map<String, WireConnection> map,
            UnaryOperator<GridPos> offsetTransform
    ) {
        if (map == null || map.isEmpty() || offsetTransform == null) {
            return false;
        }
        boolean changed = false;
        for (Map.Entry<String, WireConnection> entry : map.entrySet()) {
            WireConnection before = entry.getValue();
            WireConnection after = transformConnection(before, offsetTransform);
            if (!Objects.equals(before, after)) {
                entry.setValue(after);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Rotates a {@link GridPos} offset around the Y axis by {@code quarterTurnsCW} 90-degree
     * clockwise steps (matching Minecraft {@code Rotation.CLOCKWISE_90} where {@code (x, y, z) -> (-z, y, x)}).
     */
    public static GridPos rotateOffsetY(GridPos offset, int quarterTurnsCW) {
        int turns = Math.floorMod(quarterTurnsCW, 4);
        return switch (turns) {
            case 1 -> new GridPos(-offset.z(), offset.y(), offset.x());
            case 2 -> new GridPos(-offset.x(), offset.y(), -offset.z());
            case 3 -> new GridPos(offset.z(), offset.y(), -offset.x());
            default -> offset;
        };
    }

    /**
     * Mirrors a {@link GridPos} offset along the X and/or Z axes.
     */
    public static GridPos mirrorOffset(GridPos offset, boolean flipX, boolean flipZ) {
        return new GridPos(
                flipX ? -offset.x() : offset.x(),
                offset.y(),
                flipZ ? -offset.z() : offset.z()
        );
    }
}

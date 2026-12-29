package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Pure-Java helpers for rotating or mirroring relative {@link WireConnection} offsets, custom
 * block-local anchors, and cable-management waypoints when blocks are transformed by Create
 * contraptions, bearings, or schematics.
 */
public final class OffsetTransformUtil {

    private OffsetTransformUtil() {}

    public static WireConnection transformConnection(WireConnection conn, UnaryOperator<GridPos> offsetTransform) {
        return transformConnection(conn, offsetTransform, null);
    }

    /**
     * Returns a transformed copy of {@code conn} if it is {@link WireLinkMode#LOCAL_RELATIVE},
     * rotating/mirroring its {@code sourceOffset}, custom endpoint anchors, and routing waypoints.
     */
    public static WireConnection transformConnection(
            WireConnection conn,
            UnaryOperator<GridPos> offsetTransform,
            UnaryOperator<Vec3d> centeredVecTransform
    ) {
        if (conn == null || offsetTransform == null) {
            return conn;
        }
        if (conn.linkMode() != WireLinkMode.LOCAL_RELATIVE) {
            return conn;
        }
        GridPos rotatedOffset = offsetTransform.apply(conn.sourceOffset());
        if (rotatedOffset == null) {
            rotatedOffset = conn.sourceOffset();
        }
        Vec3d recvAnchor = conn.receiverAnchor();
        Vec3d srcAnchor = conn.sourceAnchor();
        List<Vec3d> waypoints = conn.waypoints();

        if (centeredVecTransform != null) {
            if (recvAnchor != null) {
                recvAnchor = transformAroundBlockCenter(recvAnchor, centeredVecTransform);
            }
            if (srcAnchor != null) {
                srcAnchor = transformAroundBlockCenter(srcAnchor, centeredVecTransform);
            }
            if (!waypoints.isEmpty()) {
                List<Vec3d> rotatedWps = new ArrayList<>(waypoints.size());
                for (Vec3d wp : waypoints) {
                    rotatedWps.add(transformAroundBlockCenter(wp, centeredVecTransform));
                }
                waypoints = rotatedWps;
            }
        }

        WireConnection next = new WireConnection(
                rotatedOffset,
                conn.sourceSlot(),
                conn.sourcePort(),
                conn.colorRgb(),
                conn.linkMode(),
                conn.dimensionId(),
                conn.absoluteSourcePos(),
                conn.invisible(),
                conn.thickness(),
                conn.sag(),
                recvAnchor,
                srcAnchor,
                waypoints
        );
        return Objects.equals(conn, next) ? conn : next;
    }

    private static Vec3d transformAroundBlockCenter(Vec3d pos, UnaryOperator<Vec3d> centeredVecTransform) {
        Vec3d centered = new Vec3d(pos.x() - 0.5, pos.y() - 0.5, pos.z() - 0.5);
        Vec3d rotated = centeredVecTransform.apply(centered);
        return new Vec3d(rotated.x() + 0.5, rotated.y() + 0.5, rotated.z() + 0.5);
    }

    public static boolean transformConnectionMap(
            Map<String, WireConnection> map,
            UnaryOperator<GridPos> offsetTransform
    ) {
        return transformConnectionMap(map, offsetTransform, null);
    }

    public static boolean transformConnectionMap(
            Map<String, WireConnection> map,
            UnaryOperator<GridPos> offsetTransform,
            UnaryOperator<Vec3d> centeredVecTransform
    ) {
        if (map == null || map.isEmpty() || offsetTransform == null) {
            return false;
        }
        boolean changed = false;
        for (Map.Entry<String, WireConnection> entry : map.entrySet()) {
            WireConnection before = entry.getValue();
            WireConnection after = transformConnection(before, offsetTransform, centeredVecTransform);
            if (!Objects.equals(before, after)) {
                entry.setValue(after);
                changed = true;
            }
        }
        return changed;
    }

    public static GridPos rotateOffsetY(GridPos offset, int quarterTurnsCW) {
        int turns = Math.floorMod(quarterTurnsCW, 4);
        return switch (turns) {
            case 1 -> new GridPos(-offset.z(), offset.y(), offset.x());
            case 2 -> new GridPos(-offset.x(), offset.y(), -offset.z());
            case 3 -> new GridPos(offset.z(), offset.y(), -offset.x());
            default -> offset;
        };
    }

    public static Vec3d rotateVecY(Vec3d v, int quarterTurnsCW) {
        int turns = Math.floorMod(quarterTurnsCW, 4);
        return switch (turns) {
            case 1 -> new Vec3d(-v.z(), v.y(), v.x());
            case 2 -> new Vec3d(-v.x(), v.y(), -v.z());
            case 3 -> new Vec3d(v.z(), v.y(), -v.x());
            default -> v;
        };
    }

    public static GridPos mirrorOffset(GridPos offset, boolean flipX, boolean flipZ) {
        return new GridPos(
                flipX ? -offset.x() : offset.x(),
                offset.y(),
                flipZ ? -offset.z() : offset.z()
        );
    }
}

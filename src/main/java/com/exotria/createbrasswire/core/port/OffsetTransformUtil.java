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

    /**
     * Infers the pre-transform {@link NodeEdgeAnchor.Surface} given the post-transform surface
     * and the block-centered rotation/mirror operator by matching inward surface normals.
     */
    public static NodeEdgeAnchor.Surface findBeforeSurface(
            NodeEdgeAnchor.Surface afterSurface,
            UnaryOperator<Vec3d> centeredVecTransform
    ) {
        if (afterSurface == null || centeredVecTransform == null) {
            return afterSurface;
        }
        Vec3d targetNormal = surfaceInwardNormal(afterSurface);
        NodeEdgeAnchor.Surface best = afterSurface;
        double bestDot = -2.0;
        for (NodeEdgeAnchor.Surface candidate : NodeEdgeAnchor.Surface.values()) {
            Vec3d transformed = centeredVecTransform.apply(surfaceInwardNormal(candidate));
            double dot = transformed.dot(targetNormal);
            if (dot > bestDot) {
                bestDot = dot;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Computes the bijection {@code oldSlot -> newSlot} ({@code 0..8}) for a 3x3 chip grid when a
     * block is rotated or mirrored from {@code beforeSurface} onto {@code afterSurface}.
     */
    public static int[] computeSlotRemap(
            NodeEdgeAnchor.Surface beforeSurface,
            NodeEdgeAnchor.Surface afterSurface,
            UnaryOperator<Vec3d> centeredVecTransform
    ) {
        int[] remap = new int[9];
        for (int i = 0; i < 9; i++) {
            remap[i] = i;
        }
        if (beforeSurface == null || afterSurface == null || centeredVecTransform == null) {
            return remap;
        }
        double step = 5.0 / 16.0;
        for (int oldSlot = 0; oldSlot < 9; oldSlot++) {
            int col = oldSlot % 3;
            int row = oldSlot / 3;
            double u = (col - 1) * step;
            double v = (row - 1) * step;
            Vec3d centeredBefore = surfaceCenteredPos(beforeSurface, u, v);
            Vec3d centeredAfter = centeredVecTransform.apply(centeredBefore);
            double uAfter = extractSurfaceU(afterSurface, centeredAfter);
            double vAfter = extractSurfaceV(afterSurface, centeredAfter);
            int newCol = Math.max(0, Math.min(2, (int) Math.round(uAfter / step) + 1));
            int newRow = Math.max(0, Math.min(2, (int) Math.round(vAfter / step) + 1));
            remap[oldSlot] = newRow * 3 + newCol;
        }
        return remap;
    }

    public static boolean isIdentitySlotRemap(int[] slotRemap) {
        if (slotRemap == null || slotRemap.length != 9) {
            return true;
        }
        for (int i = 0; i < 9; i++) {
            if (slotRemap[i] != i) {
                return false;
            }
        }
        return true;
    }

    /**
     * Remaps {@code sourceSlot} on every same-block {@link WireLinkMode#LOCAL_RELATIVE} jumper
     * ({@code sourceOffset == ZERO}) using {@code oldToNewSlot}.
     */
    public static boolean remapSameBlockSourceSlots(Map<String, WireConnection> map, int[] oldToNewSlot) {
        if (map == null || map.isEmpty() || isIdentitySlotRemap(oldToNewSlot)) {
            return false;
        }
        boolean changed = false;
        for (Map.Entry<String, WireConnection> entry : map.entrySet()) {
            WireConnection c = entry.getValue();
            if (c != null && c.linkMode() == WireLinkMode.LOCAL_RELATIVE
                    && c.sourceOffset().equals(GridPos.ZERO)
                    && c.sourceSlot() >= 0 && c.sourceSlot() < oldToNewSlot.length) {
                int newSrcSlot = oldToNewSlot[c.sourceSlot()];
                if (newSrcSlot != c.sourceSlot()) {
                    entry.setValue(new WireConnection(
                            c.sourceOffset(),
                            newSrcSlot,
                            c.sourcePort(),
                            c.colorRgb(),
                            c.linkMode(),
                            c.dimensionId(),
                            c.absoluteSourcePos(),
                            c.invisible(),
                            c.thickness(),
                            c.sag(),
                            c.receiverAnchor(),
                            c.sourceAnchor(),
                            c.waypoints()
                    ));
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static Vec3d surfaceInwardNormal(NodeEdgeAnchor.Surface surface) {
        return switch (surface) {
            case FLOOR -> new Vec3d(0.0, 1.0, 0.0);
            case CEILING -> new Vec3d(0.0, -1.0, 0.0);
            case WALL_NORTH -> new Vec3d(0.0, 0.0, -1.0);
            case WALL_SOUTH -> new Vec3d(0.0, 0.0, 1.0);
            case WALL_WEST -> new Vec3d(-1.0, 0.0, 0.0);
            case WALL_EAST -> new Vec3d(1.0, 0.0, 0.0);
        };
    }

    private static Vec3d surfaceCenteredPos(NodeEdgeAnchor.Surface surface, double u, double v) {
        double d = 0.4375;
        return switch (surface) {
            case FLOOR -> new Vec3d(u, -d, v);
            case CEILING -> new Vec3d(u, d, v);
            case WALL_NORTH -> new Vec3d(u, v, d);
            case WALL_SOUTH -> new Vec3d(u, v, -d);
            case WALL_WEST -> new Vec3d(d, v, u);
            case WALL_EAST -> new Vec3d(-d, v, u);
        };
    }

    private static double extractSurfaceU(NodeEdgeAnchor.Surface surface, Vec3d p) {
        return switch (surface) {
            case FLOOR, CEILING, WALL_NORTH, WALL_SOUTH -> p.x();
            case WALL_WEST, WALL_EAST -> p.z();
        };
    }

    private static double extractSurfaceV(NodeEdgeAnchor.Surface surface, Vec3d p) {
        return switch (surface) {
            case FLOOR, CEILING -> p.z();
            case WALL_NORTH, WALL_SOUTH, WALL_WEST, WALL_EAST -> p.y();
        };
    }
}

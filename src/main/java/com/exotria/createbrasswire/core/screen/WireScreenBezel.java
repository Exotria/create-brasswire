package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.port.NodeEdgeAnchor;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.List;

/**
 * Convenience facade for {@link WireScreenBlock} bezel attachment geometry, delegating to
 * {@link NodeEdgeAnchor} with {@link NodeEdgeAnchor#WIRE_SCREEN_BOX}.
 */
public final class WireScreenBezel {

    /** Centerline of the 1px brass bezel strip on the low edge (0.5 / 16 px). */
    public static final double BEZEL_MIN = NodeEdgeAnchor.WIRE_SCREEN_BOX.uMin();

    /** Centerline of the 1px brass bezel strip on the high edge (15.5 / 16 px). */
    public static final double BEZEL_MAX = NodeEdgeAnchor.WIRE_SCREEN_BOX.uMax();

    /** Normal-axis anchor depth inside the 2px panel when flush against the 0 side (1.5 / 16 px). */
    public static final double DEPTH_LOW = NodeEdgeAnchor.WIRE_SCREEN_BOX.depthLow();

    /** Normal-axis anchor depth inside the 2px panel when flush against the 1 side (14.5 / 16 px). */
    public static final double DEPTH_HIGH = NodeEdgeAnchor.WIRE_SCREEN_BOX.depthHigh();

    public enum Surface {
        FLOOR(NodeEdgeAnchor.Surface.FLOOR),
        CEILING(NodeEdgeAnchor.Surface.CEILING),
        WALL_NORTH(NodeEdgeAnchor.Surface.WALL_NORTH),
        WALL_SOUTH(NodeEdgeAnchor.Surface.WALL_SOUTH),
        WALL_WEST(NodeEdgeAnchor.Surface.WALL_WEST),
        WALL_EAST(NodeEdgeAnchor.Surface.WALL_EAST);

        private final NodeEdgeAnchor.Surface edgeSurface;

        Surface(NodeEdgeAnchor.Surface edgeSurface) {
            this.edgeSurface = edgeSurface;
        }

        public NodeEdgeAnchor.Surface toEdgeSurface() {
            return edgeSurface;
        }
    }

    private WireScreenBezel() {}

    public static Vec3d closestBezelAnchor(Surface surface, Vec3d targetRelToScreen) {
        return closestBezelAnchor(surface, targetRelToScreen, List.of());
    }

    public static Vec3d closestBezelAnchor(Surface surface, Vec3d targetRelToScreen, List<Vec3d> existingAnchors) {
        if (surface == null) {
            return new Vec3d(0.5, 0.5, 0.5);
        }
        return NodeEdgeAnchor.closestEdgeAnchor(
                surface.toEdgeSurface(),
                NodeEdgeAnchor.WIRE_SCREEN_BOX,
                targetRelToScreen,
                existingAnchors
        );
    }
}

package com.exotria.createbrasswire.core.graph;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.WireNode;

/**
 * Runtime host abstraction implemented by world/sublevel chunks ({@code LevelWireGraphHost})
 * and moving Create contraptions ({@code ContraptionWireGraphHost}).
 */
public interface WireGraphHost {

    long getCurrentTick();

    /**
     * Returns true if {@code pos} is currently loaded. Must NEVER force-load chunks.
     */
    boolean isPositionLoaded(GridPos pos);

    /**
     * Returns the {@link WireNode} at {@code pos} if loaded and valid, or {@code null} otherwise.
     */
    WireNode getNode(GridPos pos);

    /**
     * Returns the scope key for budget isolation (e.g. {@link GridPos#chunkKey()} for world chunks,
     * or a contraption ID for moving contraptions).
     */
    default long getScopeKey(GridPos pos) {
        return pos.chunkKey();
    }

    /**
     * Notifies the host that a node's state or outputs changed (mark NBT dirty / schedule throttled client sync).
     */
    void markNodeChanged(GridPos pos);

    /**
     * Removes a stale connection from {@code receiverPos}'s {@code inputPortId} when the loaded remote
     * source has been confirmed missing or incompatible.
     */
    void pruneConnection(GridPos receiverPos, String inputPortId);
}

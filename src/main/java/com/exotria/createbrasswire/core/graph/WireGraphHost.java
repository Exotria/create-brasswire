package com.exotria.createbrasswire.core.graph;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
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
     * Returns the {@link WireNode} at {@code addr} (block position + sub-slot) if loaded and valid, or {@code null}.
     */
    WireNode getNode(NodeAddr addr);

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
    void markNodeChanged(NodeAddr addr);

    /**
     * Removes a stale connection from {@code receiverAddr}'s {@code inputPortId} when the loaded remote
     * source has been confirmed missing or incompatible.
     */
    void pruneConnection(NodeAddr receiverAddr, String inputPortId);

    /**
     * Updates an existing input connection in place (e.g., shifting {@code sourceOffset} when a
     * connected block is moved externally via {@code BrasswireAPI.notifyNodeMoved}).
     */
    default void updateConnection(NodeAddr receiverAddr, String inputPortId, com.exotria.createbrasswire.core.port.WireConnection updated) {
    }

    /**
     * Returns the number of chip slots hosted at {@code pos} (1 for standard blocks, up to 9 for 3x3 hosts).
     */
    default int getSlotCount(GridPos pos) {
        return 1;
    }

    /**
     * Fired whenever {@code sourceAddr} transitions in {@code WireGraphEngine}'s reverse index
     * between {@code 0} subscribers and {@code >= 1} subscribers ({@code 0 -> 1} sets
     * {@code hasSubscribers = true}; {@code 1 -> 0} sets {@code hasSubscribers = false}).
     */
    default void onSourceSubscriptionChanged(NodeAddr sourceAddr, boolean hasSubscribers) {
    }
}

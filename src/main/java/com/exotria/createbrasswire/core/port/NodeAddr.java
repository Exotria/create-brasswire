package com.exotria.createbrasswire.core.port;

import java.util.Objects;

/**
 * Unique address of a wire node within a host coordinate space: block position plus sub-slot index.
 *
 * <p>Single-node blocks always use {@code slot = 0}. Multi-slot blocks (such as the 2x2 surface
 * {@code WireGateBlock}) use slots {@code 0..3}, allowing multiple independent gates in the same
 * blockspace to connect both to each other and to external nodes.
 */
public record NodeAddr(GridPos pos, int slot) {

    public NodeAddr {
        Objects.requireNonNull(pos, "pos");
        if (slot < 0) {
            throw new IllegalArgumentException("slot must be >= 0, got " + slot);
        }
    }

    public static NodeAddr of(GridPos pos) {
        return new NodeAddr(pos, 0);
    }

    public static NodeAddr of(GridPos pos, int slot) {
        return new NodeAddr(pos, slot);
    }

    public static NodeAddr of(int x, int y, int z) {
        return new NodeAddr(new GridPos(x, y, z), 0);
    }

    public static NodeAddr of(int x, int y, int z, int slot) {
        return new NodeAddr(new GridPos(x, y, z), slot);
    }

    public long chunkKey() {
        return pos.chunkKey();
    }

    @Override
    public String toString() {
        return slot == 0 ? pos.toString() : pos + "#" + slot;
    }
}

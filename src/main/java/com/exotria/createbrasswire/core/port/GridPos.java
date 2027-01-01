package com.exotria.createbrasswire.core.port;

/**
 * Pure-Java 3D integer block coordinate used throughout the core wire graph so unit tests run
 * without requiring Minecraft classloader bootstrap.
 */
public record GridPos(int x, int y, int z) {
    public static final GridPos ZERO = new GridPos(0, 0, 0);

    public GridPos add(GridPos other) {
        return new GridPos(x + other.x, y + other.y, z + other.z);
    }

    public GridPos subtract(GridPos other) {
        return new GridPos(x - other.x, y - other.y, z - other.z);
    }

    public boolean isZero() {
        return x == 0 && y == 0 && z == 0;
    }

    public double distSqr(GridPos other) {
        double dx = (double) x - other.x;
        double dy = (double) y - other.y;
        double dz = (double) z - other.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Packs the 16x16 chunk coordinates (cx, cz) into a unique 64-bit scope key.
     * Note: Minecraft's {@code ChunkPos.toLong()} swaps the 32-bit halves, so always bridge via
     * {@link #packChunkKey(int, int)}.
     */
    public long chunkKey() {
        return packChunkKey(x >> 4, z >> 4);
    }

    /** Packs chunk coordinates {@code (chunkX, chunkZ)} using Brasswire's canonical 64-bit key order. */
    public static long packChunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }
}

package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Pure-Java thread-safe spatial index partitioning main-world nodes by 16x16 chunk {@code (cx, cz)}
 * and Sable plot-grid nodes by 16x16x16 section {@code (sx, sy, sz)} so client renderers never scan
 * every loaded Brasswire block across the dimension on every frame.
 */
public final class ChunkSpatialIndex<T> {

    /**
     * Strictly exceeds the 16x16x16 section cube half-diagonal ({@code 8 * sqrt(3) ~= 13.86})
     * so rotated Sable airships never clip early at section boundaries.
     */
    public static final double SECTION_BOUNDING_RADIUS = 15.0;

    public record SectionKey(int sx, int sy, int sz) {
        public Vec3d center() {
            return new Vec3d(sx * 16.0 + 8.0, sy * 16.0 + 8.0, sz * 16.0 + 8.0);
        }
    }

    private record EntryRef(boolean plotGrid, long chunkKey, SectionKey sectionKey) {}

    private final Map<Long, Set<T>> mainChunkBuckets = new HashMap<>();
    private final Map<SectionKey, Set<T>> plotSectionBuckets = new HashMap<>();
    private final Map<T, EntryRef> entries = new LinkedHashMap<>();

    public static long packChunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    public static int unpackChunkX(long key) {
        return (int) (key >> 32);
    }

    public static int unpackChunkZ(long key) {
        return (int) key;
    }

    public synchronized void add(T item, int blockX, int blockY, int blockZ, boolean inPlotGrid) {
        if (item == null) {
            return;
        }
        if (entries.containsKey(item)) {
            remove(item);
        }
        if (inPlotGrid) {
            SectionKey sk = new SectionKey(blockX >> 4, blockY >> 4, blockZ >> 4);
            plotSectionBuckets.computeIfAbsent(sk, ignored -> new LinkedHashSet<>()).add(item);
            entries.put(item, new EntryRef(true, 0L, sk));
        } else {
            long ck = packChunkKey(blockX >> 4, blockZ >> 4);
            mainChunkBuckets.computeIfAbsent(ck, ignored -> new LinkedHashSet<>()).add(item);
            entries.put(item, new EntryRef(false, ck, null));
        }
    }

    public synchronized boolean remove(T item) {
        EntryRef ref = entries.remove(item);
        if (ref == null) {
            return false;
        }
        if (ref.plotGrid()) {
            Set<T> bucket = plotSectionBuckets.get(ref.sectionKey());
            if (bucket != null) {
                bucket.remove(item);
                if (bucket.isEmpty()) {
                    plotSectionBuckets.remove(ref.sectionKey());
                }
            }
        } else {
            Set<T> bucket = mainChunkBuckets.get(ref.chunkKey());
            if (bucket != null) {
                bucket.remove(item);
                if (bucket.isEmpty()) {
                    mainChunkBuckets.remove(ref.chunkKey());
                }
            }
        }
        return true;
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized boolean isEmpty() {
        return entries.isEmpty();
    }

    public synchronized int mainChunkBucketCount() {
        return mainChunkBuckets.size();
    }

    public synchronized int plotSectionBucketCount() {
        return plotSectionBuckets.size();
    }

    public synchronized Set<T> snapshotAllSet() {
        return entries.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(new LinkedHashSet<>(entries.keySet()));
    }

    public synchronized List<T> queryNearGlobal(
            double globalX,
            double globalY,
            double globalZ,
            double radiusBlocks,
            UnaryOperator<Vec3d> plotToGlobalProjector
    ) {
        if (entries.isEmpty()) {
            return List.of();
        }
        double r = Math.max(0.0, radiusBlocks);
        List<T> out = new ArrayList<>();

        if (!mainChunkBuckets.isEmpty()) {
            int minCx = ((int) Math.floor(globalX - r)) >> 4;
            int maxCx = ((int) Math.floor(globalX + r)) >> 4;
            int minCz = ((int) Math.floor(globalZ - r)) >> 4;
            int maxCz = ((int) Math.floor(globalZ + r)) >> 4;
            long windowCells = (maxCx - (long) minCx + 1L) * (maxCz - (long) minCz + 1L);
            if (windowCells <= mainChunkBuckets.size()) {
                for (int cx = minCx; cx <= maxCx; cx++) {
                    for (int cz = minCz; cz <= maxCz; cz++) {
                        Set<T> bucket = mainChunkBuckets.get(packChunkKey(cx, cz));
                        if (bucket != null) {
                            out.addAll(bucket);
                        }
                    }
                }
            } else {
                for (Map.Entry<Long, Set<T>> e : mainChunkBuckets.entrySet()) {
                    long key = e.getKey();
                    int cx = unpackChunkX(key);
                    int cz = unpackChunkZ(key);
                    if (cx >= minCx && cx <= maxCx && cz >= minCz && cz <= maxCz) {
                        out.addAll(e.getValue());
                    }
                }
            }
        }

        if (!plotSectionBuckets.isEmpty()) {
            double maxSecDist = r + SECTION_BOUNDING_RADIUS;
            double maxSecDistSqr = maxSecDist * maxSecDist;
            for (Map.Entry<SectionKey, Set<T>> e : plotSectionBuckets.entrySet()) {
                Vec3d localCenter = e.getKey().center();
                Vec3d globalCenter = plotToGlobalProjector != null
                        ? plotToGlobalProjector.apply(localCenter)
                        : localCenter;
                double dx = globalCenter.x() - globalX;
                double dy = globalCenter.y() - globalY;
                double dz = globalCenter.z() - globalZ;
                if (dx * dx + dy * dy + dz * dz <= maxSecDistSqr) {
                    out.addAll(e.getValue());
                }
            }
        }

        return out.isEmpty() ? List.of() : out;
    }
}

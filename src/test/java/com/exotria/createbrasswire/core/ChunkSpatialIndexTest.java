package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.port.ChunkSpatialIndex;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.sable.SpaceTransform;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class ChunkSpatialIndexTest {

    @Test
    void mainWorldQueryCullsDistantChunksAcrossDenseAndSparseWorlds() {
        ChunkSpatialIndex<GridPos> sparse = new ChunkSpatialIndex<>();
        GridPos neg = new GridPos(-33, 64, -17);
        GridPos nearZero = new GridPos(2, 64, 3);
        GridPos far = new GridPos(400, 64, 400);
        sparse.add(neg, neg.x(), neg.y(), neg.z(), false);
        sparse.add(nearZero, nearZero.x(), nearZero.y(), nearZero.z(), false);
        sparse.add(far, far.x(), far.y(), far.z(), false);

        // Sparse branch (bucketCount < windowCells)
        List<GridPos> negHit = sparse.queryNearGlobal(-30.0, 64.0, -15.0, 16.0, null);
        assertEquals(List.of(neg), negHit);

        // Dense branch (bucketCount >= windowCells)
        ChunkSpatialIndex<GridPos> dense = new ChunkSpatialIndex<>();
        for (int cx = 20; cx < 40; cx++) {
            for (int cz = 20; cz < 40; cz++) {
                GridPos p = new GridPos(cx * 16 + 4, 64, cz * 16 + 4);
                dense.add(p, p.x(), p.y(), p.z(), false);
            }
        }
        GridPos local = new GridPos(10, 64, 10);
        dense.add(local, local.x(), local.y(), local.z(), false);
        assertEquals(401, dense.mainChunkBucketCount());

        List<GridPos> denseHit = dense.queryNearGlobal(12.0, 64.0, 12.0, 24.0, null);
        assertEquals(List.of(local), denseHit);
    }

    @Test
    void sablePlotGridSectionsProjectThrough3DRotationAndCullDistantAirships() {
        ChunkSpatialIndex<GridPos> index = new ChunkSpatialIndex<>();
        GridPos shipA1 = new GridPos(20_000_002, 65, 20_000_003);
        GridPos shipA2 = new GridPos(20_000_014, 70, 20_000_012);
        GridPos shipB = new GridPos(20_100_005, 65, 20_000_005);

        index.add(shipA1, shipA1.x(), shipA1.y(), shipA1.z(), true);
        index.add(shipA2, shipA2.x(), shipA2.y(), shipA2.z(), true);
        index.add(shipB, shipB.x(), shipB.y(), shipB.z(), true);

        OrientationMath.Quat rot = OrientationMath.fromEuler(30.0, 90.0, 0.0);
        SpaceTransform shipATransform = SpaceTransform.of(
                new Vec3d(20_000_008, 68, 20_000_008),
                new Vec3d(100, 90, -50),
                rot.x(), rot.y(), rot.z(), rot.w()
        );
        SpaceTransform shipBTransform = SpaceTransform.of(
                new Vec3d(20_100_005, 65, 20_000_005),
                new Vec3d(900, 90, -50),
                0.0, 0.0, 0.0, 1.0
        );
        UnaryOperator<Vec3d> projector = plotVec ->
                plotVec.x() < 20_050_000.0
                        ? shipATransform.localPointToWorld(plotVec)
                        : shipBTransform.localPointToWorld(plotVec);

        List<GridPos> hits = index.queryNearGlobal(105.0, 92.0, -48.0, 20.0, projector);
        assertTrue(hits.contains(shipA1));
        assertTrue(hits.contains(shipA2));
        assertFalse(hits.contains(shipB));
    }

    @Test
    void removeAndReAddPrunesEmptyBucketsCleanly() {
        ChunkSpatialIndex<GridPos> index = new ChunkSpatialIndex<>();
        GridPos m = new GridPos(16, 64, 32);
        GridPos s = new GridPos(20_000_000, 64, 20_000_000);

        index.add(m, m.x(), m.y(), m.z(), false);
        index.add(m, m.x(), m.y(), m.z(), false);
        index.add(s, s.x(), s.y(), s.z(), true);
        assertEquals(2, index.size());
        assertEquals(1, index.mainChunkBucketCount());
        assertEquals(1, index.plotSectionBucketCount());

        assertTrue(index.remove(m));
        assertFalse(index.remove(m));
        assertEquals(0, index.mainChunkBucketCount());

        assertTrue(index.remove(s));
        assertEquals(0, index.plotSectionBucketCount());
        assertTrue(index.isEmpty());
    }
}

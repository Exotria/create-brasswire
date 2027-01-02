package com.exotria.createbrasswire.core.physics;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;

/**
 * Pure-Java safety & fluid-cost math for {@code Wired Shipyard Glue Nozzle & Physics Assembler}.
 *
 * <p>Implements the six locked-in drydock guardrails:
 * <ol>
 *   <li>Drydock Bounding-Box Fence &amp; tag classification ({@code #brasswire:non_stick_pad} stop-walls,
 *       {@code #brasswire:unmovable} / {@code #brasswire:recursive_glue_deny} atomic aborts, atomic
 *       {@code "LEAKS_OUTSIDE_BOUNDS"} check with optional {@code [Adv] Clip at Bounds})</li>
 *   <li>Bulk per-block fluid drain ({@code 0 mB} for already-glued blocks, atomic {@code "LOW_GLUE_FLUID"} check)</li>
 *   <li>Hard span, block-count, and cooldown clamps</li>
 *   <li>Parabolic comedic honey/slime squirt launch trajectory sampler</li>
 * </ol>
 */
public final class ShipyardGlueLogic {

    public static final int DEFAULT_TANK_CAPACITY_MB = 2_000;
    public static final int DEFAULT_GLUE_MB_PER_BLOCK = 25;
    public static final int DEFAULT_MAX_SPAN = 32;
    public static final int DEFAULT_MAX_RECURSIVE_BLOCKS = 512;
    public static final double DEFAULT_MAX_TARGET_RANGE = 24.0;

    private static final int[][] CARDINAL_OFFSETS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private ShipyardGlueLogic() {}

    public enum GlueKind {
        NONE("none"),
        SUPER_GLUE("super_glue"),
        HONEY_GLUE("honey_glue");

        public final String id;

        GlueKind(String id) {
            this.id = id;
        }
    }

    public enum BlockKind {
        AIR_OR_FLUID,
        SOLID,
        NON_STICK_PAD,
        UNMOVABLE
    }

    public record GridPos(int x, int y, int z) {
        public GridPos offset(int dx, int dy, int dz) {
            return new GridPos(x + dx, y + dy, z + dz);
        }
    }

    public record GridBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public static GridBox ofCorners(GridPos a, GridPos b) {
            return new GridBox(
                    Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
                    Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z())
            );
        }

        public int sizeX() { return maxX - minX + 1; }
        public int sizeY() { return maxY - minY + 1; }
        public int sizeZ() { return maxZ - minZ + 1; }

        public int maxSpan() {
            return Math.max(sizeX(), Math.max(sizeY(), sizeZ()));
        }

        public long volume() {
            return (long) sizeX() * sizeY() * sizeZ();
        }

        public boolean contains(GridPos p) {
            return p.x() >= minX && p.x() <= maxX
                    && p.y() >= minY && p.y() <= maxY
                    && p.z() >= minZ && p.z() <= maxZ;
        }
    }

    /** World sampler interface so unit tests run headlessly without Minecraft Level classes. */
    public interface BlockProbe {
        BlockKind classify(GridPos pos);
        boolean isAlreadyGlued(GridPos pos);
    }

    public record GluePlan(
            boolean ok,
            String faultReason,
            List<GridPos> blocks,
            int newlyGluedCount,
            int fluidCostMb
    ) {
        public static GluePlan fail(String reason) {
            return new GluePlan(false, reason, List.of(), 0, 0);
        }
    }

    /**
     * Classifies a piped fluid into {@link GlueKind#HONEY_GLUE} ({@code #c:honey}),
     * {@link GlueKind#SUPER_GLUE} ({@code #c:slime} / {@code liquid_slime} / {@code mucilage}),
     * or {@link GlueKind#NONE}.
     */
    public static GlueKind classifyFluid(String fluidId, boolean isHoneyTag, boolean isSlimeTag) {
        if (isHoneyTag) {
            return GlueKind.HONEY_GLUE;
        }
        if (isSlimeTag) {
            return GlueKind.SUPER_GLUE;
        }
        if (fluidId == null || fluidId.isBlank()) {
            return GlueKind.NONE;
        }
        String lower = fluidId.toLowerCase(Locale.ROOT);
        if (lower.contains("honey")) {
            return GlueKind.HONEY_GLUE;
        }
        if (lower.contains("slime") || lower.contains("mucilage") || lower.contains("glue")) {
            return GlueKind.SUPER_GLUE;
        }
        return GlueKind.NONE;
    }

    /**
     * Plans a {@code Box} mode glue operation across {@code box}, validating span limits, unmovable blocks,
     * and bulk fluid cost (charging {@code 0 mB} for blocks already covered by existing glue).
     */
    public static GluePlan planBoxGlue(
            GridBox box,
            int maxSpan,
            int maxBlocks,
            int glueMbPerBlock,
            int availableFluidMb,
            BlockProbe probe
    ) {
        if (box.maxSpan() > maxSpan) {
            return GluePlan.fail("EXCEEDS_SPAN_LIMIT");
        }
        if (box.volume() > (long) maxSpan * maxSpan * maxSpan) {
            return GluePlan.fail("EXCEEDS_SPAN_LIMIT");
        }

        List<GridPos> blocks = new ArrayList<>();
        int newlyGlued = 0;
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int y = box.minY(); y <= box.maxY(); y++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    GridPos p = new GridPos(x, y, z);
                    BlockKind kind = probe.classify(p);
                    if (kind == BlockKind.UNMOVABLE) {
                        return GluePlan.fail("UNMOVABLE_BLOCK");
                    }
                    if (kind == BlockKind.SOLID) {
                        blocks.add(p);
                        if (blocks.size() > maxBlocks) {
                            return GluePlan.fail("EXCEEDS_BLOCK_LIMIT");
                        }
                        if (!probe.isAlreadyGlued(p)) {
                            newlyGlued++;
                        }
                    }
                }
            }
        }
        if (blocks.isEmpty()) {
            return GluePlan.fail("EMPTY_REGION");
        }
        int costMb = Math.max(0, newlyGlued * Math.max(0, glueMbPerBlock));
        if (availableFluidMb < costMb) {
            return GluePlan.fail("LOW_GLUE_FLUID");
        }
        return new GluePlan(true, "", List.copyOf(blocks), newlyGlued, costMb);
    }

    /**
     * Plans a {@code Recursive Midair} flood-fill glue operation starting at {@code seed} inside
     * the Drydock Bounding Box {@code bounds}.
     *
     * <p>100% atomic: if the connected structure touches an unmovable block, exceeds {@code maxBlocks},
     * leaks outside {@code bounds} (when {@code clipAtBounds == false}), or exceeds {@code availableFluidMb},
     * returns a failure plan with {@code 0 mB} cost and empty block list.
     */
    public static GluePlan planRecursiveGlue(
            GridPos seed,
            GridBox bounds,
            boolean enableRecursiveGlue,
            boolean clipAtBounds,
            int maxSpan,
            int maxBlocks,
            int glueMbPerBlock,
            int availableFluidMb,
            BlockProbe probe
    ) {
        if (!enableRecursiveGlue) {
            return GluePlan.fail("RECURSIVE_DISABLED");
        }
        if (bounds.maxSpan() > maxSpan) {
            return GluePlan.fail("EXCEEDS_SPAN_LIMIT");
        }
        if (!bounds.contains(seed)) {
            return GluePlan.fail("SEED_OUTSIDE_BOUNDS");
        }
        BlockKind seedKind = probe.classify(seed);
        if (seedKind == BlockKind.UNMOVABLE) {
            return GluePlan.fail("UNMOVABLE_BLOCK");
        }
        if (seedKind != BlockKind.SOLID) {
            return GluePlan.fail("EMPTY_SEED");
        }

        List<GridPos> collected = new ArrayList<>();
        Set<GridPos> visited = new HashSet<>();
        Queue<GridPos> queue = new ArrayDeque<>();
        visited.add(seed);
        queue.add(seed);

        int newlyGlued = 0;

        while (!queue.isEmpty()) {
            GridPos cur = queue.poll();
            collected.add(cur);
            if (collected.size() > maxBlocks) {
                return GluePlan.fail("EXCEEDS_BLOCK_LIMIT");
            }
            if (!probe.isAlreadyGlued(cur)) {
                newlyGlued++;
            }

            for (int[] d : CARDINAL_OFFSETS) {
                GridPos next = cur.offset(d[0], d[1], d[2]);
                if (visited.contains(next)) {
                    continue;
                }
                if (!bounds.contains(next)) {
                    // Check if the hull physically leaks across the drydock boundary into a wall or terrain!
                    if (!clipAtBounds) {
                        BlockKind outsideKind = probe.classify(next);
                        if (outsideKind == BlockKind.SOLID || outsideKind == BlockKind.UNMOVABLE) {
                            return GluePlan.fail("LEAKS_OUTSIDE_BOUNDS");
                        }
                    }
                    continue;
                }
                BlockKind nextKind = probe.classify(next);
                if (nextKind == BlockKind.UNMOVABLE) {
                    return GluePlan.fail("UNMOVABLE_BLOCK");
                }
                if (nextKind == BlockKind.NON_STICK_PAD || nextKind == BlockKind.AIR_OR_FLUID) {
                    // Clean drydock cradle stop-wall or air gap — stop without error
                    continue;
                }
                visited.add(next);
                queue.add(next);
            }
        }

        int costMb = Math.max(0, newlyGlued * Math.max(0, glueMbPerBlock));
        if (availableFluidMb < costMb) {
            return GluePlan.fail("LOW_GLUE_FLUID");
        }
        return new GluePlan(true, "", List.copyOf(collected), newlyGlued, costMb);
    }

    /**
     * Generates a parabolic arc of world points from {@code nozzleTip} to {@code target} for the
     * comedic honey/slime squirt launch visual (high enough to read clearly over a drydock gap).
     */
    public static List<Vec3d> computeSquirtArc(Vec3d nozzleTip, Vec3d target, int samples) {
        int count = Math.max(2, Math.min(32, samples));
        double dist = nozzleTip.distanceTo(target);
        double arcHeight = Math.min(4.0, Math.max(0.65, dist * 0.22));
        List<Vec3d> pts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double t = (double) i / (double) (count - 1);
            double x = nozzleTip.x() + (target.x() - nozzleTip.x()) * t;
            double y = nozzleTip.y() + (target.y() - nozzleTip.y()) * t + 4.0 * arcHeight * t * (1.0 - t);
            double z = nozzleTip.z() + (target.z() - nozzleTip.z()) * t;
            pts.add(new Vec3d(x, y, z));
        }
        return List.copyOf(pts);
    }
}

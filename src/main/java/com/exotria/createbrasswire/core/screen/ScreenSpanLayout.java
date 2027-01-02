package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFace;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFacing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java multi-block coplanar auto-spanning solver and spanned canvas math shared by
 * {@code WireTouchscreen} and {@code WireScreen}.
 *
 * <p>All orientation math matches {@link BentoCanvasLayout#projectHitToUv} and
 * {@code WireScreenRenderer#alignToScreenFace} across all 12 {@code (FACE, FACING)} orientations.
 * Contains zero Minecraft imports so spanning invariants can be exhaustively unit tested headlessly.
 */
public final class ScreenSpanLayout {

    public static final int MAX_SPAN_WIDTH = 8;
    public static final int MAX_SPAN_HEIGHT = 6;
    public static final int MAX_CLUSTER_TILES = 64;
    public static final double PX_PER_BLOCK = 120.0 * (16.0 / 14.0);
    public static final double BEZEL_BLOCKS = 1.0 / 16.0;

    private ScreenSpanLayout() {
    }

    public enum ScaleMode {
        STRETCH("stretch", "Stretch"),
        ASPECT_FIT("fit", "Fit Square");

        private final String serialized;
        private final String display;

        ScaleMode(String serialized, String display) {
            this.serialized = serialized;
            this.display = display;
        }

        public String serializedName() {
            return serialized;
        }

        public String displayName() {
            return display;
        }

        public ScaleMode next() {
            ScaleMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static ScaleMode byName(String name) {
            if (name != null) {
                for (ScaleMode m : values()) {
                    if (m.serialized.equalsIgnoreCase(name) || m.name().equalsIgnoreCase(name)) {
                        return m;
                    }
                }
            }
            return STRETCH;
        }
    }

    /**
     * Integer block-space unit vectors for screen-right ({@code +u / +col}) and screen-down
     * ({@code +v / +row}) on a coplanar wall, floor, or ceiling panel array.
     */
    public record PlaneBasis(int rightX, int rightY, int rightZ, int downX, int downY, int downZ) {

        public static PlaneBasis forOrientation(MountFace face, MountFacing facing) {
            if (face == null || facing == null) {
                return new PlaneBasis(1, 0, 0, 0, -1, 0);
            }
            return switch (face) {
                case WALL -> switch (facing) {
                    case NORTH -> new PlaneBasis(-1, 0, 0, 0, -1, 0);
                    case WEST -> new PlaneBasis(0, 0, 1, 0, -1, 0);
                    case EAST -> new PlaneBasis(0, 0, -1, 0, -1, 0);
                    default -> new PlaneBasis(1, 0, 0, 0, -1, 0); // SOUTH
                };
                case FLOOR -> switch (facing) {
                    case SOUTH -> new PlaneBasis(-1, 0, 0, 0, 0, -1);
                    case WEST -> new PlaneBasis(0, 0, -1, 1, 0, 0);
                    case EAST -> new PlaneBasis(0, 0, 1, -1, 0, 0);
                    default -> new PlaneBasis(1, 0, 0, 0, 0, 1); // NORTH
                };
                case CEILING -> switch (facing) {
                    case SOUTH -> new PlaneBasis(1, 0, 0, 0, 0, -1);
                    case WEST -> new PlaneBasis(0, 0, 1, 1, 0, 0);
                    case EAST -> new PlaneBasis(0, 0, -1, -1, 0, 0);
                    default -> new PlaneBasis(-1, 0, 0, 0, 0, 1); // NORTH
                };
            };
        }

        public int[] offsetBlocks(int dCol, int dRow) {
            return new int[]{
                    dCol * rightX + dRow * downX,
                    dCol * rightY + dRow * downY,
                    dCol * rightZ + dRow * downZ
            };
        }
    }

    public record PanelCell(
            int col,
            int row,
            boolean touchscreen,
            boolean wired,
            boolean configured,
            boolean autoSpan,
            int maxW,
            int maxH
    ) {
        public PanelCell {
            maxW = BentoCanvasLayout.clampInt(maxW, 1, MAX_SPAN_WIDTH);
            maxH = BentoCanvasLayout.clampInt(maxH, 1, MAX_SPAN_HEIGHT);
        }

        public PanelCell(int col, int row, boolean touchscreen, boolean wired, boolean configured, boolean autoSpan) {
            this(col, row, touchscreen, wired, configured, autoSpan, MAX_SPAN_WIDTH, MAX_SPAN_HEIGHT);
        }

        public boolean isHardMaster() {
            return wired || configured;
        }
    }

    public record SolvedTile(
            int col,
            int row,
            boolean slave,
            int masterCol,
            int masterRow,
            int spanWidth,
            int spanHeight,
            int tileCol,
            int tileRow
    ) {
    }

    public record VirtualCanvasRect(
            float originX,
            float originY,
            float fullW,
            float fullH,
            float activeX,
            float activeY,
            float activeW,
            float activeH
    ) {
    }

    public static long packKey(int col, int row) {
        return ((long) col << 32) | (row & 0xFFFFFFFFL);
    }

    /**
     * Deterministically partitions a coplanar cluster of panels into non-overlapping spanned
     * rectangles respecting hard masters (wired or user-configured panels), touchscreen canvas
     * pass-through compatibility, {@code autoSpan} opt-outs, and {@code maxW × maxH} caps.
     */
    public static Map<Long, SolvedTile> solve(List<PanelCell> cells, int maxW, int maxH) {
        Map<Long, SolvedTile> result = new HashMap<>();
        if (cells == null || cells.isEmpty()) {
            return result;
        }
        int capW = Math.max(1, maxW);
        int capH = Math.max(1, maxH);

        Map<Long, PanelCell> cellMap = new HashMap<>(cells.size() * 2);
        for (PanelCell c : cells) {
            if (c != null) {
                cellMap.put(packKey(c.col(), c.row()), c);
            }
        }

        Set<Long> claimed = new HashSet<>();

        // 1. Any panel with autoSpan disabled locks to a solo 1x1 master immediately
        for (PanelCell c : cellMap.values()) {
            if (!c.autoSpan()) {
                long k = packKey(c.col(), c.row());
                claimed.add(k);
                result.put(k, new SolvedTile(c.col(), c.row(), false, c.col(), c.row(), 1, 1, 0, 0));
            }
        }

        // 2. Hard masters (wired or user-configured) claim the largest valid rectangle containing themselves
        List<PanelCell> hardMasters = new ArrayList<>();
        for (PanelCell c : cellMap.values()) {
            if (c.autoSpan() && c.isHardMaster()) {
                hardMasters.add(c);
            }
        }
        hardMasters.sort(Comparator
                .comparingInt((PanelCell c) -> c.wired() ? 0 : 1)
                .thenComparingInt(c -> c.touchscreen() ? 0 : 1)
                .thenComparingInt(PanelCell::row)
                .thenComparingInt(PanelCell::col));

        for (PanelCell m : hardMasters) {
            long mk = packKey(m.col(), m.row());
            if (claimed.contains(mk)) {
                continue;
            }
            claimBestRectangle(m, cellMap, claimed, result, capW, capH);
        }

        // 3. Remaining unclaimed panels: prioritize touchscreen, then top-left canonical order
        List<PanelCell> remaining = new ArrayList<>();
        for (PanelCell c : cellMap.values()) {
            if (!claimed.contains(packKey(c.col(), c.row()))) {
                remaining.add(c);
            }
        }
        remaining.sort(Comparator
                .comparingInt((PanelCell c) -> c.touchscreen() ? 0 : 1)
                .thenComparingInt(PanelCell::row)
                .thenComparingInt(PanelCell::col));

        for (PanelCell m : remaining) {
            long mk = packKey(m.col(), m.row());
            if (claimed.contains(mk)) {
                continue;
            }
            claimBestRectangle(m, cellMap, claimed, result, capW, capH);
        }

        return result;
    }

    private static boolean canAbsorb(PanelCell master, PanelCell candidate, Set<Long> claimed) {
        if (candidate == null) {
            return false;
        }
        if (candidate.col() == master.col() && candidate.row() == master.row()) {
            return true;
        }
        if (claimed.contains(packKey(candidate.col(), candidate.row()))) {
            return false;
        }
        if (!candidate.autoSpan() || candidate.isHardMaster()) {
            return false;
        }
        // WireTouchscreen masters may absorb WireScreen tiles (shared canvas pass-through);
        // WireScreen masters never absorb WireTouchscreen tiles.
        if (!master.touchscreen() && candidate.touchscreen()) {
            return false;
        }
        return true;
    }

    private static void claimBestRectangle(
            PanelCell master,
            Map<Long, PanelCell> cellMap,
            Set<Long> claimed,
            Map<Long, SolvedTile> result,
            int maxW,
            int maxH
    ) {
        int mc = master.col();
        int mr = master.row();
        int effMaxW = Math.max(1, Math.min(maxW, master.maxW()));
        int effMaxH = Math.max(1, Math.min(maxH, master.maxH()));

        // Precompute the largest horizontal valid bounds on each row within [mr - effMaxH + 1 .. mr + effMaxH - 1]
        // relative to mc so expanding a rectangle is fast and bounded by effMaxW * effMaxH.
        int bestMinC = mc;
        int bestMaxC = mc;
        int bestMinR = mr;
        int bestMaxR = mr;
        int bestArea = 1;
        int bestAspectDiff = 0;

        for (int minR = mr - effMaxH + 1; minR <= mr; minR++) {
            int maxRAllowed = Math.min(mr + effMaxH - 1, minR + effMaxH - 1);
            // Only start a row band if the column of the master is absorbable across [minR..mr]
            if (!canAbsorbColumn(master, mc, minR, mr, cellMap, claimed)) {
                continue;
            }
            for (int maxR = mr; maxR <= maxRAllowed; maxR++) {
                if (!canAbsorb(master, cellMap.get(packKey(mc, maxR)), claimed)) {
                    break;
                }
                int h = maxR - minR + 1;

                int leftLimit = mc;
                while (leftLimit - 1 >= mc - effMaxW + 1
                        && canAbsorbColumn(master, leftLimit - 1, minR, maxR, cellMap, claimed)) {
                    leftLimit--;
                }
                int rightLimit = mc;
                while (rightLimit + 1 <= mc + effMaxW - 1
                        && canAbsorbColumn(master, rightLimit + 1, minR, maxR, cellMap, claimed)) {
                    rightLimit++;
                }

                // Evaluate all widths fitting inside [leftLimit..rightLimit] capped by effMaxW
                int spanAvailable = rightLimit - leftLimit + 1;
                if (spanAvailable <= effMaxW) {
                    int w = spanAvailable;
                    int area = w * h;
                    int aspectDiff = Math.abs(w - h);
                    if (isBetterRect(area, aspectDiff, minR, leftLimit, bestArea, bestAspectDiff, bestMinR, bestMinC)) {
                        bestArea = area;
                        bestAspectDiff = aspectDiff;
                        bestMinC = leftLimit;
                        bestMaxC = rightLimit;
                        bestMinR = minR;
                        bestMaxR = maxR;
                    }
                } else {
                    int minStart = Math.max(leftLimit, mc - effMaxW + 1);
                    int maxStart = Math.min(mc, rightLimit - effMaxW + 1);
                    for (int minC = minStart; minC <= maxStart; minC++) {
                        int maxC = minC + effMaxW - 1;
                        int w = effMaxW;
                        int area = w * h;
                        int aspectDiff = Math.abs(w - h);
                        if (isBetterRect(area, aspectDiff, minR, minC, bestArea, bestAspectDiff, bestMinR, bestMinC)) {
                            bestArea = area;
                            bestAspectDiff = aspectDiff;
                            bestMinC = minC;
                            bestMaxC = maxC;
                            bestMinR = minR;
                            bestMaxR = maxR;
                        }
                    }
                }
            }
        }

        int finalW = bestMaxC - bestMinC + 1;
        int finalH = bestMaxR - bestMinR + 1;
        for (int r = bestMinR; r <= bestMaxR; r++) {
            for (int c = bestMinC; c <= bestMaxC; c++) {
                long k = packKey(c, r);
                claimed.add(k);
                boolean slave = (c != mc || r != mr);
                result.put(k, new SolvedTile(c, r, slave, mc, mr, finalW, finalH, c - bestMinC, r - bestMinR));
            }
        }
    }

    private static boolean canAbsorbColumn(
            PanelCell master,
            int col,
            int minR,
            int maxR,
            Map<Long, PanelCell> cellMap,
            Set<Long> claimed
    ) {
        for (int r = minR; r <= maxR; r++) {
            if (!canAbsorb(master, cellMap.get(packKey(col, r)), claimed)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isBetterRect(
            int area, int aspectDiff, int minR, int minC,
            int bestArea, int bestAspectDiff, int bestMinR, int bestMinC
    ) {
        if (area != bestArea) {
            return area > bestArea;
        }
        if (aspectDiff != bestAspectDiff) {
            return aspectDiff < bestAspectDiff;
        }
        if (minR != bestMinR) {
            return minR < bestMinR;
        }
        return minC < bestMinC;
    }

    /**
     * Computes virtual pixel coordinates (scaled at {@code (14/16)/120} blocks per pixel) relative
     * to the master tile's center so interior bezels are bridged seamlessly and Z-layer deltas stay
     * constant regardless of span size.
     */
    public static VirtualCanvasRect computeVirtualCanvasRect(
            int spanW,
            int spanH,
            int masterTileCol,
            int masterTileRow,
            ScaleMode scaleMode
    ) {
        int safeW = Math.max(1, spanW);
        int safeH = Math.max(1, spanH);
        int safeCol = BentoCanvasLayout.clampInt(masterTileCol, 0, safeW - 1);
        int safeRow = BentoCanvasLayout.clampInt(masterTileRow, 0, safeH - 1);

        float pxPerBlock = (float) PX_PER_BLOCK;
        float bezelPx = pxPerBlock / 16.0f;
        float originX = -(safeCol * pxPerBlock + 60.0f);
        float originY = -(safeRow * pxPerBlock + 60.0f);
        float fullW = (16 * safeW - 2) * bezelPx;
        float fullH = (16 * safeH - 2) * bezelPx;

        if (scaleMode == ScaleMode.ASPECT_FIT) {
            float side = Math.min(fullW, fullH);
            float activeX = (fullW - side) * 0.5f;
            float activeY = (fullH - side) * 0.5f;
            return new VirtualCanvasRect(originX, originY, fullW, fullH, activeX, activeY, side, side);
        }
        return new VirtualCanvasRect(originX, originY, fullW, fullH, 0.0f, 0.0f, fullW, fullH);
    }

    /**
     * Projects a block-local hit point on tile {@code (tileCol, tileRow)} of a {@code spanW × spanH}
     * spanned screen into normalized {@code [0..1]^2} canvas UVs. Returns {@code null} if outside
     * the outer bezel or inside {@link ScaleMode#ASPECT_FIT} letterbox margins.
     */
    public static double[] projectSpannedHitToCanvasUv(
            MountFace face,
            MountFacing facing,
            int tileCol,
            int tileRow,
            int spanW,
            int spanH,
            ScaleMode scaleMode,
            double localX,
            double localY,
            double localZ
    ) {
        double[] uv = BentoCanvasLayout.projectHitToUv(face, facing, localX, localY, localZ);
        if (uv == null) {
            return null;
        }
        int safeW = Math.max(1, spanW);
        int safeH = Math.max(1, spanH);
        int safeCol = BentoCanvasLayout.clampInt(tileCol, 0, safeW - 1);
        int safeRow = BentoCanvasLayout.clampInt(tileRow, 0, safeH - 1);

        double innerRatio = 14.0 / 16.0;
        double tileFaceU = (uv[0] - 0.5) * innerRatio + 0.5;
        double tileFaceV = (uv[1] - 0.5) * innerRatio + 0.5;

        double spanBlockU = safeCol + tileFaceU;
        double spanBlockV = safeRow + tileFaceV;

        double innerSpanW = safeW - 2.0 * BEZEL_BLOCKS;
        double innerSpanH = safeH - 2.0 * BEZEL_BLOCKS;
        double relU = spanBlockU - BEZEL_BLOCKS;
        double relV = spanBlockV - BEZEL_BLOCKS;

        double outU;
        double outV;
        if (scaleMode == ScaleMode.ASPECT_FIT) {
            double side = Math.min(innerSpanW, innerSpanH);
            outU = (relU - (innerSpanW - side) * 0.5) / side;
            outV = (relV - (innerSpanH - side) * 0.5) / side;
        } else {
            outU = relU / innerSpanW;
            outV = relV / innerSpanH;
        }
        if (outU < 0.0 || outU > 1.0 || outV < 0.0 || outV > 1.0) {
            return null;
        }
        return new double[]{outU, outV};
    }

    /**
     * Fits the interactive Focus-mode overlay canvas inside {@code (maxW, maxH)} preserving the
     * physical spanned aspect ratio (or keeping a square canvas for {@link ScaleMode#ASPECT_FIT}).
     */
    public static int[] computeFocusCanvasSize(int maxW, int maxH, int spanW, int spanH, ScaleMode scaleMode) {
        int safeMaxW = Math.max(72, maxW);
        int safeMaxH = Math.max(72, maxH);
        int safeW = Math.max(1, spanW);
        int safeH = Math.max(1, spanH);
        if (scaleMode == ScaleMode.ASPECT_FIT || safeW == safeH) {
            int sq = Math.min(safeMaxW, safeMaxH);
            return new int[]{sq, sq};
        }
        double aspect = (16.0 * safeW - 2.0) / (16.0 * safeH - 2.0);
        double w = safeMaxW;
        double h = w / aspect;
        if (h > safeMaxH) {
            h = safeMaxH;
            w = h * aspect;
        }
        int iw = BentoCanvasLayout.clampInt((int) Math.round(w), 72, safeMaxW);
        int ih = BentoCanvasLayout.clampInt((int) Math.round(h), 72, safeMaxH);
        return new int[]{iw, ih};
    }
}

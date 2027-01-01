package com.exotria.createbrasswire.core.port;

/**
 * Pure-Java placement and formatting math for efficient, non-overlapping 1-line in-world chip
 * labels on the 3x3 Brasswire micro-chip grid ({@code 16x16} block face).
 *
 * <p>Each 3x3 chip occupies a {@code 4x4} px footprint ({@code [1..5]}, {@code [6..10]},
 * {@code [11..15]}), leaving four dedicated {@code 1 px} horizontal gaps ({@code 0.5}, {@code 5.5},
 * {@code 10.5}, {@code 15.5}). Functional chips place their 1-line label flush on the backing
 * surface inside their edge gap (underneath raised wire arcs so labels don't clash with cables),
 * while dedicated {@code Label Plate} slots center their 1-line text across their {@code 4x4}
 * brass plaque.
 */
public final class ChipLabelLayout {

    public static final int MAX_CHARS = 12;

    private static final float[] CELL_CENTER_PX = {3.0f, 8.0f, 13.0f};
    private static final float[] CELL_MIN_PX = {1.0f, 6.0f, 11.0f};
    private static final float[] CELL_MAX_PX = {5.0f, 10.0f, 15.0f};

    public enum Placement {
        BOTTOM_GAP,
        TOP_GAP,
        CENTER_PLAQUE
    }

    /**
     * Exact surface-space box (in 16-pixel block-face coordinates) for rendering a chip's 1-line
     * nameplate strip.
     */
    public record LabelStrip(
            Placement placement,
            float uCenterPx,
            float vCenterPx,
            float widthPx,
            float heightPx,
            float heightOffSurfaceBlocks
    ) {}

    private ChipLabelLayout() {}

    /**
     * Sanitizes and truncates a raw chip label into a crisp single-line display string of at most
     * {@link #MAX_CHARS} characters, returning {@code ""} when blank.
     */
    public static String formatOneLine(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        boolean prevSpace = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\r' || c == '\n' || c == '\t') {
                c = ' ';
            }
            if (c < 0x20 || c == 0x7F) {
                continue;
            }
            if (c == ' ') {
                if (sb.length() == 0 || prevSpace) {
                    continue;
                }
                prevSpace = true;
                sb.append(' ');
            } else {
                prevSpace = false;
                sb.append(c);
            }
        }
        String cleaned = sb.toString().trim();
        if (cleaned.isEmpty()) {
            return "";
        }
        if (cleaned.length() <= MAX_CHARS) {
            return cleaned;
        }
        return cleaned.substring(0, MAX_CHARS - 1).trim() + "..";
    }

    /**
     * Chooses the non-overlapping placement for a chip in {@code slot} ({@code 0..8}), preferring
     * its dedicated outer/gap edge and flipping to the opposite gap if wires crowd the default edge
     * and the opposite gap is unclaimed by a neighboring labeled chip.
     */
    public static Placement choosePlacement(
            int slot,
            boolean isLabelPlate,
            int bottomWireCount,
            int topWireCount,
            boolean oppositeGapFree
    ) {
        if (isLabelPlate) {
            return Placement.CENTER_PLAQUE;
        }
        int row = Math.max(0, Math.min(2, slot / 3));
        // Default assignment guarantees all 3 rows in a column occupy distinct gaps (0.5, 5.5, 15.5)
        Placement preferred = (row == 2) ? Placement.TOP_GAP : Placement.BOTTOM_GAP;
        if (!oppositeGapFree) {
            return preferred;
        }
        if (preferred == Placement.BOTTOM_GAP && bottomWireCount > topWireCount) {
            return Placement.TOP_GAP;
        }
        if (preferred == Placement.TOP_GAP && topWireCount > bottomWireCount) {
            return Placement.BOTTOM_GAP;
        }
        return preferred;
    }

    /** Computes exact surface-space coordinates for {@code slot} and {@code placement}. */
    public static LabelStrip computeStrip(int slot, Placement placement) {
        int clamped = Math.max(0, Math.min(8, slot));
        int col = clamped % 3;
        int row = clamped / 3;
        float uCenter = CELL_CENTER_PX[col];

        return switch (placement) {
            case CENTER_PLAQUE -> new LabelStrip(
                    Placement.CENTER_PLAQUE,
                    uCenter,
                    CELL_CENTER_PX[row],
                    3.7f,
                    1.35f,
                    2.08f / 16.0f
            );
            case BOTTOM_GAP -> new LabelStrip(
                    Placement.BOTTOM_GAP,
                    uCenter,
                    CELL_MIN_PX[row] - 0.5f, // 0.5, 5.5, or 10.5 px
                    4.7f,
                    0.92f,
                    2.02f / 16.0f // Flush with chip front plane (2.0/16) so 3D chip walls never clip text, beneath 2.25/16 wire arcs
            );
            case TOP_GAP -> new LabelStrip(
                    Placement.TOP_GAP,
                    uCenter,
                    CELL_MAX_PX[row] + 0.5f, // 5.5, 10.5, or 15.5 px
                    4.7f,
                    0.92f,
                    2.02f / 16.0f
            );
        };
    }

    /**
     * Checks whether the opposite gap of {@code slot} is free from any other labeled chip in the
     * same column given the 9-bit {@code labeledMask} and {@code labelPlateMask}.
     */
    public static boolean isOppositeGapFree(int slot, int labeledMask, int labelPlateMask) {
        int clamped = Math.max(0, Math.min(8, slot));
        int col = clamped % 3;
        int row = clamped / 3;
        if (row == 0) {
            // Opposite gap is 5.5 px, which is Row 1's default bottom gap
            int above = 3 + col;
            boolean aboveLabeledFunctional = ((labeledMask & (1 << above)) != 0)
                    && ((labelPlateMask & (1 << above)) == 0);
            return !aboveLabeledFunctional;
        }
        if (row == 1) {
            // Opposite gap is 10.5 px; Row 2 defaults to 15.5 px (top), so 10.5 px is free unless Row 2 needs it
            int above = 6 + col;
            boolean aboveLabeledFunctional = ((labeledMask & (1 << above)) != 0)
                    && ((labelPlateMask & (1 << above)) == 0);
            return !aboveLabeledFunctional;
        }
        // Row 2's default is 15.5 px; opposite gap is 10.5 px (free as long as Row 1 uses its default 5.5 px)
        int below = 3 + col;
        boolean belowLabeledFunctional = ((labeledMask & (1 << below)) != 0)
                && ((labelPlateMask & (1 << below)) == 0);
        return !belowLabeledFunctional;
    }
}

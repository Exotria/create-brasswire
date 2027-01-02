package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Pure-Java decoder, tile model, palette helper, and adaptive grid layout metrics for the
 * {@code WireScreen} Annunciator / Master Caution Grid mode.
 *
 * <p>Accepts either 8–16 digital inputs ({@code In_1..In_16}) or a single 16-bit bitmask input
 * on {@code In_1} (integer {@code >= 2}, or {@code "0x.."} / {@code "0b.."} / binary string),
 * producing backlit fault tiles and a derived {@code AnyAlarm (0/1)} state.
 */
public final class WireScreenAnnunciator {

    public static final int MIN_TILES = 8;
    public static final int MAX_TILES = WireScreenLayout.MAX_INPUT_CHANNELS;
    public static final int MAX_TILE_LABEL_LEN = 10;

    private WireScreenAnnunciator() {}

    public record AnnunciatorTile(int index, String label, boolean active) {
        public AnnunciatorTile {
            index = Math.max(1, Math.min(MAX_TILES, index));
            label = WireScreenLayout.sanitize(label, MAX_TILE_LABEL_LEN);
        }
    }

    public record AnnunciatorSnapshot(
            List<AnnunciatorTile> tiles,
            int activeCount,
            int totalTiles,
            boolean bitmaskMode,
            int rawBitmask
    ) {
        public static final AnnunciatorSnapshot EMPTY =
                new AnnunciatorSnapshot(List.of(), 0, MIN_TILES, false, 0);

        public AnnunciatorSnapshot {
            tiles = (tiles == null || tiles.isEmpty()) ? List.of() : List.copyOf(tiles);
            totalTiles = Math.max(MIN_TILES, Math.min(MAX_TILES, totalTiles));
            activeCount = Math.max(0, Math.min(totalTiles, activeCount));
            rawBitmask &= 0xFFFF;
        }

        public boolean isEmpty() {
            return tiles.isEmpty();
        }

        public boolean anyAlarm() {
            return activeCount > 0;
        }

        public String summaryText() {
            if (activeCount <= 0) {
                return "ALL CLEAR";
            }
            return activeCount + "/" + totalTiles + " ALARM";
        }

        public boolean visuallyEquals(AnnunciatorSnapshot other) {
            if (other == null) {
                return false;
            }
            return activeCount == other.activeCount
                    && totalTiles == other.totalTiles
                    && bitmaskMode == other.bitmaskMode
                    && rawBitmask == other.rawBitmask
                    && Objects.equals(tiles, other.tiles);
        }
    }

    public record TileGridMetrics(
            int cols,
            int rows,
            float startX,
            float startY,
            float cellW,
            float cellH,
            float gutter
    ) {
        public float cellX(int tileIdx) {
            return startX + (tileIdx % cols) * (cellW + gutter);
        }

        public float cellY(int tileIdx) {
            return startY + (tileIdx / cols) * (cellH + gutter);
        }
    }

    public record TilePalette(int fillArgb, int borderArgb, int textArgb) {}

    /**
     * Decodes up to 16 channel values into an {@link AnnunciatorSnapshot}.
     *
     * <p>When only {@code In_1} is connected and carries a numeric bitmask ({@code >= 2}) or a
     * prefixed/binary string ({@code 0x..}, {@code 0b..}, or 2+ chars of {@code 0}/{@code 1}),
     * the 16 bits map directly to tiles 1..16. Otherwise each channel uses standard digital truthiness.
     */
    public static AnnunciatorSnapshot decode(
            WireValue[] values,
            boolean[] activeMask,
            String[] effectiveLabels
    ) {
        int activeInputs = 0;
        int highestActiveInput = 0;
        int highestCustomLabel = 0;

        for (int i = 0; i < MAX_TILES; i++) {
            boolean connected = activeMask != null && i < activeMask.length && activeMask[i];
            if (connected) {
                activeInputs++;
                highestActiveInput = i + 1;
            }
            if (effectiveLabels != null && i < effectiveLabels.length) {
                String lbl = effectiveLabels[i];
                if (lbl != null && !lbl.isBlank() && !WireScreenLayout.isDefaultChannelLabel(i + 1, lbl)) {
                    highestCustomLabel = i + 1;
                }
            }
        }

        boolean in1Connected = activeMask != null && activeMask.length > 0 && activeMask[0];
        WireValue v0 = (values != null && values.length > 0 && values[0] != null) ? values[0] : WireValue.ZERO;

        Integer parsedMask = null;
        if (activeInputs == 1 && in1Connected) {
            parsedMask = tryParseBitmask(v0);
        }

        boolean bitmaskMode = parsedMask != null;
        int rawMask = 0;
        boolean[] tileStates = new boolean[MAX_TILES];

        if (bitmaskMode) {
            rawMask = parsedMask & 0xFFFF;
            for (int i = 0; i < MAX_TILES; i++) {
                tileStates[i] = ((rawMask >>> i) & 1) != 0;
            }
        } else {
            for (int i = 0; i < MAX_TILES; i++) {
                WireValue v = (values != null && i < values.length && values[i] != null) ? values[i] : WireValue.ZERO;
                boolean connected = activeMask != null && i < activeMask.length && activeMask[i];
                boolean on = connected && v.asBoolean();
                tileStates[i] = on;
                if (on) {
                    rawMask |= (1 << i);
                }
            }
        }

        int highestBit = rawMask == 0 ? 0 : (32 - Integer.numberOfLeadingZeros(rawMask));
        int spanNeeded = Math.max(Math.max(highestActiveInput, highestCustomLabel), highestBit);
        int totalTiles = spanNeeded > MIN_TILES ? MAX_TILES : MIN_TILES;

        List<AnnunciatorTile> tiles = new ArrayList<>(totalTiles);
        int activeCount = 0;
        for (int i = 0; i < totalTiles; i++) {
            boolean on = tileStates[i];
            if (on) {
                activeCount++;
            }
            String lbl = resolveTileLabel(i + 1, effectiveLabels);
            tiles.add(new AnnunciatorTile(i + 1, lbl, on));
        }

        return new AnnunciatorSnapshot(tiles, activeCount, totalTiles, bitmaskMode, rawMask);
    }

    /**
     * Attempts to interpret a single {@code In_1} value as a 16-bit bitmask. Returns {@code null}
     * for ordinary single-bit booleans ({@code 0} / {@code 1}) or non-bitmask strings.
     */
    public static Integer tryParseBitmask(WireValue value) {
        if (value == null) {
            return null;
        }
        if (value.type() == PortType.NUMBER) {
            double num = value.asNumber();
            if (!Double.isFinite(num)) {
                return null;
            }
            long rounded = Math.round(num);
            if (rounded >= 2L) {
                return (int) (rounded & 0xFFFFL);
            }
            return null;
        }
        if (value.type() == PortType.STRING) {
            String raw = value.asString().trim();
            if (raw.isEmpty()) {
                return null;
            }
            String lower = raw.toLowerCase(Locale.ROOT);
            try {
                if (lower.startsWith("0x") && lower.length() > 2) {
                    return Integer.parseInt(lower.substring(2), 16) & 0xFFFF;
                }
                if (lower.startsWith("0b") && lower.length() > 2) {
                    return Integer.parseInt(lower.substring(2), 2) & 0xFFFF;
                }
                if (raw.length() >= 2 && raw.length() <= MAX_TILES && isBinaryDigits(raw)) {
                    return Integer.parseInt(raw, 2) & 0xFFFF;
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static boolean isBinaryDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '0' && c != '1') {
                return false;
            }
        }
        return true;
    }

    private static String resolveTileLabel(int ch1Based, String[] effectiveLabels) {
        if (effectiveLabels != null && ch1Based - 1 < effectiveLabels.length) {
            String raw = effectiveLabels[ch1Based - 1];
            if (raw != null && !raw.isBlank() && !WireScreenLayout.isDefaultChannelLabel(ch1Based, raw)) {
                return WireScreenLayout.sanitize(raw, MAX_TILE_LABEL_LEN);
            }
        }
        return "F" + ch1Based;
    }

    /**
     * Computes clean adaptive tile geometry for 8- or 16-tile grids across square and wide spanned panels.
     */
    public static TileGridMetrics computeGridMetrics(
            float canvasW,
            float canvasH,
            float topY,
            float padX,
            int totalTiles
    ) {
        float availW = Math.max(24.0f, canvasW - padX * 2.0f);
        float availH = Math.max(24.0f, canvasH - topY - 4.0f);
        float aspect = availW / availH;

        int cols;
        int rows;
        if (totalTiles <= MIN_TILES) {
            if (aspect >= 1.45f) {
                cols = 4;
                rows = 2;
            } else {
                cols = 2;
                rows = 4;
            }
        } else {
            if (aspect >= 2.35f) {
                cols = 8;
                rows = 2;
            } else {
                cols = 4;
                rows = 4;
            }
        }

        float gutter = cols >= 8 ? 1.8f : 2.5f;
        float cellW = Math.max(8.0f, (availW - gutter * (cols - 1)) / cols);
        float cellH = Math.max(8.0f, (availH - gutter * (rows - 1)) / rows);
        return new TileGridMetrics(cols, rows, padX, topY, cellW, cellH, gutter);
    }

    /**
     * Resolves industrial backlit tile colors for active/inactive states, honoring {@code UNLOADED}
     * desaturation when the backing node or wired source chunk is unloaded.
     */
    public static TilePalette resolvePalette(
            WireScreenLayout.PhosphorTheme theme,
            boolean active,
            boolean staleUnloaded
    ) {
        if (!active) {
            return new TilePalette(0xFF111827, 0xFF283548, 0xFF475569);
        }
        WireScreenLayout.PhosphorTheme eff = theme == null ? WireScreenLayout.PhosphorTheme.AMBER : theme;
        int fillRgb;
        int borderRgb;
        int textRgb;
        switch (eff) {
            case RED -> {
                fillRgb = 0x991B1B;
                borderRgb = 0xF87171;
                textRgb = 0xFFF1F2;
            }
            case GREEN -> {
                fillRgb = 0x166534;
                borderRgb = 0x4ADE80;
                textRgb = 0xF0FDF4;
            }
            case CYAN -> {
                fillRgb = 0x075985;
                borderRgb = 0x38BDF8;
                textRgb = 0xF0F9FF;
            }
            default -> {
                fillRgb = 0x92400E;
                borderRgb = 0xFBBF24;
                textRgb = 0xFEF3C7;
            }
        }
        if (staleUnloaded) {
            fillRgb = WireScreenLayout.desaturateForUnloaded(fillRgb);
            borderRgb = WireScreenLayout.desaturateForUnloaded(borderRgb);
            textRgb = WireScreenLayout.desaturateForUnloaded(textRgb);
        }
        return new TilePalette(fillRgb | 0xFF000000, borderRgb | 0xFF000000, textRgb | 0xFF000000);
    }
}

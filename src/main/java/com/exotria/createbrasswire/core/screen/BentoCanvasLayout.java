package com.exotria.createbrasswire.core.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java shared {@code 12 × 12} Bento snap-grid canvas engine used by both
 * {@code WireTouchscreen} and future upgraded {@code WireScreen} panels.
 *
 * <p>Every widget occupies a non-overlapping integer rectangle {@code (x, y, w, h)} on a
 * {@code 12 × 12} grid ({@code 12} divides evenly by {@code 1, 2, 3, 4, 6}), enabling
 * asymmetric cockpit layouts (e.g., full-width bottom terminal/bargraph + left status +
 * right control cluster). Supports a 4-page stack ({@code 0..3}) with local page tabs,
 * wired {@code Page} input (change-driven override or locked), and 3 edge/rear port banks.
 */
public final class BentoCanvasLayout {

    public static final int SCHEMA_VERSION = 2;
    public static final int GRID_SIZE = 12;
    public static final int MAX_PAGES = 4;
    public static final int MAX_WIDGETS_PER_PAGE = 12;
    public static final int MAX_CHANNELS = 8;
    public static final int MAX_LABEL_LEN = 24;
    public static final int TOUCH_PULSE_TICKS = 8;
    public static final int MAX_GLASS_OPACITY_PCT = 45;
    public static final int MAX_TEXT_BOX_CHARS = 1024;
    public static final int MAX_WRAPPED_LINES = 64;

    // Tint presets for Transparent HUD Glass
    public static final int TINT_CLEAR = 0xD8F1FF;
    public static final int TINT_SMOKED = 0x334155;
    public static final int TINT_AMBER = 0xF59E0B;
    public static final int TINT_CYAN = 0x38BDF8;
    public static final int TINT_NV_GREEN = 0x22C55E;

    public static final int[] TINT_PRESETS = {
            TINT_CLEAR, TINT_SMOKED, TINT_AMBER, TINT_CYAN, TINT_NV_GREEN
    };

    private static final double INNER_SPAN = 14.0 / 16.0;

    private BentoCanvasLayout() {
    }

    public enum PanelStyle {
        BRASS_CRT("crt", "Brass CRT"),
        HUD_GLASS("glass", "HUD Glass");

        private final String serialized;
        private final String display;

        PanelStyle(String serialized, String display) {
            this.serialized = serialized;
            this.display = display;
        }

        public String serializedName() {
            return serialized;
        }

        public String displayName() {
            return display;
        }

        public static PanelStyle byName(String name) {
            if (name != null) {
                for (PanelStyle s : values()) {
                    if (s.serialized.equalsIgnoreCase(name) || s.name().equalsIgnoreCase(name)) {
                        return s;
                    }
                }
            }
            return BRASS_CRT;
        }

        public PanelStyle next() {
            PanelStyle[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum PlacementDepth {
        BACK("back", "Back (0-2px)", 0, 2, -0.371f),
        MIDDLE("middle", "Middle (7-9px)", 7, 9, 0.066f),
        FRONT("front", "Front (14-16px)", 14, 16, 0.4895f);

        private final String serialized;
        private final String display;
        private final int minPx;
        private final int maxPx;
        private final float frontSurfaceZ;

        PlacementDepth(String serialized, String display, int minPx, int maxPx, float frontSurfaceZ) {
            this.serialized = serialized;
            this.display = display;
            this.minPx = minPx;
            this.maxPx = maxPx;
            this.frontSurfaceZ = frontSurfaceZ;
        }

        public String serializedName() {
            return serialized;
        }

        public String displayName() {
            return display;
        }

        public int minPx() {
            return minPx;
        }

        public int maxPx() {
            return maxPx;
        }

        /** Z offset from block center along the screen's outward facing axis for BER placement. */
        public float frontSurfaceZ() {
            return frontSurfaceZ;
        }

        /** Center thickness in [0..1] along the panel's outward normal. */
        public double midDepthNormalized() {
            return ((minPx + maxPx) * 0.5) / 16.0;
        }

        public static PlacementDepth byName(String name) {
            if (name != null) {
                for (PlacementDepth d : values()) {
                    if (d.serialized.equalsIgnoreCase(name) || d.name().equalsIgnoreCase(name)) {
                        return d;
                    }
                }
            }
            return BACK;
        }

        public PlacementDepth next() {
            PlacementDepth[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum WidgetKind {
        BUTTON("button", "Button", true),
        FOCUS_BUTTON("focus", "Focus", false),
        SLIDER("slider", "Slider", true),
        XY_PAD("xy_pad", "XY Pad", true),
        READOUT("readout", "Readout", false),
        BARGRAPH("bargraph", "Bargraph", false),
        LAMP("lamp", "Lamp", false),
        TERMINAL("terminal", "Terminal", true),
        TEXT_BOX("text_box", "Text Box", false),
        CAMERA_LINK("camera", "Camera", false),
        LEDGER("ledger", "Ledger", true);

        private final String serialized;
        private final String display;
        private final boolean interactiveWireOutput;

        WidgetKind(String serialized, String display, boolean interactiveWireOutput) {
            this.serialized = serialized;
            this.display = display;
            this.interactiveWireOutput = interactiveWireOutput;
        }

        public String serializedName() {
            return serialized;
        }

        public String displayName() {
            return display;
        }

        public boolean isInteractiveWireOutput() {
            return interactiveWireOutput;
        }

        public static WidgetKind byName(String name) {
            if (name != null) {
                for (WidgetKind k : values()) {
                    if (k.serialized.equalsIgnoreCase(name) || k.name().equalsIgnoreCase(name)) {
                        return k;
                    }
                }
            }
            return BUTTON;
        }

        public WidgetKind next() {
            WidgetKind[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum ButtonAction {
        MOMENTARY("momentary", "Momentary"),
        TOGGLE("toggle", "Toggle"),
        GO_TO_PAGE("page", "Go to Page");

        private final String serialized;
        private final String display;

        ButtonAction(String serialized, String display) {
            this.serialized = serialized;
            this.display = display;
        }

        public String serializedName() {
            return serialized;
        }

        public String displayName() {
            return display;
        }

        public static ButtonAction byName(String name) {
            if (name != null) {
                for (ButtonAction a : values()) {
                    if (a.serialized.equalsIgnoreCase(name) || a.name().equalsIgnoreCase(name)) {
                        return a;
                    }
                }
            }
            return MOMENTARY;
        }

        public ButtonAction next() {
            ButtonAction[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum PortBank {
        ALL("all", "All Ports"),
        DISPLAY("display", "Display"),
        CONTROLS("controls", "Controls"),
        BUS("bus", "Bus");

        private final String serialized;
        private final String display;

        PortBank(String serialized, String display) {
            this.serialized = serialized;
            this.display = display;
        }

        public String serializedName() {
            return serialized;
        }

        public String displayName() {
            return display;
        }
    }

    /** Orientation enum mirroring Minecraft's AttachFace so core stays MC-free. */
    public enum MountFace {
        WALL, FLOOR, CEILING
    }

    /** Horizontal facing enum mirroring Minecraft's horizontal Direction. */
    public enum MountFacing {
        NORTH, SOUTH, WEST, EAST
    }

    public record BentoWidget(
            int id,
            WidgetKind kind,
            int x,
            int y,
            int w,
            int h,
            String label,
            int channel,
            ButtonAction action,
            int targetPage,
            double minValue,
            double maxValue,
            int accentRgb
    ) {
        public BentoWidget {
            id = Math.max(1, id);
            kind = kind == null ? WidgetKind.BUTTON : kind;
            x = clampInt(x, 0, GRID_SIZE - 1);
            y = clampInt(y, 0, GRID_SIZE - 1);
            w = clampInt(w, 1, GRID_SIZE - x);
            h = clampInt(h, 1, GRID_SIZE - y);
            label = sanitize(label, MAX_LABEL_LEN);
            channel = clampInt(channel, 1, MAX_CHANNELS);
            action = action == null ? ButtonAction.MOMENTARY : action;
            targetPage = clampInt(targetPage, 0, MAX_PAGES - 1);
            if (!Double.isFinite(minValue)) minValue = 0.0;
            if (!Double.isFinite(maxValue)) maxValue = 1.0;
            if (Math.abs(maxValue - minValue) < 1e-9) {
                maxValue = minValue + 1.0;
            }
            accentRgb = accentRgb & 0xFFFFFF;
        }

        public boolean overlaps(int ox, int oy, int ow, int oh) {
            return x < ox + ow && x + w > ox && y < oy + oh && y + h > oy;
        }

        public boolean overlaps(BentoWidget other) {
            return overlaps(other.x, other.y, other.w, other.h);
        }

        public boolean containsCell(int cx, int cy) {
            return cx >= x && cx < x + w && cy >= y && cy < y + h;
        }

        public double normToValue(double norm) {
            double t = Math.max(0.0, Math.min(1.0, norm));
            return minValue + t * (maxValue - minValue);
        }

        public double valueToNorm(double value) {
            if (!Double.isFinite(value)) return 0.0;
            double span = maxValue - minValue;
            if (Math.abs(span) < 1e-9) return 0.0;
            return Math.max(0.0, Math.min(1.0, (value - minValue) / span));
        }

        public BentoWidget withRect(int nx, int ny, int nw, int nh) {
            return new BentoWidget(id, kind, nx, ny, nw, nh, label, channel, action, targetPage, minValue, maxValue, accentRgb);
        }
    }

    public record BentoPage(int index, String name, List<BentoWidget> widgets) {
        public BentoPage {
            index = clampInt(index, 0, MAX_PAGES - 1);
            name = sanitize(name, 16);
            if (name.isEmpty()) {
                name = "P" + (index + 1);
            }
            widgets = widgets == null ? List.of() : List.copyOf(widgets);
        }

        public BentoWidget findById(int id) {
            for (BentoWidget w : widgets) {
                if (w.id() == id) {
                    return w;
                }
            }
            return null;
        }
    }

    public record CanvasDocument(
            int schemaVersion,
            PanelStyle style,
            PlacementDepth depth,
            WireScreenLayout.PhosphorTheme theme,
            int glassTintRgb,
            int glassOpacityPct,
            boolean lockPageToWire,
            String title,
            List<BentoPage> pages,
            boolean autoSpan,
            ScreenSpanLayout.ScaleMode scaleMode,
            WireScreenLedger.LedgerDocument ledger
    ) {
        public CanvasDocument(
                int schemaVersion,
                PanelStyle style,
                PlacementDepth depth,
                WireScreenLayout.PhosphorTheme theme,
                int glassTintRgb,
                int glassOpacityPct,
                boolean lockPageToWire,
                String title,
                List<BentoPage> pages
        ) {
            this(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct, lockPageToWire, title, pages,
                    true, ScreenSpanLayout.ScaleMode.STRETCH, WireScreenLedger.LedgerDocument.DEFAULT);
        }

        public CanvasDocument(
                int schemaVersion,
                PanelStyle style,
                PlacementDepth depth,
                WireScreenLayout.PhosphorTheme theme,
                int glassTintRgb,
                int glassOpacityPct,
                boolean lockPageToWire,
                String title,
                List<BentoPage> pages,
                boolean autoSpan,
                ScreenSpanLayout.ScaleMode scaleMode
        ) {
            this(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct, lockPageToWire, title, pages,
                    autoSpan, scaleMode, WireScreenLedger.LedgerDocument.DEFAULT);
        }

        public CanvasDocument {
            schemaVersion = SCHEMA_VERSION;
            style = style == null ? PanelStyle.BRASS_CRT : style;
            depth = depth == null ? PlacementDepth.BACK : depth;
            theme = theme == null ? WireScreenLayout.PhosphorTheme.AMBER : theme;
            glassTintRgb = glassTintRgb & 0xFFFFFF;
            glassOpacityPct = clampInt(glassOpacityPct, 0, MAX_GLASS_OPACITY_PCT);
            title = sanitize(title, MAX_LABEL_LEN);
            scaleMode = scaleMode == null ? ScreenSpanLayout.ScaleMode.STRETCH : scaleMode;
            ledger = ledger == null ? WireScreenLedger.LedgerDocument.DEFAULT : ledger;

            List<BentoPage> normalized = new ArrayList<>(MAX_PAGES);
            for (int i = 0; i < MAX_PAGES; i++) {
                BentoPage found = null;
                if (pages != null) {
                    for (BentoPage p : pages) {
                        if (p != null && p.index() == i) {
                            found = p;
                            break;
                        }
                    }
                    if (found == null && i < pages.size() && pages.get(i) != null) {
                        BentoPage raw = pages.get(i);
                        found = new BentoPage(i, raw.name(), raw.widgets());
                    }
                }
                normalized.add(found != null ? found : new BentoPage(i, "P" + (i + 1), List.of()));
            }
            pages = List.copyOf(normalized);
        }

        public BentoPage page(int index) {
            return pages.get(clampInt(index, 0, MAX_PAGES - 1));
        }

        public CanvasDocument withPage(BentoPage updated) {
            List<BentoPage> copy = new ArrayList<>(pages);
            copy.set(updated.index(), updated);
            return new CanvasDocument(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, title, copy, autoSpan, scaleMode, ledger);
        }

        public CanvasDocument withStyle(PanelStyle newStyle) {
            return new CanvasDocument(schemaVersion, newStyle, depth, theme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, title, pages, autoSpan, scaleMode, ledger);
        }

        public CanvasDocument withDepth(PlacementDepth newDepth) {
            return new CanvasDocument(schemaVersion, style, newDepth, theme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, title, pages, autoSpan, scaleMode, ledger);
        }

        public CanvasDocument withTheme(WireScreenLayout.PhosphorTheme newTheme) {
            return new CanvasDocument(schemaVersion, style, depth, newTheme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, title, pages, autoSpan, scaleMode, ledger);
        }

        public CanvasDocument withTint(int rgb, int opacityPct) {
            return new CanvasDocument(schemaVersion, style, depth, theme, rgb, opacityPct,
                    lockPageToWire, title, pages, autoSpan, scaleMode, ledger);
        }

        public CanvasDocument withLockPageToWire(boolean lock) {
            return new CanvasDocument(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct,
                    lock, title, pages, autoSpan, scaleMode, ledger);
        }

        public CanvasDocument withTitle(String newTitle) {
            return new CanvasDocument(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, newTitle, pages, autoSpan, scaleMode, ledger);
        }

        public CanvasDocument withAutoSpan(boolean newAutoSpan) {
            return new CanvasDocument(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, title, pages, newAutoSpan, scaleMode, ledger);
        }

        public CanvasDocument withScaleMode(ScreenSpanLayout.ScaleMode newScaleMode) {
            return new CanvasDocument(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, title, pages, autoSpan, newScaleMode, ledger);
        }

        public CanvasDocument withLedger(WireScreenLedger.LedgerDocument newLedger) {
            return new CanvasDocument(schemaVersion, style, depth, theme, glassTintRgb, glassOpacityPct,
                    lockPageToWire, title, pages, autoSpan, scaleMode, newLedger);
        }

        public boolean hasWidgetOfKind(WidgetKind targetKind) {
            if (targetKind == null) {
                return false;
            }
            for (BentoPage p : pages) {
                for (BentoWidget w : p.widgets()) {
                    if (w.kind() == targetKind) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Looks up the first widget label bound to an output/input channel across all pages. */
        public String findChannelLabel(int channel, boolean output) {
            if (output && ledger != null) {
                WireScreenLedger.CellRef bound = ledger.outputBinding(channel);
                if (bound != null) {
                    return "Ledger " + bound.format();
                }
            }
            for (BentoPage p : pages) {
                for (BentoWidget w : p.widgets()) {
                    if (w.kind() == WidgetKind.LEDGER) {
                        continue;
                    }
                    if (w.channel() == channel && !w.label().isEmpty()) {
                        boolean matches = output
                                ? (w.kind().isInteractiveWireOutput()
                                        && !(w.kind() == WidgetKind.BUTTON && w.action() == ButtonAction.GO_TO_PAGE))
                                : (w.kind() == WidgetKind.READOUT || w.kind() == WidgetKind.BARGRAPH
                                        || w.kind() == WidgetKind.LAMP || w.kind() == WidgetKind.TERMINAL
                                        || w.kind() == WidgetKind.TEXT_BOX
                                        || w.kind() == WidgetKind.SLIDER || w.kind() == WidgetKind.BUTTON);
                        if (matches) {
                            return w.label();
                        }
                    }
                }
            }
            return "";
        }
    }

    public record HitResult(BentoWidget widget, double localU, double localV) {
    }

    // ---- Presets ----

    public static CanvasDocument defaultDocument() {
        return presetFourButtons();
    }

    /**
     * Aligns {@code doc}'s style and mounting depth to match the owning block's {@code BlockState}
     * properties when placed via {@code /setblock}, schematics, or older saves without a Canvas tag.
     */
    public static CanvasDocument reconcileDocumentState(
            CanvasDocument doc,
            PanelStyle stateStyle,
            PlacementDepth stateDepth
    ) {
        CanvasDocument base = doc != null ? doc : defaultDocument();
        PanelStyle targetStyle = stateStyle != null ? stateStyle : base.style();
        PlacementDepth targetDepth = stateDepth != null ? stateDepth : base.depth();
        if (base.style() == targetStyle && base.depth() == targetDepth) {
            return base;
        }
        return base.withStyle(targetStyle).withDepth(targetDepth);
    }

    public static CanvasDocument presetFourButtons() {
        List<BentoWidget> p0 = List.of(
                new BentoWidget(1, WidgetKind.READOUT, 0, 0, 10, 2, "Status", 1, ButtonAction.MOMENTARY, 0, 0, 100, 0),
                new BentoWidget(2, WidgetKind.FOCUS_BUTTON, 10, 0, 2, 2, "Focus", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0),
                new BentoWidget(3, WidgetKind.BUTTON, 0, 2, 6, 5, "Btn 1", 1, ButtonAction.TOGGLE, 0, 0, 1, 0x22C55E),
                new BentoWidget(4, WidgetKind.BUTTON, 6, 2, 6, 5, "Btn 2", 2, ButtonAction.TOGGLE, 0, 0, 1, 0x38BDF8),
                new BentoWidget(5, WidgetKind.BUTTON, 0, 7, 6, 5, "Btn 3", 3, ButtonAction.MOMENTARY, 0, 0, 1, 0xF59E0B),
                new BentoWidget(6, WidgetKind.BUTTON, 6, 7, 6, 5, "Btn 4", 4, ButtonAction.MOMENTARY, 0, 0, 1, 0xEF4444)
        );
        return buildPresetDocument("Controls", WireScreenLayout.PhosphorTheme.AMBER, p0);
    }

    public static CanvasDocument presetRadarAndControls() {
        List<BentoWidget> p0 = List.of(
                new BentoWidget(1, WidgetKind.XY_PAD, 0, 0, 8, 9, "XY Radar", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0x38BDF8),
                new BentoWidget(2, WidgetKind.FOCUS_BUTTON, 8, 0, 4, 2, "Focus", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0),
                new BentoWidget(3, WidgetKind.BUTTON, 8, 2, 4, 2, "Lock", 1, ButtonAction.TOGGLE, 0, 0, 1, 0x22C55E),
                new BentoWidget(4, WidgetKind.BUTTON, 8, 4, 4, 2, "Pulse", 2, ButtonAction.MOMENTARY, 0, 0, 1, 0xF59E0B),
                new BentoWidget(5, WidgetKind.LAMP, 8, 6, 4, 3, "Ready", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0x22C55E),
                new BentoWidget(6, WidgetKind.SLIDER, 0, 9, 12, 3, "Gain", 3, ButtonAction.MOMENTARY, 0, 0, 100, 0xF59E0B)
        );
        return buildPresetDocument("Radar", WireScreenLayout.PhosphorTheme.GREEN, p0);
    }

    public static CanvasDocument presetTelemetryConsole() {
        List<BentoWidget> p0 = List.of(
                new BentoWidget(1, WidgetKind.READOUT, 0, 0, 5, 4, "Speed", 1, ButtonAction.MOMENTARY, 0, 0, 256, 0),
                new BentoWidget(2, WidgetKind.READOUT, 5, 0, 5, 4, "Load", 2, ButtonAction.MOMENTARY, 0, 0, 100, 0),
                new BentoWidget(3, WidgetKind.FOCUS_BUTTON, 10, 0, 2, 2, "Focus", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0),
                new BentoWidget(4, WidgetKind.LAMP, 10, 2, 2, 2, "Warn", 3, ButtonAction.MOMENTARY, 0, 0, 1, 0xEF4444),
                new BentoWidget(5, WidgetKind.BARGRAPH, 0, 4, 8, 4, "Level", 2, ButtonAction.MOMENTARY, 0, 0, 100, 0x38BDF8),
                new BentoWidget(6, WidgetKind.BUTTON, 8, 4, 4, 4, "Reset", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0xF59E0B),
                new BentoWidget(7, WidgetKind.SLIDER, 0, 8, 12, 4, "Throttle", 4, ButtonAction.MOMENTARY, 0, 0, 100, 0x22C55E)
        );
        return buildPresetDocument("Telemetry", WireScreenLayout.PhosphorTheme.WHITE, p0);
    }

    public static CanvasDocument presetCompanionTerminal() {
        List<BentoWidget> p0 = List.of(
                new BentoWidget(1, WidgetKind.TERMINAL, 0, 0, 9, 9, "Companion", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0x22C55E),
                new BentoWidget(2, WidgetKind.FOCUS_BUTTON, 9, 0, 3, 3, "Focus", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0),
                new BentoWidget(3, WidgetKind.BUTTON, 9, 3, 3, 3, "Go", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0x22C55E),
                new BentoWidget(4, WidgetKind.BUTTON, 9, 6, 3, 3, "Stop", 2, ButtonAction.MOMENTARY, 0, 0, 1, 0xEF4444),
                new BentoWidget(5, WidgetKind.CAMERA_LINK, 0, 9, 8, 3, "Periscope", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0x38BDF8),
                new BentoWidget(6, WidgetKind.BUTTON, 8, 9, 4, 3, "Page 2", 3, ButtonAction.GO_TO_PAGE, 1, 0, 1, 0xF59E0B)
        );
        return buildPresetDocument("Terminal", WireScreenLayout.PhosphorTheme.GREEN, p0);
    }

    public static CanvasDocument presetLedgerSheet() {
        List<BentoWidget> p0 = List.of(
                new BentoWidget(1, WidgetKind.READOUT, 0, 0, 10, 2, "Ledger", 1, ButtonAction.MOMENTARY, 0, 0, 100, 0),
                new BentoWidget(2, WidgetKind.FOCUS_BUTTON, 10, 0, 2, 2, "Focus", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0),
                new BentoWidget(3, WidgetKind.LEDGER, 0, 2, 12, 10, "Sheet", 1, ButtonAction.MOMENTARY, 0, 0, 1, 0)
        );
        WireScreenLedger.LedgerDocument starter = WireScreenLedger.LedgerDocument.DEFAULT
                .withDimensions(4, 8)
                .withDecimals(2)
                .withShowHeaders(true)
                .withCellEdit(0, 0, "In 1")
                .withCellEdit(1, 0, "=IN1")
                .withCellEdit(2, 0, "Gate")
                .withCellEdit(3, 0, "[X]")
                .withCellEdit(0, 1, "In 2")
                .withCellEdit(1, 1, "=IN2")
                .withCellEdit(2, 1, "Gain")
                .withCellEdit(3, 1, "1")
                .withCellEdit(0, 2, "Sum")
                .withCellEdit(1, 2, "=SUM(B1:B2)")
                .withCellEdit(0, 3, "Out 1")
                .withCellEdit(1, 3, "=IF(D1, B3 * D2, 0)")
                .withOutputBinding(1, new WireScreenLedger.CellRef(1, 3));
        return buildPresetDocument("Ledger", WireScreenLayout.PhosphorTheme.AMBER, p0).withLedger(starter);
    }

    private static CanvasDocument buildPresetDocument(
            String title,
            WireScreenLayout.PhosphorTheme theme,
            List<BentoWidget> page0Widgets
    ) {
        List<BentoPage> pages = List.of(
                new BentoPage(0, "Main", page0Widgets),
                new BentoPage(1, "Aux", List.of(
                        new BentoWidget(1, WidgetKind.READOUT, 0, 0, 10, 2, "Aux Page", 1, ButtonAction.MOMENTARY, 0, 0, 100, 0),
                        new BentoWidget(2, WidgetKind.BUTTON, 10, 0, 2, 2, "Back", 1, ButtonAction.GO_TO_PAGE, 0, 0, 1, 0xF59E0B)
                )),
                new BentoPage(2, "P3", List.of()),
                new BentoPage(3, "P4", List.of())
        );
        return new CanvasDocument(
                SCHEMA_VERSION,
                PanelStyle.BRASS_CRT,
                PlacementDepth.BACK,
                theme,
                TINT_CYAN,
                22,
                false,
                title,
                pages
        );
    }

    // ---- Grid Validation & Mutation ----

    public static boolean canPlaceWidget(BentoPage page, int x, int y, int w, int h, int ignoreWidgetId) {
        if (page == null) return false;
        if (x < 0 || y < 0 || w < 1 || h < 1 || x + w > GRID_SIZE || y + h > GRID_SIZE) {
            return false;
        }
        if (ignoreWidgetId <= 0 && page.widgets().size() >= MAX_WIDGETS_PER_PAGE) {
            return false;
        }
        for (BentoWidget existing : page.widgets()) {
            if (existing.id() == ignoreWidgetId) {
                continue;
            }
            if (existing.overlaps(x, y, w, h)) {
                return false;
            }
        }
        return true;
    }

    public static int nextWidgetId(BentoPage page) {
        int max = 0;
        if (page != null) {
            for (BentoWidget w : page.widgets()) {
                if (w.id() > max) {
                    max = w.id();
                }
            }
        }
        return max + 1;
    }

    public static BentoPage upsertWidget(BentoPage page, BentoWidget candidate) {
        if (page == null || candidate == null) return page;
        boolean replacing = page.findById(candidate.id()) != null;
        if (!canPlaceWidget(page, candidate.x(), candidate.y(), candidate.w(), candidate.h(), replacing ? candidate.id() : -1)) {
            return page;
        }
        List<BentoWidget> next = new ArrayList<>(page.widgets().size() + 1);
        boolean replaced = false;
        for (BentoWidget existing : page.widgets()) {
            if (existing.id() == candidate.id()) {
                next.add(candidate);
                replaced = true;
            } else {
                next.add(existing);
            }
        }
        if (!replaced) {
            next.add(candidate);
        }
        return new BentoPage(page.index(), page.name(), next);
    }

    public static BentoPage removeWidget(BentoPage page, int widgetId) {
        if (page == null) return null;
        List<BentoWidget> next = new ArrayList<>(page.widgets().size());
        for (BentoWidget existing : page.widgets()) {
            if (existing.id() != widgetId) {
                next.add(existing);
            }
        }
        return new BentoPage(page.index(), page.name(), next);
    }

    // ---- Hit Testing & Interaction Math ----

    public static HitResult hitTest(BentoPage page, double u, double v) {
        if (page == null || !Double.isFinite(u) || !Double.isFinite(v)) {
            return null;
        }
        if (u < 0.0 || u > 1.0 || v < 0.0 || v > 1.0) {
            return null;
        }
        double gx = u * GRID_SIZE;
        double gy = v * GRID_SIZE;
        for (BentoWidget w : page.widgets()) {
            if (gx >= w.x() && gx <= w.x() + w.w() && gy >= w.y() && gy <= w.y() + w.h()) {
                double lu = clamp01((gx - w.x()) / w.w());
                double lv = clamp01((gy - w.y()) / w.h());
                return new HitResult(w, lu, lv);
            }
        }
        return null;
    }

    /** Horizontal slider when {@code w >= h}, vertical bottom-to-top slider when {@code h > w}. */
    public static double computeSliderValue(BentoWidget widget, double localU, double localV) {
        double norm = widget.w() >= widget.h() ? clamp01(localU) : clamp01(1.0 - localV);
        return widget.normToValue(norm);
    }

    /** Maps a vertical touch inside a {@code TERMINAL} widget to a 0-based line index. */
    public static int computeTerminalRow(double localV, int totalLines) {
        if (totalLines <= 0) return -1;
        int row = (int) Math.floor(clamp01(localV) * totalLines);
        return clampInt(row, 0, totalLines - 1);
    }

    /** Scroll-aware terminal row hit mapping returning the absolute 0-based wrapped line index. */
    public static int computeTerminalRow(double localV, int scrollOffset, int visibleLines, int totalLines) {
        if (totalLines <= 0) return -1;
        int vis = Math.max(1, visibleLines);
        int safeScroll = clampScrollOffset(scrollOffset, totalLines, vis);
        int rowInView = clampInt((int) Math.floor(clamp01(localV) * vis), 0, vis - 1);
        return clampInt(safeScroll + rowInView, 0, totalLines - 1);
    }

    /**
     * Pure-Java word wrapper preserving blank paragraph breaks, wrapping at whitespace boundaries,
     * and hard-wrapping single tokens longer than {@code maxCols}. Hard-capped at
     * {@link #MAX_WRAPPED_LINES}.
     */
    public static List<String> wrapText(String text, int maxCols) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        int cols = Math.max(4, maxCols);
        String[] paragraphs = text.split("\\r?\\n", -1);
        List<String> out = new ArrayList<>(Math.min(paragraphs.length, MAX_WRAPPED_LINES));

        for (String para : paragraphs) {
            if (out.size() >= MAX_WRAPPED_LINES) {
                break;
            }
            if (para.isEmpty()) {
                out.add("");
                continue;
            }
            StringBuilder line = new StringBuilder(Math.min(cols, para.length()));
            int i = 0;
            int len = para.length();
            while (i < len && out.size() < MAX_WRAPPED_LINES) {
                // Skip leading whitespace at the start of a wrapped line; keep single gap between words
                while (i < len && (para.charAt(i) == ' ' || para.charAt(i) == '\t')) {
                    i++;
                }
                if (i >= len) {
                    break;
                }
                int wordStart = i;
                while (i < len && para.charAt(i) != ' ' && para.charAt(i) != '\t') {
                    i++;
                }
                int wordLen = i - wordStart;

                if (line.length() > 0 && line.length() + 1 + wordLen > cols) {
                    out.add(line.toString());
                    line.setLength(0);
                    if (out.size() >= MAX_WRAPPED_LINES) {
                        break;
                    }
                }

                int pos = wordStart;
                while (pos < i && out.size() < MAX_WRAPPED_LINES) {
                    int remaining = i - pos;
                    if (line.length() == 0) {
                        if (remaining <= cols) {
                            line.append(para, pos, i);
                            pos = i;
                        } else {
                            // Hard-wrap single overlong token into cols-char chunks
                            out.add(para.substring(pos, pos + cols));
                            pos += cols;
                        }
                    } else {
                        if (line.length() + 1 + remaining <= cols) {
                            line.append(' ').append(para, pos, i);
                            pos = i;
                        } else {
                            out.add(line.toString());
                            line.setLength(0);
                        }
                    }
                }
            }
            if (line.length() > 0 && out.size() < MAX_WRAPPED_LINES) {
                out.add(line.toString());
            } else if (para.trim().isEmpty() && out.size() < MAX_WRAPPED_LINES) {
                out.add("");
            }
        }
        return List.copyOf(out);
    }

    /** Estimates character columns fitting in a widget width on a 1×1 120×120 virtual canvas. */
    public static int estimateCharsPerLine(int widgetGridWidth, double fontScale) {
        return estimateCharsPerLine(widgetGridWidth, fontScale, 1, 1, ScreenSpanLayout.ScaleMode.STRETCH);
    }

    /** Estimates character columns fitting in a widget width on a spanned virtual canvas. */
    public static int estimateCharsPerLine(
            int widgetGridWidth,
            double fontScale,
            int spanW,
            int spanH,
            ScreenSpanLayout.ScaleMode scaleMode
    ) {
        ScreenSpanLayout.VirtualCanvasRect rect =
                ScreenSpanLayout.computeVirtualCanvasRect(spanW, spanH, 0, 0, scaleMode);
        double cellW = rect.activeW() / GRID_SIZE;
        double innerW = Math.max(12.0, widgetGridWidth * cellW - 12.0);
        return clampInt((int) Math.floor(innerW / Math.max(2.5, 5.4 * fontScale)), 6, 96);
    }

    /** Estimates visible wrapped line count for a widget height on a 1×1 120×120 virtual canvas. */
    public static int estimateVisibleLines(int widgetGridHeight, boolean hasHeader, double lineStepVirtualPx) {
        return estimateVisibleLines(widgetGridHeight, hasHeader, lineStepVirtualPx, 1, 1, ScreenSpanLayout.ScaleMode.STRETCH);
    }

    /** Estimates visible wrapped line count for a widget height on a spanned virtual canvas. */
    public static int estimateVisibleLines(
            int widgetGridHeight,
            boolean hasHeader,
            double lineStepVirtualPx,
            int spanW,
            int spanH,
            ScreenSpanLayout.ScaleMode scaleMode
    ) {
        ScreenSpanLayout.VirtualCanvasRect rect =
                ScreenSpanLayout.computeVirtualCanvasRect(spanW, spanH, 0, 0, scaleMode);
        double cellH = rect.activeH() / GRID_SIZE;
        double innerH = Math.max(6.0, widgetGridHeight * cellH - (hasHeader ? 12.0 : 4.0));
        return clampInt((int) Math.floor(innerH / Math.max(4.0, lineStepVirtualPx)), 1, MAX_WRAPPED_LINES);
    }

    public static int clampScrollOffset(int offset, int totalLines, int visibleLines) {
        int max = Math.max(0, totalLines - Math.max(1, visibleLines));
        return clampInt(offset, 0, max);
    }

    /** Click top half of a {@code TEXT_BOX} to scroll up (-1), bottom half to scroll down (+1). */
    public static int classifyTextBoxScrollDelta(double localU, double localV) {
        if (!Double.isFinite(localV)) return 0;
        if (localV < 0.45) return -1;
        if (localV > 0.55) return 1;
        return 0;
    }

    /** Only triggers scrolling in the right-hand scrollbar gutter ({@code u >= 0.84}) of a {@code TERMINAL}. */
    public static int classifyTerminalScrollDelta(double localU, double localV) {
        if (!Double.isFinite(localU) || !Double.isFinite(localV) || localU < 0.84) {
            return 0;
        }
        if (localV < 0.45) return -1;
        if (localV > 0.55) return 1;
        return 0;
    }

    /**
     * Resolves the active page given a local tab change and/or wired {@code Page} input.
     *
     * <p>When {@code lockPageToWire} is {@code true} and the wire is connected, the wired page
     * always wins. Otherwise, the wired page overrides only when its integer value changes.
     */
    public static int resolveActivePage(
            int currentPage,
            boolean pageWireConnected,
            double wiredPageValue,
            int lastWiredPage,
            boolean lockPageToWire
    ) {
        int safeCurrent = clampInt(currentPage, 0, MAX_PAGES - 1);
        if (!pageWireConnected || !Double.isFinite(wiredPageValue)) {
            return safeCurrent;
        }
        int wirePage = clampInt((int) Math.floor(wiredPageValue + 0.5), 0, MAX_PAGES - 1);
        if (lockPageToWire) {
            return wirePage;
        }
        if (wirePage != lastWiredPage) {
            return wirePage;
        }
        return safeCurrent;
    }

    // ---- 3 Labeled Edge/Rear Port Banks ("Computer Tower I/O") ----

    public static PortBank classifyPortBank(double u, double v) {
        if (!Double.isFinite(u) || !Double.isFinite(v)) {
            return PortBank.ALL;
        }
        // Bottom center strip (x_tex 4..11, y_tex 13..14 -> u in [0.20..0.80], v >= 0.80)
        if (v >= 0.80 && u > 0.20 && u < 0.80) return PortBank.BUS;
        if (u <= 0.20) return PortBank.DISPLAY;
        if (u >= 0.80) return PortBank.CONTROLS;
        return PortBank.ALL;
    }

    public static boolean portBelongsToBank(String portId, PortBank bank) {
        if (bank == null || bank == PortBank.ALL || portId == null) {
            return true;
        }
        return switch (bank) {
            case DISPLAY -> portId.startsWith("In_") || portId.equals("Page") || portId.equals("RowWindow")
                    || portId.equals("ScreenFeed") || portId.equals("CameraRef") || portId.equals("Color");
            case CONTROLS -> portId.startsWith("Out_") || portId.equals("TouchX")
                    || portId.equals("TouchY") || portId.equals("Touched") || portId.equals("ActivePage")
                    || portId.equals("SelectedRow") || portId.equals("SelectedCol") || portId.equals("SelectedValue");
            case BUS -> portId.equals("ScreenFeed") || portId.equals("TouchEvent")
                    || portId.equals("Page") || portId.equals("RowWindow") || portId.equals("ActivePage")
                    || portId.equals("CameraRef") || portId.equals("SelectedValue");
            case ALL -> true;
        };
    }

    /** Primary physical rear/edge connector bank for clean Smart-Mode cable grouping. */
    public static PortBank primaryBankForPort(String portId) {
        if (portId == null || portId.isEmpty()) {
            return PortBank.ALL;
        }
        if (portId.equals("ScreenFeed") || portId.equals("TouchEvent")
                || portId.equals("Page") || portId.equals("RowWindow")
                || portId.equals("ActivePage") || portId.equals("CameraRef")) {
            return PortBank.BUS;
        }
        if (portId.startsWith("Out_") || portId.equals("TouchX")
                || portId.equals("TouchY") || portId.equals("Touched")
                || portId.equals("SelectedRow") || portId.equals("SelectedCol") || portId.equals("SelectedValue")) {
            return PortBank.CONTROLS;
        }
        if (portId.startsWith("In_") || portId.equals("Color")) {
            return PortBank.DISPLAY;
        }
        return PortBank.ALL;
    }

    /**
     * Inverse of {@link #projectHitToFaceUv}: maps full-face {@code [0..1]^2} {@code (faceU, faceV)}
     * and signed outward-normal offset {@code normalZFromCenter} (in {@code [-0.5..+0.5]}) back into
     * block-local {@code [0..1]^3} coordinates across all 12 {@code (FACE, FACING)} orientations.
     */
    public static com.exotria.createbrasswire.core.value.Vec3d unprojectFaceUvToLocal(
            MountFace face,
            MountFacing facing,
            double faceU,
            double faceV,
            double normalZFromCenter
    ) {
        if (face == null || facing == null) {
            return new com.exotria.createbrasswire.core.value.Vec3d(0.5, 0.5, 0.5);
        }
        double screenX = clamp01(faceU) - 0.5;
        double screenY = 0.5 - clamp01(faceV);
        double nz = Math.max(-0.5, Math.min(0.5, normalZFromCenter));

        double dx;
        double dy;
        double dz;

        switch (face) {
            case FLOOR -> {
                double yRot = switch (facing) {
                    case SOUTH -> Math.PI;
                    case WEST -> Math.PI * 0.5;
                    case EAST -> -Math.PI * 0.5;
                    default -> 0.0;
                };
                double c = Math.cos(yRot);
                double s = Math.sin(yRot);
                dx = screenX * c - screenY * s;
                dy = nz;
                dz = -screenX * s - screenY * c;
            }
            case CEILING -> {
                double yRot = switch (facing) {
                    case SOUTH -> 0.0;
                    case WEST -> -Math.PI * 0.5;
                    case EAST -> Math.PI * 0.5;
                    default -> Math.PI;
                };
                double c = Math.cos(yRot);
                double s = Math.sin(yRot);
                dx = screenX * c + screenY * s;
                dy = -nz;
                dz = -screenX * s + screenY * c;
            }
            case WALL -> {
                double yRot = switch (facing) {
                    case NORTH -> Math.PI;
                    case WEST -> -Math.PI * 0.5;
                    case EAST -> Math.PI * 0.5;
                    default -> 0.0; // SOUTH
                };
                double c = Math.cos(yRot);
                double s = Math.sin(yRot);
                dx = screenX * c + nz * s;
                dy = screenY;
                dz = -screenX * s + nz * c;
            }
            default -> {
                return new com.exotria.createbrasswire.core.value.Vec3d(0.5, 0.5, 0.5);
            }
        }
        return new com.exotria.createbrasswire.core.value.Vec3d(
                clamp01(0.5 + dx),
                clamp01(0.5 + dy),
                clamp01(0.5 + dz)
        );
    }

    /**
     * Computes a block-local {@code [0..1]^3} wire terminal anchor on the physical rear/edge
     * connector strip for {@code bank} ({@code Display} = cyan strip, {@code Controls} = amber strip,
     * {@code Bus} = emerald bottom strip), selecting the unoccupied pin closest to
     * {@code targetRelToBlock} so cables fan neatly without crowding.
     */
    public static com.exotria.createbrasswire.core.value.Vec3d computePortBankAnchor(
            MountFace face,
            MountFacing facing,
            PlacementDepth depth,
            PortBank bank,
            com.exotria.createbrasswire.core.value.Vec3d targetRelToBlock,
            List<com.exotria.createbrasswire.core.value.Vec3d> existingAnchors
    ) {
        PlacementDepth safeDepth = depth == null ? PlacementDepth.BACK : depth;
        // Place terminal pin 0.35px from the rear face of the 2px slab (inside the block)
        double backPx = (safeDepth == PlacementDepth.FRONT ? 13.8 : safeDepth.minPx()) + 0.35;
        double nz = (backPx / 16.0) - 0.5;

        double[] candidateUs;
        double[] candidateVs;
        if (bank == PortBank.DISPLAY) {
            candidateUs = new double[]{1.5 / 16.0, 2.35 / 16.0};
            candidateVs = new double[]{
                    3.5 / 16.0, 4.75 / 16.0, 6.0 / 16.0, 7.25 / 16.0, 8.5 / 16.0, 9.75 / 16.0, 11.0 / 16.0
            };
        } else if (bank == PortBank.CONTROLS) {
            candidateUs = new double[]{14.5 / 16.0, 13.65 / 16.0};
            candidateVs = new double[]{
                    3.5 / 16.0, 4.75 / 16.0, 6.0 / 16.0, 7.25 / 16.0, 8.5 / 16.0, 9.75 / 16.0, 11.0 / 16.0
            };
        } else {
            candidateUs = new double[]{
                    4.5 / 16.0, 5.75 / 16.0, 7.0 / 16.0, 8.25 / 16.0, 9.5 / 16.0, 10.75 / 16.0, 11.5 / 16.0
            };
            candidateVs = new double[]{13.75 / 16.0, 13.0 / 16.0};
        }

        double tx = targetRelToBlock != null ? targetRelToBlock.x() : 0.5;
        double ty = targetRelToBlock != null ? targetRelToBlock.y() : 0.5;
        double tz = targetRelToBlock != null ? targetRelToBlock.z() : 0.5;
        double minPinSepSq = (0.75 / 16.0) * (0.75 / 16.0);

        com.exotria.createbrasswire.core.value.Vec3d bestFree = null;
        double bestFreeDistSq = Double.POSITIVE_INFINITY;
        com.exotria.createbrasswire.core.value.Vec3d fallback = null;

        boolean outerU = (bank == PortBank.DISPLAY || bank == PortBank.CONTROLS);
        int outerLen = outerU ? candidateUs.length : candidateVs.length;
        int innerLen = outerU ? candidateVs.length : candidateUs.length;

        for (int o = 0; o < outerLen; o++) {
            for (int i = 0; i < innerLen; i++) {
                double cu = outerU ? candidateUs[o] : candidateUs[i];
                double cv = outerU ? candidateVs[i] : candidateVs[o];
                com.exotria.createbrasswire.core.value.Vec3d pt = unprojectFaceUvToLocal(face, facing, cu, cv, nz);
                if (fallback == null) {
                    fallback = pt;
                }
                boolean occupied = false;
                if (existingAnchors != null) {
                    for (com.exotria.createbrasswire.core.value.Vec3d ex : existingAnchors) {
                        if (ex != null) {
                            double ddx = pt.x() - ex.x();
                            double ddy = pt.y() - ex.y();
                            double ddz = pt.z() - ex.z();
                            if (ddx * ddx + ddy * ddy + ddz * ddz < minPinSepSq) {
                                occupied = true;
                                break;
                            }
                        }
                    }
                }
                if (!occupied) {
                    double ddx = pt.x() - tx;
                    double ddy = pt.y() - ty;
                    double ddz = pt.z() - tz;
                    double distSq = ddx * ddx + ddy * ddy + ddz * ddz;
                    if (distSq < bestFreeDistSq) {
                        bestFreeDistSq = distSq;
                        bestFree = pt;
                    }
                }
            }
            // Prefer filling the primary outer pin rail before spilling onto the inner rail
            if (bestFree != null) {
                return bestFree;
            }
        }
        return bestFree != null ? bestFree : fallback;
    }

    public static String formatTouchEvent(int page, BentoWidget widget, double value, double localU, double localV) {
        if (widget == null) return "";
        return String.format(
                Locale.ROOT,
                "p=%d;id=%d;k=%s;ch=%d;v=%.3f;u=%.3f;lv=%.3f",
                clampInt(page, 0, MAX_PAGES - 1),
                widget.id(),
                widget.kind().serializedName(),
                widget.channel(),
                Double.isFinite(value) ? value : 0.0,
                clamp01(localU),
                clamp01(localV)
        );
    }

    /**
     * Projects a block-local hit position {@code [0..1]^3} into the {@code [0..1]^2} UV coordinates
     * of the screen's {@code 14/16} inner display canvas, matching
     * {@code WireScreenRenderer#alignToScreenFace} across all 12 {@code (FACE, FACING)} orientations.
     *
     * @return {@code {u, v}} clamped to {@code [0..1]} inside the active face, or {@code null} if outside.
     */
    public static double[] projectHitToUv(
            MountFace face,
            MountFacing facing,
            double localX,
            double localY,
            double localZ
    ) {
        if (face == null || facing == null) return null;
        double dx = localX - 0.5;
        double dy = localY - 0.5;
        double dz = localZ - 0.5;

        double screenX;
        double screenY;

        switch (face) {
            case FLOOR -> {
                double yRot = switch (facing) {
                    case SOUTH -> Math.PI;
                    case WEST -> Math.PI * 0.5;
                    case EAST -> -Math.PI * 0.5;
                    default -> 0.0;
                };
                double c = Math.cos(yRot);
                double s = Math.sin(yRot);
                // Match Ry(yRot) * Rx(-90): local X' = (c, 0, -s), local Y' = (-s, 0, -c)
                screenX = dx * c - dz * s;
                screenY = -dx * s - dz * c;
            }
            case CEILING -> {
                double yRot = switch (facing) {
                    case SOUTH -> 0.0;
                    case WEST -> -Math.PI * 0.5;
                    case EAST -> Math.PI * 0.5;
                    default -> Math.PI;
                };
                double c = Math.cos(yRot);
                double s = Math.sin(yRot);
                // Match Ry(yRot) * Rx(+90): local X' = (c, 0, -s), local Y' = (s, 0, c)
                screenX = dx * c - dz * s;
                screenY = dx * s + dz * c;
            }
            case WALL -> {
                double yRot = switch (facing) {
                    case NORTH -> Math.PI;
                    case WEST -> -Math.PI * 0.5;
                    case EAST -> Math.PI * 0.5;
                    default -> 0.0; // SOUTH
                };
                double c = Math.cos(yRot);
                double s = Math.sin(yRot);
                // Match Ry(yRot): local X' = (c, 0, -s), local Y' = (0, 1, 0)
                screenX = dx * c - dz * s;
                screenY = dy;
            }
            default -> {
                return null;
            }
        }

        double u = (screenX / INNER_SPAN) + 0.5;
        double v = (-screenY / INNER_SPAN) + 0.5;
        return new double[]{u, v};
    }

    /** Clamps raw projected UV to {@code [0..1]} if within the full block face, else {@code null}. */
    public static double[] projectHitToFaceUv(
            MountFace face,
            MountFacing facing,
            double localX,
            double localY,
            double localZ
    ) {
        double[] uv = projectHitToUv(face, facing, localX, localY, localZ);
        if (uv == null) return null;
        return new double[]{
                clamp01(((uv[0] - 0.5) * INNER_SPAN) + 0.5),
                clamp01(((uv[1] - 0.5) * INNER_SPAN) + 0.5)
        };
    }

    public static String sanitize(String raw, int maxLen) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLen));
        for (int i = 0; i < raw.length() && sb.length() < maxLen; i++) {
            char c = raw.charAt(i);
            if (c >= 32 && c != 127) {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static double clamp01(double value) {
        if (!Double.isFinite(value)) return 0.0;
        return Math.max(0.0, Math.min(1.0, value));
    }
}

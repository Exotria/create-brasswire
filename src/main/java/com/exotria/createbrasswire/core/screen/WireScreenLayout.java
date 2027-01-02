package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java formatting, sanitization, progressive 16-channel port generation, Auto-Bind &
 * Auto-Layout resolution, threshold coloring, quantization, and delta-change snapshot engine
 * for low-lag {@code WireScreen} panels.
 *
 * <p>Pre-computes immutable display snapshots strictly on graph updates or staggered Auto-Bind
 * polls so client {@code BlockEntityRenderer}s perform zero string formatting or object allocation
 * per frame.
 */
public final class WireScreenLayout {

    public static final int MAX_INPUT_CHANNELS = 16;
    public static final int MAX_LABEL_LEN = 20;
    public static final int MAX_CHAN_LABEL_LEN = 12;
    public static final int MAX_LINE_LEN = 32;
    public static final int MAX_FORMAT_LEN = 16;

    private static final int UNLOADED_SLATE_RGB = 0x64748B;

    private static final List<String> DEFAULT_CHANNEL_LABELS = List.of(
            "A", "B", "C", "D",
            "", "", "", "",
            "", "", "", "",
            "", "", "", ""
    );

    private WireScreenLayout() {}

    public enum DisplayScaleMode {
        SCALE_UP("scale", "Scale Up"),
        NATIVE_DENSITY("native", "Native Density"),
        FIT_SQUARE("fit", "Fit Square");

        private final String serializedName;
        private final String displayName;

        DisplayScaleMode(String serializedName, String displayName) {
            this.serializedName = serializedName;
            this.displayName = displayName;
        }

        public String serializedName() { return serializedName; }
        public String displayName() { return displayName; }

        public DisplayScaleMode next() {
            DisplayScaleMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static DisplayScaleMode byName(String name) {
            if (name != null) {
                for (DisplayScaleMode m : values()) {
                    if (m.serializedName.equalsIgnoreCase(name) || m.name().equalsIgnoreCase(name)) {
                        return m;
                    }
                }
            }
            return SCALE_UP;
        }
    }

    public enum ScreenMode {
        AUTO("auto", "Auto Layout"),
        SINGLE_VALUE("single", "Single Value"),
        DUAL_VALUE("dual", "Dual Channel"),
        QUAD_TELEMETRY("quad", "Quad Telemetry"),
        MULTI_GRID("grid", "Multi-Channel (16)"),
        ANALOG_BAR("bar", "Analog Gauge"),
        OSCILLOSCOPE("scope", "Oscilloscope"),
        MANIFEST_BOARD("manifest", "Manifest Board"),
        ANNUNCIATOR_GRID("annunciator", "Annunciator Grid"),
        EVENT_LOG("log", "Event Log / Black-Box"),
        BARGRAPH_BANK("bars", "Bargraph / Tank Bank"),
        PRIMARY_FLIGHT("pfd", "Primary Flight Display"),
        TACTICAL_RADAR("radar", "Tactical Radar & Vector"),
        PIXEL_MATRIX("matrix", "8×8 Pixel Matrix"),
        BOOK_MANUAL("book", "Manual / Book Page");

        private final String serializedName;
        private final String displayName;

        ScreenMode(String serializedName, String displayName) {
            this.serializedName = serializedName;
            this.displayName = displayName;
        }

        public String serializedName() { return serializedName; }
        public String displayName() { return displayName; }

        public ScreenMode next() {
            ScreenMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        /**
         * Resolves a serialized mode name, keeping missing/blank legacy values mapped to
         * {@link #SINGLE_VALUE} so pre-v2 saves keep their original appearance.
         */
        public static ScreenMode byName(String name) {
            if (name == null || name.isBlank()) return SINGLE_VALUE;
            for (ScreenMode m : values()) {
                if (m.serializedName.equalsIgnoreCase(name)) return m;
            }
            return SINGLE_VALUE;
        }
    }

    public enum PhosphorTheme {
        AMBER("amber", "Brass Amber", 0xFBBF24, 0x92400E),
        GREEN("green", "Phosphor Green", 0x4ADE80, 0x166534),
        CYAN("cyan", "Avionics Cyan", 0x38BDF8, 0x075985),
        WHITE("white", "Crisp White", 0xF1F5F9, 0x475569),
        RED("red", "Alert Red", 0xF87171, 0x991B1B);

        private final String serializedName;
        private final String displayName;
        private final int primaryRgb;
        private final int dimRgb;

        PhosphorTheme(String serializedName, String displayName, int primaryRgb, int dimRgb) {
            this.serializedName = serializedName;
            this.displayName = displayName;
            this.primaryRgb = primaryRgb;
            this.dimRgb = dimRgb;
        }

        public String serializedName() { return serializedName; }
        public String displayName() { return displayName; }
        public int primaryRgb() { return primaryRgb; }
        public int dimRgb() { return dimRgb; }

        public PhosphorTheme next() {
            PhosphorTheme[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static PhosphorTheme byName(String name) {
            if (name == null) return WHITE;
            for (PhosphorTheme t : values()) {
                if (t.serializedName.equalsIgnoreCase(name)) return t;
            }
            return WHITE;
        }
    }

    /**
     * Immutable configuration bundle for upgraded {@code WireScreen} panels (schema v2).
     */
    public record ScreenConfig(
            ScreenMode mode,
            PhosphorTheme theme,
            String title,
            List<String> channelLabels,
            int decimals,
            double barMin,
            double barMax,
            boolean autoBindMounted,
            List<String> autoBindPortIds,
            boolean autoSpan,
            int maxSpanW,
            int maxSpanH,
            DisplayScaleMode scaleMode,
            String formatPattern,
            double quantizeStep,
            int syncIntervalTicks,
            boolean thresholdEnabled,
            double warnThreshold,
            double critThreshold,
            boolean thresholdInvert,
            int scopeTimebaseTicks,
            boolean scopeAutoRange,
            WireScreenOscilloscope.TriggerMode scopeTriggerMode,
            double scopeTriggerThreshold,
            int scopeArmNonce
    ) {
        public static final ScreenConfig DEFAULT = new ScreenConfig(
                ScreenMode.AUTO,
                PhosphorTheme.WHITE,
                "",
                DEFAULT_CHANNEL_LABELS,
                2,
                0.0,
                100.0,
                true,
                List.of(),
                true,
                ScreenSpanLayout.MAX_SPAN_WIDTH,
                ScreenSpanLayout.MAX_SPAN_HEIGHT,
                DisplayScaleMode.SCALE_UP,
                "",
                0.0,
                0,
                false,
                75.0,
                90.0,
                false,
                WireScreenOscilloscope.DEFAULT_TIMEBASE_TICKS,
                true,
                WireScreenOscilloscope.TriggerMode.FREE_RUN,
                0.5,
                0
        );

        public ScreenConfig(
                ScreenMode mode,
                PhosphorTheme theme,
                String title,
                List<String> channelLabels,
                int decimals,
                double barMin,
                double barMax,
                boolean autoBindMounted,
                List<String> autoBindPortIds,
                boolean autoSpan,
                int maxSpanW,
                int maxSpanH,
                DisplayScaleMode scaleMode,
                String formatPattern,
                double quantizeStep,
                int syncIntervalTicks,
                boolean thresholdEnabled,
                double warnThreshold,
                double critThreshold,
                boolean thresholdInvert
        ) {
            this(mode, theme, title, channelLabels, decimals, barMin, barMax,
                    autoBindMounted, autoBindPortIds, autoSpan, maxSpanW, maxSpanH,
                    scaleMode, formatPattern, quantizeStep, syncIntervalTicks,
                    thresholdEnabled, warnThreshold, critThreshold, thresholdInvert,
                    WireScreenOscilloscope.DEFAULT_TIMEBASE_TICKS, true,
                    WireScreenOscilloscope.TriggerMode.FREE_RUN, 0.5, 0);
        }

        public ScreenConfig(
                ScreenMode mode,
                PhosphorTheme theme,
                String title,
                List<String> channelLabels,
                int decimals,
                double barMin,
                double barMax,
                boolean autoBindMounted,
                List<String> autoBindPortIds,
                boolean autoSpan,
                int maxSpanW,
                int maxSpanH,
                DisplayScaleMode scaleMode,
                String formatPattern,
                double quantizeStep,
                int syncIntervalTicks,
                boolean thresholdEnabled,
                double warnThreshold,
                double critThreshold,
                boolean thresholdInvert,
                int scopeTimebaseTicks,
                boolean scopeAutoRange
        ) {
            this(mode, theme, title, channelLabels, decimals, barMin, barMax,
                    autoBindMounted, autoBindPortIds, autoSpan, maxSpanW, maxSpanH,
                    scaleMode, formatPattern, quantizeStep, syncIntervalTicks,
                    thresholdEnabled, warnThreshold, critThreshold, thresholdInvert,
                    scopeTimebaseTicks, scopeAutoRange,
                    WireScreenOscilloscope.TriggerMode.FREE_RUN, 0.5, 0);
        }

        public ScreenConfig {
            mode = mode == null ? ScreenMode.SINGLE_VALUE : mode;
            theme = theme == null ? PhosphorTheme.WHITE : theme;
            title = sanitize(title, MAX_LABEL_LEN);
            channelLabels = normalizeChannelLabels(channelLabels);
            decimals = Math.max(0, Math.min(4, decimals));
            barMin = Double.isFinite(barMin) ? barMin : 0.0;
            barMax = Double.isFinite(barMax) ? barMax : 100.0;
            autoBindPortIds = normalizePortIdList(autoBindPortIds);
            maxSpanW = BentoCanvasLayout.clampInt(maxSpanW, 1, ScreenSpanLayout.MAX_SPAN_WIDTH);
            maxSpanH = BentoCanvasLayout.clampInt(maxSpanH, 1, ScreenSpanLayout.MAX_SPAN_HEIGHT);
            scaleMode = scaleMode == null ? DisplayScaleMode.SCALE_UP : scaleMode;
            formatPattern = sanitize(formatPattern, MAX_FORMAT_LEN);
            quantizeStep = (Double.isFinite(quantizeStep) && quantizeStep > 0.0) ? quantizeStep : 0.0;
            syncIntervalTicks = Math.max(0, Math.min(40, syncIntervalTicks));
            warnThreshold = Double.isFinite(warnThreshold) ? warnThreshold : 75.0;
            critThreshold = Double.isFinite(critThreshold) ? critThreshold : 90.0;
            scopeTimebaseTicks = scopeTimebaseTicks <= 0
                    ? WireScreenOscilloscope.DEFAULT_TIMEBASE_TICKS
                    : Math.max(1, Math.min(40, scopeTimebaseTicks));
            scopeTriggerMode = scopeTriggerMode == null
                    ? WireScreenOscilloscope.TriggerMode.FREE_RUN
                    : scopeTriggerMode;
            scopeTriggerThreshold = Double.isFinite(scopeTriggerThreshold) ? scopeTriggerThreshold : 0.5;
            scopeArmNonce = Math.max(0, scopeArmNonce);
        }

        public String channelLabel(int ch1Based) {
            if (ch1Based < 1 || ch1Based > MAX_INPUT_CHANNELS) {
                return "";
            }
            return channelLabels.get(ch1Based - 1);
        }

        public boolean hasNonDefaultAdvancedSettings() {
            return !autoSpan
                    || maxSpanW != ScreenSpanLayout.MAX_SPAN_WIDTH
                    || maxSpanH != ScreenSpanLayout.MAX_SPAN_HEIGHT
                    || scaleMode != DisplayScaleMode.SCALE_UP
                    || !formatPattern.isEmpty()
                    || quantizeStep > 0.0
                    || syncIntervalTicks > 0
                    || thresholdEnabled
                    || !autoBindPortIds.isEmpty()
                    || scopeTimebaseTicks != WireScreenOscilloscope.DEFAULT_TIMEBASE_TICKS
                    || !scopeAutoRange
                    || scopeTriggerMode != WireScreenOscilloscope.TriggerMode.FREE_RUN;
        }
    }

    /**
     * Immutable pre-rendered text, gauge, oscilloscope, manifest, annunciator &amp; icon snapshot
     * cached on the screen and synced only on change.
     */
    public record ScreenSnapshot(
            String header,
            String line1,
            String line2,
            String line3,
            String line4,
            double barFraction,
            int accentRgb,
            ScreenMode resolvedMode,
            boolean autoBound,
            boolean staleUnloaded,
            List<String> gridLines,
            WireScreenOscilloscope.ScopeSample scopeSample,
            WireScreenManifestBoard.ManifestBoardSnapshot manifestBoard,
            String primaryIconToken,
            WireScreenAnnunciator.AnnunciatorSnapshot annunciator
    ) {
        public static final ScreenSnapshot EMPTY =
                new ScreenSnapshot("", "0", "", "", "", 0.0, PhosphorTheme.WHITE.primaryRgb());

        public ScreenSnapshot {
            header = header == null ? "" : header;
            line1 = line1 == null ? "" : line1;
            line2 = line2 == null ? "" : line2;
            line3 = line3 == null ? "" : line3;
            line4 = line4 == null ? "" : line4;
            accentRgb &= 0xFFFFFF;
            resolvedMode = resolvedMode == null ? ScreenMode.SINGLE_VALUE : resolvedMode;
            gridLines = (gridLines == null || gridLines.isEmpty()) ? List.of() : List.copyOf(gridLines);
            scopeSample = scopeSample == null ? WireScreenOscilloscope.ScopeSample.EMPTY : scopeSample;
            manifestBoard = manifestBoard == null ? WireScreenManifestBoard.ManifestBoardSnapshot.EMPTY : manifestBoard;
            primaryIconToken = primaryIconToken == null ? "" : primaryIconToken;
            annunciator = annunciator == null ? WireScreenAnnunciator.AnnunciatorSnapshot.EMPTY : annunciator;
        }

        public ScreenSnapshot(
                String header,
                String line1,
                String line2,
                String line3,
                String line4,
                double barFraction,
                int accentRgb
        ) {
            this(header, line1, line2, line3, line4, barFraction, accentRgb,
                    ScreenMode.SINGLE_VALUE, false, false, List.of(),
                    WireScreenOscilloscope.ScopeSample.EMPTY,
                    WireScreenManifestBoard.ManifestBoardSnapshot.EMPTY, "",
                    WireScreenAnnunciator.AnnunciatorSnapshot.EMPTY);
        }

        public ScreenSnapshot(
                String header,
                String line1,
                String line2,
                String line3,
                String line4,
                double barFraction,
                int accentRgb,
                ScreenMode resolvedMode,
                boolean autoBound,
                boolean staleUnloaded,
                List<String> gridLines
        ) {
            this(header, line1, line2, line3, line4, barFraction, accentRgb,
                    resolvedMode, autoBound, staleUnloaded, gridLines,
                    WireScreenOscilloscope.ScopeSample.EMPTY,
                    WireScreenManifestBoard.ManifestBoardSnapshot.EMPTY, "",
                    WireScreenAnnunciator.AnnunciatorSnapshot.EMPTY);
        }

        public ScreenSnapshot(
                String header,
                String line1,
                String line2,
                String line3,
                String line4,
                double barFraction,
                int accentRgb,
                ScreenMode resolvedMode,
                boolean autoBound,
                boolean staleUnloaded,
                List<String> gridLines,
                WireScreenOscilloscope.ScopeSample scopeSample,
                WireScreenManifestBoard.ManifestBoardSnapshot manifestBoard,
                String primaryIconToken
        ) {
            this(header, line1, line2, line3, line4, barFraction, accentRgb,
                    resolvedMode, autoBound, staleUnloaded, gridLines,
                    scopeSample, manifestBoard, primaryIconToken,
                    WireScreenAnnunciator.AnnunciatorSnapshot.EMPTY);
        }

        public boolean visuallyEquals(ScreenSnapshot other) {
            if (other == null) return false;
            return Objects.equals(header, other.header)
                    && Objects.equals(line1, other.line1)
                    && Objects.equals(line2, other.line2)
                    && Objects.equals(line3, other.line3)
                    && Objects.equals(line4, other.line4)
                    && accentRgb == other.accentRgb
                    && resolvedMode == other.resolvedMode
                    && autoBound == other.autoBound
                    && staleUnloaded == other.staleUnloaded
                    && Objects.equals(gridLines, other.gridLines)
                    && Math.abs(barFraction - other.barFraction) < 0.005
                    && scopeSample.visuallyEquals(other.scopeSample)
                    && manifestBoard.visuallyEquals(other.manifestBoard)
                    && Objects.equals(primaryIconToken, other.primaryIconToken)
                    && annunciator.visuallyEquals(other.annunciator);
        }
    }

    // ---- Port ID helpers & progressive 16-input revelation ----

    public static String inputPortId(int ch1Based) {
        return "In_" + ch1Based;
    }

    public static String migrateLegacyPortId(String portId) {
        if (portId == null) {
            return null;
        }
        return switch (portId) {
            case "ValA" -> "In_1";
            case "ValB" -> "In_2";
            case "ValC" -> "In_3";
            case "ValD" -> "In_4";
            default -> portId;
        };
    }

    public static int parseInputChannelIndex(String portId) {
        if (portId == null || portId.isEmpty()) {
            return -1;
        }
        String mapped = migrateLegacyPortId(portId);
        if (mapped.startsWith("In_")) {
            try {
                int idx = Integer.parseInt(mapped.substring(3));
                return (idx >= 1 && idx <= MAX_INPUT_CHANNELS) ? idx : -1;
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }
        return -1;
    }

    public static String defaultChannelKey(int ch1Based) {
        return switch (ch1Based) {
            case 1 -> "A";
            case 2 -> "B";
            case 3 -> "C";
            case 4 -> "D";
            default -> Integer.toString(ch1Based);
        };
    }

    public static boolean isDefaultChannelLabel(int ch1Based, String lbl) {
        return lbl == null || lbl.isEmpty() || lbl.equals(defaultChannelKey(ch1Based));
    }

    public static List<PortSpec> buildPorts(ScreenConfig cfg, Set<String> wiredPortIds, Set<String> constantPortIds) {
        ScreenConfig safeCfg = cfg == null ? ScreenConfig.DEFAULT : cfg;
        Set<String> wired = wiredPortIds == null ? Set.of() : wiredPortIds;
        Set<String> consts = constantPortIds == null ? Set.of() : constantPortIds;

        int highestUsed = 0;
        for (int ch = 1; ch <= MAX_INPUT_CHANNELS; ch++) {
            String pid = inputPortId(ch);
            boolean used = wired.contains(pid) || consts.contains(pid);
            if (!used && ch > 4 && !safeCfg.channelLabel(ch).isEmpty()) {
                used = true;
            }
            if (used) {
                highestUsed = ch;
            }
        }

        int baseMin = (safeCfg.mode() == ScreenMode.MULTI_GRID || safeCfg.mode() == ScreenMode.ANNUNCIATOR_GRID) ? 8 : 4;
        int revealed = Math.min(MAX_INPUT_CHANNELS, Math.max(baseMin, highestUsed + 1));

        List<PortSpec> ports = new ArrayList<>(MAX_INPUT_CHANNELS + 6);
        for (int ch = 1; ch <= MAX_INPUT_CHANNELS; ch++) {
            String pid = inputPortId(ch);
            String label = safeCfg.channelLabel(ch);
            String displayName = (!label.isEmpty() && !isDefaultChannelLabel(ch, label))
                    ? (pid + " [" + label + "]")
                    : pid;
            boolean advanced = ch > revealed;
            ports.add(new PortSpec(pid, displayName, PortDirection.INPUT, PortType.ANY, WireValue.ZERO, advanced));
        }
        ports.add(PortSpec.stringInput("Text"));
        ports.add(PortSpec.numberInput("Color", safeCfg.theme().primaryRgb()));
        boolean showScopePorts = safeCfg.mode() == ScreenMode.OSCILLOSCOPE
                || wired.contains("TargetMin") || consts.contains("TargetMin")
                || wired.contains("TargetMax") || consts.contains("TargetMax")
                || wired.contains("SignalClarity") || consts.contains("SignalClarity");
        if (showScopePorts) {
            ports.add(PortSpec.numberInput("TargetMin", 0.0));
            ports.add(PortSpec.numberInput("TargetMax", 0.0));
            ports.add(PortSpec.numberInput("SignalClarity", 0.0));
        }
        if (safeCfg.mode() == ScreenMode.ANNUNCIATOR_GRID) {
            ports.add(PortSpec.numberOutput("AnyAlarm"));
        }
        return List.copyOf(ports);
    }

    // ---- Auto-Layout resolution ----

    public static ScreenMode resolveAutoMode(int activeChannelCount) {
        if (activeChannelCount <= 1) {
            return ScreenMode.SINGLE_VALUE;
        }
        if (activeChannelCount == 2) {
            return ScreenMode.DUAL_VALUE;
        }
        if (activeChannelCount <= 4) {
            return ScreenMode.QUAD_TELEMETRY;
        }
        return ScreenMode.MULTI_GRID;
    }

    // ---- Snapshot computation ----

    /**
     * Backwards-compatible 4-channel compute overload used by legacy callers and unit tests.
     */
    public static ScreenSnapshot compute(
            ScreenMode mode,
            PhosphorTheme theme,
            String title,
            String labelA,
            String labelB,
            String labelC,
            String labelD,
            int decimals,
            double barMin,
            double barMax,
            WireValue valA,
            WireValue valB,
            WireValue valC,
            WireValue valD,
            WireValue textInput,
            boolean textConnected,
            boolean colorConnected,
            WireValue colorInput
    ) {
        List<String> labels = List.of(
                labelA == null ? "" : labelA,
                labelB == null ? "" : labelB,
                labelC == null ? "" : labelC,
                labelD == null ? "" : labelD
        );
        ScreenConfig cfg = new ScreenConfig(
                mode == null ? ScreenMode.SINGLE_VALUE : mode,
                theme == null ? PhosphorTheme.WHITE : theme,
                title,
                labels,
                decimals,
                barMin,
                barMax,
                false,
                List.of(),
                true,
                ScreenSpanLayout.MAX_SPAN_WIDTH,
                ScreenSpanLayout.MAX_SPAN_HEIGHT,
                DisplayScaleMode.SCALE_UP,
                "",
                0.0,
                0,
                false,
                75.0,
                90.0,
                false
        );
        WireValue[] vals = new WireValue[MAX_INPUT_CHANNELS];
        vals[0] = valA;
        vals[1] = valB;
        vals[2] = valC;
        vals[3] = valD;
        return compute(cfg, vals, null, null, "", false, false, textInput, textConnected, colorConnected, colorInput);
    }

    /**
     * Computes a compact, sanitized {@link ScreenSnapshot} across up to 16 channels, honoring
     * {@code AUTO} layout adaptation, Direct-Mount Auto-Bind labels, custom format patterns,
     * quantization, threshold coloring, and stale {@code UNLOADED} state.
     */
    public static ScreenSnapshot compute(
            ScreenConfig cfg,
            WireValue[] values,
            boolean[] activeMask,
            String[] autoLabels,
            String autoHeader,
            boolean autoBound,
            boolean staleUnloaded,
            WireValue textInput,
            boolean textConnected,
            boolean colorConnected,
            WireValue colorInput
    ) {
        return compute(cfg, values, activeMask, autoLabels, autoHeader, autoBound, staleUnloaded,
                textInput, textConnected, colorConnected, colorInput,
                false, WireValue.ZERO, false, WireValue.ZERO, false, WireValue.ZERO);
    }

    public static ScreenSnapshot compute(
            ScreenConfig cfg,
            WireValue[] values,
            boolean[] activeMask,
            String[] autoLabels,
            String autoHeader,
            boolean autoBound,
            boolean staleUnloaded,
            WireValue textInput,
            boolean textConnected,
            boolean colorConnected,
            WireValue colorInput,
            boolean targetMinConn,
            WireValue targetMinVal,
            boolean targetMaxConn,
            WireValue targetMaxVal,
            boolean clarityConn,
            WireValue clarityVal
    ) {
        ScreenConfig safeCfg = cfg == null ? ScreenConfig.DEFAULT : cfg;
        WireValue safeText = textInput == null ? WireValue.EMPTY_STRING : textInput;
        int dec = safeCfg.decimals();
        double qStep = safeCfg.quantizeStep();
        String fmt = safeCfg.formatPattern();

        int activeCount = 0;
        int highestActive = 0;
        String[] formatted = new String[MAX_INPUT_CHANNELS];
        String[] effLabels = new String[MAX_INPUT_CHANNELS];
        WireValue[] safeVals = new WireValue[MAX_INPUT_CHANNELS];

        for (int i = 0; i < MAX_INPUT_CHANNELS; i++) {
            WireValue v = (values != null && i < values.length && values[i] != null) ? values[i] : WireValue.ZERO;
            safeVals[i] = v;
            formatted[i] = formatValue(v, dec, qStep, fmt);

            String userLbl = safeCfg.channelLabel(i + 1);
            String autoLbl = (autoBound && autoLabels != null && i < autoLabels.length && autoLabels[i] != null)
                    ? autoLabels[i]
                    : "";
            if (!autoLbl.isEmpty() && isDefaultChannelLabel(i + 1, userLbl)) {
                effLabels[i] = sanitize(autoLbl, MAX_CHAN_LABEL_LEN);
            } else {
                effLabels[i] = userLbl;
            }

            boolean active = activeMask != null && i < activeMask.length && activeMask[i];
            if (active) {
                activeCount++;
                highestActive = i + 1;
            }
        }

        ScreenMode resolvedMode;
        if (safeCfg.mode() == ScreenMode.AUTO) {
            if (WireScreenManifestBoard.hasStructuredFeedInput(safeVals, activeMask, safeText, textConnected)) {
                resolvedMode = ScreenMode.MANIFEST_BOARD;
            } else {
                resolvedMode = resolveAutoMode(activeCount);
            }
        } else {
            resolvedMode = safeCfg.mode();
        }

        String header = !safeCfg.title().isEmpty()
                ? sanitize(safeCfg.title(), MAX_LABEL_LEN)
                : (autoBound ? sanitize(autoHeader, MAX_LABEL_LEN) : "");

        double primaryNum = quantize(safeVals[0].asNumber(), qStep);
        int accent = resolveAccentColor(safeCfg, primaryNum, colorConnected, colorInput);
        String fText = textConnected ? sanitize(safeText.asString(), MAX_LINE_LEN) : "";
        double barFrac = computeBarFraction(primaryNum, safeCfg.barMin(), safeCfg.barMax());

        return switch (resolvedMode) {
            case SINGLE_VALUE, AUTO -> {
                String primary = textConnected && !fText.isEmpty() ? fText : formatted[0];
                String sub = sanitize(effLabels[0], MAX_LABEL_LEN);
                String iconTok = extractPrimaryIconToken(safeVals[0], effLabels[0]);
                yield new ScreenSnapshot(header, primary, sub, "", "", barFrac, accent,
                        ScreenMode.SINGLE_VALUE, autoBound, staleUnloaded, List.of(),
                        WireScreenOscilloscope.ScopeSample.EMPTY,
                        WireScreenManifestBoard.ManifestBoardSnapshot.EMPTY,
                        iconTok);
            }
            case DUAL_VALUE -> {
                String l1 = formatLabeled(effLabels[0], defaultChannelKey(1), textConnected && !fText.isEmpty() ? fText : formatted[0]);
                String l2 = formatLabeled(effLabels[1], defaultChannelKey(2), formatted[1]);
                yield new ScreenSnapshot(header, l1, l2, "", "", barFrac, accent,
                        ScreenMode.DUAL_VALUE, autoBound, staleUnloaded, List.of());
            }
            case QUAD_TELEMETRY -> {
                String l1 = formatLabeled(effLabels[0], defaultChannelKey(1), textConnected && !fText.isEmpty() ? fText : formatted[0]);
                String l2 = formatLabeled(effLabels[1], defaultChannelKey(2), formatted[1]);
                String l3 = formatLabeled(effLabels[2], defaultChannelKey(3), formatted[2]);
                String l4 = formatLabeled(effLabels[3], defaultChannelKey(4), formatted[3]);
                yield new ScreenSnapshot(header, l1, l2, l3, l4, barFrac, accent,
                        ScreenMode.QUAD_TELEMETRY, autoBound, staleUnloaded, List.of());
            }
            case MULTI_GRID -> {
                List<String> grid = new ArrayList<>();
                if (activeCount > 0) {
                    int limit = Math.min(MAX_INPUT_CHANNELS, highestActive);
                    for (int i = 0; i < limit; i++) {
                        boolean isActive = activeMask[i];
                        if (isActive || activeCount == highestActive) {
                            String valStr = (i == 0 && textConnected && !fText.isEmpty()) ? fText : formatted[i];
                            grid.add(formatLabeled(effLabels[i], defaultChannelKey(i + 1), valStr));
                        }
                    }
                } else {
                    for (int i = 0; i < 4; i++) {
                        String valStr = (i == 0 && textConnected && !fText.isEmpty()) ? fText : formatted[i];
                        grid.add(formatLabeled(effLabels[i], defaultChannelKey(i + 1), valStr));
                    }
                }
                String l1 = grid.size() > 0 ? grid.get(0) : "";
                String l2 = grid.size() > 1 ? grid.get(1) : "";
                String l3 = grid.size() > 2 ? grid.get(2) : "";
                String l4 = grid.size() > 3 ? grid.get(3) : "";
                yield new ScreenSnapshot(header, l1, l2, l3, l4, barFrac, accent,
                        ScreenMode.MULTI_GRID, autoBound, staleUnloaded, grid);
            }
            case ANALOG_BAR -> {
                String pct = String.format(Locale.ROOT, "%d%%", (int) Math.round(barFrac * 100.0));
                String sub = textConnected && !fText.isEmpty() ? fText : formatted[0];
                yield new ScreenSnapshot(header, sub, pct, sanitize(effLabels[0], MAX_LABEL_LEN), "", barFrac, accent,
                        ScreenMode.ANALOG_BAR, autoBound, staleUnloaded, List.of());
            }
            case OSCILLOSCOPE -> {
                WireScreenOscilloscope.ScopeSample sample = WireScreenOscilloscope.extractScopeSample(
                        safeCfg, safeVals, activeMask, autoLabels, autoBound,
                        targetMinConn, targetMinVal, targetMaxConn, targetMaxVal, clarityConn, clarityVal
                );
                String l1 = sample.label1() + ": " + formatNumber(sample.ch1(), dec)
                        + (sample.channelCount() >= 2 ? (" | " + formatNumber(sample.ch2(), dec)) : "");
                String l2 = sample.hasClarity()
                        ? ("Clarity " + Math.round(sample.signalClarity() * 100.0) + "%")
                        : "";
                yield new ScreenSnapshot(header, sanitize(l1, MAX_LINE_LEN), l2, "", "", barFrac, accent,
                        ScreenMode.OSCILLOSCOPE, autoBound, staleUnloaded, List.of(),
                        sample, WireScreenManifestBoard.ManifestBoardSnapshot.EMPTY, "");
            }
            case MANIFEST_BOARD -> {
                WireScreenManifestBoard.ManifestBoardSnapshot board =
                        WireScreenManifestBoard.extractFromInputs(safeVals, activeMask, safeText, textConnected);
                int pct = (int) Math.round(board.overallProgress() * 100.0);
                String summary = board.isEmpty()
                        ? "No Manifest"
                        : (board.completedRows() + "/" + board.totalRows() + " (" + pct + "%)");
                yield new ScreenSnapshot(header, summary, "", "", "", board.overallProgress(), accent,
                        ScreenMode.MANIFEST_BOARD, autoBound, staleUnloaded, List.of(),
                        WireScreenOscilloscope.ScopeSample.EMPTY, board, "");
            }
            case ANNUNCIATOR_GRID -> {
                WireScreenAnnunciator.AnnunciatorSnapshot ann =
                        WireScreenAnnunciator.decode(safeVals, activeMask, effLabels);
                int annAccent = ann.anyAlarm()
                        ? WireScreenAnnunciator.resolvePalette(safeCfg.theme(), true, false).borderArgb() & 0xFFFFFF
                        : accent;
                double frac = ann.totalTiles() > 0 ? ((double) ann.activeCount() / ann.totalTiles()) : 0.0;
                yield new ScreenSnapshot(header, ann.summaryText(),
                        ann.bitmaskMode() ? String.format(Locale.ROOT, "0x%04X", ann.rawBitmask()) : "",
                        "", "", frac, annAccent,
                        ScreenMode.ANNUNCIATOR_GRID, autoBound, staleUnloaded, List.of(),
                        WireScreenOscilloscope.ScopeSample.EMPTY,
                        WireScreenManifestBoard.ManifestBoardSnapshot.EMPTY, "", ann);
            }
            case EVENT_LOG -> {
                int maskBits = WireScreenPhase2Modes.toBitmask(activeMask);
                var logSnap = WireScreenPhase2Modes.extractEventLog(safeVals, maskBits);
                List<String> lines = new ArrayList<>();
                for (var row : logSnap.rows()) {
                    String prefix = row.severity() >= 2 ? "[CRIT] " : (row.severity() == 1 ? "[WARN] " : "[INFO] ");
                    lines.add(sanitize(prefix + row.text(), MAX_LINE_LEN));
                }
                if (lines.isEmpty()) lines.add("No log entries");
                yield new ScreenSnapshot(header, lines.get(0), "", "", "", 0.0, accent,
                        ScreenMode.EVENT_LOG, autoBound, staleUnloaded, List.copyOf(lines));
            }
            case BARGRAPH_BANK -> {
                int maskBits = WireScreenPhase2Modes.toBitmask(activeMask);
                var bank = WireScreenPhase2Modes.extractBargraphBank(
                        safeVals, maskBits, effLabels, safeCfg.barMin(), safeCfg.barMax());
                List<String> encoded = new ArrayList<>();
                for (var bar : bank.bars()) {
                    encoded.add(sanitize(bar.label(), 6) + "|" + String.format(Locale.ROOT, "%.3f", bar.normalized()));
                }
                yield new ScreenSnapshot(header, encoded.size() + " Channels", "", "", "", barFrac, accent,
                        ScreenMode.BARGRAPH_BANK, autoBound, staleUnloaded, List.copyOf(encoded));
            }
            case PRIMARY_FLIGHT -> {
                var pfd = WireScreenPhase2Modes.extractPrimaryFlightDisplay(safeVals);
                String att = String.format(Locale.ROOT, "P:%+.0f°  R:%+.0f°", pfd.pitchDeg(), pfd.rollDeg());
                String altSpd = String.format(Locale.ROOT, "ALT %.0f  SPD %.1f", pfd.altitude(), pfd.speed());
                String hdg = String.format(Locale.ROOT, "HDG %03.0f°", pfd.headingDeg());
                double pitchFrac = Math.max(0.0, Math.min(1.0, 0.5 + (pfd.pitchDeg() / 90.0) * 0.5));
                yield new ScreenSnapshot(header, att, altSpd, hdg, String.format(Locale.ROOT, "%.2f", pfd.rollDeg()),
                        pitchFrac, accent, ScreenMode.PRIMARY_FLIGHT, autoBound, staleUnloaded, List.of());
            }
            case TACTICAL_RADAR -> {
                int maskBits = WireScreenPhase2Modes.toBitmask(activeMask);
                String textStr = safeText != null ? safeText.asString() : "";
                var radar = WireScreenPhase2Modes.extractTacticalRadar(safeVals, maskBits, textStr);
                List<String> primLines = new ArrayList<>();
                for (var p : radar.primitives()) {
                    primLines.add(String.format(Locale.ROOT, "%s|%.3f|%.3f|%.3f|%.3f|%s",
                            p.kind().name(), p.x1(), p.y1(), p.x2(), p.y2(), sanitize(p.label(), 8)));
                }
                yield new ScreenSnapshot(header, radar.primitives().size() + " Contacts", "", "", "", 0.0, accent,
                        ScreenMode.TACTICAL_RADAR, autoBound, staleUnloaded, List.copyOf(primLines));
            }
            case PIXEL_MATRIX -> {
                String textStr = safeText != null ? safeText.asString() : "";
                var mat = WireScreenPhase2Modes.extractPixelMatrix8x8(safeVals, textStr);
                List<String> rowHex = new ArrayList<>(8);
                for (int r = 0; r < 8; r++) {
                    rowHex.add(Integer.toString(mat.rowMasks()[r] & 0xFF));
                }
                yield new ScreenSnapshot(header, "8x8 Matrix", "", "", "", 0.0, accent,
                        ScreenMode.PIXEL_MATRIX, autoBound, staleUnloaded, List.copyOf(rowHex));
            }
            case BOOK_MANUAL -> {
                int reqPage = safeVals.length > 1 && safeVals[1] != null ? (int) Math.round(safeVals[1].asNumber()) : 1;
                String textStr = safeText != null ? safeText.asString() : "";
                String bookText = textConnected && !textStr.isBlank() ? textStr
                        : (safeVals.length > 0 && safeVals[0] != null ? safeVals[0].asString() : "");
                var book = WireScreenPhase2Modes.extractManualBook(bookText, reqPage, 22, 6);
                String pageHdr = "Page " + book.currentPage() + "/" + book.totalPages();
                List<String> outLines = book.wrappedLines().isEmpty() ? List.of("(Empty Manual)") : book.wrappedLines();
                yield new ScreenSnapshot(header.isEmpty() ? pageHdr : header, pageHdr, "", "", "",
                        (double) book.currentPage() / book.totalPages(), accent,
                        ScreenMode.BOOK_MANUAL, autoBound, staleUnloaded, outLines);
            }
        };
    }

    /**
     * Resolves an optional flat-glass icon token ({@code item:}, {@code tag:}, {@code fluid:},
     * or {@code effect:}) from a wire value and its label for shared {@code ScreenIconRenderer} widgets.
     */
    public static String extractPrimaryIconToken(WireValue value, String label) {
        if (value == null) {
            return "";
        }
        if (value.type() == PortType.ITEM_FILTER) {
            MatchSpec spec = value.asItemFilter();
            if (spec != null && !spec.isEmpty()) {
                return (spec.isTag() ? "tag:" : "item:") + spec.id();
            }
            return "";
        }
        if (value.type() == PortType.STRING) {
            String raw = sanitize(value.asString(), 96);
            if (raw.startsWith("fluid:") || raw.startsWith("effect:")
                    || raw.startsWith("item:") || raw.startsWith("tag:")) {
                return raw;
            }
            if (!raw.isEmpty() && label != null) {
                if (label.equalsIgnoreCase("FluidId")) {
                    return "fluid:" + raw;
                }
                if (label.equalsIgnoreCase("EffectId")) {
                    return "effect:" + raw;
                }
            }
        }
        return "";
    }

    // ---- Color, threshold, quantization & formatting helpers ----

    public static int resolveAccentColor(ScreenConfig cfg, double primaryNumeric, boolean colorConnected, WireValue colorInput) {
        ScreenConfig safeCfg = cfg == null ? ScreenConfig.DEFAULT : cfg;
        if (colorConnected && colorInput != null) {
            return WireColor.decodeRgb(colorInput, safeCfg.theme().primaryRgb()) & 0xFFFFFF;
        }
        if (safeCfg.thresholdEnabled() && Double.isFinite(primaryNumeric)) {
            if (!safeCfg.thresholdInvert()) {
                if (primaryNumeric >= safeCfg.critThreshold()) {
                    return PhosphorTheme.RED.primaryRgb();
                }
                if (primaryNumeric >= safeCfg.warnThreshold()) {
                    return PhosphorTheme.AMBER.primaryRgb();
                }
            } else {
                if (primaryNumeric <= safeCfg.critThreshold()) {
                    return PhosphorTheme.RED.primaryRgb();
                }
                if (primaryNumeric <= safeCfg.warnThreshold()) {
                    return PhosphorTheme.AMBER.primaryRgb();
                }
            }
        }
        return safeCfg.theme().primaryRgb();
    }

    /** Blends {@code rgb} 55% toward neutral slate gray ({@code 0x64748B}) for stale {@code UNLOADED} panels. */
    public static int desaturateForUnloaded(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int sr = (UNLOADED_SLATE_RGB >> 16) & 0xFF;
        int sg = (UNLOADED_SLATE_RGB >> 8) & 0xFF;
        int sb = UNLOADED_SLATE_RGB & 0xFF;
        int nr = Math.round(r * 0.45f + sr * 0.55f);
        int ng = Math.round(g * 0.45f + sg * 0.55f);
        int nb = Math.round(b * 0.45f + sb * 0.55f);
        return ((nr & 0xFF) << 16) | ((ng & 0xFF) << 8) | (nb & 0xFF);
    }

    public static double quantize(double value, double step) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        if (Double.isFinite(step) && step > 1e-9) {
            double q = Math.round(value / step) * step;
            return Math.abs(q) < 1e-12 ? 0.0 : q;
        }
        return value;
    }

    public static double computeBarFraction(double value, double min, double max) {
        if (!Double.isFinite(value) || !Double.isFinite(min) || !Double.isFinite(max)) {
            return 0.0;
        }
        double span = max - min;
        if (Math.abs(span) < 1e-9) {
            return value >= max ? 1.0 : 0.0;
        }
        double frac = (value - min) / span;
        return Math.max(0.0, Math.min(1.0, frac));
    }

    public static String formatValue(WireValue value, int decimals) {
        return formatValue(value, decimals, 0.0, "");
    }

    public static String formatValue(WireValue value, int decimals, double quantizeStep, String formatPattern) {
        if (value == null) {
            return "0";
        }
        return switch (value.type()) {
            case NUMBER -> formatNumberWithPattern(quantize(value.asNumber(), quantizeStep), decimals, formatPattern);
            case STRING -> sanitize(value.asString(), MAX_LINE_LEN);
            case VECTOR -> {
                Vec3d v = value.asVector();
                double vx = quantize(v.x(), quantizeStep);
                double vy = quantize(v.y(), quantizeStep);
                double vz = quantize(v.z(), quantizeStep);
                String fmt = "%." + Math.min(2, Math.max(0, decimals)) + "f";
                yield sanitize(String.format(Locale.ROOT, fmt + "," + fmt + "," + fmt, vx, vy, vz), MAX_LINE_LEN);
            }
            case TARGET, ITEM_FILTER, LOG_BUFFER, ANY -> sanitize(value.formatCompact(), MAX_LINE_LEN);
        };
    }

    private static String formatNumberWithPattern(double num, int decimals, String rawPattern) {
        String pat = rawPattern == null ? "" : rawPattern.trim();
        if (pat.isEmpty()) {
            return formatNumber(num, decimals);
        }
        if (pat.equalsIgnoreCase("mm:ss")) {
            long totalSecs = Math.round(num);
            boolean neg = totalSecs < 0;
            long abs = Math.abs(totalSecs);
            long h = abs / 3600L;
            long m = (abs % 3600L) / 60L;
            long s = abs % 60L;
            String sign = neg ? "-" : "";
            if (h > 0) {
                return String.format(Locale.ROOT, "%s%d:%02d:%02d", sign, h, m, s);
            }
            return String.format(Locale.ROOT, "%s%02d:%02d", sign, m, s);
        }
        if (pat.equalsIgnoreCase("si")) {
            double abs = Math.abs(num);
            int d = Math.max(0, Math.min(2, decimals));
            if (abs >= 1_000_000_000.0) {
                return formatNumber(num / 1_000_000_000.0, d) + "G";
            }
            if (abs >= 1_000_000.0) {
                return formatNumber(num / 1_000_000.0, d) + "M";
            }
            if (abs >= 1_000.0) {
                return formatNumber(num / 1_000.0, d) + "k";
            }
            return formatNumber(num, decimals);
        }
        if (pat.equalsIgnoreCase("hex")) {
            return String.format(Locale.ROOT, "0x%X", Math.round(num));
        }
        if (pat.endsWith("%")) {
            int pctDec = pat.length() == 1 ? decimals : countPatternDecimals(pat.substring(0, pat.length() - 1), decimals);
            return formatNumber(num * 100.0, pctDec) + "%";
        }
        int tokenIdx = pat.indexOf("{v}");
        if (tokenIdx >= 0) {
            String formatted = formatNumber(num, decimals);
            return sanitize(pat.substring(0, tokenIdx) + formatted + pat.substring(tokenIdx + 3), MAX_LINE_LEN);
        }
        // Match prefix + numeric placeholder (0 / 0.0 / 0.00) + suffix (e.g., "0.0 RPM")
        int zeroStart = pat.indexOf('0');
        if (zeroStart >= 0) {
            int zeroEnd = zeroStart;
            int dotPos = -1;
            while (zeroEnd < pat.length()) {
                char c = pat.charAt(zeroEnd);
                if (c == '0') {
                    zeroEnd++;
                } else if (c == '.' && dotPos < 0) {
                    dotPos = zeroEnd;
                    zeroEnd++;
                } else {
                    break;
                }
            }
            int patDec = dotPos >= 0 ? Math.max(0, Math.min(4, zeroEnd - dotPos - 1)) : 0;
            String numStr = formatNumber(num, patDec);
            return sanitize(pat.substring(0, zeroStart) + numStr + pat.substring(zeroEnd), MAX_LINE_LEN);
        }
        return sanitize(formatNumber(num, decimals) + " " + pat, MAX_LINE_LEN);
    }

    private static int countPatternDecimals(String numPart, int fallback) {
        int dot = numPart.indexOf('.');
        if (dot < 0) {
            return numPart.indexOf('0') >= 0 ? 0 : fallback;
        }
        int zeros = 0;
        for (int i = dot + 1; i < numPart.length(); i++) {
            if (numPart.charAt(i) == '0') {
                zeros++;
            } else {
                break;
            }
        }
        return Math.max(0, Math.min(4, zeros));
    }

    public static String formatNumber(double num, int decimals) {
        if (!Double.isFinite(num)) {
            return "0";
        }
        double clean = Math.abs(num) < 1e-9 ? 0.0 : num;
        if (decimals <= 0) {
            return Long.toString(Math.round(clean));
        }
        return String.format(Locale.ROOT, "%." + Math.min(4, decimals) + "f", clean);
    }

    private static String formatLabeled(String label, String fallbackKey, String value) {
        String key = sanitize(label, MAX_CHAN_LABEL_LEN);
        if (key.isEmpty()) {
            key = fallbackKey;
        }
        return sanitize(key + ": " + value, MAX_LINE_LEN);
    }

    private static List<String> normalizeChannelLabels(List<String> raw) {
        List<String> out = new ArrayList<>(MAX_INPUT_CHANNELS);
        for (int i = 0; i < MAX_INPUT_CHANNELS; i++) {
            if (raw != null && i < raw.size()) {
                out.add(sanitize(raw.get(i), MAX_CHAN_LABEL_LEN));
            } else {
                out.add(i < 4 ? DEFAULT_CHANNEL_LABELS.get(i) : "");
            }
        }
        return List.copyOf(out);
    }

    private static List<String> normalizePortIdList(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(Math.min(raw.size(), MAX_INPUT_CHANNELS));
        for (String id : raw) {
            if (out.size() >= MAX_INPUT_CHANNELS) {
                break;
            }
            String clean = sanitize(id, 32);
            if (!clean.isEmpty() && !out.contains(clean)) {
                out.add(clean);
            }
        }
        return out.isEmpty() ? List.of() : List.copyOf(out);
    }

    /**
     * Strips control chars and legacy Minecraft section-sign formatting codes, then truncates cleanly.
     */
    public static String sanitize(String raw, int maxLen) {
        if (raw == null || raw.isEmpty() || maxLen <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLen));
        boolean skipNext = false;
        for (int i = 0; i < raw.length() && sb.length() < maxLen; i++) {
            char c = raw.charAt(i);
            if (skipNext) {
                skipNext = false;
                continue;
            }
            if (c == '\u00A7') {
                skipNext = true;
                continue;
            }
            if (c < 0x20 || c == 0x7F) {
                if (c == '\n' || c == '\t') {
                    sb.append(' ');
                }
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }
}

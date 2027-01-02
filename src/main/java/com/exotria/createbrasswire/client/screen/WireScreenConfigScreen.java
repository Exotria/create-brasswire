package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.network.WireScreenConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Crisp non-blurred {@code [Simple | Adv]} configuration UI for {@link WireScreenBlockEntity}.
 *
 * <p>Clamped to {@code 336 × 224} so header and Apply/Cancel buttons stay fully visible at
 * {@code 1280×720} GUI Scale 3 ({@code 427×240}). Preserves all draft edits across mode switches
 * and channel/port page changes.
 */
public class WireScreenConfigScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 336;
    private static final int PANEL_H = 224;
    private static final int[] SYNC_PRESETS = {0, 4, 8, 10, 20, 40};
    private static final String[] FORMAT_PRESETS = {"", "0.0%", "mm:ss", "si", "hex"};
    private static final String[] FORMAT_PRESET_LABELS = {"Default", "0.0%", "mm:ss", "SI", "Hex"};

    private final WireScreenBlockEntity be;
    private final String advMemoryKey;
    private final List<String> discoveredBackingPorts;

    // Draft config state preserved across init() rebuilds
    private WireScreenLayout.ScreenMode mode;
    private WireScreenLayout.PhosphorTheme theme;
    private String draftTitle;
    private final String[] draftLabels = new String[WireScreenLayout.MAX_INPUT_CHANNELS];
    private int decimals;
    private String draftBarMin;
    private String draftBarMax;
    private boolean autoBindMounted;
    private final List<String> draftAutoBindPorts = new ArrayList<>();
    private boolean autoSpan;
    private int maxSpanW;
    private int maxSpanH;
    private WireScreenLayout.DisplayScaleMode scaleMode;
    private String draftFormatPattern;
    private String draftQuantize;
    private int syncIntervalTicks;
    private boolean thresholdEnabled;
    private boolean thresholdInvert;
    private String draftWarnThreshold;
    private String draftCritThreshold;
    private int scopeTimebaseTicks;
    private boolean scopeAutoRange;
    private com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.TriggerMode scopeTriggerMode;
    private String draftScopeTriggerLevel;
    private int scopeArmNonce;

    private int channelPage = 0; // 0..3 => Ch 1-4 .. Ch 13-16
    private int backingPortPage = 0;

    // Active EditBox references for current mode (saved in snapshotInputs())
    private EditBox titleBox;
    private final EditBox[] pageLabelBoxes = new EditBox[4];
    private EditBox barMinBox;
    private EditBox barMaxBox;
    private EditBox formatBox;
    private EditBox quantizeBox;
    private EditBox warnBox;
    private EditBox critBox;
    private EditBox scopeTriggerBox;

    public WireScreenConfigScreen(WireScreenBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.wire_screen"));
        this.be = be;
        this.advMemoryKey = nodeAdvMemoryKey(be.getBlockPos(), 0);
        this.discoveredBackingPorts = be.discoverBackingOutputPortIds();

        WireScreenLayout.ScreenConfig cfg = be.getConfig();
        this.mode = cfg.mode();
        this.theme = cfg.theme();
        this.draftTitle = cfg.title();
        for (int i = 0; i < WireScreenLayout.MAX_INPUT_CHANNELS; i++) {
            this.draftLabels[i] = cfg.channelLabel(i + 1);
        }
        this.decimals = cfg.decimals();
        this.draftBarMin = formatPlainNumber(cfg.barMin());
        this.draftBarMax = formatPlainNumber(cfg.barMax());
        this.autoBindMounted = cfg.autoBindMounted();
        this.draftAutoBindPorts.addAll(cfg.autoBindPortIds());
        this.autoSpan = cfg.autoSpan();
        this.maxSpanW = cfg.maxSpanW();
        this.maxSpanH = cfg.maxSpanH();
        this.scaleMode = cfg.scaleMode();
        this.draftFormatPattern = cfg.formatPattern();
        this.draftQuantize = cfg.quantizeStep() > 0.0 ? formatPlainNumber(cfg.quantizeStep()) : "";
        this.syncIntervalTicks = cfg.syncIntervalTicks();
        this.thresholdEnabled = cfg.thresholdEnabled();
        this.thresholdInvert = cfg.thresholdInvert();
        this.draftWarnThreshold = formatPlainNumber(cfg.warnThreshold());
        this.draftCritThreshold = formatPlainNumber(cfg.critThreshold());
        this.scopeTimebaseTicks = cfg.scopeTimebaseTicks();
        this.scopeAutoRange = cfg.scopeAutoRange();
        this.scopeTriggerMode = cfg.scopeTriggerMode();
        this.draftScopeTriggerLevel = formatPlainNumber(cfg.scopeTriggerThreshold());
        this.scopeArmNonce = cfg.scopeArmNonce();
    }

    @Override
    protected void init() {
        clearWidgets();
        Arrays.fill(pageLabelBoxes, null);
        titleBox = null;
        barMinBox = null;
        barMaxBox = null;
        formatBox = null;
        quantizeBox = null;
        warnBox = null;
        critBox = null;
        scopeTriggerBox = null;

        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        boolean adv = isAdvancedMode(advMemoryKey);

        addSimpleAdvToggle(
                left + PANEL_W - 58,
                top + 2,
                52,
                14,
                advMemoryKey,
                buildDraftConfig().hasNonDefaultAdvancedSettings(),
                () -> {
                    snapshotInputs();
                    init();
                }
        );

        if (!adv) {
            initSimple(left, top);
        } else {
            initAdvanced(left, top);
        }

        // Footer buttons
        addRenderableWidget(Button.builder(Component.translatable("screen.create_brasswire.wire_screen.apply"),
                btn -> applyAndClose()).bounds(left + 72, top + PANEL_H - 26, 90, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.create_brasswire.wire_screen.cancel"),
                btn -> onClose()).bounds(left + 174, top + PANEL_H - 26, 90, 20).build());
    }

    private void initSimple(int left, int top) {
        titleBox = new EditBox(font, left + 52, top + 24, 274, 16,
                Component.translatable("screen.create_brasswire.wire_screen.title_label"));
        titleBox.setMaxLength(WireScreenLayout.MAX_LABEL_LEN);
        titleBox.setValue(draftTitle);
        titleBox.setHint(Component.translatable("screen.create_brasswire.wire_screen.title_hint"));
        addRenderableWidget(titleBox);

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.wire_screen.mode_btn", mode.displayName()),
                btn -> {
                    snapshotInputs();
                    mode = mode.next();
                    init();
                }).bounds(left + 10, top + 45, 164, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.wire_screen.theme_btn", theme.displayName()),
                btn -> {
                    theme = theme.next();
                    btn.setMessage(Component.translatable("screen.create_brasswire.wire_screen.theme_btn", theme.displayName()));
                }).bounds(left + 178, top + 45, 148, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable(autoBindMounted
                        ? "screen.create_brasswire.wire_screen.auto_bind_on"
                        : "screen.create_brasswire.wire_screen.auto_bind_off"),
                btn -> {
                    snapshotInputs();
                    autoBindMounted = !autoBindMounted;
                    init();
                }).bounds(left + 10, top + 67, 136, 18).build());

        int chStart = channelPage * 4 + 1;
        int chEnd = chStart + 3;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.wire_screen.chan_page_btn", chStart, chEnd),
                btn -> {
                    snapshotInputs();
                    channelPage = (channelPage + 1) % 4;
                    init();
                }).bounds(left + 150, top + 67, 94, 18).build());

        if (mode == WireScreenLayout.ScreenMode.OSCILLOSCOPE) {
            addRenderableWidget(Button.builder(
                    Component.translatable(scopeAutoRange
                            ? "screen.create_brasswire.wire_screen.scope_y_auto"
                            : "screen.create_brasswire.wire_screen.scope_y_manual"),
                    btn -> {
                        snapshotInputs();
                        scopeAutoRange = !scopeAutoRange;
                        init();
                    }).bounds(left + 248, top + 67, 78, 18).build());
        } else {
            addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.wire_screen.decimals_btn", decimals),
                    btn -> {
                        decimals = (decimals + 1) % 5;
                        btn.setMessage(Component.translatable("screen.create_brasswire.wire_screen.decimals_btn", decimals));
                    }).bounds(left + 248, top + 67, 78, 18).build());
        }

        // 4 channel label boxes for active channel page
        for (int i = 0; i < 4; i++) {
            int chIdx = channelPage * 4 + i;
            int col = i % 2;
            int row = i / 2;
            int bx = left + (col == 0 ? 44 : 206);
            int by = top + 92 + row * 21;
            EditBox box = new EditBox(font, bx, by, 120, 15,
                    Component.literal(WireScreenLayout.inputPortId(chIdx + 1)));
            box.setMaxLength(WireScreenLayout.MAX_CHAN_LABEL_LEN);
            box.setValue(draftLabels[chIdx]);
            pageLabelBoxes[i] = box;
            addRenderableWidget(box);
        }

        // Min / Max gauge (or Oscilloscope Y-Axis) range + quick format preset / timebase
        if (mode != WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID) {
            barMinBox = new EditBox(font, left + 44, top + 136, 62, 16, Component.literal("Min"));
            barMinBox.setValue(draftBarMin);
            addRenderableWidget(barMinBox);

            barMaxBox = new EditBox(font, left + 128, top + 136, 62, 16, Component.literal("Max"));
            barMaxBox.setValue(draftBarMax);
            addRenderableWidget(barMaxBox);

            if (mode == WireScreenLayout.ScreenMode.OSCILLOSCOPE) {
                addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.wire_screen.scope_tb_btn",
                                com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.timebaseDisplay(scopeTimebaseTicks)),
                        btn -> {
                            snapshotInputs();
                            scopeTimebaseTicks = nextTimebasePreset(scopeTimebaseTicks);
                            btn.setMessage(Component.translatable("screen.create_brasswire.wire_screen.scope_tb_btn",
                                    com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.timebaseDisplay(scopeTimebaseTicks)));
                        }).bounds(left + 196, top + 135, 130, 18).build());

                // Row 5 (Oscilloscope Single-Shot Trigger-Freeze): Trig Mode + Threshold + Arm/Resume
                addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.wire_screen.scope_trig_btn", scopeTriggerMode.label()),
                        btn -> {
                            snapshotInputs();
                            scopeTriggerMode = scopeTriggerMode.next();
                            init();
                        }).bounds(left + 10, top + 157, 94, 18).build());

                scopeTriggerBox = new EditBox(font, left + 134, top + 158, 66, 16, Component.literal("TrigLvl"));
                scopeTriggerBox.setMaxLength(12);
                scopeTriggerBox.setValue(draftScopeTriggerLevel);
                addRenderableWidget(scopeTriggerBox);

                String armKey = scopeTriggerMode == com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.TriggerMode.FREE_RUN
                        ? "screen.create_brasswire.wire_screen.scope_hold_btn"
                        : "screen.create_brasswire.wire_screen.scope_arm_btn";
                addRenderableWidget(Button.builder(
                        Component.translatable(armKey),
                        btn -> {
                            snapshotInputs();
                            scopeArmNonce++;
                            PacketDistributor.sendToServer(new WireScreenConfigPayload(be.getBlockPos(), buildDraftConfig()));
                        }).bounds(left + 206, top + 157, 120, 18).build());
            } else {
                addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.wire_screen.fmt_preset_btn", formatPresetLabel(draftFormatPattern)),
                        btn -> {
                            snapshotInputs();
                            draftFormatPattern = nextFormatPreset(draftFormatPattern);
                            btn.setMessage(Component.translatable("screen.create_brasswire.wire_screen.fmt_preset_btn",
                                    formatPresetLabel(draftFormatPattern)));
                        }).bounds(left + 196, top + 135, 130, 18).build());
            }
        }
    }

    private void initAdvanced(int left, int top) {
        // Row 1: Auto-Span, Max W, Max H, Scale
        addRenderableWidget(Button.builder(
                Component.translatable(autoSpan
                        ? "screen.create_brasswire.wire_screen.auto_span_on"
                        : "screen.create_brasswire.wire_screen.auto_span_off"),
                btn -> {
                    snapshotInputs();
                    autoSpan = !autoSpan;
                    init();
                }).bounds(left + 10, top + 24, 92, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.wire_screen.max_w_btn", maxSpanW),
                btn -> {
                    maxSpanW = (maxSpanW % ScreenSpanLayout.MAX_SPAN_WIDTH) + 1;
                    btn.setMessage(Component.translatable("screen.create_brasswire.wire_screen.max_w_btn", maxSpanW));
                }).bounds(left + 106, top + 24, 58, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.wire_screen.max_h_btn", maxSpanH),
                btn -> {
                    maxSpanH = (maxSpanH % ScreenSpanLayout.MAX_SPAN_HEIGHT) + 1;
                    btn.setMessage(Component.translatable("screen.create_brasswire.wire_screen.max_h_btn", maxSpanH));
                }).bounds(left + 168, top + 24, 58, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.wire_screen.scale_btn", scaleMode.displayName()),
                btn -> {
                    scaleMode = scaleMode.next();
                    btn.setMessage(Component.translatable("screen.create_brasswire.wire_screen.scale_btn", scaleMode.displayName()));
                }).bounds(left + 230, top + 24, 96, 18).build());

        // Row 2: Format pattern + Quantize step
        formatBox = new EditBox(font, left + 56, top + 49, 128, 16,
                Component.translatable("screen.create_brasswire.wire_screen.format_label"));
        formatBox.setMaxLength(WireScreenLayout.MAX_FORMAT_LEN);
        formatBox.setValue(draftFormatPattern);
        formatBox.setHint(Component.translatable("screen.create_brasswire.wire_screen.format_hint"));
        addRenderableWidget(formatBox);

        quantizeBox = new EditBox(font, left + 246, top + 49, 80, 16,
                Component.translatable("screen.create_brasswire.wire_screen.quant_label"));
        quantizeBox.setMaxLength(12);
        quantizeBox.setValue(draftQuantize);
        quantizeBox.setHint(Component.literal("0"));
        addRenderableWidget(quantizeBox);

        // Row 3: Threshold mode + Warn + Crit
        addRenderableWidget(Button.builder(
                Component.translatable(thresholdModeKey()),
                btn -> {
                    snapshotInputs();
                    if (!thresholdEnabled) {
                        thresholdEnabled = true;
                        thresholdInvert = false;
                    } else if (!thresholdInvert) {
                        thresholdInvert = true;
                    } else {
                        thresholdEnabled = false;
                        thresholdInvert = false;
                    }
                    init();
                }).bounds(left + 10, top + 72, 114, 18).build());

        warnBox = new EditBox(font, left + 162, top + 73, 62, 16,
                Component.translatable("screen.create_brasswire.wire_screen.warn_label"));
        warnBox.setValue(draftWarnThreshold);
        addRenderableWidget(warnBox);

        critBox = new EditBox(font, left + 264, top + 73, 62, 16,
                Component.translatable("screen.create_brasswire.wire_screen.crit_label"));
        critBox.setValue(draftCritThreshold);
        addRenderableWidget(critBox);

        // Row 4: Sync Min throttle + Reset Pin Filter
        Component syncLbl = syncIntervalTicks <= 0
                ? Component.translatable("screen.create_brasswire.wire_screen.sync_default")
                : Component.translatable("screen.create_brasswire.wire_screen.sync_ticks", syncIntervalTicks);
        addRenderableWidget(Button.builder(syncLbl, btn -> {
            snapshotInputs();
            syncIntervalTicks = nextSyncPreset(syncIntervalTicks);
            init();
        }).bounds(left + 10, top + 96, 154, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.wire_screen.reset_filter"),
                btn -> {
                    snapshotInputs();
                    draftAutoBindPorts.clear();
                    init();
                }).bounds(left + 170, top + 96, 156, 18).build());

        // Row 5–6: Backing-block output port filter (4 ports per page)
        if (!discoveredBackingPorts.isEmpty()) {
            int maxPage = Math.max(0, (discoveredBackingPorts.size() - 1) / 4);
            backingPortPage = Math.max(0, Math.min(maxPage, backingPortPage));

            int start = backingPortPage * 4;
            for (int i = 0; i < 4 && start + i < discoveredBackingPorts.size(); i++) {
                String pid = discoveredBackingPorts.get(start + i);
                boolean selected = draftAutoBindPorts.contains(pid);
                int col = i % 2;
                int row = i / 2;
                int bx = left + (col == 0 ? 10 : 170);
                int by = top + 132 + row * 20;
                String prefix = selected ? "[x] " : "[ ] ";
                String shortId = pid.length() > 19 ? pid.substring(0, 19) : pid;
                addRenderableWidget(Button.builder(Component.literal(prefix + shortId), btn -> {
                    snapshotInputs();
                    if (draftAutoBindPorts.contains(pid)) {
                        draftAutoBindPorts.remove(pid);
                    } else if (draftAutoBindPorts.size() < WireScreenLayout.MAX_INPUT_CHANNELS) {
                        draftAutoBindPorts.add(pid);
                    }
                    init();
                }).bounds(bx, by, 156, 18).build());
            }

            if (discoveredBackingPorts.size() > 4) {
                addRenderableWidget(Button.builder(Component.literal("<"), btn -> {
                    snapshotInputs();
                    backingPortPage = backingPortPage > 0 ? backingPortPage - 1 : maxPage;
                    init();
                }).bounds(left + 266, top + 116, 26, 14).build());
                addRenderableWidget(Button.builder(Component.literal(">"), btn -> {
                    snapshotInputs();
                    backingPortPage = (backingPortPage + 1) % (maxPage + 1);
                    init();
                }).bounds(left + 300, top + 116, 26, 14).build());
            }
        }
    }

    private void snapshotInputs() {
        if (titleBox != null) {
            draftTitle = titleBox.getValue();
        }
        for (int i = 0; i < 4; i++) {
            if (pageLabelBoxes[i] != null) {
                draftLabels[channelPage * 4 + i] = pageLabelBoxes[i].getValue();
            }
        }
        if (barMinBox != null) {
            draftBarMin = barMinBox.getValue();
        }
        if (barMaxBox != null) {
            draftBarMax = barMaxBox.getValue();
        }
        if (formatBox != null) {
            draftFormatPattern = formatBox.getValue();
        }
        if (quantizeBox != null) {
            draftQuantize = quantizeBox.getValue();
        }
        if (warnBox != null) {
            draftWarnThreshold = warnBox.getValue();
        }
        if (critBox != null) {
            draftCritThreshold = critBox.getValue();
        }
        if (scopeTriggerBox != null) {
            draftScopeTriggerLevel = scopeTriggerBox.getValue();
        }
    }

    private WireScreenLayout.ScreenConfig buildDraftConfig() {
        return new WireScreenLayout.ScreenConfig(
                mode,
                theme,
                draftTitle,
                Arrays.asList(draftLabels),
                decimals,
                parseDoubleOr(draftBarMin, 0.0),
                parseDoubleOr(draftBarMax, 100.0),
                autoBindMounted,
                draftAutoBindPorts,
                autoSpan,
                maxSpanW,
                maxSpanH,
                scaleMode,
                draftFormatPattern,
                parseDoubleOr(draftQuantize, 0.0),
                syncIntervalTicks,
                thresholdEnabled,
                parseDoubleOr(draftWarnThreshold, 75.0),
                parseDoubleOr(draftCritThreshold, 90.0),
                thresholdInvert,
                scopeTimebaseTicks,
                scopeAutoRange,
                scopeTriggerMode,
                parseDoubleOr(draftScopeTriggerLevel, 0.5),
                scopeArmNonce
        );
    }

    private void applyAndClose() {
        snapshotInputs();
        PacketDistributor.sendToServer(new WireScreenConfigPayload(be.getBlockPos(), buildDraftConfig()));
        onClose();
    }

    private String thresholdModeKey() {
        if (!thresholdEnabled) {
            return "screen.create_brasswire.wire_screen.thr_off";
        }
        return thresholdInvert
                ? "screen.create_brasswire.wire_screen.thr_low"
                : "screen.create_brasswire.wire_screen.thr_high";
    }

    private static int nextTimebasePreset(int current) {
        int[] presets = com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.TIMEBASE_PRESETS;
        for (int i = 0; i < presets.length; i++) {
            if (presets[i] == current) {
                return presets[(i + 1) % presets.length];
            }
        }
        return presets[0];
    }

    private static int nextSyncPreset(int current) {
        for (int i = 0; i < SYNC_PRESETS.length; i++) {
            if (SYNC_PRESETS[i] == current) {
                return SYNC_PRESETS[(i + 1) % SYNC_PRESETS.length];
            }
        }
        return SYNC_PRESETS[0];
    }

    private static String nextFormatPreset(String current) {
        String clean = current == null ? "" : current.trim();
        for (int i = 0; i < FORMAT_PRESETS.length; i++) {
            if (FORMAT_PRESETS[i].equalsIgnoreCase(clean)) {
                return FORMAT_PRESETS[(i + 1) % FORMAT_PRESETS.length];
            }
        }
        return FORMAT_PRESETS[0];
    }

    private static String formatPresetLabel(String pattern) {
        String clean = pattern == null ? "" : pattern.trim();
        for (int i = 0; i < FORMAT_PRESETS.length; i++) {
            if (FORMAT_PRESETS[i].equalsIgnoreCase(clean)) {
                return FORMAT_PRESET_LABELS[i];
            }
        }
        return clean.isEmpty() ? FORMAT_PRESET_LABELS[0] : clean;
    }

    private static String formatPlainNumber(double v) {
        if (!Double.isFinite(v)) {
            return "0";
        }
        if (Math.abs(v - Math.rint(v)) < 1e-9) {
            return Long.toString(Math.round(v));
        }
        return Double.toString(v);
    }

    private static double parseDoubleOr(String s, double fallback) {
        if (s == null || s.isBlank()) {
            return fallback;
        }
        try {
            double v = Double.parseDouble(s.trim());
            return Double.isFinite(v) ? v : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        boolean adv = isAdvancedMode(advMemoryKey);

        graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen"),
                left + 10, top + 5, 0xFBBF24, false);

        if (!adv) {
            graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.title_label"),
                    left + 10, top + 28, 0xCBD5E1, false);
            for (int i = 0; i < 4; i++) {
                int chNum = channelPage * 4 + i + 1;
                int col = i % 2;
                int row = i / 2;
                int lx = left + (col == 0 ? 10 : 172);
                int ly = top + 96 + row * 21;
                graphics.drawString(font, "In_" + chNum + ":", lx, ly, 0x94A3B8, false);
            }
            if (mode == WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID) {
                graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.annunciator_hint"),
                        left + 10, top + 140, 0xFBBF24, false);
            } else {
                graphics.drawString(font, Component.translatable(
                                mode == WireScreenLayout.ScreenMode.OSCILLOSCOPE
                                        ? "screen.create_brasswire.wire_screen.yaxis_label"
                                        : "screen.create_brasswire.wire_screen.bar_label"),
                        left + 10, top + 140, 0x94A3B8, false);
                graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.to_label"),
                        left + 111, top + 140, 0x94A3B8, false);
            }

            if (mode == WireScreenLayout.ScreenMode.OSCILLOSCOPE) {
                graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.scope_trig_lvl"),
                        left + 110, top + 162, 0x94A3B8, false);
                graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.footer_hint"),
                        left + 10, top + 181, 0x64748B, false);
            } else {
                WireScreenLayout.ScreenSnapshot snap = be.getSnapshot();
                String previewText = snap.header().isEmpty() ? snap.line1() : (snap.header() + " | " + snap.line1());
                String statusTag = snap.staleUnloaded() ? " [UNLOADED]" : (snap.autoBound() ? " [AUTO]" : "");
                if (be.getSpanWidth() > 1 || be.getSpanHeight() > 1) {
                    statusTag += " [" + be.getSpanWidth() + "x" + be.getSpanHeight() + "]";
                }
                String previewLine = font.plainSubstrByWidth(previewText + statusTag, PANEL_W - 20);
                graphics.drawString(font, previewLine, left + 10, top + 162, snap.accentRgb(), false);
                graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.footer_hint"),
                        left + 10, top + 178, 0x64748B, false);
            }
        } else {
            graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.format_label"),
                    left + 10, top + 53, 0x94A3B8, false);
            graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.quant_label"),
                    left + 194, top + 53, 0x94A3B8, false);
            graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.warn_label"),
                    left + 130, top + 77, 0x94A3B8, false);
            graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.crit_label"),
                    left + 232, top + 77, 0x94A3B8, false);

            graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.backing_ports_label",
                            draftAutoBindPorts.isEmpty()
                                    ? Component.translatable("screen.create_brasswire.wire_screen.filter_all")
                                    : Component.literal(Integer.toString(draftAutoBindPorts.size()))),
                    left + 10, top + 119, 0xFBBF24, false);

            if (discoveredBackingPorts.isEmpty()) {
                graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.no_backing_ports"),
                        left + 10, top + 140, 0x64748B, false);
            }
            graphics.drawString(font, Component.translatable("screen.create_brasswire.wire_screen.adv_footer_hint"),
                    left + 10, top + 178, 0x64748B, false);
        }
    }
}

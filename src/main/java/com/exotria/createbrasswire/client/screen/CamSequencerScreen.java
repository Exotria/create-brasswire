package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.CamSequencerSlotModule;
import com.exotria.createbrasswire.content.sequencer.CamSequencerNbt;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamSpan;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamTrack;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackKind;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;
import java.util.Objects;

/**
 * Interactive horizontal timeline editor for the 3x3 Brass Cam-Drum Sequencer ({@code CamSequencer}).
 *
 * <p>Kept strictly {@code 368x224 px} so the header, transport bar, timeline grid, Punchcard
 * cartridge controls, and footer fit cleanly at 1280x720 GUI Scale 3 ({@code 427x240}).
 */
public class CamSequencerScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 368;
    private static final int PANEL_H = 224;
    private static final int GRID_X_OFFSET = 8;
    private static final int GRID_Y_OFFSET = 40;
    private static final int RULER_H = 10;
    private static final int TRACKS_AREA_H = 106;
    private static final int GUTTER_W = 86;
    private static final int GRID_W = PANEL_W - 16 - GUTTER_W;

    private static final int[] INTERVAL_PRESETS = {1, 2, 4, 5, 10, 20, 40, 60};
    private static final int[] SIMPLE_STEP_PRESETS = {8, 12, 16};
    private static final int[] ADV_STEP_PRESETS = {4, 8, 12, 16, 24, 32};

    private static final int[] TRACK_COLORS = {
            0xFFD99B38, 0xFF38C8A4, 0xFFD97238, 0xFF4CAEE0,
            0xFFC278D9, 0xFF88CC44, 0xFFE05868, 0xFFAAB8C4
    };

    private final WireGateBlockEntity be;
    private final int slot;
    private final String advKey;

    private CamSequencerData draft;
    private CamSequencerData lastObservedServerData;
    private String draftLabel;
    private boolean lastObservedHasCard = false;

    private int selectedTrack = 0;
    private int selectedStep = -1;
    private String valueBoxText = "1";

    // Drag painting/erasing state
    private boolean dragging = false;
    private boolean dragErasing = false;
    private int dragTrack = -1;
    private int dragStartStep = -1;
    private int dragCurrentStep = -1;
    private boolean dragMoved = false;

    private EditBox labelBox;
    private EditBox valueBox;
    private EditBox trackNameBox;

    public CamSequencerScreen(WireGateBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.cam_sequencer"));
        this.be = be;
        this.slot = slot;
        this.advKey = nodeAdvMemoryKey(be.getBlockPos(), slot);
        CamSequencerSlotModule mod = getModule();
        this.draft = mod != null ? mod.getData() : CamSequencerData.emptyDefault();
        this.lastObservedServerData = this.draft;
        this.draftLabel = be.getSlot(slot).getLabel();
        this.lastObservedHasCard = mod != null && mod.hasCartridge();
    }

    private CamSequencerSlotModule getModule() {
        if (be.getSlot(slot).getModule() instanceof CamSequencerSlotModule cam) {
            return cam;
        }
        return null;
    }

    private boolean isAdv() {
        return isAdvancedMode(advKey);
    }

    private boolean hasNonDefaultAdvancedData() {
        if (draft.trackCount() > CamSequencerData.SIMPLE_TRACKS
                || draft.stepCount() > CamSequencerData.SIMPLE_STEPS
                || draft.playbackMode() == PlaybackMode.PING_PONG
                || draft.playbackMode() == PlaybackMode.REVERSE
                || draft.scrubMode() != ScrubMode.NORMALIZED_0_1
                || draft.hasSustainRegion()) {
            return true;
        }
        for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
            CamTrack t = draft.track(i);
            if (t.interpolation() != TrackInterpolation.STEP || t.kind() != TrackKind.NUMBER) {
                return true;
            }
            for (CamSpan sp : t.spans()) {
                if (sp.isPassThrough() || Math.abs(sp.value() - 1.0) > 1e-6) {
                    return true;
                }
            }
        }
        return false;
    }

    private int panelLeft() {
        return (width - PANEL_W) / 2;
    }

    private int panelTop() {
        return Math.max(4, (height - PANEL_H) / 2);
    }

    private void syncTextFieldsToDraft() {
        if (labelBox != null) {
            draftLabel = labelBox.getValue();
        }
        if (valueBox != null) {
            valueBoxText = valueBox.getValue();
        }
        if (trackNameBox != null && selectedTrack >= 0 && selectedTrack < CamSequencerData.MAX_TRACKS) {
            draft = draft.withTrackName(selectedTrack, trackNameBox.getValue());
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = panelLeft();
        int top = panelTop();
        boolean adv = isAdv();
        CamSequencerSlotModule mod = getModule();
        boolean running = mod != null && mod.isRunning();
        boolean hasCard = mod != null && mod.hasCartridge();

        // Top-right [Simple | Adv] toggle inside the header bar
        addSimpleAdvToggle(
                left + PANEL_W - 60, top + 2, 56, 14,
                advKey, hasNonDefaultAdvancedData(),
                () -> {
                    syncTextFieldsToDraft();
                    init();
                }
        );

        // Toolbar Row 1 (y = top + 20, h = 16): Transport + Mode + Tempo + Steps (+ Tracks/Scrub in Adv)
        int x = left + 8;
        int row1Y = top + 20;

        Button playBtn = addRenderableWidget(Button.builder(
                Component.literal(running ? "\u275A\u275A" : "\u25B6"),
                b -> {
                    sendSaveTimeline();
                    sendTransport(running ? "stop" : "play");
                }
        ).bounds(x, row1Y, 18, 16).build());
        playBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.play_tip")));
        x += 20;

        Button resetBtn = addRenderableWidget(Button.builder(
                Component.literal("\u23EE"),
                b -> sendTransport("reset")
        ).bounds(x, row1Y, 18, 16).build());
        resetBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.reset_tip")));
        x += 20;

        Button stepBtn = addRenderableWidget(Button.builder(
                Component.literal("+1"),
                b -> sendTransport("step")
        ).bounds(x, row1Y, 20, 16).build());
        stepBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.step_tip")));
        x += 23;

        String modeLabel = shortModeLabel(draft.playbackMode());
        addRenderableWidget(Button.builder(
                Component.literal(modeLabel),
                b -> {
                    syncTextFieldsToDraft();
                    draft = draft.withPlaybackMode(draft.playbackMode().next(isAdv()));
                    init();
                }
        ).bounds(x, row1Y, adv ? 56 : 66, 16).build());
        x += (adv ? 58 : 68);

        Button tempoBtn = addRenderableWidget(Button.builder(
                Component.literal(draft.intervalTicks() + "t"),
                b -> {
                    syncTextFieldsToDraft();
                    int next = hasShiftDown()
                            ? Math.max(1, draft.intervalTicks() - 1)
                            : nextPreset(INTERVAL_PRESETS, draft.intervalTicks());
                    draft = draft.withIntervalTicks(next);
                    init();
                }
        ).bounds(x, row1Y, 34, 16).build());
        tempoBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.tempo_tip")));
        x += 36;

        addRenderableWidget(Button.builder(
                Component.literal(draft.stepCount() + "st"),
                b -> {
                    syncTextFieldsToDraft();
                    int[] presets = isAdv() ? ADV_STEP_PRESETS : SIMPLE_STEP_PRESETS;
                    draft = draft.withStepCount(nextPreset(presets, draft.stepCount()));
                    init();
                }
        ).bounds(x, row1Y, 36, 16).build());
        x += 38;

        if (adv) {
            addRenderableWidget(Button.builder(
                    Component.literal(draft.trackCount() + "tr"),
                    b -> {
                        syncTextFieldsToDraft();
                        int nextTr = draft.trackCount() <= 4 ? 8 : 4;
                        draft = draft.withTrackCount(nextTr);
                        if (selectedTrack >= nextTr) {
                            selectedTrack = nextTr - 1;
                        }
                        init();
                    }
            ).bounds(x, row1Y, 32, 16).build());
            x += 34;

            String scrubLabel = draft.scrubMode() == ScrubMode.NORMALIZED_0_1 ? "Scr:0-1" : "Scr:Idx";
            Button scrubBtn = addRenderableWidget(Button.builder(
                    Component.literal(scrubLabel),
                    b -> {
                        syncTextFieldsToDraft();
                        ScrubMode next = draft.scrubMode() == ScrubMode.NORMALIZED_0_1
                                ? ScrubMode.STEP_INDEX
                                : ScrubMode.NORMALIZED_0_1;
                        draft = draft.withScrubMode(next);
                        init();
                    }
            ).bounds(x, row1Y, 44, 16).build());
            scrubBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.scrub_tip")));
            x += 46;

            String susLabel = draft.hasSustainRegion()
                    ? ("Sus:" + (draft.sustainStartStep() + 1) + "-" + (draft.sustainEndStep() + 1))
                    : "Sus:Off";
            Button susBtn = addRenderableWidget(Button.builder(
                    Component.literal(susLabel),
                    b -> {
                        syncTextFieldsToDraft();
                        if (hasShiftDown() && selectedTrack >= 0 && selectedStep >= 0) {
                            CamSpan sp = draft.track(selectedTrack).spanAt(selectedStep);
                            if (sp != null) {
                                draft = draft.withSustainRegion(sp.startStep(), sp.endStep());
                                init();
                                return;
                            }
                        }
                        if (draft.hasSustainRegion()) {
                            draft = draft.withoutSustainRegion();
                        } else {
                            int s0 = Math.max(0, draft.stepCount() / 4);
                            int s1 = Math.max(s0, (draft.stepCount() * 3) / 4 - 1);
                            draft = draft.withSustainRegion(s0, s1);
                        }
                        init();
                    }
            ).bounds(x, row1Y, 54, 16).build());
            susBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.sustain_tip")));
        }

        // Row 2 (y = top + 160, h = 16): Value/Label editor + 1-slot Punchcard Cartridge actions
        int row2Y = top + 160;
        int rx = left + 8;

        if (adv) {
            valueBox = new EditBox(font, rx, row2Y, 64, 15,
                    Component.translatable("screen.create_brasswire.cam_sequencer.value_hint"));
            valueBox.setMaxLength(CamSequencerData.MAX_SPAN_TEXT_LEN);
            valueBox.setValue(valueBoxText);
            addRenderableWidget(valueBox);
            rx += 66;

            Button setValBtn = addRenderableWidget(Button.builder(
                    Component.translatable("screen.create_brasswire.cam_sequencer.set"),
                    b -> applyValueBoxToSelected()
            ).bounds(rx, row2Y, 26, 16).build());
            setValBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.value_tip")));
            rx += 29;

            trackNameBox = new EditBox(font, rx, row2Y, 54, 15,
                    Component.translatable("screen.create_brasswire.cam_sequencer.track_name_hint"));
            trackNameBox.setMaxLength(CamSequencerData.MAX_TRACK_NAME_LEN);
            trackNameBox.setValue(draft.track(selectedTrack).name());
            trackNameBox.setHint(Component.literal("Out_" + (selectedTrack + 1)));
            trackNameBox.setResponder(v -> draft = draft.withTrackName(selectedTrack, v));
            addRenderableWidget(trackNameBox);
            rx += 58;
            labelBox = null;
        } else {
            labelBox = new EditBox(font, rx, row2Y, 128, 15,
                    Component.translatable("screen.create_brasswire.cam_sequencer.label_hint"));
            labelBox.setMaxLength(40);
            labelBox.setValue(draftLabel);
            labelBox.setHint(Component.translatable("screen.create_brasswire.cam_sequencer.label_hint"));
            addRenderableWidget(labelBox);
            rx += 134;
            valueBox = null;
            trackNameBox = null;
        }

        // 1-slot Brass Punchcard Cartridge controls (right side of Row 2)
        int cardRight = left + PANEL_W - 8;
        Button stampBtn = addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.cam_sequencer.stamp"),
                b -> {
                    sendSaveTimeline();
                    sendCardAction("stamp_card");
                }
        ).bounds(cardRight - 42, row2Y, 42, 16).build());
        stampBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.stamp_tip")));

        Button importBtn = addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.cam_sequencer.load"),
                b -> sendCardAction("import_card")
        ).bounds(cardRight - 84, row2Y, 40, 16).build());
        importBtn.setTooltip(Tooltip.create(Component.translatable("screen.create_brasswire.cam_sequencer.load_tip")));

        Button cardSlotBtn = addRenderableWidget(Button.builder(
                Component.translatable(hasCard
                        ? "screen.create_brasswire.cam_sequencer.eject"
                        : "screen.create_brasswire.cam_sequencer.insert"),
                b -> sendCardAction(hasCard ? "eject_card" : "insert_hand_card")
        ).bounds(cardRight - 134, row2Y, 48, 16).build());
        cardSlotBtn.setTooltip(Tooltip.create(Component.translatable(hasCard
                ? "screen.create_brasswire.cam_sequencer.eject_tip"
                : "screen.create_brasswire.cam_sequencer.insert_tip")));

        // Footer (y = top + 198, h = 18)
        int footY = top + 198;
        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.cam_sequencer.clear_track"),
                b -> {
                    syncTextFieldsToDraft();
                    draft = draft.clearTrack(selectedTrack);
                    selectedStep = -1;
                }
        ).bounds(left + 8, footY, 68, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.cam_sequencer.clear_all"),
                b -> {
                    syncTextFieldsToDraft();
                    draft = draft.clearAllTracks();
                    selectedStep = -1;
                }
        ).bounds(left + 80, footY, 58, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.cam_sequencer.apply"),
                b -> {
                    sendSaveTimeline();
                    onClose();
                }
        ).bounds(left + PANEL_W - 118, footY, 54, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("screen.create_brasswire.cam_sequencer.close"),
                b -> onClose()
        ).bounds(left + PANEL_W - 60, footY, 52, 18).build());
    }

    @Override
    public void tick() {
        super.tick();
        CamSequencerSlotModule mod = getModule();
        if (mod == null) {
            return;
        }
        // Refresh widgets if server cartridge or play/stop state changed
        boolean nowHasCard = mod.hasCartridge();
        CamSequencerData serverData = mod.getData();
        if (!Objects.equals(serverData, lastObservedServerData)) {
            // If server timeline updated externally (e.g., Punchcard import), pull it into draft
            draft = serverData;
            lastObservedServerData = serverData;
            lastObservedHasCard = nowHasCard;
            init();
        } else if (nowHasCard != lastObservedHasCard) {
            lastObservedHasCard = nowHasCard;
            init();
        }
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = panelLeft();
        int top = panelTop();
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);

        // Header title
        graphics.drawString(font, Component.translatable("screen.create_brasswire.cam_sequencer"),
                left + 8, top + 5, 0xFFF5D08A, false);

        renderTimelineGrid(graphics, left, top, mouseX, mouseY);
        renderStatusLine(graphics, left, top);
    }

    private void renderTimelineGrid(GuiGraphics g, int left, int top, int mouseX, int mouseY) {
        int gx = left + GRID_X_OFFSET;
        int gy = top + GRID_Y_OFFSET;
        int cellsX = gx + GUTTER_W;
        int tracksY = gy + RULER_H;

        int visibleTracks = visibleTrackCount();
        int stepCount = draft.stepCount();
        int rowH = TRACKS_AREA_H / visibleTracks;
        int gridTotalH = RULER_H + rowH * visibleTracks;

        // Outer recessed drum frame
        g.fill(gx, gy, gx + GUTTER_W + GRID_W, gy + gridTotalH, 0xFF0E1318);
        g.renderOutline(gx, gy, GUTTER_W + GRID_W, gridTotalH, 0xFF5A482A);

        // Step ruler bar (+ cyan Sustain-Loop bracket when active)
        g.fill(cellsX, gy + 1, cellsX + GRID_W - 1, tracksY, 0xFF1A2029);
        if (draft.hasSustainRegion()) {
            int sx0 = stepToX(cellsX, draft.sustainStartStep(), stepCount);
            int sx1 = stepToX(cellsX, draft.sustainEndStep() + 1, stepCount);
            g.fill(sx0, gy + 1, sx1, tracksY, 0x4422D3EE);
            g.fill(sx0, gy + 1, sx1, gy + 2, 0xFF22D3EE);
            g.fill(sx0, gy + 1, sx0 + 1, tracksY, 0xFF22D3EE);
            g.fill(Math.max(sx0, sx1 - 1), gy + 1, sx1, tracksY, 0xFF22D3EE);
        }
        for (int s = 0; s < stepCount; s++) {
            int cx0 = stepToX(cellsX, s, stepCount);
            if (s % 4 == 0) {
                g.drawString(font, Integer.toString(s + 1), cx0 + 1, gy + 1, 0xFF9AA4B2, false);
            }
        }

        // Rows + spans
        boolean adv = isAdv();
        for (int t = 0; t < visibleTracks; t++) {
            int ry0 = tracksY + t * rowH;
            int ry1 = ry0 + rowH;
            boolean selRow = (t == selectedTrack);

            // Gutter background
            g.fill(gx + 1, ry0, cellsX, ry1, selRow ? 0xFF282E3A : (t % 2 == 0 ? 0xFF161B23 : 0xFF1B2029));
            // Track color accent bar
            int trackColor = TRACK_COLORS[t % TRACK_COLORS.length];
            g.fill(gx + 1, ry0 + 1, gx + 4, ry1 - 1, trackColor);

            CamTrack track = draft.track(t);
            String label = track.name().isEmpty() ? ("Out_" + (t + 1)) : track.name();
            int maxLabelPx = adv ? (GUTTER_W - 36) : (GUTTER_W - 8);
            String clipped = font.plainSubstrByWidth(label, maxLabelPx);
            int textY = ry0 + Math.max(1, (rowH - 8) / 2);
            g.drawString(font, clipped, gx + 6, textY, selRow ? 0xFFFFFFFF : 0xFFD0D6DE, false);

            // [Adv] Per-track [N/T/V/P] TrackKind badge + [S/L/E] interpolation badge
            if (adv) {
                int by0 = ry0 + 1;
                int by1 = ry1 - 1;
                int kx0 = cellsX - 28;
                int kx1 = cellsX - 16;
                int kindFill = switch (track.kind()) {
                    case STRING -> 0xFF164E63;
                    case VEC3 -> 0xFF14532D;
                    case PULSE -> 0xFF581C87;
                    case NUMBER -> 0xFF2D333E;
                };
                int kindText = switch (track.kind()) {
                    case STRING -> 0xFF22D3EE;
                    case VEC3 -> 0xFF34D399;
                    case PULSE -> 0xFFE879F9;
                    case NUMBER -> 0xFFF5D08A;
                };
                g.fill(kx0, by0, kx1, by1, kindFill);
                g.renderOutline(kx0, by0, kx1 - kx0, by1 - by0, kindText);
                g.drawString(font, track.kind().badge(), kx0 + 3, textY, kindText, false);

                int bx0 = cellsX - 14;
                int bx1 = cellsX - 2;
                TrackInterpolation interp = track.interpolation();
                int iFill = interp == TrackInterpolation.SMOOTH ? 0xFF4C2B5A
                        : (interp == TrackInterpolation.LINEAR ? 0xFF1E5A4C : 0xFF2D333E);
                int iOutline = interp == TrackInterpolation.SMOOTH ? 0xFFD492E8
                        : (interp == TrackInterpolation.LINEAR ? 0xFF4BE0B8 : 0xFF647080);
                String iBadge = interp == TrackInterpolation.SMOOTH ? "E"
                        : (interp == TrackInterpolation.LINEAR ? "L" : "S");
                g.fill(bx0, by0, bx1, by1, iFill);
                g.renderOutline(bx0, by0, bx1 - bx0, by1 - by0, iOutline);
                g.drawString(font, iBadge, bx0 + 3, textY, iOutline, false);
            }

            // Beat-grouped step cell backgrounds
            for (int s = 0; s < stepCount; s++) {
                int cx0 = stepToX(cellsX, s, stepCount);
                int cx1 = stepToX(cellsX, s + 1, stepCount);
                boolean beatGroup = ((s / 4) % 2) == 0;
                int cellBg = beatGroup
                        ? (t % 2 == 0 ? 0xFF141A22 : 0xFF181F28)
                        : (t % 2 == 0 ? 0xFF10151C : 0xFF141921);
                g.fill(cx0, ry0, cx1, ry1, cellBg);
                g.fill(cx0, ry0, cx0 + 1, ry1, (s % 4 == 0) ? 0xFF333D4B : 0xFF1F2630);
            }

            // Horizontal row separator
            g.fill(gx + 1, ry1 - 1, cellsX + GRID_W - 1, ry1, 0xFF242B36);

            // Painted spans
            for (CamSpan sp : track.spans()) {
                if (sp.startStep() >= stepCount) {
                    break;
                }
                int clippedEnd = Math.min(sp.endStep(), stepCount - 1);
                int sx0 = stepToX(cellsX, sp.startStep(), stepCount) + 1;
                int sx1 = stepToX(cellsX, clippedEnd + 1, stepCount) - 1;
                if (sx1 <= sx0) {
                    sx1 = sx0 + 1;
                }
                int padY = rowH >= 18 ? 3 : 1;
                int fillCol = sp.isPassThrough() ? 0xFF38BDF8 : trackColor;
                g.fill(sx0, ry0 + padY, sx1, ry1 - padY, fillCol);
                boolean isSelectedSpan = selRow && selectedStep >= 0 && sp.contains(selectedStep);
                g.renderOutline(sx0, ry0 + padY, sx1 - sx0, (ry1 - padY) - (ry0 + padY),
                        isSelectedSpan ? 0xFFFFFFFF : 0x99000000);

                // Show compact typed value inside span if wide enough
                int spanW = sx1 - sx0;
                String valStr = formatSpanPayload(track.kind(), sp);
                boolean showLabel = sp.isPassThrough()
                        || track.kind() == TrackKind.STRING
                        || track.kind() == TrackKind.VEC3
                        || Math.abs(sp.value() - 1.0) > 1e-6
                        || (adv && isSelectedSpan);
                if (spanW >= 18 && showLabel && !valStr.isEmpty()) {
                    String fit = font.plainSubstrByWidth(valStr, spanW - 2);
                    g.drawString(font, fit, sx0 + 2, textY, 0xFF101318, false);
                }
            }

            // Live drag preview highlight
            if (dragging && dragTrack == t && dragStartStep >= 0 && dragCurrentStep >= 0) {
                int lo = Math.min(dragStartStep, dragCurrentStep);
                int hi = Math.max(dragStartStep, dragCurrentStep);
                int dx0 = stepToX(cellsX, lo, stepCount) + 1;
                int dx1 = stepToX(cellsX, hi + 1, stepCount) - 1;
                int previewColor = dragErasing ? 0x88EF4444 : 0x88FFF0A8;
                g.fill(dx0, ry0 + 1, Math.max(dx0 + 1, dx1), ry1 - 1, previewColor);
            }
        }

        // Live server playhead bar
        CamSequencerSlotModule mod = getModule();
        if (mod != null) {
            int activeStep = Math.max(0, Math.min(stepCount - 1, mod.getActiveStep()));
            int px0 = stepToX(cellsX, activeStep, stepCount);
            int px1 = stepToX(cellsX, activeStep + 1, stepCount);
            int pMid = (px0 + px1) / 2;
            int headColor = mod.isRunning() ? 0xCC4ADE80 : 0xCCF59E0B;
            g.fill(px0, tracksY, px1, gy + gridTotalH - 1, mod.isRunning() ? 0x224ADE80 : 0x22F59E0B);
            g.fill(pMid, gy + 1, pMid + 2, gy + gridTotalH - 1, headColor);
        }
    }

    private void renderStatusLine(GuiGraphics g, int left, int top) {
        int sy = top + 181;
        CamSequencerSlotModule mod = getModule();
        StringBuilder sb = new StringBuilder();
        if (selectedTrack >= 0 && selectedTrack < visibleTrackCount() && selectedStep >= 0) {
            CamTrack tr = draft.track(selectedTrack);
            CamSpan sp = tr.spanAt(selectedStep);
            if (sp != null) {
                sb.append("Out_").append(selectedTrack + 1)
                        .append("[").append(tr.kind().badge()).append("] ")
                        .append(sp.startStep() + 1).append("-").append(sp.endStep() + 1)
                        .append(" = ").append(formatSpanPayload(tr.kind(), sp));
            }
        }
        if (sb.length() == 0) {
            sb.append(Component.translatable("screen.create_brasswire.cam_sequencer.drag_hint").getString());
        }
        if (mod != null && mod.hasCartridge()) {
            String cardName = mod.getCartridgeData().cardName();
            if (cardName.isEmpty()) {
                cardName = mod.getCartridgeData().isBlank() ? "Blank Card" : "Punchcard";
            }
            sb.append("  |  Card: ").append(cardName);
        }
        String clipped = font.plainSubstrByWidth(sb.toString(), PANEL_W - 16);
        g.drawString(font, clipped, left + 8, sy, 0xFF9CA3AF, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int left = panelLeft();
        int top = panelTop();
        int gx = left + GRID_X_OFFSET;
        int gy = top + GRID_Y_OFFSET;
        int cellsX = gx + GUTTER_W;
        int tracksY = gy + RULER_H;
        int visibleTracks = visibleTrackCount();
        int rowH = TRACKS_AREA_H / visibleTracks;
        int tracksBottom = tracksY + rowH * visibleTracks;

        if (mouseY >= tracksY && mouseY < tracksBottom) {
            int trackIdx = Math.max(0, Math.min(visibleTracks - 1, (int) ((mouseY - tracksY) / rowH)));
            // Gutter click: select track, or toggle [N/T/V/P] TrackKind / [S/L/E] Interp badges in Adv
            if (mouseX >= gx && mouseX < cellsX) {
                syncTextFieldsToDraft();
                if (isAdv()) {
                    if (mouseX >= cellsX - 15) {
                        draft = draft.withTrackInterpolation(trackIdx, draft.track(trackIdx).interpolation().next());
                    } else if (mouseX >= cellsX - 29) {
                        draft = draft.withTrackKind(trackIdx, draft.track(trackIdx).kind().next());
                    }
                }
                selectedTrack = trackIdx;
                selectedStep = -1;
                if (trackNameBox != null) {
                    trackNameBox.setValue(draft.track(selectedTrack).name());
                    trackNameBox.setHint(Component.literal("Out_" + (selectedTrack + 1)));
                }
                return true;
            }
            // Grid cell click/drag start
            if (mouseX >= cellsX && mouseX < cellsX + GRID_W && (button == 0 || button == 1)) {
                int step = xToStep(cellsX, mouseX, draft.stepCount());
                selectedTrack = trackIdx;
                selectedStep = step;
                if (trackNameBox != null) {
                    trackNameBox.setValue(draft.track(selectedTrack).name());
                    trackNameBox.setHint(Component.literal("Out_" + (selectedTrack + 1)));
                }
                CamTrack tr = draft.track(trackIdx);
                CamSpan existing = tr.spanAt(step);
                if (existing != null && valueBox != null) {
                    valueBoxText = formatSpanPayload(tr.kind(), existing);
                    valueBox.setValue(valueBoxText);
                }
                dragging = true;
                dragErasing = (button == 1);
                dragTrack = trackIdx;
                dragStartStep = step;
                dragCurrentStep = step;
                dragMoved = false;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging && dragTrack >= 0) {
            int cellsX = panelLeft() + GRID_X_OFFSET + GUTTER_W;
            int step = xToStep(cellsX, mouseX, draft.stepCount());
            if (step != dragCurrentStep) {
                dragCurrentStep = step;
                dragMoved = true;
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging && dragTrack >= 0 && dragStartStep >= 0 && dragCurrentStep >= 0) {
            int lo = Math.min(dragStartStep, dragCurrentStep);
            int hi = Math.max(dragStartStep, dragCurrentStep);
            CamTrack tr = draft.track(dragTrack);
            if (dragErasing) {
                draft = draft.eraseSpan(dragTrack, lo, hi);
                selectedStep = -1;
            } else if (!dragMoved && !isAdv()) {
                draft = draft.toggleStep(dragTrack, lo);
            } else if (!dragMoved && isAdv() && tr.spanAt(lo) != null) {
                CamSpan sp = tr.spanAt(lo);
                if (sp != null && valueBox != null) {
                    valueBoxText = formatSpanPayload(tr.kind(), sp);
                    valueBox.setValue(valueBoxText);
                }
            } else if (isAdv()) {
                String raw = valueBox != null ? valueBox.getValue() : valueBoxText;
                CamSpan painted = CamSequencerData.parseSpanPayloadForTrack(tr.kind(), lo, hi, raw);
                draft = draft.paintTypedSpan(dragTrack, painted);
                selectedStep = lo;
            } else {
                draft = draft.paintSpan(dragTrack, lo, hi, 1.0);
                selectedStep = lo;
            }
            dragging = false;
            dragTrack = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (valueBox != null && valueBox.isFocused() && (keyCode == 257 || keyCode == 335)) {
            applyValueBoxToSelected();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void applyValueBoxToSelected() {
        if (valueBox == null) {
            return;
        }
        valueBoxText = valueBox.getValue();
        if (selectedTrack >= 0 && selectedTrack < CamSequencerData.MAX_TRACKS && selectedStep >= 0) {
            CamTrack tr = draft.track(selectedTrack);
            CamSpan template = CamSequencerData.parseSpanPayloadForTrack(tr.kind(), selectedStep, selectedStep, valueBoxText);
            draft = draft.setSpanPayloadAt(selectedTrack, selectedStep, template);
        }
    }

    private static String formatSpanPayload(TrackKind kind, CamSpan sp) {
        if (sp == null) {
            return "";
        }
        if (sp.isPassThrough()) {
            return "@In" + (sp.passInput() + 1);
        }
        return switch (kind) {
            case STRING -> sp.textValue();
            case VEC3 -> formatShortNum(sp.vecValue().x()) + ","
                    + formatShortNum(sp.vecValue().y()) + ","
                    + formatShortNum(sp.vecValue().z());
            case PULSE, NUMBER -> formatShortNum(sp.value());
        };
    }

    private void sendSaveTimeline() {
        syncTextFieldsToDraft();
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", "save_timeline");
        cfg.putString("Label", draftLabel == null ? "" : draftLabel);
        CamSequencerNbt.writeConfigToTag(cfg, draft);
        lastObservedServerData = draft;
        PacketDistributor.sendToServer(new ModuleConfigPayload(be.getBlockPos(), slot, "cam_sequencer", cfg));
    }

    private void sendTransport(String cmd) {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", "transport");
        cfg.putString("Cmd", cmd);
        PacketDistributor.sendToServer(new ModuleConfigPayload(be.getBlockPos(), slot, "cam_sequencer", cfg));
    }

    private void sendCardAction(String action) {
        syncTextFieldsToDraft();
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", action);
        if (draftLabel != null && !draftLabel.isBlank()) {
            cfg.putString("CardName", draftLabel.trim());
        }
        PacketDistributor.sendToServer(new ModuleConfigPayload(be.getBlockPos(), slot, "cam_sequencer", cfg));
    }

    private int visibleTrackCount() {
        return isAdv() ? draft.trackCount() : Math.min(CamSequencerData.SIMPLE_TRACKS, draft.trackCount());
    }

    private static int stepToX(int cellsX, int step, int stepCount) {
        return cellsX + (int) Math.round((step / (double) stepCount) * GRID_W);
    }

    private static int xToStep(int cellsX, double mouseX, int stepCount) {
        double rel = (mouseX - cellsX) / (double) GRID_W;
        int s = (int) Math.floor(rel * stepCount);
        return Math.max(0, Math.min(stepCount - 1, s));
    }

    private static int nextPreset(int[] presets, int current) {
        for (int p : presets) {
            if (p > current) {
                return p;
            }
        }
        return presets[0];
    }

    private static String shortModeLabel(PlaybackMode mode) {
        return switch (mode) {
            case LOOP -> "Loop";
            case ONE_SHOT -> "One-Shot";
            case PING_PONG -> "PingPong";
            case REVERSE -> "Reverse";
        };
    }

    private static String formatShortNum(double v) {
        if (!Double.isFinite(v)) {
            return "0";
        }
        if (Math.abs(v - Math.rint(v)) <= 1e-6 && Math.abs(v) < 1e9) {
            return Long.toString(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}

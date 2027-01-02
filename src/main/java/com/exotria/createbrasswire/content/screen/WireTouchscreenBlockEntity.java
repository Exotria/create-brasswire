package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoPage;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoWidget;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.ButtonAction;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.HitResult;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PanelStyle;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PlacementDepth;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PortBank;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;

import com.exotria.createbrasswire.core.screen.BentoRenderAccess;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.network.TouchscreenStatePayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Event-driven {@link AbstractWireBlockEntity} backing {@link WireTouchscreenBlock}.
 *
 * <p>Uses the shared {@link BentoCanvasLayout} {@code 12 × 12} grid with 4 pages, dynamic port
 * aliasing ({@code Out_1 [Launch]}), 3 labeled edge/rear port banks ({@code Display},
 * {@code Controls}, {@code Bus}) with bank-aware cable snapping, zero idle {@code BlockEntityTicker},
 * and lightweight 5 Hz delta sync via {@link TouchscreenStatePayload}.
 */
public class WireTouchscreenBlockEntity extends AbstractWireBlockEntity
        implements ClipboardCloneable, BentoRenderAccess, ISpannableScreen {

    private static final int MAX_PERSISTED_SCROLLS = 48;

    private CanvasDocument document = BentoCanvasLayout.defaultDocument();
    private List<PortSpec> cachedPorts = buildPorts(document);

    private int activePage = 0;
    private int lastWiredPage = Integer.MIN_VALUE;

    // Multi-block auto-spanning state (solo 1x1 by default)
    private boolean spanSlave = false;
    private int spanWidth = 1;
    private int spanHeight = 1;
    private int spanTileCol = 0;
    private int spanTileRow = 0;
    private BlockPos spanMasterOffset = BlockPos.ZERO;
    private boolean userConfigured = false;

    // Live channel outputs & pulse timers (1..8 stored at index 0..7)
    private final double[] outValues = new double[BentoCanvasLayout.MAX_CHANNELS];
    private final int[] momentaryTicks = new int[BentoCanvasLayout.MAX_CHANNELS];
    private double touchX = 0.5;
    private double touchY = 0.5;
    private int touchPulseTicks = 0;
    private String lastTouchEvent = "";

    // Cached input snapshot synced compactly to clients for zero per-frame formatting
    private final double[] inNumbers = new double[BentoCanvasLayout.MAX_CHANNELS];
    private final String[] inText = new String[BentoCanvasLayout.MAX_CHANNELS];
    private String screenFeed = "";
    private boolean cameraLinked = false;
    private int accentRgb = document.theme().primaryRgb();

    // Per-widget vertical scroll offsets keyed by (pageIndex << 8) | (widgetId & 0xFF)
    private final Map<Integer, Integer> widgetScrollOffsets = new LinkedHashMap<>();

    // Ledger / Sheet Mode runtime state (0-based cursor; -1 = unselected)
    private int ledgerSelectedCol = -1;
    private int ledgerSelectedRow = -1;
    private int ledgerScrollCol = 0;
    private int ledgerScrollRow = 0;
    private int lastWiredRowWindow = Integer.MIN_VALUE;
    private final com.exotria.createbrasswire.core.screen.WireScreenLedger.ReactiveSheetState reactiveLedger =
            new com.exotria.createbrasswire.core.screen.WireScreenLedger.ReactiveSheetState();
    private final WireValue[] ledgerInputScratch =
            new WireValue[com.exotria.createbrasswire.core.screen.WireScreenLedger.MAX_INPUT_CHANNELS];

    private long lastSyncTick = Long.MIN_VALUE;
    private boolean pendingDeferredSync = false;
    private boolean pendingTextSync = false;

    public WireTouchscreenBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_TOUCHSCREEN.get(), pos, state);
        Arrays.fill(inText, "");
        Arrays.fill(ledgerInputScratch, WireValue.ZERO);
        reconcileDocumentFromState(state);
        seedDefaultOutputs();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        reconcileDocumentFromState(state);
    }

    private void reconcileDocumentFromState(BlockState state) {
        if (state == null
                || !state.hasProperty(WireTouchscreenBlock.STYLE)
                || !state.hasProperty(WireTouchscreenBlock.DEPTH)) {
            return;
        }
        this.document = BentoCanvasLayout.reconcileDocumentState(
                this.document,
                state.getValue(WireTouchscreenBlock.STYLE).toModel(),
                state.getValue(WireTouchscreenBlock.DEPTH).toModel()
        );
    }

    private WireValue[] buildLedgerInputs() {
        for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
            ledgerInputScratch[i] = (inText[i] != null && !inText[i].isEmpty())
                    ? WireValue.ofString(inText[i])
                    : WireValue.ofNumber(inNumbers[i]);
        }
        for (int i = BentoCanvasLayout.MAX_CHANNELS; i < ledgerInputScratch.length; i++) {
            ledgerInputScratch[i] = WireValue.ZERO;
        }
        return ledgerInputScratch;
    }

    private boolean syncLedgerOutputsToPorts(com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerSnapshot snap) {
        boolean changed = false;
        WireValue rowVal = WireValue.ofNumber(snap.selectedRow1Based());
        if (!rowVal.equals(getOutputValue("SelectedRow"))) {
            setOutputValue("SelectedRow", rowVal);
            changed = true;
        }
        WireValue colVal = WireValue.ofNumber(snap.selectedCol1Based());
        if (!colVal.equals(getOutputValue("SelectedCol"))) {
            setOutputValue("SelectedCol", colVal);
            changed = true;
        }
        WireValue selVal = snap.selectedValue();
        if (!selVal.equals(getOutputValue("SelectedValue"))) {
            setOutputValue("SelectedValue", selVal);
            changed = true;
        }
        for (int ch = 1; ch <= BentoCanvasLayout.MAX_CHANNELS; ch++) {
            if (!snap.hasOutputBinding(ch)) {
                continue;
            }
            double nextNum = snap.boundOutputValue(ch).asNumber();
            WireValue nextVal = WireValue.ofNumber(nextNum);
            if (Math.abs(outValues[ch - 1] - nextNum) > 1e-9 || !nextVal.equals(getOutputValue("Out_" + ch))) {
                outValues[ch - 1] = nextNum;
                momentaryTicks[ch - 1] = 0;
                setOutputValue("Out_" + ch, nextVal);
                changed = true;
            }
        }
        return changed;
    }

    private void seedDefaultOutputs() {
        for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
            setOutputValue("Out_" + (i + 1), WireValue.ofNumber(outValues[i]));
        }
        setOutputValue("TouchX", WireValue.ofNumber(touchX));
        setOutputValue("TouchY", WireValue.ofNumber(touchY));
        setOutputValue("Touched", WireValue.ofNumber(touchPulseTicks > 0 ? 1.0 : 0.0));
        setOutputValue("ActivePage", WireValue.ofNumber(activePage));
        setOutputValue("TouchEvent", WireValue.ofString(lastTouchEvent));
        setOutputValue("SelectedRow", WireValue.ZERO);
        setOutputValue("SelectedCol", WireValue.ZERO);
        setOutputValue("SelectedValue", WireValue.ZERO);
        syncLedgerOutputsToPorts(getLedgerSnapshot());
    }

    private static List<PortSpec> buildPorts(CanvasDocument doc) {
        boolean hasLedger = doc.hasWidgetOfKind(WidgetKind.LEDGER);
        List<PortSpec> list = new ArrayList<>(28);
        // Simple inputs: In_1..In_4, Page, (RowWindow if Ledger), ScreenFeed
        for (int ch = 1; ch <= 4; ch++) {
            list.add(aliasedPort("In_" + ch, doc.findChannelLabel(ch, false), PortDirection.INPUT, PortType.ANY, WireValue.ZERO, false));
        }
        list.add(PortSpec.numberInput("Page", 0.0));
        if (hasLedger) {
            list.add(PortSpec.numberInput("RowWindow", 0.0));
        }
        list.add(PortSpec.stringInput("ScreenFeed"));

        // Advanced inputs: In_5..In_8, (RowWindow if non-Ledger), CameraRef, Color
        for (int ch = 5; ch <= BentoCanvasLayout.MAX_CHANNELS; ch++) {
            list.add(aliasedPort("In_" + ch, doc.findChannelLabel(ch, false), PortDirection.INPUT, PortType.ANY, WireValue.ZERO, true));
        }
        if (!hasLedger) {
            list.add(PortSpec.numberInput("RowWindow", 0.0).asAdvanced());
        }
        list.add(PortSpec.targetInput("CameraRef").asAdvanced());
        list.add(PortSpec.numberInput("Color", doc.theme().primaryRgb()).asAdvanced());

        // Simple outputs: Out_1..Out_4, TouchX, TouchY, Touched, ActivePage, TouchEvent, (Selected* if Ledger)
        for (int ch = 1; ch <= 4; ch++) {
            list.add(aliasedPort("Out_" + ch, doc.findChannelLabel(ch, true), PortDirection.OUTPUT, PortType.NUMBER, WireValue.ZERO, false));
        }
        list.add(PortSpec.numberOutput("TouchX"));
        list.add(PortSpec.numberOutput("TouchY"));
        list.add(PortSpec.numberOutput("Touched"));
        list.add(PortSpec.numberOutput("ActivePage"));
        list.add(PortSpec.stringOutput("TouchEvent"));
        if (hasLedger) {
            list.add(PortSpec.numberOutput("SelectedRow"));
            list.add(PortSpec.numberOutput("SelectedCol"));
            list.add(PortSpec.anyOutput("SelectedValue"));
        }

        // Advanced outputs: Out_5..Out_8, (Selected* if non-Ledger)
        for (int ch = 5; ch <= BentoCanvasLayout.MAX_CHANNELS; ch++) {
            list.add(aliasedPort("Out_" + ch, doc.findChannelLabel(ch, true), PortDirection.OUTPUT, PortType.NUMBER, WireValue.ZERO, true));
        }
        if (!hasLedger) {
            list.add(PortSpec.numberOutput("SelectedRow").asAdvanced());
            list.add(PortSpec.numberOutput("SelectedCol").asAdvanced());
            list.add(PortSpec.anyOutput("SelectedValue").asAdvanced());
        }
        return List.copyOf(list);
    }

    private static PortSpec aliasedPort(
            String id,
            String label,
            PortDirection dir,
            PortType type,
            WireValue defaultVal,
            boolean advanced
    ) {
        String display = (label != null && !label.isEmpty()) ? id + " [" + label + "]" : id;
        return new PortSpec(id, display, dir, type, defaultVal, advanced);
    }

    // ---- Public getters for Renderer / Screens ----

    public CanvasDocument getDocument() {
        return document;
    }

    public int getActivePage() {
        return activePage;
    }

    public double getOutputChannel(int channel1Based) {
        int idx = BentoCanvasLayout.clampInt(channel1Based - 1, 0, BentoCanvasLayout.MAX_CHANNELS - 1);
        return outValues[idx];
    }

    public double getInputNumber(int channel1Based) {
        int idx = BentoCanvasLayout.clampInt(channel1Based - 1, 0, BentoCanvasLayout.MAX_CHANNELS - 1);
        return inNumbers[idx];
    }

    public String getInputText(int channel1Based) {
        int idx = BentoCanvasLayout.clampInt(channel1Based - 1, 0, BentoCanvasLayout.MAX_CHANNELS - 1);
        return inText[idx] == null ? "" : inText[idx];
    }

    /** Returns the first line of channel text capped at 32 chars so {@code READOUT} stays compact. */
    public String getCompactInputText(int channel1Based) {
        String raw = getInputText(channel1Based);
        if (raw.isEmpty()) {
            return "";
        }
        int nl = raw.indexOf('\n');
        int cr = raw.indexOf('\r');
        int end = raw.length();
        if (nl >= 0 && nl < end) end = nl;
        if (cr >= 0 && cr < end) end = cr;
        String first = raw.substring(0, end);
        return first.length() > 32 ? first.substring(0, 29) + "..." : first;
    }

    /** Returns full channel text for {@code TEXT_BOX}, falling back to {@code ScreenFeed} if empty. */
    public String resolveTextBoxContent(BentoWidget widget) {
        if (widget == null) {
            return "";
        }
        String chText = getInputText(widget.channel());
        return chText.isEmpty() ? getScreenFeed() : chText;
    }

    public int getWidgetScrollOffset(int pageIndex, int widgetId) {
        return widgetScrollOffsets.getOrDefault(scrollKey(pageIndex, widgetId), 0);
    }

    private static int scrollKey(int pageIndex, int widgetId) {
        return (BentoCanvasLayout.clampInt(pageIndex, 0, BentoCanvasLayout.MAX_PAGES - 1) << 8) | (widgetId & 0xFF);
    }

    private int scrollWidgetBy(int pageIndex, BentoWidget widget, String content, int deltaLines) {
        int cols = BentoCanvasLayout.estimateCharsPerLine(widget.w(), 0.58, spanWidth, spanHeight, document.scaleMode());
        List<String> wrapped = BentoCanvasLayout.wrapText(content, cols);
        boolean hasHeader = !widget.label().isEmpty() && widget.h() >= 2;
        int visible = BentoCanvasLayout.estimateVisibleLines(widget.h(), hasHeader, 6.8, spanWidth, spanHeight, document.scaleMode());
        int key = scrollKey(pageIndex, widget.id());
        int current = widgetScrollOffsets.getOrDefault(key, 0);
        int next = BentoCanvasLayout.clampScrollOffset(current + deltaLines, wrapped.size(), visible);
        if (next == 0) {
            widgetScrollOffsets.remove(key);
        } else {
            widgetScrollOffsets.put(key, next);
        }
        return next;
    }

    public String getScreenFeed() {
        return screenFeed == null ? "" : screenFeed;
    }

    public boolean isCameraLinked() {
        return cameraLinked;
    }

    public int getAccentRgb() {
        return accentRgb;
    }

    public double getTouchX() {
        return touchX;
    }

    public double getTouchY() {
        return touchY;
    }

    public boolean isTouchPulsing() {
        return touchPulseTicks > 0;
    }

    public List<String> getTerminalLines() {
        if (screenFeed == null || screenFeed.isEmpty()) {
            return List.of();
        }
        String[] raw = screenFeed.split("\\r?\\n");
        List<String> lines = new ArrayList<>(Math.min(raw.length, 16));
        for (int i = 0; i < raw.length && i < 16; i++) {
            lines.add(raw[i]);
        }
        return lines;
    }

    @Override
    public com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerSnapshot getLedgerSnapshot() {
        return reactiveLedger.evaluateIfDirty(document.ledger(), buildLedgerInputs(), ledgerSelectedCol, ledgerSelectedRow);
    }

    @Override
    public int getLedgerScrollCol() {
        return ledgerScrollCol;
    }

    @Override
    public int getLedgerScrollRow() {
        return ledgerScrollRow;
    }

    public int getLedgerSelectedCol() {
        return ledgerSelectedCol;
    }

    public int getLedgerSelectedRow() {
        return ledgerSelectedRow;
    }

    public com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerViewportMetrics computeLedgerViewport(BentoWidget widget) {
        com.exotria.createbrasswire.core.screen.ScreenSpanLayout.VirtualCanvasRect rect =
                com.exotria.createbrasswire.core.screen.ScreenSpanLayout.computeVirtualCanvasRect(
                        spanWidth, spanHeight, 0, 0, document.scaleMode()
                );
        float cellW = rect.activeW() / BentoCanvasLayout.GRID_SIZE;
        float cellH = rect.activeH() / BentoCanvasLayout.GRID_SIZE;
        float ww = Math.max(4.0f, widget.w() * cellW - 2.0f);
        float wh = Math.max(4.0f, widget.h() * cellH - 2.0f);
        com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerDocument ledger = document.ledger();
        return com.exotria.createbrasswire.core.screen.WireScreenLedger.computeViewport(
                ww, wh, ledger.cols(), ledger.rows(), ledger.showHeaders(), ledgerScrollCol, ledgerScrollRow
        );
    }

    @Nullable
    private BentoWidget findFirstLedgerWidget() {
        for (BentoWidget w : document.page(activePage).widgets()) {
            if (w.kind() == WidgetKind.LEDGER) {
                return w;
            }
        }
        for (BentoPage p : document.pages()) {
            for (BentoWidget w : p.widgets()) {
                if (w.kind() == WidgetKind.LEDGER) {
                    return w;
                }
            }
        }
        return null;
    }

    @Override
    public List<PortSpec> getPorts() {
        return cachedPorts;
    }

    // ---- Interaction ----

    public void handleSurfaceClick(double localX, double localY, double localZ, Player player) {
        WireTouchscreenBlockEntity master = resolveSpanMaster();
        master.handleSpannedSurfaceClick(spanTileCol, spanTileRow, localX, localY, localZ, player);
    }

    public void handleSpannedSurfaceClick(
            int tileCol,
            int tileRow,
            double localX,
            double localY,
            double localZ,
            Player player
    ) {
        BlockState state = getBlockState();
        double[] uv = com.exotria.createbrasswire.core.screen.ScreenSpanLayout.projectSpannedHitToCanvasUv(
                WireTouchscreenBlock.toMountFace(state.getValue(AbstractWireBlock.FACE)),
                WireTouchscreenBlock.toMountFacing(state.getValue(AbstractWireBlock.FACING)),
                tileCol,
                tileRow,
                spanWidth,
                spanHeight,
                document.scaleMode(),
                localX, localY, localZ
        );
        if (uv == null) {
            return;
        }
        HitResult hr = BentoCanvasLayout.hitTest(document.page(activePage), uv[0], uv[1]);
        if (hr == null) {
            return;
        }
        handleWidgetInteraction(activePage, hr.widget().id(), hr.localU(), hr.localV(), player);
    }

    public void handleWidgetInteraction(int pageIndex, int widgetId, double localU, double localV, @Nullable Player player) {
        handleWidgetInteraction(pageIndex, widgetId, localU, localV, player, false);
    }

    public void handleWidgetInteraction(
            int pageIndex,
            int widgetId,
            double localU,
            double localV,
            @Nullable Player player,
            boolean fromFocus
    ) {
        if (level == null || level.isClientSide) {
            return;
        }
        int safePage = BentoCanvasLayout.clampInt(pageIndex, 0, BentoCanvasLayout.MAX_PAGES - 1);
        BentoPage page = document.page(safePage);
        BentoWidget widget = page.findById(widgetId);
        if (widget == null) {
            return;
        }
        if (widget.kind() == WidgetKind.FOCUS_BUTTON || widget.kind() == WidgetKind.CAMERA_LINK) {
            // Player-local focus action never mutates server outputs
            return;
        }

        double u = BentoCanvasLayout.clamp01(localU);
        double v = BentoCanvasLayout.clamp01(localV);
        int chIdx = widget.channel() - 1;
        double eventValue = 1.0;
        boolean outputsChanged = false;
        boolean docMutated = false;

        switch (widget.kind()) {
            case BUTTON -> {
                if (widget.action() == ButtonAction.GO_TO_PAGE) {
                    int target = BentoCanvasLayout.clampInt(widget.targetPage(), 0, BentoCanvasLayout.MAX_PAGES - 1);
                    if (target != activePage) {
                        activePage = target;
                        setOutputValue("ActivePage", WireValue.ofNumber(activePage));
                        outputsChanged = true;
                    }
                    eventValue = activePage;
                } else if (widget.action() == ButtonAction.TOGGLE) {
                    double next = outValues[chIdx] >= (widget.minValue() + widget.maxValue()) * 0.5
                            ? widget.minValue()
                            : widget.maxValue();
                    outValues[chIdx] = next;
                    momentaryTicks[chIdx] = 0;
                    setOutputValue("Out_" + widget.channel(), WireValue.ofNumber(next));
                    eventValue = next;
                    outputsChanged = true;
                } else {
                    outValues[chIdx] = widget.maxValue();
                    momentaryTicks[chIdx] = BentoCanvasLayout.TOUCH_PULSE_TICKS;
                    setOutputValue("Out_" + widget.channel(), WireValue.ofNumber(widget.maxValue()));
                    eventValue = widget.maxValue();
                    outputsChanged = true;
                }
            }
            case SLIDER -> {
                double val = BentoCanvasLayout.computeSliderValue(widget, u, v);
                outValues[chIdx] = val;
                momentaryTicks[chIdx] = 0;
                setOutputValue("Out_" + widget.channel(), WireValue.ofNumber(val));
                eventValue = val;
                outputsChanged = true;
            }
            case XY_PAD -> {
                touchX = u;
                touchY = 1.0 - v;
                setOutputValue("TouchX", WireValue.ofNumber(touchX));
                setOutputValue("TouchY", WireValue.ofNumber(touchY));
                eventValue = u;
                outputsChanged = true;
            }
            case TERMINAL -> {
                int scrollDelta = BentoCanvasLayout.classifyTerminalScrollDelta(u, v);
                if (scrollDelta != 0) {
                    scrollWidgetBy(safePage, widget, getScreenFeed(), scrollDelta * 2);
                    if (player != null) {
                        level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.25f, 1.15f);
                    }
                    setChanged();
                    sendLiveSyncImmediate(false);
                    return;
                }
                int cols = BentoCanvasLayout.estimateCharsPerLine(widget.w(), 0.58, spanWidth, spanHeight, document.scaleMode());
                List<String> wrapped = BentoCanvasLayout.wrapText(getScreenFeed(), cols);
                boolean hasHeader = !widget.label().isEmpty() && widget.h() >= 2;
                int visibleLines = BentoCanvasLayout.estimateVisibleLines(widget.h(), hasHeader, 6.8, spanWidth, spanHeight, document.scaleMode());
                int scroll = getWidgetScrollOffset(safePage, widget.id());
                int row = BentoCanvasLayout.computeTerminalRow(v, scroll, visibleLines, Math.max(1, wrapped.size()));
                outValues[chIdx] = row;
                setOutputValue("Out_" + widget.channel(), WireValue.ofNumber(row));
                eventValue = row;
                outputsChanged = true;
            }
            case TEXT_BOX -> {
                // Read-only display scroll: never fires Touched=1 or overwrites TouchX/TouchY on the control bus
                int delta = BentoCanvasLayout.classifyTextBoxScrollDelta(u, v);
                if (delta != 0) {
                    scrollWidgetBy(safePage, widget, resolveTextBoxContent(widget), delta * 2);
                    if (player != null) {
                        level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.25f, 1.15f);
                    }
                    setChanged();
                    sendLiveSyncImmediate(false);
                }
                return;
            }
            case LEDGER -> {
                var vp = computeLedgerViewport(widget);
                var hit = com.exotria.createbrasswire.core.screen.WireScreenLedger.hitTestTouch(vp, u, v);
                switch (hit.kind()) {
                    case SCROLL_UP, SCROLL_DOWN -> {
                        int delta = hit.kind() == com.exotria.createbrasswire.core.screen.WireScreenLedger.TouchHitKind.SCROLL_UP ? -1 : 1;
                        ledgerScrollRow = BentoCanvasLayout.clampInt(
                                vp.scrollRow() + delta, 0, Math.max(0, vp.totalRows() - vp.visibleRows()));
                        if (player != null) {
                            level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.25f, 1.15f);
                        }
                        setChanged();
                        sendLiveSyncImmediate(false);
                        return;
                    }
                    case SCROLL_LEFT, SCROLL_RIGHT -> {
                        int delta = hit.kind() == com.exotria.createbrasswire.core.screen.WireScreenLedger.TouchHitKind.SCROLL_LEFT ? -1 : 1;
                        ledgerScrollCol = BentoCanvasLayout.clampInt(
                                vp.scrollCol() + delta, 0, Math.max(0, vp.totalCols() - vp.visibleCols()));
                        if (player != null) {
                            level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.25f, 1.15f);
                        }
                        setChanged();
                        sendLiveSyncImmediate(false);
                        return;
                    }
                    case HEADER_OR_NONE -> {
                        return;
                    }
                    case CELL -> {
                        boolean wasSelected = (hit.col() == ledgerSelectedCol && hit.row() == ledgerSelectedRow);
                        ledgerSelectedCol = hit.col();
                        ledgerSelectedRow = hit.row();
                        if (document.ledger().cellSpec(hit.col(), hit.row()).checkbox() && (!fromFocus || wasSelected)) {
                            this.document = document.withLedger(document.ledger().toggleCheckboxAt(hit.col(), hit.row()));
                            this.userConfigured = true;
                            docMutated = true;
                        }
                        var snap = getLedgerSnapshot();
                        outputsChanged = syncLedgerOutputsToPorts(snap);
                        eventValue = snap.selectedValue().asNumber();
                    }
                }
            }
            default -> {
                // Display widgets emit only TouchX/TouchY/Touched/TouchEvent below
                eventValue = 0.0;
            }
        }

        touchX = u;
        touchY = 1.0 - v;
        touchPulseTicks = BentoCanvasLayout.TOUCH_PULSE_TICKS;
        lastTouchEvent = BentoCanvasLayout.formatTouchEvent(safePage, widget, eventValue, u, v);
        setOutputValue("TouchX", WireValue.ofNumber(touchX));
        setOutputValue("TouchY", WireValue.ofNumber(touchY));
        setOutputValue("Touched", WireValue.ofNumber(1.0));
        setOutputValue("TouchEvent", WireValue.ofString(lastTouchEvent));

        if (player != null) {
            level.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.35f, outputsChanged ? 1.25f : 1.0f);
        }

        requestActiveTick();
        markDirtyAndSchedule(0);
        if (docMutated) {
            syncLayoutImmediate();
        } else {
            sendLiveSyncImmediate(false);
        }
    }

    @Override
    public boolean onScheduledActiveTick() {
        if (level == null || level.isClientSide || isRemoved()) {
            return false;
        }
        boolean changed = false;
        boolean keepTicking = false;

        if (touchPulseTicks > 0) {
            touchPulseTicks--;
            if (touchPulseTicks == 0) {
                setOutputValue("Touched", WireValue.ofNumber(0.0));
                changed = true;
            } else {
                keepTicking = true;
            }
        }

        for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
            if (momentaryTicks[i] > 0) {
                momentaryTicks[i]--;
                if (momentaryTicks[i] == 0) {
                    double offVal = findButtonOffValue(i + 1);
                    outValues[i] = offVal;
                    setOutputValue("Out_" + (i + 1), WireValue.ofNumber(offVal));
                    changed = true;
                } else {
                    keepTicking = true;
                }
            }
        }

        if (changed) {
            markDirtyAndSchedule(0);
            requestRateLimitedLiveSync(false);
        }

        if (pendingDeferredSync) {
            int minInterval = minSyncIntervalTicks();
            long now = level.getGameTime();
            if (lastSyncTick == Long.MIN_VALUE || now - lastSyncTick >= minInterval) {
                flushLiveSyncPacket(now, pendingTextSync);
            } else {
                keepTicking = true;
            }
        }

        return keepTicking;
    }

    private double findButtonOffValue(int channel1Based) {
        for (BentoPage page : document.pages()) {
            for (BentoWidget w : page.widgets()) {
                if (w.kind() == WidgetKind.BUTTON && w.channel() == channel1Based && w.action() == ButtonAction.MOMENTARY) {
                    return w.minValue();
                }
            }
        }
        return 0.0;
    }

    // ---- Graph Evaluation ----

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean visualChanged = false;
        boolean stringsChanged = false;
        boolean pageOutputChanged = false;

        for (int ch = 1; ch <= BentoCanvasLayout.MAX_CHANNELS; ch++) {
            WireValue v = context.getInput("In_" + ch);
            double num = v == null ? 0.0 : v.asNumber();
            String str = extractChannelDisplayText(v);
            boolean textDiff = !str.equals(inText[ch - 1]);
            if (Math.abs(inNumbers[ch - 1] - num) > 1e-6 || textDiff) {
                inNumbers[ch - 1] = num;
                if (textDiff) {
                    inText[ch - 1] = str;
                    stringsChanged = true;
                }
                visualChanged = true;
            }
        }

        boolean feedConnected = context.isConnected("ScreenFeed");
        String feed = feedConnected && context.getInput("ScreenFeed") != null
                ? context.getInput("ScreenFeed").asString()
                : "";
        if (feed.length() > BentoCanvasLayout.MAX_TEXT_BOX_CHARS) {
            feed = feed.substring(0, BentoCanvasLayout.MAX_TEXT_BOX_CHARS);
        }
        if (!feed.equals(screenFeed)) {
            screenFeed = feed;
            stringsChanged = true;
            visualChanged = true;
        }

        boolean cam = context.isConnected("CameraRef") && context.getInput("CameraRef") != null
                && context.getInput("CameraRef").asTarget().kind() != com.exotria.createbrasswire.core.value.TargetRef.Kind.NONE;
        if (cam != cameraLinked) {
            cameraLinked = cam;
            visualChanged = true;
        }

        int nextAccent = document.theme().primaryRgb();
        if (context.isConnected("Color") && context.getInput("Color") != null) {
            nextAccent = ((int) Math.round(context.getInput("Color").asNumber())) & 0xFFFFFF;
        }
        if (nextAccent != accentRgb) {
            accentRgb = nextAccent;
            visualChanged = true;
        }

        boolean pageConnected = context.isConnected("Page");
        double wiredPage = pageConnected && context.getInput("Page") != null
                ? context.getInput("Page").asNumber()
                : 0.0;
        int resolvedPage = BentoCanvasLayout.resolveActivePage(
                activePage,
                pageConnected,
                wiredPage,
                lastWiredPage,
                document.lockPageToWire()
        );
        if (pageConnected) {
            lastWiredPage = BentoCanvasLayout.clampInt((int) Math.floor(wiredPage + 0.5), 0, BentoCanvasLayout.MAX_PAGES - 1);
        } else {
            lastWiredPage = Integer.MIN_VALUE;
        }
        if (resolvedPage != activePage) {
            activePage = resolvedPage;
            setOutputValue("ActivePage", WireValue.ofNumber(activePage));
            visualChanged = true;
            pageOutputChanged = true;
        }

        boolean hasLedger = document.hasWidgetOfKind(WidgetKind.LEDGER);
        if (hasLedger) {
            boolean rwConn = context.isConnected("RowWindow");
            double rwVal = rwConn && context.getInput("RowWindow") != null
                    ? context.getInput("RowWindow").asNumber()
                    : 0.0;
            BentoWidget ledgerWidget = findFirstLedgerWidget();
            int visRows = ledgerWidget != null ? computeLedgerViewport(ledgerWidget).visibleRows() : document.ledger().rows();
            int nextScrollRow = com.exotria.createbrasswire.core.screen.WireScreenLedger.resolveRowWindow(
                    ledgerScrollRow, rwConn, rwVal, lastWiredRowWindow, document.ledger().rows(), visRows
            );
            lastWiredRowWindow = rwConn ? (int) Math.floor(rwVal + 0.5) : Integer.MIN_VALUE;
            if (nextScrollRow != ledgerScrollRow) {
                ledgerScrollRow = nextScrollRow;
                visualChanged = true;
            }
        }

        boolean ledgerOutChanged = false;
        if (hasLedger || !document.ledger().equals(com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerDocument.DEFAULT)) {
            ledgerOutChanged = syncLedgerOutputsToPorts(getLedgerSnapshot());
            if (ledgerOutChanged) {
                visualChanged = true;
            }
        }

        if (visualChanged) {
            setChanged();
            requestRateLimitedLiveSync(stringsChanged);
        }
        return pageOutputChanged || ledgerOutChanged;
    }

    /**
     * Extracts non-numeric channel text for {@code READOUT} and {@code TEXT_BOX}.
     * Pure {@link PortType#NUMBER} values stay empty here because {@code inNumbers[ch]} is already
     * synced as a primitive {@code double}—avoiding per-tick UTF-8 string churn on numeric telemetry.
     */
    private static String extractChannelDisplayText(@Nullable WireValue v) {
        if (v == null || v.type() == PortType.NUMBER) {
            return "";
        }
        if (v.type() == PortType.STRING) {
            return WireValue.truncateString(v.asString(), BentoCanvasLayout.MAX_TEXT_BOX_CHARS);
        }
        if (v.type() == PortType.LOG_BUFFER) {
            List<LogBuffer.LogEntry> entries = v.asLogBuffer().entries();
            if (entries.isEmpty()) {
                return "";
            }
            int start = Math.max(0, entries.size() - 24);
            StringBuilder sb = new StringBuilder();
            for (int i = start; i < entries.size(); i++) {
                LogBuffer.LogEntry e = entries.get(i);
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                if (e.severity() == LogBuffer.SEVERITY_CRIT) {
                    sb.append("[!] ");
                } else if (e.severity() == LogBuffer.SEVERITY_WARN) {
                    sb.append("[W] ");
                }
                sb.append(e.message());
                if (sb.length() >= BentoCanvasLayout.MAX_TEXT_BOX_CHARS) {
                    break;
                }
            }
            return WireValue.truncateString(sb.toString(), BentoCanvasLayout.MAX_TEXT_BOX_CHARS);
        }
        return v.formatCompact();
    }

    // ---- Config & BlockState ----

    public void applyDocument(CanvasDocument nextDoc) {
        if (nextDoc == null) {
            return;
        }
        BlockState oldState = getBlockState();
        PlacementDepth oldDepth = getSpanDepth();
        List<BlockPos> prevTouchSiblings = List.of();
        if (level instanceof ServerLevel sl && (spanWidth > 1 || spanHeight > 1) && !spanSlave
                && ScreenSpanManager.hasOrientationProps(oldState)) {
            com.exotria.createbrasswire.core.screen.ScreenSpanLayout.PlaneBasis basis =
                    com.exotria.createbrasswire.core.screen.ScreenSpanLayout.PlaneBasis.forOrientation(
                            WireTouchscreenBlock.toMountFace(oldState.getValue(AbstractWireBlock.FACE)),
                            WireTouchscreenBlock.toMountFacing(oldState.getValue(AbstractWireBlock.FACING))
                    );
            prevTouchSiblings = new ArrayList<>();
            for (int r = 0; r < spanHeight; r++) {
                for (int c = 0; c < spanWidth; c++) {
                    if (c == spanTileCol && r == spanTileRow) {
                        continue;
                    }
                    int[] d = basis.offsetBlocks(c - spanTileCol, r - spanTileRow);
                    BlockPos sp = worldPosition.offset(d[0], d[1], d[2]);
                    if (level.isLoaded(sp) && level.getBlockEntity(sp) instanceof WireTouchscreenBlockEntity sibling
                            && sibling.isSpanSlave()
                            && ScreenSpanManager.resolveMasterPos(sp, sibling.spanSlave, sibling.spanMasterOffset).equals(worldPosition)) {
                        prevTouchSiblings.add(sp);
                    }
                }
            }
        }

        this.document = nextDoc;
        this.userConfigured = true;
        this.customLabel = nextDoc.title();
        this.cachedPorts = buildPorts(nextDoc);
        this.accentRgb = nextDoc.theme().primaryRgb();
        this.widgetScrollOffsets.clear();
        var nextLedger = nextDoc.ledger();
        if (ledgerSelectedCol >= nextLedger.cols()) {
            ledgerSelectedCol = -1;
        }
        if (ledgerSelectedRow >= nextLedger.rows()) {
            ledgerSelectedRow = -1;
        }
        ledgerScrollCol = BentoCanvasLayout.clampInt(ledgerScrollCol, 0, Math.max(0, nextLedger.cols() - 1));
        ledgerScrollRow = BentoCanvasLayout.clampInt(ledgerScrollRow, 0, Math.max(0, nextLedger.rows() - 1));
        syncLedgerOutputsToPorts(getLedgerSnapshot());
        invalidateWireCapability();

        boolean depthChanged = nextDoc.depth() != oldDepth;
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            if (state.hasProperty(WireTouchscreenBlock.STYLE) && state.hasProperty(WireTouchscreenBlock.DEPTH)) {
                WireTouchscreenBlock.StyleProp styleProp = WireTouchscreenBlock.StyleProp.fromModel(nextDoc.style());
                WireTouchscreenBlock.DepthProp depthProp = WireTouchscreenBlock.DepthProp.fromModel(nextDoc.depth());
                BlockState nextState = state
                        .setValue(WireTouchscreenBlock.STYLE, styleProp)
                        .setValue(WireTouchscreenBlock.DEPTH, depthProp);
                if (!nextState.equals(state)) {
                    level.setBlock(worldPosition, nextState, Block.UPDATE_CLIENTS);
                }
                for (BlockPos sp : prevTouchSiblings) {
                    if (level.isLoaded(sp) && level.getBlockEntity(sp) instanceof WireTouchscreenBlockEntity sibling) {
                        sibling.document = sibling.document.withStyle(nextDoc.style()).withDepth(nextDoc.depth());
                        BlockState sibState = sibling.getBlockState();
                        if (sibState.hasProperty(WireTouchscreenBlock.STYLE) && sibState.hasProperty(WireTouchscreenBlock.DEPTH)) {
                            BlockState nextSib = sibState
                                    .setValue(WireTouchscreenBlock.STYLE, styleProp)
                                    .setValue(WireTouchscreenBlock.DEPTH, depthProp);
                            if (!nextSib.equals(sibState)) {
                                level.setBlock(sp, nextSib, Block.UPDATE_CLIENTS);
                            }
                        }
                        sibling.syncLayoutImmediate();
                    }
                }
            }
        }
        markDirtyAndSchedule(0);
        syncLayoutImmediate();
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
            if (depthChanged) {
                ScreenSpanManager.recomputeNeighbors(sl, worldPosition, oldState);
            }
        }
    }

    public void applyClientConfig(CompoundTag tag, ServerPlayer player) {
        CanvasDocument nextDoc = BentoCanvasNbt.readDocument(tag);
        applyDocument(nextDoc);
    }

    public void applyClientLedgerEdit(CompoundTag cfg, ServerPlayer player) {
        if (cfg == null || level == null || level.isClientSide) {
            return;
        }
        WireTouchscreenBlockEntity master = resolveSpanMaster();
        if (master != this) {
            master.applyClientLedgerEdit(cfg, player);
            return;
        }
        var curLedger = document.ledger();
        int col = cfg.getInt("Col");
        int row = cfg.getInt("Row");
        if (col < 0 || col >= curLedger.cols() || row < 0 || row >= curLedger.rows()) {
            return;
        }
        var nextLedger = curLedger;
        switch (cfg.getString("Op")) {
            case "cell" -> nextLedger = curLedger.withCellEdit(col, row, cfg.getString("Val"));
            case "toggle_cb" -> nextLedger = curLedger.cellSpec(col, row).checkbox()
                    ? curLedger.toggleCheckboxAt(col, row)
                    : curLedger.withCheckbox(col, row, true);
            case "bind_out" -> {
                int existing = curLedger.boundOutputChannel(col, row);
                if (existing >= 1 && existing <= BentoCanvasLayout.MAX_CHANNELS) {
                    nextLedger = nextLedger.withOutputBinding(existing, null);
                }
                int outCh = cfg.getInt("OutCh");
                if (outCh >= 1 && outCh <= BentoCanvasLayout.MAX_CHANNELS) {
                    nextLedger = nextLedger.withOutputBinding(
                            outCh, new com.exotria.createbrasswire.core.screen.WireScreenLedger.CellRef(col, row)
                    );
                }
            }
            default -> {
                return;
            }
        }
        this.ledgerSelectedCol = col;
        this.ledgerSelectedRow = row;
        if (!nextLedger.equals(curLedger)) {
            this.document = document.withLedger(nextLedger);
            this.userConfigured = true;
            this.cachedPorts = buildPorts(this.document);
            invalidateWireCapability();
        }
        syncLedgerOutputsToPorts(getLedgerSnapshot());
        markDirtyAndSchedule(0);
        syncLayoutImmediate();
    }

    public void applyClientLiveState(TouchscreenStatePayload payload) {
        if (payload == null) {
            return;
        }
        this.activePage = BentoCanvasLayout.clampInt(payload.activePage(), 0, BentoCanvasLayout.MAX_PAGES - 1);
        this.accentRgb = payload.accentRgb() & 0xFFFFFF;
        this.cameraLinked = payload.cameraLinked();
        this.touchX = BentoCanvasLayout.clamp01(payload.touchX());
        this.touchY = BentoCanvasLayout.clamp01(payload.touchY());
        this.touchPulseTicks = payload.touchPulsing() ? 1 : 0;
        System.arraycopy(payload.outValues(), 0, this.outValues, 0, BentoCanvasLayout.MAX_CHANNELS);
        System.arraycopy(payload.inNumbers(), 0, this.inNumbers, 0, BentoCanvasLayout.MAX_CHANNELS);
        if (payload.includeStrings()) {
            String[] pt = payload.inText();
            for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                this.inText[i] = (pt != null && i < pt.length && pt[i] != null) ? pt[i] : "";
            }
            this.screenFeed = payload.screenFeed() == null ? "" : payload.screenFeed();
        }
        this.widgetScrollOffsets.clear();
        int[] sKeys = payload.scrollKeys();
        int[] sVals = payload.scrollValues();
        int count = Math.min(sKeys.length, sVals.length);
        for (int i = 0; i < count; i++) {
            if (sVals[i] > 0) {
                this.widgetScrollOffsets.put(sKeys[i], sVals[i]);
            }
        }
        this.ledgerSelectedCol = payload.ledgerSelectedCol();
        this.ledgerSelectedRow = payload.ledgerSelectedRow();
        this.ledgerScrollCol = payload.ledgerScrollCol();
        this.ledgerScrollRow = payload.ledgerScrollRow();
    }

    // ---- Port Banks & Anchors ----

    private PortBank resolveHitPortBank(double localX, double localY, double localZ) {
        BlockState state = getBlockState();
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return PortBank.ALL;
        }
        double[] uv = BentoCanvasLayout.projectHitToFaceUv(
                WireTouchscreenBlock.toMountFace(state.getValue(AbstractWireBlock.FACE)),
                WireTouchscreenBlock.toMountFacing(state.getValue(AbstractWireBlock.FACING)),
                localX, localY, localZ
        );
        return uv == null ? PortBank.ALL : BentoCanvasLayout.classifyPortBank(uv[0], uv[1]);
    }

    @Nullable
    @Override
    public String getHitPortBankLabel(int slot, double localX, double localY, double localZ) {
        PortBank bank = resolveHitPortBank(localX, localY, localZ);
        return bank == PortBank.ALL ? null : bank.displayName();
    }

    @Nullable
    @Override
    public List<PortSpec> filterPortsForHitLocation(int slot, double localX, double localY, double localZ) {
        PortBank bank = resolveHitPortBank(localX, localY, localZ);
        if (bank == PortBank.ALL) {
            return null;
        }
        List<PortSpec> filtered = new ArrayList<>();
        for (PortSpec spec : cachedPorts) {
            if (BentoCanvasLayout.portBelongsToBank(spec.id(), bank)) {
                filtered.add(spec);
            }
        }
        return filtered.isEmpty() ? null : List.copyOf(filtered);
    }

    @Override
    public Vec3 getWireAnchorLocal(int slot) {
        BlockState state = getBlockState();
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return new Vec3(0.5, 0.5, 0.5);
        }
        double d = document.depth().midDepthNormalized();
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return new Vec3(0.5, d, 0.5);
        if (face == AttachFace.CEILING) return new Vec3(0.5, 1.0 - d, 0.5);
        return switch (state.getValue(AbstractWireBlock.FACING)) {
            case NORTH -> new Vec3(0.5, 0.5, 1.0 - d);
            case SOUTH -> new Vec3(0.5, 0.5, d);
            case WEST -> new Vec3(1.0 - d, 0.5, 0.5);
            default -> new Vec3(d, 0.5, 0.5);
        };
    }

    @Override
    public Vec3d computeSmartEdgeAnchor(
            int slot,
            String portId,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        BlockState state = getBlockState();
        if (state.hasProperty(AbstractWireBlock.FACE) && state.hasProperty(AbstractWireBlock.FACING)) {
            PortBank bank = BentoCanvasLayout.primaryBankForPort(portId);
            if (bank != PortBank.ALL) {
                return BentoCanvasLayout.computePortBankAnchor(
                        WireTouchscreenBlock.toMountFace(state.getValue(AbstractWireBlock.FACE)),
                        WireTouchscreenBlock.toMountFacing(state.getValue(AbstractWireBlock.FACING)),
                        document.depth(),
                        bank,
                        targetRelToBlock,
                        existingAnchors
                );
            }
        }
        return computeSmartEdgeAnchor(slot, targetRelToBlock, existingAnchors);
    }

    @Override
    public Vec3d computeSmartEdgeAnchor(int slot, Vec3d targetRelToBlock, List<Vec3d> existingAnchors) {
        Vec3d base = WireScreenBlockEntity.computeClosestBezelAnchor(getBlockState(), targetRelToBlock, existingAnchors);
        BlockState state = getBlockState();
        if (!state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return base;
        }
        double shift = document.depth().midDepthNormalized() - PlacementDepth.BACK.midDepthNormalized();
        if (Math.abs(shift) < 1e-4) {
            return base;
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return new Vec3d(base.x(), clamp01(base.y() + shift), base.z());
        if (face == AttachFace.CEILING) return new Vec3d(base.x(), clamp01(base.y() - shift), base.z());
        return switch (state.getValue(AbstractWireBlock.FACING)) {
            case NORTH -> new Vec3d(base.x(), base.y(), clamp01(base.z() - shift));
            case SOUTH -> new Vec3d(base.x(), base.y(), clamp01(base.z() + shift));
            case WEST -> new Vec3d(clamp01(base.x() - shift), base.y(), base.z());
            default -> new Vec3d(clamp01(base.x() + shift), base.y(), base.z());
        };
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    @Override
    public SlotVisual getSlotVisual(int slot) {
        if (slot != 0) {
            return SlotVisual.EMPTY;
        }
        WireTouchscreenBlockEntity master = spanSlave ? resolveSpanMaster() : this;
        CanvasDocument d = master.document;
        int tint = d.style() == PanelStyle.HUD_GLASS ? d.glassTintRgb() : 0xFFFFFF;
        return SlotVisual.tinted("touchscreen", tint);
    }

    @Override
    public String getInspectTitle() {
        if (spanSlave) {
            WireTouchscreenBlockEntity master = resolveSpanMaster();
            if (master != this) {
                return master.getInspectTitle() + " (Linked)";
            }
        }
        String name = document.title().isEmpty() ? "Wire Touchscreen" : document.title();
        return name + " [P" + (activePage + 1) + "]";
    }

    @Override
    public String getExtraStatusBadge() {
        String base = document.style() == PanelStyle.HUD_GLASS ? "HUD Glass" : "CRT";
        if (spanSlave) {
            return "Linked " + spanWidth + "x" + spanHeight;
        }
        if (spanWidth > 1 || spanHeight > 1) {
            return base + " · " + spanWidth + "x" + spanHeight;
        }
        return base;
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        WireTouchscreenBlockEntity master = spanSlave ? resolveSpanMaster() : this;
        CanvasDocument d = master.document;
        String spanSuffix = (master.spanWidth > 1 || master.spanHeight > 1)
                ? (" | " + master.spanWidth + "x" + master.spanHeight)
                : "";
        lines.add(Component.literal(d.style().displayName() + " | " + d.depth().displayName()
                        + " | Page " + (master.activePage + 1) + "/4" + spanSuffix)
                .withStyle(ChatFormatting.GOLD));
    }

    // ---- Spanning (ISpannableScreen) ----

    public WireTouchscreenBlockEntity resolveSpanMaster() {
        if (!spanSlave || level == null) {
            return this;
        }
        BlockPos masterPos = ScreenSpanManager.resolveMasterPos(worldPosition, spanSlave, spanMasterOffset);
        if (!level.isLoaded(masterPos)) {
            return this;
        }
        return level.getBlockEntity(masterPos) instanceof WireTouchscreenBlockEntity master ? master : this;
    }

    @Override
    public boolean isTouchscreenPanel() {
        return true;
    }

    @Override
    public boolean isAutoSpanEnabled() {
        return document.autoSpan();
    }

    @Override
    public boolean isWiredForSpanning() {
        if (!inputConnections.isEmpty()) {
            return true;
        }
        if (level instanceof ServerLevel sl) {
            return com.exotria.createbrasswire.world.LevelWireGraphHost.get(sl).engine()
                    .hasSubscribers(com.exotria.createbrasswire.core.port.NodeAddr.of(
                            com.exotria.createbrasswire.world.PosUtil.toGrid(worldPosition), 0));
        }
        return false;
    }

    @Override
    public boolean isUserConfiguredForSpanning() {
        return userConfigured;
    }

    @Override
    public PlacementDepth getSpanDepth() {
        BlockState st = getBlockState();
        if (st.hasProperty(WireTouchscreenBlock.DEPTH)) {
            return st.getValue(WireTouchscreenBlock.DEPTH).toModel();
        }
        return document.depth();
    }

    @Override
    public BlockState getSpanBlockState() {
        return getBlockState();
    }

    @Override
    public BlockPos getSpanBlockPos() {
        return worldPosition;
    }

    @Override
    public boolean isSpanSlave() {
        return spanSlave;
    }

    @Override
    public int getSpanWidth() {
        return spanWidth;
    }

    @Override
    public int getSpanHeight() {
        return spanHeight;
    }

    @Override
    public int getSpanTileCol() {
        return spanTileCol;
    }

    @Override
    public int getSpanTileRow() {
        return spanTileRow;
    }

    @Override
    public BlockPos getSpanMasterOffset() {
        return spanMasterOffset;
    }

    @Override
    public boolean applySpanState(boolean slave, int width, int height, int tileCol, int tileRow, BlockPos masterOffset) {
        BlockPos safeOff = (slave && masterOffset != null) ? masterOffset.immutable() : BlockPos.ZERO;
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        int safeC = Math.max(0, Math.min(safeW - 1, tileCol));
        int safeR = Math.max(0, Math.min(safeH - 1, tileRow));
        if (this.spanSlave == slave
                && this.spanWidth == safeW
                && this.spanHeight == safeH
                && this.spanTileCol == safeC
                && this.spanTileRow == safeR
                && this.spanMasterOffset.equals(safeOff)) {
            return false;
        }
        this.spanSlave = slave;
        this.spanWidth = safeW;
        this.spanHeight = safeH;
        this.spanTileCol = safeC;
        this.spanTileRow = safeR;
        this.spanMasterOffset = safeOff;
        syncLayoutImmediate();
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.scheduleChunkUnloadNeighborSplit(sl, worldPosition, getBlockState());
        }
    }

    @Override
    protected void onConnectionsMutated() {
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
        }
    }

    @Override
    public void transform(net.minecraft.world.level.block.entity.BlockEntity be, com.simibubi.create.content.contraptions.StructureTransform transform) {
        super.transform(be, transform);
        this.spanSlave = false;
        this.spanWidth = 1;
        this.spanHeight = 1;
        this.spanTileCol = 0;
        this.spanTileRow = 0;
        this.spanMasterOffset = BlockPos.ZERO;
    }

    // ---- Sync Helpers ----

    private int minSyncIntervalTicks() {
        return BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.screenMinSyncIntervalTicks.get()
                : 4;
    }

    private void requestRateLimitedLiveSync(boolean stringsChanged) {
        if (level == null || level.isClientSide) {
            return;
        }
        pendingTextSync |= stringsChanged;
        long now = level.getGameTime();
        if (lastSyncTick == Long.MIN_VALUE || now - lastSyncTick >= minSyncIntervalTicks()) {
            flushLiveSyncPacket(now, pendingTextSync);
        } else if (!pendingDeferredSync) {
            pendingDeferredSync = true;
            requestActiveTick();
        }
    }

    private void sendLiveSyncImmediate(boolean includeStrings) {
        if (level == null || level.isClientSide) {
            return;
        }
        flushLiveSyncPacket(level.getGameTime(), includeStrings || pendingTextSync);
    }

    private void flushLiveSyncPacket(long now, boolean includeStrings) {
        pendingDeferredSync = false;
        pendingTextSync = false;
        lastSyncTick = now;
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        int scrollSize = Math.min(MAX_PERSISTED_SCROLLS, widgetScrollOffsets.size());
        int[] sKeys = new int[scrollSize];
        int[] sVals = new int[scrollSize];
        int idx = 0;
        for (Map.Entry<Integer, Integer> e : widgetScrollOffsets.entrySet()) {
            if (idx >= scrollSize) break;
            sKeys[idx] = e.getKey();
            sVals[idx] = e.getValue();
            idx++;
        }
        TouchscreenStatePayload payload = new TouchscreenStatePayload(
                worldPosition,
                activePage,
                accentRgb,
                cameraLinked,
                touchX,
                touchY,
                touchPulseTicks > 0,
                outValues,
                inNumbers,
                includeStrings,
                includeStrings ? inText : null,
                includeStrings ? screenFeed : "",
                sKeys,
                sVals,
                TouchscreenStatePayload.packLedgerState(ledgerSelectedCol, ledgerSelectedRow, ledgerScrollCol, ledgerScrollRow)
        );
        PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(worldPosition), payload);
    }

    /** Full block-entity NBT sync reserved strictly for initial chunk load and layout/style/tint changes. */
    private void syncLayoutImmediate() {
        pendingDeferredSync = false;
        pendingTextSync = false;
        setChanged();
        if (level != null && !level.isClientSide) {
            lastSyncTick = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---- Create Clipboard ----

    @Override
    public String getClipboardKey() {
        return "create_brasswire_touchscreen";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        WireTouchscreenBlockEntity master = resolveSpanMaster();
        tag.put("Canvas", BentoCanvasNbt.writeDocument(master.document));
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("Canvas", CompoundTag.TAG_COMPOUND)) {
            return false;
        }
        if (!simulate) {
            resolveSpanMaster().applyDocument(BentoCanvasNbt.readDocument(tag.getCompound("Canvas")));
        }
        return true;
    }

    // ---- NBT Persistence ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Canvas", BentoCanvasNbt.writeDocument(document));
        tag.putInt("ActivePage", activePage);
        tag.putDouble("TouchX", touchX);
        tag.putDouble("TouchY", touchY);
        tag.putInt("TouchPulse", touchPulseTicks);
        tag.putInt("AccentRgb", accentRgb & 0xFFFFFF);
        tag.putBoolean("CamLinked", cameraLinked);
        if (ledgerSelectedCol >= 0) tag.putInt("LedgerSelC", ledgerSelectedCol);
        if (ledgerSelectedRow >= 0) tag.putInt("LedgerSelR", ledgerSelectedRow);
        if (ledgerScrollCol > 0) tag.putInt("LedgerScrC", ledgerScrollCol);
        if (ledgerScrollRow > 0) tag.putInt("LedgerScrR", ledgerScrollRow);
        if (userConfigured) {
            tag.putBoolean("UserCfg", true);
        }
        ScreenSpanManager.writeSpanNbt(tag, spanSlave, spanWidth, spanHeight, spanTileCol, spanTileRow, spanMasterOffset);
        if (!isWritingClientUpdateTag()) {
            tag.putInt("LastWiredPage", lastWiredPage);
            tag.putInt("LastWiredRowWin", lastWiredRowWindow);
            tag.putString("LastEvt", lastTouchEvent);
        }
        if (!screenFeed.isEmpty()) {
            tag.putString("Feed", screenFeed);
        }
        CompoundTag chTag = new CompoundTag();
        for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
            if (Math.abs(outValues[i]) > 1e-9) chTag.putDouble("O" + i, outValues[i]);
            if (!isWritingClientUpdateTag() && momentaryTicks[i] > 0) chTag.putInt("M" + i, momentaryTicks[i]);
            if (Math.abs(inNumbers[i]) > 1e-9) chTag.putDouble("I" + i, inNumbers[i]);
            if (inText[i] != null && !inText[i].isEmpty()) chTag.putString("T" + i, inText[i]);
        }
        tag.put("Ch", chTag);
        if (!widgetScrollOffsets.isEmpty()) {
            CompoundTag scrollTag = new CompoundTag();
            int written = 0;
            for (Map.Entry<Integer, Integer> entry : widgetScrollOffsets.entrySet()) {
                if (entry.getValue() > 0 && written < MAX_PERSISTED_SCROLLS) {
                    scrollTag.putInt(Integer.toString(entry.getKey()), entry.getValue());
                    written++;
                }
            }
            if (written > 0) {
                tag.put("Scrolls", scrollTag);
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Canvas", CompoundTag.TAG_COMPOUND)) {
            document = BentoCanvasNbt.readDocument(tag.getCompound("Canvas"));
        } else {
            document = BentoCanvasLayout.defaultDocument();
            reconcileDocumentFromState(getBlockState());
        }
        cachedPorts = buildPorts(document);
        activePage = BentoCanvasLayout.clampInt(tag.getInt("ActivePage"), 0, BentoCanvasLayout.MAX_PAGES - 1);
        lastWiredPage = tag.contains("LastWiredPage") ? tag.getInt("LastWiredPage") : Integer.MIN_VALUE;
        lastWiredRowWindow = tag.contains("LastWiredRowWin") ? tag.getInt("LastWiredRowWin") : Integer.MIN_VALUE;
        ledgerSelectedCol = tag.contains("LedgerSelC")
                ? BentoCanvasLayout.clampInt(tag.getInt("LedgerSelC"), -1, document.ledger().cols() - 1)
                : -1;
        ledgerSelectedRow = tag.contains("LedgerSelR")
                ? BentoCanvasLayout.clampInt(tag.getInt("LedgerSelR"), -1, document.ledger().rows() - 1)
                : -1;
        ledgerScrollCol = tag.contains("LedgerScrC")
                ? BentoCanvasLayout.clampInt(tag.getInt("LedgerScrC"), 0, Math.max(0, document.ledger().cols() - 1))
                : 0;
        ledgerScrollRow = tag.contains("LedgerScrR")
                ? BentoCanvasLayout.clampInt(tag.getInt("LedgerScrR"), 0, Math.max(0, document.ledger().rows() - 1))
                : 0;
        touchX = tag.contains("TouchX") ? BentoCanvasLayout.clamp01(tag.getDouble("TouchX")) : 0.5;
        touchY = tag.contains("TouchY") ? BentoCanvasLayout.clamp01(tag.getDouble("TouchY")) : 0.5;
        touchPulseTicks = Math.max(0, tag.getInt("TouchPulse"));
        lastTouchEvent = tag.getString("LastEvt");
        accentRgb = tag.contains("AccentRgb") ? (tag.getInt("AccentRgb") & 0xFFFFFF) : document.theme().primaryRgb();
        cameraLinked = tag.getBoolean("CamLinked");
        userConfigured = tag.getBoolean("UserCfg");
        ScreenSpanManager.LoadedSpanState loadedSpan = ScreenSpanManager.readSpanNbt(tag);
        spanSlave = loadedSpan.slave();
        spanWidth = loadedSpan.width();
        spanHeight = loadedSpan.height();
        spanTileCol = loadedSpan.tileCol();
        spanTileRow = loadedSpan.tileRow();
        spanMasterOffset = loadedSpan.masterOffset();
        screenFeed = tag.getString("Feed");

        Arrays.fill(outValues, 0.0);
        Arrays.fill(momentaryTicks, 0);
        Arrays.fill(inNumbers, 0.0);
        Arrays.fill(inText, "");
        if (tag.contains("Ch", CompoundTag.TAG_COMPOUND)) {
            CompoundTag chTag = tag.getCompound("Ch");
            for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                outValues[i] = chTag.getDouble("O" + i);
                momentaryTicks[i] = Math.max(0, chTag.getInt("M" + i));
                inNumbers[i] = chTag.getDouble("I" + i);
                inText[i] = chTag.getString("T" + i);
            }
        }
        widgetScrollOffsets.clear();
        if (tag.contains("Scrolls", CompoundTag.TAG_COMPOUND)) {
            CompoundTag scrollTag = tag.getCompound("Scrolls");
            int loaded = 0;
            for (String keyStr : scrollTag.getAllKeys()) {
                if (loaded >= MAX_PERSISTED_SCROLLS) {
                    break;
                }
                try {
                    int key = Integer.parseInt(keyStr);
                    int val = Math.max(0, scrollTag.getInt(keyStr));
                    if (val > 0) {
                        widgetScrollOffsets.put(key, val);
                        loaded++;
                    }
                } catch (NumberFormatException ignored) {
                    // Skip malformed scroll key
                }
            }
        }
        seedDefaultOutputs();
    }
}

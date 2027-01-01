package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.core.log.BlackBoxLogic;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.network.BlackBoxOpenPayload;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Scale-safe non-blurred GUI for the {@code Black-Box Logger} 3x3 panel chip.
 * Defaults to the Flight Log viewer (scissor-clipped, newest-first, severity filtered) with a
 * second tab for Capacity, Label, and 4-channel Auto-Watch configuration.
 */
public class BlackBoxLoggerScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 340;
    private static final int PANEL_H = 224;
    private static final int LIST_X_OFF = 10;
    private static final int LIST_Y_OFF = 44;
    private static final int LIST_W = 320;
    private static final int LIST_H = 142;
    private static final int ROW_H = 14;
    private static final int VISIBLE_ROWS = LIST_H / ROW_H;

    private final BlockPos pos;
    private final int slot;

    private LogBuffer logBuffer;
    private String label;
    private int capacity;
    private boolean autoWatch;
    private final String[] watchLabels = new String[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];
    private final byte[] watchSeverities = new byte[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];

    private boolean settingsTab = false;
    private int minSeverity = LogBuffer.SEVERITY_INFO;
    private int scrollOffset = 0;

    private EditBox labelBox;
    private final EditBox[] watchBoxes = new EditBox[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];

    public BlackBoxLoggerScreen(BlackBoxOpenPayload payload) {
        super(Component.translatable("screen.create_brasswire.black_box_logger"));
        this.pos = payload.pos();
        this.slot = payload.slot();
        this.logBuffer = payload.buffer();
        this.label = payload.label();
        this.capacity = payload.capacity();
        this.autoWatch = payload.autoWatch();
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            this.watchLabels[i] = payload.watchLabels().get(i);
            this.watchSeverities[i] = payload.watchSeverities()[i];
        }
    }

    private void captureDraftFields() {
        if (labelBox != null) {
            label = labelBox.getValue();
        }
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            if (watchBoxes[i] != null) {
                watchLabels[i] = watchBoxes[i].getValue();
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        Button logTabBtn = Button.builder(
                Component.translatable("ui.create_brasswire.black_box.tab_log"),
                b -> {
                    captureDraftFields();
                    settingsTab = false;
                    labelBox = null;
                    for (int i = 0; i < watchBoxes.length; i++) {
                        watchBoxes[i] = null;
                    }
                    init();
                }
        ).bounds(left + 10, top + 6, 118, 18).build();
        logTabBtn.active = settingsTab;
        addRenderableWidget(logTabBtn);

        Button cfgTabBtn = Button.builder(
                Component.translatable("ui.create_brasswire.black_box.tab_settings"),
                b -> {
                    captureDraftFields();
                    settingsTab = true;
                    init();
                }
        ).bounds(left + 132, top + 6, 134, 18).build();
        cfgTabBtn.active = !settingsTab;
        addRenderableWidget(cfgTabBtn);

        if (!settingsTab) {
            initLogTab(left, top);
        } else {
            initSettingsTab(left, top);
        }
    }

    private void initLogTab(int left, int top) {
        addRenderableWidget(Button.builder(
                filterLabel(),
                b -> {
                    minSeverity = (minSeverity + 1) % 3;
                    scrollOffset = 0;
                    init();
                }
        ).bounds(left + 10, top + 26, 78, 16).build());

        addRenderableWidget(Button.builder(
                Component.literal("\u25B2"),
                b -> scrollBy(-1)
        ).bounds(left + PANEL_W - 48, top + 26, 18, 16).build());

        addRenderableWidget(Button.builder(
                Component.literal("\u25BC"),
                b -> scrollBy(1)
        ).bounds(left + PANEL_W - 28, top + 26, 18, 16).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.black_box.clear"),
                b -> clearLogNow()
        ).bounds(left + 72, top + 196, 92, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.black_box.close"),
                b -> onClose()
        ).bounds(left + 176, top + 196, 92, 20).build());
    }

    private void initSettingsTab(int left, int top) {
        labelBox = new EditBox(font, left + 54, top + 34, 276, 16,
                Component.translatable("ui.create_brasswire.black_box.label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(label);
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.black_box.capacity", capacity),
                b -> {
                    captureDraftFields();
                    capacity = BlackBoxLogic.nextCapacityPreset(capacity);
                    init();
                }
        ).bounds(left + 10, top + 58, 154, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable(autoWatch
                        ? "ui.create_brasswire.black_box.autowatch_on"
                        : "ui.create_brasswire.black_box.autowatch_off"),
                b -> {
                    captureDraftFields();
                    autoWatch = !autoWatch;
                    init();
                }
        ).bounds(left + 174, top + 58, 156, 18).build());

        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            final int ch = i;
            int rowY = top + 90 + i * 24;
            EditBox box = new EditBox(font, left + 66, rowY + 1, 202, 16,
                    Component.literal("Fault " + (ch + 1)));
            box.setMaxLength(BlackBoxLogic.MAX_WATCH_LABEL_LEN);
            box.setValue(watchLabels[ch]);
            watchBoxes[ch] = box;
            addRenderableWidget(box);

            addRenderableWidget(Button.builder(
                    Component.literal(BlackBoxLogic.severityBadge(watchSeverities[ch])),
                    b -> {
                        captureDraftFields();
                        watchSeverities[ch] = BlackBoxLogic.nextSeverity(watchSeverities[ch]);
                        init();
                    }
            ).bounds(left + 274, rowY, 56, 18).build());
        }

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.black_box.apply"),
                b -> applyAndClose()
        ).bounds(left + 72, top + 196, 92, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.black_box.cancel"),
                b -> onClose()
        ).bounds(left + 176, top + 196, 92, 20).build());
    }

    private Component filterLabel() {
        return switch (minSeverity) {
            case LogBuffer.SEVERITY_WARN -> Component.translatable("ui.create_brasswire.black_box.filter_warn");
            case LogBuffer.SEVERITY_CRIT -> Component.translatable("ui.create_brasswire.black_box.filter_crit");
            default -> Component.translatable("ui.create_brasswire.black_box.filter_all");
        };
    }

    private List<LogBuffer.LogEntry> filteredEntries() {
        return BlackBoxLogic.filterEntriesNewestFirst(logBuffer, minSeverity);
    }

    private void scrollBy(int delta) {
        int maxScroll = Math.max(0, filteredEntries().size() - VISIBLE_ROWS);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset + delta));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!settingsTab) {
            scrollBy(scrollY > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void clearLogNow() {
        CompoundTag cfg = new CompoundTag();
        cfg.putBoolean("ClearNow", true);
        PacketDistributor.sendToServer(new ModuleConfigPayload(pos, slot, "black_box_logger", cfg));
        logBuffer = LogBuffer.EMPTY;
        scrollOffset = 0;
    }

    private void applyAndClose() {
        captureDraftFields();
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Label", label == null ? "" : label.trim());
        cfg.putInt("Capacity", capacity);
        cfg.putBoolean("AutoWatch", autoWatch);
        ListTag labelList = new ListTag();
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            labelList.add(StringTag.valueOf(BlackBoxLogic.sanitizeWatchLabel(watchLabels[i], i)));
        }
        cfg.put("WatchLabels", labelList);
        cfg.putByteArray("WatchSeverities", watchSeverities.clone());
        PacketDistributor.sendToServer(new ModuleConfigPayload(pos, slot, "black_box_logger", cfg));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);

        graphics.drawString(font, "#" + (slot + 1), left + PANEL_W - 28, top + 11, 0xFFD9A441, false);

        if (!settingsTab) {
            List<LogBuffer.LogEntry> entries = filteredEntries();
            int maxScroll = Math.max(0, entries.size() - VISIBLE_ROWS);
            if (scrollOffset > maxScroll) {
                scrollOffset = maxScroll;
            }
            int statusColor = logBuffer.hasCrit() ? 0xFFEF4444 : 0xFF94A3B8;
            String summary = logBuffer.size() + "/" + capacity + " (" + entries.size() + " shown)";
            graphics.drawString(font, summary, left + 94, top + 30, statusColor, false);

            int boxX = left + LIST_X_OFF;
            int boxY = top + LIST_Y_OFF;
            graphics.fill(boxX, boxY, boxX + LIST_W, boxY + LIST_H, 0xFF0F172A);
            graphics.fill(boxX, boxY, boxX + LIST_W, boxY + 1, 0xFF334155);
            graphics.fill(boxX, boxY + LIST_H - 1, boxX + LIST_W, boxY + LIST_H, 0xFF334155);

            graphics.enableScissor(boxX + 2, boxY + 2, boxX + LIST_W - 2, boxY + LIST_H - 2);
            if (entries.isEmpty()) {
                graphics.drawString(
                        font,
                        Component.translatable("ui.create_brasswire.black_box.empty"),
                        boxX + 8,
                        boxY + 10,
                        0xFF64748B,
                        false
                );
            } else {
                for (int r = 0; r < VISIBLE_ROWS; r++) {
                    int idx = scrollOffset + r;
                    if (idx >= entries.size()) {
                        break;
                    }
                    LogBuffer.LogEntry e = entries.get(idx);
                    int ry = boxY + 3 + r * ROW_H;
                    if (r % 2 == 1) {
                        graphics.fill(boxX + 2, ry - 1, boxX + LIST_W - 2, ry + ROW_H - 2, 0x441E293B);
                    }
                    int sevColor = switch (e.severity()) {
                        case LogBuffer.SEVERITY_CRIT -> 0xFFEF4444;
                        case LogBuffer.SEVERITY_WARN -> 0xFFF59E0B;
                        default -> 0xFF94A3B8;
                    };
                    String badge = "[" + BlackBoxLogic.severityBadge(e.severity()) + "]";
                    graphics.drawString(font, badge, boxX + 5, ry + 1, sevColor, false);

                    String tickText = "t=" + e.tick();
                    int tickX = boxX + 37;
                    graphics.drawString(font, tickText, tickX, ry + 1, 0xFF64748B, false);

                    int msgX = tickX + font.width(tickText) + 6;
                    int maxMsgW = (boxX + LIST_W - 6) - msgX;
                    String msg = maxMsgW > 12 ? font.plainSubstrByWidth(e.message(), maxMsgW) : "";
                    graphics.drawString(font, msg, msgX, ry + 1, 0xFFE2E8F0, false);
                }
            }
            graphics.disableScissor();
        } else {
            graphics.drawString(font, Component.translatable("ui.create_brasswire.black_box.label"),
                    left + 10, top + 38, 0xFFCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.black_box.autowatch_header"),
                    left + 10, top + 80, 0xFFD9A441, false);
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                int rowY = top + 90 + i * 24;
                graphics.drawString(font, "Fault_" + (i + 1), left + 10, rowY + 5, 0xFF94A3B8, false);
            }
        }
    }
}

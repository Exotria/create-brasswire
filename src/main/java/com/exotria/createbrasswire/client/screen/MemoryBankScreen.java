package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.core.memory.MemoryBankLogic;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.MemoryBankOpenPayload;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Scale-safe non-blurred GUI table editor ({@code 340x224px}, fits 720p GUI Scale 3 cleanly)
 * for the 3x3 {@code High-Speed Memory (RAM / ROM Chip)} with Clipboard Copy/Paste support.
 */
public class MemoryBankScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 340;
    private static final int PANEL_H = 224;
    private static final int LIST_X_OFF = 10;
    private static final int LIST_Y_OFF = 52;
    private static final int LIST_W = 320;
    private static final int LIST_H = 110;
    private static final int ROW_H = 14;
    private static final int VISIBLE_ROWS = LIST_H / ROW_H;

    private final BlockPos pos;
    private final int slot;
    private final Map<Integer, WireValue> cells = new TreeMap<>();

    private String label;
    private int capacity;
    private boolean readOnly;
    private int scrollOffset = 0;

    private EditBox addrBox;
    private EditBox valueBox;
    private String statusToast = "";

    public MemoryBankScreen(MemoryBankOpenPayload payload) {
        super(Component.translatable("screen.create_brasswire.memory_bank"));
        this.pos = payload.pos();
        this.slot = payload.slot();
        this.label = payload.label();
        this.capacity = payload.capacity();
        this.readOnly = payload.readOnly();
        this.cells.putAll(MemoryBankLogic.parseClipboardTable(payload.tableText(), capacity));
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        // Top toolbar: Mode (RAM/ROM), Capacity (64/128/256), Copy, Paste, Clear
        addRenderableWidget(Button.builder(
                Component.translatable(readOnly
                        ? "ui.create_brasswire.memory.mode_rom"
                        : "ui.create_brasswire.memory.mode_ram"),
                b -> {
                    readOnly = !readOnly;
                    init();
                }
        ).bounds(left + 10, top + 24, 62, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.memory.capacity", capacity),
                b -> {
                    capacity = MemoryBankLogic.nextCapacityPreset(capacity);
                    cells.keySet().removeIf(k -> k >= capacity);
                    init();
                }
        ).bounds(left + 76, top + 24, 66, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.memory.copy"),
                b -> {
                    String text = MemoryBankLogic.formatClipboardTable(cells, capacity);
                    Minecraft.getInstance().keyboardHandler.setClipboard(text);
                    statusToast = Component.translatable("ui.create_brasswire.memory.copied", cells.size()).getString();
                }
        ).bounds(left + 146, top + 24, 54, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.memory.paste"),
                b -> {
                    String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                    Map<Integer, WireValue> parsed = MemoryBankLogic.parseClipboardTable(clip, capacity);
                    cells.clear();
                    cells.putAll(parsed);
                    scrollOffset = 0;
                    statusToast = Component.translatable("ui.create_brasswire.memory.pasted", cells.size()).getString();
                }
        ).bounds(left + 204, top + 24, 58, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.memory.clear"),
                b -> {
                    cells.clear();
                    scrollOffset = 0;
                    statusToast = "";
                }
        ).bounds(left + 266, top + 24, 64, 18).build());

        // Inline cell editor row
        int editY = top + 168;
        addrBox = new EditBox(font, left + 10, editY, 44, 18, Component.translatable("ui.create_brasswire.memory.addr"));
        addrBox.setMaxLength(4);
        addrBox.setValue("0");
        addRenderableWidget(addrBox);

        valueBox = new EditBox(font, left + 58, editY, 168, 18, Component.translatable("ui.create_brasswire.memory.value"));
        valueBox.setMaxLength(160);
        valueBox.setHint(Component.translatable("ui.create_brasswire.memory.value_hint"));
        addRenderableWidget(valueBox);

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.memory.set"),
                b -> applyCellEdit(false)
        ).bounds(left + 230, editY, 46, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.memory.del"),
                b -> applyCellEdit(true)
        ).bounds(left + 280, editY, 50, 18).build());

        // Bottom Save & Close row
        int btnY = top + PANEL_H - 26;
        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.memory.save"),
                b -> saveAndClose()
        ).bounds(left + 10, btnY, 154, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("gui.cancel"),
                b -> onClose()
        ).bounds(left + 176, btnY, 154, 18).build());
    }

    private void applyCellEdit(boolean delete) {
        int addr;
        try {
            addr = MemoryBankLogic.clampAddress(Integer.parseInt(addrBox.getValue().trim()), capacity);
        } catch (NumberFormatException ignored) {
            addr = 0;
        }
        if (delete) {
            cells.remove(addr);
        } else {
            WireValue val = MemoryBankLogic.parseCellValue(valueBox.getValue());
            cells.put(addr, val);
        }
    }

    private void saveAndClose() {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Label", label);
        cfg.putInt("Capacity", capacity);
        cfg.putBoolean("ReadOnly", readOnly);
        cfg.putString("TableText", MemoryBankLogic.formatClipboardTable(cells, capacity));
        PacketDistributor.sendToServer(new ModuleConfigPayload(pos, slot, "memory_bank", cfg));
        onClose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxScroll = Math.max(0, cells.size() - VISIBLE_ROWS);
        if (scrollY < 0) {
            scrollOffset = Math.min(maxScroll, scrollOffset + 1);
        } else if (scrollY > 0) {
            scrollOffset = Math.max(0, scrollOffset - 1);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        int lx = left + LIST_X_OFF;
        int ly = top + LIST_Y_OFF;
        if (mouseX >= lx && mouseX <= lx + LIST_W && mouseY >= ly && mouseY <= ly + LIST_H) {
            int row = (int) ((mouseY - ly) / ROW_H) + scrollOffset;
            List<Map.Entry<Integer, WireValue>> entries = new ArrayList<>(cells.entrySet());
            if (row >= 0 && row < entries.size()) {
                Map.Entry<Integer, WireValue> e = entries.get(row);
                if (addrBox != null) addrBox.setValue(Integer.toString(e.getKey()));
                if (valueBox != null) valueBox.setValue(MemoryBankLogic.formatCellValue(e.getValue()));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void renderPanelBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        g.fill(left, top, left + PANEL_W, top + PANEL_H, 0xEE181A20);
        g.renderOutline(left, top, PANEL_W, PANEL_H, 0xFFD99B38);

        String titleText = title.getString() + " (" + cells.size() + "/" + capacity + ")";
        g.drawString(font, titleText, left + 10, top + 9, 0xFFF2C86B);
        if (!statusToast.isEmpty()) {
            g.drawString(font, statusToast, left + PANEL_W - font.width(statusToast) - 10, top + 9, 0xFF67E8F9);
        }

        // Scissor-clipped table area
        int lx = left + LIST_X_OFF;
        int ly = top + LIST_Y_OFF;
        g.fill(lx, ly, lx + LIST_W, ly + LIST_H, 0xCC0D0F14);
        g.renderOutline(lx, ly, LIST_W, LIST_H, 0xFF475569);

        g.enableScissor(lx + 1, ly + 1, lx + LIST_W - 1, ly + LIST_H - 1);
        List<Map.Entry<Integer, WireValue>> entries = new ArrayList<>(cells.entrySet());
        if (entries.isEmpty()) {
            g.drawString(font, Component.translatable("ui.create_brasswire.memory.empty"), lx + 8, ly + 8, 0xFF94A3B8);
        } else {
            for (int i = 0; i < VISIBLE_ROWS && (i + scrollOffset) < entries.size(); i++) {
                Map.Entry<Integer, WireValue> e = entries.get(i + scrollOffset);
                int ry = ly + i * ROW_H;
                if ((i & 1) == 1) {
                    g.fill(lx + 1, ry, lx + LIST_W - 1, ry + ROW_H, 0x22FFFFFF);
                }
                g.drawString(font, String.format("[%03d]", e.getKey()), lx + 6, ry + 3, 0xFFFBBF24);
                g.drawString(font, e.getValue().type().name(), lx + 46, ry + 3, 0xFF38BDF8);
                String valStr = MemoryBankLogic.formatCellValue(e.getValue());
                if (valStr.length() > 32) {
                    valStr = valStr.substring(0, 31) + "…";
                }
                g.drawString(font, valStr, lx + 112, ry + 3, 0xFFE2E8F0);
            }
        }
        g.disableScissor();
    }
}

package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.core.foreign.BlockReaderLogic;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.DiscoveredField;
import com.exotria.createbrasswire.network.BlockReaderOpenPayload;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Live BlockState &amp; NBT Field Picker modal for {@code BlockReaderSlotModule} ({@code FieldA..D}).
 *
 * <p>Sized strictly {@code 336x224 px} so header, channel bar, searchable live field list, and
 * Apply/Unlink/Cancel footer fit cleanly at 1280x720 GUI Scale 3 ({@code 427x240}).
 */
public class BlockReaderScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 336;
    private static final int PANEL_H = 224;
    private static final int VISIBLE_FIELDS = 5;
    private static final int ROW_H = 20;

    private final BlockReaderOpenPayload payload;
    private final String[] draftPaths = new String[BlockReaderLogic.FIELD_COUNT];
    private int pollIntervalTicks;
    private int activeChannel = 0;
    private int scrollOffset = 0;
    private String lastSearch = "";

    private EditBox pathBox;
    private EditBox searchBox;

    public BlockReaderScreen(BlockReaderOpenPayload payload) {
        super(Component.translatable("screen.create_brasswire.block_reader"));
        this.payload = payload;
        this.pollIntervalTicks = payload.pollIntervalTicks();
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            draftPaths[i] = payload.fieldPaths().get(i);
        }
    }

    private int panelLeft() {
        return (width - PANEL_W) / 2;
    }

    private int panelTop() {
        return Math.max(4, (height - PANEL_H) / 2);
    }

    private void syncDraftFromWidgets() {
        if (pathBox != null) {
            draftPaths[activeChannel] = pathBox.getValue().trim();
        }
        if (searchBox != null) {
            lastSearch = searchBox.getValue();
        }
    }

    private Component pollRateLabel() {
        if (pollIntervalTicks <= 4) {
            return Component.translatable("screen.create_brasswire.block_reader.rate_5hz");
        }
        if (pollIntervalTicks <= 10) {
            return Component.translatable("screen.create_brasswire.block_reader.rate_2hz");
        }
        return Component.translatable("screen.create_brasswire.block_reader.rate_1hz");
    }

    private List<DiscoveredField> filteredFields() {
        return BlockReaderLogic.filterFields(payload.discoveredFields(), lastSearch);
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = panelLeft();
        int top = panelTop();

        // Poll rate preset button in header
        addRenderableWidget(Button.builder(pollRateLabel(), btn -> {
                    syncDraftFromWidgets();
                    pollIntervalTicks = BlockReaderLogic.nextPollPreset(pollIntervalTicks);
                    btn.setMessage(pollRateLabel());
                })
                .bounds(left + PANEL_W - 82, top + 6, 72, 18).build());

        // Channel selector buttons [A][B][C][D]
        String[] letters = {"A", "B", "C", "D"};
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            final int ch = i;
            boolean assigned = draftPaths[ch] != null && !draftPaths[ch].isBlank();
            Component chLabel = Component.literal(letters[ch] + (assigned ? "\u2022" : ""))
                    .withStyle(ch == activeChannel ? ChatFormatting.GOLD : ChatFormatting.WHITE);
            addRenderableWidget(Button.builder(chLabel, btn -> {
                        syncDraftFromWidgets();
                        activeChannel = ch;
                        init();
                    })
                    .bounds(left + 10 + i * 24, top + 34, 22, 18).build());
        }

        pathBox = new EditBox(font, left + 108, top + 35, 174, 16,
                Component.translatable("screen.create_brasswire.block_reader.path_hint"));
        pathBox.setMaxLength(BlockReaderLogic.MAX_PATH_LENGTH);
        pathBox.setValue(draftPaths[activeChannel]);
        pathBox.setHint(Component.translatable("screen.create_brasswire.block_reader.path_hint"));
        addRenderableWidget(pathBox);

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.block_reader.clear"),
                        btn -> {
                            draftPaths[activeChannel] = "";
                            pathBox.setValue("");
                            init();
                        })
                .bounds(left + 286, top + 34, 40, 18).build());

        // Search filter for discovered live fields
        searchBox = new EditBox(font, left + 10, top + 58, PANEL_W - 20, 16,
                Component.translatable("screen.create_brasswire.block_reader.search_hint"));
        searchBox.setMaxLength(64);
        searchBox.setValue(lastSearch);
        searchBox.setHint(Component.translatable("screen.create_brasswire.block_reader.search_hint"));
        searchBox.setResponder(text -> {
            lastSearch = text;
            scrollOffset = 0;
        });
        addRenderableWidget(searchBox);

        int listTop = top + 78;
        int listW = PANEL_W - 36;
        // Scroll buttons on right edge
        addRenderableWidget(Button.builder(Component.literal("\u25B2"), btn -> {
                    if (scrollOffset > 0) {
                        scrollOffset--;
                    }
                })
                .bounds(left + PANEL_W - 24, listTop, 16, 20).build());
        addRenderableWidget(Button.builder(Component.literal("\u25BC"), btn -> {
                    int maxScroll = Math.max(0, filteredFields().size() - VISIBLE_FIELDS);
                    if (scrollOffset < maxScroll) {
                        scrollOffset++;
                    }
                })
                .bounds(left + PANEL_W - 24, listTop + VISIBLE_FIELDS * ROW_H - 20, 16, 20).build());

        // Footer buttons
        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.block_reader.apply"),
                        btn -> applyAndClose())
                .bounds(left + 28, top + 196, 86, 20).build());

        Button unlinkBtn = Button.builder(
                        Component.translatable("screen.create_brasswire.block_reader.unlink"),
                        btn -> unlinkAndClose())
                .bounds(left + 125, top + 196, 86, 20).build();
        unlinkBtn.active = payload.hasRemoteLink();
        addRenderableWidget(unlinkBtn);

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.block_reader.cancel"),
                        btn -> onClose())
                .bounds(left + 222, top + 196, 86, 20).build());
    }

    private void applyAndClose() {
        syncDraftFromWidgets();
        CompoundTag cfg = new CompoundTag();
        cfg.putInt("PollTicks", pollIntervalTicks);
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            cfg.putString(BlockReaderLogic.fieldPortId(i), BlockReaderLogic.sanitizeFieldPath(draftPaths[i]));
        }
        PacketDistributor.sendToServer(new ModuleConfigPayload(
                payload.pos(), payload.slot(), "block_reader", cfg
        ));
        onClose();
    }

    private void unlinkAndClose() {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", "unlink");
        PacketDistributor.sendToServer(new ModuleConfigPayload(
                payload.pos(), payload.slot(), "block_reader", cfg
        ));
        onClose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int left = panelLeft();
            int listTop = panelTop() + 78;
            int listW = PANEL_W - 36;
            if (mouseX >= left + 8 && mouseX < left + 8 + listW
                    && mouseY >= listTop && mouseY < listTop + VISIBLE_FIELDS * ROW_H) {
                int rowIdx = (int) ((mouseY - listTop) / ROW_H) + scrollOffset;
                List<DiscoveredField> fields = filteredFields();
                if (rowIdx >= 0 && rowIdx < fields.size()) {
                    syncDraftFromWidgets();
                    draftPaths[activeChannel] = fields.get(rowIdx).path();
                    pathBox.setValue(draftPaths[activeChannel]);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            int maxScroll = Math.max(0, filteredFields().size() - VISIBLE_FIELDS);
            int delta = scrollY > 0 ? -1 : 1;
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset + delta));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(graphics, panelLeft(), panelTop(), PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = panelLeft();
        int top = panelTop();

        graphics.drawString(font, title, left + 10, top + 7, 0xFBBF24, false);

        String targetLabel = payload.targetBlockName().isEmpty() ? payload.targetBlockId() : payload.targetBlockName();
        String posLabel = "(" + payload.targetPos().getX() + ", " + payload.targetPos().getY() + ", " + payload.targetPos().getZ() + ")";
        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.block_reader.target", targetLabel, posLabel),
                left + 10, top + 20, 0x94A3B8, false);

        int listTop = top + 78;
        int listW = PANEL_W - 36;
        graphics.fill(left + 8, listTop, left + 8 + listW, listTop + VISIBLE_FIELDS * ROW_H, 0x8010141B);

        List<DiscoveredField> fields = filteredFields();
        int maxScroll = Math.max(0, fields.size() - VISIBLE_FIELDS);
        if (scrollOffset > maxScroll) {
            scrollOffset = maxScroll;
        }

        if (fields.isEmpty()) {
            graphics.drawCenteredString(font,
                    Component.translatable("screen.create_brasswire.block_reader.no_fields"),
                    left + 8 + listW / 2, listTop + 44, 0x64748B);
            return;
        }

        for (int i = 0; i < VISIBLE_FIELDS; i++) {
            int idx = scrollOffset + i;
            if (idx >= fields.size()) {
                break;
            }
            DiscoveredField field = fields.get(idx);
            int y = listTop + i * ROW_H;
            boolean hovered = mouseX >= left + 8 && mouseX < left + 8 + listW
                    && mouseY >= y && mouseY < y + ROW_H;
            boolean isState = BlockReaderLogic.isStatePath(field.path());
            int bg = hovered ? 0x88334155 : (i % 2 == 0 ? 0x55222834 : 0x55181E28);
            graphics.fill(left + 9, y + 1, left + 7 + listW, y + ROW_H - 1, bg);

            String badge = isState ? "STATE" : "NBT";
            int badgeColor = isState ? 0x22D3EE : 0xF59E0B;
            graphics.drawString(font, badge, left + 13, y + 6, badgeColor, false);

            String shortPath = BlockReaderLogic.stripPrefix(field.path());
            if (shortPath.length() > 26) {
                shortPath = shortPath.substring(0, 24) + "..";
            }
            graphics.drawString(font, shortPath, left + (isState ? 46 : 36), y + 6, 0xE2E8F0, false);

            String preview = field.valuePreview();
            if (preview.length() > 14) {
                preview = preview.substring(0, 12) + "..";
            }
            int pw = font.width(preview);
            graphics.drawString(font, preview, left + listW - pw + 2, y + 6,
                    field.numeric() ? 0x4ADE80 : 0xCBD5E1, false);
        }

        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.block_reader.footer_hint"),
                left + 10, top + 182, 0x64748B, false);
    }
}

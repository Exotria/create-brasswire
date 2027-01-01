package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.tool.SavedChipData;
import com.exotria.createbrasswire.content.tool.ToolgunMagazine;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipCategory;
import com.exotria.createbrasswire.core.tool.ChipMagazineMath;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.network.ToolSettingsPayload;
import com.exotria.createbrasswire.network.ToolgunMagazinePayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Wiremod-style searchable, categorized Chip Browser & Internal Magazine UI for the Brass Toolgun's
 * {@link ToolgunMode#CHIP_PLACER} mode.
 *
 * <p>Opened via Quick-Tap {@code Shift + Right-click} while in {@code Chip Placer} mode (or from
 * Toolgun Settings). Displays live Tier 1 / Tier 2 / Tier 3 Blank Chip stock, a pinned Favorites
 * row cycled via {@code Shift + Scroll}, category tabs, live search, real 32x32 chip faceplate
 * icons, Survival tier dimming, and preserved-chip overflow management (Take / Wipe).
 */
public class ChipBrowserScreen extends AbstractBrasswireScreen {

    private static final int CARD_H = 26;
    private static final int CARD_GAP = 4;
    private static final int COLS = 2;

    private WiringToolSettings settings;
    private ChipCategory activeCategory = ChipCategory.ALL;
    private ChipTier activeTierFilter = null;
    private String searchQuery = "";
    private List<ChipCatalogEntry> filtered = List.of();
    private int scrollRow = 0;

    private String lastClickedId = "";
    private long lastClickMs = 0L;

    // Layout metrics computed in init()
    private int panelLeft;
    private int panelTop;
    private int panelW;
    private int panelH;
    private int magY;
    private int favY;
    private int tabY;
    private int listTop;
    private int listBottom;
    private int listLeft;
    private int listWidth;
    private int colW;
    private int footerY;

    private EditBox searchBox;
    private Button tierFilterBtn;
    private final List<Button> categoryButtons = new ArrayList<>();

    public ChipBrowserScreen(WiringToolSettings current) {
        super(Component.translatable("screen.create_brasswire.chip_browser"));
        this.settings = current == null ? WiringToolSettings.DEFAULT : current;
        this.filtered = ChipCatalog.filter(activeCategory, activeTierFilter, searchQuery);
    }

    @Override
    protected void init() {
        clearWidgets();
        categoryButtons.clear();

        panelW = Math.min(width - 12, 420);
        panelH = Math.min(height - 12, 250);
        panelLeft = (width - panelW) / 2;
        panelTop = (height - panelH) / 2;

        magY = panelTop + 21;
        favY = panelTop + 40;
        tabY = panelTop + 62;
        listTop = panelTop + 82;
        footerY = panelTop + panelH - 38;
        listBottom = footerY - 4;
        listLeft = panelLeft + 8;
        listWidth = panelW - 22;
        colW = (listWidth - CARD_GAP) / COLS;

        // Top-right action buttons: Load Chips + Settings
        addRenderableWidget(Button.builder(
                        Component.translatable("ui.create_brasswire.chip_browser.load_all"),
                        b -> sendMagazineAction(ToolgunMagazinePayload.Action.LOAD_ALL, 0))
                .bounds(panelLeft + panelW - 128, panelTop + 2, 64, 14)
                .tooltip(Tooltip.create(Component.literal("Pull Blank Chips (T1/T2/T3) from inventory into magazine")))
                .build());

        addRenderableWidget(Button.builder(
                        Component.translatable("ui.create_brasswire.chip_browser.settings"),
                        b -> ClientScreenOpener.openToolConfig(settings))
                .bounds(panelLeft + panelW - 60, panelTop + 2, 54, 14)
                .build());

        // Category tabs (left) + Tier filter pill + Search box (right)
        ChipCategory[] cats = ChipCategory.values();
        int tierBtnW = 46;
        int searchW = Math.max(70, Math.min(96, panelW - 305));
        int availTabsW = panelW - 20 - searchW - tierBtnW - 6;
        int tabW = Math.max(30, availTabsW / cats.length - 2);
        int tx = panelLeft + 8;
        for (ChipCategory cat : cats) {
            Button btn = Button.builder(Component.translatable(cat.translationKey()), b -> {
                activeCategory = cat;
                scrollRow = 0;
                refreshFiltered();
            }).bounds(tx, tabY, tabW, 16).build();
            categoryButtons.add(addRenderableWidget(btn));
            tx += tabW + 2;
        }

        int tierX = panelLeft + panelW - searchW - tierBtnW - 10;
        tierFilterBtn = addRenderableWidget(Button.builder(tierFilterLabel(), b -> {
            activeTierFilter = nextTierFilter(activeTierFilter);
            b.setMessage(tierFilterLabel());
            scrollRow = 0;
            refreshFiltered();
        }).bounds(tierX, tabY, tierBtnW, 16).build());

        searchBox = new EditBox(font, panelLeft + panelW - searchW - 8, tabY, searchW, 16,
                Component.translatable("ui.create_brasswire.chip_browser.search_hint"));
        searchBox.setHint(Component.translatable("ui.create_brasswire.chip_browser.search_hint"));
        searchBox.setMaxLength(48);
        searchBox.setValue(searchQuery);
        searchBox.setResponder(text -> {
            searchQuery = text == null ? "" : text;
            scrollRow = 0;
            refreshFiltered();
        });
        addRenderableWidget(searchBox);

        // Footer right buttons: Select & Close + Close
        addRenderableWidget(Button.builder(
                        Component.translatable("ui.create_brasswire.chip_browser.select_close"),
                        b -> {
                            commitSettings(settings.withMode(ToolgunMode.CHIP_PLACER));
                            onClose();
                        })
                .bounds(panelLeft + panelW - 144, panelTop + panelH - 22, 86, 16)
                .build());

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(panelLeft + panelW - 54, panelTop + panelH - 22, 46, 16)
                .build());

        refreshFiltered();
    }

    private Component tierFilterLabel() {
        return Component.literal(activeTierFilter == null ? "All T" : activeTierFilter.shortBadge());
    }

    private static ChipTier nextTierFilter(ChipTier cur) {
        if (cur == null) return ChipTier.TIER_1;
        return switch (cur) {
            case TIER_1 -> ChipTier.TIER_2;
            case TIER_2 -> ChipTier.TIER_3;
            case TIER_3 -> null;
        };
    }

    private void refreshFiltered() {
        filtered = ChipCatalog.filter(activeCategory, activeTierFilter, searchQuery);
        int maxScroll = maxScrollRow();
        if (scrollRow > maxScroll) {
            scrollRow = maxScroll;
        }
    }

    private int totalGridRows() {
        return (filtered.size() + COLS - 1) / COLS;
    }

    private int visibleGridRows() {
        int h = Math.max(CARD_H, listBottom - listTop);
        return Math.max(1, (h + CARD_GAP) / (CARD_H + CARD_GAP));
    }

    private int maxScrollRow() {
        return Math.max(0, totalGridRows() - visibleGridRows());
    }

    private ItemStack heldTool() {
        if (minecraft == null || minecraft.player == null) {
            return ItemStack.EMPTY;
        }
        return WiringToolItem.findHeldTool(minecraft.player);
    }

    private boolean isCreative() {
        return minecraft != null && minecraft.player != null && minecraft.player.getAbilities().instabuild;
    }

    private int availableCount(ChipTier tier) {
        if (minecraft == null || minecraft.player == null) {
            return 0;
        }
        return ToolgunMagazine.getTotalAvailableCount(minecraft.player, heldTool(), tier);
    }

    private void commitSettings(WiringToolSettings next) {
        this.settings = next;
        if (minecraft != null && minecraft.player != null) {
            ItemStack tool = WiringToolItem.findHeldTool(minecraft.player);
            if (!tool.isEmpty()) {
                tool.set(ModDataComponents.TOOL_SETTINGS.get(), next);
                if (next.mode() != ToolgunMode.WIRE) {
                    tool.remove(ModDataComponents.PENDING_WIRE.get());
                }
            }
        }
        PacketDistributor.sendToServer(new ToolSettingsPayload(next));
    }

    private void selectChip(String entryId, boolean closeOnDoubleClick) {
        long now = Util.getMillis();
        boolean isDouble = closeOnDoubleClick && entryId.equals(lastClickedId) && (now - lastClickMs) <= 350L;
        lastClickedId = entryId;
        lastClickMs = now;

        commitSettings(settings.withMode(ToolgunMode.CHIP_PLACER).withSelectedChip(entryId));
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, isDouble ? 1.45f : 1.2f);
        }
        if (isDouble) {
            onClose();
        }
    }

    private void toggleFavorite(String entryId) {
        List<String> updated = ChipMagazineMath.toggleFavorite(settings.favoriteChipIds(), entryId);
        commitSettings(settings.withFavorites(updated));
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.55f);
        }
    }

    private void sendMagazineAction(ToolgunMagazinePayload.Action action, int idx) {
        PacketDistributor.sendToServer(new ToolgunMagazinePayload(action, idx));
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(graphics, panelLeft, panelTop, panelW, panelH);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        // Header title
        graphics.drawString(font, title, panelLeft + 8, panelTop + 5, 0xFFFBBF24, false);

        // Highlight active category tab border
        ChipCategory[] cats = ChipCategory.values();
        for (int i = 0; i < Math.min(cats.length, categoryButtons.size()); i++) {
            if (cats[i] == activeCategory) {
                Button b = categoryButtons.get(i);
                graphics.renderOutline(b.getX() - 1, b.getY() - 1, b.getWidth() + 2, b.getHeight() + 2, 0xFFF59E0B);
            }
        }

        ItemStack tool = heldTool();
        Player player = minecraft != null ? minecraft.player : null;
        boolean creative = isCreative();

        // 1. Magazine Tier Counters Strip (clickable to unload tier)
        renderMagazineBar(graphics, mouseX, mouseY, tool, player, creative);

        // 2. Pinned Favorites Row
        renderFavoritesRow(graphics, mouseX, mouseY);

        // 3. Scrollable 2-column chip catalog grid (scissor-clipped for GUI scales 1-4)
        renderChipGrid(graphics, mouseX, mouseY, creative);

        // 4. Footer: Overflow preserved chips
        renderOverflowFooter(graphics, mouseX, mouseY, tool);
    }

    private void renderMagazineBar(GuiGraphics graphics, int mouseX, int mouseY, ItemStack tool, Player player, boolean creative) {
        ChipTier[] tiers = ChipTier.values();
        int totalW = panelW - 16;
        int pillW = (totalW - 8) / 3;
        for (int i = 0; i < tiers.length; i++) {
            ChipTier tier = tiers[i];
            int px = panelLeft + 8 + i * (pillW + 4);
            int magCount = ToolgunMagazine.getTierCount(tool, tier);
            int invCount = ToolgunMagazine.getInventoryTierCount(player, tier);
            boolean hovered = inRect(mouseX, mouseY, px, magY, pillW, 15);

            graphics.fill(px, magY, px + pillW, magY + 15, hovered ? 0xFF1F2937 : 0xFF111827);
            graphics.renderOutline(px, magY, pillW, 15, 0xCC000000 | tier.accentRgb());

            String label = tier.shortBadge() + ": " + magCount + (invCount > 0 ? " (+" + invCount + ")" : "");
            if (creative) {
                label = tier.shortBadge() + ": " + magCount + " [∞]";
            }
            graphics.drawString(font, label, px + 5, magY + 4, 0xFF000000 | tier.accentRgb(), false);
        }
    }

    private void renderFavoritesRow(GuiGraphics graphics, int mouseX, int mouseY) {
        List<String> favs = settings.favoriteChipIds();
        int labelW = 54;
        graphics.drawString(font, "Favs:", panelLeft + 8, favY + 5, 0xFF94A3B8, false);
        int startX = panelLeft + 8 + labelW - 18;
        int availW = panelW - 16 - (labelW - 18);
        int slotW = Math.max(22, (availW - (ChipMagazineMath.MAX_FAVORITES - 1) * 3) / ChipMagazineMath.MAX_FAVORITES);

        for (int i = 0; i < favs.size(); i++) {
            ChipCatalogEntry entry = ChipCatalog.getOrDefault(favs.get(i));
            int fx = startX + i * (slotW + 3);
            boolean active = entry.id().equals(settings.selectedChipId());
            boolean hovered = inRect(mouseX, mouseY, fx, favY, slotW, 18);

            int bg = active ? 0xFF2B2314 : (hovered ? 0xFF1E293B : 0xFF12161F);
            int border = active ? 0xFFFBBF24 : (0x99000000 | entry.tier().accentRgb());
            graphics.fill(fx, favY, fx + slotW, favY + 18, bg);
            graphics.renderOutline(fx, favY, slotW, 18, border);

            drawChipSprite(graphics, entry.spriteKey(), fx + 3, favY + 3, 12);
            if (slotW >= 34) {
                String shortName = font.plainSubstrByWidth(entry.displayName(), slotW - 18);
                graphics.drawString(font, shortName, fx + 17, favY + 5, active ? 0xFFFDE68A : 0xFFE2E8F0, false);
            }
            if (hovered) {
                graphics.renderTooltip(font,
                        Component.literal(entry.displayName() + " [" + entry.tier().shortBadge() + "]"),
                        mouseX, mouseY);
            }
        }
    }

    private void renderChipGrid(GuiGraphics graphics, int mouseX, int mouseY, boolean creative) {
        graphics.fill(listLeft - 1, listTop - 1, listLeft + listWidth + 1, listBottom + 1, 0xFF0E1117);
        graphics.renderOutline(listLeft - 1, listTop - 1, listWidth + 2, listBottom - listTop + 2, 0x66D97706);

        graphics.enableScissor(listLeft, listTop, listLeft + listWidth, listBottom);

        int visRows = visibleGridRows();
        int startIndex = scrollRow * COLS;
        int endIndex = Math.min(filtered.size(), (scrollRow + visRows + 1) * COLS);
        List<String> favs = settings.favoriteChipIds();

        for (int idx = startIndex; idx < endIndex; idx++) {
            ChipCatalogEntry entry = filtered.get(idx);
            int row = (idx / COLS) - scrollRow;
            int col = idx % COLS;
            int cx = listLeft + 2 + col * (colW + CARD_GAP);
            int cy = listTop + 2 + row * (CARD_H + CARD_GAP);
            int cw = colW - 2;

            boolean selected = entry.id().equals(settings.selectedChipId());
            boolean hovered = inRect(mouseX, mouseY, cx, cy, cw, CARD_H)
                    && mouseY >= listTop && mouseY <= listBottom;
            boolean hasStock = creative || availableCount(entry.tier()) > 0;
            boolean isFav = favs.contains(entry.id());

            int bg;
            if (selected) {
                bg = 0xFF2D2415;
            } else if (!hasStock) {
                bg = hovered ? 0xFF1A1D24 : 0xFF12141A;
            } else {
                bg = hovered ? 0xFF1F2937 : 0xFF161B24;
            }
            int border = selected
                    ? 0xFFFBBF24
                    : (!hasStock ? 0x55475569 : (hovered ? (0xDD000000 | entry.tier().accentRgb()) : 0x66334155));

            graphics.fill(cx, cy, cx + cw, cy + CARD_H, bg);
            graphics.renderOutline(cx, cy, cw, CARD_H, border);

            // Real 32x32 chip faceplate sprite scaled cleanly to 16x16
            drawChipSprite(graphics, entry.spriteKey(), cx + 4, cy + 5, 16);

            // Star favorite button on top-right
            int starX = cx + cw - 13;
            int starY = cy + 3;
            boolean starHover = inRect(mouseX, mouseY, starX - 2, starY - 1, 13, 11);
            graphics.drawString(font, isFav ? "\u2605" : "\u2606", starX, starY,
                    isFav ? 0xFFFACC15 : (starHover ? 0xFFE2E8F0 : 0xFF64748B), false);

            // Tier badge left of star
            String badge = hasStock ? entry.tier().shortBadge() : "Need " + entry.tier().shortBadge();
            int badgeW = font.width(badge);
            int badgeX = starX - badgeW - 4;
            int badgeColor = hasStock ? (0xFF000000 | entry.tier().accentRgb()) : 0xFFEF4444;
            graphics.drawString(font, badge, badgeX, cy + 4, badgeColor, false);

            // Chip display name
            int titleMaxW = Math.max(24, badgeX - (cx + 24) - 3);
            int nameColor = !hasStock ? 0xFF64748B : (selected ? 0xFFFDE68A : 0xFFF1F5F9);
            graphics.drawString(font, trimWidth(entry.displayName(), titleMaxW), cx + 24, cy + 4, nameColor, false);

            // Short description
            int descMaxW = Math.max(30, cw - 28);
            graphics.drawString(font, trimWidth(entry.description(), descMaxW), cx + 24, cy + 15,
                    hasStock ? 0xFF94A3B8 : 0xFF475569, false);
        }

        if (filtered.isEmpty()) {
            graphics.drawCenteredString(font, "No matching chips", listLeft + listWidth / 2, listTop + 18, 0xFF94A3B8);
        }

        graphics.disableScissor();

        // Scrollbar track & thumb
        int maxScroll = maxScrollRow();
        if (maxScroll > 0) {
            int trackX = listLeft + listWidth + 3;
            int trackH = listBottom - listTop;
            graphics.fill(trackX, listTop, trackX + 4, listBottom, 0xFF1E293B);
            int thumbH = Math.max(14, trackH * visRows / Math.max(1, totalGridRows()));
            int thumbY = listTop + (int) ((trackH - thumbH) * (scrollRow / (float) maxScroll));
            graphics.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, 0xFFD97706);
        }
    }

    private void renderOverflowFooter(GuiGraphics graphics, int mouseX, int mouseY, ItemStack tool) {
        graphics.drawString(font, Component.translatable("ui.create_brasswire.chip_browser.overflow"),
                panelLeft + 8, footerY + 2, 0xFF94A3B8, false);

        int slotX = panelLeft + 8;
        int slotY = footerY + 13;
        int slotW = Math.max(66, (panelW - 166) / ChipMagazineMath.OVERFLOW_SLOT_COUNT - 3);

        for (int i = 0; i < ChipMagazineMath.OVERFLOW_SLOT_COUNT; i++) {
            ItemStack st = ToolgunMagazine.getOverflowStack(tool, i);
            int sx = slotX + i * (slotW + 3);
            graphics.fill(sx, slotY, sx + slotW, slotY + 18, st.isEmpty() ? 0xFF10131A : 0xFF1E2430);
            graphics.renderOutline(sx, slotY, slotW, 18, st.isEmpty() ? 0x44475569 : 0xAAD97706);
            if (st.isEmpty()) {
                graphics.drawString(font, "—", sx + slotW / 2 - 2, slotY + 5, 0xFF475569, false);
            } else {
                String lbl = overflowLabel(st);
                int wipeW = 24;
                int wipeX = sx + slotW - wipeW - 2;
                boolean wipeHover = inRect(mouseX, mouseY, wipeX, slotY + 2, wipeW, 14);
                graphics.drawString(font, trimWidth(lbl, Math.max(18, slotW - wipeW - 8)), sx + 4, slotY + 5, 0xFFFDE68A, false);
                graphics.fill(wipeX, slotY + 2, wipeX + wipeW, slotY + 16, wipeHover ? 0xFF7F1D1D : 0xFF3F1D24);
                graphics.drawCenteredString(font, "Wipe", wipeX + wipeW / 2, slotY + 5, 0xFFFCA5A5);
            }
        }
    }

    private String overflowLabel(ItemStack stack) {
        SavedChipData saved = stack.get(ModDataComponents.SAVED_CHIP_CONFIG.get());
        if (saved != null && !saved.label().isEmpty()) {
            return saved.label();
        }
        return stack.getHoverName().getString();
    }

    private void drawChipSprite(GuiGraphics graphics, String spriteKey, int x, int y, int size) {
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(
                CreateBrasswire.MOD_ID, "textures/block/chip/" + spriteKey + ".png");
        graphics.blit(tex, x, y, size, size, 0.0f, 0.0f, 32, 32, 32, 32);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }

        // 1. Magazine Tier pills -> click to unload up to 64 back to inventory
        ChipTier[] tiers = ChipTier.values();
        int totalW = panelW - 16;
        int pillW = (totalW - 8) / 3;
        for (int i = 0; i < tiers.length; i++) {
            int px = panelLeft + 8 + i * (pillW + 4);
            if (inRect(mouseX, mouseY, px, magY, pillW, 15)) {
                sendMagazineAction(ToolgunMagazinePayload.Action.UNLOAD_TIER, i);
                return true;
            }
        }

        // 2. Pinned Favorites row
        List<String> favs = settings.favoriteChipIds();
        int labelW = 54;
        int startX = panelLeft + 8 + labelW - 18;
        int availW = panelW - 16 - (labelW - 18);
        int slotW = Math.max(22, (availW - (ChipMagazineMath.MAX_FAVORITES - 1) * 3) / ChipMagazineMath.MAX_FAVORITES);
        for (int i = 0; i < favs.size(); i++) {
            int fx = startX + i * (slotW + 3);
            if (inRect(mouseX, mouseY, fx, favY, slotW, 18)) {
                selectChip(favs.get(i), true);
                return true;
            }
        }

        // 3. Chip catalog grid cards (star vs card body)
        if (mouseX >= listLeft && mouseX <= listLeft + listWidth && mouseY >= listTop && mouseY <= listBottom) {
            int visRows = visibleGridRows();
            int startIndex = scrollRow * COLS;
            int endIndex = Math.min(filtered.size(), (scrollRow + visRows + 1) * COLS);
            for (int idx = startIndex; idx < endIndex; idx++) {
                ChipCatalogEntry entry = filtered.get(idx);
                int row = (idx / COLS) - scrollRow;
                int col = idx % COLS;
                int cx = listLeft + 2 + col * (colW + CARD_GAP);
                int cy = listTop + 2 + row * (CARD_H + CARD_GAP);
                int cw = colW - 2;
                if (inRect(mouseX, mouseY, cx, cy, cw, CARD_H)) {
                    int starX = cx + cw - 15;
                    if (mouseX >= starX && mouseY <= cy + 14) {
                        toggleFavorite(entry.id());
                    } else {
                        selectChip(entry.id(), true);
                    }
                    return true;
                }
            }
        }

        // 4. Overflow preserved chip slots (Wipe button vs Take slot)
        ItemStack tool = heldTool();
        int oSlotX = panelLeft + 8;
        int oSlotY = footerY + 13;
        int oSlotW = Math.max(66, (panelW - 166) / ChipMagazineMath.OVERFLOW_SLOT_COUNT - 3);
        for (int i = 0; i < ChipMagazineMath.OVERFLOW_SLOT_COUNT; i++) {
            ItemStack st = ToolgunMagazine.getOverflowStack(tool, i);
            if (st.isEmpty()) {
                continue;
            }
            int sx = oSlotX + i * (oSlotW + 3);
            if (inRect(mouseX, mouseY, sx, oSlotY, oSlotW, 18)) {
                int wipeW = 24;
                int wipeX = sx + oSlotW - wipeW - 2;
                if (mouseX >= wipeX) {
                    sendMagazineAction(ToolgunMagazinePayload.Action.WIPE_OVERFLOW, i);
                } else {
                    sendMagazineAction(ToolgunMagazinePayload.Action.TAKE_OVERFLOW, i);
                }
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxScroll = maxScrollRow();
        if (maxScroll > 0 && inRect(mouseX, mouseY, listLeft, listTop, listWidth, listBottom - listTop)) {
            int delta = scrollY > 0 ? -1 : 1;
            scrollRow = Math.max(0, Math.min(maxScroll, scrollRow + delta));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private String trimWidth(String text, int maxW) {
        if (text == null || font.width(text) <= maxW) {
            return text == null ? "" : text;
        }
        return font.plainSubstrByWidth(text, Math.max(6, maxW - 7)) + "...";
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}

package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.ManifestChipSlotModule;
import com.exotria.createbrasswire.content.logistics.CompiledManifestDataNbt;
import com.exotria.createbrasswire.content.logistics.ManifestRecipeSeeder;
import com.exotria.createbrasswire.core.logistics.CompiledManifestData;
import com.exotria.createbrasswire.core.logistics.ManifestLogic;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.RowStatus;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.TreeNode;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Two-state ({@code View} / {@code Edit}) GUI for the {@code Manifest / Recipe Chip} 3x3 module.
 *
 * <p>Kept strictly {@code 336x224 px} so header, scrollable rows, action buttons, and footer fit
 * cleanly at 1280x720 GUI Scale 3 ({@code 427x240}). Defaults to {@code View} mode when compiled,
 * or {@code Edit} mode when empty.
 */
public class ManifestChipScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 336;
    private static final int PANEL_H = 224;
    private static final int VIEW_VISIBLE_ROWS = 6;
    private static final int EDIT_VISIBLE_ROWS = 5;
    private static final int ROW_H = 22;

    private final WireGateBlockEntity be;
    private final int slot;

    private boolean editMode;
    private int scrollOffset = 0;

    private String draftTitle = "";
    private List<TreeNode> editRoots = List.of();
    private final Map<String, List<String>> tagCandidateCache = new HashMap<>();

    private EditBox titleBox;
    private EditBox seedBox;
    private EditBox qtyBox;
    private String lastTitleInput = "";
    private String lastSeedInput = "";
    private String lastQtyInput = "1";

    public ManifestChipScreen(WireGateBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.manifest_chip"));
        this.be = be;
        this.slot = slot;
        ManifestChipSlotModule mod = getModule();
        CompiledManifestData compiled = mod != null ? mod.getCompiledManifest() : CompiledManifestData.EMPTY;
        this.editMode = compiled.isEmpty();
        loadDraftFromModule(compiled);
    }

    private ManifestChipSlotModule getModule() {
        if (be.getSlot(slot).getModule() instanceof ManifestChipSlotModule mm) {
            return mm;
        }
        return null;
    }

    private void loadDraftFromModule(CompiledManifestData compiled) {
        this.draftTitle = compiled.title();
        this.lastTitleInput = compiled.title();
        this.editRoots = ManifestLogic.createRootsFromRows(
                compiled.rows(),
                this::getCachedTagCandidates
        );
        this.scrollOffset = 0;
    }

    private List<String> getCachedTagCandidates(String tagId) {
        if (tagId == null || tagId.isBlank()) {
            return List.of();
        }
        return tagCandidateCache.computeIfAbsent(tagId, ManifestRecipeSeeder::resolveTagCandidates);
    }

    private void saveInputState() {
        if (titleBox != null) {
            lastTitleInput = titleBox.getValue();
            draftTitle = lastTitleInput;
        }
        if (seedBox != null) {
            lastSeedInput = seedBox.getValue();
        }
        if (qtyBox != null) {
            lastQtyInput = qtyBox.getValue();
        }
    }

    private int panelLeft() {
        return (width - PANEL_W) / 2;
    }

    private int panelTop() {
        return Math.max(4, (height - PANEL_H) / 2);
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = panelLeft();
        int top = panelTop();

        if (editMode) {
            initEditWidgets(left, top);
        } else {
            initViewWidgets(left, top);
        }
    }

    private void initViewWidgets(int left, int top) {
        ManifestChipSlotModule mod = getModule();
        List<RowStatus> rows = mod != null ? mod.getLastRows() : List.of();
        int maxScroll = Math.max(0, rows.size() - VIEW_VISIBLE_ROWS);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.edit"),
                        btn -> {
                            CompiledManifestData current = mod != null ? mod.getCompiledManifest() : CompiledManifestData.EMPTY;
                            loadDraftFromModule(current);
                            editMode = true;
                            init();
                        })
                .bounds(left + PANEL_W - 60, top + 6, 50, 18).build());

        // Scroll controls on right edge
        addRenderableWidget(Button.builder(Component.literal("\u25B2"), btn -> {
                    if (scrollOffset > 0) {
                        scrollOffset--;
                    }
                }).bounds(left + PANEL_W - 24, top + 56, 16, 20).build());
        addRenderableWidget(Button.builder(Component.literal("\u25BC"), btn -> {
                    ManifestChipSlotModule m = getModule();
                    int total = m != null ? m.getLastRows().size() : 0;
                    if (scrollOffset < Math.max(0, total - VIEW_VISIBLE_ROWS)) {
                        scrollOffset++;
                    }
                }).bounds(left + PANEL_W - 24, top + 56 + VIEW_VISIBLE_ROWS * ROW_H - 20, 16, 20).build());

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.edit"),
                        btn -> {
                            CompiledManifestData current = mod != null ? mod.getCompiledManifest() : CompiledManifestData.EMPTY;
                            loadDraftFromModule(current);
                            editMode = true;
                            init();
                        })
                .bounds(left + 74, top + 196, 86, 20).build());

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.close"),
                        btn -> onClose())
                .bounds(left + 176, top + 196, 86, 20).build());
    }

    private void initEditWidgets(int left, int top) {
        titleBox = new EditBox(font, left + 46, top + 24, 152, 16,
                Component.translatable("screen.create_brasswire.manifest_chip.title"));
        titleBox.setMaxLength(CompiledManifestData.MAX_TITLE_LENGTH);
        titleBox.setValue(lastTitleInput);
        titleBox.setHint(Component.translatable("screen.create_brasswire.manifest_chip.title_hint"));
        addRenderableWidget(titleBox);

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.seed_hand"),
                        btn -> seedFromHand())
                .bounds(left + 204, top + 23, 68, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.create_brasswire.manifest_chip.seed_hand_tip")))
                .build());

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.view"),
                        btn -> {
                            saveInputState();
                            editMode = false;
                            scrollOffset = 0;
                            init();
                        })
                .bounds(left + 276, top + 23, 50, 18).build());

        seedBox = new EditBox(font, left + 10, top + 46, 198, 16,
                Component.translatable("screen.create_brasswire.manifest_chip.seed_hint"));
        seedBox.setMaxLength(MatchSpec.MAX_ID_LENGTH + 16);
        seedBox.setValue(lastSeedInput);
        seedBox.setHint(Component.translatable("screen.create_brasswire.manifest_chip.seed_hint"));
        addRenderableWidget(seedBox);

        qtyBox = new EditBox(font, left + 214, top + 46, 52, 16,
                Component.translatable("screen.create_brasswire.manifest_chip.qty"));
        qtyBox.setMaxLength(6);
        qtyBox.setValue(lastQtyInput);
        addRenderableWidget(qtyBox);

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.add"),
                        btn -> addSeedFromBox())
                .bounds(left + 270, top + 45, 56, 18).build());

        List<TreeNode> visible = ManifestLogic.flattenVisible(editRoots);
        int maxScroll = Math.max(0, visible.size() - EDIT_VISIBLE_ROWS);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

        int listTop = top + 72;
        for (int i = 0; i < EDIT_VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= visible.size()) {
                break;
            }
            TreeNode node = visible.get(idx);
            int rowY = listTop + i * ROW_H + 2;
            int btnX = left + PANEL_W - 26;

            if (node.depth() == 0) {
                Button removeBtn = Button.builder(Component.literal("\u00D7"), b -> {
                            saveInputState();
                            editRoots = ManifestLogic.removeRoot(editRoots, node.nodeId());
                            init();
                        })
                        .bounds(btnX - 18, rowY, 18, 18)
                        .tooltip(Tooltip.create(Component.translatable("screen.create_brasswire.manifest_chip.remove_tip")))
                        .build();
                addRenderableWidget(removeBtn);
            }

            boolean canPin = node.spec().isTag() || !node.tagCandidates().isEmpty();
            if (canPin) {
                int pinX = btnX - 38;
                Button pinBtn = Button.builder(Component.literal("\uD83D\uDCCC"), b -> {
                            saveInputState();
                            editRoots = ManifestLogic.pinTagNode(editRoots, node.nodeId(), null);
                            init();
                        })
                        .bounds(pinX, rowY, 18, 18)
                        .tooltip(Tooltip.create(Component.translatable("screen.create_brasswire.manifest_chip.pin_tip")))
                        .build();
                addRenderableWidget(pinBtn);
            }

            boolean canToggle = node.decomposed() || node.depth() < ManifestLogic.MAX_TREE_DEPTH;
            if (canToggle) {
                int decX = btnX - 58;
                Button decBtn = Button.builder(Component.literal(node.decomposed() ? "\u21B0" : "\u21B3"), b -> {
                            saveInputState();
                            Minecraft mc = Minecraft.getInstance();
                            editRoots = ManifestLogic.decomposeOrCollapse(
                                    editRoots,
                                    node.nodeId(),
                                    ManifestRecipeSeeder.forLevel(mc.level)
                            );
                            init();
                        })
                        .bounds(decX, rowY, 18, 18)
                        .tooltip(Tooltip.create(Component.translatable(node.decomposed()
                                ? "screen.create_brasswire.manifest_chip.collapse_tip"
                                : "screen.create_brasswire.manifest_chip.decompose_tip")))
                        .build();
                addRenderableWidget(decBtn);
            }
        }

        // Scroll buttons on right edge
        addRenderableWidget(Button.builder(Component.literal("\u25B2"), btn -> {
                    saveInputState();
                    if (scrollOffset > 0) {
                        scrollOffset--;
                        init();
                    }
                }).bounds(left + PANEL_W - 22, listTop, 16, 20).build());
        addRenderableWidget(Button.builder(Component.literal("\u25BC"), btn -> {
                    saveInputState();
                    int total = ManifestLogic.flattenVisible(editRoots).size();
                    if (scrollOffset < Math.max(0, total - EDIT_VISIBLE_ROWS)) {
                        scrollOffset++;
                        init();
                    }
                }).bounds(left + PANEL_W - 22, listTop + EDIT_VISIBLE_ROWS * ROW_H - 20, 16, 20).build());

        // Footer actions
        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.compile"),
                        btn -> compileAndLock())
                .bounds(left + 20, top + 196, 126, 20).build());

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.clear"),
                        btn -> {
                            saveInputState();
                            editRoots = List.of();
                            scrollOffset = 0;
                            init();
                        })
                .bounds(left + 156, top + 196, 74, 20).build());

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.manifest_chip.cancel"),
                        btn -> onClose())
                .bounds(left + 240, top + 196, 74, 20).build());
    }

    private void addSeedFromBox() {
        saveInputState();
        MatchSpec parsed = MatchSpec.parse(lastSeedInput);
        if (parsed.isEmpty()) {
            return;
        }
        int count = parsed.count() > 0 ? parsed.count() : parseQty(lastQtyInput);
        List<String> candidates = parsed.isTag() ? getCachedTagCandidates(parsed.id()) : List.of();
        editRoots = ManifestLogic.appendRoot(editRoots, parsed, count, candidates);
        lastSeedInput = "";
        init();
    }

    private void seedFromHand() {
        saveInputState();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        ItemStack handStack = mc.player.getMainHandItem();
        if (handStack.isEmpty()) {
            handStack = mc.player.getOffhandItem();
        }
        if (handStack.isEmpty()) {
            return;
        }
        ManifestRecipeSeeder.SeedResult seeded = ManifestRecipeSeeder.extractFromItemStack(mc.level, handStack);
        if (seeded.isEmpty()) {
            return;
        }
        if (lastTitleInput.isBlank() && !seeded.suggestedTitle().isBlank()) {
            draftTitle = seeded.suggestedTitle();
            lastTitleInput = draftTitle;
        }
        List<TreeNode> next = new ArrayList<>(editRoots);
        for (CompiledManifestData.ManifestRow row : seeded.rows()) {
            List<String> cands = row.spec().isTag() ? getCachedTagCandidates(row.spec().id()) : List.of();
            next = ManifestLogic.appendRoot(next, row.spec(), row.targetCount(), cands);
        }
        editRoots = next;
        mc.player.displayClientMessage(
                Component.translatable("message.create_brasswire.manifest_seeded", seeded.rows().size()),
                true
        );
        init();
    }

    private void compileAndLock() {
        saveInputState();
        CompiledManifestData compiled = ManifestLogic.compileTree(draftTitle, editRoots);
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", compiled.isEmpty() ? "clear" : "compile");
        CompiledManifestDataNbt.writeToTag(cfg, compiled);
        PacketDistributor.sendToServer(new ModuleConfigPayload(
                be.getBlockPos(), slot, "manifest_chip", cfg
        ));
        editMode = false;
        scrollOffset = 0;
        init();
    }

    private static int parseQty(String raw) {
        if (raw == null || raw.isBlank()) {
            return 1;
        }
        try {
            return Math.max(1, Math.min(CompiledManifestData.MAX_ROW_COUNT, Integer.parseInt(raw.trim())));
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    /** Bounding box used by optional JEI {@code IGhostIngredientHandler} drag-and-drop seeding. */
    public Rect2i getJeiSeedTargetArea() {
        int left = panelLeft();
        int top = panelTop();
        if (editMode) {
            return new Rect2i(left + 8, top + 44, PANEL_W - 16, 22);
        }
        return new Rect2i(left + 4, top + 4, PANEL_W - 8, 24);
    }

    /** Accepts a dropped JEI {@link ItemStack} ingredient and appends it to the breakdown tree. */
    public void acceptJeiSeedItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        saveInputState();
        Minecraft mc = Minecraft.getInstance();
        ManifestRecipeSeeder.SeedResult seeded = ManifestRecipeSeeder.extractFromItemStack(mc.level, stack);
        if (seeded.isEmpty()) {
            return;
        }
        if (!editMode) {
            ManifestChipSlotModule mod = getModule();
            if (editRoots.isEmpty() && mod != null && !mod.getCompiledManifest().isEmpty()) {
                loadDraftFromModule(mod.getCompiledManifest());
            }
            editMode = true;
        }
        if (lastTitleInput.isBlank() && !seeded.suggestedTitle().isBlank()) {
            draftTitle = seeded.suggestedTitle();
            lastTitleInput = draftTitle;
        }
        List<TreeNode> next = new ArrayList<>(editRoots);
        for (CompiledManifestData.ManifestRow row : seeded.rows()) {
            List<String> cands = row.spec().isTag() ? getCachedTagCandidates(row.spec().id()) : List.of();
            next = ManifestLogic.appendRoot(next, row.spec(), row.targetCount(), cands);
        }
        editRoots = next;
        init();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            int delta = scrollY > 0 ? -1 : 1;
            if (editMode) {
                int total = ManifestLogic.flattenVisible(editRoots).size();
                int maxScroll = Math.max(0, total - EDIT_VISIBLE_ROWS);
                int next = Math.max(0, Math.min(maxScroll, scrollOffset + delta));
                if (next != scrollOffset) {
                    saveInputState();
                    scrollOffset = next;
                    init();
                    return true;
                }
            } else {
                ManifestChipSlotModule mod = getModule();
                int total = mod != null ? mod.getLastRows().size() : 0;
                int maxScroll = Math.max(0, total - VIEW_VISIBLE_ROWS);
                scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset + delta));
                return true;
            }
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

        graphics.drawString(font, title, left + 10, top + 8, 0xFBBF24, false);

        if (editMode) {
            renderEditRows(graphics, left, top);
        } else {
            renderViewRows(graphics, left, top);
        }
    }

    private void renderViewRows(GuiGraphics graphics, int left, int top) {
        ManifestChipSlotModule mod = getModule();
        CompiledManifestData compiled = mod != null ? mod.getCompiledManifest() : CompiledManifestData.EMPTY;
        int pct = mod != null ? (int) Math.round(mod.getProgress() * 100.0) : 0;
        String titleLabel = compiled.title().isEmpty() ? "-" : compiled.title();
        boolean online = mod != null && mod.isStockOnline();

        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.manifest_chip.summary",
                        titleLabel, pct, mod != null ? mod.getCompletedRows() : 0, compiled.rowCount()),
                left + 10, top + 28, mod != null && mod.isComplete() ? 0x4ADE80 : 0xCBD5E1, false);

        Component stockStatus = online
                ? Component.translatable("screen.create_brasswire.manifest_chip.stock_online",
                        mod.getStockLabel().isEmpty() ? "Linked" : mod.getStockLabel())
                : Component.translatable("screen.create_brasswire.manifest_chip.stock_offline");
        graphics.drawString(font, stockStatus, left + 10, top + 41, online ? 0x38BDF8 : 0xF87171, false);

        int listTop = top + 56;
        int listW = PANEL_W - 36;
        graphics.fill(left + 8, listTop, left + 8 + listW, listTop + VIEW_VISIBLE_ROWS * ROW_H, 0x8010141B);

        List<RowStatus> rows = mod != null ? mod.getLastRows() : List.of();
        if (rows.isEmpty()) {
            graphics.drawCenteredString(font,
                    Component.translatable("screen.create_brasswire.manifest_chip.empty"),
                    left + 8 + listW / 2, listTop + 56, 0x64748B);
            return;
        }

        for (int i = 0; i < VIEW_VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= rows.size()) {
                break;
            }
            RowStatus row = rows.get(idx);
            int y = listTop + i * ROW_H;
            graphics.fill(left + 9, y + 1, left + 7 + listW, y + ROW_H - 1,
                    i % 2 == 0 ? 0x55222834 : 0x55181E28);

            ItemStack icon = resolveCyclingIcon(row.spec(), List.of());
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, left + 12, y + 3);
            }

            String label = shortenSpec(row.spec(), 22);
            graphics.drawString(font, label, left + 32, y + 4, 0xE2E8F0, false);

            String countText = row.inStock() + " / " + row.targetCount();
            int countColor = row.isSatisfied() ? 0x4ADE80
                    : (row.crafting() ? 0x38BDF8 : (row.craftable() ? 0xFBBF24 : 0xF87171));
            int tw = font.width(countText);
            graphics.drawString(font, countText, left + listW - tw, y + 4, countColor, false);

            // Mini horizontal progress bar
            int barX = left + 32;
            int barY = y + 15;
            int barW = listW - 32;
            graphics.fill(barX, barY, barX + barW, barY + 3, 0xFF0F172A);
            int fillW = (int) Math.round(barW * row.rowProgress());
            if (fillW > 0) {
                graphics.fill(barX, barY, barX + fillW, barY + 3, 0xFF000000 | countColor);
            }
        }
    }

    private void renderEditRows(GuiGraphics graphics, int left, int top) {
        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.manifest_chip.title"),
                left + 10, top + 28, 0xCBD5E1, false);

        int listTop = top + 72;
        int listW = PANEL_W - 34;
        graphics.fill(left + 8, listTop, left + 8 + listW, listTop + EDIT_VISIBLE_ROWS * ROW_H, 0x8010141B);

        List<TreeNode> visible = ManifestLogic.flattenVisible(editRoots);
        if (visible.isEmpty()) {
            graphics.drawCenteredString(font,
                    Component.translatable("screen.create_brasswire.manifest_chip.edit_empty"),
                    left + 8 + listW / 2, listTop + 48, 0x64748B);
            return;
        }

        for (int i = 0; i < EDIT_VISIBLE_ROWS; i++) {
            int idx = scrollOffset + i;
            if (idx >= visible.size()) {
                break;
            }
            TreeNode node = visible.get(idx);
            int y = listTop + i * ROW_H;
            graphics.fill(left + 9, y + 1, left + 7 + listW, y + ROW_H - 1,
                    i % 2 == 0 ? 0x55222834 : 0x55181E28);

            int indent = Math.min(node.depth(), ManifestLogic.MAX_TREE_DEPTH) * 8;
            ItemStack icon = resolveCyclingIcon(node.spec(), node.tagCandidates());
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, left + 11 + indent, y + 3);
            }

            String label = shortenSpec(node.spec(), 20 - node.depth()) + " \u00D7" + node.requiredCount();
            int color = node.spec().isTag() ? 0xFCD34D : (node.decomposed() ? 0x94A3B8 : 0xE2E8F0);
            graphics.drawString(font, label, left + 30 + indent, y + 7, color, false);
        }
    }

    private ItemStack resolveCyclingIcon(MatchSpec spec, List<String> knownCandidates) {
        if (spec == null || spec.isEmpty()) {
            return ItemStack.EMPTY;
        }
        String itemId = spec.id();
        if (spec.isTag()) {
            List<String> cands = (knownCandidates != null && !knownCandidates.isEmpty())
                    ? knownCandidates
                    : getCachedTagCandidates(spec.id());
            if (cands.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int idx = (int) ((System.currentTimeMillis() / 1000L) % cands.size());
            itemId = cands.get(Math.max(0, idx));
        }
        ResourceLocation rl = ResourceLocation.tryParse(itemId);
        if (rl == null) {
            return ItemStack.EMPTY;
        }
        Item item = BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
        return item != null ? new ItemStack(item) : ItemStack.EMPTY;
    }

    private static String shortenSpec(MatchSpec spec, int maxChars) {
        if (spec == null || spec.isEmpty()) {
            return "-";
        }
        String raw = spec.isTag() ? "#" + spec.id() : spec.id();
        int colon = raw.indexOf(':');
        if (colon > 0 && raw.startsWith("minecraft:")) {
            raw = raw.substring(colon + 1);
        } else if (colon > 0 && raw.startsWith("#minecraft:")) {
            raw = "#" + raw.substring("#minecraft:".length());
        }
        return raw.length() > maxChars ? raw.substring(0, Math.max(1, maxChars - 2)) + ".." : raw;
    }
}

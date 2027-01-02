package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.punchcard.PunchcardCarouselLogic;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Compact 4×4 indexed drum console GUI ({@code 312×222 px}) for the
 * {@link BrassPunchcardCarouselBlockEntity}.
 */
public class BrassPunchcardCarouselScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 312;
    private static final int PANEL_H = 222;

    private final BrassPunchcardCarouselBlockEntity carousel;
    private final Button[] slotButtons = new Button[PunchcardCarouselLogic.SLOT_COUNT];
    private int leftPos;
    private int topPos;
    private int localActive;
    private boolean localSkipEmpty;

    public BrassPunchcardCarouselScreen(BrassPunchcardCarouselBlockEntity carousel) {
        super(Component.translatable("block.create_brasswire.brass_punchcard_carousel"));
        this.carousel = carousel;
        this.localActive = carousel.getActiveIndex();
        this.localSkipEmpty = carousel.isSkipEmptyOnStep();
    }

    @Override
    protected void init() {
        clearWidgets();
        leftPos = Math.max(4, (width - PANEL_W) / 2);
        topPos = Math.max(4, (height - PANEL_H) / 2);

        int gridX = leftPos + 12;
        int gridY = topPos + 46;
        int cellW = 70;
        int cellH = 28;
        int gapX = 3;
        int gapY = 4;

        for (int i = 0; i < PunchcardCarouselLogic.SLOT_COUNT; i++) {
            final int slot = i;
            int col = i % 4;
            int row = i / 4;
            int bx = gridX + col * (cellW + gapX);
            int by = gridY + row * (cellH + gapY);

            ItemStack st = carousel.getCardInSlot(i);
            String label = buildSlotLabel(i, st);
            Button btn = Button.builder(Component.literal(label), b -> {
                localActive = slot;
                CompoundTag cfg = new CompoundTag();
                cfg.putString("Action", "select");
                cfg.putInt("Index", slot);
                sendCfg(cfg);
            }).bounds(bx, by, cellW, cellH).build();
            slotButtons[i] = btn;
            addRenderableWidget(btn);
        }

        int btnY = topPos + 186;
        addRenderableWidget(Button.builder(Component.literal("◂ Prev"), b -> {
            localActive = Math.floorMod(localActive - 1, PunchcardCarouselLogic.SLOT_COUNT);
            CompoundTag cfg = new CompoundTag();
            cfg.putString("Action", "select");
            cfg.putInt("Index", localActive);
            sendCfg(cfg);
        }).bounds(leftPos + 12, btnY, 64, 22).build());

        addRenderableWidget(Button.builder(Component.literal("Next ▸"), b -> {
            localActive = Math.floorMod(localActive + 1, PunchcardCarouselLogic.SLOT_COUNT);
            CompoundTag cfg = new CompoundTag();
            cfg.putString("Action", "select");
            cfg.putInt("Index", localActive);
            sendCfg(cfg);
        }).bounds(leftPos + 80, btnY, 64, 22).build());

        addRenderableWidget(Button.builder(
                Component.literal("Skip Empty: " + (localSkipEmpty ? "ON" : "OFF")),
                b -> {
                    localSkipEmpty = !localSkipEmpty;
                    b.setMessage(Component.literal("Skip Empty: " + (localSkipEmpty ? "ON" : "OFF")));
                    CompoundTag cfg = new CompoundTag();
                    cfg.putString("Action", "toggle_skip_empty");
                    sendCfg(cfg);
                }
        ).bounds(leftPos + 148, btnY, 92, 22).build());

        addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.card_deck.extract"),
                b -> {
                    CompoundTag cfg = new CompoundTag();
                    cfg.putString("Action", "extract");
                    cfg.putInt("Index", localActive);
                    sendCfg(cfg);
                    onClose();
                }
        ).bounds(leftPos + 244, btnY, 56, 22).build());
    }

    private String buildSlotLabel(int index, ItemStack st) {
        if (st.isEmpty()) {
            return "#" + index + " (empty)";
        }
        String name = BrassPunchcardItem.getCardData(st).cardName();
        if (name.isEmpty()) {
            return "#" + index + " Card";
        }
        String trimmed = name.length() > 7 ? name.substring(0, 7) : name;
        return "#" + index + " " + trimmed;
    }

    private void sendCfg(CompoundTag cfg) {
        PacketDistributor.sendToServer(new ModuleConfigPayload(carousel.getBlockPos(), 0, "card_carousel", cfg));
    }

    @Override
    protected void renderPanelBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(g, leftPos, topPos, PANEL_W, PANEL_H);
        g.fill(leftPos + 1, topPos + 1, leftPos + PANEL_W - 1, topPos + 24, 0xFF252D38);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(font, title, leftPos + 10, topPos + 8, 0xFFF3D28B, false);

        ItemStack activeStack = carousel.getCardInSlot(localActive);
        PunchcardData data = BrassPunchcardItem.getCardData(activeStack);
        String status = activeStack.isEmpty()
                ? "Active Slot #" + localActive + " — Empty"
                : "Active #" + localActive + ": " + (data.cardName().isEmpty() ? "Unnamed Card" : data.cardName())
                        + " (" + data.kind().serializedName() + ")";
        g.drawString(font, status, leftPos + 12, topPos + 30, activeStack.isEmpty() ? 0xFF94A3B8 : 0xFF34D399, false);

        // Draw crisp dye-stripe indicator bar & active border on every 4×4 slot button
        int gridX = leftPos + 12;
        int gridY = topPos + 46;
        int cellW = 70;
        int cellH = 28;
        int gapX = 3;
        int gapY = 4;
        for (int i = 0; i < PunchcardCarouselLogic.SLOT_COUNT; i++) {
            int col = i % 4;
            int row = i / 4;
            int bx = gridX + col * (cellW + gapX);
            int by = gridY + row * (cellH + gapY);
            ItemStack st = carousel.getCardInSlot(i);
            if (!st.isEmpty()) {
                int rgb = 0xFF000000 | BrassPunchcardItem.getStripeColorRgb(st);
                g.fill(bx + 2, by + cellH - 4, bx + cellW - 2, by + cellH - 2, rgb);
            }
            if (i == localActive) {
                g.renderOutline(bx - 1, by - 1, cellW + 2, cellH + 2, 0xFFFBBF24);
            }
        }
    }
}

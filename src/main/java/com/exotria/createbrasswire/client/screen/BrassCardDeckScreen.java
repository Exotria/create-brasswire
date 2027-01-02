package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.punchcard.PunchcardLogic;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Bidirectional stamping &amp; inspection GUI for the {@link BrassCardDeckBlockEntity}.
 * Sized to {@code 312×222 px} so it never clips vertically at 1280×720 / GUI Scale 3.
 */
public class BrassCardDeckScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 312;
    private static final int PANEL_H = 222;
    private static final int MAX_EDIT_SLOTS = PunchcardData.STANDARD_MAX_SLOTS;

    private static final int[] STRIPE_PALETTE = {
            0xD97706, // Brass Amber
            0x06B6D4, // Cyan
            0x10B981, // Emerald
            0xEF4444, // Crimson
            0x8B5CF6, // Violet
            0x3B82F6, // Cobalt
            0xF8FAFC, // Chalk White
            0x334155  // Slate
    };
    private static final String[] STRIPE_NAMES = {
            "Brass", "Cyan", "Emerald", "Crimson", "Violet", "Cobalt", "White", "Slate"
    };
    private static final String[] TYPE_TAGS = {"number", "string", "vec3", "item_filter"};
    private static final String[] TYPE_LABELS = {"Num", "Str", "Vec", "Flt"};

    private final BrassCardDeckBlockEntity deck;
    private final String[] slotTypes = new String[MAX_EDIT_SLOTS];
    private final String[] slotTexts = new String[MAX_EDIT_SLOTS];
    private final EditBox[] valueBoxes = new EditBox[4];
    private final Button[] typeButtons = new Button[4];

    private int leftPos;
    private int topPos;
    private int page = 0; // 0 = slots 1..4, 1 = slots 5..8
    private int stripeIndex = 0;
    private String cardNameDraft = "";
    private EditBox nameBox;

    public BrassCardDeckScreen(BrassCardDeckBlockEntity deck) {
        super(Component.translatable("block.create_brasswire.brass_card_deck"));
        this.deck = deck;
        PunchcardData data = deck.getCardData();
        this.cardNameDraft = data.cardName();
        for (int i = 0; i < STRIPE_PALETTE.length; i++) {
            if (STRIPE_PALETTE[i] == data.stripeColorRgb()) {
                this.stripeIndex = i;
                break;
            }
        }
        for (int i = 0; i < MAX_EDIT_SLOTS; i++) {
            WireValue v = data.isStampedRom() ? data.valueAt(i) : WireValue.ZERO;
            slotTypes[i] = PunchcardLogic.typeTagOf(v);
            slotTexts[i] = data.isStampedRom() ? rawEditString(v) : "";
        }
    }

    private static String rawEditString(WireValue v) {
        return switch (v.type()) {
            case STRING -> v.asString();
            case VECTOR -> {
                var vec = v.asVector();
                yield vec.x() + "," + vec.y() + "," + vec.z();
            }
            case ITEM_FILTER -> v.asItemFilter().formatCompact();
            default -> v.formatCompact();
        };
    }

    @Override
    protected void init() {
        clearWidgets();
        leftPos = Math.max(4, (width - PANEL_W) / 2);
        topPos = Math.max(4, (height - PANEL_H) / 2);

        ItemStack stack = deck.getCardStack();
        PunchcardData data = deck.getCardData();
        boolean hasCard = !stack.isEmpty();
        boolean canStamp = hasCard && data.isBlank();

        // Row 1: Card name + Stripe swatch cycle
        nameBox = new EditBox(font, leftPos + 12, topPos + 46, 198, 18, Component.translatable("ui.create_brasswire.card_deck.name"));
        nameBox.setMaxLength(PunchcardData.MAX_NAME_LEN);
        nameBox.setValue(cardNameDraft);
        nameBox.setEditable(canStamp);
        nameBox.setResponder(s -> cardNameDraft = s);
        addRenderableWidget(nameBox);

        addRenderableWidget(Button.builder(
                Component.literal("Stripe: " + STRIPE_NAMES[stripeIndex]),
                btn -> {
                    stripeIndex = (stripeIndex + 1) % STRIPE_PALETTE.length;
                    btn.setMessage(Component.literal("Stripe: " + STRIPE_NAMES[stripeIndex]));
                    if (hasCard && !canStamp) {
                        CompoundTag cfg = new CompoundTag();
                        cfg.putString("Action", "recolor");
                        cfg.putInt("StripeRgb", STRIPE_PALETTE[stripeIndex]);
                        sendCfg(cfg);
                    }
                }
        ).bounds(leftPos + 216, topPos + 45, 84, 20).build());

        // Rows 2..5: 4 editable value rows for active page
        for (int row = 0; row < 4; row++) {
            final int slotIdx = page * 4 + row;
            int ry = topPos + 74 + row * 26;

            int typeIdx = findTypeIndex(slotTypes[slotIdx]);
            Button tBtn = Button.builder(
                    Component.literal(TYPE_LABELS[typeIdx]),
                    btn -> {
                        saveVisibleDrafts();
                        int next = (findTypeIndex(slotTypes[slotIdx]) + 1) % TYPE_TAGS.length;
                        slotTypes[slotIdx] = TYPE_TAGS[next];
                        btn.setMessage(Component.literal(TYPE_LABELS[next]));
                    }
            ).bounds(leftPos + 38, ry, 34, 18).build();
            tBtn.active = canStamp;
            typeButtons[row] = tBtn;
            addRenderableWidget(tBtn);

            EditBox box = new EditBox(font, leftPos + 76, ry, 224, 18, Component.literal("Slot " + (slotIdx + 1)));
            box.setMaxLength(128);
            box.setValue(slotTexts[slotIdx]);
            box.setEditable(canStamp);
            box.setResponder(s -> slotTexts[slotIdx] = s);
            valueBoxes[row] = box;
            addRenderableWidget(box);
        }

        // Page toggle row
        addRenderableWidget(Button.builder(
                Component.literal(page == 0 ? "Slots 1–4 ▸" : "◂ Slots 5–8"),
                btn -> {
                    saveVisibleDrafts();
                    page = 1 - page;
                    init();
                }
        ).bounds(leftPos + 12, topPos + 184, 78, 22).build());

        Button stampManualBtn = Button.builder(
                Component.translatable("ui.create_brasswire.card_deck.stamp"),
                btn -> sendStampManual()
        ).bounds(leftPos + 96, topPos + 184, 72, 22).build();
        stampManualBtn.active = canStamp;
        addRenderableWidget(stampManualBtn);

        Button stampLiveBtn = Button.builder(
                Component.translatable("ui.create_brasswire.card_deck.stamp_live"),
                btn -> sendStampLive()
        ).bounds(leftPos + 172, topPos + 184, 68, 22).build();
        stampLiveBtn.active = canStamp;
        addRenderableWidget(stampLiveBtn);

        Button extractBtn = Button.builder(
                Component.translatable("ui.create_brasswire.card_deck.extract"),
                btn -> {
                    CompoundTag cfg = new CompoundTag();
                    cfg.putString("Action", "extract");
                    sendCfg(cfg);
                    onClose();
                }
        ).bounds(leftPos + 244, topPos + 184, 56, 22).build();
        extractBtn.active = hasCard;
        addRenderableWidget(extractBtn);
    }

    private void saveVisibleDrafts() {
        for (int row = 0; row < 4; row++) {
            int slotIdx = page * 4 + row;
            if (valueBoxes[row] != null) {
                slotTexts[slotIdx] = valueBoxes[row].getValue();
            }
        }
        if (nameBox != null) {
            cardNameDraft = nameBox.getValue();
        }
    }

    private void sendStampManual() {
        saveVisibleDrafts();
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", "stamp");
        cfg.putString("CardName", cardNameDraft);
        cfg.putInt("StripeRgb", STRIPE_PALETTE[stripeIndex]);
        ListTag slots = new ListTag();
        int max = BrassPunchcardItem.getMaxSlots(deck.getCardStack());
        for (int i = 0; i < Math.min(MAX_EDIT_SLOTS, max); i++) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Type", slotTypes[i]);
            entry.putString("Value", slotTexts[i] == null ? "" : slotTexts[i]);
            slots.add(entry);
        }
        cfg.put("Slots", slots);
        sendCfg(cfg);
        onClose();
    }

    private void sendStampLive() {
        saveVisibleDrafts();
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Action", "stamp_live");
        cfg.putString("CardName", cardNameDraft);
        cfg.putInt("StripeRgb", STRIPE_PALETTE[stripeIndex]);
        sendCfg(cfg);
        onClose();
    }

    private void sendCfg(CompoundTag cfg) {
        PacketDistributor.sendToServer(new ModuleConfigPayload(deck.getBlockPos(), 0, "card_deck", cfg));
    }

    private static int findTypeIndex(String tag) {
        for (int i = 0; i < TYPE_TAGS.length; i++) {
            if (TYPE_TAGS[i].equals(tag)) {
                return i;
            }
        }
        return 0;
    }

    @Override
    protected void renderPanelBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawBrassPanel(g, leftPos, topPos, PANEL_W, PANEL_H);
        g.fill(leftPos + 1, topPos + 1, leftPos + PANEL_W - 1, topPos + 24, 0xFF252D38);
        g.fill(leftPos + 1, topPos + 24, leftPos + PANEL_W - 1, topPos + 26, 0xFF000000 | STRIPE_PALETTE[stripeIndex]);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        g.drawString(font, title, leftPos + 10, topPos + 8, 0xFFF3D28B, false);

        ItemStack stack = deck.getCardStack();
        PunchcardData data = deck.getCardData();
        String status = stack.isEmpty() ? "No Card Slotted"
                : switch (data.kind()) {
            case BLANK -> "Blank Ready (Immutable Once Stamped)";
            case PUNCHED -> "ROM Punched (" + data.slotCount() + " slots) " + PunchcardLogic.formatHolePatternAscii(data.holePatternHash());
            case MACRO -> "Macro " + (deck.getActiveStep() + 1) + "/" + data.stepCount() + " " + PunchcardLogic.formatHolePatternAscii(data.holePatternHash());
            case CORRUPTED -> "Corrupted (" + data.corruptionMode().serializedName() + ") — Wire RawSignal & Key";
        };
        int statusCol = stack.isEmpty() ? 0xFF94A3B8 : (data.isCorrupted() ? 0xFFF87171 : (data.isBlank() ? 0xFF34D399 : 0xFF38BDF8));
        g.drawString(font, status, leftPos + 12, topPos + 31, statusCol, false);

        for (int row = 0; row < 4; row++) {
            int slotIdx = page * 4 + row;
            int ry = topPos + 79 + row * 26;
            g.drawString(font, "#" + (slotIdx + 1), leftPos + 14, ry, 0xFFD9B670, false);
        }
    }
}

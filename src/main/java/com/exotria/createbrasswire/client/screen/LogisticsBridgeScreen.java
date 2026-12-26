package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlockEntity;
import com.exotria.createbrasswire.network.LogisticsBridgeConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Configuration screen for {@link WireLogisticsBridgeBlockEntity}.
 */
public class LogisticsBridgeScreen extends AbstractBrasswireScreen {

    private final WireLogisticsBridgeBlockEntity be;
    private boolean clearFilter = false;

    private EditBox labelBox;
    private EditBox addressBox;
    private EditBox countBox;

    public LogisticsBridgeScreen(WireLogisticsBridgeBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.logistics_bridge"));
        this.be = be;
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 310) / 2;
        int top = (height - 208) / 2;

        labelBox = new EditBox(font, left + 68, top + 24, 230, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(be.getCustomLabel());
        addRenderableWidget(labelBox);

        addressBox = new EditBox(font, left + 68, top + 48, 230, 16, Component.literal("Address"));
        addressBox.setMaxLength(64);
        addressBox.setValue(be.getDefaultAddress());
        addressBox.setHint(Component.literal("Default package destination"));
        addRenderableWidget(addressBox);

        countBox = new EditBox(font, left + 128, top + 72, 68, 16, Component.literal("Default Qty"));
        countBox.setMaxLength(4);
        countBox.setValue(String.valueOf(be.getDefaultRequestCount()));
        addRenderableWidget(countBox);

        addRenderableWidget(Button.builder(Component.literal("Clear Filter"), btn -> {
            clearFilter = true;
            btn.setMessage(Component.literal("Filter Cleared"));
        }).bounds(left + 204, top + 71, 94, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 64, top + 174, 86, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 160, top + 174, 86, 20).build());
    }

    private void applyAndClose() {
        int qty = 1;
        try {
            qty = Integer.parseInt(countBox.getValue().trim());
        } catch (NumberFormatException ignored) {
            qty = 1;
        }
        PacketDistributor.sendToServer(new LogisticsBridgeConfigPayload(
                be.getBlockPos(), addressBox.getValue(), qty, clearFilter, labelBox.getValue()
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 310) / 2;
        int top = (height - 208) / 2;
        drawBrassPanel(graphics, left, top, 310, 208);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 310) / 2;
        int top = (height - 208) / 2;

        graphics.drawString(font, "Create Stock Logistics Bridge", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 28, 0xCBD5E1, false);
        graphics.drawString(font, "Address:", left + 10, top + 52, 0xCBD5E1, false);
        graphics.drawString(font, "Default Qty (1-256):", left + 10, top + 76, 0xCBD5E1, false);

        String netText = be.getNetworkId() == null
                ? "Unbound (R-click a Stock Link w/ item)"
                : (be.isNetworkReady() ? "Ready (" + be.getLastContributingLinks() + " links)" : "Bound (0 loaded links)");
        int netColor = be.isNetworkReady() ? 0x4ADE80 : 0xF87171;
        graphics.drawString(font, "Network: " + netText, left + 10, top + 104, netColor, false);

        String filterName = clearFilter || be.getFilterItem().isEmpty()
                ? "All Items (R-click block w/ item to filter)"
                : be.getFilterItem().getHoverName().getString();
        graphics.drawString(font, "Filter: " + filterName, left + 10, top + 122, 0xCBD5E1, false);
        graphics.drawString(font, "Live Count: " + be.getLastKnownCount(), left + 10, top + 140, 0x38BDF8, false);
        graphics.drawString(font, "Pulse Trigger input to request packages.", left + 10, top + 156, 0x64748B, false);
    }
}

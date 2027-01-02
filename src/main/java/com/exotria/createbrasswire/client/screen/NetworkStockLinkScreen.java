package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.logistics.NetworkStockLinkBlockEntity;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Configuration modal for {@link NetworkStockLinkBlockEntity}.
 *
 * <p>Kept strictly {@code <= 198px} tall so header, inputs, status readout, and Apply/Cancel buttons
 * fit cleanly at 1280x720 GUI Scale 3 ({@code 427x240}).
 */
public class NetworkStockLinkScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 310;
    private static final int PANEL_H = 198;

    private final NetworkStockLinkBlockEntity be;
    private EditBox labelBox;
    private EditBox filterBox;

    public NetworkStockLinkScreen(NetworkStockLinkBlockEntity be) {
        super(Component.translatable("screen.create_brasswire.network_stock_link"));
        this.be = be;
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        labelBox = new EditBox(font, left + 68, top + 24, 230, 16,
                Component.translatable("screen.create_brasswire.network_stock_link.label"));
        labelBox.setMaxLength(NetworkStockLinkLogic.MAX_LABEL_LENGTH);
        labelBox.setValue(be.getSlotCustomLabel(0));
        addRenderableWidget(labelBox);

        filterBox = new EditBox(font, left + 68, top + 48, 178, 16,
                Component.translatable("screen.create_brasswire.network_stock_link.filter"));
        filterBox.setMaxLength(NetworkStockLinkLogic.MAX_FILTER_STRING_LENGTH);
        filterBox.setValue(be.getFallbackFilter().toSpecString());
        filterBox.setHint(Component.translatable("screen.create_brasswire.network_stock_link.filter_hint"));
        addRenderableWidget(filterBox);

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.network_stock_link.clear"),
                        btn -> filterBox.setValue(""))
                .bounds(left + 250, top + 47, 48, 18).build());

        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.network_stock_link.apply"),
                        btn -> applyAndClose())
                .bounds(left + 64, top + 168, 86, 20).build());
        addRenderableWidget(Button.builder(
                        Component.translatable("screen.create_brasswire.network_stock_link.cancel"),
                        btn -> onClose())
                .bounds(left + 160, top + 168, 86, 20).build());
    }

    private void applyAndClose() {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Label", labelBox.getValue());
        cfg.putString("FallbackFilter", filterBox.getValue());
        PacketDistributor.sendToServer(new ModuleConfigPayload(
                be.getBlockPos(), 0, "network_stock_link", cfg
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        graphics.drawString(font, title, left + 10, top + 6, 0xFBBF24, false);
        graphics.drawString(font, Component.translatable("screen.create_brasswire.network_stock_link.label"),
                left + 10, top + 28, 0xCBD5E1, false);
        graphics.drawString(font, Component.translatable("screen.create_brasswire.network_stock_link.filter"),
                left + 10, top + 52, 0xCBD5E1, false);

        Component backendText = be.isOnline()
                ? Component.translatable("screen.create_brasswire.network_stock_link.status_online",
                        be.getNetworkLabel().isEmpty() ? be.getBackendId() : be.getNetworkLabel(),
                        be.getBackendId())
                : Component.translatable("screen.create_brasswire.network_stock_link.status_offline");
        graphics.drawString(font, backendText, left + 10, top + 78, be.isOnline() ? 0x4ADE80 : 0xF87171, false);

        String querySource = be.isUsingWiredQuery() ? "wired" : "fallback";
        String querySpec = be.getLastEffectiveQuery().formatCompact();
        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.network_stock_link.active_query", querySpec,
                        Component.translatable("screen.create_brasswire.network_stock_link.source." + querySource)),
                left + 10, top + 96, 0xFCD34D, false);

        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.network_stock_link.counts",
                        be.getLastInStock(),
                        be.isLastCraftable() ? "1" : "0",
                        be.isLastCrafting() ? "1" : "0"),
                left + 10, top + 114, 0x38BDF8, false);

        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.network_stock_link.total_items",
                        be.getLastTotalItems()),
                left + 10, top + 130, 0x94A3B8, false);

        graphics.drawString(font,
                Component.translatable("screen.create_brasswire.network_stock_link.hint_wire"),
                left + 10, top + 148, 0x64748B, false);
    }
}

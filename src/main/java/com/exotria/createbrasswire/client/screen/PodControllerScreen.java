package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.PodControllerSlotModule;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.seat.PodControllerLogic;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Scale-safe configuration modal ({@code 276x178}) for a 3x3 Pod / Seat Controller slot.
 */
public class PodControllerScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 276;
    private static final int PANEL_H = 178;

    private final WireGateBlockEntity gateBe;
    private final BlockPos blockPos;
    private final int slot;

    private boolean shiftDoubleTapProtect;
    private boolean clearLinkRequested;
    private boolean hasLinkSnapshot;
    private String seatSummary;
    private String statusBadge;
    private int statusColor;

    private EditBox labelBox;
    private EditBox aimRangeBox;
    private Button clearLinkBtn;

    public PodControllerScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.pod_controller"));
        this.gateBe = gateBe;
        this.blockPos = gateBe.getBlockPos();
        this.slot = slot;

        PodControllerSlotModule pod = gateBe.getSlot(slot).getModule() instanceof PodControllerSlotModule m ? m : null;
        this.shiftDoubleTapProtect = pod == null || pod.isShiftDoubleTapProtect();
        this.clearLinkRequested = false;
        this.hasLinkSnapshot = pod != null && pod.hasLink();
        if (pod != null && pod.hasLink()) {
            GridPos off = pod.getSeatOffset();
            String name = pod.getSeatLabel().isEmpty() ? "Seat" : pod.getSeatLabel();
            this.seatSummary = name + " (" + off.x() + ", " + off.y() + ", " + off.z() + ")";
            if (!pod.isAllowMount()) {
                this.statusBadge = "[Locked]";
                this.statusColor = 0xFB7185;
            } else if (pod.isOccupied()) {
                this.statusBadge = "[Occupied]";
                this.statusColor = 0x22D3EE;
            } else {
                this.statusBadge = "[Ready]";
                this.statusColor = 0x4ADE80;
            }
        } else {
            this.seatSummary = Component.translatable("ui.create_brasswire.pod.unlinked").getString();
            this.statusBadge = "[Unlinked]";
            this.statusColor = 0x94A3B8;
        }
    }

    private double currentAimRange() {
        if (gateBe.getSlot(slot).getModule() instanceof PodControllerSlotModule pod) {
            return pod.getAimRange();
        }
        return PodControllerLogic.DEFAULT_AIM_RANGE;
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        labelBox = new EditBox(font, left + 52, top + 38, 214, 16,
                Component.translatable("ui.create_brasswire.pod.label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(gateBe.getSlot(slot).getLabel());
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(shiftProtectButtonLabel(), btn -> {
            shiftDoubleTapProtect = !shiftDoubleTapProtect;
            btn.setMessage(shiftProtectButtonLabel());
        }).bounds(left + 10, top + 62, 256, 18).build());

        aimRangeBox = new EditBox(font, left + 128, top + 87, 72, 16,
                Component.translatable("ui.create_brasswire.pod.aim_range"));
        aimRangeBox.setMaxLength(8);
        aimRangeBox.setValue(formatCleanDouble(currentAimRange()));
        addRenderableWidget(aimRangeBox);

        clearLinkBtn = addRenderableWidget(Button.builder(
                Component.translatable("ui.create_brasswire.pod.clear_link"),
                btn -> {
                    clearLinkRequested = true;
                    hasLinkSnapshot = false;
                    seatSummary = Component.translatable("ui.create_brasswire.pod.unlinked").getString();
                    statusBadge = "[Unlinked]";
                    statusColor = 0x94A3B8;
                    btn.active = false;
                }
        ).bounds(left + 10, top + 111, 130, 18).build());
        clearLinkBtn.active = hasLinkSnapshot;

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.pod.apply"), btn -> applyAndClose())
                .bounds(left + 44, top + 148, 88, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.pod.cancel"), btn -> onClose())
                .bounds(left + 144, top + 148, 88, 20).build());
    }

    private Component shiftProtectButtonLabel() {
        return Component.translatable(shiftDoubleTapProtect
                ? "ui.create_brasswire.pod.shift_prot_on"
                : "ui.create_brasswire.pod.shift_prot_off");
    }

    private void applyAndClose() {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Label", labelBox != null ? labelBox.getValue() : "");
        cfg.putBoolean("ShiftProt", shiftDoubleTapProtect);
        double parsedRange = currentAimRange();
        if (aimRangeBox != null) {
            try {
                parsedRange = Double.parseDouble(aimRangeBox.getValue().trim());
            } catch (NumberFormatException ignored) {
                // Keep previous safe value on invalid numeric text
            }
        }
        cfg.putDouble("AimRange", PodControllerLogic.sanitizeAimRange(parsedRange));
        if (clearLinkRequested) {
            cfg.putBoolean("ClearLink", true);
        }
        PacketDistributor.sendToServer(new ModuleConfigPayload(blockPos, slot, "pod_controller", cfg));
        onClose();
    }

    private static String formatCleanDouble(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return Integer.toString((int) Math.rint(v));
        }
        return String.format(java.util.Locale.ROOT, "%.1f", v);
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

        Component title = Component.translatable("screen.create_brasswire.pod_controller_slot", slot + 1);
        graphics.drawString(font, title, left + 10, top + 6, 0xFBBF24, false);
        int badgeW = font.width(statusBadge);
        graphics.drawString(font, statusBadge, left + PANEL_W - 10 - badgeW, top + 6, statusColor, false);

        String trimmedSeat = font.plainSubstrByWidth(
                Component.translatable("ui.create_brasswire.pod.seat", seatSummary).getString(),
                PANEL_W - 20
        );
        graphics.drawString(font, trimmedSeat, left + 10, top + 22, 0xE2E8F0, false);

        graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.label"), left + 10, top + 42, 0xCBD5E1, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.aim_range"), left + 10, top + 91, 0xCBD5E1, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.hint"), left + 10, top + 134, 0x94A3B8, false);
    }
}

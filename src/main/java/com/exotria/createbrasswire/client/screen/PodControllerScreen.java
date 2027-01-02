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
import org.lwjgl.glfw.GLFW;

/**
 * Scale-safe configuration modal ({@code 292x216}, strictly {@code <= 228px} for 720p Scale 3)
 * for a 3x3 Pod / Seat Controller slot with {@code [Simple | Adv]} progressive disclosure,
 * {@code Seated Keybind Mode} selector, and clickable {@code AuxKey_1..4} key capture.
 */
public class PodControllerScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 292;
    private static final int PANEL_H = 216;

    private final WireGateBlockEntity gateBe;
    private final BlockPos blockPos;
    private final int slot;
    private final String advKey;

    private boolean shiftDoubleTapProtect;
    private PodControllerLogic.SeatedKeybindMode keybindMode;
    private final int[] auxKeyCodes;
    private int capturingAuxSlot = -1;
    private boolean clearLinkRequested;
    private boolean hasLinkSnapshot;
    private String seatSummary;
    private String statusBadge;
    private int statusColor;

    private EditBox labelBox;
    private EditBox aimRangeBox;
    private Button clearLinkBtn;
    private final Button[] auxKeyButtons = new Button[PodControllerLogic.AUX_KEY_COUNT];

    public PodControllerScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.pod_controller"));
        this.gateBe = gateBe;
        this.blockPos = gateBe.getBlockPos();
        this.slot = slot;
        this.advKey = nodeAdvMemoryKey(this.blockPos, this.slot);

        PodControllerSlotModule pod = gateBe.getSlot(slot).getModule() instanceof PodControllerSlotModule m ? m : null;
        this.shiftDoubleTapProtect = pod == null || pod.isShiftDoubleTapProtect();
        this.keybindMode = pod == null ? PodControllerLogic.SeatedKeybindMode.AUTO : pod.getKeybindMode();
        this.auxKeyCodes = pod == null ? PodControllerLogic.defaultAuxKeyCodes() : pod.getAuxKeyCodesCopy();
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

    private boolean hasNonDefaultAdvancedSettings() {
        if (keybindMode != PodControllerLogic.SeatedKeybindMode.AUTO) {
            return true;
        }
        return !java.util.Arrays.equals(auxKeyCodes, PodControllerLogic.defaultAuxKeyCodes());
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - PANEL_W) / 2;
        int top = Math.max(4, (height - PANEL_H) / 2);

        addSimpleAdvToggle(left + PANEL_W - 58, top + 2, 52, 14, advKey, hasNonDefaultAdvancedSettings(), this::init);

        String prevLabel = labelBox != null ? labelBox.getValue() : gateBe.getSlot(slot).getLabel();
        labelBox = new EditBox(font, left + 52, top + 36, 230, 16,
                Component.translatable("ui.create_brasswire.pod.label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(prevLabel);
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(shiftProtectButtonLabel(), btn -> {
            shiftDoubleTapProtect = !shiftDoubleTapProtect;
            btn.setMessage(shiftProtectButtonLabel());
        }).bounds(left + 10, top + 58, 134, 18).build());

        addRenderableWidget(Button.builder(keybindModeLabel(), btn -> {
            keybindMode = keybindMode.next();
            btn.setMessage(keybindModeLabel());
        }).bounds(left + 148, top + 58, 134, 18).build());

        String prevRange = aimRangeBox != null ? aimRangeBox.getValue() : formatCleanDouble(currentAimRange());
        aimRangeBox = new EditBox(font, left + 106, top + 82, 56, 16,
                Component.translatable("ui.create_brasswire.pod.aim_range"));
        aimRangeBox.setMaxLength(8);
        aimRangeBox.setValue(prevRange);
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
        ).bounds(left + 168, top + 81, 114, 18).build());
        clearLinkBtn.active = hasLinkSnapshot;

        boolean adv = isAdvancedMode(advKey);
        if (adv) {
            for (int i = 0; i < PodControllerLogic.AUX_KEY_COUNT; i++) {
                final int idx = i;
                int bx = left + 10 + (i % 2) * 138;
                int by = top + 116 + (i / 2) * 22;
                auxKeyButtons[i] = addRenderableWidget(Button.builder(auxKeyLabel(i), btn -> {
                    capturingAuxSlot = (capturingAuxSlot == idx) ? -1 : idx;
                    refreshAuxButtons();
                }).bounds(bx, by, 134, 18).build());
            }
        } else {
            java.util.Arrays.fill(auxKeyButtons, null);
            capturingAuxSlot = -1;
        }

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.pod.apply"), btn -> applyAndClose())
                .bounds(left + 52, top + PANEL_H - 28, 88, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.pod.cancel"), btn -> onClose())
                .bounds(left + 152, top + PANEL_H - 28, 88, 20).build());
    }

    private void refreshAuxButtons() {
        for (int i = 0; i < auxKeyButtons.length; i++) {
            if (auxKeyButtons[i] != null) {
                auxKeyButtons[i].setMessage(auxKeyLabel(i));
            }
        }
    }

    private Component shiftProtectButtonLabel() {
        return Component.translatable(shiftDoubleTapProtect
                ? "ui.create_brasswire.pod.shift_prot_short_on"
                : "ui.create_brasswire.pod.shift_prot_short_off");
    }

    private Component keybindModeLabel() {
        return Component.translatable(switch (keybindMode) {
            case OVERRIDE -> "ui.create_brasswire.pod.keybind_override";
            case PASSTHROUGH -> "ui.create_brasswire.pod.keybind_passthrough";
            default -> "ui.create_brasswire.pod.keybind_auto";
        });
    }

    private Component auxKeyLabel(int index) {
        if (capturingAuxSlot == index) {
            return Component.translatable("ui.create_brasswire.pod.aux_key_press", index + 1);
        }
        return Component.translatable("ui.create_brasswire.pod.aux_key_btn",
                index + 1, PodControllerLogic.formatKeyName(auxKeyCodes[index]));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (capturingAuxSlot >= 0) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                capturingAuxSlot = -1;
                refreshAuxButtons();
                return true;
            }
            auxKeyCodes[capturingAuxSlot] = PodControllerLogic.sanitizeAuxKeyCode(keyCode, capturingAuxSlot);
            capturingAuxSlot = -1;
            refreshAuxButtons();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void applyAndClose() {
        CompoundTag cfg = new CompoundTag();
        cfg.putString("Label", labelBox != null ? labelBox.getValue() : "");
        cfg.putBoolean("ShiftProt", shiftDoubleTapProtect);
        cfg.putInt("KeybindMode", keybindMode.id());
        cfg.putIntArray("AuxKeys", auxKeyCodes);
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
        graphics.drawString(font, statusBadge, left + PANEL_W - 64 - badgeW, top + 6, statusColor, false);

        String trimmedSeat = font.plainSubstrByWidth(
                Component.translatable("ui.create_brasswire.pod.seat", seatSummary).getString(),
                PANEL_W - 20
        );
        graphics.drawString(font, trimmedSeat, left + 10, top + 21, 0xE2E8F0, false);

        graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.label"), left + 10, top + 40, 0xCBD5E1, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.aim_range"), left + 10, top + 86, 0xCBD5E1, false);

        if (isAdvancedMode(advKey)) {
            graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.aux_header"),
                    left + 10, top + 104, 0xFFF59E0B, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.aux_hint"),
                    left + 10, top + 164, 0x94A3B8, false);
        } else {
            graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.simple_mouse_hint"),
                    left + 10, top + 114, 0xCBD5E1, false);
            graphics.drawString(font, Component.translatable("ui.create_brasswire.pod.hint"),
                    left + 10, top + 132, 0x94A3B8, false);
        }
    }
}

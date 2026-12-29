package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.sable.SableVehicleSensorBlockEntity;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.network.VehicleSensorConfigPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * Crisp non-blurred configuration screen for a single 3x3 chip slot on
 * {@link SableVehicleSensorBlockEntity}.
 */
public class VehicleSensorScreen extends AbstractBrasswireScreen {

    private final SableVehicleSensorBlockEntity be;
    private final int slot;
    private boolean blocksPerSecond;
    private EditBox labelBox;

    public VehicleSensorScreen(SableVehicleSensorBlockEntity be, int slot) {
        super(Component.translatable("screen.create_brasswire.vehicle_sensor"));
        this.be = be;
        this.slot = slot;
        this.blocksPerSecond = be.getSlot(slot).isBlocksPerSecond();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 310) / 2;
        int top = (height - 192) / 2;
        SableVehicleSensorBlockEntity.SensorSlot ss = be.getSlot(slot);

        labelBox = new EditBox(font, left + 56, top + 24, 242, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(ss.getLabel());
        addRenderableWidget(labelBox);

        addRenderableWidget(Button.builder(unitButtonLabel(), btn -> {
            blocksPerSecond = !blocksPerSecond;
            btn.setMessage(unitButtonLabel());
        }).bounds(left + 10, top + 48, 288, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 62, top + 158, 86, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 160, top + 158, 86, 20).build());
    }

    private Component unitButtonLabel() {
        return Component.literal("Velocity Units: " + (blocksPerSecond ? "Blocks / Second (m/s)" : "Blocks / Tick"));
    }

    private void applyAndClose() {
        PacketDistributor.sendToServer(new VehicleSensorConfigPayload(
                be.getBlockPos(),
                slot,
                blocksPerSecond,
                labelBox.getValue()
        ));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 310) / 2;
        int top = (height - 192) / 2;
        drawBrassPanel(graphics, left, top, 310, 192);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 310) / 2;
        int top = (height - 192) / 2;
        SableVehicleSensorBlockEntity.SensorSlot ss = be.getSlot(slot);

        graphics.drawString(font, "Vehicle Sensor [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 28, 0xCBD5E1, false);

        String frameText = ss.isActiveSubLevel() ? "Frame: Sable Sublevel (Active)" : "Frame: Static World";
        graphics.drawString(font, frameText, left + 10, top + 76, ss.isActiveSubLevel() ? 0x38BDF8 : 0x94A3B8, false);

        Vec3d pos = ss.getOutputValue("Position").asVector();
        double spd = ss.getOutputValue("Speed").asNumber();
        double pitch = ss.getOutputValue("Pitch").asNumber();
        double yaw = ss.getOutputValue("Yaw").asNumber();
        double roll = ss.getOutputValue("Roll").asNumber();
        double hdg = ss.getOutputValue("Heading").asNumber();

        graphics.drawString(font, String.format(Locale.ROOT, "Pos: (%.1f, %.1f, %.1f)", pos.x(), pos.y(), pos.z()),
                left + 10, top + 94, 0xE2E8F0, false);
        graphics.drawString(font, String.format(Locale.ROOT, "Speed: %.2f %s | Hdg: %.1f°",
                spd, blocksPerSecond ? "m/s" : "m/t", hdg),
                left + 10, top + 110, 0x4ADE80, false);
        graphics.drawString(font, String.format(Locale.ROOT, "Pitch: %.1f° | Yaw: %.1f° | Roll: %.1f°",
                pitch, yaw, roll),
                left + 10, top + 126, 0x38BDF8, false);
        graphics.drawString(font, "Works on Sable sublevels & moving Create contraptions.",
                left + 10, top + 142, 0x64748B, false);
    }
}

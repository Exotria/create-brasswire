package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.gate.module.VehicleSensorSlotModule;
import com.exotria.createbrasswire.content.sable.SableVehicleSensorBlockEntity;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import com.exotria.createbrasswire.network.VehicleSensorConfigPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * Crisp non-blurred configuration screen for a 3x3 Vehicle Sensor slot on either a unified
 * {@link WireGateBlockEntity} board or a legacy standalone {@link SableVehicleSensorBlockEntity}.
 */
public class VehicleSensorScreen extends AbstractBrasswireScreen {

    private final WireGateBlockEntity gateBe;
    private final SableVehicleSensorBlockEntity legacyBe;
    private final BlockPos blockPos;
    private final int slot;
    private boolean blocksPerSecond;
    private EditBox labelBox;

    public VehicleSensorScreen(WireGateBlockEntity gateBe, int slot) {
        super(Component.translatable("screen.create_brasswire.vehicle_sensor"));
        this.gateBe = gateBe;
        this.legacyBe = null;
        this.blockPos = gateBe.getBlockPos();
        this.slot = slot;
        VehicleSensorSlotModule vm = gateBe.getSlot(slot).getModule() instanceof VehicleSensorSlotModule m ? m : null;
        this.blocksPerSecond = vm == null || vm.isBlocksPerSecond();
    }

    public VehicleSensorScreen(SableVehicleSensorBlockEntity legacyBe, int slot) {
        super(Component.translatable("screen.create_brasswire.vehicle_sensor"));
        this.gateBe = null;
        this.legacyBe = legacyBe;
        this.blockPos = legacyBe.getBlockPos();
        this.slot = slot;
        this.blocksPerSecond = legacyBe.getSlot(slot).isBlocksPerSecond();
    }

    private String currentLabel() {
        return gateBe != null ? gateBe.getSlot(slot).getLabel() : legacyBe.getSlot(slot).getLabel();
    }

    private boolean isActiveSubLevel() {
        if (gateBe != null && gateBe.getSlot(slot).getModule() instanceof VehicleSensorSlotModule vm) {
            return vm.isActiveSubLevel();
        }
        return legacyBe != null && legacyBe.getSlot(slot).isActiveSubLevel();
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 310) / 2;
        int top = Math.max(4, (height - 192) / 2);

        labelBox = new EditBox(font, left + 56, top + 24, 242, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(currentLabel());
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
        String label = labelBox != null ? labelBox.getValue() : "";
        if (gateBe != null) {
            CompoundTag cfg = new CompoundTag();
            cfg.putBoolean("BlocksPerSec", blocksPerSecond);
            cfg.putString("Label", label);
            PacketDistributor.sendToServer(new ModuleConfigPayload(blockPos, slot, "sable_vehicle_sensor", cfg));
        } else {
            PacketDistributor.sendToServer(new VehicleSensorConfigPayload(
                    blockPos,
                    slot,
                    blocksPerSecond,
                    label
            ));
        }
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 310) / 2;
        int top = Math.max(4, (height - 192) / 2);
        drawBrassPanel(graphics, left, top, 310, 192);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 310) / 2;
        int top = Math.max(4, (height - 192) / 2);

        graphics.drawString(font, "Vehicle Sensor [#" + (slot + 1) + "]", left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Label:", left + 10, top + 28, 0xCBD5E1, false);

        Minecraft mc = Minecraft.getInstance();
        SableHelper.TelemetrySnapshot snap = mc.level != null ? SableHelper.sampleTelemetry(mc.level, blockPos) : null;
        boolean inSub = snap != null ? snap.inSubLevel() : isActiveSubLevel();
        String frameText = inSub ? "Frame: Sable Sublevel (Active)" : "Frame: Static World";
        graphics.drawString(font, frameText, left + 10, top + 76, inSub ? 0x38BDF8 : 0x94A3B8, false);

        Vec3d pos = snap != null ? snap.globalPosition() : Vec3d.ZERO;
        double unitScale = blocksPerSecond ? 20.0 : 1.0;
        Vec3d vel = snap != null ? snap.velocityBlocksPerTick() : Vec3d.ZERO;
        double spd = Math.sqrt(vel.x() * vel.x() + vel.y() * vel.y() + vel.z() * vel.z()) * unitScale;
        OrientationMath.EulerAngles angles = snap != null ? snap.orientation() : OrientationMath.EulerAngles.ZERO;

        graphics.drawString(font, String.format(Locale.ROOT, "Pos: (%.1f, %.1f, %.1f)", pos.x(), pos.y(), pos.z()),
                left + 10, top + 94, 0xE2E8F0, false);
        graphics.drawString(font, String.format(Locale.ROOT, "Speed: %.2f %s | Hdg: %.1f°",
                spd, blocksPerSecond ? "m/s" : "m/t", angles.headingDeg()),
                left + 10, top + 110, 0x4ADE80, false);
        graphics.drawString(font, String.format(Locale.ROOT, "Pitch: %.1f° | Yaw: %.1f° | Roll: %.1f°",
                angles.pitchDeg(), angles.yawDeg(), angles.rollDeg()),
                left + 10, top + 126, 0x38BDF8, false);
        graphics.drawString(font, "Works on Sable sublevels & moving Create contraptions.",
                left + 10, top + 142, 0x64748B, false);
    }
}

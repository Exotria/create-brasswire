package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.analog.IAnalogControlHost;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.core.analog.AnalogDragSessionMath;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.network.AnalogDragValuePayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;

/**
 * Client-side controller for direct-drag analog inputs shared by all sliders, levers, and
 * rotary selectors.
 *
 * <p>Uses NeoForge's {@link CalculatePlayerTurnEvent} with {@link #ZERO_TURN_SENSITIVITY} to lock
 * the camera with zero mixins while reading raw mouse deltas via {@code MouseHandler} velocity
 * accessors, feeding {@link AnalogDragSessionMath}, playing tactile audio ticks, rendering a
 * compact crosshair gauge, and streaming throttled C2S updates (<=20 Hz + final release).
 */
public final class ClientAnalogDragController {

    /**
     * In NeoForge 21.1 {@code MouseHandler#turnPlayer}, {@code d2 = sensitivity * 0.6F + 0.2F} and
     * {@code d3 = d2^3}; setting sensitivity to this exact zero cancels player rotation cleanly
     * without touching raw {@code accumulatedDX}/{@code accumulatedDY}.
     */
    private static final double ZERO_TURN_SENSITIVITY = -((double) 0.2F) / ((double) 0.6F);

    private static final int HUD_W = 140;
    private static final int HUD_H = 36;
    private static final int TRACK_W = 124;
    private static final int TRACK_H = 6;

    private record ActiveDrag(
            BlockPos pos,
            int slot,
            AnalogDragSessionMath session,
            boolean springReturn,
            long startedMs
    ) {}

    @Nullable
    private static ActiveDrag activeDrag = null;

    private ClientAnalogDragController() {}

    public static boolean isDragging() {
        return activeDrag != null;
    }

    /** Aborts any active drag without sending network packets (e.g., on client level unload). */
    public static void cancel() {
        activeDrag = null;
    }

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (activeDrag != null) {
            // Suppress repeated Right-click activations and accidental Left-click breaks mid-drag
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (!event.isUseItem()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) {
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult bhr)) {
            return;
        }
        BlockPos pos = bhr.getBlockPos();
        if (!(mc.level.getBlockEntity(pos) instanceof IAnalogControlHost host)) {
            return;
        }
        BlockState state = mc.level.getBlockState(pos);
        int slot = (state.getBlock() instanceof AbstractWireBlock)
                ? AbstractWireBlock.resolveHitSlot(state, mc.level, pos, bhr.getLocation())
                : 0;
        if (!host.isAnalogControlSlot(slot)) {
            return;
        }
        if (isHoldingWiringTool(player)) {
            return;
        }

        if (isHoldingWrench(player)) {
            boolean shiftDown = player.isShiftKeyDown() || mc.options.keyShift.isDown();
            if (!shiftDown) {
                event.setCanceled(true);
                event.setSwingHand(true);
                ClientScreenOpener.openAnalogControlConfig(pos, slot);
            }
            return;
        }

        var mods = host.getAnalogHardwareModifiers(slot);
        if (mods.keyedLock() && com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt.isHoldingMatchingKey(player, mods)) {
            return; // Let normal activation toggle the keyed lock
        }
        boolean shiftDown = player.isShiftKeyDown() || mc.options.keyShift.isDown();
        if (mods.safetyGuard() && !host.isAnalogGuardClosed(slot) && shiftDown) {
            return; // Let Shift+Right-click close an open safety guard
        }
        if (!host.canDirectDrag(slot, player)) {
            return;
        }
        AnalogControlSpec spec = host.getAnalogControlSpec(slot);
        if (spec == null) {
            return;
        }

        double initialValue = host.getAnalogControlValue(slot);
        activeDrag = new ActiveDrag(
                pos,
                slot,
                new AnalogDragSessionMath(spec, initialValue, mods.throttleDetents()),
                mods.springReturn(),
                Util.getMillis()
        );
        event.setCanceled(true);
        event.setSwingHand(false);
        player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.22f, 0.95f);
    }

    public static void onCalculatePlayerTurn(CalculatePlayerTurnEvent event) {
        ActiveDrag drag = activeDrag;
        if (drag == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null
                || mc.level == null
                || mc.screen != null
                || !mc.mouseHandler.isMouseGrabbed()
                || !isUseKeyPhysicallyDown(mc)) {
            finishDrag(mc.player != null && mc.level != null);
            return;
        }

        event.setCinematicCameraEnabled(false);
        event.setMouseSensitivity(ZERO_TURN_SENSITIVITY);

        double dx = mc.mouseHandler.getXVelocity();
        double dy = mc.mouseHandler.getYVelocity();
        boolean fineMode = isFineModifierDown(mc);
        AnalogDragSessionMath.DragStepResult res = drag.session.applyMouseDelta(dx, dy, fineMode);

        playAudioFeedback(mc.player, res.audioTick(), res.audioPitch());

        if (res.valueChanged() && mc.level.getBlockEntity(drag.pos) instanceof IAnalogControlHost host) {
            host.setClientDragPreview(drag.slot, res.value());
        }

        long nowMs = Util.getMillis();
        if (drag.session.shouldSendNetworkUpdate(nowMs, false)) {
            PacketDistributor.sendToServer(new AnalogDragValuePayload(drag.pos, drag.slot, res.value(), false));
            drag.session.markNetworkSent(nowMs);
        }
    }

    public static void onClientTick() {
        ActiveDrag drag = activeDrag;
        if (drag == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null
                || mc.level == null
                || mc.screen != null
                || !mc.mouseHandler.isMouseGrabbed()
                || !isUseKeyPhysicallyDown(mc)) {
            finishDrag(mc.player != null && mc.level != null);
            return;
        }

        double baseReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
        double distSqr = SableHelper.distanceSquared(mc.level, mc.player.getEyePosition(), Vec3.atCenterOf(drag.pos));
        if (!ModuleConfigPolicy.isWithinConfigReach(distSqr, baseReach)
                || !(mc.level.getBlockEntity(drag.pos) instanceof IAnalogControlHost host)
                || !host.canDirectDrag(drag.slot, mc.player)) {
            finishDrag(true);
            return;
        }

        long nowMs = Util.getMillis();
        if (drag.session.shouldSendNetworkUpdate(nowMs, false)) {
            PacketDistributor.sendToServer(
                    new AnalogDragValuePayload(drag.pos, drag.slot, drag.session.currentValue(), false));
            drag.session.markNetworkSent(nowMs);
        }
    }

    private static void finishDrag(boolean sendFinal) {
        // Clear activeDrag first so an exception can never trap the player's camera locked
        ActiveDrag ended = activeDrag;
        activeDrag = null;
        if (sendFinal && ended != null) {
            double finalValue = ended.springReturn
                    ? ended.session.spec().defaultValue()
                    : ended.session.currentValue();
            if (ended.springReturn) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.level != null && mc.level.getBlockEntity(ended.pos) instanceof IAnalogControlHost host) {
                    host.setClientDragPreview(ended.slot, finalValue);
                }
            }
            PacketDistributor.sendToServer(new AnalogDragValuePayload(ended.pos, ended.slot, finalValue, true));
        }
    }

    public static void renderHud(GuiGraphics graphics, Font font) {
        ActiveDrag drag = activeDrag;
        if (drag == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }

        boolean fineMode = isFineModifierDown(mc);
        AnalogControlSpec spec = drag.session.spec();
        double val = drag.session.currentValue();
        double norm = drag.session.normalized();
        boolean inAnyDetent = drag.session.isInAnyDetent();
        boolean inCenterDetent = drag.session.isInCenterDetent();

        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();
        int x = Math.max(4, Math.min(guiW - HUD_W - 4, guiW / 2 - HUD_W / 2));
        int y = Math.max(4, Math.min(guiH - HUD_H - 6, guiH / 2 + 14));

        int borderColor = fineMode ? 0xFF38BDF8 : 0xFFD97706;
        graphics.fill(x, y, x + HUD_W, y + HUD_H, 0xE6141821);
        graphics.renderOutline(x, y, HUD_W, HUD_H, borderColor);

        // Top row: label/style on left, formatted live value on right
        String title = spec.label().isBlank()
                ? Component.translatable("ui.create_brasswire.analog_style." + spec.style().serializedName()).getString()
                : spec.label();
        String valueText = spec.formatValue(val);
        int valueW = font.width(valueText);
        int maxTitleW = HUD_W - 16 - valueW;
        if (font.width(title) > maxTitleW && maxTitleW > 12) {
            title = font.plainSubstrByWidth(title, maxTitleW);
        }
        graphics.drawString(font, title, x + 6, y + 4, 0xFFE2E8F0, false);
        graphics.drawString(font, valueText, x + HUD_W - 6 - valueW, y + 4,
                inAnyDetent ? 0xFF4ADE80 : 0xFFFBBF24, false);

        // Middle track bar with optional bipolar detent fill, step notches, and throttle detents
        int tx = x + (HUD_W - TRACK_W) / 2;
        int ty = y + 16;
        graphics.fill(tx, ty, tx + TRACK_W, ty + TRACK_H, 0xFF1E293B);
        graphics.renderOutline(tx, ty, TRACK_W, TRACK_H, 0x66475569);

        int fillColor = inAnyDetent ? 0xFF4ADE80 : (fineMode ? 0xFF38BDF8 : 0xFFF59E0B);
        int handleX = tx + (int) Math.round(norm * (TRACK_W - 1));
        if (spec.centerDetent()) {
            int centerX = tx + TRACK_W / 2;
            int f0 = Math.min(centerX, handleX);
            int f1 = Math.max(centerX, handleX);
            if (f1 > f0) {
                graphics.fill(f0, ty + 1, f1, ty + TRACK_H - 1, fillColor);
            }
        } else if (handleX > tx + 1) {
            graphics.fill(tx + 1, ty + 1, Math.min(tx + TRACK_W - 1, handleX + 1), ty + TRACK_H - 1, fillColor);
        }

        int stepCount = spec.stepCount();
        if (stepCount > 0 && stepCount <= 24) {
            for (int i = 1; i < stepCount; i++) {
                int tickX = tx + (int) Math.round((i / (double) stepCount) * (TRACK_W - 1));
                graphics.fill(tickX, ty + 1, tickX + 1, ty + TRACK_H - 1, 0x9994A3B8);
            }
        }
        double[] detents = drag.session.detentNorms();
        for (double d : detents) {
            int dxTick = tx + (int) Math.round(d * (TRACK_W - 1));
            boolean isActiveNotch = inAnyDetent && Math.abs(norm - d) <= 1e-4;
            graphics.fill(dxTick, ty - 1, dxTick + 1, ty + TRACK_H + 1, isActiveNotch ? 0xFF4ADE80 : 0xFFCBD5E1);
        }

        int pipX = Math.max(tx, Math.min(tx + TRACK_W - 3, handleX - 1));
        graphics.fill(pipX, ty - 1, pipX + 3, ty + TRACK_H + 1, 0xFFFFFFFF);

        // Bottom hint / active modifier row
        Component status = fineMode
                ? Component.translatable("ui.create_brasswire.analog_drag.fine_active")
                : Component.translatable("ui.create_brasswire.analog_drag.hint");
        graphics.drawString(font, status, x + 6, y + 25, fineMode ? 0xFF38BDF8 : 0xFF94A3B8, false);
        if (inAnyDetent) {
            Component detentBadge = Component.translatable(inCenterDetent
                    ? "ui.create_brasswire.analog_drag.detent_badge"
                    : "ui.create_brasswire.analog_drag.detent_notch_badge");
            int bw = font.width(detentBadge);
            graphics.drawString(font, detentBadge, x + HUD_W - 6 - bw, y + 25, 0xFF4ADE80, false);
        }
    }

    private static void playAudioFeedback(
            Player player,
            AnalogDragSessionMath.AudioTickKind tick,
            float pitch
    ) {
        switch (tick) {
            case DETENT_SNAP -> player.playSound(SoundEvents.LEVER_CLICK, 0.35f, pitch);
            case STEP_TICK -> player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.20f, pitch);
            case LIMIT_THUD -> player.playSound(SoundEvents.WOODEN_BUTTON_CLICK_OFF, 0.25f, pitch);
            case NONE -> {}
        }
    }

    private static boolean isHoldingWiringTool(Player player) {
        return player.getMainHandItem().getItem() instanceof WiringToolItem
                || player.getOffhandItem().getItem() instanceof WiringToolItem;
    }

    private static boolean isHoldingWrench(Player player) {
        return player.getMainHandItem().is(Tags.Items.TOOLS_WRENCH)
                || player.getOffhandItem().is(Tags.Items.TOOLS_WRENCH);
    }

    private static boolean isUseKeyPhysicallyDown(Minecraft mc) {
        return isKeyPhysicallyDown(mc, mc.options.keyUse);
    }

    private static boolean isFineModifierDown(Minecraft mc) {
        return mc.options.keyShift.isDown()
                || (mc.player != null && mc.player.isShiftKeyDown())
                || isKeyPhysicallyDown(mc, mc.options.keyShift);
    }

    private static boolean isKeyPhysicallyDown(Minecraft mc, KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        long window = mc.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(window, key.getValue());
        }
        return mapping.isDown();
    }
}

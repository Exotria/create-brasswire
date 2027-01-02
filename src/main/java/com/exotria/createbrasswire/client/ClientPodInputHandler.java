package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.seat.PodControllerLogic;
import com.exotria.createbrasswire.core.seat.PodControllerLogic.ShiftDismountGuard;
import com.exotria.createbrasswire.network.PodPilotInputPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Client-only pilot input bridge for the Pod / Seat Controller (zero global keybinds, zero Mixins).
 *
 * <p>Costs zero work when not seated in a linked pod. Captures WASD/Space/Shift (with Shift
 * double-tap dismount protection), seated PrimaryClick (LMB), SecondaryClick (RMB), Scroll wheel,
 * and up to 4 configurable {@code [Adv]} AuxKeys via NeoForge {@link InputEvent}s + physical GLFW
 * polling. When keybind override is active ({@code Auto} with wired AuxKey or explicit
 * {@code Override}), suppresses conflicting standard {@link KeyMapping} clicks until the pilot
 * presses {@code [ESC]} to release, displaying a subtle bottom-bar HUD notice.
 */
public final class ClientPodInputHandler {
    private static boolean active = false;
    private static boolean shiftDoubleTapProtect = true;
    private static boolean overrideKeybinds = false;
    private static boolean captureScroll = false;
    private static boolean escReleased = false;
    private static int[] auxKeyCodes = PodControllerLogic.defaultAuxKeyCodes();

    private static int lastSentMask = 0;
    private static int pendingScrollDelta = 0;
    private static final ShiftDismountGuard SHIFT_GUARD = new ShiftDismountGuard();

    private ClientPodInputHandler() {}

    public static void setControlState(boolean isActive, boolean protectShift) {
        setControlState(isActive, protectShift, false, false, PodControllerLogic.defaultAuxKeyCodes());
    }

    public static void setControlState(
            boolean isActive,
            boolean protectShift,
            boolean shouldOverride,
            boolean shouldCaptureScroll,
            int[] auxCodes
    ) {
        if (!isActive) {
            reset();
            return;
        }
        if (!active) {
            SHIFT_GUARD.reset();
            lastSentMask = 0;
            pendingScrollDelta = 0;
            escReleased = false;
        }
        active = true;
        shiftDoubleTapProtect = protectShift;
        overrideKeybinds = shouldOverride;
        captureScroll = shouldCaptureScroll;
        auxKeyCodes = PodControllerLogic.sanitizeAuxKeyCodes(auxCodes);
    }

    public static void reset() {
        active = false;
        shiftDoubleTapProtect = true;
        overrideKeybinds = false;
        captureScroll = false;
        escReleased = false;
        auxKeyCodes = PodControllerLogic.defaultAuxKeyCodes();
        lastSentMask = 0;
        pendingScrollDelta = 0;
        SHIFT_GUARD.reset();
    }

    /** True while seated in a linked pod with Cockpit Key Override actively suppressing conflicting keybinds. */
    public static boolean isCockpitKeysActive() {
        Minecraft mc = Minecraft.getInstance();
        return active && overrideKeybinds && !escReleased && mc.player != null && mc.player.isPassenger();
    }

    public static void onKeyInput(InputEvent.Key event) {
        if (!active || !overrideKeybinds || escReleased) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.player.isPassenger()) {
            return;
        }
        if (event.getKey() == GLFW.GLFW_KEY_ESCAPE && event.getAction() == GLFW.GLFW_PRESS) {
            escReleased = true;
            mc.player.displayClientMessage(Component.translatable("message.create_brasswire.pod_keys_released"), true);
        }
    }

    /**
     * Suppresses conflicting standard {@link KeyMapping} activations (without Mixins) when Cockpit
     * Key Override is active, keeping core movement, camera, screenshot, and chat keys intact.
     */
    public static void onClientTickPre() {
        if (!isCockpitKeysActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            return;
        }
        for (KeyMapping km : mc.options.keyMappings) {
            if (isProtectedCoreKey(mc, km)) {
                continue;
            }
            if (km.isDown()) {
                km.setDown(false);
            }
            while (km.consumeClick()) {
                // Drain queued mod/gameplay clicks while cockpit override is active
            }
        }
    }

    private static boolean isProtectedCoreKey(Minecraft mc, KeyMapping km) {
        return km == mc.options.keyUp
                || km == mc.options.keyDown
                || km == mc.options.keyLeft
                || km == mc.options.keyRight
                || km == mc.options.keyJump
                || km == mc.options.keyShift
                || km == mc.options.keyAttack
                || km == mc.options.keyUse
                || km == mc.options.keyTogglePerspective
                || km == mc.options.keyScreenshot
                || km == mc.options.keyFullscreen
                || km == mc.options.keyChat
                || km == mc.options.keyCommand;
    }

    public static boolean onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!active || !captureScroll || escReleased) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.player.isPassenger()) {
            return false;
        }
        // Let the Brass Toolgun keep its own scroll controls if the pilot is holding one
        if (mc.player.getMainHandItem().getItem() instanceof WiringToolItem
                || mc.player.getOffhandItem().getItem() instanceof WiringToolItem) {
            return false;
        }
        double dy = event.getScrollDeltaY();
        if (Math.abs(dy) < 1e-6) {
            return false;
        }
        int step = dy > 0 ? 1 : -1;
        pendingScrollDelta = PodControllerLogic.clampScrollDelta(pendingScrollDelta + step);
        event.setCanceled(true);
        return true;
    }

    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        if (!active) {
            return;
        }
        Player player = event.getEntity();
        if (player == null || !player.isPassenger()) {
            boolean hadInput = lastSentMask != 0 || pendingScrollDelta != 0;
            reset();
            if (hadInput) {
                PacketDistributor.sendToServer(new PodPilotInputPayload(0, 0));
            }
            return;
        }

        Input in = event.getInput();
        boolean rawShift = in.shiftKeyDown;
        ShiftDismountGuard.GuardStep step = SHIFT_GUARD.step(
                rawShift,
                player.level().getGameTime(),
                shiftDoubleTapProtect
        );

        // Suppress vanilla dismount on single Shift tap/hold while keeping pilotShiftActive true.
        if (rawShift && !step.allowVanillaDismount()) {
            in.shiftKeyDown = false;
        }
        if (step.showHint()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.pod_double_tap_shift"), true);
        }

        byte baseMask = PodControllerLogic.packKeys(
                in.up,
                in.down,
                in.left,
                in.right,
                in.jumping,
                step.pilotShiftActive()
        );

        Minecraft mc = Minecraft.getInstance();
        boolean primaryClick = false;
        boolean secondaryClick = false;
        boolean aux0 = false;
        boolean aux1 = false;
        boolean aux2 = false;
        boolean aux3 = false;

        if (mc.screen == null && !escReleased) {
            long win = mc.getWindow().getWindow();
            primaryClick = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            secondaryClick = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
            aux0 = isPhysicalKeyDown(win, auxKeyCodes[0]);
            aux1 = isPhysicalKeyDown(win, auxKeyCodes[1]);
            aux2 = isPhysicalKeyDown(win, auxKeyCodes[2]);
            aux3 = isPhysicalKeyDown(win, auxKeyCodes[3]);
        }

        int extMask = PodControllerLogic.packExtendedKeys(
                baseMask, primaryClick, secondaryClick, aux0, aux1, aux2, aux3);
        int scroll = pendingScrollDelta;
        pendingScrollDelta = 0;

        if (extMask != lastSentMask || scroll != 0) {
            lastSentMask = extMask;
            PacketDistributor.sendToServer(new PodPilotInputPayload(extMask, scroll));
        }
    }

    private static boolean isPhysicalKeyDown(long window, int glfwCode) {
        return glfwCode >= 32 && InputConstants.isKeyDown(window, glfwCode);
    }

    /** Renders the subtle persistent bottom-bar release banner whenever Cockpit Key Override is active. */
    public static void renderCockpitHudNotice(GuiGraphics graphics, Font font) {
        if (!isCockpitKeysActive()) {
            return;
        }
        String text = Component.translatable("hud.create_brasswire.pod_cockpit_keys_active").getString();
        int w = font.width(text) + 12;
        int x = (graphics.guiWidth() - w) / 2;
        int y = graphics.guiHeight() - 54;
        graphics.fill(x, y - 2, x + w, y + 10, 0xBB10141C);
        graphics.renderOutline(x, y - 2, w, 12, 0xCCD97706);
        graphics.drawString(font, text, x + 6, y, 0xFFFDE68A, false);
    }
}

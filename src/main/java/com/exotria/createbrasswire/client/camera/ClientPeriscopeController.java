package com.exotria.createbrasswire.client.camera;

import com.exotria.createbrasswire.core.camera.WireCameraLogic;
import com.exotria.createbrasswire.network.PeriscopeExitPayload;
import com.exotria.createbrasswire.network.PeriscopeStatePayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 100% Mixin-free client-side Full-Screen {@code Periscope Viewport} controller.
 *
 * <p>Uses a transient client-only invisible proxy entity (never added to the level entity list)
 * passed to {@link Minecraft#setCameraEntity} paired with NeoForge's official
 * {@link ViewportEvent.ComputeCameraAngles} and {@link ViewportEvent.ComputeFov} events.
 * Pressing Shift or ESC (or losing connection) restores the player's normal camera immediately.
 */
public final class ClientPeriscopeController {

    private static boolean active = false;
    private static String label = "PERISCOPE";
    private static double camX, camY, camZ;
    private static float camYaw, camPitch, camRoll;
    private static float camZoom = 1.0f;
    private static boolean losClamped = false;

    @Nullable
    private static ArmorStand cameraProxy = null;

    private ClientPeriscopeController() {}

    public static boolean isActive() {
        return active;
    }

    public static void applyServerState(PeriscopeStatePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (!payload.active() || mc.level == null || mc.player == null) {
            exitLocal(false);
            return;
        }
        active = true;
        label = payload.label().isEmpty() ? "PERISCOPE" : payload.label();
        camX = payload.x();
        camY = payload.y();
        camZ = payload.z();
        camYaw = payload.yaw();
        camPitch = payload.pitch();
        camRoll = payload.roll();
        camZoom = (float) WireCameraLogic.clampZoom(payload.zoom());
        losClamped = payload.losClamped();

        if (cameraProxy == null || cameraProxy.level() != mc.level) {
            cameraProxy = new ArmorStand(mc.level, camX, camY - 1.62, camZ);
            cameraProxy.setInvisible(true);
            cameraProxy.setNoGravity(true);
        }
        updateProxyPose();
        if (mc.getCameraEntity() != cameraProxy) {
            mc.setCameraEntity(cameraProxy);
        }
    }

    private static void updateProxyPose() {
        if (cameraProxy == null) return;
        double baseY = camY - cameraProxy.getEyeHeight();
        cameraProxy.setPos(camX, baseY, camZ);
        cameraProxy.xo = camX;
        cameraProxy.yo = baseY;
        cameraProxy.zo = camZ;
        cameraProxy.xOld = camX;
        cameraProxy.yOld = baseY;
        cameraProxy.zOld = camZ;
        cameraProxy.setYRot(camYaw);
        cameraProxy.setXRot(camPitch);
        cameraProxy.yRotO = camYaw;
        cameraProxy.xRotO = camPitch;
        cameraProxy.yHeadRot = camYaw;
        cameraProxy.yHeadRotO = camYaw;
    }

    public static void onClientTick() {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || mc.options.keyShift.isDown()) {
            exitLocal(true);
            return;
        }
        updateProxyPose();
        if (cameraProxy != null && mc.getCameraEntity() != cameraProxy) {
            mc.setCameraEntity(cameraProxy);
        }
    }

    public static void exitLocal(boolean notifyServer) {
        if (!active && cameraProxy == null) {
            return;
        }
        active = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getCameraEntity() == cameraProxy) {
            mc.setCameraEntity(mc.player);
        }
        cameraProxy = null;
        if (notifyServer && mc.getConnection() != null) {
            PacketDistributor.sendToServer(new PeriscopeExitPayload());
        }
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active) {
            return;
        }
        event.setYaw(camYaw);
        event.setPitch(camPitch);
        event.setRoll(camRoll);
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!active || camZoom <= 1.01f) {
            return;
        }
        event.setFOV(WireCameraLogic.computeZoomedFov(event.getFOV(), camZoom));
    }

    public static void renderPeriscopeOverlay(GuiGraphics gg, DeltaTracker deltaTracker) {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) {
            return;
        }
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        Font font = mc.font;

        // Subtle brass periscope corner brackets & center crosshair
        int brass = 0xD0D8AC4E;
        int len = 18;
        gg.fill(10, 10, 10 + len, 12, brass);
        gg.fill(10, 10, 12, 10 + len, brass);
        gg.fill(w - 10 - len, 10, w - 10, 12, brass);
        gg.fill(w - 12, 10, w - 10, 10 + len, brass);
        gg.fill(10, h - 12, 10 + len, h - 10, brass);
        gg.fill(10, h - 10 - len, 12, h - 10, brass);
        gg.fill(w - 10 - len, h - 12, w - 10, h - 10, brass);
        gg.fill(w - 12, h - 10 - len, w - 10, h - 10, brass);

        int cx = w / 2;
        int cy = h / 2;
        gg.fill(cx - 8, cy, cx - 3, cy + 1, 0xA05CE6C8);
        gg.fill(cx + 4, cy, cx + 9, cy + 1, 0xA05CE6C8);
        gg.fill(cx, cy - 8, cx + 1, cy - 3, 0xA05CE6C8);
        gg.fill(cx, cy + 4, cx + 1, cy + 9, 0xA05CE6C8);

        String topBanner = String.format(Locale.ROOT, "● %s  |  ZOOM %.1fx%s",
                label, camZoom, losClamped ? "  [LOS CLAMP]" : "");
        int tw = font.width(topBanner);
        gg.fill(cx - tw / 2 - 6, 8, cx + tw / 2 + 6, 22, 0xAA14181E);
        gg.drawString(font, topBanner, cx - tw / 2, 11, 0xFFF2D68A, false);

        String exitHint = "Press SHIFT or ESC to exit Periscope";
        int hw = font.width(exitHint);
        gg.fill(cx - hw / 2 - 6, h - 24, cx + hw / 2 + 6, h - 10, 0xAA14181E);
        gg.drawString(font, exitHint, cx - hw / 2, h - 21, 0xFFE6EEF4, false);
    }
}

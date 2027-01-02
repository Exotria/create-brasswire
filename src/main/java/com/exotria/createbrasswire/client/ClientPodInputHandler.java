package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.core.seat.PodControllerLogic;
import com.exotria.createbrasswire.core.seat.PodControllerLogic.ShiftDismountGuard;
import com.exotria.createbrasswire.network.PodPilotInputPayload;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Client-only pilot input bridge for the Pod / Seat Controller.
 *
 * <p>Costs zero work when not seated in a linked pod. When active, runs {@link ShiftDismountGuard}
 * inside {@link MovementInputUpdateEvent} (which fires before {@code LocalPlayer#rideTick} and
 * {@code ServerboundPlayerInputPacket}) to provide zero-mixin Shift double-tap dismount protection
 * while transmitting delta-only 6-bit key masks to the server.
 */
public final class ClientPodInputHandler {
    private static boolean active = false;
    private static boolean shiftDoubleTapProtect = true;
    private static byte lastSentMask = 0;
    private static final ShiftDismountGuard SHIFT_GUARD = new ShiftDismountGuard();

    private ClientPodInputHandler() {}

    public static void setControlState(boolean isActive, boolean protectShift) {
        if (!isActive) {
            reset();
            return;
        }
        if (!active) {
            SHIFT_GUARD.reset();
            lastSentMask = 0;
        }
        active = true;
        shiftDoubleTapProtect = protectShift;
    }

    public static void reset() {
        active = false;
        shiftDoubleTapProtect = true;
        lastSentMask = 0;
        SHIFT_GUARD.reset();
    }

    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        if (!active) {
            return;
        }
        Player player = event.getEntity();
        if (player == null || !player.isPassenger()) {
            boolean hadInput = lastSentMask != 0;
            reset();
            if (hadInput) {
                PacketDistributor.sendToServer(new PodPilotInputPayload((byte) 0));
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

        byte mask = PodControllerLogic.packKeys(
                in.up,
                in.down,
                in.left,
                in.right,
                in.jumping,
                step.pilotShiftActive()
        );
        if (mask != lastSentMask) {
            lastSentMask = mask;
            PacketDistributor.sendToServer(new PodPilotInputPayload(mask));
        }
    }
}

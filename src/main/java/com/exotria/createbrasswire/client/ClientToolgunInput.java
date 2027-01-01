package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.client.hud.PortSelectorState;
import com.exotria.createbrasswire.client.screen.ToolgunRadialScreen;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.ToolgunGestureState;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.network.ToolPortSelectPayload;
import com.exotria.createbrasswire.network.ToolSettingsPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side controller for the Multi-Mode Brass Toolgun's zero-keybind controls:
 * <ul>
 *     <li><b>Hold {@code Shift + Right-click} (anywhere):</b> Opens {@link ToolgunRadialScreen};
 *         releasing Right-click commits the hovered mode.</li>
 *     <li><b>Quick-Tap {@code Shift + Right-click} (anywhere):</b> Opens the active mode's UI
 *         (Toolgun Settings / future Chip Browser).</li>
 *     <li><b>{@code Shift + Left-click} (in {@code Wire} mode):</b> Unwires the aimed input port,
 *         pops the last routing waypoint, or cancels a pending wire without breaking blocks.</li>
 * </ul>
 */
public final class ClientToolgunInput {

    private static final ToolgunGestureState GESTURE = new ToolgunGestureState();

    private ClientToolgunInput() {}

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) {
            return;
        }
        ItemStack tool = findHeldTool(player);
        if (tool.isEmpty()) {
            return;
        }

        // Shift + Right-click anywhere -> Hold for Radial Wheel / Quick-Tap for Active-Mode UI
        if (event.isUseItem() && player.isShiftKeyDown()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            if (GESTURE.phase() == ToolgunGestureState.Phase.IDLE) {
                GESTURE.beginPress(Util.getMillis());
            }
            return;
        }

        // Shift + Left-click in Wire mode -> Unwire selected input / Pop waypoint / Cancel pending
        if (event.isAttack() && player.isShiftKeyDown() && WiringToolItem.getMode(tool) == ToolgunMode.WIRE) {
            event.setCanceled(true);
            event.setSwingHand(false);
            handleShiftLeftClickWire(mc, tool);
        }
    }

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            GESTURE.cancel();
            return;
        }
        ItemStack tool = findHeldTool(player);
        if (tool.isEmpty()) {
            if (GESTURE.phase() != ToolgunGestureState.Phase.IDLE) {
                GESTURE.cancel();
                if (mc.screen instanceof ToolgunRadialScreen radial) {
                    radial.cancelAndClose();
                }
            }
            return;
        }
        if (GESTURE.phase() == ToolgunGestureState.Phase.IDLE) {
            return;
        }

        // Use physical GLFW key/mouse state because Minecraft#setScreen calls KeyMapping.releaseAll(),
        // which clears mc.options.keyUse.isDown() the instant the radial wheel opens.
        boolean useDown = isUseKeyPhysicallyDown(mc);
        ToolgunGestureState.Outcome outcome = GESTURE.update(Util.getMillis(), useDown);
        switch (outcome) {
            case QUICK_TAP -> ClientScreenOpener.openToolActiveModeUi(WiringToolItem.getSettings(tool));
            case OPEN_RADIAL_WHEEL -> ClientScreenOpener.openToolRadialWheel(WiringToolItem.getSettings(tool));
            case COMMIT_WHEEL -> {
                if (mc.screen instanceof ToolgunRadialScreen radial) {
                    radial.commitAndClose();
                }
            }
            case NONE -> {}
        }
    }

    /** Normalized {@code [0..1]} hold progress while waiting for the radial wheel threshold. */
    public static float getHoldProgress() {
        return GESTURE.holdProgress(Util.getMillis());
    }

    public static void cancelGesture() {
        GESTURE.cancel();
    }

    /**
     * Applies a newly selected {@link ToolgunMode} optimistically on the client and syncs it to
     * the server via {@link ToolSettingsPayload}.
     */
    public static void applyModeSelection(ToolgunMode mode) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mode == null) {
            return;
        }
        ItemStack tool = findHeldTool(player);
        if (tool.isEmpty()) {
            return;
        }
        WiringToolSettings next = WiringToolItem.getSettings(tool).withMode(mode);
        tool.set(ModDataComponents.TOOL_SETTINGS.get(), next);
        if (mode != ToolgunMode.WIRE) {
            tool.remove(ModDataComponents.PENDING_WIRE.get());
        }
        PacketDistributor.sendToServer(new ToolSettingsPayload(next));
        player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.45f, 1.35f);
        player.displayClientMessage(
                Component.translatable("message.create_brasswire.toolgun_mode_switched",
                        Component.translatable(mode.nameTranslationKey())),
                true
        );
    }

    private static void handleShiftLeftClickWire(Minecraft mc, ItemStack tool) {
        PendingWireSelection pending = tool.get(ModDataComponents.PENDING_WIRE.get());
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bhr && mc.level != null) {
            BlockPos pos = bhr.getBlockPos();
            if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
                BlockState state = mc.level.getBlockState(pos);
                int slot = AbstractWireBlock.resolveHitSlot(state, mc.level, pos, bhr.getLocation());
                WireNode node = be.getNodeForSlot(slot);
                if (node != null) {
                    String selectedPort = PortSelectorState.getSelectedPort(
                            pos, slot, node, PortDirection.INPUT, pending, mc.level);
                    PacketDistributor.sendToServer(new ToolPortSelectPayload(
                            pos, slot, selectedPort, ToolPortSelectPayload.Action.CLEAR_PORT, 0.5, 0.5, 0.5));
                    return;
                }
            }
        }
        if (pending != null) {
            ToolPortSelectPayload.Action action = pending.waypoints().isEmpty()
                    ? ToolPortSelectPayload.Action.CANCEL_PENDING
                    : ToolPortSelectPayload.Action.POP_WAYPOINT;
            PacketDistributor.sendToServer(new ToolPortSelectPayload(BlockPos.ZERO, 0, "", action, 0.0, 0.0, 0.0));
        }
    }

    private static boolean isUseKeyPhysicallyDown(Minecraft mc) {
        InputConstants.Key key = mc.options.keyUse.getKey();
        long window = mc.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(window, key.getValue());
        }
        return mc.options.keyUse.isDown();
    }

    private static ItemStack findHeldTool(Player player) {
        if (player.getMainHandItem().getItem() instanceof WiringToolItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof WiringToolItem) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }
}

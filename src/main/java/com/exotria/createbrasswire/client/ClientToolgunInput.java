package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.client.hud.PortSelectorState;
import com.exotria.createbrasswire.client.render.WireLevelRenderer;
import com.exotria.createbrasswire.client.screen.ToolgunRadialScreen;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.ToolgunGestureState;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.network.DyeWirePayload;
import com.exotria.createbrasswire.network.ToolPortSelectPayload;
import com.exotria.createbrasswire.network.ToolSettingsPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side controller for the Multi-Mode Brass Toolgun's zero-keybind controls and direct
 * Vanilla Dye wire recoloring:
 * <ul>
 *     <li><b>Hold {@code Shift + Right-click} (anywhere):</b> Opens {@link ToolgunRadialScreen};
 *         releasing Right-click commits the hovered mode.</li>
 *     <li><b>Quick-Tap {@code Shift + Right-click} (anywhere):</b> Opens the active mode's UI
 *         (Toolgun Settings / future Chip Browser).</li>
 *     <li><b>{@code Shift + Left-click} (in {@code Wire} mode):</b> Unwires the aimed input port,
 *         pops the last routing waypoint, or cancels a pending wire without breaking blocks.</li>
 *     <li><b>Vanilla Dye Right-click:</b> Recolors a targeted wire span (or wired chip slot)
 *         in-place with zero simulation overhead.</li>
 * </ul>
 */
public final class ClientToolgunInput {

    private static final ToolgunGestureState GESTURE = new ToolgunGestureState();
    private static boolean useKeyWasPhysicallyDown = false;

    private ClientToolgunInput() {}

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) {
            return;
        }

        // Vanilla Dye right-click on an existing wire span (or wired chip slot) recolors it in-place
        if (event.isUseItem() && !(player.getMainHandItem().getItem() instanceof WiringToolItem)) {
            InteractionHand dyeHand = findHeldDyeHand(player);
            if (dyeHand != null && tryDyeAimedWire(mc, player, dyeHand)) {
                event.setCanceled(true);
                event.setSwingHand(true);
                return;
            }
        }

        ItemStack tool = findHeldTool(player);
        if (tool.isEmpty()) {
            return;
        }

        // Check both player sneak state and raw keyShift binding so same-tick Shift+Click never leaks
        boolean shiftDown = player.isShiftKeyDown() || mc.options.keyShift.isDown();

        // Shift + Right-click anywhere -> Hold for Radial Wheel / Quick-Tap for Active-Mode UI
        if (event.isUseItem() && shiftDown) {
            event.setCanceled(true);
            event.setSwingHand(false);
            if (GESTURE.phase() == ToolgunGestureState.Phase.IDLE) {
                GESTURE.beginPress(Util.getMillis());
            }
            return;
        }

        // Plain Right-click in Wire mode with Opt-In Allow Wire Splice enabled (off by default)
        ToolgunMode activeMode = WiringToolItem.getMode(tool);
        if (event.isUseItem() && !shiftDown && activeMode == ToolgunMode.WIRE
                && WiringToolItem.getSettings(tool).allowWireSplice()
                && !tool.has(ModDataComponents.PENDING_WIRE.get())) {
            double reach = WiringToolItem.getEffectiveReach(tool);
            double maxPick = Math.min(reach, Math.max(5.5, player.blockInteractionRange() + 1.0));
            double blockDist = (mc.hitResult instanceof BlockHitResult bhr)
                    ? player.getEyePosition().distanceTo(bhr.getLocation())
                    : maxPick + 1.0;
            WireLevelRenderer.PickedWire picked = WireLevelRenderer.pickAimedWire(mc.level, player, maxPick);
            if (picked != null && picked.rayDistance() <= blockDist + 0.12) {
                PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunSpecialActionPayload(
                        com.exotria.createbrasswire.network.ToolgunSpecialActionPayload.Action.SPLICE_WIRE,
                        picked.receiverPos(), picked.receiverSlot(), 0, picked.inputPortId()));
                event.setCanceled(true);
                event.setSwingHand(true);
                return;
            }
        }

        // Plain Right-click in Utility (Conceal / Tidy / Linker-on-entity)
        if (event.isUseItem() && !shiftDown && activeMode == ToolgunMode.UTILITY) {
            var sub = WiringToolItem.getSettings(tool).utilitySubMode();
            if (sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.CONCEAL
                    || sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.TIDY) {
                boolean wholeBlock = WiringToolItem.getSettings(tool).wholeBlockScope();
                com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action act =
                        sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.CONCEAL
                                ? com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action.CONCEAL
                                : com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action.TIDY;
                if (trySendWireUtility(mc, player, act, wholeBlock)) {
                    event.setCanceled(true);
                    event.setSwingHand(true);
                    return;
                }
            }
            if (sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.LINKER
                    && mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult ehr) {
                PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunSpecialActionPayload(
                        com.exotria.createbrasswire.network.ToolgunSpecialActionPayload.Action.LINK_ENTITY,
                        BlockPos.ZERO, 0, ehr.getEntity().getId(), ""));
                event.setCanceled(true);
                event.setSwingHand(true);
                return;
            }
        }

        // Shift + Left-click in Wire mode -> Unwire selected input / Pop waypoint / Cancel pending
        if (event.isAttack() && shiftDown && activeMode == ToolgunMode.WIRE) {
            event.setCanceled(true);
            event.setSwingHand(false);
            handleShiftLeftClickWire(mc, tool);
            return;
        }

        // Shift + Left-click in Chip Placer mode -> Smart Reclaim (stateless) or Preserve (stateful)
        if (event.isAttack() && shiftDown && activeMode == ToolgunMode.CHIP_PLACER) {
            event.setCanceled(true);
            event.setSwingHand(false);
            handleShiftLeftClickReclaim(mc);
            return;
        }

        // Shift + Left-click in Utility mode -> Tidy Restyle, Conceal Clear, Copy Chip, Copy Board, or Ruler Paste
        if (event.isAttack() && shiftDown && activeMode == ToolgunMode.UTILITY) {
            var sub = WiringToolItem.getSettings(tool).utilitySubMode();
            if (sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.TIDY) {
                event.setCanceled(true);
                event.setSwingHand(false);
                trySendWireUtility(mc, player,
                        com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action.RESTYLE,
                        WiringToolItem.getSettings(tool).wholeBlockScope());
                return;
            }
            if (sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.CONCEAL) {
                event.setCanceled(true);
                event.setSwingHand(false);
                trySendWireUtility(mc, player,
                        com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action.CLEAR_WIRES,
                        WiringToolItem.getSettings(tool).wholeBlockScope());
                return;
            }
            if (sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.COPY_PASTE
                    && mc.hitResult instanceof BlockHitResult bhr) {
                BlockPos pos = bhr.getBlockPos();
                if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity) {
                    int slot = AbstractWireBlock.resolveHitSlot(
                            mc.level.getBlockState(pos), mc.level, pos, bhr.getLocation());
                    event.setCanceled(true);
                    event.setSwingHand(false);
                    PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunSpecialActionPayload(
                            com.exotria.createbrasswire.network.ToolgunSpecialActionPayload.Action.COPY_CHIP_CONFIG,
                            pos, slot, 0, ""));
                    return;
                }
            }
            if (sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.DUPLICATOR
                    && mc.hitResult instanceof BlockHitResult bhr) {
                event.setCanceled(true);
                event.setSwingHand(false);
                PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunSpecialActionPayload(
                        com.exotria.createbrasswire.network.ToolgunSpecialActionPayload.Action.COPY_BOARD,
                        bhr.getBlockPos(), 0, 0, ""));
                return;
            }
            if (sub == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.RULER
                    && mc.hitResult instanceof BlockHitResult bhr) {
                BlockPos pos = bhr.getBlockPos();
                if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity) {
                    int slot = AbstractWireBlock.resolveHitSlot(
                            mc.level.getBlockState(pos), mc.level, pos, bhr.getLocation());
                    event.setCanceled(true);
                    event.setSwingHand(false);
                    PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunSpecialActionPayload(
                            com.exotria.createbrasswire.network.ToolgunSpecialActionPayload.Action.APPLY_RULER_TO_CONSTANT,
                            pos, slot, 0, ""));
                }
            }
        }
    }

    private static boolean trySendWireUtility(
            Minecraft mc,
            Player player,
            com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action action,
            boolean wholeBlock
    ) {
        if (mc.level == null) {
            return false;
        }
        double reach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
        double maxPick = Math.min(reach, Math.max(5.5, player.blockInteractionRange() + 1.0));
        double blockDist = (mc.hitResult instanceof BlockHitResult bhr)
                ? player.getEyePosition().distanceTo(bhr.getLocation())
                : maxPick + 1.0;

        if (!wholeBlock && action != com.exotria.createbrasswire.network.ToolgunUtilityPayload.Action.CLEAR_WIRES) {
            WireLevelRenderer.PickedWire picked = WireLevelRenderer.pickAimedWire(mc.level, player, maxPick);
            if (picked != null && picked.rayDistance() <= blockDist + 0.15) {
                PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunUtilityPayload(
                        action, picked.receiverPos(), picked.receiverSlot(), picked.inputPortId(), false, ""));
                return true;
            }
        }
        if (mc.hitResult instanceof BlockHitResult bhr) {
            BlockPos pos = bhr.getBlockPos();
            if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
                BlockState state = mc.level.getBlockState(pos);
                int slot = AbstractWireBlock.resolveHitSlot(state, mc.level, pos, bhr.getLocation());
                if (be.isSlotOccupied(slot)) {
                    PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunUtilityPayload(
                            action, pos, slot, "", wholeBlock, ""));
                    return true;
                }
            }
        }
        return false;
    }

    private static void handleShiftLeftClickReclaim(Minecraft mc) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult bhr)) {
            return;
        }
        BlockPos pos = bhr.getBlockPos();
        if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
            BlockState state = mc.level.getBlockState(pos);
            int slot = AbstractWireBlock.resolveHitSlot(state, mc.level, pos, bhr.getLocation());
            if (be.isSlotOccupied(slot)) {
                PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunReclaimPayload(pos, slot));
            }
        }
    }

    private static InteractionHand findHeldDyeHand(Player player) {
        if (player.getMainHandItem().getItem() instanceof DyeItem) {
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().getItem() instanceof DyeItem) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    private static boolean tryDyeAimedWire(Minecraft mc, Player player, InteractionHand dyeHand) {
        if (mc.level == null) {
            return false;
        }
        double reach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
        double maxPick = Math.min(reach, Math.max(5.5, player.blockInteractionRange() + 1.0));
        double blockDist = (mc.hitResult instanceof BlockHitResult bhr)
                ? player.getEyePosition().distanceTo(bhr.getLocation())
                : maxPick + 1.0;

        WireLevelRenderer.PickedWire picked = WireLevelRenderer.pickAimedWire(mc.level, player, maxPick);
        if (picked != null && picked.rayDistance() <= blockDist + 0.15) {
            PacketDistributor.sendToServer(new DyeWirePayload(
                    picked.receiverPos(), picked.receiverSlot(), picked.inputPortId(), dyeHand));
            return true;
        }

        if (mc.hitResult instanceof BlockHitResult bhr) {
            BlockPos pos = bhr.getBlockPos();
            if (mc.level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
                BlockState state = mc.level.getBlockState(pos);
                int slot = AbstractWireBlock.resolveHitSlot(state, mc.level, pos, bhr.getLocation());
                WireNode node = be.getNodeForSlot(slot);
                if (node != null && !node.getInputConnections().isEmpty()) {
                    PacketDistributor.sendToServer(new DyeWirePayload(pos, slot, "", dyeHand));
                    return true;
                }
            }
        }
        return false;
    }

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            GESTURE.cancel();
            useKeyWasPhysicallyDown = false;
            return;
        }
        ItemStack tool = findHeldTool(player);
        if (tool.isEmpty()) {
            if (GESTURE.phase() != ToolgunGestureState.Phase.IDLE) {
                GESTURE.cancel();
                useKeyWasPhysicallyDown = false;
                if (mc.screen instanceof ToolgunRadialScreen radial) {
                    radial.cancelAndClose();
                }
            }
            return;
        }
        if (GESTURE.phase() == ToolgunGestureState.Phase.IDLE) {
            return;
        }

        boolean useDown = mc.options.keyUse.isDown() || isUseKeyPhysicallyDown(mc);
        ToolgunGestureState.Outcome outcome = GESTURE.update(Util.getMillis(), useDown);
        switch (outcome) {
            case OPEN_RADIAL_WHEEL -> ClientScreenOpener.openToolRadialWheel(WiringToolItem.getSettings(tool));
            case LONG_PRESS_UNUSED, NONE -> {}
        }
    }

    /** Normalized {@code [0..1]} hold progress while waiting for the radial wheel threshold. */
    public static float getHoldProgress() {
        return GESTURE.holdProgress(Util.getMillis());
    }

    public static void cancelGesture() {
        GESTURE.cancel();
        useKeyWasPhysicallyDown = false;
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
            IWireNode endpoint = BrasswireCapabilities.resolveAnySide(mc.level, pos, bhr.getDirection());
            if (endpoint != null) {
                BlockState state = mc.level.getBlockState(pos);
                int slot = endpoint.resolveHitSlot(state, mc.level, pos, bhr.getLocation());
                WireNode node = endpoint.getNodeForSlot(slot);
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

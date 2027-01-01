package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.client.hud.PortSelectorState;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.network.ToolPortSelectPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Multi-Mode Brass Toolgun supporting tunnel-proof {@link #onItemUseFirst} GUI suppression,
 * Hold/Tap {@code Shift + Right-click} Radial Mode Wheel switching, dedicated {@code Configure}
 * mode, point-to-point typed wiring on 3x3 chip grids, custom wire styling, and cable-routing
 * waypoints.
 */
public class WiringToolItem extends Item {

    public WiringToolItem(Properties properties) {
        super(properties);
    }

    public static WiringToolSettings getSettings(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return WiringToolSettings.DEFAULT;
        }
        return stack.getOrDefault(ModDataComponents.TOOL_SETTINGS.get(), WiringToolSettings.DEFAULT);
    }

    public static ToolgunMode getMode(ItemStack stack) {
        return getSettings(stack).mode();
    }

    public static boolean hasPrecisionLens(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && Boolean.TRUE.equals(stack.get(ModDataComponents.PRECISION_LENS_INSTALLED.get()));
    }

    public static double getEffectiveReach(ItemStack stack) {
        double base = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
        return com.exotria.createbrasswire.core.tool.ToolgunReachMath.effectiveToolReach(base, hasPrecisionLens(stack));
    }

    public static double getEffectiveWireLength(ItemStack stack, double baseMaxLength) {
        return com.exotria.createbrasswire.core.tool.ToolgunReachMath.effectiveWireLength(
                baseMaxLength, hasPrecisionLens(stack));
    }

    /**
     * Allows players to install a {@link PrecisionLensItem} onto the Brass Toolgun by right-clicking
     * the Lens onto the Toolgun directly inside their inventory.
     */
    @Override
    public boolean overrideOtherStackedOnMe(
            ItemStack stack,
            ItemStack other,
            net.minecraft.world.inventory.Slot slot,
            net.minecraft.world.inventory.ClickAction action,
            Player player,
            net.minecraft.world.entity.SlotAccess access
    ) {
        if (action == net.minecraft.world.inventory.ClickAction.SECONDARY
                && other.getItem() instanceof PrecisionLensItem
                && !hasPrecisionLens(stack)) {
            stack.set(ModDataComponents.PRECISION_LENS_INSTALLED.get(), Boolean.TRUE);
            other.shrink(1);
            player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7f, 1.45f);
            return true;
        }
        return super.overrideOtherStackedOnMe(stack, other, slot, action, player, access);
    }

    /**
     * Runs BEFORE the target block's {@code useItemOn}/{@code useWithoutItem} so plain Right-clicks
     * execute the active Toolgun mode and suppress foreign block GUIs (chests, furnaces, doors,
     * Schematicannons, etc.) across all modes.
     */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        // Shift + Right-click is owned by the client Hold (Radial Wheel) / Quick-Tap (Active UI)
        // gesture controller; consume here as a safety guard so foreign GUIs never leak through.
        if (player.isShiftKeyDown()) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        ToolgunMode mode = getMode(stack);
        return switch (mode) {
            case WIRE -> handleWireUseOn(stack, context);
            case CHIP_PLACER -> ChipPlacerHandler.handlePlace(stack, context);
            case CONFIGURE -> handleConfigureUseOn(context);
            case TRACE -> handleTraceUseOn(context);
            case CONCEAL, TIDY -> InteractionResult.sidedSuccess(level.isClientSide);
            case COPY_PASTE -> handleCopyPasteUseOn(stack, context);
            case UTILITY -> ToolgunUtilityHandler.handleUseOn(stack, context);
        };
    }

    private InteractionResult handleCopyPasteUseOn(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide && player != null) {
            BlockState state = level.getBlockState(pos);
            int slot = AbstractWireBlock.resolveHitSlot(state, level, pos, context.getClickLocation());
            if (!be.isSlotOccupied(slot)) {
                return InteractionResult.CONSUME;
            }
            WiringToolSettings settings = getSettings(stack);
            if (!settings.pasteMode()) {
                SavedChipData copied = be.createCopyableChipData(slot);
                if (copied != null) {
                    stack.set(ModDataComponents.COPIED_CHIP_CONFIG.get(), copied);
                    level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
                            SoundSource.PLAYERS, 0.55f, 1.3f);
                    player.displayClientMessage(Component.translatable(
                            "message.create_brasswire.config_copied", be.getInspectTitle(slot)), true);
                    if (player instanceof ServerPlayer sp) {
                        sp.inventoryMenu.broadcastChanges();
                    }
                }
            } else {
                SavedChipData copied = stack.get(ModDataComponents.COPIED_CHIP_CONFIG.get());
                if (copied == null || copied.isEmpty()) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.config_none_copied"), true);
                } else if (be.applyCopiedChipData(slot, copied)) {
                    level.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.65f, 1.35f);
                    player.displayClientMessage(Component.translatable(
                            "message.create_brasswire.config_pasted", be.getInspectTitle(slot)), true);
                } else {
                    level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(),
                            SoundSource.PLAYERS, 0.4f, 0.7f);
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.config_incompatible"), true);
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private InteractionResult handleTraceUseOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                BlockState state = level.getBlockState(pos);
                int slot = AbstractWireBlock.resolveHitSlot(state, level, pos, context.getClickLocation());
                if (be.isSlotOccupied(slot)) {
                    com.exotria.createbrasswire.client.ClientScreenOpener.openTraceFlowchart(pos, slot);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        // Foreign non-Brasswire block: suppress its native GUI cleanly
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private InteractionResult handleWireUseOn(ItemStack stack, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        PendingWireSelection pending = stack.get(ModDataComponents.PENDING_WIRE.get());

        if (!(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be)) {
            if (pending != null && level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                Vec3 hit = context.getClickLocation();
                Vec3 normalOffset = Vec3.atLowerCornerOf(context.getClickedFace().getNormal()).scale(0.035);
                Vec3 wp = hit.add(normalOffset);
                PacketDistributor.sendToServer(new ToolPortSelectPayload(
                        pos, 0, "", ToolPortSelectPayload.Action.ADD_WAYPOINT, wp.x, wp.y, wp.z));
            }
            // Always suppress native foreign block GUIs while holding the Brass Toolgun
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            BlockState state = level.getBlockState(pos);
            Vec3 click = context.getClickLocation();
            int slot = AbstractWireBlock.resolveHitSlot(state, level, pos, click);
            WireNode node = be.getNodeForSlot(slot);
            if (node == null) {
                return InteractionResult.sidedSuccess(true);
            }
            double localX = clampUnit(click.x - pos.getX());
            double localY = clampUnit(click.y - pos.getY());
            double localZ = clampUnit(click.z - pos.getZ());
            boolean useSplitPicker = BrasswireConfig.CLIENT_SPEC.isLoaded()
                    && BrasswireConfig.CLIENT.useSplitPortPicker.get()
                    && com.exotria.createbrasswire.core.tool.PortPickerModel.shouldUseSplitPicker(node);
            if (useSplitPicker) {
                com.exotria.createbrasswire.client.ClientScreenOpener.openSplitPortPicker(pos, slot, localX, localY, localZ);
                return InteractionResult.sidedSuccess(true);
            }
            PortDirection dir = (pending == null) ? PortDirection.INPUT : PortDirection.OUTPUT;
            String selectedPort = PortSelectorState.getSelectedPort(pos, slot, node, dir, pending, level);
            ToolPortSelectPayload.Action action = (pending == null)
                    ? ToolPortSelectPayload.Action.SELECT_INPUT
                    : ToolPortSelectPayload.Action.LINK_OUTPUT;
            PacketDistributor.sendToServer(new ToolPortSelectPayload(pos, slot, selectedPort, action, localX, localY, localZ));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private InteractionResult handleConfigureUseOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        BlockState state = level.getBlockState(pos);

        if (state.getBlock() instanceof AbstractWireBlock wireBlock) {
            BlockHitResult hit = new BlockHitResult(
                    context.getClickLocation(),
                    context.getClickedFace(),
                    pos,
                    context.isInside()
            );
            InteractionResult result = wireBlock.onToolgunConfigure(state, level, pos, player, hit);
            if (result == InteractionResult.PASS) {
                if (level.isClientSide && player != null) {
                    player.displayClientMessage(Component.translatable("message.create_brasswire.configure_no_ui"), true);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            return result;
        }

        if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity) {
            if (level.isClientSide && player != null) {
                player.displayClientMessage(Component.translatable("message.create_brasswire.configure_no_ui"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // Foreign non-Brasswire block: suppress its native GUI cleanly
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (player.isShiftKeyDown()) {
            // Handled client-side by Hold (Radial Mode Wheel) / Quick-Tap (Active-Mode UI)
            return InteractionResultHolder.pass(stack);
        }
        // Plain Right-click in air cancels an active pending wire cleanly without popping up a GUI
        if (getMode(stack) == ToolgunMode.WIRE && stack.has(ModDataComponents.PENDING_WIRE.get())) {
            if (!level.isClientSide) {
                stack.remove(ModDataComponents.PENDING_WIRE.get());
                level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                        SoundSource.PLAYERS, 0.3f, 0.8f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.wire_cancelled"), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (getMode(stack) == ToolgunMode.UTILITY && ToolgunUtilityHandler.handleUseInAir(level, player, stack)) {
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public InteractionResult interactLivingEntity(
            ItemStack stack,
            Player player,
            net.minecraft.world.entity.LivingEntity interactionTarget,
            InteractionHand usedHand
    ) {
        if (!player.isShiftKeyDown()
                && getMode(stack) == ToolgunMode.UTILITY
                && getSettings(stack).utilitySubMode() == com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode.LINKER) {
            if (!player.level().isClientSide) {
                ToolgunUtilityHandler.captureEntityTarget(player.level(), player, stack, interactionTarget);
            }
            return InteractionResult.sidedSuccess(player.level().isClientSide);
        }
        return super.interactLivingEntity(stack, player, interactionTarget, usedHand);
    }

    /**
     * Server-authoritative handler invoked by {@link ToolPortSelectPayload}.
     */
    public static void handleServerAction(
            ServerPlayer player,
            BlockPos targetPos,
            int targetSlot,
            String portId,
            ToolPortSelectPayload.Action action,
            double hitX,
            double hitY,
            double hitZ
    ) {
        ServerLevel level = player.serverLevel();
        ItemStack toolStack = findHeldTool(player);
        if (toolStack.isEmpty()) {
            return;
        }

        if (action == ToolPortSelectPayload.Action.CANCEL_PENDING) {
            if (toolStack.has(ModDataComponents.PENDING_WIRE.get())) {
                toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                        SoundSource.PLAYERS, 0.3f, 0.8f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.wire_cancelled"), true);
            }
            return;
        }
        if (action == ToolPortSelectPayload.Action.POP_WAYPOINT) {
            handlePopWaypoint(level, player, toolStack);
            return;
        }

        double maxReach = getEffectiveReach(toolStack);
        if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(targetPos))
                > maxReach * maxReach) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.too_far"), true);
            return;
        }

        if (action == ToolPortSelectPayload.Action.ADD_WAYPOINT) {
            handleAddWaypoint(level, player, toolStack, targetPos, hitX, hitY, hitZ);
            return;
        }

        if (!level.isLoaded(targetPos) || !(level.getBlockEntity(targetPos) instanceof AbstractWireBlockEntity targetBe)) {
            return;
        }
        WireNode targetNode = targetBe.getNodeForSlot(targetSlot);
        if (targetNode == null) {
            return;
        }

        WiringToolSettings settings = getSettings(toolStack);

        switch (action) {
            case CLEAR_PORT -> {
                if (targetBe.removeConnection(targetSlot, portId)) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.wire_cleared", portId), true);
                } else {
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    player.displayClientMessage(Component.translatable("message.create_brasswire.wire_cancelled"), true);
                }
            }
            case SELECT_INPUT -> {
                PortSpec inputSpec = targetNode.findPort(portId, PortDirection.INPUT);
                if (inputSpec == null) {
                    player.displayClientMessage(Component.translatable("message.create_brasswire.no_input_port"), true);
                    return;
                }
                String dimId = level.dimension().location().toString();
                Optional<Vec3d> recvAnchor = resolveAnchor(settings, hitX, hitY, hitZ);
                toolStack.set(ModDataComponents.PENDING_WIRE.get(),
                        new PendingWireSelection(targetPos, targetSlot, inputSpec.id(), dimId, recvAnchor, List.of()));
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.selected_input", inputSpec.displayName()), true);
            }
            case LINK_OUTPUT -> {
                PendingWireSelection pending = toolStack.get(ModDataComponents.PENDING_WIRE.get());
                if (pending == null) {
                    return;
                }
                String currentDim = level.dimension().location().toString();
                if (!currentDim.equals(pending.dimensionId())) {
                    player.displayClientMessage(Component.translatable("message.create_brasswire.cross_dim_unsupported"), true);
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    return;
                }
                BlockPos receiverPos = pending.receiverPos();
                int receiverSlot = pending.receiverSlot();
                if (!level.isLoaded(receiverPos) || !(level.getBlockEntity(receiverPos) instanceof AbstractWireBlockEntity receiverBe)) {
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    return;
                }
                WireNode receiverNode = receiverBe.getNodeForSlot(receiverSlot);
                if (receiverNode == null) {
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    return;
                }

                PortSpec inputSpec = receiverNode.findPort(pending.inputPortId(), PortDirection.INPUT);
                PortSpec outputSpec = targetNode.findPort(portId, PortDirection.OUTPUT);
                if (inputSpec == null || outputSpec == null) {
                    player.displayClientMessage(Component.translatable("message.create_brasswire.invalid_port"), true);
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    return;
                }
                if (!outputSpec.type().isCompatibleWith(inputSpec.type())) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.type_mismatch",
                                    outputSpec.type().serializedName(), inputSpec.type().serializedName()),
                            true);
                    return;
                }

                boolean sameFrame = SableHelper.isSameFrame(level, receiverPos, targetPos);
                boolean allowCross = BrasswireConfig.SERVER_SPEC.isLoaded()
                        && BrasswireConfig.SERVER.allowCrossSubLevelPhysicalWires.get();
                if (!sameFrame && !allowCross) {
                    player.displayClientMessage(Component.translatable("message.create_brasswire.cross_sublevel_disabled"), true);
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    return;
                }

                double baseMaxLen = sameFrame
                        ? (BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxLocalWireLength.get() : 32.0)
                        : (BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxCrossFrameLength.get() : 48.0);
                double maxLen = getEffectiveWireLength(toolStack, baseMaxLen);
                double distSqr = SableHelper.distanceSquared(level, receiverPos, targetPos);
                if (distSqr > maxLen * maxLen) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.wire_too_long", (int) maxLen), true);
                    return;
                }

                List<Vec3d> waypoints = sameFrame ? pending.waypoints() : List.of();
                if (!waypoints.isEmpty()) {
                    double polyLen = computeRoutedLength(receiverPos, targetPos, waypoints);
                    if (polyLen > maxLen * 2.5) {
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.wire_too_long", (int) (maxLen * 2.5)), true);
                        return;
                    }
                }

                LevelWireGraphHost host = LevelWireGraphHost.get(level);
                GridPos srcGrid = PosUtil.toGrid(targetPos);
                GridPos dstGrid = PosUtil.toGrid(receiverPos);
                NodeAddr srcAddr = NodeAddr.of(srcGrid, targetSlot);
                NodeAddr dstAddr = NodeAddr.of(dstGrid, receiverSlot);
                if (!host.engine().canAddSubscriber(srcAddr, outputSpec.id(), dstAddr, inputSpec.id())) {
                    int maxFanOut = BrasswireConfig.SERVER_SPEC.isLoaded()
                            ? BrasswireConfig.SERVER.maxFanOutPerPort.get() : 32;
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.fanout_limit", maxFanOut), true);
                    return;
                }

                int colorRgb = resolveWireColor(player, settings, outputSpec);
                Vec3d recvAnchor = pending.receiverAnchor().orElse(null);
                Vec3d srcAnchor = resolveAnchor(settings, hitX, hitY, hitZ).orElse(null);

                if (recvAnchor == null && settings.anchorMode() == WiringToolSettings.ANCHOR_SMART) {
                    Vec3d destRel;
                    if (!waypoints.isEmpty()) {
                        destRel = waypoints.get(0);
                    } else {
                        Vec3 srcWorld = anchorOrDefaultWorld(targetPos, targetBe, targetSlot, srcAnchor);
                        Vec3 srcInRecvFrame = SableHelper.projectBetweenFrames(level, targetPos, srcWorld, receiverPos);
                        destRel = new Vec3d(
                                srcInRecvFrame.x - receiverPos.getX(),
                                srcInRecvFrame.y - receiverPos.getY(),
                                srcInRecvFrame.z - receiverPos.getZ()
                        );
                    }
                    List<Vec3d> existingRecv = collectExistingAnchors(
                            level, host, receiverPos, receiverSlot, receiverBe, dstAddr, inputSpec.id());
                    recvAnchor = receiverBe.computeSmartEdgeAnchor(receiverSlot, destRel, existingRecv);
                }

                if (srcAnchor == null && settings.anchorMode() == WiringToolSettings.ANCHOR_SMART) {
                    Vec3d destRel;
                    if (!waypoints.isEmpty()) {
                        Vec3d lastWp = waypoints.get(waypoints.size() - 1);
                        destRel = new Vec3d(
                                (receiverPos.getX() - targetPos.getX()) + lastWp.x(),
                                (receiverPos.getY() - targetPos.getY()) + lastWp.y(),
                                (receiverPos.getZ() - targetPos.getZ()) + lastWp.z()
                        );
                    } else {
                        Vec3 recvWorld = anchorOrDefaultWorld(receiverPos, receiverBe, receiverSlot, recvAnchor);
                        Vec3 recvInSrcFrame = SableHelper.projectBetweenFrames(level, receiverPos, recvWorld, targetPos);
                        destRel = new Vec3d(
                                recvInSrcFrame.x - targetPos.getX(),
                                recvInSrcFrame.y - targetPos.getY(),
                                recvInSrcFrame.z - targetPos.getZ()
                        );
                    }
                    List<Vec3d> existingSrc = collectExistingAnchors(
                            level, host, targetPos, targetSlot, targetBe, dstAddr, inputSpec.id());
                    if (srcAddr.equals(dstAddr) && recvAnchor != null) {
                        existingSrc.add(recvAnchor);
                    }
                    srcAnchor = targetBe.computeSmartEdgeAnchor(targetSlot, destRel, existingSrc);
                }

                WireConnection conn = (sameFrame
                        ? WireConnection.local(dstAddr, srcAddr, outputSpec.id(), colorRgb)
                        : WireConnection.crossFrame(dstAddr, srcAddr, currentDim, outputSpec.id(), colorRgb))
                        .withVisuals(
                                settings.invisible(),
                                settings.thickness(),
                                settings.sag(),
                                recvAnchor,
                                srcAnchor,
                                waypoints
                        );

                receiverBe.setConnection(receiverSlot, inputSpec.id(), conn);
                toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                level.playSound(null, targetPos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4f, 1.45f);
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.wire_linked",
                                outputSpec.displayName(), inputSpec.displayName()),
                        true);
            }
            default -> {}
        }
    }

    private static void handleAddWaypoint(
            ServerLevel level,
            ServerPlayer player,
            ItemStack toolStack,
            BlockPos clickedPos,
            double hitX,
            double hitY,
            double hitZ
    ) {
        PendingWireSelection pending = toolStack.get(ModDataComponents.PENDING_WIRE.get());
        if (pending == null || !Double.isFinite(hitX) || !Double.isFinite(hitY) || !Double.isFinite(hitZ)) {
            return;
        }
        String currentDim = level.dimension().location().toString();
        if (!currentDim.equals(pending.dimensionId())) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.cross_dim_unsupported"), true);
            return;
        }
        if (!SableHelper.isSameFrame(level, pending.receiverPos(), clickedPos)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.waypoint_same_frame"), true);
            return;
        }
        if (pending.waypoints().size() >= WireConnection.MAX_WAYPOINTS) {
            player.displayClientMessage(
                    Component.translatable("message.create_brasswire.waypoint_limit", WireConnection.MAX_WAYPOINTS), true);
            return;
        }
        // Reject spoofed coordinates far away from the clicked block
        Vec3 hitVec = new Vec3(hitX, hitY, hitZ);
        if (hitVec.distanceToSqr(Vec3.atCenterOf(clickedPos)) > 2.25) {
            return;
        }
        double maxLen = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxLocalWireLength.get() : 32.0;
        Vec3d relWp = new Vec3d(
                hitX - pending.receiverPos().getX(),
                hitY - pending.receiverPos().getY(),
                hitZ - pending.receiverPos().getZ()
        );
        if (relWp.x() * relWp.x() + relWp.y() * relWp.y() + relWp.z() * relWp.z() > (maxLen * 1.5) * (maxLen * 1.5)) {
            player.displayClientMessage(
                    Component.translatable("message.create_brasswire.wire_too_long", (int) maxLen), true);
            return;
        }
        PendingWireSelection updated = pending.withAddedWaypoint(relWp);
        toolStack.set(ModDataComponents.PENDING_WIRE.get(), updated);
        int count = updated.waypoints().size();
        level.playSound(null, clickedPos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS,
                0.35f, 1.15f + 0.04f * count);
        player.displayClientMessage(
                Component.translatable("message.create_brasswire.waypoint_added", count, WireConnection.MAX_WAYPOINTS),
                true);
    }

    private static void handlePopWaypoint(ServerLevel level, ServerPlayer player, ItemStack toolStack) {
        PendingWireSelection pending = toolStack.get(ModDataComponents.PENDING_WIRE.get());
        if (pending == null) {
            return;
        }
        if (pending.waypoints().isEmpty()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.waypoint_none"), true);
            return;
        }
        PendingWireSelection updated = pending.withPoppedWaypoint();
        toolStack.set(ModDataComponents.PENDING_WIRE.get(), updated);
        level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.35f, 0.85f);
        player.displayClientMessage(
                Component.translatable("message.create_brasswire.waypoint_removed", updated.waypoints().size()),
                true);
    }

    private static Optional<Vec3d> resolveAnchor(
            WiringToolSettings settings,
            double hitX,
            double hitY,
            double hitZ
    ) {
        if (settings.anchorMode() != WiringToolSettings.ANCHOR_EXACT_CLICK) {
            return Optional.empty();
        }
        if (!Double.isFinite(hitX) || !Double.isFinite(hitY) || !Double.isFinite(hitZ)) {
            return Optional.empty();
        }
        return Optional.of(new Vec3d(clampUnit(hitX), clampUnit(hitY), clampUnit(hitZ)));
    }

    private static Vec3 anchorOrDefaultWorld(BlockPos pos, AbstractWireBlockEntity be, int slot, Vec3d customAnchor) {
        if (customAnchor != null) {
            return new Vec3(pos.getX() + customAnchor.x(), pos.getY() + customAnchor.y(), pos.getZ() + customAnchor.z());
        }
        return be.getWireAnchorWorld(slot);
    }

    /**
     * Collects all existing block-local wire anchors currently attached to {@code (nodePos, nodeSlot)}
     * (both incoming inputs and outgoing subscriber connections), excluding the connection being
     * created or replaced on {@code (excludeReceiverAddr, excludeInputPortId)}.
     */
    private static List<Vec3d> collectExistingAnchors(
            ServerLevel level,
            LevelWireGraphHost host,
            BlockPos nodePos,
            int nodeSlot,
            AbstractWireBlockEntity nodeBe,
            NodeAddr excludeReceiverAddr,
            String excludeInputPortId
    ) {
        List<Vec3d> anchors = new ArrayList<>();
        NodeAddr nodeAddr = NodeAddr.of(PosUtil.toGrid(nodePos), nodeSlot);
        Vec3 defaultLocal = nodeBe.getWireAnchorLocal(nodeSlot);
        Vec3d defaultAnchor = new Vec3d(defaultLocal.x, defaultLocal.y, defaultLocal.z);

        WireNode node = nodeBe.getNodeForSlot(nodeSlot);
        if (node != null) {
            for (Map.Entry<String, WireConnection> entry : node.getInputConnections().entrySet()) {
                if (nodeAddr.equals(excludeReceiverAddr) && entry.getKey().equals(excludeInputPortId)) {
                    continue;
                }
                WireConnection c = entry.getValue();
                anchors.add(c.receiverAnchor() != null ? c.receiverAnchor() : defaultAnchor);
            }
        }

        for (WireGraphEngine.SubscriberRef ref : host.engine().getSubscribers(nodeAddr)) {
            if (ref.receiverAddr().equals(excludeReceiverAddr) && ref.inputPortId().equals(excludeInputPortId)) {
                continue;
            }
            BlockPos subPos = PosUtil.toBlock(ref.receiverAddr().pos());
            if (!level.isLoaded(subPos)) {
                continue;
            }
            if (level.getBlockEntity(subPos) instanceof AbstractWireBlockEntity subBe) {
                WireNode subNode = subBe.getNodeForSlot(ref.receiverAddr().slot());
                if (subNode != null) {
                    WireConnection c = subNode.getInputConnections().get(ref.inputPortId());
                    if (c != null) {
                        anchors.add(c.sourceAnchor() != null ? c.sourceAnchor() : defaultAnchor);
                    }
                }
            }
        }
        return anchors;
    }

    private static double clampUnit(double v) {
        if (!Double.isFinite(v)) {
            return 0.5;
        }
        return Math.max(0.01, Math.min(0.99, v));
    }

    private static double computeRoutedLength(BlockPos receiverPos, BlockPos sourcePos, List<Vec3d> relWaypoints) {
        double len = 0.0;
        double px = 0.5, py = 0.5, pz = 0.5;
        for (Vec3d wp : relWaypoints) {
            len += dist(px, py, pz, wp.x(), wp.y(), wp.z());
            px = wp.x();
            py = wp.y();
            pz = wp.z();
        }
        double sx = (sourcePos.getX() - receiverPos.getX()) + 0.5;
        double sy = (sourcePos.getY() - receiverPos.getY()) + 0.5;
        double sz = (sourcePos.getZ() - receiverPos.getZ()) + 0.5;
        len += dist(px, py, pz, sx, sy, sz);
        return len;
    }

    private static double dist(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static int resolveWireColor(Player player, WiringToolSettings settings, PortSpec outputSpec) {
        ItemStack offhand = player.getOffhandItem();
        if (offhand.getItem() instanceof DyeItem dyeItem) {
            return dyeItem.getDyeColor().getTextureDiffuseColor() & 0xFFFFFF;
        }
        if (settings.customColor()) {
            return settings.colorRgb();
        }
        return outputSpec.type().colorRgb();
    }

    public static ItemStack findHeldTool(Player player) {
        if (player.getMainHandItem().getItem() instanceof WiringToolItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof WiringToolItem) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        WiringToolSettings settings = getSettings(stack);
        ToolgunMode mode = settings.mode();
        tooltipComponents.add(Component.translatable(
                "tooltip.create_brasswire.wiring_tool.active_mode",
                Component.translatable(mode.nameTranslationKey())
        ).withStyle(ChatFormatting.GOLD));
        if (hasPrecisionLens(stack)) {
            tooltipComponents.add(Component.translatable("tooltip.create_brasswire.wiring_tool.lens_installed")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        int t1 = ToolgunMagazine.getTierCount(stack, com.exotria.createbrasswire.core.tool.ChipTier.TIER_1);
        int t2 = ToolgunMagazine.getTierCount(stack, com.exotria.createbrasswire.core.tool.ChipTier.TIER_2);
        int t3 = ToolgunMagazine.getTierCount(stack, com.exotria.createbrasswire.core.tool.ChipTier.TIER_3);
        tooltipComponents.add(Component.translatable(
                "tooltip.create_brasswire.wiring_tool.magazine_line", t1, t2, t3
        ).withStyle(ChatFormatting.YELLOW));
        String vis = settings.invisible() ? "Invisible" : "Visible";
        String size = WiringToolSettings.thicknessLabel(settings.thickness());
        String sag = WiringToolSettings.sagLabel(settings.sag());
        String color = settings.customColor()
                ? String.format(Locale.ROOT, "#%06X", settings.colorRgb())
                : "Auto";
        tooltipComponents.add(Component.literal(
                "Cable: " + vis + " | " + size + " | " + sag + " | " + color
        ).withStyle(ChatFormatting.AQUA));

        PendingWireSelection pending = stack.get(ModDataComponents.PENDING_WIRE.get());
        if (pending != null) {
            String slotTag = pending.receiverSlot() > 0 ? " #" + (pending.receiverSlot() + 1) : "";
            String wpTag = pending.waypoints().isEmpty() ? "" : " (" + pending.waypoints().size() + " wp)";
            tooltipComponents.add(Component.translatable(
                    "tooltip.create_brasswire.wiring_tool.pending",
                    pending.inputPortId(),
                    pending.receiverPos().toShortString() + slotTag + wpTag
            ).withStyle(ChatFormatting.GOLD));
        }
        com.exotria.createbrasswire.content.base.BrasswireItemDocs.appendItemTooltip("wiring_tool", tooltipComponents);
    }
}

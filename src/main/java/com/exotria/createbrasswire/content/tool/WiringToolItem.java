package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.client.hud.PortSelectorState;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.network.ToolPortSelectPayload;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Two-step point-to-point Wiring Tool:
 * <ol>
 *     <li>Right-click a receiver node to pick an Input port (scroll wheel selects the port).</li>
 *     <li>Right-click a source node to pick a compatible Output port and commit the wire.</li>
 *     <li>Shift + right-click a node clears the selected Input port; Shift + right-click in air cancels pending selection.</li>
 * </ol>
 */
public class WiringToolItem extends Item {

    public WiringToolItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (!(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity node)) {
            return InteractionResult.PASS;
        }

        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            ItemStack stack = context.getItemInHand();
            PendingWireSelection pending = stack.get(ModDataComponents.PENDING_WIRE.get());
            PortDirection dir = (pending == null || player.isShiftKeyDown())
                    ? PortDirection.INPUT
                    : PortDirection.OUTPUT;
            String selectedPort = PortSelectorState.getSelectedPort(pos, node, dir, pending, level);
            ToolPortSelectPayload.Action action;
            if (player.isShiftKeyDown()) {
                action = ToolPortSelectPayload.Action.CLEAR_PORT;
            } else if (pending == null) {
                action = ToolPortSelectPayload.Action.SELECT_INPUT;
            } else {
                action = ToolPortSelectPayload.Action.LINK_OUTPUT;
            }
            PacketDistributor.sendToServer(new ToolPortSelectPayload(pos, selectedPort, action));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (player.isShiftKeyDown() && stack.has(ModDataComponents.PENDING_WIRE.get())) {
            if (!level.isClientSide) {
                stack.remove(ModDataComponents.PENDING_WIRE.get());
                player.displayClientMessage(Component.translatable("message.create_brasswire.wire_cancelled"), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    /**
     * Server-authoritative handler invoked by {@link ToolPortSelectPayload}.
     */
    public static void handleServerAction(
            ServerPlayer player,
            BlockPos targetPos,
            String portId,
            ToolPortSelectPayload.Action action
    ) {
        ServerLevel level = player.serverLevel();
        ItemStack toolStack = findHeldTool(player);
        if (toolStack.isEmpty()) {
            return;
        }

        double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
        if (SableHelper.distanceSquared(level, player.getEyePosition(), net.minecraft.world.phys.Vec3.atCenterOf(targetPos))
                > maxReach * maxReach) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.too_far"), true);
            return;
        }

        if (!level.isLoaded(targetPos) || !(level.getBlockEntity(targetPos) instanceof AbstractWireBlockEntity targetBe)) {
            return;
        }

        switch (action) {
            case CLEAR_PORT -> {
                if (targetBe.removeConnection(portId)) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.wire_cleared", portId), true);
                } else {
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    player.displayClientMessage(Component.translatable("message.create_brasswire.wire_cancelled"), true);
                }
            }
            case SELECT_INPUT -> {
                PortSpec inputSpec = targetBe.findPort(portId, PortDirection.INPUT);
                if (inputSpec == null) {
                    player.displayClientMessage(Component.translatable("message.create_brasswire.no_input_port"), true);
                    return;
                }
                String dimId = level.dimension().location().toString();
                toolStack.set(ModDataComponents.PENDING_WIRE.get(), new PendingWireSelection(targetPos, inputSpec.id(), dimId));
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
                if (!level.isLoaded(receiverPos) || !(level.getBlockEntity(receiverPos) instanceof AbstractWireBlockEntity receiverBe)) {
                    toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                    return;
                }

                PortSpec inputSpec = receiverBe.findPort(pending.inputPortId(), PortDirection.INPUT);
                PortSpec outputSpec = targetBe.findPort(portId, PortDirection.OUTPUT);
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

                double maxLen = sameFrame
                        ? (BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxLocalWireLength.get() : 32.0)
                        : (BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxCrossFrameLength.get() : 48.0);
                double distSqr = SableHelper.distanceSquared(level, receiverPos, targetPos);
                if (distSqr > maxLen * maxLen) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.wire_too_long", (int) maxLen), true);
                    return;
                }

                LevelWireGraphHost host = LevelWireGraphHost.get(level);
                GridPos srcGrid = PosUtil.toGrid(targetPos);
                GridPos dstGrid = PosUtil.toGrid(receiverPos);
                if (!host.engine().canAddSubscriber(srcGrid, outputSpec.id(), dstGrid, inputSpec.id())) {
                    int maxFanOut = BrasswireConfig.SERVER_SPEC.isLoaded()
                            ? BrasswireConfig.SERVER.maxFanOutPerPort.get() : 32;
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.fanout_limit", maxFanOut), true);
                    return;
                }

                int colorRgb = resolveWireColor(player, outputSpec);
                WireConnection conn = sameFrame
                        ? WireConnection.local(dstGrid, srcGrid, outputSpec.id(), colorRgb)
                        : WireConnection.crossFrame(dstGrid, srcGrid, currentDim, outputSpec.id(), colorRgb);

                receiverBe.setConnection(inputSpec.id(), conn);
                toolStack.remove(ModDataComponents.PENDING_WIRE.get());
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.wire_linked",
                                outputSpec.displayName(), inputSpec.displayName()),
                        true);
            }
        }
    }

    private static int resolveWireColor(Player player, PortSpec outputSpec) {
        ItemStack offhand = player.getOffhandItem();
        if (offhand.getItem() instanceof DyeItem dyeItem) {
            return dyeItem.getDyeColor().getTextureDiffuseColor() & 0xFFFFFF;
        }
        return outputSpec.type().colorRgb();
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

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        PendingWireSelection pending = stack.get(ModDataComponents.PENDING_WIRE.get());
        if (pending != null) {
            tooltipComponents.add(Component.translatable(
                    "tooltip.create_brasswire.wiring_tool.pending",
                    pending.inputPortId(),
                    pending.receiverPos().toShortString()
            ).withStyle(ChatFormatting.GOLD));
        } else {
            tooltipComponents.add(Component.translatable("tooltip.create_brasswire.wiring_tool.hint")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}

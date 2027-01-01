package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet executing Toolgun wire-maintenance and bench-testing actions:
 * Conceal/Reveal, Tidy/Dress 3D A* conduit routing, Restyle, Bulk Clear Wires, and Signal Override
 * ("Force Value").
 */
public record ToolgunUtilityPayload(
        Action action,
        BlockPos targetPos,
        int slot,
        String portId,
        boolean wholeBlock,
        String stringArg
) implements CustomPacketPayload {

    public enum Action {
        CONCEAL,
        TIDY,
        RESTYLE,
        CLEAR_WIRES,
        FORCE_VALUE,
        CLEAR_FORCE_VALUE
    }

    public static final Type<ToolgunUtilityPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "toolgun_utility")
    );

    public static final StreamCodec<FriendlyByteBuf, ToolgunUtilityPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ToolgunUtilityPayload decode(FriendlyByteBuf buf) {
            Action[] vals = Action.values();
            int ord = Math.max(0, Math.min(vals.length - 1, buf.readVarInt()));
            return new ToolgunUtilityPayload(
                    vals[ord],
                    buf.readBlockPos(),
                    buf.readVarInt(),
                    buf.readUtf(64),
                    buf.readBoolean(),
                    buf.readUtf(128)
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, ToolgunUtilityPayload p) {
            buf.writeVarInt(p.action().ordinal());
            buf.writeBlockPos(p.targetPos());
            buf.writeVarInt(Math.max(0, p.slot()));
            buf.writeUtf(p.portId() == null ? "" : p.portId(), 64);
            buf.writeBoolean(p.wholeBlock());
            buf.writeUtf(p.stringArg() == null ? "" : p.stringArg(), 128);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ToolgunUtilityPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ServerLevel level = player.serverLevel();
            ItemStack tool = WiringToolItem.findHeldTool(player);
            if (tool.isEmpty() || !level.isLoaded(payload.targetPos())) {
                return;
            }
            double reach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            double maxDist = (payload.action() == Action.FORCE_VALUE || payload.action() == Action.CLEAR_FORCE_VALUE)
                    ? Math.max(40.0, reach * 4.5)
                    : reach + 2.0;
            if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(payload.targetPos()))
                    > maxDist * maxDist) {
                player.displayClientMessage(Component.translatable("message.create_brasswire.too_far"), true);
                return;
            }
            if (!(level.getBlockEntity(payload.targetPos()) instanceof AbstractWireBlockEntity be)) {
                return;
            }

            switch (payload.action()) {
                case CONCEAL -> {
                    int signed = be.toggleConcealConnections(payload.slot(), payload.portId(), payload.wholeBlock());
                    if (signed > 0) {
                        level.playSound(null, payload.targetPos(), SoundEvents.AMETHYST_BLOCK_CHIME,
                                SoundSource.BLOCKS, 0.5f, 1.3f);
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.wires_concealed", signed), true);
                    } else if (signed < 0) {
                        level.playSound(null, payload.targetPos(), SoundEvents.AMETHYST_BLOCK_CHIME,
                                SoundSource.BLOCKS, 0.5f, 0.9f);
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.wires_revealed", -signed), true);
                    } else {
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.no_wires_affected"), true);
                    }
                }
                case TIDY -> {
                    int[] stats = be.tidyConnections(payload.slot(), payload.portId(), payload.wholeBlock());
                    int routed = stats[0];
                    int fallbacks = stats[1];
                    if (routed > 0) {
                        level.playSound(null, payload.targetPos(), SoundEvents.COPPER_PLACE,
                                SoundSource.BLOCKS, 0.65f, 1.4f);
                        if (fallbacks > 0) {
                            player.displayClientMessage(Component.translatable(
                                    "message.create_brasswire.wires_tidied_fallback", routed, fallbacks), true);
                        } else {
                            player.displayClientMessage(Component.translatable(
                                    "message.create_brasswire.wires_tidied", routed), true);
                        }
                    } else {
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.no_wires_affected"), true);
                    }
                }
                case RESTYLE -> {
                    WiringToolSettings settings = WiringToolItem.getSettings(tool);
                    int count = be.restyleConnections(payload.slot(), payload.portId(), payload.wholeBlock(), settings);
                    if (count > 0) {
                        level.playSound(null, payload.targetPos(), SoundEvents.DYE_USE,
                                SoundSource.BLOCKS, 0.6f, 1.2f);
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.wires_restyled", count), true);
                    } else {
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.no_wires_affected"), true);
                    }
                }
                case CLEAR_WIRES -> {
                    int removed = be.clearIncomingConnections(payload.slot(), payload.wholeBlock());
                    if (removed > 0) {
                        level.playSound(null, payload.targetPos(), SoundEvents.SHEEP_SHEAR,
                                SoundSource.BLOCKS, 0.55f, 1.25f);
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.wires_cleared_bulk", removed), true);
                    } else {
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.no_wires_affected"), true);
                    }
                }
                case FORCE_VALUE -> {
                    NodeAddr addr = NodeAddr.of(PosUtil.toGrid(payload.targetPos()), payload.slot());
                    String outPort = resolveOutputPort(be, payload.slot(), payload.portId());
                    if (outPort.isEmpty()) {
                        return;
                    }
                    WireValue forced = parseForceValue(payload.stringArg());
                    LevelWireGraphHost.get(level).engine().setPortOverride(addr, outPort, forced);
                    level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(),
                            SoundSource.PLAYERS, 0.45f, 1.5f);
                    player.displayClientMessage(Component.translatable(
                            "message.create_brasswire.force_value_set", outPort, forced.formatCompact()), true);
                }
                case CLEAR_FORCE_VALUE -> {
                    NodeAddr addr = NodeAddr.of(PosUtil.toGrid(payload.targetPos()), payload.slot());
                    int cleared = payload.portId().isEmpty()
                            ? LevelWireGraphHost.get(level).engine().clearAllOverridesForNode(addr)
                            : (LevelWireGraphHost.get(level).engine().clearPortOverride(addr, payload.portId()) ? 1 : 0);
                    if (cleared > 0) {
                        level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                                SoundSource.PLAYERS, 0.4f, 0.9f);
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.force_value_cleared"), true);
                    }
                }
            }
        });
    }

    private static String resolveOutputPort(AbstractWireBlockEntity be, int slot, String requested) {
        var node = be.getNodeForSlot(slot);
        if (node == null) return "";
        if (requested != null && !requested.isEmpty() && node.hasOutputPort(requested)) {
            return requested;
        }
        for (var spec : node.getPorts()) {
            if (spec.direction() == com.exotria.createbrasswire.core.port.PortDirection.OUTPUT) {
                return spec.id();
            }
        }
        return "";
    }

    /** Parses a numeric, {@code (x,y,z)} vector, or string value for Signal Override bench-testing. */
    private static WireValue parseForceValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return WireValue.ZERO;
        }
        String trimmed = raw.trim();
        try {
            double num = Double.parseDouble(trimmed);
            if (Double.isFinite(num)) {
                return WireValue.ofNumber(num);
            }
        } catch (NumberFormatException ignored) {}
        String cleaned = trimmed.replace("(", "").replace(")", "");
        String[] parts = cleaned.split(",");
        if (parts.length == 3) {
            try {
                double x = Double.parseDouble(parts[0].trim());
                double y = Double.parseDouble(parts[1].trim());
                double z = Double.parseDouble(parts[2].trim());
                if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
                    return WireValue.ofVector(new Vec3d(x, y, z));
                }
            } catch (NumberFormatException ignored) {}
        }
        return WireValue.ofString(trimmed);
    }
}

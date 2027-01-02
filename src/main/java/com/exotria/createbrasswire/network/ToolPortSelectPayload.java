package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ToolPortSelectPayload(
        BlockPos pos,
        int slot,
        String portId,
        Action action,
        double hitX,
        double hitY,
        double hitZ
) implements CustomPacketPayload {

    public enum Action {
        SELECT_INPUT,
        LINK_OUTPUT,
        CLEAR_PORT,
        ADD_WAYPOINT,
        POP_WAYPOINT,
        CANCEL_PENDING,
        SELECT_OUTPUT,
        LINK_STICKY_INPUT,
        AUTO_MATCH_LINK
    }

    public static final Type<ToolPortSelectPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "tool_port_select"));

    public static final StreamCodec<FriendlyByteBuf, ToolPortSelectPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ToolPortSelectPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = com.exotria.createbrasswire.content.base.ChipGridGeometry.clampSlot(buf.readVarInt());
            String portId = buf.readUtf(512);
            Action action = buf.readEnum(Action.class);
            double hx = buf.readDouble();
            double hy = buf.readDouble();
            double hz = buf.readDouble();
            return new ToolPortSelectPayload(pos, slot, portId, action, hx, hy, hz);
        }

        @Override
        public void encode(FriendlyByteBuf buf, ToolPortSelectPayload value) {
            buf.writeBlockPos(value.pos());
            buf.writeVarInt(Math.max(0, value.slot()));
            buf.writeUtf(value.portId() == null ? "" : value.portId(), 512);
            buf.writeEnum(value.action());
            buf.writeDouble(value.hitX());
            buf.writeDouble(value.hitY());
            buf.writeDouble(value.hitZ());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ToolPortSelectPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                WiringToolItem.handleServerAction(
                        sp,
                        payload.pos(),
                        payload.slot(),
                        payload.portId(),
                        payload.action(),
                        payload.hitX(),
                        payload.hitY(),
                        payload.hitZ()
                );
            }
        });
    }
}

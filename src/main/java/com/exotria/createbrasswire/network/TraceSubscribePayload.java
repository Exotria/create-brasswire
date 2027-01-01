package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet opening, re-centering, or closing a player's bounded Live Network
 * Flowchart ({@code Trace / Inspect}) session.
 */
public record TraceSubscribePayload(BlockPos centerPos, int centerSlot, boolean open) implements CustomPacketPayload {

    public static final Type<TraceSubscribePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "trace_subscribe")
    );

    public static final StreamCodec<FriendlyByteBuf, TraceSubscribePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TraceSubscribePayload decode(FriendlyByteBuf buf) {
            return new TraceSubscribePayload(buf.readBlockPos(), buf.readVarInt(), buf.readBoolean());
        }

        @Override
        public void encode(FriendlyByteBuf buf, TraceSubscribePayload payload) {
            buf.writeBlockPos(payload.centerPos());
            buf.writeVarInt(Math.max(0, payload.centerSlot()));
            buf.writeBoolean(payload.open());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TraceSubscribePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!payload.open()) {
                TraceSessionManager.unsubscribe(player);
            } else {
                TraceSessionManager.subscribe(player, payload.centerPos(), payload.centerSlot());
            }
        });
    }
}

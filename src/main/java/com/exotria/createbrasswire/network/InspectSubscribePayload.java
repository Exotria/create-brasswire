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
 * C2S subscription toggle for on-demand live HUD port inspection (max 1 active target per player).
 */
public record InspectSubscribePayload(
        boolean subscribe,
        BlockPos pos,
        int slot
) implements CustomPacketPayload {

    public static final Type<InspectSubscribePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "inspect_subscribe"));

    public static final StreamCodec<FriendlyByteBuf, InspectSubscribePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public InspectSubscribePayload decode(FriendlyByteBuf buf) {
            boolean sub = buf.readBoolean();
            BlockPos pos = sub ? buf.readBlockPos() : BlockPos.ZERO;
            int slot = sub ? com.exotria.createbrasswire.content.base.ChipGridGeometry.clampSlot(buf.readVarInt()) : 0;
            return new InspectSubscribePayload(sub, pos, slot);
        }

        @Override
        public void encode(FriendlyByteBuf buf, InspectSubscribePayload payload) {
            buf.writeBoolean(payload.subscribe());
            if (payload.subscribe()) {
                buf.writeBlockPos(payload.pos());
                buf.writeVarInt(Math.max(0, payload.slot()));
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(InspectSubscribePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                if (payload.subscribe()) {
                    InspectSubscriptionManager.subscribe(sp, payload.pos(), payload.slot());
                } else {
                    InspectSubscriptionManager.unsubscribe(sp);
                }
            }
        });
    }
}

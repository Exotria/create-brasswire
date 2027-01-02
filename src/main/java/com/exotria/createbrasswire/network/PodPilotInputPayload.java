package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.seat.PodSeatManager;
import com.exotria.createbrasswire.core.seat.PodControllerLogic;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet transmitting the delta-compressed 6-bit pilot key mask
 * (W, S, A, D, Space, Shift) for a player riding a Pod / Seat Controller seat.
 */
public record PodPilotInputPayload(byte keyMask) implements CustomPacketPayload {

    public static final Type<PodPilotInputPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "pod_pilot_input")
    );

    public PodPilotInputPayload {
        keyMask = (byte) (keyMask & PodControllerLogic.MASK_ALL);
    }

    public static final StreamCodec<FriendlyByteBuf, PodPilotInputPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PodPilotInputPayload decode(FriendlyByteBuf buf) {
            return new PodPilotInputPayload((byte) (buf.readByte() & PodControllerLogic.MASK_ALL));
        }

        @Override
        public void encode(FriendlyByteBuf buf, PodPilotInputPayload payload) {
            buf.writeByte(payload.keyMask() & PodControllerLogic.MASK_ALL);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PodPilotInputPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                PodSeatManager.updatePilotInput(sp, payload.keyMask());
            }
        });
    }
}

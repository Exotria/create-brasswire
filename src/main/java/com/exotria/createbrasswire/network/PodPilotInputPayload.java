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
public record PodPilotInputPayload(int extendedMask, int scrollDelta) implements CustomPacketPayload {

    public PodPilotInputPayload(byte legacyMask) {
        this(legacyMask & PodControllerLogic.MASK_ALL, 0);
    }

    public static final Type<PodPilotInputPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "pod_pilot_input")
    );

    public PodPilotInputPayload {
        extendedMask = extendedMask & PodControllerLogic.EXTENDED_MASK_ALL;
        scrollDelta = PodControllerLogic.clampScrollDelta(scrollDelta);
    }

    public static final StreamCodec<FriendlyByteBuf, PodPilotInputPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PodPilotInputPayload decode(FriendlyByteBuf buf) {
            int mask = buf.readVarInt() & PodControllerLogic.EXTENDED_MASK_ALL;
            int scroll = PodControllerLogic.clampScrollDelta(buf.readVarInt());
            return new PodPilotInputPayload(mask, scroll);
        }

        @Override
        public void encode(FriendlyByteBuf buf, PodPilotInputPayload payload) {
            buf.writeVarInt(payload.extendedMask() & PodControllerLogic.EXTENDED_MASK_ALL);
            buf.writeVarInt(PodControllerLogic.clampScrollDelta(payload.scrollDelta()));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PodPilotInputPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                PodSeatManager.updatePilotInput(sp, payload.extendedMask(), payload.scrollDelta());
            }
        });
    }
}

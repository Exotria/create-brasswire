package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server-to-client packet enabling or disabling pilot input capture and Shift double-tap protection
 * while seated in a seat linked to a Pod / Seat Controller.
 */
public record PodControlStatePayload(
        boolean active,
        boolean shiftDoubleTapProtect
) implements CustomPacketPayload {

    public static final Type<PodControlStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "pod_control_state")
    );

    public static final StreamCodec<FriendlyByteBuf, PodControlStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PodControlStatePayload decode(FriendlyByteBuf buf) {
            return new PodControlStatePayload(buf.readBoolean(), buf.readBoolean());
        }

        @Override
        public void encode(FriendlyByteBuf buf, PodControlStatePayload payload) {
            buf.writeBoolean(payload.active());
            buf.writeBoolean(payload.shiftDoubleTapProtect());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PodControlStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.ClientPodInputHandler.setControlState(
                        payload.active(), payload.shiftDoubleTapProtect());
            }
        });
    }
}

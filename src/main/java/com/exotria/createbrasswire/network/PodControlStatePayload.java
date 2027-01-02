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
        boolean shiftDoubleTapProtect,
        boolean overrideKeybinds,
        boolean captureScroll,
        int[] auxKeyCodes
) implements CustomPacketPayload {

    public PodControlStatePayload(boolean active, boolean shiftDoubleTapProtect) {
        this(active, shiftDoubleTapProtect, false, false,
                com.exotria.createbrasswire.core.seat.PodControllerLogic.defaultAuxKeyCodes());
    }

    public PodControlStatePayload {
        auxKeyCodes = com.exotria.createbrasswire.core.seat.PodControllerLogic.sanitizeAuxKeyCodes(auxKeyCodes);
    }

    public static final Type<PodControlStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "pod_control_state")
    );

    public static final StreamCodec<FriendlyByteBuf, PodControlStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PodControlStatePayload decode(FriendlyByteBuf buf) {
            boolean act = buf.readBoolean();
            boolean shiftProt = buf.readBoolean();
            boolean override = buf.readBoolean();
            boolean capScroll = buf.readBoolean();
            int[] aux = new int[com.exotria.createbrasswire.core.seat.PodControllerLogic.AUX_KEY_COUNT];
            for (int i = 0; i < aux.length; i++) {
                aux[i] = buf.readVarInt();
            }
            return new PodControlStatePayload(act, shiftProt, override, capScroll, aux);
        }

        @Override
        public void encode(FriendlyByteBuf buf, PodControlStatePayload payload) {
            buf.writeBoolean(payload.active());
            buf.writeBoolean(payload.shiftDoubleTapProtect());
            buf.writeBoolean(payload.overrideKeybinds());
            buf.writeBoolean(payload.captureScroll());
            int[] aux = payload.auxKeyCodes();
            for (int i = 0; i < com.exotria.createbrasswire.core.seat.PodControllerLogic.AUX_KEY_COUNT; i++) {
                buf.writeVarInt(i < aux.length ? aux[i] : 0);
            }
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
                        payload.active(),
                        payload.shiftDoubleTapProtect(),
                        payload.overrideKeybinds(),
                        payload.captureScroll(),
                        payload.auxKeyCodes()
                );
            }
        });
    }
}

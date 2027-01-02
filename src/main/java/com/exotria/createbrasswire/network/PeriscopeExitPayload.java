package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.camera.WireCameraBlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server notification sent when a player exits the Full-Screen Periscope Viewport
 * (Shift or ESC), unregistering them from any active {@code WireCameraBlockEntity} stream.
 */
public record PeriscopeExitPayload() implements CustomPacketPayload {

    public static final Type<PeriscopeExitPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "periscope_exit")
    );

    public static final StreamCodec<FriendlyByteBuf, PeriscopeExitPayload> STREAM_CODEC =
            StreamCodec.unit(new PeriscopeExitPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PeriscopeExitPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) {
                WireCameraBlockEntity.detachViewerEverywhere(sp.getUUID());
            }
        });
    }
}

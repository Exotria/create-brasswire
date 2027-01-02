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
 * Server-to-client packet driving the Full-Screen {@code Periscope Viewport} from a
 * {@code WireCameraBlockEntity} using server-authoritative LOS-clamped coordinates.
 */
public record PeriscopeStatePayload(
        boolean active,
        String label,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        float roll,
        float zoom,
        boolean losClamped
) implements CustomPacketPayload {

    public static final Type<PeriscopeStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "periscope_state")
    );

    public static final StreamCodec<FriendlyByteBuf, PeriscopeStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PeriscopeStatePayload decode(FriendlyByteBuf buf) {
            boolean active = buf.readBoolean();
            String label = buf.readUtf(48);
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            float roll = buf.readFloat();
            float zoom = buf.readFloat();
            boolean clamped = buf.readBoolean();
            return new PeriscopeStatePayload(active, label, x, y, z, yaw, pitch, roll, zoom, clamped);
        }

        @Override
        public void encode(FriendlyByteBuf buf, PeriscopeStatePayload p) {
            buf.writeBoolean(p.active());
            buf.writeUtf(p.label(), 48);
            buf.writeDouble(p.x());
            buf.writeDouble(p.y());
            buf.writeDouble(p.z());
            buf.writeFloat(p.yaw());
            buf.writeFloat(p.pitch());
            buf.writeFloat(p.roll());
            buf.writeFloat(p.zoom());
            buf.writeBoolean(p.losClamped());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PeriscopeStatePayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.exotria.createbrasswire.client.camera.ClientPeriscopeController.applyServerState(payload));
    }
}

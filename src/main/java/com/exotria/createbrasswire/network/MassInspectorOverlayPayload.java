package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server-to-client packet delivering a Mass Center Inspector result so the client renders a timed
 * 3D X-ray RGB Center-of-Mass crosshair and bounding-box outline in {@code WireLevelRenderer}.
 */
public record MassInspectorOverlayPayload(
        Vec3d comWorld,
        Vec3d boundsMin,
        Vec3d boundsMax,
        String title,
        int blockCount,
        double totalMassKg,
        boolean isSubLevel
) implements CustomPacketPayload {

    public static final Type<MassInspectorOverlayPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "mass_inspector_overlay")
    );

    public static final StreamCodec<FriendlyByteBuf, MassInspectorOverlayPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public MassInspectorOverlayPayload decode(FriendlyByteBuf buf) {
            Vec3d com = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3d min = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3d max = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            String title = buf.readUtf(64);
            int blocks = buf.readVarInt();
            double mass = buf.readDouble();
            boolean sub = buf.readBoolean();
            return new MassInspectorOverlayPayload(com, min, max, title, blocks, mass, sub);
        }

        @Override
        public void encode(FriendlyByteBuf buf, MassInspectorOverlayPayload p) {
            buf.writeDouble(p.comWorld().x());
            buf.writeDouble(p.comWorld().y());
            buf.writeDouble(p.comWorld().z());
            buf.writeDouble(p.boundsMin().x());
            buf.writeDouble(p.boundsMin().y());
            buf.writeDouble(p.boundsMin().z());
            buf.writeDouble(p.boundsMax().x());
            buf.writeDouble(p.boundsMax().y());
            buf.writeDouble(p.boundsMax().z());
            buf.writeUtf(p.title() == null ? "" : p.title(), 64);
            buf.writeVarInt(Math.max(0, p.blockCount()));
            buf.writeDouble(p.totalMassKg());
            buf.writeBoolean(p.isSubLevel());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(MassInspectorOverlayPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.ClientTraceState.setMassOverlay(
                        payload.comWorld(),
                        payload.boundsMin(),
                        payload.boundsMax(),
                        payload.title(),
                        payload.blockCount(),
                        payload.totalMassKg(),
                        payload.isSubLevel(),
                        12_000L
                );
            }
        });
    }
}

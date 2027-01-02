package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.hud.WireHudLogic.HudTelemetry;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server-to-client throttled telemetry packet feeding the player's {@code Aviator Monocle} Wired HUD.
 */
public record WireHudSyncPayload(
        boolean active,
        String key,
        String title,
        String line1,
        String line2,
        String line3,
        double barValue,
        String barLabel,
        int accentRgb,
        boolean hasArMarker,
        double arX,
        double arY,
        double arZ,
        String arLabel
) implements CustomPacketPayload {

    public static final Type<WireHudSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "wire_hud_sync")
    );

    public static final StreamCodec<FriendlyByteBuf, WireHudSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public WireHudSyncPayload decode(FriendlyByteBuf buf) {
            boolean active = buf.readBoolean();
            String key = buf.readUtf(32);
            String title = buf.readUtf(48);
            String l1 = buf.readUtf(64);
            String l2 = buf.readUtf(64);
            String l3 = buf.readUtf(64);
            double barVal = buf.readDouble();
            String barLbl = buf.readUtf(32);
            int rgb = buf.readInt();
            boolean hasAr = buf.readBoolean();
            double ax = hasAr ? buf.readDouble() : 0.0;
            double ay = hasAr ? buf.readDouble() : 0.0;
            double az = hasAr ? buf.readDouble() : 0.0;
            String arLbl = hasAr ? buf.readUtf(32) : "";
            return new WireHudSyncPayload(active, key, title, l1, l2, l3, barVal, barLbl, rgb, hasAr, ax, ay, az, arLbl);
        }

        @Override
        public void encode(FriendlyByteBuf buf, WireHudSyncPayload p) {
            buf.writeBoolean(p.active());
            buf.writeUtf(p.key(), 32);
            buf.writeUtf(p.title(), 48);
            buf.writeUtf(p.line1(), 64);
            buf.writeUtf(p.line2(), 64);
            buf.writeUtf(p.line3(), 64);
            buf.writeDouble(p.barValue());
            buf.writeUtf(p.barLabel(), 32);
            buf.writeInt(p.accentRgb());
            buf.writeBoolean(p.hasArMarker());
            if (p.hasArMarker()) {
                buf.writeDouble(p.arX());
                buf.writeDouble(p.arY());
                buf.writeDouble(p.arZ());
                buf.writeUtf(p.arLabel(), 32);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(WireHudSyncPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.exotria.createbrasswire.client.hud.ClientWireHudState.applyPacket(
                payload.active(),
                new HudTelemetry(
                        payload.key(),
                        payload.title(),
                        payload.line1(),
                        payload.line2(),
                        payload.line3(),
                        payload.barValue(),
                        payload.barLabel(),
                        payload.accentRgb(),
                        payload.hasArMarker(),
                        new Vec3d(payload.arX(), payload.arY(), payload.arZ()),
                        payload.arLabel(),
                        0L
                )
        ));
    }
}

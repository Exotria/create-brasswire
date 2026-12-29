package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server configuration update for {@link WireScreenBlockEntity}.
 */
public record WireScreenConfigPayload(
        BlockPos pos,
        WireScreenLayout.ScreenMode mode,
        WireScreenLayout.PhosphorTheme theme,
        String title,
        String labelA,
        String labelB,
        String labelC,
        String labelD,
        int decimals,
        double barMin,
        double barMax
) implements CustomPacketPayload {

    public static final Type<WireScreenConfigPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "wire_screen_config")
    );

    public static final StreamCodec<FriendlyByteBuf, WireScreenConfigPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public WireScreenConfigPayload decode(FriendlyByteBuf buf) {
                    return new WireScreenConfigPayload(
                            buf.readBlockPos(),
                            WireScreenLayout.ScreenMode.byName(buf.readUtf(24)),
                            WireScreenLayout.PhosphorTheme.byName(buf.readUtf(24)),
                            buf.readUtf(48),
                            buf.readUtf(24),
                            buf.readUtf(24),
                            buf.readUtf(24),
                            buf.readUtf(24),
                            buf.readVarInt(),
                            buf.readDouble(),
                            buf.readDouble()
                    );
                }

                @Override
                public void encode(FriendlyByteBuf buf, WireScreenConfigPayload p) {
                    buf.writeBlockPos(p.pos());
                    buf.writeUtf(p.mode().serializedName(), 24);
                    buf.writeUtf(p.theme().serializedName(), 24);
                    buf.writeUtf(p.title(), 48);
                    buf.writeUtf(p.labelA(), 24);
                    buf.writeUtf(p.labelB(), 24);
                    buf.writeUtf(p.labelC(), 24);
                    buf.writeUtf(p.labelD(), 24);
                    buf.writeVarInt(p.decimals());
                    buf.writeDouble(p.barMin());
                    buf.writeDouble(p.barMax());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(WireScreenConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (player.blockPosition().distSqr(payload.pos()) > 64.0 * 64.0) {
                return;
            }
            if (player.level().isLoaded(payload.pos())
                    && player.level().getBlockEntity(payload.pos()) instanceof WireScreenBlockEntity be) {
                be.configure(
                        payload.mode(),
                        payload.theme(),
                        payload.title(),
                        payload.labelA(),
                        payload.labelB(),
                        payload.labelC(),
                        payload.labelD(),
                        payload.decimals(),
                        payload.barMin(),
                        payload.barMax()
                );
            }
        });
    }
}

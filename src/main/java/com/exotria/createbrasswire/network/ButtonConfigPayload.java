package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server configuration update for a 3x3 Wire Button slot on {@link WireGateBlockEntity}.
 */
public record ButtonConfigPayload(
        BlockPos pos,
        int slot,
        boolean toggleMode,
        int pulseDurationTicks,
        double onValue,
        double offValue,
        int colorRgb,
        String label
) implements CustomPacketPayload {

    public static final Type<ButtonConfigPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "button_config")
    );

    public static final StreamCodec<FriendlyByteBuf, ButtonConfigPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public ButtonConfigPayload decode(FriendlyByteBuf buf) {
                    return new ButtonConfigPayload(
                            buf.readBlockPos(),
                            buf.readVarInt(),
                            buf.readBoolean(),
                            buf.readVarInt(),
                            buf.readDouble(),
                            buf.readDouble(),
                            buf.readInt(),
                            buf.readUtf(64)
                    );
                }

                @Override
                public void encode(FriendlyByteBuf buf, ButtonConfigPayload p) {
                    buf.writeBlockPos(p.pos());
                    buf.writeVarInt(p.slot());
                    buf.writeBoolean(p.toggleMode());
                    buf.writeVarInt(p.pulseDurationTicks());
                    buf.writeDouble(p.onValue());
                    buf.writeDouble(p.offValue());
                    buf.writeInt(p.colorRgb());
                    buf.writeUtf(p.label(), 64);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ButtonConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (player.blockPosition().distSqr(payload.pos()) > 64.0 * 64.0) {
                return;
            }
            if (player.level().isLoaded(payload.pos())
                    && player.level().getBlockEntity(payload.pos()) instanceof WireGateBlockEntity boardBe) {
                boardBe.configureButtonSlot(
                        payload.slot(),
                        payload.toggleMode(),
                        payload.pulseDurationTicks(),
                        payload.onValue(),
                        payload.offValue(),
                        payload.colorRgb(),
                        payload.label()
                );
            }
        });
    }
}

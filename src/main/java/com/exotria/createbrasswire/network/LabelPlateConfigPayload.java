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
 * Client-to-server configuration update for a non-wireable 3x3 Chip Label Plate slot on
 * {@link WireGateBlockEntity}.
 */
public record LabelPlateConfigPayload(
        BlockPos pos,
        int slot,
        String iconId,
        int colorRgb,
        String label
) implements CustomPacketPayload {

    public static final Type<LabelPlateConfigPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "label_plate_config")
    );

    public static final StreamCodec<FriendlyByteBuf, LabelPlateConfigPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public LabelPlateConfigPayload decode(FriendlyByteBuf buf) {
                    return new LabelPlateConfigPayload(
                            buf.readBlockPos(),
                            buf.readVarInt(),
                            buf.readUtf(32),
                            buf.readInt(),
                            buf.readUtf(64)
                    );
                }

                @Override
                public void encode(FriendlyByteBuf buf, LabelPlateConfigPayload p) {
                    buf.writeBlockPos(p.pos());
                    buf.writeVarInt(p.slot());
                    buf.writeUtf(p.iconId(), 32);
                    buf.writeInt(p.colorRgb());
                    buf.writeUtf(p.label(), 64);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(LabelPlateConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (player.blockPosition().distSqr(payload.pos()) > 64.0 * 64.0) {
                return;
            }
            if (player.level().isLoaded(payload.pos())
                    && player.level().getBlockEntity(payload.pos()) instanceof WireGateBlockEntity boardBe) {
                boardBe.configureLabelPlateSlot(
                        payload.slot(),
                        payload.iconId(),
                        payload.colorRgb(),
                        payload.label()
                );
            }
        });
    }
}

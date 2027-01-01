package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.ChipPlacerHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet triggered by {@code Shift + Left-click} in {@code Chip Placer} mode
 * to Smart-Reclaim a stateless 3x3 chip back into a Blank Chip in the Toolgun magazine, or
 * Smart-Preserve a configured/stateful chip with its {@code SavedChipData} intact.
 */
public record ToolgunReclaimPayload(BlockPos targetPos, int slot) implements CustomPacketPayload {

    public static final Type<ToolgunReclaimPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "toolgun_reclaim")
    );

    public static final StreamCodec<FriendlyByteBuf, ToolgunReclaimPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ToolgunReclaimPayload decode(FriendlyByteBuf buf) {
            return new ToolgunReclaimPayload(buf.readBlockPos(), buf.readVarInt());
        }

        @Override
        public void encode(FriendlyByteBuf buf, ToolgunReclaimPayload payload) {
            buf.writeBlockPos(payload.targetPos());
            buf.writeVarInt(payload.slot());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ToolgunReclaimPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                ChipPlacerHandler.handleSmartReclaim(player, payload.targetPos(), payload.slot());
            }
        });
    }
}

package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.sable.SableVehicleSensorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server configuration update for a 3x3 chip slot on {@link SableVehicleSensorBlockEntity}.
 */
public record VehicleSensorConfigPayload(
        BlockPos pos,
        int slot,
        boolean blocksPerSecond,
        String label
) implements CustomPacketPayload {

    public static final Type<VehicleSensorConfigPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "vehicle_sensor_config")
    );

    public static final StreamCodec<FriendlyByteBuf, VehicleSensorConfigPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, VehicleSensorConfigPayload::pos,
                    ByteBufCodecs.VAR_INT, VehicleSensorConfigPayload::slot,
                    ByteBufCodecs.BOOL, VehicleSensorConfigPayload::blocksPerSecond,
                    ByteBufCodecs.STRING_UTF8, VehicleSensorConfigPayload::label,
                    VehicleSensorConfigPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(VehicleSensorConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (player.blockPosition().distSqr(payload.pos()) > 64.0 * 64.0) {
                return;
            }
            if (player.level().isLoaded(payload.pos())
                    && player.level().getBlockEntity(payload.pos()) instanceof SableVehicleSensorBlockEntity be) {
                be.configureSlot(payload.slot(), payload.blocksPerSecond(), payload.label());
            }
        });
    }
}

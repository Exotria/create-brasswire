package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record LogisticsBridgeConfigPayload(
        BlockPos pos,
        int slot,
        String defaultAddress,
        int defaultRequestCount,
        boolean clearFilter,
        String label
) implements CustomPacketPayload {

    public static final Type<LogisticsBridgeConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "logistics_bridge_config"));

    public static final StreamCodec<FriendlyByteBuf, LogisticsBridgeConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LogisticsBridgeConfigPayload decode(FriendlyByteBuf buf) {
            return new LogisticsBridgeConfigPayload(
                    buf.readBlockPos(),
                    ChipGridGeometry.clampSlot(buf.readVarInt()),
                    buf.readUtf(64),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readUtf(48)
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, LogisticsBridgeConfigPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(Math.max(0, p.slot()));
            buf.writeUtf(p.defaultAddress() == null ? "" : p.defaultAddress(), 64);
            buf.writeVarInt(p.defaultRequestCount());
            buf.writeBoolean(p.clearFilter());
            buf.writeUtf(p.label() == null ? "" : p.label(), 48);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(LogisticsBridgeConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (level.isLoaded(payload.pos())
                    && level.getBlockEntity(payload.pos()) instanceof WireLogisticsBridgeBlockEntity be) {
                if (be.getSlot(payload.slot()).getOwnerUuid() == null) {
                    be.setSlotOwner(payload.slot(), sp.getUUID());
                }
                be.configureSlot(payload.slot(), payload.defaultAddress(), payload.defaultRequestCount(), payload.clearFilter(), payload.label());
            }
        });
    }
}

package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.create.WireRedstoneLinkBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record RedstoneLinkConfigPayload(
        BlockPos pos,
        int slot,
        boolean receiving,
        boolean clearFrequency,
        AnalogScaler inputScaler,
        AnalogScaler outputScaler,
        String label
) implements CustomPacketPayload {

    public static final Type<RedstoneLinkConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "redstone_link_config"));

    public static final StreamCodec<FriendlyByteBuf, RedstoneLinkConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RedstoneLinkConfigPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            boolean receiving = buf.readBoolean();
            boolean clearFreq = buf.readBoolean();
            AnalogScaler inScaler = readScaler(buf);
            AnalogScaler outScaler = readScaler(buf);
            String label = buf.readUtf(48);
            return new RedstoneLinkConfigPayload(pos, slot, receiving, clearFreq, inScaler, outScaler, label);
        }

        @Override
        public void encode(FriendlyByteBuf buf, RedstoneLinkConfigPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(Math.max(0, p.slot()));
            buf.writeBoolean(p.receiving());
            buf.writeBoolean(p.clearFrequency());
            writeScaler(buf, p.inputScaler());
            writeScaler(buf, p.outputScaler());
            buf.writeUtf(p.label() == null ? "" : p.label(), 48);
        }

        private AnalogScaler readScaler(FriendlyByteBuf buf) {
            AnalogScaleMode mode = buf.readEnum(AnalogScaleMode.class);
            double min = buf.readDouble();
            double max = buf.readDouble();
            double hyst = buf.readDouble();
            return new AnalogScaler(mode, min, max, hyst);
        }

        private void writeScaler(FriendlyByteBuf buf, AnalogScaler s) {
            buf.writeEnum(s.mode());
            buf.writeDouble(s.min());
            buf.writeDouble(s.max());
            buf.writeDouble(s.hysteresisDeadband());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RedstoneLinkConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (level.isLoaded(payload.pos())
                    && level.getBlockEntity(payload.pos()) instanceof WireRedstoneLinkBlockEntity be) {
                be.configureSlot(payload.slot(), payload.receiving(), payload.clearFrequency(), payload.inputScaler(), payload.outputScaler(), payload.label());
            }
        });
    }
}

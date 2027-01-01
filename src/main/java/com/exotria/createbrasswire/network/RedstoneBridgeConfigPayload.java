package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record RedstoneBridgeConfigPayload(
        BlockPos pos,
        int slot,
        RedstoneBridgeBlockEntity.DirectionMode directionMode,
        boolean comparatorMode,
        boolean strongPower,
        int inputSidesMask,
        int outputSidesMask,
        AnalogScaler inputScaler,
        AnalogScaler outputScaler,
        String label
) implements CustomPacketPayload {

    public static final Type<RedstoneBridgeConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "redstone_bridge_config"));

    public static final StreamCodec<FriendlyByteBuf, RedstoneBridgeConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RedstoneBridgeConfigPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            RedstoneBridgeBlockEntity.DirectionMode dirMode = buf.readEnum(RedstoneBridgeBlockEntity.DirectionMode.class);
            boolean comp = buf.readBoolean();
            boolean strong = buf.readBoolean();
            int inSides = RedstoneSideConfig.sanitizeMask(buf.readVarInt());
            int outSides = RedstoneSideConfig.sanitizeMask(buf.readVarInt());
            AnalogScaler inScaler = readScaler(buf);
            AnalogScaler outScaler = readScaler(buf);
            String label = buf.readUtf(48);
            return new RedstoneBridgeConfigPayload(
                    pos, slot, dirMode, comp, strong, inSides, outSides, inScaler, outScaler, label);
        }

        @Override
        public void encode(FriendlyByteBuf buf, RedstoneBridgeConfigPayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(Math.max(0, payload.slot()));
            buf.writeEnum(payload.directionMode());
            buf.writeBoolean(payload.comparatorMode());
            buf.writeBoolean(payload.strongPower());
            buf.writeVarInt(RedstoneSideConfig.sanitizeMask(payload.inputSidesMask()));
            buf.writeVarInt(RedstoneSideConfig.sanitizeMask(payload.outputSidesMask()));
            writeScaler(buf, payload.inputScaler());
            writeScaler(buf, payload.outputScaler());
            buf.writeUtf(payload.label() == null ? "" : payload.label(), 48);
        }

        private AnalogScaler readScaler(FriendlyByteBuf buf) {
            AnalogScaleMode mode = buf.readEnum(AnalogScaleMode.class);
            double min = buf.readDouble();
            double max = buf.readDouble();
            double hyst = buf.readDouble();
            return new AnalogScaler(mode, min, max, hyst);
        }

        private void writeScaler(FriendlyByteBuf buf, AnalogScaler scaler) {
            buf.writeEnum(scaler.mode());
            buf.writeDouble(scaler.min());
            buf.writeDouble(scaler.max());
            buf.writeDouble(scaler.hysteresisDeadband());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RedstoneBridgeConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (!level.isLoaded(payload.pos())) {
                return;
            }
            BlockEntity be = level.getBlockEntity(payload.pos());
            if (be instanceof WireGateBlockEntity gateBe
                    && gateBe.isSlotOccupied(payload.slot())
                    && gateBe.getSlot(payload.slot()).getKind() == ChipSlotKind.REDSTONE_BRIDGE) {
                gateBe.configureRedstoneBridgeSlot(
                        payload.slot(),
                        payload.directionMode(),
                        payload.comparatorMode(),
                        payload.strongPower(),
                        payload.inputSidesMask(),
                        payload.outputSidesMask(),
                        payload.inputScaler(),
                        payload.outputScaler(),
                        payload.label()
                );
            } else if (be instanceof RedstoneBridgeBlockEntity legacyBe) {
                legacyBe.configureSlot(
                        payload.slot(),
                        payload.directionMode(),
                        payload.comparatorMode(),
                        payload.strongPower(),
                        payload.inputSidesMask(),
                        payload.outputSidesMask(),
                        payload.inputScaler(),
                        payload.outputScaler(),
                        payload.label()
                );
            }
        });
    }
}

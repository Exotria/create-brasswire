package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server trigger for launching a PID Controller's non-destructive open-loop
 * step-test Auto-Tune from {@code GatePickerScreen}.
 */
public record PidAutoTunePayload(BlockPos pos, int slot) implements CustomPacketPayload {

    public static final Type<PidAutoTunePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "pid_auto_tune"));

    public static final StreamCodec<FriendlyByteBuf, PidAutoTunePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PidAutoTunePayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            return new PidAutoTunePayload(pos, slot);
        }

        @Override
        public void encode(FriendlyByteBuf buf, PidAutoTunePayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(ChipGridGeometry.clampSlot(payload.slot()));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PidAutoTunePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) {
                return;
            }
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (level.isLoaded(payload.pos()) && level.getBlockEntity(payload.pos()) instanceof WireGateBlockEntity gateBe) {
                gateBe.triggerPidAutoTune(payload.slot());
            }
        });
    }
}

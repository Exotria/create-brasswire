package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.LinkedHashMap;
import java.util.Map;

public record GateConfigPayload(
        BlockPos pos,
        int slot,
        String gateId,
        Map<String, WireValue> constants,
        String label
) implements CustomPacketPayload {

    public static final Type<GateConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "gate_config"));

    public static final StreamCodec<FriendlyByteBuf, GateConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GateConfigPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = com.exotria.createbrasswire.content.base.ChipGridGeometry.clampSlot(buf.readVarInt());
            String gateId = buf.readUtf(64);
            int count = Math.min(16, Math.max(0, buf.readVarInt()));
            Map<String, WireValue> constants = new LinkedHashMap<>();
            for (int i = 0; i < count; i++) {
                String k = buf.readUtf(64);
                WireValue v = WireValueCodecs.STREAM_CODEC.decode(buf);
                constants.put(k, v);
            }
            String label = buf.readUtf(48);
            return new GateConfigPayload(pos, slot, gateId, constants, label);
        }

        @Override
        public void encode(FriendlyByteBuf buf, GateConfigPayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(Math.max(0, payload.slot()));
            buf.writeUtf(payload.gateId(), 64);
            int count = Math.min(16, payload.constants().size());
            buf.writeVarInt(count);
            int written = 0;
            for (Map.Entry<String, WireValue> e : payload.constants().entrySet()) {
                if (written++ >= count) break;
                buf.writeUtf(e.getKey(), 64);
                WireValueCodecs.STREAM_CODEC.encode(buf, e.getValue());
            }
            buf.writeUtf(payload.label() == null ? "" : payload.label(), 48);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GateConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) {
                return;
            }
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (!GateRegistry.contains(payload.gateId())) {
                return;
            }
            if (level.isLoaded(payload.pos()) && level.getBlockEntity(payload.pos()) instanceof WireGateBlockEntity gateBe) {
                gateBe.configureSlot(payload.slot(), payload.gateId(), payload.constants(), payload.label());
            }
        });
    }
}

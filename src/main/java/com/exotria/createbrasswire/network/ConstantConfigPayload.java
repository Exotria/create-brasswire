package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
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

import java.util.ArrayList;
import java.util.List;

public record ConstantConfigPayload(
        BlockPos pos,
        int slot,
        List<WireValue> slots,
        String label
) implements CustomPacketPayload {

    public static final Type<ConstantConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "constant_config"));

    public static final StreamCodec<FriendlyByteBuf, ConstantConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ConstantConfigPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            int count = Math.min(ConstantValueBlockEntity.SLOT_COUNT, Math.max(0, buf.readVarInt()));
            List<WireValue> slots = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                slots.add(WireValueCodecs.STREAM_CODEC.decode(buf));
            }
            String label = buf.readUtf(48);
            return new ConstantConfigPayload(pos, slot, slots, label);
        }

        @Override
        public void encode(FriendlyByteBuf buf, ConstantConfigPayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(Math.max(0, payload.slot()));
            int count = Math.min(ConstantValueBlockEntity.SLOT_COUNT, payload.slots().size());
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                WireValueCodecs.STREAM_CODEC.encode(buf, payload.slots().get(i));
            }
            buf.writeUtf(payload.label() == null ? "" : payload.label(), 48);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ConstantConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (!level.isLoaded(payload.pos())) return;
            var be = level.getBlockEntity(payload.pos());
            if (be instanceof WireGateBlockEntity boardBe) {
                boardBe.configureConstantSlot(payload.slot(), payload.slots(), payload.label());
            } else if (be instanceof ConstantValueBlockEntity legacyBe) {
                legacyBe.configureSlots(payload.slots(), payload.label());
            }
        });
    }
}

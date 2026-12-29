package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.create.WireDisplayTargetBlockEntity;
import com.exotria.createbrasswire.core.display.DisplayTextParser;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record DisplayTargetConfigPayload(
        BlockPos pos,
        int slot,
        int selectedLine,
        int tokenIndex,
        String regexPattern,
        String label
) implements CustomPacketPayload {

    public static final Type<DisplayTargetConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "display_target_config"));

    public static final StreamCodec<FriendlyByteBuf, DisplayTargetConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DisplayTargetConfigPayload decode(FriendlyByteBuf buf) {
            return new DisplayTargetConfigPayload(
                    buf.readBlockPos(),
                    ChipGridGeometry.clampSlot(buf.readVarInt()),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readUtf(DisplayTextParser.MAX_REGEX_LENGTH),
                    buf.readUtf(48)
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, DisplayTargetConfigPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(Math.max(0, p.slot()));
            buf.writeVarInt(p.selectedLine());
            buf.writeVarInt(p.tokenIndex());
            buf.writeUtf(p.regexPattern() == null ? "" : p.regexPattern(), DisplayTextParser.MAX_REGEX_LENGTH);
            buf.writeUtf(p.label() == null ? "" : p.label(), 48);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DisplayTargetConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (level.isLoaded(payload.pos())
                    && level.getBlockEntity(payload.pos()) instanceof WireDisplayTargetBlockEntity be) {
                be.configureSlot(payload.slot(), payload.selectedLine(), payload.tokenIndex(), payload.regexPattern(), payload.label());
            }
        });
    }
}

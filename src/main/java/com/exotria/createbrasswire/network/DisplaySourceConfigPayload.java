package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.create.WireDisplaySourceBlockEntity;
import com.exotria.createbrasswire.core.display.DisplayTextFormatter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record DisplaySourceConfigPayload(
        BlockPos pos,
        int slot,
        String staticPrefix,
        int decimals,
        DisplayTextFormatter.TemplateMode templateMode,
        String label
) implements CustomPacketPayload {

    public static final Type<DisplaySourceConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "display_source_config"));

    public static final StreamCodec<FriendlyByteBuf, DisplaySourceConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DisplaySourceConfigPayload decode(FriendlyByteBuf buf) {
            return new DisplaySourceConfigPayload(
                    buf.readBlockPos(),
                    ChipGridGeometry.clampSlot(buf.readVarInt()),
                    buf.readUtf(32),
                    buf.readVarInt(),
                    buf.readEnum(DisplayTextFormatter.TemplateMode.class),
                    buf.readUtf(48)
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, DisplaySourceConfigPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(Math.max(0, p.slot()));
            buf.writeUtf(p.staticPrefix() == null ? "" : p.staticPrefix(), 32);
            buf.writeVarInt(p.decimals());
            buf.writeEnum(p.templateMode() == null ? DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE : p.templateMode());
            buf.writeUtf(p.label() == null ? "" : p.label(), 48);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DisplaySourceConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (level.isLoaded(payload.pos())
                    && level.getBlockEntity(payload.pos()) instanceof WireDisplaySourceBlockEntity be) {
                be.configureSlot(payload.slot(), payload.staticPrefix(), payload.decimals(), payload.templateMode(), payload.label());
            }
        });
    }
}

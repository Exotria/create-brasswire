package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload sent when a player clicks a widget inside {@code WireTouchscreenFocusScreen}.
 * Reuses Sable-aware reach checks and {@code level.mayInteract(...)} permissions before
 * mutating the authoritative server {@link WireTouchscreenBlockEntity}.
 */
public record TouchscreenInteractPayload(
        BlockPos pos,
        int page,
        int widgetId,
        double localU,
        double localV
) implements CustomPacketPayload {

    public static final Type<TouchscreenInteractPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "touchscreen_interact"));

    public TouchscreenInteractPayload {
        pos = pos == null ? BlockPos.ZERO : pos.immutable();
        page = BentoCanvasLayout.clampInt(page, 0, BentoCanvasLayout.MAX_PAGES - 1);
        widgetId = Math.max(1, widgetId);
        localU = BentoCanvasLayout.clamp01(localU);
        localV = BentoCanvasLayout.clamp01(localV);
    }

    public static final StreamCodec<FriendlyByteBuf, TouchscreenInteractPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TouchscreenInteractPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int page = buf.readVarInt();
            int widgetId = buf.readVarInt();
            double localU = buf.readDouble();
            double localV = buf.readDouble();
            return new TouchscreenInteractPayload(pos, page, widgetId, localU, localV);
        }

        @Override
        public void encode(FriendlyByteBuf buf, TouchscreenInteractPayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(payload.page());
            buf.writeVarInt(payload.widgetId());
            buf.writeDouble(payload.localU());
            buf.writeDouble(payload.localV());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TouchscreenInteractPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) {
                return;
            }
            ServerLevel level = sp.serverLevel();
            ItemStack heldTool = WiringToolItem.findHeldTool(sp);
            double baseReach = !heldTool.isEmpty()
                    ? WiringToolItem.getEffectiveReach(heldTool)
                    : (BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0);
            double distSqr = SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos()));
            if (!ModuleConfigPolicy.isWithinConfigReach(distSqr, baseReach)) {
                return;
            }
            if (!level.isLoaded(payload.pos()) || !level.mayInteract(sp, payload.pos())) {
                return;
            }
            if (level.getBlockEntity(payload.pos()) instanceof WireTouchscreenBlockEntity touchBe) {
                touchBe.handleWidgetInteraction(payload.page(), payload.widgetId(), payload.localU(), payload.localV(), sp, true);
            }
        });
    }
}

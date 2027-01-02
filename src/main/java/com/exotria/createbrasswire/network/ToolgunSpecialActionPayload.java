package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.ToolgunUtilityHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet for the Brass Toolgun's {@code Utility} mode special actions:
 * copying a 3x3 circuit board, pasting a Ruler measurement into a Constant Value chip,
 * saving a Quick Label edit, and linking any world entity (including non-living Seat/Contraption entities).
 */
public record ToolgunSpecialActionPayload(
        Action action,
        BlockPos targetPos,
        int slot,
        int entityId,
        String textArg
) implements CustomPacketPayload {

    public enum Action {
        COPY_BOARD,
        APPLY_RULER_TO_CONSTANT,
        SET_QUICK_LABEL,
        LINK_ENTITY,
        TOGGLE_PRECISION_LENS,
        COPY_CHIP_CONFIG,
        SPLICE_WIRE
    }

    public static final Type<ToolgunSpecialActionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "toolgun_special_action")
    );

    public static final StreamCodec<FriendlyByteBuf, ToolgunSpecialActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ToolgunSpecialActionPayload decode(FriendlyByteBuf buf) {
            Action[] vals = Action.values();
            int ord = Math.max(0, Math.min(vals.length - 1, buf.readVarInt()));
            return new ToolgunSpecialActionPayload(
                    vals[ord],
                    buf.readBlockPos(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readUtf(64)
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, ToolgunSpecialActionPayload p) {
            buf.writeVarInt(p.action().ordinal());
            buf.writeBlockPos(p.targetPos() == null ? BlockPos.ZERO : p.targetPos());
            buf.writeVarInt(Math.max(0, p.slot()));
            buf.writeVarInt(p.entityId());
            buf.writeUtf(p.textArg() == null ? "" : p.textArg(), 64);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ToolgunSpecialActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            switch (payload.action()) {
                case COPY_BOARD -> ToolgunUtilityHandler.handleCopyBoard(player, payload.targetPos());
                case APPLY_RULER_TO_CONSTANT -> ToolgunUtilityHandler.handleApplyRulerToConstant(
                        player, payload.targetPos(), payload.slot());
                case SET_QUICK_LABEL -> ToolgunUtilityHandler.handleSetQuickLabel(
                        player, payload.targetPos(), payload.slot(), payload.textArg());
                case LINK_ENTITY -> ToolgunUtilityHandler.handleLinkEntity(player, payload.entityId());
                case TOGGLE_PRECISION_LENS -> ToolgunUtilityHandler.handleTogglePrecisionLens(player);
                case COPY_CHIP_CONFIG -> ToolgunUtilityHandler.handleCopyChipConfig(
                        player, payload.targetPos(), payload.slot());
                case SPLICE_WIRE -> com.exotria.createbrasswire.content.tool.WiringToolItem.handleSpliceWire(
                        player, payload.targetPos(), payload.slot(), payload.textArg());
            }
        });
    }
}

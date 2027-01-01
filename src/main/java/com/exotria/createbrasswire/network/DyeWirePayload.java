package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet recoloring an existing wire (or all incoming wires on a targeted 3×3
 * chip slot) using a held Vanilla {@link DyeItem}.
 */
public record DyeWirePayload(
        BlockPos receiverPos,
        int receiverSlot,
        String inputPortId,
        InteractionHand hand
) implements CustomPacketPayload {

    public static final Type<DyeWirePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "dye_wire"));

    public static final StreamCodec<FriendlyByteBuf, DyeWirePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DyeWirePayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            String portId = buf.readUtf(64);
            InteractionHand hand = buf.readBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            return new DyeWirePayload(pos, slot, portId, hand);
        }

        @Override
        public void encode(FriendlyByteBuf buf, DyeWirePayload payload) {
            buf.writeBlockPos(payload.receiverPos());
            buf.writeVarInt(Math.max(0, payload.receiverSlot()));
            buf.writeUtf(payload.inputPortId() == null ? "" : payload.inputPortId(), 64);
            buf.writeBoolean(payload.hand() != InteractionHand.OFF_HAND);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DyeWirePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ItemStack held = player.getItemInHand(payload.hand());
            if (!(held.getItem() instanceof DyeItem dyeItem)) {
                return;
            }
            ServerLevel level = player.serverLevel();
            BlockPos pos = payload.receiverPos();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(pos))
                    > (maxReach + 4.0) * (maxReach + 4.0)) {
                return;
            }
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be)) {
                return;
            }
            int rgb = dyeItem.getDyeColor().getTextureDiffuseColor() & 0xFFFFFF;
            int changed = be.recolorConnections(payload.receiverSlot(), payload.inputPortId(), rgb);
            if (changed > 0) {
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 0.7f, 1.1f);
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.wire_dyed",
                                changed, held.getHoverName()),
                        true
                );
            }
        });
    }
}

package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.HandheldSignalRadioItem;
import com.exotria.createbrasswire.core.tool.HandheldToolsLogic;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Event-driven C2S payload updating the held {@code Handheld Wireless Signal Radio}'s
 * channel key, 4 buttons, 2 sliders, and status text field, and publishing them onto
 * {@code WirelessTransceiverRegistry}.
 */
public record HandheldRadioUpdatePayload(
        boolean offhand,
        String networkKey,
        int buttonsMask,
        float sliderA,
        float sliderB,
        String statusText
) implements CustomPacketPayload {

    public static final Type<HandheldRadioUpdatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "handheld_radio_update")
    );

    public HandheldRadioUpdatePayload {
        networkKey = HandheldToolsLogic.sanitizeRadioKey(networkKey);
        buttonsMask = buttonsMask & 0x0F;
        sliderA = (float) HandheldToolsLogic.clampSlider(sliderA);
        sliderB = (float) HandheldToolsLogic.clampSlider(sliderB);
        statusText = HandheldToolsLogic.sanitizeStatus(statusText);
    }

    public static final StreamCodec<FriendlyByteBuf, HandheldRadioUpdatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public HandheldRadioUpdatePayload decode(FriendlyByteBuf buf) {
            boolean offhand = buf.readBoolean();
            String key = buf.readUtf(32);
            int mask = buf.readVarInt();
            float sa = buf.readFloat();
            float sb = buf.readFloat();
            String status = buf.readUtf(64);
            return new HandheldRadioUpdatePayload(offhand, key, mask, sa, sb, status);
        }

        @Override
        public void encode(FriendlyByteBuf buf, HandheldRadioUpdatePayload p) {
            buf.writeBoolean(p.offhand());
            buf.writeUtf(p.networkKey(), 32);
            buf.writeVarInt(p.buttonsMask());
            buf.writeFloat(p.sliderA());
            buf.writeFloat(p.sliderB());
            buf.writeUtf(p.statusText(), 64);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(HandheldRadioUpdatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) {
                return;
            }
            InteractionHand hand = payload.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack stack = sp.getItemInHand(hand);
            if (!(stack.getItem() instanceof HandheldSignalRadioItem)) {
                return;
            }
            HandheldSignalRadioItem.applyAndBroadcast(
                    sp,
                    stack,
                    payload.networkKey(),
                    payload.buttonsMask(),
                    payload.sliderA(),
                    payload.sliderB(),
                    payload.statusText()
            );
        });
    }
}

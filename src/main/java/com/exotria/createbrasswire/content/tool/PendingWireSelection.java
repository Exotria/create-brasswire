package com.exotria.createbrasswire.content.tool;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Data component stored on a {@link WiringToolItem} stack representing an in-progress two-step wire connection.
 */
public record PendingWireSelection(
        BlockPos receiverPos,
        int receiverSlot,
        String inputPortId,
        String dimensionId
) {
    public static final Codec<PendingWireSelection> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.fieldOf("receiver_pos").forGetter(PendingWireSelection::receiverPos),
            Codec.INT.optionalFieldOf("receiver_slot", 0).forGetter(PendingWireSelection::receiverSlot),
            Codec.STRING.fieldOf("input_port").forGetter(PendingWireSelection::inputPortId),
            Codec.STRING.fieldOf("dimension").forGetter(PendingWireSelection::dimensionId)
    ).apply(instance, PendingWireSelection::new));

    public static final StreamCodec<FriendlyByteBuf, PendingWireSelection> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PendingWireSelection::receiverPos,
            ByteBufCodecs.VAR_INT, PendingWireSelection::receiverSlot,
            ByteBufCodecs.STRING_UTF8, PendingWireSelection::inputPortId,
            ByteBufCodecs.STRING_UTF8, PendingWireSelection::dimensionId,
            PendingWireSelection::new
    );
}

package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server-to-client packet opening either {@code LabelPlateScreen} (after stamping or clicking a
 * 3x3 Label Plate) or {@code QuickLabelScreen} (for rapid custom labeling of any occupied chip).
 */
public record OpenLabelEditorPayload(
        BlockPos pos,
        int slot,
        boolean labelPlate,
        String currentLabel,
        String chipTitle
) implements CustomPacketPayload {

    public static final Type<OpenLabelEditorPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "open_label_editor")
    );

    public static final StreamCodec<FriendlyByteBuf, OpenLabelEditorPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public OpenLabelEditorPayload decode(FriendlyByteBuf buf) {
            return new OpenLabelEditorPayload(
                    buf.readBlockPos(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readUtf(48),
                    buf.readUtf(64)
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, OpenLabelEditorPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(Math.max(0, p.slot()));
            buf.writeBoolean(p.labelPlate());
            buf.writeUtf(p.currentLabel() == null ? "" : p.currentLabel(), 48);
            buf.writeUtf(p.chipTitle() == null ? "" : p.chipTitle(), 64);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(OpenLabelEditorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                if (payload.labelPlate()) {
                    com.exotria.createbrasswire.client.ClientScreenOpener.openLabelPlateConfig(
                            payload.pos(), payload.slot());
                } else {
                    com.exotria.createbrasswire.client.ClientScreenOpener.openQuickLabel(
                            payload.pos(), payload.slot(), payload.currentLabel(), payload.chipTitle());
                }
            }
        });
    }
}

package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.client.hud.LiveInspectState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C compact live port snapshot sent strictly to subscribed players at <= 5 Hz.
 */
public record InspectValuesPayload(
        BlockPos pos,
        int slot,
        String title,
        List<PortLine> inputs,
        List<PortLine> outputs,
        List<String> badges
) implements CustomPacketPayload {

    public record PortLine(String name, int colorRgb, String valueText, String sourceInfo) {}

    public static final Type<InspectValuesPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "inspect_values"));

    public static final StreamCodec<FriendlyByteBuf, InspectValuesPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public InspectValuesPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = com.exotria.createbrasswire.content.base.ChipGridGeometry.clampSlot(buf.readVarInt());
            String title = buf.readUtf(80);
            List<PortLine> inputs = readLines(buf);
            List<PortLine> outputs = readLines(buf);
            int badgeCount = Math.min(8, Math.max(0, buf.readVarInt()));
            List<String> badges = new ArrayList<>(badgeCount);
            for (int i = 0; i < badgeCount; i++) {
                badges.add(buf.readUtf(32));
            }
            return new InspectValuesPayload(pos, slot, title, inputs, outputs, badges);
        }

        @Override
        public void encode(FriendlyByteBuf buf, InspectValuesPayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(Math.max(0, payload.slot()));
            buf.writeUtf(payload.title(), 80);
            writeLines(buf, payload.inputs());
            writeLines(buf, payload.outputs());
            int badgeCount = Math.min(8, payload.badges().size());
            buf.writeVarInt(badgeCount);
            for (int i = 0; i < badgeCount; i++) {
                buf.writeUtf(payload.badges().get(i), 32);
            }
        }

        private List<PortLine> readLines(FriendlyByteBuf buf) {
            int n = Math.min(24, Math.max(0, buf.readVarInt()));
            List<PortLine> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                list.add(new PortLine(buf.readUtf(32), buf.readInt(), buf.readUtf(48), buf.readUtf(48)));
            }
            return list;
        }

        private void writeLines(FriendlyByteBuf buf, List<PortLine> lines) {
            int n = Math.min(24, lines.size());
            buf.writeVarInt(n);
            for (int i = 0; i < n; i++) {
                PortLine l = lines.get(i);
                buf.writeUtf(l.name(), 32);
                buf.writeInt(l.colorRgb());
                buf.writeUtf(l.valueText(), 48);
                buf.writeUtf(l.sourceInfo(), 48);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(InspectValuesPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LiveInspectState.update(payload));
    }
}

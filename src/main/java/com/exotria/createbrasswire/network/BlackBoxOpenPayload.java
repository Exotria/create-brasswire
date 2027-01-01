package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.log.BlackBoxLogic;
import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * On-demand server-to-client snapshot packet opening {@code BlackBoxLoggerScreen} with the full
 * {@link LogBuffer} so routine chunk sync packets never carry historical flight-log entries.
 */
public record BlackBoxOpenPayload(
        BlockPos pos,
        int slot,
        String label,
        int capacity,
        boolean autoWatch,
        List<String> watchLabels,
        byte[] watchSeverities,
        LogBuffer buffer
) implements CustomPacketPayload {

    public static final Type<BlackBoxOpenPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "black_box_open")
    );

    public BlackBoxOpenPayload {
        pos = pos.immutable();
        slot = Math.max(0, slot);
        label = label == null ? "" : label;
        capacity = BlackBoxLogic.clampCapacity(capacity);
        List<String> safeLabels = new ArrayList<>(BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS);
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            String raw = (watchLabels != null && i < watchLabels.size()) ? watchLabels.get(i) : "";
            safeLabels.add(BlackBoxLogic.sanitizeWatchLabel(raw, i));
        }
        watchLabels = List.copyOf(safeLabels);
        byte[] safeSevs = new byte[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];
        for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
            safeSevs[i] = (watchSeverities != null && i < watchSeverities.length)
                    ? BlackBoxLogic.clampSeverity(watchSeverities[i])
                    : BlackBoxLogic.DEFAULT_WATCH_SEVERITY;
        }
        watchSeverities = safeSevs;
        buffer = buffer == null ? LogBuffer.EMPTY : buffer;
    }

    public static final StreamCodec<FriendlyByteBuf, BlackBoxOpenPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public BlackBoxOpenPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = buf.readVarInt();
            String label = buf.readUtf(48);
            int capacity = buf.readVarInt();
            boolean autoWatch = buf.readBoolean();
            List<String> labels = new ArrayList<>(BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS);
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                labels.add(buf.readUtf(BlackBoxLogic.MAX_WATCH_LABEL_LEN));
            }
            byte[] sevs = new byte[BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS];
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                sevs[i] = buf.readByte();
            }
            LogBuffer log = WireValueCodecs.STREAM_CODEC.decode(buf).asLogBuffer();
            return new BlackBoxOpenPayload(pos, slot, label, capacity, autoWatch, labels, sevs, log);
        }

        @Override
        public void encode(FriendlyByteBuf buf, BlackBoxOpenPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(p.slot());
            buf.writeUtf(p.label(), 48);
            buf.writeVarInt(p.capacity());
            buf.writeBoolean(p.autoWatch());
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                buf.writeUtf(p.watchLabels().get(i), BlackBoxLogic.MAX_WATCH_LABEL_LEN);
            }
            for (int i = 0; i < BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS; i++) {
                buf.writeByte(p.watchSeverities()[i]);
            }
            WireValueCodecs.STREAM_CODEC.encode(buf, WireValue.ofLogBuffer(p.buffer()));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BlackBoxOpenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.ClientScreenOpener.openBlackBoxLogger(payload);
            }
        });
    }
}

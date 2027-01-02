package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.DiscoveredField;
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
 * On-demand S2C snapshot payload opening {@code BlockReaderScreen} with the target block's live
 * BlockState &amp; NBT fields so routine chunk sync packets never carry target NBT snapshots.
 */
public record BlockReaderOpenPayload(
        BlockPos pos,
        int slot,
        String label,
        String targetBlockName,
        String targetBlockId,
        BlockPos targetPos,
        boolean hasRemoteLink,
        int pollIntervalTicks,
        List<String> fieldPaths,
        List<DiscoveredField> discoveredFields
) implements CustomPacketPayload {

    public static final Type<BlockReaderOpenPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "block_reader_open")
    );

    public BlockReaderOpenPayload {
        pos = pos.immutable();
        slot = Math.max(0, slot);
        label = label == null ? "" : label;
        targetBlockName = targetBlockName == null ? "" : targetBlockName;
        targetBlockId = targetBlockId == null ? "" : targetBlockId;
        targetPos = targetPos == null ? pos : targetPos.immutable();
        pollIntervalTicks = BlockReaderLogic.clampPollInterval(pollIntervalTicks);

        List<String> safePaths = new ArrayList<>(BlockReaderLogic.FIELD_COUNT);
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            String raw = (fieldPaths != null && i < fieldPaths.size()) ? fieldPaths.get(i) : "";
            safePaths.add(BlockReaderLogic.sanitizeFieldPath(raw));
        }
        fieldPaths = List.copyOf(safePaths);

        if (discoveredFields == null || discoveredFields.isEmpty()) {
            discoveredFields = List.of();
        } else {
            int cap = Math.min(discoveredFields.size(), BlockReaderLogic.MAX_DISCOVERED_FIELDS);
            discoveredFields = List.copyOf(discoveredFields.subList(0, cap));
        }
    }

    public static final StreamCodec<FriendlyByteBuf, BlockReaderOpenPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public BlockReaderOpenPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = buf.readVarInt();
            String label = buf.readUtf(48);
            String targetName = buf.readUtf(96);
            String targetId = buf.readUtf(128);
            BlockPos targetPos = buf.readBlockPos();
            boolean hasRemoteLink = buf.readBoolean();
            int pollTicks = buf.readVarInt();
            List<String> paths = new ArrayList<>(BlockReaderLogic.FIELD_COUNT);
            for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
                paths.add(buf.readUtf(BlockReaderLogic.MAX_PATH_LENGTH));
            }
            int fieldCount = Math.max(0, Math.min(BlockReaderLogic.MAX_DISCOVERED_FIELDS, buf.readVarInt()));
            List<DiscoveredField> fields = new ArrayList<>(fieldCount);
            for (int i = 0; i < fieldCount; i++) {
                String path = buf.readUtf(BlockReaderLogic.MAX_PATH_LENGTH);
                String preview = buf.readUtf(BlockReaderLogic.MAX_PREVIEW_LENGTH);
                boolean numeric = buf.readBoolean();
                fields.add(new DiscoveredField(path, preview, numeric));
            }
            return new BlockReaderOpenPayload(pos, slot, label, targetName, targetId, targetPos,
                    hasRemoteLink, pollTicks, paths, fields);
        }

        @Override
        public void encode(FriendlyByteBuf buf, BlockReaderOpenPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(p.slot());
            buf.writeUtf(p.label(), 48);
            buf.writeUtf(p.targetBlockName(), 96);
            buf.writeUtf(p.targetBlockId(), 128);
            buf.writeBlockPos(p.targetPos());
            buf.writeBoolean(p.hasRemoteLink());
            buf.writeVarInt(p.pollIntervalTicks());
            for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
                buf.writeUtf(p.fieldPaths().get(i), BlockReaderLogic.MAX_PATH_LENGTH);
            }
            List<DiscoveredField> fields = p.discoveredFields();
            buf.writeVarInt(fields.size());
            for (DiscoveredField f : fields) {
                buf.writeUtf(f.path(), BlockReaderLogic.MAX_PATH_LENGTH);
                buf.writeUtf(f.valuePreview(), BlockReaderLogic.MAX_PREVIEW_LENGTH);
                buf.writeBoolean(f.numeric());
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BlockReaderOpenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.ClientScreenOpener.openBlockReader(payload);
            }
        });
    }
}

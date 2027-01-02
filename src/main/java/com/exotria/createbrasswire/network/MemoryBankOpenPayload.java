package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.memory.MemoryBankLogic;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * On-demand S2C snapshot payload opening {@code MemoryBankScreen} with the full RAM/ROM table
 * without syncing bulk memory cells in chunk {@code getUpdateTag()}.
 */
public record MemoryBankOpenPayload(
        BlockPos pos,
        int slot,
        String label,
        int capacity,
        boolean readOnly,
        String tableText
) implements CustomPacketPayload {

    public static final Type<MemoryBankOpenPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "memory_bank_open")
    );

    public MemoryBankOpenPayload {
        label = label == null ? "" : label;
        capacity = MemoryBankLogic.clampCapacity(capacity);
        tableText = tableText == null ? "" : tableText;
    }

    public static final StreamCodec<FriendlyByteBuf, MemoryBankOpenPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public MemoryBankOpenPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = buf.readVarInt();
            String label = buf.readUtf(64);
            int capacity = buf.readVarInt();
            boolean readOnly = buf.readBoolean();
            String tableText = buf.readUtf(32767);
            return new MemoryBankOpenPayload(pos, slot, label, capacity, readOnly, tableText);
        }

        @Override
        public void encode(FriendlyByteBuf buf, MemoryBankOpenPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(p.slot());
            buf.writeUtf(p.label(), 64);
            buf.writeVarInt(p.capacity());
            buf.writeBoolean(p.readOnly());
            buf.writeUtf(p.tableText(), 32767);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(MemoryBankOpenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.ClientScreenOpener.openMemoryBank(payload);
            }
        });
    }
}

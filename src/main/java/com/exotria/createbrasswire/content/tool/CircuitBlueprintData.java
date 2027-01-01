package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.CircuitDuplicatorMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Versioned 3x3 circuit board blueprint stored on a Brass Toolgun by the {@code Circuit Duplicator}
 * sub-tool. Captures all occupied slots, gate/constant/button/label configs, and internal
 * same-block jumpers while stripping external world wires.
 */
public record CircuitBlueprintData(
        int schemaVersion,
        String boardName,
        CompoundTag boardTag,
        int slotCount,
        int tier1Count,
        int tier2Count,
        int tier3Count,
        int jumperCount
) {
    public static final int CURRENT_SCHEMA = 1;

    public static final CircuitBlueprintData EMPTY =
            new CircuitBlueprintData(CURRENT_SCHEMA, "", new CompoundTag(), 0, 0, 0, 0, 0);

    public CircuitBlueprintData {
        schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA : schemaVersion;
        boardName = boardName == null ? "" : (boardName.length() > 64 ? boardName.substring(0, 64) : boardName);
        boardTag = boardTag == null ? new CompoundTag() : boardTag.copy();
        slotCount = Math.max(0, Math.min(9, slotCount));
        tier1Count = Math.max(0, Math.min(9, tier1Count));
        tier2Count = Math.max(0, Math.min(9, tier2Count));
        tier3Count = Math.max(0, Math.min(9, tier3Count));
        jumperCount = Math.max(0, jumperCount);
    }

    public static CircuitBlueprintData of(
            String boardName,
            CompoundTag boardTag,
            CircuitDuplicatorMath.BlueprintCost cost
    ) {
        if (cost == null || cost.isEmpty() || boardTag == null || boardTag.isEmpty()) {
            return EMPTY;
        }
        return new CircuitBlueprintData(
                CURRENT_SCHEMA,
                boardName,
                boardTag.copy(),
                cost.totalSlots(),
                cost.tier1Count(),
                cost.tier2Count(),
                cost.tier3Count(),
                cost.internalJumperCount()
        );
    }

    public boolean isEmpty() {
        return slotCount <= 0 || boardTag.isEmpty();
    }

    public CompoundTag boardTagCopy() {
        return boardTag.copy();
    }

    public int countFor(ChipTier tier) {
        if (tier == null) return 0;
        return switch (tier) {
            case TIER_1 -> tier1Count;
            case TIER_2 -> tier2Count;
            case TIER_3 -> tier3Count;
        };
    }

    public String formatCostCompact() {
        return new CircuitDuplicatorMath.BlueprintCost(slotCount, tier1Count, tier2Count, tier3Count, jumperCount)
                .formatCompact();
    }

    public static final Codec<CircuitBlueprintData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("schema", CURRENT_SCHEMA).forGetter(CircuitBlueprintData::schemaVersion),
            Codec.STRING.optionalFieldOf("name", "").forGetter(CircuitBlueprintData::boardName),
            CompoundTag.CODEC.optionalFieldOf("board", new CompoundTag()).forGetter(CircuitBlueprintData::boardTag),
            Codec.INT.optionalFieldOf("slots", 0).forGetter(CircuitBlueprintData::slotCount),
            Codec.INT.optionalFieldOf("t1", 0).forGetter(CircuitBlueprintData::tier1Count),
            Codec.INT.optionalFieldOf("t2", 0).forGetter(CircuitBlueprintData::tier2Count),
            Codec.INT.optionalFieldOf("t3", 0).forGetter(CircuitBlueprintData::tier3Count),
            Codec.INT.optionalFieldOf("jumpers", 0).forGetter(CircuitBlueprintData::jumperCount)
    ).apply(instance, CircuitBlueprintData::new));

    public static final StreamCodec<FriendlyByteBuf, CircuitBlueprintData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CircuitBlueprintData decode(FriendlyByteBuf buf) {
            int schema = buf.readVarInt();
            String name = buf.readUtf(64);
            CompoundTag tag = buf.readNbt();
            int slots = buf.readVarInt();
            int t1 = buf.readVarInt();
            int t2 = buf.readVarInt();
            int t3 = buf.readVarInt();
            int jumpers = buf.readVarInt();
            return new CircuitBlueprintData(schema, name, tag == null ? new CompoundTag() : tag,
                    slots, t1, t2, t3, jumpers);
        }

        @Override
        public void encode(FriendlyByteBuf buf, CircuitBlueprintData d) {
            buf.writeVarInt(d.schemaVersion());
            buf.writeUtf(d.boardName(), 64);
            buf.writeNbt(d.boardTag());
            buf.writeVarInt(d.slotCount());
            buf.writeVarInt(d.tier1Count());
            buf.writeVarInt(d.tier2Count());
            buf.writeVarInt(d.tier3Count());
            buf.writeVarInt(d.jumperCount());
        }
    };
}

package com.exotria.createbrasswire.content.tool;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Versioned {@code DataComponent} attached to removed stateful/configured 3x3 chip items
 * (e.g. custom Formula Gates, non-zero Constant chips, labeled PIDs, configured FX Emitters)
 * so their settings survive breaking, wrenching, Toolgun Smart Preserve, and re-placement.
 */
public record SavedChipData(
        int schemaVersion,
        String entryId,
        String label,
        CompoundTag configTag
) {
    public static final int SCHEMA_VERSION = 1;

    public SavedChipData {
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
        entryId = entryId == null ? "" : entryId;
        label = label == null ? "" : label;
        configTag = configTag == null ? new CompoundTag() : configTag.copy();
    }

    public static SavedChipData of(String entryId, String label, CompoundTag configTag) {
        return new SavedChipData(SCHEMA_VERSION, entryId, label, configTag);
    }

    public CompoundTag configTagCopy() {
        return configTag.copy();
    }

    public boolean isEmpty() {
        return entryId.isEmpty() && label.isEmpty() && configTag.isEmpty();
    }

    public static final Codec<SavedChipData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("v", SCHEMA_VERSION).forGetter(SavedChipData::schemaVersion),
            Codec.STRING.optionalFieldOf("entry_id", "").forGetter(SavedChipData::entryId),
            Codec.STRING.optionalFieldOf("label", "").forGetter(SavedChipData::label),
            CompoundTag.CODEC.optionalFieldOf("config", new CompoundTag()).forGetter(SavedChipData::configTagCopy)
    ).apply(instance, SavedChipData::new));

    public static final StreamCodec<FriendlyByteBuf, SavedChipData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public SavedChipData decode(FriendlyByteBuf buf) {
            int version = buf.readVarInt();
            String entry = buf.readUtf(128);
            String lbl = buf.readUtf(64);
            CompoundTag tag = buf.readNbt();
            return new SavedChipData(version, entry, lbl, tag == null ? new CompoundTag() : tag);
        }

        @Override
        public void encode(FriendlyByteBuf buf, SavedChipData data) {
            buf.writeVarInt(data.schemaVersion());
            buf.writeUtf(data.entryId(), 128);
            buf.writeUtf(data.label(), 64);
            buf.writeNbt(data.configTag());
        }
    };
}

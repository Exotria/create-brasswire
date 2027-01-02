package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.core.logistics.CompiledManifestData;
import com.exotria.createbrasswire.core.logistics.CompiledManifestData.ManifestRow;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * NBT, DFU {@link Codec}, and {@link StreamCodec} serialization for {@link CompiledManifestData}.
 */
public final class CompiledManifestDataNbt {

    private static final String KEY_VERSION = "SchemaVersion";
    private static final String KEY_TITLE = "ManifestTitle";
    private static final String KEY_ROWS = "ManifestRows";
    private static final String KEY_SPEC = "Spec";
    private static final String KEY_COUNT = "Count";

    private static final Codec<ManifestRow> ROW_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("spec").forGetter(r -> r.spec().toSpecString()),
            Codec.INT.fieldOf("count").forGetter(ManifestRow::targetCount)
    ).apply(instance, (specStr, count) -> new ManifestRow(MatchSpec.parse(specStr), count)));

    public static final Codec<CompiledManifestData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("v", CompiledManifestData.SCHEMA_VERSION).forGetter(CompiledManifestData::schemaVersion),
            Codec.STRING.optionalFieldOf("title", "").forGetter(CompiledManifestData::title),
            ROW_CODEC.listOf().optionalFieldOf("rows", List.of()).forGetter(CompiledManifestData::rows)
    ).apply(instance, CompiledManifestData::new));

    public static final StreamCodec<FriendlyByteBuf, CompiledManifestData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CompiledManifestData decode(FriendlyByteBuf buf) {
            int version = buf.readVarInt();
            String title = buf.readUtf(CompiledManifestData.MAX_TITLE_LENGTH);
            int size = Math.max(0, Math.min(CompiledManifestData.MAX_ROWS, buf.readVarInt()));
            List<ManifestRow> rows = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                String spec = buf.readUtf(MatchSpec.MAX_ID_LENGTH + 16);
                int count = buf.readVarInt();
                rows.add(new ManifestRow(MatchSpec.parse(spec), count));
            }
            return new CompiledManifestData(version, title, rows);
        }

        @Override
        public void encode(FriendlyByteBuf buf, CompiledManifestData data) {
            CompiledManifestData safe = data == null ? CompiledManifestData.EMPTY : data;
            buf.writeVarInt(safe.schemaVersion());
            buf.writeUtf(safe.title(), CompiledManifestData.MAX_TITLE_LENGTH);
            List<ManifestRow> rows = safe.rows();
            buf.writeVarInt(rows.size());
            for (ManifestRow row : rows) {
                buf.writeUtf(row.spec().toSpecString(), MatchSpec.MAX_ID_LENGTH + 16);
                buf.writeVarInt(row.targetCount());
            }
        }
    };

    private CompiledManifestDataNbt() {}

    public static void writeToTag(CompoundTag tag, CompiledManifestData data) {
        if (tag == null) {
            return;
        }
        CompiledManifestData safe = data == null ? CompiledManifestData.EMPTY : data;
        tag.putInt(KEY_VERSION, safe.schemaVersion());
        tag.putString(KEY_TITLE, safe.title());
        ListTag list = new ListTag();
        for (ManifestRow row : safe.rows()) {
            CompoundTag rt = new CompoundTag();
            rt.putString(KEY_SPEC, row.spec().toSpecString());
            rt.putInt(KEY_COUNT, row.targetCount());
            list.add(rt);
        }
        tag.put(KEY_ROWS, list);
    }

    public static CompiledManifestData readFromTag(CompoundTag tag) {
        if (tag == null || !tag.contains(KEY_ROWS, Tag.TAG_LIST)) {
            if (tag != null && tag.contains(KEY_TITLE)) {
                return CompiledManifestData.compile(tag.getString(KEY_TITLE), List.of());
            }
            return CompiledManifestData.EMPTY;
        }
        int version = tag.contains(KEY_VERSION) ? tag.getInt(KEY_VERSION) : CompiledManifestData.SCHEMA_VERSION;
        String title = tag.getString(KEY_TITLE);
        ListTag list = tag.getList(KEY_ROWS, Tag.TAG_COMPOUND);
        int cap = Math.min(list.size(), CompiledManifestData.MAX_ROWS);
        List<ManifestRow> rows = new ArrayList<>(cap);
        for (int i = 0; i < cap; i++) {
            CompoundTag rt = list.getCompound(i);
            MatchSpec spec = MatchSpec.parse(rt.getString(KEY_SPEC));
            if (!spec.isEmpty()) {
                rows.add(new ManifestRow(spec, rt.getInt(KEY_COUNT)));
            }
        }
        return new CompiledManifestData(version, title, rows);
    }
}

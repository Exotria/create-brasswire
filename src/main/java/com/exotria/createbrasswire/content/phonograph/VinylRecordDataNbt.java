package com.exotria.createbrasswire.content.phonograph;

import com.exotria.createbrasswire.core.phonograph.VinylRecordData;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Compact schema-versioned NBT, {@link Codec}, and {@link StreamCodec} bridge for
 * {@link VinylRecordData} stored in {@code DataComponents} on {@link ResurfacedVinylDiscItem}.
 */
public final class VinylRecordDataNbt {

    public static final Codec<VinylRecordData> CODEC = CompoundTag.CODEC.xmap(
            VinylRecordDataNbt::read,
            VinylRecordDataNbt::write
    );

    public static final StreamCodec<ByteBuf, VinylRecordData> STREAM_CODEC =
            ByteBufCodecs.COMPOUND_TAG.map(VinylRecordDataNbt::read, VinylRecordDataNbt::write);

    private VinylRecordDataNbt() {}

    public static CompoundTag write(VinylRecordData data) {
        VinylRecordData safe = data == null ? VinylRecordData.BLANK : data;
        CompoundTag tag = new CompoundTag();
        tag.putInt("VVer", VinylRecordData.SCHEMA_VERSION);
        if (!safe.title().isEmpty()) {
            tag.putString("Title", safe.title());
        }
        tag.putInt("Color", safe.labelColorRgb());
        if (!safe.sourceDiscId().isEmpty()) {
            tag.putString("Src", safe.sourceDiscId());
        }
        tag.putInt("Frames", safe.totalFrames());

        ListTag mins = new ListTag();
        ListTag maxs = new ListTag();
        for (int c = 0; c < VinylRecordData.CHANNELS; c++) {
            mins.add(FloatTag.valueOf(safe.channelMin(c)));
            maxs.add(FloatTag.valueOf(safe.channelMax(c)));
        }
        tag.put("Min", mins);
        tag.put("Max", maxs);

        byte[] packed = safe.copyPackedKeyframes();
        if (packed.length > 0) {
            tag.putByteArray("Kf", packed);
        }
        return tag;
    }

    public static VinylRecordData read(CompoundTag tag) {
        if (tag == null) {
            return VinylRecordData.BLANK;
        }
        String title = tag.getString("Title");
        int color = tag.contains("Color", Tag.TAG_INT)
                ? tag.getInt("Color")
                : VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
        String src = tag.getString("Src");
        int frames = tag.getInt("Frames");

        float[] mins = new float[]{0f, 0f, 0f, 0f};
        float[] maxs = new float[]{1f, 1f, 1f, 1f};
        if (tag.contains("Min", Tag.TAG_LIST) && tag.contains("Max", Tag.TAG_LIST)) {
            ListTag minList = tag.getList("Min", Tag.TAG_FLOAT);
            ListTag maxList = tag.getList("Max", Tag.TAG_FLOAT);
            for (int c = 0; c < VinylRecordData.CHANNELS; c++) {
                if (c < minList.size()) mins[c] = minList.getFloat(c);
                if (c < maxList.size()) maxs[c] = maxList.getFloat(c);
            }
        }
        byte[] packed = tag.contains("Kf", Tag.TAG_BYTE_ARRAY) ? tag.getByteArray("Kf") : new byte[0];
        return new VinylRecordData(title, color, src, frames, mins, maxs, packed);
    }
}

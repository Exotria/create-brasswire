package com.exotria.createbrasswire.content.punchcard;

import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.punchcard.PunchcardData.CardKind;
import com.exotria.createbrasswire.core.punchcard.PunchcardData.CorruptionMode;
import com.exotria.createbrasswire.core.value.WireValue;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * Versioned NBT, DFU {@link Codec}, and bounded {@link StreamCodec} bridge for {@link PunchcardData}.
 * Reuses {@link WireValueCodecs} so every typed slot (`Number`, `String`, `Vec3`, `ItemFilter`)
 * serializes identically across the whole mod.
 */
public final class PunchcardDataNbt {

    private static final long MAX_NETWORK_NBT_BYTES = 32768L;

    public static final Codec<PunchcardData> CODEC =
            CompoundTag.CODEC.xmap(PunchcardDataNbt::fromTag, PunchcardDataNbt::toTag);

    public static final StreamCodec<FriendlyByteBuf, PunchcardData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PunchcardData decode(FriendlyByteBuf buf) {
            Tag raw = buf.readNbt(NbtAccounter.create(MAX_NETWORK_NBT_BYTES));
            return raw instanceof CompoundTag ct ? fromTag(ct) : PunchcardData.BLANK;
        }

        @Override
        public void encode(FriendlyByteBuf buf, PunchcardData data) {
            buf.writeNbt(toTag(data));
        }
    };

    private PunchcardDataNbt() {}

    public static CompoundTag toTag(PunchcardData data) {
        CompoundTag tag = new CompoundTag();
        if (data == null) {
            data = PunchcardData.BLANK;
        }
        tag.putInt("v", data.schemaVersion());
        tag.putString("kind", data.kind().serializedName());
        if (!data.cardName().isEmpty()) {
            tag.putString("name", data.cardName());
        }
        tag.putInt("stripe", data.stripeColorRgb());
        if (!data.values().isEmpty()) {
            ListTag list = new ListTag();
            for (WireValue v : data.values()) {
                list.add(WireValueCodecs.toTag(v));
            }
            tag.put("values", list);
        }
        if (data.isMacro()) {
            tag.putInt("stepWidth", data.stepWidth());
            tag.putInt("stepInterval", data.stepIntervalTicks());
        }
        if (data.isCorrupted()) {
            tag.putString("corrMode", data.corruptionMode().serializedName());
            tag.putDouble("corrSeed", data.corruptionSeed());
        }
        return tag;
    }

    public static PunchcardData fromTag(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return PunchcardData.BLANK;
        }
        int version = tag.contains("v") ? tag.getInt("v") : PunchcardData.SCHEMA_VERSION;
        CardKind kind = CardKind.byName(tag.getString("kind"));
        String name = tag.getString("name");
        int stripe = tag.contains("stripe") ? tag.getInt("stripe") : PunchcardData.DEFAULT_STRIPE_RGB;

        List<WireValue> values = new ArrayList<>();
        if (tag.contains("values", Tag.TAG_LIST)) {
            ListTag list = tag.getList("values", Tag.TAG_COMPOUND);
            int cap = Math.min(list.size(), PunchcardData.HIGH_DENSITY_MAX_SLOTS);
            for (int i = 0; i < cap; i++) {
                values.add(WireValueCodecs.fromTag(list.getCompound(i)));
            }
        }
        int stepWidth = tag.contains("stepWidth") ? tag.getInt("stepWidth") : 4;
        int stepInterval = tag.contains("stepInterval") ? tag.getInt("stepInterval") : 0;
        CorruptionMode corrMode = CorruptionMode.byName(tag.getString("corrMode"));
        double corrSeed = tag.contains("corrSeed") ? tag.getDouble("corrSeed") : 0.0;

        return new PunchcardData(version, kind, name, stripe, values, stepWidth, stepInterval, corrMode, corrSeed);
    }
}

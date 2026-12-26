package com.exotria.createbrasswire.core.value;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Mojang Codec, NeoForge StreamCodec, and CompoundTag helpers for {@link WireValue}.
 */
public final class WireValueCodecs {
    private WireValueCodecs() {}

    public static final Codec<WireValue> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("type").forGetter(v -> v.type().serializedName()),
            Codec.DOUBLE.optionalFieldOf("n", 0.0).forGetter(v -> v instanceof WireValue.NumberValue nv ? nv.value() : 0.0),
            Codec.STRING.optionalFieldOf("s", "").forGetter(v -> v instanceof WireValue.StringValue sv ? sv.value() : ""),
            Codec.DOUBLE.optionalFieldOf("x", 0.0).forGetter(v -> v instanceof WireValue.VectorValue vv ? vv.x() : 0.0),
            Codec.DOUBLE.optionalFieldOf("y", 0.0).forGetter(v -> v instanceof WireValue.VectorValue vv ? vv.y() : 0.0),
            Codec.DOUBLE.optionalFieldOf("z", 0.0).forGetter(v -> v instanceof WireValue.VectorValue vv ? vv.z() : 0.0)
    ).apply(instance, (typeName, n, s, x, y, z) -> switch (PortType.byName(typeName)) {
        case STRING -> WireValue.ofString(s);
        case VECTOR -> WireValue.ofVector(x, y, z);
        case NUMBER, ANY -> WireValue.ofNumber(n);
    }));

    public static final StreamCodec<FriendlyByteBuf, WireValue> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public WireValue decode(FriendlyByteBuf buf) {
            byte tag = buf.readByte();
            return switch (tag) {
                case 1 -> WireValue.ofString(buf.readUtf(WireValue.DEFAULT_MAX_STRING_LENGTH));
                case 2 -> WireValue.ofVector(buf.readDouble(), buf.readDouble(), buf.readDouble());
                default -> WireValue.ofNumber(buf.readDouble());
            };
        }

        @Override
        public void encode(FriendlyByteBuf buf, WireValue value) {
            switch (value) {
                case WireValue.NumberValue nv -> {
                    buf.writeByte(0);
                    buf.writeDouble(nv.value());
                }
                case WireValue.StringValue sv -> {
                    buf.writeByte(1);
                    buf.writeUtf(sv.value(), WireValue.DEFAULT_MAX_STRING_LENGTH);
                }
                case WireValue.VectorValue vv -> {
                    buf.writeByte(2);
                    buf.writeDouble(vv.x());
                    buf.writeDouble(vv.y());
                    buf.writeDouble(vv.z());
                }
            }
        }
    };

    public static CompoundTag toTag(WireValue value) {
        CompoundTag tag = new CompoundTag();
        if (value == null) {
            tag.putString("t", PortType.NUMBER.serializedName());
            tag.putDouble("n", 0.0);
            return tag;
        }
        tag.putString("t", value.type().serializedName());
        switch (value) {
            case WireValue.NumberValue nv -> tag.putDouble("n", nv.value());
            case WireValue.StringValue sv -> tag.putString("s", sv.value());
            case WireValue.VectorValue vv -> {
                tag.putDouble("x", vv.x());
                tag.putDouble("y", vv.y());
                tag.putDouble("z", vv.z());
            }
        }
        return tag;
    }

    public static WireValue fromTag(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return WireValue.ZERO;
        }
        return switch (PortType.byName(tag.getString("t"))) {
            case STRING -> WireValue.ofString(tag.getString("s"));
            case VECTOR -> WireValue.ofVector(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
            case NUMBER, ANY -> WireValue.ofNumber(tag.getDouble("n"));
        };
    }
}

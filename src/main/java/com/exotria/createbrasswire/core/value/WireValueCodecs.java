package com.exotria.createbrasswire.core.value;

import com.exotria.createbrasswire.core.port.GridPos;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Mojang Codec, NeoForge StreamCodec, and CompoundTag helpers for {@link WireValue}.
 */
public final class WireValueCodecs {
    private WireValueCodecs() {}

    public static final Codec<WireValue> CODEC = CompoundTag.CODEC.xmap(
            WireValueCodecs::fromTag,
            WireValueCodecs::toTag
    );

    public static final StreamCodec<FriendlyByteBuf, WireValue> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public WireValue decode(FriendlyByteBuf buf) {
            byte tag = buf.readByte();
            return switch (tag) {
                case 1 -> WireValue.ofString(buf.readUtf(WireValue.DEFAULT_MAX_STRING_LENGTH));
                case 2 -> WireValue.ofVector(buf.readDouble(), buf.readDouble(), buf.readDouble());
                case 3 -> decodeTarget(buf);
                case 4 -> decodeItemFilter(buf);
                case 5 -> decodeLogBuffer(buf);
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
                case WireValue.TargetValue tv -> {
                    buf.writeByte(3);
                    encodeTarget(buf, tv.ref());
                }
                case WireValue.ItemFilterValue fv -> {
                    buf.writeByte(4);
                    encodeItemFilter(buf, fv.spec());
                }
                case WireValue.LogBufferValue lv -> {
                    buf.writeByte(5);
                    encodeLogBuffer(buf, lv.buffer());
                }
            }
        }
    };

    private static void encodeTarget(FriendlyByteBuf buf, TargetRef ref) {
        buf.writeByte(ref.kind().ordinal());
        switch (ref.kind()) {
            case ENTITY, SUBLEVEL -> buf.writeUUID(ref.uuid());
            case BLOCK -> {
                GridPos p = ref.blockPos();
                buf.writeVarInt(p.x());
                buf.writeVarInt(p.y());
                buf.writeVarInt(p.z());
            }
            case NONE -> {
            }
        }
        buf.writeUtf(ref.dimensionId(), 128);
        buf.writeUtf(ref.label(), TargetRef.MAX_LABEL_LENGTH);
    }

    private static WireValue decodeTarget(FriendlyByteBuf buf) {
        int ord = buf.readByte() & 0xFF;
        TargetRef.Kind[] kinds = TargetRef.Kind.values();
        TargetRef.Kind kind = ord < kinds.length ? kinds[ord] : TargetRef.Kind.NONE;
        UUID uuid = null;
        GridPos pos = null;
        switch (kind) {
            case ENTITY, SUBLEVEL -> uuid = buf.readUUID();
            case BLOCK -> pos = new GridPos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
            case NONE -> {
            }
        }
        String dim = buf.readUtf(128);
        String label = buf.readUtf(TargetRef.MAX_LABEL_LENGTH);
        return WireValue.ofTarget(new TargetRef(kind, uuid, pos, dim, label));
    }

    private static void encodeItemFilter(FriendlyByteBuf buf, MatchSpec spec) {
        buf.writeByte(spec.kind().ordinal());
        buf.writeUtf(spec.id(), MatchSpec.MAX_ID_LENGTH);
        buf.writeVarInt(spec.count());
    }

    private static WireValue decodeItemFilter(FriendlyByteBuf buf) {
        int ord = buf.readByte() & 0xFF;
        MatchSpec.Kind[] kinds = MatchSpec.Kind.values();
        MatchSpec.Kind kind = ord < kinds.length ? kinds[ord] : MatchSpec.Kind.EMPTY;
        String id = buf.readUtf(MatchSpec.MAX_ID_LENGTH);
        int count = buf.readVarInt();
        return WireValue.ofItemFilter(new MatchSpec(kind, id, count));
    }

    private static void encodeLogBuffer(FriendlyByteBuf buf, LogBuffer buffer) {
        List<LogBuffer.LogEntry> entries = buffer.entries();
        int count = Math.min(entries.size(), LogBuffer.MAX_ENTRIES);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            LogBuffer.LogEntry e = entries.get(i);
            buf.writeVarLong(e.tick());
            buf.writeByte(e.severity());
            buf.writeUtf(e.message(), LogBuffer.MAX_MESSAGE_LENGTH);
        }
    }

    private static WireValue decodeLogBuffer(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > LogBuffer.MAX_ENTRIES) {
            throw new IllegalArgumentException("LogBuffer packet entry count out of range: " + count);
        }
        List<LogBuffer.LogEntry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long tick = buf.readVarLong();
            byte sev = buf.readByte();
            String msg = buf.readUtf(LogBuffer.MAX_MESSAGE_LENGTH);
            entries.add(new LogBuffer.LogEntry(tick, sev, msg));
        }
        return WireValue.ofLogBuffer(LogBuffer.of(entries));
    }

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
            case WireValue.TargetValue tv -> {
                TargetRef ref = tv.ref();
                tag.putString("k", ref.kind().serializedName());
                if (ref.uuid() != null) {
                    tag.putUUID("u", ref.uuid());
                }
                if (ref.blockPos() != null) {
                    tag.putInt("bx", ref.blockPos().x());
                    tag.putInt("by", ref.blockPos().y());
                    tag.putInt("bz", ref.blockPos().z());
                }
                if (!ref.dimensionId().isEmpty()) {
                    tag.putString("dim", ref.dimensionId());
                }
                if (!ref.label().isEmpty()) {
                    tag.putString("lbl", ref.label());
                }
            }
            case WireValue.ItemFilterValue fv -> {
                MatchSpec spec = fv.spec();
                tag.putString("k", spec.kind().serializedName());
                if (!spec.id().isEmpty()) {
                    tag.putString("id", spec.id());
                }
                if (spec.count() > 0) {
                    tag.putInt("cnt", spec.count());
                }
            }
            case WireValue.LogBufferValue lv -> {
                ListTag list = new ListTag();
                for (LogBuffer.LogEntry e : lv.buffer().entries()) {
                    CompoundTag entryTag = new CompoundTag();
                    entryTag.putLong("tk", e.tick());
                    entryTag.putByte("sv", e.severity());
                    entryTag.putString("m", e.message());
                    list.add(entryTag);
                }
                tag.put("entries", list);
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
            case TARGET -> {
                TargetRef.Kind kind = TargetRef.Kind.byName(tag.getString("k"));
                UUID uuid = tag.hasUUID("u") ? tag.getUUID("u") : null;
                GridPos pos = (kind == TargetRef.Kind.BLOCK && tag.contains("bx"))
                        ? new GridPos(tag.getInt("bx"), tag.getInt("by"), tag.getInt("bz"))
                        : null;
                yield WireValue.ofTarget(new TargetRef(kind, uuid, pos, tag.getString("dim"), tag.getString("lbl")));
            }
            case ITEM_FILTER -> {
                MatchSpec.Kind kind = MatchSpec.Kind.byName(tag.getString("k"));
                yield WireValue.ofItemFilter(new MatchSpec(kind, tag.getString("id"), tag.getInt("cnt")));
            }
            case LOG_BUFFER -> {
                ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
                int start = Math.max(0, list.size() - LogBuffer.MAX_ENTRIES);
                List<LogBuffer.LogEntry> entries = new ArrayList<>(list.size() - start);
                for (int i = start; i < list.size(); i++) {
                    CompoundTag entryTag = list.getCompound(i);
                    entries.add(new LogBuffer.LogEntry(
                            entryTag.getLong("tk"),
                            entryTag.getByte("sv"),
                            entryTag.getString("m")
                    ));
                }
                yield WireValue.ofLogBuffer(LogBuffer.of(entries));
            }
            case NUMBER, ANY -> WireValue.ofNumber(tag.getDouble("n"));
        };
    }
}

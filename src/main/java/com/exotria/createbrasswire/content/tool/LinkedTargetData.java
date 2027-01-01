package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;
import java.util.UUID;

/**
 * Versioned {@link TargetRef} binding captured by the Brass Toolgun's {@code Linker} utility sub-tool
 * (entities, Create/Brasswire Seats, Sable sublevels, or blocks).
 */
public record LinkedTargetData(
        int schemaVersion,
        TargetRef target
) {
    public static final int CURRENT_SCHEMA = 1;
    public static final LinkedTargetData EMPTY = new LinkedTargetData(CURRENT_SCHEMA, TargetRef.EMPTY);

    public LinkedTargetData {
        schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA : schemaVersion;
        target = target == null ? TargetRef.EMPTY : target;
    }

    public static LinkedTargetData of(TargetRef target) {
        return target == null || !target.isValid() ? EMPTY : new LinkedTargetData(CURRENT_SCHEMA, target);
    }

    public boolean isValid() {
        return target.isValid();
    }

    private static TargetRef decodeFields(
            String kindStr,
            Optional<String> uuidStr,
            Optional<Integer> bx,
            Optional<Integer> by,
            Optional<Integer> bz,
            String dim,
            String label
    ) {
        TargetRef.Kind kind = TargetRef.Kind.byName(kindStr);
        UUID uuid = null;
        if (uuidStr.isPresent() && !uuidStr.get().isEmpty()) {
            try {
                uuid = UUID.fromString(uuidStr.get());
            } catch (IllegalArgumentException ignored) {}
        }
        GridPos bp = (bx.isPresent() && by.isPresent() && bz.isPresent())
                ? new GridPos(bx.get(), by.get(), bz.get())
                : null;
        return new TargetRef(kind, uuid, bp, dim, label);
    }

    public static final Codec<LinkedTargetData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("schema", CURRENT_SCHEMA).forGetter(LinkedTargetData::schemaVersion),
            Codec.STRING.optionalFieldOf("kind", "none").forGetter(d -> d.target().kind().serializedName()),
            Codec.STRING.optionalFieldOf("uuid").forGetter(d -> Optional.ofNullable(d.target().uuid()).map(UUID::toString)),
            Codec.INT.optionalFieldOf("bx").forGetter(d -> d.target().blockPos() != null ? Optional.of(d.target().blockPos().x()) : Optional.empty()),
            Codec.INT.optionalFieldOf("by").forGetter(d -> d.target().blockPos() != null ? Optional.of(d.target().blockPos().y()) : Optional.empty()),
            Codec.INT.optionalFieldOf("bz").forGetter(d -> d.target().blockPos() != null ? Optional.of(d.target().blockPos().z()) : Optional.empty()),
            Codec.STRING.optionalFieldOf("dim", "").forGetter(d -> d.target().dimensionId()),
            Codec.STRING.optionalFieldOf("label", "").forGetter(d -> d.target().label())
    ).apply(instance, (schema, kind, uuid, bx, by, bz, dim, label) ->
            new LinkedTargetData(schema, decodeFields(kind, uuid, bx, by, bz, dim, label))));

    public static final StreamCodec<FriendlyByteBuf, LinkedTargetData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public LinkedTargetData decode(FriendlyByteBuf buf) {
            int schema = buf.readVarInt();
            TargetRef.Kind kind = TargetRef.Kind.byName(buf.readUtf(16));
            boolean hasUuid = buf.readBoolean();
            UUID uuid = hasUuid ? buf.readUUID() : null;
            boolean hasBlock = buf.readBoolean();
            GridPos bp = hasBlock ? new GridPos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()) : null;
            String dim = buf.readUtf(128);
            String label = buf.readUtf(TargetRef.MAX_LABEL_LENGTH);
            return new LinkedTargetData(schema, new TargetRef(kind, uuid, bp, dim, label));
        }

        @Override
        public void encode(FriendlyByteBuf buf, LinkedTargetData d) {
            buf.writeVarInt(d.schemaVersion());
            TargetRef t = d.target();
            buf.writeUtf(t.kind().serializedName(), 16);
            buf.writeBoolean(t.uuid() != null);
            if (t.uuid() != null) {
                buf.writeUUID(t.uuid());
            }
            buf.writeBoolean(t.blockPos() != null);
            if (t.blockPos() != null) {
                buf.writeVarInt(t.blockPos().x());
                buf.writeVarInt(t.blockPos().y());
                buf.writeVarInt(t.blockPos().z());
            }
            buf.writeUtf(t.dimensionId(), 128);
            buf.writeUtf(t.label(), TargetRef.MAX_LABEL_LENGTH);
        }
    };
}

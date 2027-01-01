package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.tool.ToolgunRulerMath;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Stored Point A / Point B measurement state on a Brass Toolgun for the {@code Measuring Stick / Ruler}
 * sub-tool. Coordinates are stored in global world space (already projected out of Sable sublevels).
 */
public record RulerMeasureData(
        boolean hasPointA,
        Vec3d pointA,
        boolean hasPointB,
        Vec3d pointB,
        String dimensionId
) {
    public static final RulerMeasureData EMPTY =
            new RulerMeasureData(false, Vec3d.ZERO, false, Vec3d.ZERO, "");

    private static final Codec<Vec3d> VEC3D_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("x", 0.0).forGetter(Vec3d::x),
            Codec.DOUBLE.optionalFieldOf("y", 0.0).forGetter(Vec3d::y),
            Codec.DOUBLE.optionalFieldOf("z", 0.0).forGetter(Vec3d::z)
    ).apply(instance, Vec3d::new));

    public RulerMeasureData {
        pointA = pointA == null ? Vec3d.ZERO : pointA;
        pointB = pointB == null ? Vec3d.ZERO : pointB;
        dimensionId = dimensionId == null ? "" : (dimensionId.length() > 128 ? dimensionId.substring(0, 128) : dimensionId);
        if (!hasPointA) {
            hasPointB = false;
        }
    }

    public static RulerMeasureData ofPointA(Vec3d a, String dimensionId) {
        return new RulerMeasureData(true, a, false, Vec3d.ZERO, dimensionId);
    }

    public RulerMeasureData withPointB(Vec3d b) {
        return new RulerMeasureData(true, pointA, true, b, dimensionId);
    }

    public boolean hasCompleteMeasurement() {
        return hasPointA && hasPointB;
    }

    public ToolgunRulerMath.Measurement computeMeasurement() {
        return ToolgunRulerMath.measure(pointA, pointB);
    }

    public static final Codec<RulerMeasureData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("has_a", false).forGetter(RulerMeasureData::hasPointA),
            VEC3D_CODEC.optionalFieldOf("a", Vec3d.ZERO).forGetter(RulerMeasureData::pointA),
            Codec.BOOL.optionalFieldOf("has_b", false).forGetter(RulerMeasureData::hasPointB),
            VEC3D_CODEC.optionalFieldOf("b", Vec3d.ZERO).forGetter(RulerMeasureData::pointB),
            Codec.STRING.optionalFieldOf("dim", "").forGetter(RulerMeasureData::dimensionId)
    ).apply(instance, RulerMeasureData::new));

    public static final StreamCodec<FriendlyByteBuf, RulerMeasureData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RulerMeasureData decode(FriendlyByteBuf buf) {
            boolean ha = buf.readBoolean();
            Vec3d a = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            boolean hb = buf.readBoolean();
            Vec3d b = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            String dim = buf.readUtf(128);
            return new RulerMeasureData(ha, a, hb, b, dim);
        }

        @Override
        public void encode(FriendlyByteBuf buf, RulerMeasureData d) {
            buf.writeBoolean(d.hasPointA());
            buf.writeDouble(d.pointA().x());
            buf.writeDouble(d.pointA().y());
            buf.writeDouble(d.pointA().z());
            buf.writeBoolean(d.hasPointB());
            buf.writeDouble(d.pointB().x());
            buf.writeDouble(d.pointB().y());
            buf.writeDouble(d.pointB().z());
            buf.writeUtf(d.dimensionId(), 128);
        }
    };
}

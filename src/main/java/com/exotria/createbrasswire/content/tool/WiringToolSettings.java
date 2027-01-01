package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * Per-tool configuration stored on a {@link WiringToolItem} stack controlling the active
 * {@link ToolgunMode} as well as newly created wire style: visibility (invisible mode), custom
 * color vs auto-by-type, cable thickness, catenary sag/tautness, and endpoint anchor snapping.
 */
public record WiringToolSettings(
        boolean invisible,
        boolean customColor,
        int colorRgb,
        float thickness,
        float sag,
        int anchorMode,
        ToolgunMode mode
) {
    public static final int ANCHOR_SMART = 0;       // Closest unoccupied edge/bezel on chips & screens
    public static final int ANCHOR_EXACT_CLICK = 1; // Always pin to exact clicked surface spot
    public static final int ANCHOR_CENTER = 2;      // Always snap to chip/block center

    public static final WiringToolSettings DEFAULT =
            new WiringToolSettings(
                    false,
                    false,
                    0xD97706,
                    1.5f,
                    com.exotria.createbrasswire.core.port.WireCurveMath.DEFAULT_SAG,
                    ANCHOR_SMART,
                    ToolgunMode.WIRE
            );

    public WiringToolSettings {
        colorRgb = colorRgb & 0xFFFFFF;
        thickness = Float.isFinite(thickness) ? Math.max(0.5f, Math.min(4.0f, thickness)) : 1.5f;
        sag = Float.isFinite(sag) ? Math.max(0.0f, Math.min(1.5f, sag)) : com.exotria.createbrasswire.core.port.WireCurveMath.DEFAULT_SAG;
        anchorMode = Math.max(0, Math.min(2, anchorMode));
        mode = mode == null ? ToolgunMode.WIRE : mode;
    }

    public WiringToolSettings withMode(ToolgunMode nextMode) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode, nextMode);
    }

    public String anchorModeLabel() {
        return switch (anchorMode) {
            case ANCHOR_EXACT_CLICK -> "Exact Click";
            case ANCHOR_CENTER -> "Center";
            default -> "Smart (Auto Edge)";
        };
    }

    public static String thicknessLabel(float t) {
        if (t <= 1.1f) return "Thin";
        if (t <= 2.1f) return "Standard";
        if (t <= 3.1f) return "Thick";
        return "Heavy Conduit";
    }

    public static String sagLabel(float s) {
        if (s <= 0.05f) return "Taut (Straight)";
        if (s <= 0.6f) return "Slight";
        return "Normal Catenary";
    }

    public static final Codec<WiringToolSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("invisible", false).forGetter(WiringToolSettings::invisible),
            Codec.BOOL.optionalFieldOf("custom_color", false).forGetter(WiringToolSettings::customColor),
            Codec.INT.optionalFieldOf("color_rgb", 0xD97706).forGetter(WiringToolSettings::colorRgb),
            Codec.FLOAT.optionalFieldOf("thickness", 1.5f).forGetter(WiringToolSettings::thickness),
            Codec.FLOAT.optionalFieldOf("sag", com.exotria.createbrasswire.core.port.WireCurveMath.DEFAULT_SAG).forGetter(WiringToolSettings::sag),
            Codec.INT.optionalFieldOf("anchor_mode", ANCHOR_SMART).forGetter(WiringToolSettings::anchorMode),
            Codec.STRING.optionalFieldOf("mode", ToolgunMode.WIRE.serializedName())
                    .xmap(ToolgunMode::byNameOrDefault, ToolgunMode::serializedName)
                    .forGetter(WiringToolSettings::mode)
    ).apply(instance, WiringToolSettings::new));

    public static final StreamCodec<FriendlyByteBuf, WiringToolSettings> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public WiringToolSettings decode(FriendlyByteBuf buf) {
            return new WiringToolSettings(
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readInt(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readVarInt(),
                    ToolgunMode.byNameOrDefault(buf.readUtf(32))
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, WiringToolSettings s) {
            buf.writeBoolean(s.invisible());
            buf.writeBoolean(s.customColor());
            buf.writeInt(s.colorRgb());
            buf.writeFloat(s.thickness());
            buf.writeFloat(s.sag());
            buf.writeVarInt(s.anchorMode());
            buf.writeUtf(s.mode().serializedName(), 32);
        }
    };
}

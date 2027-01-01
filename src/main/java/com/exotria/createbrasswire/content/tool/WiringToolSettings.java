package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipMagazineMath;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-tool configuration stored on a {@link WiringToolItem} stack controlling the active
 * {@link ToolgunMode}, newly created wire style (visibility, color, thickness, sag, anchor),
 * {@code Chip Placer} selection + pinned Favorites row, and {@link ToolgunUtilitySubMode}.
 */
public record WiringToolSettings(
        boolean invisible,
        boolean customColor,
        int colorRgb,
        float thickness,
        float sag,
        int anchorMode,
        ToolgunMode mode,
        String selectedChipId,
        List<String> favoriteChipIds,
        boolean wholeBlockScope,
        boolean pasteMode,
        ToolgunUtilitySubMode utilitySubMode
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
                    ToolgunMode.WIRE,
                    ChipCatalog.DEFAULT_ENTRY_ID,
                    ChipCatalog.DEFAULT_FAVORITES,
                    false,
                    false,
                    ToolgunUtilitySubMode.DUPLICATOR
            );

    public WiringToolSettings(
            boolean invisible,
            boolean customColor,
            int colorRgb,
            float thickness,
            float sag,
            int anchorMode,
            ToolgunMode mode
    ) {
        this(invisible, customColor, colorRgb, thickness, sag, anchorMode, mode,
                ChipCatalog.DEFAULT_ENTRY_ID, ChipCatalog.DEFAULT_FAVORITES, false, false,
                ToolgunUtilitySubMode.DUPLICATOR);
    }

    public WiringToolSettings(
            boolean invisible,
            boolean customColor,
            int colorRgb,
            float thickness,
            float sag,
            int anchorMode,
            ToolgunMode mode,
            String selectedChipId,
            List<String> favoriteChipIds
    ) {
        this(invisible, customColor, colorRgb, thickness, sag, anchorMode, mode,
                selectedChipId, favoriteChipIds, false, false, ToolgunUtilitySubMode.DUPLICATOR);
    }

    public WiringToolSettings(
            boolean invisible,
            boolean customColor,
            int colorRgb,
            float thickness,
            float sag,
            int anchorMode,
            ToolgunMode mode,
            String selectedChipId,
            List<String> favoriteChipIds,
            boolean wholeBlockScope,
            boolean pasteMode
    ) {
        this(invisible, customColor, colorRgb, thickness, sag, anchorMode, mode,
                selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, ToolgunUtilitySubMode.DUPLICATOR);
    }

    public WiringToolSettings {
        colorRgb = colorRgb & 0xFFFFFF;
        thickness = Float.isFinite(thickness) ? Math.max(0.5f, Math.min(4.0f, thickness)) : 1.5f;
        sag = Float.isFinite(sag) ? Math.max(0.0f, Math.min(1.5f, sag)) : com.exotria.createbrasswire.core.port.WireCurveMath.DEFAULT_SAG;
        anchorMode = Math.max(0, Math.min(2, anchorMode));
        mode = mode == null ? ToolgunMode.WIRE : mode;
        selectedChipId = ChipCatalog.contains(selectedChipId) ? selectedChipId : ChipCatalog.DEFAULT_ENTRY_ID;
        favoriteChipIds = ChipMagazineMath.sanitizeFavorites(favoriteChipIds);
        utilitySubMode = utilitySubMode == null ? ToolgunUtilitySubMode.DUPLICATOR : utilitySubMode;
    }

    public WiringToolSettings withMode(ToolgunMode nextMode) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                nextMode, selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode);
    }

    public WiringToolSettings withSelectedChip(String chipId) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, chipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode);
    }

    public WiringToolSettings withFavorites(List<String> favorites) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favorites, wholeBlockScope, pasteMode, utilitySubMode);
    }

    public WiringToolSettings withWholeBlockScope(boolean nextWholeBlock) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, nextWholeBlock, pasteMode, utilitySubMode);
    }

    public WiringToolSettings withPasteMode(boolean nextPasteMode) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, wholeBlockScope, nextPasteMode, utilitySubMode);
    }

    public WiringToolSettings withUtilitySubMode(ToolgunUtilitySubMode nextSubMode) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, nextSubMode);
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
                    .forGetter(WiringToolSettings::mode),
            Codec.STRING.optionalFieldOf("selected_chip", ChipCatalog.DEFAULT_ENTRY_ID)
                    .forGetter(WiringToolSettings::selectedChipId),
            Codec.STRING.listOf().optionalFieldOf("favorite_chips", ChipCatalog.DEFAULT_FAVORITES)
                    .forGetter(WiringToolSettings::favoriteChipIds),
            Codec.BOOL.optionalFieldOf("whole_block_scope", false).forGetter(WiringToolSettings::wholeBlockScope),
            Codec.BOOL.optionalFieldOf("paste_mode", false).forGetter(WiringToolSettings::pasteMode),
            Codec.STRING.optionalFieldOf("utility_sub_mode", ToolgunUtilitySubMode.DUPLICATOR.serializedName())
                    .xmap(ToolgunUtilitySubMode::byNameOrDefault, ToolgunUtilitySubMode::serializedName)
                    .forGetter(WiringToolSettings::utilitySubMode)
    ).apply(instance, WiringToolSettings::new));

    public static final StreamCodec<FriendlyByteBuf, WiringToolSettings> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public WiringToolSettings decode(FriendlyByteBuf buf) {
            boolean inv = buf.readBoolean();
            boolean custom = buf.readBoolean();
            int rgb = buf.readInt();
            float thick = buf.readFloat();
            float sagVal = buf.readFloat();
            int anchor = buf.readVarInt();
            ToolgunMode m = ToolgunMode.byNameOrDefault(buf.readUtf(32));
            String selChip = buf.readUtf(64);
            int favCount = Math.max(0, Math.min(ChipMagazineMath.MAX_FAVORITES, buf.readVarInt()));
            List<String> favs = new ArrayList<>(favCount);
            for (int i = 0; i < favCount; i++) {
                favs.add(buf.readUtf(64));
            }
            boolean wholeBlock = buf.readBoolean();
            boolean paste = buf.readBoolean();
            ToolgunUtilitySubMode sub = ToolgunUtilitySubMode.byNameOrDefault(buf.readUtf(32));
            return new WiringToolSettings(inv, custom, rgb, thick, sagVal, anchor, m, selChip, favs, wholeBlock, paste, sub);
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
            buf.writeUtf(s.selectedChipId(), 64);
            List<String> favs = s.favoriteChipIds();
            int count = Math.min(ChipMagazineMath.MAX_FAVORITES, favs.size());
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                buf.writeUtf(favs.get(i), 64);
            }
            buf.writeBoolean(s.wholeBlockScope());
            buf.writeBoolean(s.pasteMode());
            buf.writeUtf(s.utilitySubMode().serializedName(), 32);
        }
    };
}

package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipMagazineMath;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.core.tool.ToolgunScreenView;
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
 * {@code Chip Placer} selection + pinned Favorites row, {@link ToolgunUtilitySubMode}, and
 * {@link ToolgunScreenView} / Diegetic Screen preferences.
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
        ToolgunUtilitySubMode utilitySubMode,
        ToolgunScreenView screenView,
        boolean magazineBarGraph,
        boolean xrayConcealedWires,
        int telemetryDisplayStyle,
        boolean hoverFlowAnimation,
        boolean stickySourceFanOut,
        boolean allowWireSplice
) {
    public static final int ANCHOR_SMART = 0;       // Closest unoccupied edge/bezel on chips & screens
    public static final int ANCHOR_EXACT_CLICK = 1; // Always pin to exact clicked surface spot
    public static final int ANCHOR_CENTER = 2;      // Always snap to chip/block center

    public static final int TELEMETRY_NUMERIC = 0;
    public static final int TELEMETRY_BARGRAPH = 1;
    public static final int TELEMETRY_LAMP = 2;
    public static final int TELEMETRY_STRING = 3;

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
                    ToolgunUtilitySubMode.DUPLICATOR,
                    ToolgunScreenView.DIAGNOSTICS,
                    true,
                    true,
                    TELEMETRY_NUMERIC,
                    true,
                    false,
                    false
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
                ToolgunUtilitySubMode.DUPLICATOR, ToolgunScreenView.DIAGNOSTICS, true, true, TELEMETRY_NUMERIC, true);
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
                selectedChipId, favoriteChipIds, false, false, ToolgunUtilitySubMode.DUPLICATOR,
                ToolgunScreenView.DIAGNOSTICS, true, true, TELEMETRY_NUMERIC, true);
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
                selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, ToolgunUtilitySubMode.DUPLICATOR,
                ToolgunScreenView.DIAGNOSTICS, true, true, TELEMETRY_NUMERIC, true);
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
            boolean pasteMode,
            ToolgunUtilitySubMode utilitySubMode
    ) {
        this(invisible, customColor, colorRgb, thickness, sag, anchorMode, mode,
                selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                ToolgunScreenView.DIAGNOSTICS, true, true, TELEMETRY_NUMERIC, true);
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
            boolean pasteMode,
            ToolgunUtilitySubMode utilitySubMode,
            ToolgunScreenView screenView,
            boolean magazineBarGraph,
            boolean xrayConcealedWires,
            int telemetryDisplayStyle
    ) {
        this(invisible, customColor, colorRgb, thickness, sag, anchorMode, mode,
                selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, true, false, false);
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
            boolean pasteMode,
            ToolgunUtilitySubMode utilitySubMode,
            ToolgunScreenView screenView,
            boolean magazineBarGraph,
            boolean xrayConcealedWires,
            int telemetryDisplayStyle,
            boolean hoverFlowAnimation
    ) {
        this(invisible, customColor, colorRgb, thickness, sag, anchorMode, mode,
                selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation, false, false);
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
        screenView = screenView == null ? ToolgunScreenView.DIAGNOSTICS : screenView;
        telemetryDisplayStyle = Math.floorMod(telemetryDisplayStyle, 4);
    }

    public WiringToolSettings withMode(ToolgunMode nextMode) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                nextMode, selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withSelectedChip(String chipId) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, chipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withFavorites(List<String> favorites) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favorites, wholeBlockScope, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withWholeBlockScope(boolean nextWholeBlock) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, nextWholeBlock, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withPasteMode(boolean nextPasteMode) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, wholeBlockScope, nextPasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withUtilitySubMode(ToolgunUtilitySubMode nextSubMode) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, nextSubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withScreenPrefs(
            ToolgunScreenView nextView,
            boolean nextMagBar,
            boolean nextXray,
            int nextTeleStyle
    ) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                nextView, nextMagBar, nextXray, nextTeleStyle, hoverFlowAnimation,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withHoverFlowAnimation(boolean nextHoverFlow) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, nextHoverFlow,
                stickySourceFanOut, allowWireSplice);
    }

    public WiringToolSettings withWiringQol(boolean nextStickyFanOut, boolean nextAllowSplice) {
        return new WiringToolSettings(invisible, customColor, colorRgb, thickness, sag, anchorMode,
                mode, selectedChipId, favoriteChipIds, wholeBlockScope, pasteMode, utilitySubMode,
                screenView, magazineBarGraph, xrayConcealedWires, telemetryDisplayStyle, hoverFlowAnimation,
                nextStickyFanOut, nextAllowSplice);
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

    public static String telemetryStyleLabel(int style) {
        return switch (Math.floorMod(style, 4)) {
            case TELEMETRY_BARGRAPH -> "Bars";
            case TELEMETRY_LAMP -> "Lamps";
            case TELEMETRY_STRING -> "Text";
            default -> "Numeric";
        };
    }

    private record StylePart(
            boolean invisible,
            boolean customColor,
            int colorRgb,
            float thickness,
            float sag,
            int anchorMode,
            boolean hoverFlowAnimation
    ) {}

    private record StatePart(
            ToolgunMode mode,
            String selectedChipId,
            List<String> favoriteChipIds,
            boolean wholeBlockScope,
            boolean pasteMode,
            ToolgunUtilitySubMode utilitySubMode,
            ToolgunScreenView screenView,
            boolean magazineBarGraph,
            boolean xrayConcealedWires,
            int telemetryDisplayStyle,
            boolean stickySourceFanOut,
            boolean allowWireSplice
    ) {}

    private static final com.mojang.serialization.MapCodec<StylePart> STYLE_MAP_CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.BOOL.optionalFieldOf("invisible", false).forGetter(StylePart::invisible),
                    Codec.BOOL.optionalFieldOf("custom_color", false).forGetter(StylePart::customColor),
                    Codec.INT.optionalFieldOf("color_rgb", 0xD97706).forGetter(StylePart::colorRgb),
                    Codec.FLOAT.optionalFieldOf("thickness", 1.5f).forGetter(StylePart::thickness),
                    Codec.FLOAT.optionalFieldOf("sag", com.exotria.createbrasswire.core.port.WireCurveMath.DEFAULT_SAG).forGetter(StylePart::sag),
                    Codec.INT.optionalFieldOf("anchor_mode", ANCHOR_SMART).forGetter(StylePart::anchorMode),
                    Codec.BOOL.optionalFieldOf("hover_flow_animation", true).forGetter(StylePart::hoverFlowAnimation)
            ).apply(instance, StylePart::new));

    private static final com.mojang.serialization.MapCodec<StatePart> STATE_MAP_CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.STRING.optionalFieldOf("mode", ToolgunMode.WIRE.serializedName())
                            .xmap(ToolgunMode::byNameOrDefault, ToolgunMode::serializedName)
                            .forGetter(StatePart::mode),
                    Codec.STRING.optionalFieldOf("selected_chip", ChipCatalog.DEFAULT_ENTRY_ID)
                            .forGetter(StatePart::selectedChipId),
                    Codec.STRING.listOf().optionalFieldOf("favorite_chips", ChipCatalog.DEFAULT_FAVORITES)
                            .forGetter(StatePart::favoriteChipIds),
                    Codec.BOOL.optionalFieldOf("whole_block_scope", false).forGetter(StatePart::wholeBlockScope),
                    Codec.BOOL.optionalFieldOf("paste_mode", false).forGetter(StatePart::pasteMode),
                    Codec.STRING.optionalFieldOf("utility_sub_mode", ToolgunUtilitySubMode.DUPLICATOR.serializedName())
                            .xmap(ToolgunUtilitySubMode::byNameOrDefault, ToolgunUtilitySubMode::serializedName)
                            .forGetter(StatePart::utilitySubMode),
                    Codec.STRING.optionalFieldOf("screen_view", ToolgunScreenView.DIAGNOSTICS.serializedName())
                            .xmap(ToolgunScreenView::byNameOrDefault, ToolgunScreenView::serializedName)
                            .forGetter(StatePart::screenView),
                    Codec.BOOL.optionalFieldOf("magazine_bar_graph", true).forGetter(StatePart::magazineBarGraph),
                    Codec.BOOL.optionalFieldOf("xray_concealed_wires", true).forGetter(StatePart::xrayConcealedWires),
                    Codec.INT.optionalFieldOf("telemetry_display_style", TELEMETRY_NUMERIC).forGetter(StatePart::telemetryDisplayStyle),
                    Codec.BOOL.optionalFieldOf("sticky_source_fan_out", false).forGetter(StatePart::stickySourceFanOut),
                    Codec.BOOL.optionalFieldOf("allow_wire_splice", false).forGetter(StatePart::allowWireSplice)
            ).apply(instance, StatePart::new));

    // Mojang DFU RecordCodecBuilder caps group() at 16 fields (Products.P16), so compose two flat
    // MapCodecs to keep all 19 keys at the exact same root NBT/JSON level for existing saves.
    public static final Codec<WiringToolSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            STYLE_MAP_CODEC.forGetter(s -> new StylePart(
                    s.invisible, s.customColor, s.colorRgb, s.thickness, s.sag, s.anchorMode, s.hoverFlowAnimation)),
            STATE_MAP_CODEC.forGetter(s -> new StatePart(
                    s.mode, s.selectedChipId, s.favoriteChipIds, s.wholeBlockScope, s.pasteMode,
                    s.utilitySubMode, s.screenView, s.magazineBarGraph, s.xrayConcealedWires,
                    s.telemetryDisplayStyle, s.stickySourceFanOut, s.allowWireSplice))
    ).apply(instance, (style, state) -> new WiringToolSettings(
            style.invisible, style.customColor, style.colorRgb, style.thickness, style.sag, style.anchorMode,
            state.mode, state.selectedChipId, state.favoriteChipIds, state.wholeBlockScope, state.pasteMode,
            state.utilitySubMode, state.screenView, state.magazineBarGraph, state.xrayConcealedWires,
            state.telemetryDisplayStyle, style.hoverFlowAnimation, state.stickySourceFanOut, state.allowWireSplice
    )));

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
            ToolgunScreenView view = ToolgunScreenView.byNameOrDefault(buf.readUtf(32));
            boolean magBar = buf.readBoolean();
            boolean xray = buf.readBoolean();
            int teleStyle = buf.readVarInt();
            boolean hoverFlow = buf.readBoolean();
            boolean stickyFanOut = buf.readBoolean();
            boolean allowSplice = buf.readBoolean();
            return new WiringToolSettings(inv, custom, rgb, thick, sagVal, anchor, m, selChip, favs,
                    wholeBlock, paste, sub, view, magBar, xray, teleStyle, hoverFlow, stickyFanOut, allowSplice);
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
            buf.writeUtf(s.screenView().serializedName(), 32);
            buf.writeBoolean(s.magazineBarGraph());
            buf.writeBoolean(s.xrayConcealedWires());
            buf.writeVarInt(s.telemetryDisplayStyle());
            buf.writeBoolean(s.hoverFlowAnimation());
            buf.writeBoolean(s.stickySourceFanOut());
            buf.writeBoolean(s.allowWireSplice());
        }
    };
}

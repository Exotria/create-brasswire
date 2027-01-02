package com.exotria.createbrasswire.content.base;

import com.exotria.createbrasswire.client.ClientTooltipHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared hover-tooltip and JEI/EMI info-page documentation builder for all Create: Brasswire items.
 *
 * <p>Every registered item gets:
 * <ul>
 *     <li>Always-visible 1-line summary in inventory, Creative tab, JEI, and EMI.</li>
 *     <li>Shift-expanded Usage, Ports, and Tip lines wrapped cleanly to prevent wide tooltip overflow.</li>
 *     <li>Structured multi-section JEI/EMI Ingredient Info pages via {@link #buildJeiInfoComponents(String)}.</li>
 * </ul>
 */
public final class BrasswireItemDocs {

    public static final List<String> DOCUMENTED_ITEM_IDS = List.of(
            "wiring_tool",
            "precision_lens",
            "blank_brass_chip",
            "blank_electron_chip",
            "blank_precision_chip",
            "wire_gate",
            "constant_value",
            "wire_button",
            "wire_indicator",
            "chip_label_plate",
            "wire_rgb_lamp",
            "redstone_bridge",
            "wire_display_target",
            "wire_display_source",
            "wire_redstone_link",
            "wire_logistics_bridge",
            "sable_vehicle_sensor",
            "wire_screen",
            "wire_touchscreen",
            "fx_emitter",
            "black_box_logger",
            "brass_throttle_lever",
            "brass_panel_slider",
            "cockpit_button",
            "clawfoot_bathtub",
            "brass_containment_pod",
            "aviator_captain_chair",
            "bucket_seat",
            "wired_speed_regulator",
            "wired_stepper",
            "precision_servo",
            "wired_linear_controller",
            "harmonic_dynamo",
            "resonant_capacitor",
            "resonant_crystal_cluster",
            "resonant_mill",
            "raw_resonant_ore",
            "resonant_shard",
            "pristine_resonant_shard",
            "resonant_dust",
            "brass_punchcard",
            "high_density_punchcard",
            "brass_card_deck",
            "brass_punchcard_carousel",
            "resurfaced_vinyl_disc",
            "brass_phonograph",
            "network_stock_link"
    );

    private static final int TOOLTIP_WRAP_COLS = 44;

    private BrasswireItemDocs() {}

    /**
     * Appends the summary line and (when Shift is held) the detailed Usage, Ports, and Tip lines
     * to {@code tooltip} for the given Brasswire {@link Item}.
     */
    public static void appendItemTooltip(Item item, List<Component> tooltip) {
        String id = BuiltInRegistries.ITEM.getKey(item).getPath();
        appendItemTooltip(id, tooltip);
    }

    public static void appendItemTooltip(String itemId, List<Component> tooltip) {
        String base = "tooltip.create_brasswire." + itemId;
        addWrapped(tooltip, Component.translatable(base + ".summary").getString(), ChatFormatting.GRAY, "");

        boolean shiftHeld = FMLEnvironment.dist == Dist.CLIENT && ClientTooltipHelper.isShiftDown();
        if (!shiftHeld) {
            tooltip.add(Component.translatable("tooltip.create_brasswire.hold_shift_prefix")
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal("[Shift]").withStyle(ChatFormatting.GOLD))
                    .append(Component.translatable("tooltip.create_brasswire.hold_shift_suffix")
                            .withStyle(ChatFormatting.DARK_GRAY)));
            return;
        }

        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.create_brasswire.section.usage").withStyle(ChatFormatting.GOLD));
        addWrapped(tooltip, Component.translatable(base + ".usage").getString(), ChatFormatting.WHITE, " ");

        tooltip.add(Component.translatable("tooltip.create_brasswire.section.ports").withStyle(ChatFormatting.AQUA));
        addWrapped(tooltip, Component.translatable(base + ".ports").getString(), ChatFormatting.GRAY, " ");

        tooltip.add(Component.translatable("tooltip.create_brasswire.section.tip").withStyle(ChatFormatting.YELLOW));
        addWrapped(tooltip, Component.translatable(base + ".tip").getString(), ChatFormatting.GRAY, " ");
    }

    /**
     * Builds the ordered array of {@link Component} paragraphs for JEI/EMI Ingredient Info pages.
     */
    public static Component[] buildJeiInfoComponents(String itemId) {
        String base = "tooltip.create_brasswire." + itemId;
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(base + ".summary").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD));
        lines.add(Component.literal("\n"));
        lines.add(Component.translatable("jei.create_brasswire.header.usage").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        lines.add(Component.translatable(base + ".usage"));
        lines.add(Component.literal("\n"));
        lines.add(Component.translatable("jei.create_brasswire.header.ports").withStyle(ChatFormatting.DARK_BLUE, ChatFormatting.BOLD));
        lines.add(Component.translatable(base + ".ports"));
        lines.add(Component.literal("\n"));
        lines.add(Component.translatable("jei.create_brasswire.header.tip").withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD));
        lines.add(Component.translatable(base + ".tip"));
        lines.add(Component.literal("\n"));
        lines.add(Component.translatable("jei.create_brasswire.shared_quickstart").withStyle(ChatFormatting.DARK_GRAY));
        return lines.toArray(new Component[0]);
    }

    public static List<String> wrapLines(String text, int maxCols) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        int limit = Math.max(16, maxCols);
        String[] paragraphs = text.split("\n");
        for (String paragraph : paragraphs) {
            String[] words = paragraph.trim().split("\\s+");
            StringBuilder current = new StringBuilder();
            for (String word : words) {
                if (current.length() > 0 && current.length() + 1 + word.length() > limit) {
                    result.add(current.toString());
                    current.setLength(0);
                }
                if (current.length() > 0) {
                    current.append(' ');
                }
                current.append(word);
            }
            if (current.length() > 0) {
                result.add(current.toString());
            }
        }
        return result;
    }

    private static void addWrapped(List<Component> out, String text, ChatFormatting color, String indent) {
        for (String line : wrapLines(text, TOOLTIP_WRAP_COLS)) {
            out.add(Component.literal(indent + line).withStyle(color));
        }
    }
}

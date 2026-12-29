package com.exotria.createbrasswire.content.base;

import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * Immutable per-slot visual description passed to {@code ChipGridBakedModel} via NeoForge {@code ModelData}.
 *
 * @param occupied  whether a chip is present in this 3x3 cell
 * @param spriteKey texture key under {@code assets/create_brasswire/textures/block/chip/<spriteKey>.png}
 * @param tintRgb   24-bit RGB color applied via official {@code BlockColors} ({@code tintIndex = slot})
 * @param style     3D micro-geometry style (flat chip, raised/depressed push-button, or raised jewel lamp)
 * @param emissive  whether the exposed cap/lamp renders unshaded at full brightness
 */
public record SlotVisual(
        boolean occupied,
        String spriteKey,
        int tintRgb,
        ShapeStyle style,
        boolean emissive
) {

    public enum ShapeStyle {
        CHIP,
        BUTTON_UP,
        BUTTON_DOWN,
        INDICATOR_LAMP
    }

    public static final SlotVisual EMPTY = new SlotVisual(false, "", 0xFFFFFF, ShapeStyle.CHIP, false);

    public static final ModelProperty<SlotVisual[]> MODEL_DATA_PROPERTY = new ModelProperty<>();

    public static SlotVisual of(String spriteKey) {
        return new SlotVisual(true, spriteKey, 0xFFFFFF, ShapeStyle.CHIP, false);
    }

    public static SlotVisual tinted(String spriteKey, int tintRgb) {
        return new SlotVisual(true, spriteKey, tintRgb & 0xFFFFFF, ShapeStyle.CHIP, false);
    }

    public static SlotVisual button(boolean pressed, int colorRgb) {
        return new SlotVisual(
                true,
                pressed ? "btn_cap_down" : "btn_cap_up",
                colorRgb & 0xFFFFFF,
                pressed ? ShapeStyle.BUTTON_DOWN : ShapeStyle.BUTTON_UP,
                pressed
        );
    }

    public static SlotVisual indicator(boolean lit, int colorRgb) {
        return new SlotVisual(
                true,
                lit ? "ind_on" : "ind_off",
                lit ? (colorRgb & 0xFFFFFF) : 0xFFFFFF,
                ShapeStyle.INDICATOR_LAMP,
                lit
        );
    }
}

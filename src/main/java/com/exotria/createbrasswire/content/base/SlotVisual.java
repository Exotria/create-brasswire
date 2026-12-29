package com.exotria.createbrasswire.content.base;

import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * Immutable per-slot visual description passed to {@code ChipGridBakedModel} via NeoForge {@code ModelData}.
 *
 * @param occupied  whether a chip is present in this 3x3 cell
 * @param spriteKey texture key under {@code assets/create_brasswire/textures/block/chip/<spriteKey>.png}
 * @param tintRgb   24-bit RGB vertex tint applied to the exposed face (use {@code 0xFFFFFF} for untinted)
 */
public record SlotVisual(boolean occupied, String spriteKey, int tintRgb) {

    public static final SlotVisual EMPTY = new SlotVisual(false, "", 0xFFFFFF);

    public static final ModelProperty<SlotVisual[]> MODEL_DATA_PROPERTY = new ModelProperty<>();

    public static SlotVisual of(String spriteKey) {
        return new SlotVisual(true, spriteKey, 0xFFFFFF);
    }

    public static SlotVisual tinted(String spriteKey, int tintRgb) {
        return new SlotVisual(true, spriteKey, tintRgb & 0xFFFFFF);
    }
}

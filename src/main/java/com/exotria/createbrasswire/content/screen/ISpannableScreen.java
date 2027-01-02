package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Common server/client contract implemented by coplanar spannable panel block entities
 * ({@link WireTouchscreenBlockEntity} and {@link WireScreenBlockEntity}).
 */
public interface ISpannableScreen {

    boolean isTouchscreenPanel();

    boolean isAutoSpanEnabled();

    default int getMaxSpanWidth() {
        return com.exotria.createbrasswire.core.screen.ScreenSpanLayout.MAX_SPAN_WIDTH;
    }

    default int getMaxSpanHeight() {
        return com.exotria.createbrasswire.core.screen.ScreenSpanLayout.MAX_SPAN_HEIGHT;
    }

    boolean isWiredForSpanning();

    boolean isUserConfiguredForSpanning();

    BentoCanvasLayout.PlacementDepth getSpanDepth();

    BlockState getSpanBlockState();

    BlockPos getSpanBlockPos();

    boolean isSpanSlave();

    int getSpanWidth();

    int getSpanHeight();

    int getSpanTileCol();

    int getSpanTileRow();

    BlockPos getSpanMasterOffset();

    /**
     * Updates this tile's solved span state. Implementations should persist dirty state and sync
     * clients only when a value actually changed, returning {@code true} on change.
     */
    boolean applySpanState(
            boolean slave,
            int width,
            int height,
            int tileCol,
            int tileRow,
            BlockPos masterOffset
    );
}

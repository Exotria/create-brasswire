package com.exotria.createbrasswire.compat.create;

import com.exotria.createbrasswire.content.create.WireDisplaySourceBlockEntity;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.source.SingleLineDisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Create {@link SingleLineDisplaySource} adapter exposing a {@link WireDisplaySourceBlockEntity}'s
 * formatted Brasswire signal to Create Display Boards, Nixie Tubes, Signs, and Lecterns.
 */
public class BrasswireDisplaySource extends SingleLineDisplaySource {

    @Override
    protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
        if (context.getSourceBlockEntity() instanceof WireDisplaySourceBlockEntity sourceBe) {
            return Component.literal(sourceBe.getFormattedLine());
        }
        return EMPTY_LINE;
    }

    @Override
    protected boolean allowsLabeling(DisplayLinkContext context) {
        return true;
    }

    @Override
    public int getPassiveRefreshTicks() {
        return 20;
    }
}

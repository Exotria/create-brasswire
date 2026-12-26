package com.exotria.createbrasswire.compat.create;

import com.exotria.createbrasswire.content.create.WireDisplayTargetBlockEntity;
import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

/**
 * Create {@link DisplayTarget} adapter that routes incoming Display Link lines into
 * a {@link WireDisplayTargetBlockEntity}'s Brasswire output ports.
 */
public class BrasswireDisplayTarget extends DisplayTarget {

    public static final int MAX_ROWS = 4;
    public static final int MAX_COLUMNS = 128;

    @Override
    public void acceptText(int line, List<MutableComponent> text, DisplayLinkContext context) {
        if (!(context.getTargetBlockEntity() instanceof WireDisplayTargetBlockEntity targetBe)) {
            return;
        }
        if (text == null || text.isEmpty()) {
            targetBe.acceptDisplayLines(line, List.of());
            return;
        }
        List<String> plain = text.stream()
                .map(c -> c == null ? "" : c.getString())
                .toList();
        targetBe.acceptDisplayLines(line, plain);
    }

    @Override
    public DisplayTargetStats provideStats(DisplayLinkContext context) {
        return new DisplayTargetStats(MAX_ROWS, MAX_COLUMNS, this);
    }

    @Override
    public Component getLineOptionText(int line) {
        return Component.literal("Wire Line " + (line + 1));
    }
}

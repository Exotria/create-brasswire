package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.config.BrasswireConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shared base screen for all Create: Brasswire configuration GUIs.
 *
 * <p>Overrides {@link #renderBackground(GuiGraphics, int, int, float)} to draw a crisp
 * translucent dim without invoking Minecraft 1.21's Gaussian world-blur shader, and provides
 * the unified {@code [Simple | Adv]} progressive-disclosure toggle remembered per block/slot.
 */
public abstract class AbstractBrasswireScreen extends Screen {

    private static final int MAX_MEMORY_ENTRIES = 256;
    private static final Map<String, Boolean> ADVANCED_MODE_MEMORY = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > MAX_MEMORY_ENTRIES;
        }
    };

    protected AbstractBrasswireScreen(Component title) {
        super(title);
    }

    protected static String blockMemoryKey(String screenTag, BlockPos pos, int slot) {
        return screenTag + ":" + pos.asLong() + ":" + slot;
    }

    /** Shared per-block/slot {@code [Simple | Adv]} key used across config screens and the Split-Column Port Picker. */
    public static String nodeAdvMemoryKey(BlockPos pos, int slot) {
        return blockMemoryKey("node", pos, slot);
    }

    public static boolean isNodeAdvancedMode(BlockPos pos, int slot) {
        return isAdvancedMode(nodeAdvMemoryKey(pos, slot));
    }

    protected static boolean isAdvancedMode(String memoryKey) {
        Boolean remembered = ADVANCED_MODE_MEMORY.get(memoryKey);
        if (remembered != null) {
            return remembered;
        }
        return BrasswireConfig.CLIENT_SPEC.isLoaded() && BrasswireConfig.CLIENT.defaultAdvancedMode.get();
    }

    protected static void setAdvancedMode(String memoryKey, boolean advanced) {
        ADVANCED_MODE_MEMORY.put(memoryKey, advanced);
    }

    protected static boolean toggleAdvancedMode(String memoryKey) {
        boolean next = !isAdvancedMode(memoryKey);
        setAdvancedMode(memoryKey, next);
        return next;
    }

    /**
     * Adds the unified {@code [Simple | Adv]} progressive-disclosure toggle button.
     * Displays an amber indicator dot ({@code •}) when in Simple mode while non-default
     * Advanced settings are active, confirming toggling is completely non-destructive.
     */
    protected Button addSimpleAdvToggle(
            int x,
            int y,
            int width,
            int height,
            String memoryKey,
            boolean hasNonDefaultAdvanced,
            Runnable onToggle
    ) {
        boolean adv = isAdvancedMode(memoryKey);
        MutableComponent label;
        if (adv) {
            label = Component.translatable("ui.create_brasswire.mode.advanced")
                    .withStyle(ChatFormatting.GOLD);
        } else {
            label = Component.translatable("ui.create_brasswire.mode.simple");
            if (hasNonDefaultAdvanced) {
                label = label.append(Component.literal(" \u2022").withStyle(ChatFormatting.GOLD));
            }
        }
        Button btn = Button.builder(label, b -> {
            toggleAdvancedMode(memoryKey);
            if (onToggle != null) {
                onToggle.run();
            }
        }).bounds(x, y, width, height).build();

        if (!adv && hasNonDefaultAdvanced) {
            btn.setTooltip(Tooltip.create(Component.translatable("ui.create_brasswire.mode.adv_active_tooltip")));
        } else {
            btn.setTooltip(Tooltip.create(Component.translatable("ui.create_brasswire.mode.toggle_tooltip")));
        }
        return addRenderableWidget(btn);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0x88000000);
        renderPanelBackground(graphics, mouseX, mouseY, partialTick);
    }

    /**
     * Subclasses override this to draw their crisp dark brass panel before widgets render.
     */
    protected abstract void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

    protected void drawBrassPanel(GuiGraphics graphics, int left, int top, int panelW, int panelH) {
        graphics.fill(left, top, left + panelW, top + panelH, 0xF2161920);
        graphics.fill(left + 1, top + 1, left + panelW - 1, top + 17, 0xFF222732);
        graphics.renderOutline(left, top, panelW, panelH, 0xFFD97706);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

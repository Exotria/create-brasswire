package com.exotria.createbrasswire.client;

import net.minecraft.client.gui.screens.Screen;

/**
 * Client-only tooltip helper isolating {@link Screen} references from dedicated servers.
 */
public final class ClientTooltipHelper {
    private ClientTooltipHelper() {}

    public static boolean isShiftDown() {
        return Screen.hasShiftDown();
    }
}

package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.client.screen.ConstantValueScreen;
import com.exotria.createbrasswire.client.screen.GatePickerScreen;
import com.exotria.createbrasswire.client.screen.RedstoneBridgeScreen;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Client-only bridge for opening block configuration screens without leaking client classes to servers.
 */
public final class ClientScreenOpener {
    private ClientScreenOpener() {}

    public static void openGatePicker(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new GatePickerScreen(be));
        }
    }

    public static void openConstantValue(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof ConstantValueBlockEntity be) {
            mc.setScreen(new ConstantValueScreen(be));
        }
    }

    public static void openRedstoneBridge(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof RedstoneBridgeBlockEntity be) {
            mc.setScreen(new RedstoneBridgeScreen(be));
        }
    }
}

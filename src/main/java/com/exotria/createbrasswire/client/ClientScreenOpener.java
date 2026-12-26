package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.client.screen.ConstantValueScreen;
import com.exotria.createbrasswire.client.screen.DisplaySourceScreen;
import com.exotria.createbrasswire.client.screen.DisplayTargetScreen;
import com.exotria.createbrasswire.client.screen.GatePickerScreen;
import com.exotria.createbrasswire.client.screen.LogisticsBridgeScreen;
import com.exotria.createbrasswire.client.screen.RedstoneBridgeScreen;
import com.exotria.createbrasswire.client.screen.RedstoneLinkScreen;
import com.exotria.createbrasswire.content.create.WireDisplaySourceBlockEntity;
import com.exotria.createbrasswire.content.create.WireDisplayTargetBlockEntity;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlockEntity;
import com.exotria.createbrasswire.content.create.WireRedstoneLinkBlockEntity;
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

    public static void openGatePicker(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new GatePickerScreen(be, slot));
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

    public static void openDisplayTarget(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireDisplayTargetBlockEntity be) {
            mc.setScreen(new DisplayTargetScreen(be));
        }
    }

    public static void openDisplaySource(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireDisplaySourceBlockEntity be) {
            mc.setScreen(new DisplaySourceScreen(be));
        }
    }

    public static void openRedstoneLink(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireRedstoneLinkBlockEntity be) {
            mc.setScreen(new RedstoneLinkScreen(be));
        }
    }

    public static void openLogisticsBridge(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireLogisticsBridgeBlockEntity be) {
            mc.setScreen(new LogisticsBridgeScreen(be));
        }
    }
}

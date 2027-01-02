package com.exotria.createbrasswire.client;

import com.exotria.createbrasswire.client.screen.ConstantValueScreen;
import com.exotria.createbrasswire.client.screen.DisplaySourceScreen;
import com.exotria.createbrasswire.client.screen.DisplayTargetScreen;
import com.exotria.createbrasswire.client.screen.GatePickerScreen;
import com.exotria.createbrasswire.client.screen.LogisticsBridgeScreen;
import com.exotria.createbrasswire.client.screen.RedstoneBridgeScreen;
import com.exotria.createbrasswire.client.screen.RedstoneLinkScreen;
import com.exotria.createbrasswire.client.screen.VehicleSensorScreen;
import com.exotria.createbrasswire.content.create.WireDisplaySourceBlockEntity;
import com.exotria.createbrasswire.content.create.WireDisplayTargetBlockEntity;
import com.exotria.createbrasswire.content.create.WireLogisticsBridgeBlockEntity;
import com.exotria.createbrasswire.content.create.WireRedstoneLinkBlockEntity;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.content.sable.SableVehicleSensorBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Client-only bridge for opening slot-aware block configuration screens without leaking client classes to servers.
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
        openConstantValue(pos, 0);
    }

    public static void openConstantValue(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var be = mc.level.getBlockEntity(pos);
        if (be instanceof WireGateBlockEntity boardBe) {
            mc.setScreen(new ConstantValueScreen(boardBe, slot));
        } else if (be instanceof ConstantValueBlockEntity legacyBe) {
            mc.setScreen(new ConstantValueScreen(legacyBe));
        }
    }

    public static void openRedstoneBridge(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var be = mc.level.getBlockEntity(pos);
        if (be instanceof WireGateBlockEntity gateBe) {
            mc.setScreen(new RedstoneBridgeScreen(gateBe, slot));
        } else if (be instanceof RedstoneBridgeBlockEntity legacyBe) {
            mc.setScreen(new RedstoneBridgeScreen(legacyBe, slot));
        }
    }

    public static void openDisplayTarget(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireDisplayTargetBlockEntity be) {
            mc.setScreen(new DisplayTargetScreen(be, slot));
        }
    }

    public static void openDisplaySource(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireDisplaySourceBlockEntity be) {
            mc.setScreen(new DisplaySourceScreen(be, slot));
        }
    }

    public static void openRedstoneLink(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireRedstoneLinkBlockEntity be) {
            mc.setScreen(new RedstoneLinkScreen(be, slot));
        }
    }

    public static void openLogisticsBridge(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireLogisticsBridgeBlockEntity be) {
            mc.setScreen(new LogisticsBridgeScreen(be, slot));
        }
    }

    public static void openVehicleSensor(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var be = mc.level.getBlockEntity(pos);
        if (be instanceof WireGateBlockEntity gateBe) {
            mc.setScreen(new VehicleSensorScreen(gateBe, slot));
        } else if (be instanceof SableVehicleSensorBlockEntity legacyBe) {
            mc.setScreen(new VehicleSensorScreen(legacyBe, slot));
        }
    }

    public static void openPodController(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity gateBe) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.PodControllerScreen(gateBe, slot));
        }
    }

    public static void openWireScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.screen.WireScreenBlockEntity be) {
            com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity touchMaster = be.resolveTouchscreenMaster();
            if (touchMaster != null) {
                mc.setScreen(new com.exotria.createbrasswire.client.screen.WireTouchscreenConfigScreen(touchMaster));
            } else {
                mc.setScreen(new com.exotria.createbrasswire.client.screen.WireScreenConfigScreen(be.resolveScreenMaster()));
            }
        }
    }

    public static void openButtonConfig(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.ButtonConfigScreen(be, slot));
        }
    }

    public static void openLabelPlateConfig(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.LabelPlateScreen(be, slot));
        }
    }

    public static void openFxEmitter(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.fx.IFxEmitterHost fxHost
                && fxHost.getFxSlotView(slot) != null) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.FxEmitterScreen(fxHost, slot));
        }
    }

    public static void openToolConfig(com.exotria.createbrasswire.content.tool.WiringToolSettings current) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.WiringToolConfigScreen(current));
    }

    public static void openToolRadialWheel(com.exotria.createbrasswire.content.tool.WiringToolSettings current) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.ToolgunRadialScreen(current));
    }

    public static void openChipBrowser(com.exotria.createbrasswire.content.tool.WiringToolSettings current) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.ChipBrowserScreen(current));
    }

    public static void openToolActiveModeUi(com.exotria.createbrasswire.content.tool.WiringToolSettings current) {
        if (current != null && current.mode() == com.exotria.createbrasswire.core.tool.ToolgunMode.CHIP_PLACER) {
            openChipBrowser(current);
            return;
        }
        openToolConfig(current);
    }

    public static void openSplitPortPicker(BlockPos pos, int slot, double localX, double localY, double localZ) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.SplitPortPickerScreen(
                pos, slot, localX, localY, localZ));
    }

    public static void openTraceFlowchart(BlockPos pos, int slot) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.TraceFlowchartScreen(pos, slot));
    }

    public static void openQuickLabel(BlockPos pos, int slot, String currentLabel, String chipTitle) {
        Minecraft.getInstance().setScreen(
                new com.exotria.createbrasswire.client.screen.QuickLabelScreen(pos, slot, currentLabel, chipTitle));
    }

    public static void openBlackBoxLogger(com.exotria.createbrasswire.network.BlackBoxOpenPayload payload) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.BlackBoxLoggerScreen(payload));
    }

    public static void openMemoryBank(com.exotria.createbrasswire.network.MemoryBankOpenPayload payload) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.MemoryBankScreen(payload));
    }

    public static void openHandheldRadio(boolean offhand, net.minecraft.world.item.ItemStack stack) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.HandheldRadioScreen(offhand, stack));
    }

    public static void openAnalogControlConfig(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.analog.IAnalogControlHost host
                && host.isAnalogControlSlot(slot)) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.AnalogControlConfigScreen(host, slot));
        }
    }

    public static void openKeypad(BlockPos pos, int slot, boolean openConfigTab) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.KeypadScreen(be, slot, openConfigTab));
        }
    }

    public static void openCockpitButtonConfig(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.cockpit.CockpitButtonBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.ButtonConfigScreen(be));
        }
    }

    public static void openCardDeck(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.BrassCardDeckScreen(be));
        }
    }

    public static void openCardCarousel(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.BrassPunchcardCarouselScreen(be));
        }
    }

    public static void openNetworkStockLink(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.logistics.NetworkStockLinkBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.NetworkStockLinkScreen(be));
        }
    }

    public static void openManifestChip(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.ManifestChipScreen(be, slot));
        }
    }

    public static void openBlockReader(com.exotria.createbrasswire.network.BlockReaderOpenPayload payload) {
        Minecraft.getInstance().setScreen(new com.exotria.createbrasswire.client.screen.BlockReaderScreen(payload));
    }

    public static void openTouchscreenConfig(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.WireTouchscreenConfigScreen(be.resolveSpanMaster()));
        }
    }

    public static void openTouchscreenFocus(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(pos) instanceof com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.WireTouchscreenFocusScreen(be.resolveSpanMaster()));
        }
    }

    public static void openCamSequencer(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.CamSequencerScreen(be, slot));
        }
    }

    public static void openCurveLut(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.CurveLutScreen(be, slot));
        }
    }

    public static void openSplineTrack(BlockPos pos, int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof WireGateBlockEntity be) {
            mc.setScreen(new com.exotria.createbrasswire.client.screen.SplineTrackScreen(be, slot));
        }
    }
}

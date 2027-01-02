package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(CreateBrasswire.MOD_ID).versioned("30");
        registrar.playToClient(AnchorOverrideSyncPayload.TYPE, AnchorOverrideSyncPayload.STREAM_CODEC, AnchorOverrideSyncPayload::handle);
        registrar.playToServer(ModuleConfigPayload.TYPE, ModuleConfigPayload.STREAM_CODEC, ModuleConfigPayload::handle);
        registrar.playToServer(TouchscreenInteractPayload.TYPE, TouchscreenInteractPayload.STREAM_CODEC, TouchscreenInteractPayload::handle);
        registrar.playToClient(TouchscreenStatePayload.TYPE, TouchscreenStatePayload.STREAM_CODEC, TouchscreenStatePayload::handle);
        registrar.playToServer(AnalogDragValuePayload.TYPE, AnalogDragValuePayload.STREAM_CODEC, AnalogDragValuePayload::handle);
        registrar.playToServer(AnalogControlConfigPayload.TYPE, AnalogControlConfigPayload.STREAM_CODEC, AnalogControlConfigPayload::handle);
        registrar.playToServer(ToolPortSelectPayload.TYPE, ToolPortSelectPayload.STREAM_CODEC, ToolPortSelectPayload::handle);
        registrar.playToServer(ToolSettingsPayload.TYPE, ToolSettingsPayload.STREAM_CODEC, ToolSettingsPayload::handle);
        registrar.playToServer(ToolgunMagazinePayload.TYPE, ToolgunMagazinePayload.STREAM_CODEC, ToolgunMagazinePayload::handle);
        registrar.playToServer(ToolgunReclaimPayload.TYPE, ToolgunReclaimPayload.STREAM_CODEC, ToolgunReclaimPayload::handle);
        registrar.playToServer(ToolgunUtilityPayload.TYPE, ToolgunUtilityPayload.STREAM_CODEC, ToolgunUtilityPayload::handle);
        registrar.playToServer(ToolgunSpecialActionPayload.TYPE, ToolgunSpecialActionPayload.STREAM_CODEC, ToolgunSpecialActionPayload::handle);
        registrar.playToClient(MassInspectorOverlayPayload.TYPE, MassInspectorOverlayPayload.STREAM_CODEC, MassInspectorOverlayPayload::handle);
        registrar.playToClient(OpenLabelEditorPayload.TYPE, OpenLabelEditorPayload.STREAM_CODEC, OpenLabelEditorPayload::handle);
        registrar.playToClient(BlackBoxOpenPayload.TYPE, BlackBoxOpenPayload.STREAM_CODEC, BlackBoxOpenPayload::handle);
        registrar.playToClient(MemoryBankOpenPayload.TYPE, MemoryBankOpenPayload.STREAM_CODEC, MemoryBankOpenPayload::handle);
        registrar.playToClient(BlockReaderOpenPayload.TYPE, BlockReaderOpenPayload.STREAM_CODEC, BlockReaderOpenPayload::handle);
        registrar.playToClient(PodControlStatePayload.TYPE, PodControlStatePayload.STREAM_CODEC, PodControlStatePayload::handle);
        registrar.playToClient(WireHudSyncPayload.TYPE, WireHudSyncPayload.STREAM_CODEC, WireHudSyncPayload::handle);
        registrar.playToClient(PeriscopeStatePayload.TYPE, PeriscopeStatePayload.STREAM_CODEC, PeriscopeStatePayload::handle);
        registrar.playToServer(PeriscopeExitPayload.TYPE, PeriscopeExitPayload.STREAM_CODEC, PeriscopeExitPayload::handle);
        registrar.playToServer(PodPilotInputPayload.TYPE, PodPilotInputPayload.STREAM_CODEC, PodPilotInputPayload::handle);
        registrar.playToServer(HandheldRadioUpdatePayload.TYPE, HandheldRadioUpdatePayload.STREAM_CODEC, HandheldRadioUpdatePayload::handle);
        registrar.playToServer(DyeWirePayload.TYPE, DyeWirePayload.STREAM_CODEC, DyeWirePayload::handle);
        registrar.playToServer(GateConfigPayload.TYPE, GateConfigPayload.STREAM_CODEC, GateConfigPayload::handle);
        registrar.playToServer(PidAutoTunePayload.TYPE, PidAutoTunePayload.STREAM_CODEC, PidAutoTunePayload::handle);
        registrar.playToServer(FxEmitterConfigPayload.TYPE, FxEmitterConfigPayload.STREAM_CODEC, FxEmitterConfigPayload::handle);
        registrar.playToServer(ConstantConfigPayload.TYPE, ConstantConfigPayload.STREAM_CODEC, ConstantConfigPayload::handle);
        registrar.playToServer(ButtonConfigPayload.TYPE, ButtonConfigPayload.STREAM_CODEC, ButtonConfigPayload::handle);
        registrar.playToServer(LabelPlateConfigPayload.TYPE, LabelPlateConfigPayload.STREAM_CODEC, LabelPlateConfigPayload::handle);
        registrar.playToServer(RedstoneBridgeConfigPayload.TYPE, RedstoneBridgeConfigPayload.STREAM_CODEC, RedstoneBridgeConfigPayload::handle);
        registrar.playToServer(DisplayTargetConfigPayload.TYPE, DisplayTargetConfigPayload.STREAM_CODEC, DisplayTargetConfigPayload::handle);
        registrar.playToServer(DisplaySourceConfigPayload.TYPE, DisplaySourceConfigPayload.STREAM_CODEC, DisplaySourceConfigPayload::handle);
        registrar.playToServer(RedstoneLinkConfigPayload.TYPE, RedstoneLinkConfigPayload.STREAM_CODEC, RedstoneLinkConfigPayload::handle);
        registrar.playToServer(LogisticsBridgeConfigPayload.TYPE, LogisticsBridgeConfigPayload.STREAM_CODEC, LogisticsBridgeConfigPayload::handle);
        registrar.playToServer(VehicleSensorConfigPayload.TYPE, VehicleSensorConfigPayload.STREAM_CODEC, VehicleSensorConfigPayload::handle);
        registrar.playToServer(WireScreenConfigPayload.TYPE, WireScreenConfigPayload.STREAM_CODEC, WireScreenConfigPayload::handle);
        registrar.playToServer(InspectSubscribePayload.TYPE, InspectSubscribePayload.STREAM_CODEC, InspectSubscribePayload::handle);
        registrar.playToClient(InspectValuesPayload.TYPE, InspectValuesPayload.STREAM_CODEC, InspectValuesPayload::handle);
        registrar.playToServer(TraceSubscribePayload.TYPE, TraceSubscribePayload.STREAM_CODEC, TraceSubscribePayload::handle);
        registrar.playToClient(TraceTopologyPayload.TYPE, TraceTopologyPayload.STREAM_CODEC, TraceTopologyPayload::handle);
        registrar.playToClient(TraceDeltaPayload.TYPE, TraceDeltaPayload.STREAM_CODEC, TraceDeltaPayload::handle);
    }
}

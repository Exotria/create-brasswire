package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(CreateBrasswire.MOD_ID).versioned("1");
        registrar.playToServer(ToolPortSelectPayload.TYPE, ToolPortSelectPayload.STREAM_CODEC, ToolPortSelectPayload::handle);
        registrar.playToServer(GateConfigPayload.TYPE, GateConfigPayload.STREAM_CODEC, GateConfigPayload::handle);
        registrar.playToServer(ConstantConfigPayload.TYPE, ConstantConfigPayload.STREAM_CODEC, ConstantConfigPayload::handle);
        registrar.playToServer(RedstoneBridgeConfigPayload.TYPE, RedstoneBridgeConfigPayload.STREAM_CODEC, RedstoneBridgeConfigPayload::handle);
        registrar.playToServer(InspectSubscribePayload.TYPE, InspectSubscribePayload.STREAM_CODEC, InspectSubscribePayload::handle);
        registrar.playToClient(InspectValuesPayload.TYPE, InspectValuesPayload.STREAM_CODEC, InspectValuesPayload::handle);
    }
}

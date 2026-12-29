package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.registry.ModDataComponents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet saving {@link WiringToolSettings} onto the player's held Wiring Tool.
 */
public record ToolSettingsPayload(WiringToolSettings settings) implements CustomPacketPayload {

    public static final Type<ToolSettingsPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "tool_settings")
    );

    public static final StreamCodec<FriendlyByteBuf, ToolSettingsPayload> STREAM_CODEC =
            WiringToolSettings.STREAM_CODEC.map(ToolSettingsPayload::new, ToolSettingsPayload::settings);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ToolSettingsPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ItemStack main = player.getMainHandItem();
            if (main.getItem() instanceof WiringToolItem) {
                main.set(ModDataComponents.TOOL_SETTINGS.get(), payload.settings());
                player.inventoryMenu.broadcastChanges();
                return;
            }
            ItemStack off = player.getOffhandItem();
            if (off.getItem() instanceof WiringToolItem) {
                off.set(ModDataComponents.TOOL_SETTINGS.get(), payload.settings());
                player.inventoryMenu.broadcastChanges();
            }
        });
    }
}

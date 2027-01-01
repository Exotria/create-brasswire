package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.tool.ToolgunMagazine;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.tool.ChipTier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server packet performing server-authoritative operations on the held Brass Toolgun's
 * internal Blank Chip magazine (load from inventory, unload tier, take overflow, or wipe preserved chip).
 */
public record ToolgunMagazinePayload(Action action, int index) implements CustomPacketPayload {

    public enum Action {
        LOAD_ALL,
        UNLOAD_TIER,
        TAKE_OVERFLOW,
        WIPE_OVERFLOW
    }

    public static final Type<ToolgunMagazinePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "toolgun_magazine")
    );

    public static final StreamCodec<FriendlyByteBuf, ToolgunMagazinePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ToolgunMagazinePayload decode(FriendlyByteBuf buf) {
            Action[] vals = Action.values();
            int ord = Math.max(0, Math.min(vals.length - 1, buf.readVarInt()));
            return new ToolgunMagazinePayload(vals[ord], buf.readVarInt());
        }

        @Override
        public void encode(FriendlyByteBuf buf, ToolgunMagazinePayload payload) {
            buf.writeVarInt(payload.action().ordinal());
            buf.writeVarInt(payload.index());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ToolgunMagazinePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ItemStack tool = WiringToolItem.findHeldTool(player);
            if (tool.isEmpty()) {
                return;
            }
            switch (payload.action()) {
                case LOAD_ALL -> {
                    int moved = ToolgunMagazine.loadAllFromInventory(player, tool);
                    if (moved > 0) {
                        player.serverLevel().playSound(null, player.blockPosition(),
                                SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.55f, 1.25f);
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.magazine_loaded", moved), true);
                    } else {
                        player.displayClientMessage(
                                Component.translatable("message.create_brasswire.magazine_none_to_load"), true);
                    }
                }
                case UNLOAD_TIER -> {
                    ChipTier[] tiers = ChipTier.values();
                    if (payload.index() < 0 || payload.index() >= tiers.length) {
                        return;
                    }
                    ChipTier tier = tiers[payload.index()];
                    int unloaded = ToolgunMagazine.unloadTierToInventory(player, tool, tier);
                    if (unloaded > 0) {
                        player.serverLevel().playSound(null, player.blockPosition(),
                                SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 0.95f);
                        player.displayClientMessage(Component.translatable(
                                "message.create_brasswire.magazine_unloaded",
                                unloaded,
                                Component.translatable(tier.itemTranslationKey())), true);
                    }
                }
                case TAKE_OVERFLOW -> {
                    if (ToolgunMagazine.takeOverflowToInventory(player, tool, payload.index())) {
                        player.serverLevel().playSound(null, player.blockPosition(),
                                SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 1.1f);
                    }
                }
                case WIPE_OVERFLOW -> {
                    ChipTier tier = ToolgunMagazine.wipeOverflowSlot(player, tool, payload.index());
                    if (tier != null) {
                        player.serverLevel().playSound(null, player.blockPosition(),
                                SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.45f, 1.35f);
                        player.displayClientMessage(Component.translatable(
                                "message.create_brasswire.magazine_wiped",
                                Component.translatable(tier.itemTranslationKey())), true);
                    }
                }
            }
            player.inventoryMenu.broadcastChanges();
        });
    }
}

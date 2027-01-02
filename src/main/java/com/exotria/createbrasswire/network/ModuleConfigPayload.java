package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Reusable, server-validated configuration packet for any polymorphic {@code ChipSlotModule}
 * hosted on a 3x3 {@link WireGateBlockEntity} panel.
 *
 * <p>Avoids registering dozens of boilerplate per-module {@code *ConfigPayload} classes in
 * {@link ModNetworking} while enforcing bounded NBT decoding, Sable-aware reach, chunk load,
 * interaction permission, and module-ID matching against stale packets.
 */
public record ModuleConfigPayload(
        BlockPos pos,
        int slot,
        String moduleId,
        CompoundTag config
) implements CustomPacketPayload {

    public static final Type<ModuleConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "module_config"));

    public ModuleConfigPayload {
        slot = ChipGridGeometry.clampSlot(slot);
        moduleId = moduleId == null ? "" : moduleId;
        config = config == null ? new CompoundTag() : config.copy();
    }

    public static final StreamCodec<FriendlyByteBuf, ModuleConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ModuleConfigPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            String moduleId = buf.readUtf(ModuleConfigPolicy.MAX_MODULE_ID_LEN);
            Tag raw = buf.readNbt(NbtAccounter.create(ModuleConfigPolicy.MAX_CONFIG_NBT_BYTES));
            CompoundTag cfg = (raw instanceof CompoundTag ct) ? ct : new CompoundTag();
            return new ModuleConfigPayload(pos, slot, moduleId, cfg);
        }

        @Override
        public void encode(FriendlyByteBuf buf, ModuleConfigPayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(ChipGridGeometry.clampSlot(payload.slot()));
            buf.writeUtf(payload.moduleId(), ModuleConfigPolicy.MAX_MODULE_ID_LEN);
            buf.writeNbt(payload.config());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ModuleConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) {
                return;
            }
            ServerLevel level = sp.serverLevel();
            ItemStack heldTool = WiringToolItem.findHeldTool(sp);
            double baseReach = !heldTool.isEmpty()
                    ? WiringToolItem.getEffectiveReach(heldTool)
                    : (BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0);
            double distSqr = SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos()));
            if (!ModuleConfigPolicy.isWithinConfigReach(distSqr, baseReach)) {
                return;
            }
            if (!level.isLoaded(payload.pos()) || !level.mayInteract(sp, payload.pos())) {
                return;
            }
            if (level.getBlockEntity(payload.pos()) instanceof WireGateBlockEntity gateBe) {
                gateBe.applyClientModuleConfig(payload.slot(), payload.moduleId(), payload.config(), sp);
            } else if (level.getBlockEntity(payload.pos()) instanceof com.exotria.createbrasswire.content.cockpit.CockpitButtonBlockEntity btnBe
                    && "button".equals(payload.moduleId())) {
                btnBe.applyClientConfig(payload.config(), sp);
            } else if (level.getBlockEntity(payload.pos()) instanceof com.exotria.createbrasswire.content.punchcard.BrassCardDeckBlockEntity deckBe
                    && "card_deck".equals(payload.moduleId())) {
                deckBe.applyClientConfig(payload.config(), sp);
            } else if (level.getBlockEntity(payload.pos()) instanceof com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity carouselBe
                    && "card_carousel".equals(payload.moduleId())) {
                carouselBe.applyClientConfig(payload.config(), sp);
            } else if (level.getBlockEntity(payload.pos()) instanceof com.exotria.createbrasswire.content.logistics.NetworkStockLinkBlockEntity stockBe
                    && "network_stock_link".equals(payload.moduleId())) {
                stockBe.applyClientConfig(payload.config(), sp);
            } else if (level.getBlockEntity(payload.pos()) instanceof com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity touchBe
                    && "touchscreen".equals(payload.moduleId())) {
                touchBe.applyClientConfig(payload.config(), sp);
            } else if (level.getBlockEntity(payload.pos()) instanceof com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity touchLedgerBe
                    && "touchscreen_ledger".equals(payload.moduleId())) {
                touchLedgerBe.applyClientLedgerEdit(payload.config(), sp);
            }
        });
    }
}

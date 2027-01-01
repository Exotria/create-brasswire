package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.analog.IAnalogControlHost;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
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
 * C2S payload streaming direct-drag analog value updates (<=20 Hz plus final release packet)
 * to any {@link IAnalogControlHost} block entity.
 */
public record AnalogDragValuePayload(
        BlockPos pos,
        int slot,
        double value,
        boolean release
) implements CustomPacketPayload {

    public static final Type<AnalogDragValuePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "analog_drag_value"));

    public AnalogDragValuePayload {
        slot = ChipGridGeometry.clampSlot(slot);
        value = WireValue.sanitize(value);
    }

    public static final StreamCodec<FriendlyByteBuf, AnalogDragValuePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public AnalogDragValuePayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            double value = WireValue.sanitize(buf.readDouble());
            boolean release = buf.readBoolean();
            return new AnalogDragValuePayload(pos, slot, value, release);
        }

        @Override
        public void encode(FriendlyByteBuf buf, AnalogDragValuePayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(ChipGridGeometry.clampSlot(payload.slot()));
            buf.writeDouble(WireValue.sanitize(payload.value()));
            buf.writeBoolean(payload.release());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(AnalogDragValuePayload payload, IPayloadContext context) {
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
            if (level.getBlockEntity(payload.pos()) instanceof IAnalogControlHost host
                    && host.canDirectDrag(payload.slot(), sp)) {
                host.setAnalogControlValue(payload.slot(), payload.value(), payload.release(), sp);
            }
        });
    }
}

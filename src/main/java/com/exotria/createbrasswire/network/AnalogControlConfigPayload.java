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
 * C2S payload applying user-configurable {@code Min / Max / Step / Default / Center Detent / Label}
 * settings to any {@link IAnalogControlHost} while preserving hardware-intrinsic style and axis.
 */
public record AnalogControlConfigPayload(
        BlockPos pos,
        int slot,
        double min,
        double max,
        double step,
        double defaultValue,
        boolean centerDetent,
        String label
) implements CustomPacketPayload {

    public static final Type<AnalogControlConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "analog_control_config"));

    public AnalogControlConfigPayload {
        slot = ChipGridGeometry.clampSlot(slot);
        min = WireValue.sanitize(min);
        max = WireValue.sanitize(max);
        step = Math.max(0.0, WireValue.sanitize(step));
        defaultValue = WireValue.sanitize(defaultValue);
        label = ModuleConfigPolicy.sanitizeLabel(label);
    }

    public static final StreamCodec<FriendlyByteBuf, AnalogControlConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public AnalogControlConfigPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            double min = WireValue.sanitize(buf.readDouble());
            double max = WireValue.sanitize(buf.readDouble());
            double step = Math.max(0.0, WireValue.sanitize(buf.readDouble()));
            double defaultValue = WireValue.sanitize(buf.readDouble());
            boolean centerDetent = buf.readBoolean();
            String label = buf.readUtf(ModuleConfigPolicy.MAX_LABEL_LEN);
            return new AnalogControlConfigPayload(pos, slot, min, max, step, defaultValue, centerDetent, label);
        }

        @Override
        public void encode(FriendlyByteBuf buf, AnalogControlConfigPayload payload) {
            buf.writeBlockPos(payload.pos());
            buf.writeVarInt(ChipGridGeometry.clampSlot(payload.slot()));
            buf.writeDouble(WireValue.sanitize(payload.min()));
            buf.writeDouble(WireValue.sanitize(payload.max()));
            buf.writeDouble(Math.max(0.0, WireValue.sanitize(payload.step())));
            buf.writeDouble(WireValue.sanitize(payload.defaultValue()));
            buf.writeBoolean(payload.centerDetent());
            buf.writeUtf(ModuleConfigPolicy.sanitizeLabel(payload.label()), ModuleConfigPolicy.MAX_LABEL_LEN);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(AnalogControlConfigPayload payload, IPayloadContext context) {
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
                    && host.isAnalogControlSlot(payload.slot())) {
                host.applyAnalogControlConfig(
                        payload.slot(),
                        payload.min(),
                        payload.max(),
                        payload.step(),
                        payload.defaultValue(),
                        payload.centerDetent(),
                        payload.label(),
                        sp
                );
            }
        });
    }
}

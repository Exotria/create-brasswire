package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.fx.FxEmitterBlockEntity;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server configuration packet for a 3x3 {@link FxEmitterBlockEntity} slot.
 * Server validates reach and Creative/OP gating for non-curated particle registry entries.
 */
public record FxEmitterConfigPayload(
        BlockPos pos,
        int slot,
        FxMode mode,
        String particleId,
        int colorRgb,
        double rateHz,
        double size,
        double spread,
        double width,
        double lifetimeSec,
        double intensity,
        String label
) implements CustomPacketPayload {

    public static final Type<FxEmitterConfigPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "fx_emitter_config"));

    public static final StreamCodec<FriendlyByteBuf, FxEmitterConfigPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public FxEmitterConfigPayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = ChipGridGeometry.clampSlot(buf.readVarInt());
            FxMode mode = FxMode.byName(buf.readUtf(24));
            String particleId = buf.readUtf(FxEmitterSpec.MAX_PARTICLE_ID_LEN);
            int colorRgb = buf.readInt() & 0xFFFFFF;
            double rateHz = buf.readDouble();
            double size = buf.readDouble();
            double spread = buf.readDouble();
            double width = buf.readDouble();
            double lifetimeSec = buf.readDouble();
            double intensity = buf.readDouble();
            String label = buf.readUtf(48);
            return new FxEmitterConfigPayload(pos, slot, mode, particleId, colorRgb, rateHz, size, spread, width, lifetimeSec, intensity, label);
        }

        @Override
        public void encode(FriendlyByteBuf buf, FxEmitterConfigPayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(ChipGridGeometry.clampSlot(p.slot()));
            buf.writeUtf(p.mode() == null ? FxMode.PARTICLES.serializedName() : p.mode().serializedName(), 24);
            buf.writeUtf(p.particleId() == null ? FxEmitterSpec.DEFAULT_PARTICLE_ID : p.particleId(), FxEmitterSpec.MAX_PARTICLE_ID_LEN);
            buf.writeInt(p.colorRgb() & 0xFFFFFF);
            buf.writeDouble(p.rateHz());
            buf.writeDouble(p.size());
            buf.writeDouble(p.spread());
            buf.writeDouble(p.width());
            buf.writeDouble(p.lifetimeSec());
            buf.writeDouble(p.intensity());
            buf.writeUtf(p.label() == null ? "" : p.label(), 48);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FxEmitterConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) {
                return;
            }
            ServerLevel level = sp.serverLevel();
            double maxReach = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.toolReach.get() : 10.0;
            if (SableHelper.distanceSquared(level, sp.getEyePosition(), Vec3.atCenterOf(payload.pos())) > maxReach * maxReach) {
                return;
            }
            if (level.isLoaded(payload.pos())) {
                boolean allowFull = sp.isCreative()
                        || sp.hasPermissions(2)
                        || (BrasswireConfig.SERVER_SPEC.isLoaded() && BrasswireConfig.SERVER.fxAllowAllParticlesInSurvival.get());
                var be = level.getBlockEntity(payload.pos());
                if (be instanceof FxEmitterBlockEntity fxBe) {
                    fxBe.configureSlot(
                            payload.slot(),
                            payload.mode(),
                            payload.particleId(),
                            allowFull,
                            payload.colorRgb(),
                            payload.rateHz(),
                            payload.size(),
                            payload.spread(),
                            payload.width(),
                            payload.lifetimeSec(),
                            payload.intensity(),
                            payload.label()
                    );
                } else if (be instanceof com.exotria.createbrasswire.content.gate.WireGateBlockEntity gateBe
                        && gateBe.isSlotOccupied(payload.slot())
                        && gateBe.getSlot(payload.slot()).getModule() instanceof com.exotria.createbrasswire.content.gate.module.FxEmitterSlotModule) {
                    net.minecraft.nbt.CompoundTag cfg = new net.minecraft.nbt.CompoundTag();
                    cfg.putString("Mode", payload.mode().serializedName());
                    cfg.putString("ParticleId", payload.particleId());
                    cfg.putInt("DefColor", payload.colorRgb());
                    cfg.putDouble("DefRate", payload.rateHz());
                    cfg.putDouble("DefSize", payload.size());
                    cfg.putDouble("DefSpread", payload.spread());
                    cfg.putDouble("DefWidth", payload.width());
                    cfg.putDouble("DefLife", payload.lifetimeSec());
                    cfg.putDouble("DefIntensity", payload.intensity());
                    cfg.putString("Label", payload.label());
                    gateBe.applyClientModuleConfig(payload.slot(), "fx_emitter", cfg, sp);
                }
            }
        });
    }
}

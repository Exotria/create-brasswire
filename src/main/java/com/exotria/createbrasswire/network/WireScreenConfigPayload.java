package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-to-server configuration update for {@link WireScreenBlockEntity} (schema v2).
 */
public record WireScreenConfigPayload(
        BlockPos pos,
        WireScreenLayout.ScreenConfig config
) implements CustomPacketPayload {

    public static final Type<WireScreenConfigPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "wire_screen_config")
    );

    public static final StreamCodec<FriendlyByteBuf, WireScreenConfigPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public WireScreenConfigPayload decode(FriendlyByteBuf buf) {
                    BlockPos pos = buf.readBlockPos();
                    WireScreenLayout.ScreenMode mode = WireScreenLayout.ScreenMode.byName(buf.readUtf(24));
                    WireScreenLayout.PhosphorTheme theme = WireScreenLayout.PhosphorTheme.byName(buf.readUtf(24));
                    String title = buf.readUtf(48);

                    int labelCount = Math.max(0, Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, buf.readVarInt()));
                    List<String> labels = new ArrayList<>(WireScreenLayout.MAX_INPUT_CHANNELS);
                    for (int i = 0; i < labelCount; i++) {
                        labels.add(buf.readUtf(24));
                    }

                    int decimals = buf.readVarInt();
                    double barMin = buf.readDouble();
                    double barMax = buf.readDouble();
                    boolean autoBind = buf.readBoolean();

                    int portFilterCount = Math.max(0, Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, buf.readVarInt()));
                    List<String> autoBindPorts = new ArrayList<>(portFilterCount);
                    for (int i = 0; i < portFilterCount; i++) {
                        autoBindPorts.add(buf.readUtf(48));
                    }

                    boolean autoSpan = buf.readBoolean();
                    int maxSpanW = buf.readVarInt();
                    int maxSpanH = buf.readVarInt();
                    WireScreenLayout.DisplayScaleMode scaleMode = WireScreenLayout.DisplayScaleMode.byName(buf.readUtf(24));
                    String fmt = buf.readUtf(32);
                    double quant = buf.readDouble();
                    int syncTicks = buf.readVarInt();
                    boolean thrOn = buf.readBoolean();
                    double thrWarn = buf.readDouble();
                    double thrCrit = buf.readDouble();
                    boolean thrInv = buf.readBoolean();
                    int scopeTb = buf.readVarInt();
                    boolean scopeAuto = buf.readBoolean();
                    var scopeTrigMode = com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.TriggerMode.byId(buf.readVarInt());
                    double scopeTrigLvl = buf.readDouble();
                    int scopeArmNonce = buf.readVarInt();

                    WireScreenLayout.ScreenConfig cfg = new WireScreenLayout.ScreenConfig(
                            mode, theme, title, labels, decimals, barMin, barMax,
                            autoBind, autoBindPorts, autoSpan, maxSpanW, maxSpanH,
                            scaleMode, fmt, quant, syncTicks, thrOn, thrWarn, thrCrit, thrInv,
                            scopeTb, scopeAuto, scopeTrigMode, scopeTrigLvl, scopeArmNonce
                    );
                    return new WireScreenConfigPayload(pos, cfg);
                }

                @Override
                public void encode(FriendlyByteBuf buf, WireScreenConfigPayload p) {
                    WireScreenLayout.ScreenConfig c = p.config() == null ? WireScreenLayout.ScreenConfig.DEFAULT : p.config();
                    buf.writeBlockPos(p.pos());
                    buf.writeUtf(c.mode().serializedName(), 24);
                    buf.writeUtf(c.theme().serializedName(), 24);
                    buf.writeUtf(c.title(), 48);

                    buf.writeVarInt(WireScreenLayout.MAX_INPUT_CHANNELS);
                    for (int i = 1; i <= WireScreenLayout.MAX_INPUT_CHANNELS; i++) {
                        buf.writeUtf(c.channelLabel(i), 24);
                    }

                    buf.writeVarInt(c.decimals());
                    buf.writeDouble(c.barMin());
                    buf.writeDouble(c.barMax());
                    buf.writeBoolean(c.autoBindMounted());

                    List<String> pf = c.autoBindPortIds();
                    int pfCount = Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, pf.size());
                    buf.writeVarInt(pfCount);
                    for (int i = 0; i < pfCount; i++) {
                        buf.writeUtf(pf.get(i), 48);
                    }

                    buf.writeBoolean(c.autoSpan());
                    buf.writeVarInt(c.maxSpanW());
                    buf.writeVarInt(c.maxSpanH());
                    buf.writeUtf(c.scaleMode().serializedName(), 24);
                    buf.writeUtf(c.formatPattern(), 32);
                    buf.writeDouble(c.quantizeStep());
                    buf.writeVarInt(c.syncIntervalTicks());
                    buf.writeBoolean(c.thresholdEnabled());
                    buf.writeDouble(c.warnThreshold());
                    buf.writeDouble(c.critThreshold());
                    buf.writeBoolean(c.thresholdInvert());
                    buf.writeVarInt(c.scopeTimebaseTicks());
                    buf.writeBoolean(c.scopeAutoRange());
                    buf.writeVarInt(c.scopeTriggerMode().id());
                    buf.writeDouble(c.scopeTriggerThreshold());
                    buf.writeVarInt(c.scopeArmNonce());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(WireScreenConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (player.blockPosition().distSqr(payload.pos()) > 64.0 * 64.0) {
                return;
            }
            if (player.level().isLoaded(payload.pos())
                    && player.level().getBlockEntity(payload.pos()) instanceof WireScreenBlockEntity be) {
                be.configure(payload.config());
            }
        });
    }
}

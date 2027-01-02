package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.foreign.AnchorOverrideRegistry;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.AnchorPoint;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.BlockAnchorOverride;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.RailAxis;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * S2C payload synchronizing server-loaded {@code data/brasswire/anchors/*.json} Smart Mode anchor
 * overrides to clients on login and {@code /reload}.
 */
public record AnchorOverrideSyncPayload(
        List<BlockAnchorOverride> specs
) implements CustomPacketPayload {

    public static final Type<AnchorOverrideSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "anchor_override_sync"));

    public AnchorOverrideSyncPayload {
        if (specs == null || specs.isEmpty()) {
            specs = List.of();
        } else {
            int limit = Math.min(specs.size(), AnchorOverrideSpec.MAX_SPECS);
            specs = List.copyOf(specs.subList(0, limit));
        }
    }

    public static final StreamCodec<FriendlyByteBuf, AnchorOverrideSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public AnchorOverrideSyncPayload decode(FriendlyByteBuf buf) {
            int specCount = Math.min(Math.max(0, buf.readVarInt()), AnchorOverrideSpec.MAX_SPECS);
            List<BlockAnchorOverride> specs = new ArrayList<>(specCount);
            for (int i = 0; i < specCount; i++) {
                String blockId = buf.readUtf(128);
                int priority = buf.readVarInt();
                String rotateWith = buf.readUtf(64);
                int propCount = Math.min(Math.max(0, buf.readVarInt()), AnchorOverrideSpec.MAX_PROPS_PER_SPEC);
                Map<String, String> props = new LinkedHashMap<>(propCount);
                for (int p = 0; p < propCount; p++) {
                    String k = buf.readUtf(64);
                    String v = buf.readUtf(64);
                    props.put(k, v);
                }
                int anchorCount = Math.min(Math.max(0, buf.readVarInt()), AnchorOverrideSpec.MAX_ANCHORS_PER_SPEC);
                List<AnchorPoint> anchors = new ArrayList<>(anchorCount);
                for (int a = 0; a < anchorCount; a++) {
                    double ox = buf.readDouble();
                    double oy = buf.readDouble();
                    double oz = buf.readDouble();
                    double nx = buf.readDouble();
                    double ny = buf.readDouble();
                    double nz = buf.readDouble();
                    RailAxis axis = RailAxis.byName(buf.readUtf(8));
                    double halfSpan = buf.readDouble();
                    anchors.add(new AnchorPoint(new Vec3d(ox, oy, oz), new Vec3d(nx, ny, nz), axis, halfSpan));
                }
                specs.add(new BlockAnchorOverride(blockId, priority, rotateWith, props, anchors));
            }
            return new AnchorOverrideSyncPayload(specs);
        }

        @Override
        public void encode(FriendlyByteBuf buf, AnchorOverrideSyncPayload payload) {
            List<BlockAnchorOverride> specs = payload.specs();
            buf.writeVarInt(specs.size());
            for (BlockAnchorOverride spec : specs) {
                buf.writeUtf(spec.blockId(), 128);
                buf.writeVarInt(spec.priority());
                buf.writeUtf(spec.rotateWithProperty(), 64);
                Map<String, String> props = spec.whenProperties();
                buf.writeVarInt(props.size());
                for (Map.Entry<String, String> e : props.entrySet()) {
                    buf.writeUtf(e.getKey(), 64);
                    buf.writeUtf(e.getValue(), 64);
                }
                List<AnchorPoint> anchors = spec.anchors();
                buf.writeVarInt(anchors.size());
                for (AnchorPoint a : anchors) {
                    buf.writeDouble(a.offset().x());
                    buf.writeDouble(a.offset().y());
                    buf.writeDouble(a.offset().z());
                    buf.writeDouble(a.normal().x());
                    buf.writeDouble(a.normal().y());
                    buf.writeDouble(a.normal().z());
                    buf.writeUtf(a.railAxis().serializedName(), 8);
                    buf.writeDouble(a.railHalfSpan());
                }
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(AnchorOverrideSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> AnchorOverrideRegistry.applyClientSync(payload.specs()));
    }
}

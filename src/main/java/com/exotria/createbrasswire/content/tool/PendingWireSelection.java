package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Data component stored on a {@link WiringToolItem} stack representing an in-progress wire link,
 * including optional custom receiver attachment point and cable-routing waypoints pinned onto blocks.
 */
public record PendingWireSelection(
        BlockPos receiverPos,
        int receiverSlot,
        String inputPortId,
        String dimensionId,
        Optional<Vec3d> receiverAnchor,
        List<Vec3d> waypoints,
        boolean sourceFirst
) {
    private static final Codec<Vec3d> VEC3D_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.fieldOf("x").forGetter(Vec3d::x),
            Codec.DOUBLE.fieldOf("y").forGetter(Vec3d::y),
            Codec.DOUBLE.fieldOf("z").forGetter(Vec3d::z)
    ).apply(instance, Vec3d::new));

    public PendingWireSelection(
            BlockPos receiverPos,
            int receiverSlot,
            String inputPortId,
            String dimensionId,
            Optional<Vec3d> receiverAnchor,
            List<Vec3d> waypoints
    ) {
        this(receiverPos, receiverSlot, inputPortId, dimensionId, receiverAnchor, waypoints, false);
    }

    public PendingWireSelection {
        receiverAnchor = receiverAnchor == null ? Optional.empty() : receiverAnchor;
        if (waypoints == null || waypoints.isEmpty()) {
            waypoints = List.of();
        } else {
            waypoints = waypoints.size() > WireConnection.MAX_WAYPOINTS
                    ? List.copyOf(waypoints.subList(0, WireConnection.MAX_WAYPOINTS))
                    : List.copyOf(waypoints);
        }
    }

    public PendingWireSelection withAddedWaypoint(Vec3d relWaypoint) {
        if (waypoints.size() >= WireConnection.MAX_WAYPOINTS) {
            return this;
        }
        List<Vec3d> next = new ArrayList<>(waypoints.size() + 1);
        next.addAll(waypoints);
        next.add(relWaypoint);
        return new PendingWireSelection(receiverPos, receiverSlot, inputPortId, dimensionId, receiverAnchor, next, sourceFirst);
    }

    public PendingWireSelection withPoppedWaypoint() {
        if (waypoints.isEmpty()) {
            return this;
        }
        return new PendingWireSelection(
                receiverPos, receiverSlot, inputPortId, dimensionId, receiverAnchor,
                waypoints.subList(0, waypoints.size() - 1), sourceFirst
        );
    }

    public static final Codec<PendingWireSelection> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockPos.CODEC.fieldOf("receiver_pos").forGetter(PendingWireSelection::receiverPos),
            Codec.INT.optionalFieldOf("receiver_slot", 0).forGetter(PendingWireSelection::receiverSlot),
            Codec.STRING.fieldOf("input_port").forGetter(PendingWireSelection::inputPortId),
            Codec.STRING.fieldOf("dimension").forGetter(PendingWireSelection::dimensionId),
            VEC3D_CODEC.optionalFieldOf("receiver_anchor").forGetter(PendingWireSelection::receiverAnchor),
            VEC3D_CODEC.listOf().optionalFieldOf("waypoints", List.of()).forGetter(PendingWireSelection::waypoints),
            Codec.BOOL.optionalFieldOf("source_first", false).forGetter(PendingWireSelection::sourceFirst)
    ).apply(instance, PendingWireSelection::new));

    public static final StreamCodec<FriendlyByteBuf, PendingWireSelection> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PendingWireSelection decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int slot = buf.readVarInt();
            String port = buf.readUtf(64);
            String dim = buf.readUtf(128);
            Optional<Vec3d> anchor = buf.readBoolean()
                    ? Optional.of(new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble()))
                    : Optional.empty();
            int count = Math.min(WireConnection.MAX_WAYPOINTS, buf.readVarInt());
            List<Vec3d> wps = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                wps.add(new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble()));
            }
            boolean srcFirst = buf.readBoolean();
            return new PendingWireSelection(pos, slot, port, dim, anchor, wps, srcFirst);
        }

        @Override
        public void encode(FriendlyByteBuf buf, PendingWireSelection p) {
            buf.writeBlockPos(p.receiverPos());
            buf.writeVarInt(p.receiverSlot());
            buf.writeUtf(p.inputPortId(), 64);
            buf.writeUtf(p.dimensionId(), 128);
            buf.writeBoolean(p.receiverAnchor().isPresent());
            if (p.receiverAnchor().isPresent()) {
                Vec3d a = p.receiverAnchor().get();
                buf.writeDouble(a.x());
                buf.writeDouble(a.y());
                buf.writeDouble(a.z());
            }
            buf.writeVarInt(p.waypoints().size());
            for (Vec3d wp : p.waypoints()) {
                buf.writeDouble(wp.x());
                buf.writeDouble(wp.y());
                buf.writeDouble(wp.z());
            }
            buf.writeBoolean(p.sourceFirst());
        }
    };
}

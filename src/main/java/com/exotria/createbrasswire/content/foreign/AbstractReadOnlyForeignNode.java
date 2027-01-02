package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Reusable base implementation for read-only foreign {@link IWireNode} block adapters
 * (Vanilla, generic NeoForge capabilities, and soft-dep Create blocks).
 *
 * <p>Adapters never mutate foreign blocks and never require Mixins. They expose declarative output
 * ports and rely on {@code ForeignPollTracker} to poll strictly while at least one wire subscribes.
 */
public abstract class AbstractReadOnlyForeignNode implements IWireNode {

    public static final int POLL_FAST_TICKS = 2;
    public static final int POLL_STANDARD_TICKS = 4;
    public static final int POLL_SLOW_TICKS = 10;

    protected final Level level;
    protected final BlockPos pos;
    private final List<PortSpec> ports;
    private final int pollIntervalTicks;
    private final String inspectTitle;

    protected AbstractReadOnlyForeignNode(
            Level level,
            BlockPos pos,
            @Nullable String inspectTitle,
            List<PortSpec> ports,
            int pollIntervalTicks
    ) {
        this.level = Objects.requireNonNull(level, "level");
        this.pos = Objects.requireNonNull(pos, "pos").immutable();
        this.ports = List.copyOf(Objects.requireNonNull(ports, "ports"));
        this.pollIntervalTicks = Math.max(1, pollIntervalTicks);
        this.inspectTitle = inspectTitle != null ? inspectTitle : "";
    }

    @Override
    public List<PortSpec> getPorts() {
        return ports;
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        if (outputPortId == null || !level.isLoaded(pos)) {
            return defaultForPort(outputPortId);
        }
        WireValue value = readOutput(outputPortId);
        return value != null ? value : defaultForPort(outputPortId);
    }

    /** Reads the current value for {@code outputPortId}; returning {@code null} falls back to port default. */
    @Nullable
    protected abstract WireValue readOutput(String outputPortId);

    private WireValue defaultForPort(@Nullable String outputPortId) {
        if (outputPortId != null) {
            PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
            if (spec != null) {
                return spec.defaultValue();
            }
        }
        return WireValue.ZERO;
    }

    @Override
    public String getInspectTitle(int slot) {
        if (!inspectTitle.isBlank()) {
            return inspectTitle;
        }
        if (level.isLoaded(pos)) {
            return level.getBlockState(pos).getBlock().getName().getString();
        }
        return "";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        return "Read-Only";
    }

    @Override
    public int passivePollIntervalTicks() {
        return pollIntervalTicks;
    }

    @Override
    public com.exotria.createbrasswire.core.value.Vec3d computeSmartEdgeAnchor(
            int slot,
            com.exotria.createbrasswire.core.value.Vec3d targetRelToBlock,
            List<com.exotria.createbrasswire.core.value.Vec3d> existingAnchors
    ) {
        return VoxelShapeSmartAnchor.computeForBlock(level, pos, targetRelToBlock, existingAnchors);
    }

    /** Concise factory for stateless or lambda-backed read-only foreign adapters. */
    public static AbstractReadOnlyForeignNode of(
            Level level,
            BlockPos pos,
            @Nullable String title,
            List<PortSpec> ports,
            int pollIntervalTicks,
            Function<String, WireValue> reader
    ) {
        Objects.requireNonNull(reader, "reader");
        return new AbstractReadOnlyForeignNode(level, pos, title, ports, pollIntervalTicks) {
            @Override
            @Nullable
            protected WireValue readOutput(String outputPortId) {
                return reader.apply(outputPortId);
            }
        };
    }
}

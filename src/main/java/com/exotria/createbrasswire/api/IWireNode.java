package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Public NeoForge {@code BlockCapability} contract exposed by both native Create: Brasswire nodes
 * and read-only Vanilla, modded, or Create block adapters (including stateless non-BlockEntity
 * blocks like Levers, Buttons, and Chiseled Bookshelves).
 *
 * <p>Read-only foreign adapters only need to implement {@link #getPorts()} and
 * {@link #getOutputValue(String)}, plus optionally override {@link #passivePollIntervalTicks()}
 * when they do not push event-driven updates via {@code LevelWireGraphHost}.
 */
public interface IWireNode extends WireNode {

    @Override
    default Map<String, WireConnection> getInputConnections() {
        return Collections.emptyMap();
    }

    @Override
    default WireValue getCachedInputValue(String inputPortId) {
        return null;
    }

    @Override
    default void setCachedInputValue(String inputPortId, WireValue value) {
    }

    @Override
    default WireValue getConstantOverride(String inputPortId) {
        return null;
    }

    @Override
    default boolean evaluate(WireEvaluationContext context) {
        return false;
    }

    /** Number of independently wireable sub-slots hosted at this block position (1 for normal blocks). */
    default int getSlotCount() {
        return 1;
    }

    default boolean isSlotOccupied(int slot) {
        return slot == 0;
    }

    @Nullable
    default WireNode getNodeForSlot(int slot) {
        return slot == 0 ? this : null;
    }

    /** Resolves which sub-slot was hit by a world raycast (always {@code 0} for single-slot blocks). */
    default int resolveHitSlot(BlockState state, Level level, BlockPos pos, Vec3 hitWorldPos) {
        return 0;
    }

    default String getInspectTitle(int slot) {
        return "";
    }

    default String getExtraStatusBadge(int slot) {
        return "";
    }

    /**
     * Optional hit-location filter for nodes with labeled physical port banks (e.g., {@code Display},
     * {@code Controls}, {@code Bus} edges on {@code WireTouchscreen}). Return {@code null} to show all ports.
     */
    @Nullable
    default List<com.exotria.createbrasswire.core.port.PortSpec> filterPortsForHitLocation(
            int slot,
            double localX,
            double localY,
            double localZ
    ) {
        return null;
    }

    /**
     * Optional short human-readable label of the physical port bank hit at {@code (localX, localY, localZ)}
     * (e.g., {@code "Display"}, {@code "Controls"}, {@code "Bus"}), or {@code null} when unfiltered.
     */
    @Nullable
    default String getHitPortBankLabel(int slot, double localX, double localY, double localZ) {
        return null;
    }

    /** Block-local {@code [0..1]^3} anchor for default wire attachment on {@code slot}. */
    default Vec3 getWireAnchorLocal(int slot) {
        return new Vec3(0.5, 0.5, 0.5);
    }

    /** World-space anchor for default wire attachment on {@code slot} at {@code pos}. */
    default Vec3 getWireAnchorWorld(BlockPos pos, int slot) {
        Vec3 local = getWireAnchorLocal(slot);
        return new Vec3(pos.getX() + local.x, pos.getY() + local.y, pos.getZ() + local.z);
    }

    /**
     * Computes a block-local {@code [0..1]^3} Smart anchor on the outer face facing
     * {@code targetRelToBlock}. Multi-slot 3x3 blocks override with chip-perimeter routing.
     */
    default Vec3d computeSmartEdgeAnchor(int slot, Vec3d targetRelToBlock, List<Vec3d> existingAnchors) {
        if (targetRelToBlock == null) {
            return new Vec3d(0.5, 0.5, 0.5);
        }
        double dx = targetRelToBlock.x() - 0.5;
        double dy = targetRelToBlock.y() - 0.5;
        double dz = targetRelToBlock.z() - 0.5;
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ax >= ay && ax >= az) {
            return new Vec3d(dx >= 0.0 ? 1.0 : 0.0, 0.5, 0.5);
        }
        if (ay >= ax && ay >= az) {
            return new Vec3d(0.5, dy >= 0.0 ? 1.0 : 0.0, 0.5);
        }
        return new Vec3d(0.5, 0.5, dz >= 0.0 ? 1.0 : 0.0);
    }

    /**
     * Port-aware overload of {@link #computeSmartEdgeAnchor(int, Vec3d, List)} allowing blocks with
     * dedicated physical connector banks (such as {@code WireTouchscreen}'s {@code Display},
     * {@code Controls}, and {@code Bus} strips) to route wires directly into their subsystem bank.
     */
    default Vec3d computeSmartEdgeAnchor(
            int slot,
            String portId,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        return computeSmartEdgeAnchor(slot, targetRelToBlock, existingAnchors);
    }

    /**
     * Level-aware Smart anchor hook used by the Toolgun and live wire preview. Foreign and
     * full-block nodes automatically snap onto their exact {@code VoxelShape} surface; flush 3×3
     * chip panels override to keep their dedicated perimeter/port-bank geometry.
     */
    default Vec3d computeSmartEdgeAnchor(
            Level level,
            BlockPos pos,
            int slot,
            String portId,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        if (level != null && pos != null && level.isLoaded(pos)) {
            return com.exotria.createbrasswire.content.foreign.VoxelShapeSmartAnchor.computeForBlock(
                    level, pos, targetRelToBlock, existingAnchors);
        }
        return computeSmartEdgeAnchor(slot, portId, targetRelToBlock, existingAnchors);
    }

    default void setConnection(int slot, String inputPortId, WireConnection connection) {
    }

    default boolean removeConnection(int slot, String inputPortId) {
        return false;
    }

    default void removeConnectionInternal(int slot, String inputPortId) {
    }

    default void onGraphOutputsUpdated(int slot) {
    }

    /**
     * Poll interval in ticks for passive foreign capability adapters that do not push updates into
     * {@code LevelWireGraphHost}. Return {@code 0} for event-driven nodes (such as Brasswire blocks).
     * Passive polling runs <b>only</b> while at least one active wire subscribes to this block.
     */
    default int passivePollIntervalTicks() {
        return 0;
    }
}

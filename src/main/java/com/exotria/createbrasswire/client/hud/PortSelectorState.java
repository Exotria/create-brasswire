package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.PortType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * Tracks client-side scroll-wheel port selection when aiming at a wire node (or specific gate chip slot).
 */
public final class PortSelectorState {

    private static BlockPos lastTargetPos = null;
    private static int lastTargetSlot = -1;
    private static PortDirection lastDirection = PortDirection.INPUT;
    private static int selectedIndex = 0;

    private PortSelectorState() {}

    public static List<PortSpec> getPortsFor(
            WireNode node,
            PortDirection direction,
            PendingWireSelection pending,
            Level level
    ) {
        PortType expectedType = null;
        if (pending != null && level != null && level.isLoaded(pending.receiverPos())) {
            com.exotria.createbrasswire.api.IWireNode ep =
                    com.exotria.createbrasswire.api.BrasswireCapabilities.resolveAnySide(level, pending.receiverPos(), null);
            WireNode other = ep != null ? ep.getNodeForSlot(pending.receiverSlot()) : null;
            if (other != null) {
                if (direction == PortDirection.OUTPUT && !pending.sourceFirst()) {
                    PortSpec inSpec = other.findPort(pending.inputPortId(), PortDirection.INPUT);
                    if (inSpec != null) {
                        expectedType = inSpec.type();
                    }
                } else if (direction == PortDirection.INPUT && pending.sourceFirst()) {
                    PortSpec outSpec = other.findPort(pending.inputPortId(), PortDirection.OUTPUT);
                    if (outSpec != null) {
                        expectedType = outSpec.type();
                    }
                }
            }
        }
        List<PortSpec> result = new ArrayList<>();
        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() == direction) {
                boolean compat = expectedType == null
                        || (direction == PortDirection.OUTPUT
                                ? spec.type().isCompatibleWith(expectedType)
                                : expectedType.isCompatibleWith(spec.type()));
                if (compat) {
                    result.add(spec);
                }
            }
        }
        return result;
    }

    /** Resolves which port direction to target on {@code node} given {@code pending}. */
    public static PortDirection resolveTargetDirection(WireNode node, PendingWireSelection pending) {
        if (pending != null) {
            return pending.sourceFirst() ? PortDirection.INPUT : PortDirection.OUTPUT;
        }
        // Source-only nodes (Levers, Buttons, Sensors, Constants) automatically start Sticky Source Fan-Out
        if (node != null) {
            boolean hasIn = false;
            boolean hasOut = false;
            for (PortSpec spec : node.getPorts()) {
                if (spec.direction() == PortDirection.INPUT) {
                    hasIn = true;
                } else {
                    hasOut = true;
                }
            }
            if (!hasIn && hasOut) {
                return PortDirection.OUTPUT;
            }
        }
        return PortDirection.INPUT;
    }

    public static void ensureTarget(BlockPos pos, int slot, PortDirection dir) {
        if (!pos.equals(lastTargetPos) || slot != lastTargetSlot || dir != lastDirection) {
            lastTargetPos = pos.immutable();
            lastTargetSlot = slot;
            lastDirection = dir;
            selectedIndex = 0;
        }
    }

    public static void scroll(int delta, int portCount) {
        if (portCount <= 0) {
            selectedIndex = 0;
            return;
        }
        selectedIndex = Math.floorMod(selectedIndex + delta, portCount);
    }

    public static int getSelectedIndex(int portCount) {
        if (portCount <= 0) {
            return 0;
        }
        selectedIndex = Math.floorMod(selectedIndex, portCount);
        return selectedIndex;
    }

    public static String getSelectedPort(
            BlockPos pos,
            int slot,
            WireNode node,
            PortDirection direction,
            PendingWireSelection pending,
            Level level
    ) {
        ensureTarget(pos, slot, direction);
        List<PortSpec> ports = getPortsFor(node, direction, pending, level);
        if (ports.isEmpty()) {
            return "";
        }
        return ports.get(getSelectedIndex(ports.size())).id();
    }
}

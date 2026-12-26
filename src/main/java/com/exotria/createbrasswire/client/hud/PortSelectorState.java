package com.exotria.createbrasswire.client.hud;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.PendingWireSelection;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.PortType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * Tracks client-side scroll-wheel port selection when aiming at a wire node with the Wiring Tool.
 */
public final class PortSelectorState {

    private static BlockPos lastTargetPos = null;
    private static PortDirection lastDirection = PortDirection.INPUT;
    private static int selectedIndex = 0;

    private PortSelectorState() {}

    public static List<PortSpec> getPortsFor(
            AbstractWireBlockEntity node,
            PortDirection direction,
            PendingWireSelection pending,
            Level level
    ) {
        PortType expectedInputType = null;
        if (direction == PortDirection.OUTPUT && pending != null && level != null && level.isLoaded(pending.receiverPos())) {
            if (level.getBlockEntity(pending.receiverPos()) instanceof AbstractWireBlockEntity recv) {
                PortSpec inSpec = recv.findPort(pending.inputPortId(), PortDirection.INPUT);
                if (inSpec != null) {
                    expectedInputType = inSpec.type();
                }
            }
        }
        List<PortSpec> result = new ArrayList<>();
        for (PortSpec spec : node.getPorts()) {
            if (spec.direction() == direction) {
                if (expectedInputType == null || spec.type().isCompatibleWith(expectedInputType)) {
                    result.add(spec);
                }
            }
        }
        return result;
    }

    public static void ensureTarget(BlockPos pos, PortDirection dir) {
        if (!pos.equals(lastTargetPos) || dir != lastDirection) {
            lastTargetPos = pos.immutable();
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
            AbstractWireBlockEntity node,
            PortDirection direction,
            PendingWireSelection pending,
            Level level
    ) {
        ensureTarget(pos, direction);
        List<PortSpec> ports = getPortsFor(node, direction, pending, level);
        if (ports.isEmpty()) {
            return "";
        }
        return ports.get(getSelectedIndex(ports.size())).id();
    }
}

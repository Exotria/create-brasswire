package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Runtime host callbacks provided to a {@link ChipSlotModule} so identical module logic runs
 * cleanly on stationary 3x3 {@code WireGateBlockEntity} boards and moving Create contraptions.
 */
public interface ChipModuleHost {

    @Nullable
    Level hostLevel();

    BlockPos hostPos();

    @Nullable
    BlockState hostBlockState();

    int occupiedSlotCount();

    default boolean isContraptionHost() {
        return false;
    }

    String getSlotLabel(int slotIndex);

    void setSlotLabelInternal(int slotIndex, String sanitizedLabel);

    boolean setSlotOutput(int slotIndex, String portId, WireValue newValue);

    WireValue getSlotOutput(int slotIndex, String portId);

    Map<String, WireValue> getSlotConstantOverrides(int slotIndex);

    void replaceConstantsAndPrunePorts(
            int slotIndex,
            @Nullable Map<String, WireValue> newConstants,
            List<PortSpec> validPorts,
            boolean clearOutputsAndPruneConnections
    );

    void markPersistenceDirty();

    void syncVisualsThrottled();

    void syncClientsImmediate();

    void registerAndScheduleSlot(int slotIndex);

    void notifySlotOutputsChanged(int slotIndex);

    void requestHostActiveTick();

    void refreshHostPollSchedule();

    void notifyHostRedstoneNeighbors(boolean allSides);

    /** Notifies the host that this slot's exposed port schema changed (e.g. capability invalidation). */
    default void notifyPortsChanged() {}

    /** Returns true when the given input port on {@code slotIndex} has an active incoming wire. */
    default boolean hasSlotInputConnection(int slotIndex, String portId) {
        return false;
    }

    int maxDelayTicks();

    int maxStringLength();

    int redstoneMinTransitionTicks();

    boolean allowAllParticlesInSurvival();
}

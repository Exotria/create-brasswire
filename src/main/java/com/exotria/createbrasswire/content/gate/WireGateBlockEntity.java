package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.GateStateCodec;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity backing the universal {@link WireGateBlock}.
 */
public class WireGateBlockEntity extends AbstractWireBlockEntity {

    private String gateId = GateRegistry.DEFAULT_GATE_ID;
    private final GateState gateState = new GateState();

    public WireGateBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_GATE.get(), pos, state);
    }

    public String getGateId() {
        return gateId;
    }

    public WireGateOp getGateOp() {
        return GateRegistry.get(gateId);
    }

    public GateState getGateState() {
        return gateState;
    }

    public void configure(String newGateId, Map<String, WireValue> newConstants, String newLabel) {
        String validId = GateRegistry.contains(newGateId) ? newGateId : GateRegistry.DEFAULT_GATE_ID;
        boolean gateChanged = !Objects.equals(this.gateId, validId);
        this.gateId = validId;
        if (gateChanged) {
            gateState.clear();
            outputs.clear();
            // Prune connections/constants whose input ports no longer exist on the new gate op
            WireGateOp op = getGateOp();
            inputConnections.keySet().removeIf(portId -> findPortIn(op.ports(), portId, PortDirection.INPUT) == null);
            cachedInputs.keySet().removeIf(portId -> findPortIn(op.ports(), portId, PortDirection.INPUT) == null);
        }

        constantOverrides.clear();
        if (newConstants != null) {
            WireGateOp op = getGateOp();
            for (Map.Entry<String, WireValue> e : newConstants.entrySet()) {
                if (findPortIn(op.ports(), e.getKey(), PortDirection.INPUT) != null && e.getValue() != null) {
                    constantOverrides.put(e.getKey(), e.getValue());
                }
            }
        }

        this.customLabel = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
        registerInHost();
        markDirtyAndSchedule();
        syncToClientsImmediate();
    }

    private static PortSpec findPortIn(List<PortSpec> ports, String id, PortDirection dir) {
        for (PortSpec p : ports) {
            if (p.direction() == dir && p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    @Override
    public List<PortSpec> getPorts() {
        return getGateOp().ports();
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        WireGateOp op = getGateOp();
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        int maxStr = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxStringLength.get() : 1024;

        Map<String, WireValue> nextOutputs = new LinkedHashMap<>();
        GateEvalContext gateCtx = new GateEvalContext(context, gateState, nextOutputs, maxDelay, maxStr);
        op.evaluate(gateCtx);

        boolean changed = false;
        for (PortSpec spec : op.ports()) {
            if (spec.direction() == PortDirection.OUTPUT) {
                WireValue val = nextOutputs.getOrDefault(spec.id(), spec.defaultValue());
                if (setOutputValue(spec.id(), val)) {
                    changed = true;
                }
            }
        }
        return changed;
    }

    @Override
    public String getInspectTitle() {
        WireGateOp op = getGateOp();
        if (!customLabel.isEmpty()) {
            return customLabel + " [" + op.displayName() + "]";
        }
        return "Wire Gate: " + op.displayName();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("GateId", gateId);
        CompoundTag stateTag = GateStateCodec.toTag(gateState);
        if (!stateTag.isEmpty()) {
            tag.put("GateState", stateTag);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        String loadedId = tag.getString("GateId");
        this.gateId = GateRegistry.contains(loadedId) ? loadedId : GateRegistry.DEFAULT_GATE_ID;
        int maxDelay = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.maxDelayTicks.get() : 200;
        if (tag.contains("GateState", Tag.TAG_COMPOUND)) {
            GateStateCodec.fromTag(gateState, tag.getCompound("GateState"), maxDelay);
        } else {
            gateState.clear();
        }
    }
}

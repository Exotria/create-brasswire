package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModAttachments;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Reusable zero-mixin base class for writable Vanilla &amp; third-party {@link BlockEntity} wire
 * adapters backed by {@link ModAttachments#FOREIGN_WIRE_INPUTS}.
 *
 * <p>Subclasses declare their {@link PortSpec} list and implement {@link #applyInputs(WireEvaluationContext)}
 * plus {@link #readOutput(String)}—all incoming wire persistence, graph scheduling, and safe
 * cleanup are handled automatically on the host {@code BlockEntity}'s NeoForge DataAttachment.
 */
public abstract class AbstractWritableForeignNode<BE extends BlockEntity> implements IWireNode {

    protected final Level level;
    protected final BlockPos pos;
    protected final BE blockEntity;
    private final String inspectTitle;
    private final List<PortSpec> ports;

    protected AbstractWritableForeignNode(Level level, BlockPos pos, BE blockEntity, String inspectTitle, List<PortSpec> ports) {
        this.level = level;
        this.pos = pos.immutable();
        this.blockEntity = blockEntity;
        this.inspectTitle = inspectTitle;
        this.ports = ports;
    }

    protected ForeignWireInputData attachment() {
        return blockEntity.getData(ModAttachments.FOREIGN_WIRE_INPUTS.get());
    }

    protected NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(pos), 0);
    }

    @Override
    public List<PortSpec> getPorts() {
        return ports;
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = readOutput(outputPortId);
        if (v != null) return v;
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    protected abstract WireValue readOutput(String outputPortId);

    protected abstract boolean applyInputs(WireEvaluationContext context);

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(attachment().inputConnections());
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return attachment().cachedInputs().get(inputPortId);
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) attachment().cachedInputs().remove(inputPortId);
        else attachment().cachedInputs().put(inputPortId, value);
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return attachment().constantOverrides().get(inputPortId);
    }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        ForeignWireInputData data = attachment();
        if (connection == null) {
            data.inputConnections().remove(inputPortId);
            data.cachedInputs().remove(inputPortId);
        } else {
            data.inputConnections().put(inputPortId, connection);
        }
        blockEntity.setChanged();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        ForeignWireInputData data = attachment();
        if (data.inputConnections().remove(inputPortId) != null) {
            data.cachedInputs().remove(inputPortId);
            blockEntity.setChanged();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        ForeignWireInputData data = attachment();
        if (data.inputConnections().remove(inputPortId) != null) {
            data.cachedInputs().remove(inputPortId);
            blockEntity.setChanged();
        }
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return applyInputs(context);
    }

    @Override
    public String getInspectTitle(int slot) {
        return inspectTitle;
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        return "[WRITABLE]";
    }
}

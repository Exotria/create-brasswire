package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight Dormant Stub {@link IWireNode} returned by {@code LevelWireGraphHost} when a
 * loaded non-air block belongs to a quarantined or config-disabled optional compat mod.
 *
 * <p>Guarantees:
 * <ul>
 *   <li><b>Zero False Pruning:</b> Existing wires stay physically attached so builds auto-heal
 *       once the third-party mod or compat bridge is updated.</li>
 *   <li><b>Fail-Safe {@code 0} Defaults:</b> Always emits {@link WireValue#ZERO} rather than
 *       holding stale pre-crash active thruster/weapon/reactor signals.</li>
 *   <li><b>Clear Diagnostics:</b> Surfaces {@code COMPAT OFFLINE} badges on Goggles &amp; Inspect.</li>
 * </ul>
 */
public final class DormantCompatWireNode implements IWireNode {

    private static final Map<String, DormantCompatWireNode> CACHE = new ConcurrentHashMap<>();

    private final String modId;

    private DormantCompatWireNode(String modId) {
        this.modId = modId == null ? "unknown" : modId;
    }

    public static DormantCompatWireNode of(String modId) {
        String key = (modId == null || modId.isBlank()) ? "unknown" : modId;
        return CACHE.computeIfAbsent(key, DormantCompatWireNode::new);
    }

    public String modId() {
        return modId;
    }

    @Override
    public List<PortSpec> getPorts() {
        return Collections.emptyList();
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        return WireValue.ZERO; // Fail-safe zero default (never stale active output!)
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.emptyMap();
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return WireValue.ZERO;
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        // Dormant stub intentionally ignores mutations cleanly
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return null;
    }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        // Dormant stub preserves existing connections without mutating crashed foreign blocks
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        // No-op
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return false;
    }

    @Override
    public String getInspectTitle(int slot) {
        return "COMPAT OFFLINE [" + modId + "]";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        return "[COMPAT OFFLINE]";
    }
}

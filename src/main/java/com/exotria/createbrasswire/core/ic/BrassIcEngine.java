package com.exotria.createbrasswire.core.ic;

import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java execution &amp; validation engine for Priority 3 Tier 3 Editable &amp; Nestable
 * {@code Etched Brass ICs} ({@code chip:brass_ic}).
 *
 * <p>Compresses a multi-gate sub-circuit (including recursively nested child ICs) into a single
 * 3×3 micro-chip with custom named external passthrough pins and a master {@code Enable (0/1)}
 * power pin ({@code 0} CPU cost when disabled). Enforces strict hard caps on nesting depth
 * (default {@value #DEFAULT_MAX_NESTING_DEPTH}) and total flattened internal nodes
 * (default {@value #DEFAULT_MAX_FLATTENED_NODES}) so rendering and TPS stay completely flat.
 */
public final class BrassIcEngine {

    public static final int DEFAULT_MAX_NESTING_DEPTH = 3;
    public static final int DEFAULT_MAX_FLATTENED_NODES = 32;
    public static final int MAX_EXTERNAL_PINS = 8;
    public static final int MAX_PASSES = 4;

    private BrassIcEngine() {}

    /** One internal node inside an IC: either a {@code GateRegistry} op OR a nested child {@link IcBlueprint}. */
    public record IcNode(
            String id,
            String gateOpId,
            IcBlueprint nestedIc,
            Map<String, WireValue> constants
    ) {
        public static IcNode gate(String id, String gateOpId, Map<String, WireValue> constants) {
            return new IcNode(id, gateOpId, null, constants == null ? Map.of() : Map.copyOf(constants));
        }

        public static IcNode nested(String id, IcBlueprint childIc, Map<String, WireValue> constants) {
            return new IcNode(id, "", childIc, constants == null ? Map.of() : Map.copyOf(constants));
        }

        public boolean isNestedIc() {
            return nestedIc != null;
        }
    }

    /**
     * Internal directed connection:
     * <ul>
     *   <li>{@code srcNodeId == "$IN"} reads external IC input port {@code srcPort} (e.g. {@code In_1})</li>
     *   <li>{@code dstNodeId == "$OUT"} writes external IC output port {@code dstPort} (e.g. {@code Out_1})</li>
     * </ul>
     */
    public record IcWire(String srcNodeId, String srcPort, String dstNodeId, String dstPort) {}

    public record IcBlueprint(
            String name,
            List<String> inputPins,
            List<String> outputPins,
            List<IcNode> nodes,
            List<IcWire> wires
    ) {
        public static final IcBlueprint DEFAULT_PASSTHROUGH = new IcBlueprint(
                "ScaleClamp",
                List.of("In_1", "In_2"),
                List.of("Out_1"),
                List.of(
                        IcNode.gate("n0", "multiply", Map.of()),
                        IcNode.gate("n1", "clamp", Map.of("Min", WireValue.ofNumber(0.0), "Max", WireValue.ofNumber(100.0)))
                ),
                List.of(
                        new IcWire("$IN", "In_1", "n0", "A"),
                        new IcWire("$IN", "In_2", "n0", "B"),
                        new IcWire("n0", "Out", "n1", "Value"),
                        new IcWire("n1", "Out", "$OUT", "Out_1")
                )
        );
    }

    public record ValidationResult(boolean valid, int nestingDepth, int flattenedNodes, String error) {
        public static ValidationResult ok(int depth, int nodes) {
            return new ValidationResult(true, depth, nodes, "");
        }

        public static ValidationResult fail(int depth, int nodes, String reason) {
            return new ValidationResult(false, depth, nodes, reason);
        }
    }

    public static ValidationResult validate(IcBlueprint bp) {
        return validate(bp, DEFAULT_MAX_NESTING_DEPTH, DEFAULT_MAX_FLATTENED_NODES);
    }

    /** Recursively computes nesting depth and total flattened internal gate count against hard caps. */
    public static ValidationResult validate(IcBlueprint bp, int maxDepth, int maxFlattenedNodes) {
        if (bp == null) {
            return ValidationResult.fail(0, 0, "Null IC blueprint");
        }
        int safeMaxDepth = Math.max(1, maxDepth);
        int safeMaxNodes = Math.max(1, maxFlattenedNodes);
        return measureRecursive(bp, 1, safeMaxDepth, safeMaxNodes);
    }

    private static ValidationResult measureRecursive(IcBlueprint bp, int currentDepth, int maxDepth, int maxNodes) {
        if (currentDepth > maxDepth) {
            return ValidationResult.fail(currentDepth, 0,
                    "Nesting depth " + currentDepth + " exceeds maximum allowed depth " + maxDepth);
        }
        int maxSeenDepth = currentDepth;
        int totalNodes = 0;
        for (IcNode node : bp.nodes()) {
            if (node.isNestedIc()) {
                ValidationResult child = measureRecursive(node.nestedIc(), currentDepth + 1, maxDepth, maxNodes);
                if (!child.valid()) {
                    return child;
                }
                if (child.nestingDepth() > maxSeenDepth) {
                    maxSeenDepth = child.nestingDepth();
                }
                totalNodes += child.flattenedNodes();
            } else {
                if (GateRegistry.get(node.gateOpId()) == null) {
                    return ValidationResult.fail(maxSeenDepth, totalNodes, "Unknown gate op: " + node.gateOpId());
                }
                totalNodes += 1;
            }
            if (totalNodes > maxNodes) {
                return ValidationResult.fail(maxSeenDepth, totalNodes,
                        "Flattened internal node count " + totalNodes + " exceeds limit " + maxNodes);
            }
        }
        return ValidationResult.ok(maxSeenDepth, totalNodes);
    }

    /**
     * Evaluates an encapsulated IC sub-circuit for one tick. When {@code enabled == false}, returns
     * an empty map immediately with zero node evaluations.
     */
    public static Map<String, WireValue> evaluate(
            IcBlueprint bp,
            boolean enabled,
            long currentTick,
            Map<String, WireValue> externalInputs,
            Map<String, GateState> stateBank
    ) {
        if (!enabled || bp == null) {
            return Map.of();
        }
        ValidationResult check = validate(bp);
        if (!check.valid()) {
            return Map.of();
        }
        return evaluateValidated(bp, "", currentTick, externalInputs, stateBank);
    }

    private static Map<String, WireValue> evaluateValidated(
            IcBlueprint bp,
            String statePrefix,
            long currentTick,
            Map<String, WireValue> externalInputs,
            Map<String, GateState> stateBank
    ) {
        Map<String, Map<String, WireValue>> nodeOutputs = new LinkedHashMap<>();
        for (IcNode node : bp.nodes()) {
            nodeOutputs.put(node.id(), new LinkedHashMap<>());
        }

        // Bounded multi-pass propagation handles arbitrary node ordering and stays cycle-safe
        int passes = Math.min(MAX_PASSES, Math.max(1, bp.nodes().size()));
        for (int pass = 0; pass < passes; pass++) {
            boolean anyChanged = false;
            for (IcNode node : bp.nodes()) {
                Map<String, WireValue> resolvedInputs = new LinkedHashMap<>(node.constants());
                for (IcWire wire : bp.wires()) {
                    if (!node.id().equals(wire.dstNodeId())) {
                        continue;
                    }
                    WireValue val;
                    if ("$IN".equals(wire.srcNodeId())) {
                        val = externalInputs.getOrDefault(wire.srcPort(), WireValue.ZERO);
                    } else {
                        Map<String, WireValue> srcOut = nodeOutputs.get(wire.srcNodeId());
                        val = srcOut != null ? srcOut.getOrDefault(wire.srcPort(), WireValue.ZERO) : WireValue.ZERO;
                    }
                    resolvedInputs.put(wire.dstPort(), val);
                }

                Map<String, WireValue> nextOut = new LinkedHashMap<>();
                if (node.isNestedIc()) {
                    nextOut.putAll(evaluateValidated(
                            node.nestedIc(),
                            statePrefix + node.id() + "/",
                            currentTick,
                            resolvedInputs,
                            stateBank
                    ));
                } else {
                    WireGateOp op = GateRegistry.get(node.gateOpId());
                    if (op != null) {
                        GateState st = stateBank.computeIfAbsent(statePrefix + node.id(), k -> new GateState());
                        WireEvaluationContext miniCtx = new WireEvaluationContext() {
                            @Override public long currentTick() { return currentTick; }
                            @Override public WireValue getInput(String portId) {
                                WireValue v = resolvedInputs.get(portId);
                                if (v != null) {
                                    return v;
                                }
                                for (var spec : op.ports()) {
                                    if (spec.id().equals(portId)) {
                                        return spec.defaultValue();
                                    }
                                }
                                return WireValue.ZERO;
                            }
                            @Override public boolean isConnected(String portId) {
                                return resolvedInputs.containsKey(portId);
                            }
                            @Override public boolean isSourceUnloaded(String portId) { return false; }
                            @Override public void requestNextTick() {}
                        };
                        GateEvalContext gateCtx = new GateEvalContext(miniCtx, st, nextOut, 200, 256);
                        op.evaluate(gateCtx);
                    }
                }

                Map<String, WireValue> prevOut = nodeOutputs.get(node.id());
                if (!nextOut.equals(prevOut)) {
                    nodeOutputs.put(node.id(), nextOut);
                    anyChanged = true;
                }
            }
            if (!anyChanged) {
                break;
            }
        }

        Map<String, WireValue> externalOut = new LinkedHashMap<>();
        for (IcWire wire : bp.wires()) {
            if (!"$OUT".equals(wire.dstNodeId())) {
                continue;
            }
            WireValue val;
            if ("$IN".equals(wire.srcNodeId())) {
                val = externalInputs.getOrDefault(wire.srcPort(), WireValue.ZERO);
            } else {
                Map<String, WireValue> srcOut = nodeOutputs.get(wire.srcNodeId());
                val = srcOut != null ? srcOut.getOrDefault(wire.srcPort(), WireValue.ZERO) : WireValue.ZERO;
            }
            externalOut.put(wire.dstPort(), val);
        }
        return Collections.unmodifiableMap(externalOut);
    }
}

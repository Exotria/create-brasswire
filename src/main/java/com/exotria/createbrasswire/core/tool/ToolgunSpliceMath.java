package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.PortType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java helpers for Toolgun Wiring QoL:
 * <ul>
 *     <li>1-Click Opt-In Wire Splicing ({@link #findSplicePorts}): determines whether a chip/node
 *         has an unambiguous primary input + output pair compatible with an existing wire's type.</li>
 *     <li>{@code [Auto-Match]} pair serialization ({@link #encodeAutoMatchPairs} /
 *         {@link #decodeAutoMatchPairs}) for compact packet transport.</li>
 * </ul>
 */
public final class ToolgunSpliceMath {

    public record SpliceCandidate(String inputPortId, String outputPortId) {}

    private static final List<String> PREFERRED_INPUT_IDS = List.of(
            "In", "A", "Value", "Target", "Signal", "In_1", "Input"
    );
    private static final List<String> PREFERRED_OUTPUT_IDS = List.of(
            "Out", "Result", "Output", "Out_1", "Value"
    );

    private ToolgunSpliceMath() {}

    /**
     * Finds a clean 1-in/1-out splice pair on {@code chipNode} for a wire carrying {@code wireType}.
     *
     * <p>Returns {@code null} when the chip has no compatible unwired input or no compatible output,
     * or when the chip is an ambiguous multi-input gate with >2 required simple inputs (so splicing
     * stays predictable and never silently drops signals).
     */
    public static SpliceCandidate findSplicePorts(WireNode chipNode, PortType wireType) {
        if (chipNode == null || wireType == null) {
            return null;
        }
        List<PortSpec> simpleInputs = new ArrayList<>();
        List<PortSpec> simpleOutputs = new ArrayList<>();
        for (PortSpec spec : chipNode.getPorts()) {
            if (spec.advanced()) {
                continue;
            }
            if (spec.direction() == PortDirection.INPUT) {
                simpleInputs.add(spec);
            } else {
                simpleOutputs.add(spec);
            }
        }
        if (simpleInputs.isEmpty() || simpleOutputs.isEmpty()) {
            return null;
        }
        // Reject bulky multi-channel/4+-input routing blocks from accidental 1-click inline splice
        if (simpleInputs.size() > 3) {
            return null;
        }

        PortSpec chosenIn = pickBestPort(simpleInputs, PREFERRED_INPUT_IDS, wireType, true, chipNode);
        PortSpec chosenOut = pickBestPort(simpleOutputs, PREFERRED_OUTPUT_IDS, wireType, false, chipNode);
        if (chosenIn == null || chosenOut == null) {
            return null;
        }
        return new SpliceCandidate(chosenIn.id(), chosenOut.id());
    }

    private static PortSpec pickBestPort(
            List<PortSpec> ports,
            List<String> preferredIds,
            PortType wireType,
            boolean isInput,
            WireNode chipNode
    ) {
        for (String pref : preferredIds) {
            for (PortSpec p : ports) {
                if (p.id().equalsIgnoreCase(pref) && isSpliceCompatible(p, wireType, isInput, chipNode)) {
                    return p;
                }
            }
        }
        // Fallback: unambiguous single compatible simple port
        PortSpec single = null;
        for (PortSpec p : ports) {
            if (isSpliceCompatible(p, wireType, isInput, chipNode)) {
                if (single != null) {
                    return null;
                }
                single = p;
            }
        }
        return single;
    }

    private static boolean isSpliceCompatible(PortSpec port, PortType wireType, boolean isInput, WireNode chipNode) {
        if (isInput) {
            if (chipNode.getInputConnections().containsKey(port.id())) {
                return false;
            }
            return wireType.isCompatibleWith(port.type());
        }
        return port.type().isCompatibleWith(wireType);
    }

    /** Encodes selected {@code inputPortId -> outputPortId} pairs into a compact packet string. */
    public static String encodeAutoMatchPairs(Map<String, String> inputToOutput) {
        if (inputToOutput == null || inputToOutput.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : inputToOutput.entrySet()) {
            String inId = sanitizeToken(e.getKey());
            String outId = sanitizeToken(e.getValue());
            if (inId.isEmpty() || outId.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(inId).append('=').append(outId);
        }
        return sb.toString();
    }

    /** Decodes a compact {@code inId=outId,in2=out2} string back into an ordered map. */
    public static Map<String, String> decodeAutoMatchPairs(String encoded) {
        Map<String, String> out = new LinkedHashMap<>();
        if (encoded == null || encoded.isBlank()) {
            return out;
        }
        for (String token : encoded.split(",")) {
            int eq = token.indexOf('=');
            if (eq <= 0 || eq + 1 >= token.length()) {
                continue;
            }
            String inId = token.substring(0, eq).trim();
            String outId = token.substring(eq + 1).trim();
            if (!inId.isEmpty() && !outId.isEmpty()) {
                out.put(inId, outId);
            }
        }
        return out;
    }

    private static String sanitizeToken(String s) {
        if (s == null) {
            return "";
        }
        return s.replace(",", "").replace("=", "").trim();
    }
}

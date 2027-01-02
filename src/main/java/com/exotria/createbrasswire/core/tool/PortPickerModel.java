package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.PortType;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java data model for the Wire Mode Split-Column Port Picker (Inputs left, Outputs right).
 *
 * <p>Handles:
 * <ul>
 *     <li>Threshold gating ({@link #SPLIT_PICKER_THRESHOLD} = 4+ total ports opens the floating
 *         split-column overlay; 1–3 port nodes stay instant with {@code Shift + Scroll}).</li>
 *     <li>Progressive {@code [Simple | Adv]} filtering: hides {@link PortSpec#advanced()} ports
 *         in Simple mode unless already wired (so wired advanced ports remain visible and clearable).</li>
 *     <li>Type-safe highlighting while dragging an active wire: compatible outputs are selectable
 *         and highlighted; incompatible outputs are dimmed and non-clickable.</li>
 * </ul>
 */
public record PortPickerModel(
        List<PortEntry> inputs,
        List<PortEntry> outputs,
        int hiddenAdvancedCount,
        boolean hasWiredAdvancedPort,
        boolean draggingWire
) {
    /** Nodes with 4 or more total ports open the floating Split-Column Port Picker on Right-click. */
    public static final int SPLIT_PICKER_THRESHOLD = 4;

    public record PortEntry(
            PortSpec spec,
            boolean wired,
            boolean selectable,
            boolean compatible
    ) {}

    /** Returns {@code true} when {@code node} should open the floating Split-Column Port Picker. */
    public static boolean shouldUseSplitPicker(WireNode node) {
        return node != null && node.getPorts().size() >= SPLIT_PICKER_THRESHOLD;
    }

    /** Short 3-character type badge for compact port picker rows. */
    public static String shortTypeBadge(PortType type) {
        if (type == null) {
            return "ANY";
        }
        return switch (type) {
            case NUMBER -> "NUM";
            case STRING -> "STR";
            case VECTOR -> "VEC";
            case ITEM_FILTER -> "FLT";
            case LOG_BUFFER -> "LOG";
            case TARGET -> "TGT";
            case ANY -> "ANY";
        };
    }

    /**
     * Builds the filtered, type-checked Input and Output columns for {@code node}.
     *
     * @param node              target wire node (block or 3×3 chip slot)
     * @param advancedMode      whether the node's {@code [Simple | Adv]} state is in Advanced mode
     * @param draggingInputType non-null when the player is currently dragging a pending wire from
     *                          an input port of this {@link PortType}; {@code null} when idle
     */
    public static PortPickerModel build(WireNode node, boolean advancedMode, PortType draggingInputType) {
        return build(node, advancedMode, draggingInputType, false, false);
    }

    /**
     * Full overload supporting both normal input-first dragging and sticky source-first fan-out.
     */
    public static PortPickerModel build(
            WireNode node,
            boolean advancedMode,
            PortType draggingPortType,
            boolean draggingSourceFirst,
            boolean allowSelectOutputWhileIdle
    ) {
        if (node == null) {
            return new PortPickerModel(List.of(), List.of(), 0, false, draggingPortType != null);
        }
        boolean dragging = draggingPortType != null;
        List<PortEntry> inputs = new ArrayList<>();
        List<PortEntry> outputs = new ArrayList<>();
        int hiddenAdvanced = 0;
        boolean hasWiredAdvanced = false;

        for (PortSpec spec : node.getPorts()) {
            boolean isInput = spec.direction() == PortDirection.INPUT;
            boolean wired = isInput && node.getInputConnections().containsKey(spec.id());
            if (spec.advanced() && wired) {
                hasWiredAdvanced = true;
            }
            if (spec.advanced() && !advancedMode && !wired) {
                hiddenAdvanced++;
                continue;
            }
            if (isInput) {
                if (dragging && draggingSourceFirst) {
                    boolean compatible = draggingPortType.isCompatibleWith(spec.type());
                    inputs.add(new PortEntry(spec, wired, compatible, compatible));
                } else {
                    // While idle, inputs are selectable to begin a wire; while dragging input-first, inputs are dimmed
                    boolean selectable = !dragging;
                    inputs.add(new PortEntry(spec, wired, selectable, true));
                }
            } else {
                if (dragging && draggingSourceFirst) {
                    outputs.add(new PortEntry(spec, false, false, true));
                } else if (dragging) {
                    boolean compatible = spec.type().isCompatibleWith(draggingPortType);
                    outputs.add(new PortEntry(spec, false, compatible, compatible));
                } else {
                    outputs.add(new PortEntry(spec, false, allowSelectOutputWhileIdle, true));
                }
            }
        }
        return new PortPickerModel(
                List.copyOf(inputs),
                List.copyOf(outputs),
                hiddenAdvanced,
                hasWiredAdvanced,
                dragging
        );
    }

    /** Matched input/output pair proposed by the 1-click {@code [Auto-Match]} button. */
    public record AutoMatchPair(
            String inputPortId,
            String inputDisplayName,
            String outputPortId,
            String outputDisplayName,
            PortType type,
            boolean alreadyWired
    ) {}

    /**
     * Finds all type-compatible {@code (receiver input, source output)} port pairs sharing the same
     * normalized port ID or display name (e.g. {@code Pitch->Pitch}, {@code Yaw->Yaw},
     * {@code Roll->Roll}, {@code Speed->Speed}).
     */
    public static List<AutoMatchPair> findAutoMatches(
            WireNode receiver,
            WireNode source,
            boolean includeAdvanced
    ) {
        if (receiver == null || source == null) {
            return List.of();
        }
        List<PortSpec> outputs = new ArrayList<>();
        for (PortSpec out : source.getPorts()) {
            if (out.direction() == PortDirection.OUTPUT && (includeAdvanced || !out.advanced())) {
                outputs.add(out);
            }
        }
        if (outputs.isEmpty()) {
            return List.of();
        }

        List<AutoMatchPair> matches = new ArrayList<>();
        for (PortSpec in : receiver.getPorts()) {
            if (in.direction() != PortDirection.INPUT) {
                continue;
            }
            boolean wired = receiver.getInputConnections().containsKey(in.id());
            if (in.advanced() && !includeAdvanced && !wired) {
                continue;
            }
            String normInId = normalizePortKey(in.id());
            String normInName = normalizePortKey(in.displayName());
            PortSpec matchedOut = null;
            for (PortSpec out : outputs) {
                if (!out.type().isCompatibleWith(in.type())) {
                    continue;
                }
                String normOutId = normalizePortKey(out.id());
                String normOutName = normalizePortKey(out.displayName());
                if ((!normInId.isEmpty() && normInId.equals(normOutId))
                        || (!normInName.isEmpty() && normInName.equals(normOutName))) {
                    matchedOut = out;
                    break;
                }
            }
            if (matchedOut != null) {
                matches.add(new AutoMatchPair(
                        in.id(),
                        in.displayName(),
                        matchedOut.id(),
                        matchedOut.displayName(),
                        matchedOut.type(),
                        wired
                ));
            }
        }
        return List.copyOf(matches);
    }

    private static String normalizePortKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }
}

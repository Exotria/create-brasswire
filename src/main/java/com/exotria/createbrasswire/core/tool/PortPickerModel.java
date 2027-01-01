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
        if (node == null) {
            return new PortPickerModel(List.of(), List.of(), 0, false, draggingInputType != null);
        }
        boolean dragging = draggingInputType != null;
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
                // While idle, inputs are selectable to begin a wire; while dragging, inputs are dimmed
                boolean selectable = !dragging;
                inputs.add(new PortEntry(spec, wired, selectable, true));
            } else {
                // While dragging, only type-compatible outputs are selectable & highlighted
                boolean compatible = !dragging || spec.type().isCompatibleWith(draggingInputType);
                boolean selectable = dragging && compatible;
                outputs.add(new PortEntry(spec, false, selectable, compatible));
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
}

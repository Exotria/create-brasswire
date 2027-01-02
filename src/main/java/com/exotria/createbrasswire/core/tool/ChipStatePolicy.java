package com.exotria.createbrasswire.core.tool;

import com.exotria.createbrasswire.core.port.LabelPlateIcon;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;
import java.util.Map;

/**
 * Pure-Java Smart Reclaim vs. Preserve classifier for removed 3x3 chips.
 *
 * <p>Stateless / default chips auto-reclaim straight back into a Blank Chip of their {@link ChipTier}
 * inside the Toolgun's magazine, while configured or stateful chips (custom labels, inline port
 * constants, custom formulas, non-zero constants, tuned bridges, etc.) are preserved intact so
 * players never accidentally lose configuration work.
 */
public final class ChipStatePolicy {

    private ChipStatePolicy() {}

    public static boolean hasCustomLabel(String label) {
        return label != null && !label.isBlank();
    }

    /**
     * A gate chip is preserved if it has a custom label or any manually entered inline port constant
     * (including custom Formula {@code Expr}, Format {@code Template}, or tuned PID gains).
     * Otherwise it is stateless/default and cleanly reclaims to a Blank Chip of its tier.
     */
    public static boolean isGateStateful(String gateId, String label, Map<String, WireValue> constantOverrides) {
        if (hasCustomLabel(label)) {
            return true;
        }
        return constantOverrides != null && !constantOverrides.isEmpty();
    }

    /** A Constant Value chip is preserved if labeled or if any channel holds a non-zero value. */
    public static boolean isConstantStateful(String label, List<WireValue> channels) {
        if (hasCustomLabel(label)) {
            return true;
        }
        if (channels != null) {
            for (WireValue v : channels) {
                if (v != null && !WireValue.ZERO.equals(v)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A Button chip is preserved if labeled or customized away from default momentary 10t (0/1, crimson). */
    public static boolean isButtonStateful(
            String label,
            boolean toggle,
            int pulseDuration,
            double onVal,
            double offVal,
            int colorRgb
    ) {
        return isButtonStateful(
                label, toggle, pulseDuration, onVal, offVal, colorRgb,
                com.exotria.createbrasswire.core.analog.ControlHardwareModifiers.NONE
        );
    }

    /** A Button chip is preserved if labeled, customized, or given non-default hardware modifiers. */
    public static boolean isButtonStateful(
            String label,
            boolean toggle,
            int pulseDuration,
            double onVal,
            double offVal,
            int colorRgb,
            com.exotria.createbrasswire.core.analog.ControlHardwareModifiers modifiers
    ) {
        if (hasCustomLabel(label)) {
            return true;
        }
        if (modifiers != null && !modifiers.isDefault()) {
            return true;
        }
        return toggle
                || pulseDuration != 10
                || Math.abs(onVal - 1.0) > 1e-9
                || Math.abs(offVal) > 1e-9
                || (colorRgb & 0xFFFFFF) != 0xE11D48;
    }

    /** An analog micro-control is preserved if labeled, non-default range/value, or modified hardware. */
    public static boolean isAnalogControlStateful(
            com.exotria.createbrasswire.core.analog.AnalogControlSpec current,
            com.exotria.createbrasswire.core.analog.AnalogControlSpec defaultSpec,
            double value,
            com.exotria.createbrasswire.core.analog.ControlHardwareModifiers modifiers
    ) {
        if (current == null || defaultSpec == null) {
            return true;
        }
        if (hasCustomLabel(current.label())) {
            return true;
        }
        if (modifiers != null && !modifiers.isDefault()) {
            return true;
        }
        return Math.abs(current.min() - defaultSpec.min()) > 1e-6
                || Math.abs(current.max() - defaultSpec.max()) > 1e-6
                || Math.abs(current.step() - defaultSpec.step()) > 1e-6
                || Math.abs(current.defaultValue() - defaultSpec.defaultValue()) > 1e-6
                || current.centerDetent() != defaultSpec.centerDetent()
                || Math.abs(value - defaultSpec.defaultValue()) > 1e-6;
    }

    /** A Brass Terminal Post is stateless when default closed and unlabeled. */
    public static boolean isTerminalPostStateful(String label, boolean closed) {
        return hasCustomLabel(label) || !closed;
    }

    /** A Rotary Keypad is stateful when labeled, in PIN mode, holding a non-zero value, or customized. */
    public static boolean isKeypadStateful(
            String label,
            boolean pinMode,
            String pinCode,
            boolean pinLatch,
            int pulseTicks,
            double lastValue
    ) {
        if (hasCustomLabel(label) || pinMode || pinLatch) {
            return true;
        }
        if (pinCode != null && !pinCode.isEmpty()) {
            return true;
        }
        return pulseTicks != com.exotria.createbrasswire.core.analog.KeypadLogic.DEFAULT_PULSE_TICKS
                || Math.abs(lastValue) > 1e-9;
    }

    /** An Indicator chip is stateless unless given a custom label. */
    public static boolean isIndicatorStateful(String label) {
        return hasCustomLabel(label);
    }

    /** A 3x3 mini-readout or annunciator is stateless unless labeled or given inline port constants. */
    public static boolean isReadoutStateful(String label, Map<String, WireValue> constants) {
        return hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    /** A Label Plate is preserved if it has text, a non-default icon, or a non-default tint. */
    public static boolean isLabelPlateStateful(String label, String iconId, int colorRgb) {
        if (hasCustomLabel(label)) {
            return true;
        }
        boolean defaultIcon = iconId == null || iconId.isEmpty() || LabelPlateIcon.TEXT.id().equals(iconId);
        boolean defaultColor = (colorRgb & 0xFFFFFF) == LabelPlateIcon.DEFAULT_COLOR_RGB;
        return !defaultIcon || !defaultColor;
    }

    /** A Redstone Bridge is preserved if labeled or configured away from default split raw I/O. */
    public static boolean isRedstoneBridgeStateful(
            String label,
            boolean defaultSplitMode,
            boolean comparatorMode,
            boolean strongPower,
            int inputSidesMask,
            int outputSidesMask,
            boolean defaultInputScaler,
            boolean defaultOutputScaler
    ) {
        if (hasCustomLabel(label)) {
            return true;
        }
        return !defaultSplitMode
                || comparatorMode
                || !strongPower
                || inputSidesMask != com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK
                || outputSidesMask != com.exotria.createbrasswire.core.analog.RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK
                || !defaultInputScaler
                || !defaultOutputScaler;
    }

    /** An FX Emitter is preserved if labeled, bound to a Target, or modified from default dust particles. */
    public static boolean isFxEmitterStateful(
            String label,
            com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode mode,
            String particleId,
            int colorRgb,
            double rateHz,
            boolean hasBoundTarget
    ) {
        if (hasCustomLabel(label) || hasBoundTarget) {
            return true;
        }
        return (mode != null && mode != com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode.PARTICLES)
                || !com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_ID.equals(particleId)
                || (colorRgb & 0xFFFFFF) != com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_PARTICLE_RGB
                || Math.abs(rateHz - com.exotria.createbrasswire.core.fx.FxEmitterSpec.DEFAULT_RATE_HZ) > 1e-6;
    }

    /** A Vehicle Sensor is stateless unless labeled or switched away from default blocks/sec units. */
    public static boolean isVehicleSensorStateful(String label, boolean blocksPerSecond) {
        return hasCustomLabel(label) || !blocksPerSecond;
    }

    /**
     * A Black-Box Logger is preserved whenever it holds any recorded log entries (so recovered
     * flight-recorder chips survive wrenching/breaking intact), a custom label, non-default
     * capacity, or customized Auto-Watch settings.
     */
    public static boolean isBlackBoxStateful(
            String label,
            int entryCount,
            int capacity,
            boolean autoWatchEnabled,
            String[] watchLabels,
            byte[] watchSeverities
    ) {
        if (hasCustomLabel(label) || entryCount > 0 || autoWatchEnabled) {
            return true;
        }
        if (capacity != com.exotria.createbrasswire.core.log.BlackBoxLogic.DEFAULT_CAPACITY) {
            return true;
        }
        if (watchLabels != null) {
            for (int i = 0; i < Math.min(watchLabels.length, com.exotria.createbrasswire.core.log.BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS); i++) {
                String def = com.exotria.createbrasswire.core.log.BlackBoxLogic.DEFAULT_WATCH_LABELS.get(i);
                if (!def.equals(com.exotria.createbrasswire.core.log.BlackBoxLogic.sanitizeWatchLabel(watchLabels[i], i))) {
                    return true;
                }
            }
        }
        if (watchSeverities != null) {
            for (int i = 0; i < Math.min(watchSeverities.length, com.exotria.createbrasswire.core.log.BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS); i++) {
                if (watchSeverities[i] != com.exotria.createbrasswire.core.log.BlackBoxLogic.DEFAULT_WATCH_SEVERITY) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A Pod / Seat Controller is preserved if labeled, linked, or tuned away from defaults. */
    public static boolean isPodControllerStateful(
            String label,
            boolean hasLink,
            boolean shiftDoubleTapProtect,
            double aimRange
    ) {
        if (hasCustomLabel(label) || hasLink || !shiftDoubleTapProtect) {
            return true;
        }
        return Math.abs(aimRange - com.exotria.createbrasswire.core.seat.PodControllerLogic.DEFAULT_AIM_RANGE) > 1e-6;
    }

    /** A Create machine bridge chip is preserved if labeled or explicitly linked to a remote offset. */
    public static boolean isCreateMachineBridgeStateful(String label, boolean hasExplicitLink) {
        return hasCustomLabel(label) || hasExplicitLink;
    }
}

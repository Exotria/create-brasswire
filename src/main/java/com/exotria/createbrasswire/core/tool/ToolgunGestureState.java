package com.exotria.createbrasswire.core.tool;

/**
 * Pure-Java Hold vs. Quick-Tap state machine for the Toolgun's {@code Shift + Right-click} gesture.
 *
 * <p>Timing contract (zero custom keybinds):
 * <ul>
 *     <li>Pressing {@code Shift + Right-click} starts a gesture in {@link Phase#PRESSING}.</li>
 *     <li>Releasing before {@link #holdThresholdMs} fires {@link Outcome#QUICK_TAP} (opens the
 *         active mode's configuration UI / Chip Browser).</li>
 *     <li>Holding for at least {@link #holdThresholdMs} fires {@link Outcome#OPEN_RADIAL_WHEEL}
 *         and enters {@link Phase#WHEEL_OPEN}; releasing while open fires {@link Outcome#COMMIT_WHEEL}.</li>
 * </ul>
 */
public final class ToolgunGestureState {

    public static final long DEFAULT_HOLD_THRESHOLD_MS = 180L;

    public enum Phase {
        IDLE,
        PRESSING,
        WHEEL_OPEN
    }

    public enum Outcome {
        NONE,
        QUICK_TAP,
        OPEN_RADIAL_WHEEL,
        COMMIT_WHEEL
    }

    private final long holdThresholdMs;
    private Phase phase = Phase.IDLE;
    private long pressStartMs = 0L;

    public ToolgunGestureState() {
        this(DEFAULT_HOLD_THRESHOLD_MS);
    }

    public ToolgunGestureState(long holdThresholdMs) {
        this.holdThresholdMs = Math.max(40L, holdThresholdMs);
    }

    public Phase phase() {
        return phase;
    }

    public long holdThresholdMs() {
        return holdThresholdMs;
    }

    /**
     * Begins tracking a {@code Shift + Right-click} press if currently {@link Phase#IDLE}.
     *
     * @return {@code true} if a new press began; {@code false} if already active
     */
    public boolean beginPress(long nowMs) {
        if (phase != Phase.IDLE) {
            return false;
        }
        phase = Phase.PRESSING;
        pressStartMs = nowMs;
        return true;
    }

    /**
     * Advances the gesture state given the current monotonic clock and whether the Use button is
     * still physically held down.
     */
    public Outcome update(long nowMs, boolean useKeyStillDown) {
        if (phase == Phase.IDLE) {
            return Outcome.NONE;
        }
        if (phase == Phase.PRESSING) {
            if (!useKeyStillDown) {
                phase = Phase.IDLE;
                return Outcome.QUICK_TAP;
            }
            if (nowMs - pressStartMs >= holdThresholdMs) {
                phase = Phase.WHEEL_OPEN;
                return Outcome.OPEN_RADIAL_WHEEL;
            }
            return Outcome.NONE;
        }
        // Phase.WHEEL_OPEN
        if (!useKeyStillDown) {
            phase = Phase.IDLE;
            return Outcome.COMMIT_WHEEL;
        }
        return Outcome.NONE;
    }

    /**
     * Returns normalized {@code [0.0, 1.0]} hold progress while in {@link Phase#PRESSING}, or
     * {@code 0.0} otherwise. Used to render a subtle crosshair hold ring before the wheel opens.
     */
    public float holdProgress(long nowMs) {
        if (phase != Phase.PRESSING) {
            return 0.0f;
        }
        long elapsed = Math.max(0L, nowMs - pressStartMs);
        return Math.min(1.0f, (float) elapsed / (float) holdThresholdMs);
    }

    /** Resets cleanly back to {@link Phase#IDLE} (e.g., on Esc cancel, tool unequip, or disconnect). */
    public void cancel() {
        phase = Phase.IDLE;
        pressStartMs = 0L;
    }
}

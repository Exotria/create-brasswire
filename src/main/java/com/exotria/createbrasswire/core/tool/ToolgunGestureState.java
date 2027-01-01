package com.exotria.createbrasswire.core.tool;

/**
 * Pure-Java Short-Press vs. Long-Press state machine for the Toolgun's {@code Shift + Right-click}
 * gesture.
 *
 * <p>Timing contract (zero custom keybinds):
 * <ul>
 *     <li>Pressing {@code Shift + Right-click} starts a gesture in {@link Phase#PRESSING}.</li>
 *     <li>Releasing before {@link #holdThresholdMs} fires {@link Outcome#OPEN_RADIAL_WHEEL}
 *         (short-press opens the condensed 6-sector Radial Wheel with Settings &amp; Chip Browser tabs).</li>
 *     <li>Holding for at least {@link #holdThresholdMs} enters {@link Phase#LONG_HELD} and fires
 *         {@link Outcome#LONG_PRESS_UNUSED} (reserved for a future long-press action), then resets
 *         cleanly on release without opening the wheel.</li>
 * </ul>
 */
public final class ToolgunGestureState {

    public static final long DEFAULT_HOLD_THRESHOLD_MS = 220L;

    public enum Phase {
        IDLE,
        PRESSING,
        LONG_HELD
    }

    public enum Outcome {
        NONE,
        OPEN_RADIAL_WHEEL,
        LONG_PRESS_UNUSED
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
                return Outcome.OPEN_RADIAL_WHEEL;
            }
            if (nowMs - pressStartMs >= holdThresholdMs) {
                phase = Phase.LONG_HELD;
                return Outcome.LONG_PRESS_UNUSED;
            }
            return Outcome.NONE;
        }
        // Phase.LONG_HELD: long-press is currently unused; wait cleanly for release
        if (!useKeyStillDown) {
            phase = Phase.IDLE;
        }
        return Outcome.NONE;
    }

    /** Returns normalized {@code [0.0, 1.0]} hold progress while pressing, or {@code 0.0} otherwise. */
    public float holdProgress(long nowMs) {
        if (phase != Phase.PRESSING) {
            return 0.0f;
        }
        long elapsed = Math.max(0L, nowMs - pressStartMs);
        return Math.min(1.0f, (float) elapsed / (float) holdThresholdMs);
    }

    /** Resets cleanly back to {@link Phase#IDLE}. */
    public void cancel() {
        phase = Phase.IDLE;
        pressStartMs = 0L;
    }
}

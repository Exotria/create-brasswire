package com.exotria.createbrasswire.core.logistics;

import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Pure-Java decision logic and rate-limiting state machine for the {@code Wired Filter Coupler}
 * ({@code chip:filter_coupler}).
 *
 * <p>Keeps filter updates bounded to {@code <= 4 Hz} ({@value #MIN_WRITE_INTERVAL_TICKS} ticks),
 * suppresses redundant writes when the active {@link MatchSpec} is unchanged, and guarantees that
 * the target's original manual filter is captured before the first override and safely restored
 * whenever {@code Enable} drops, the {@code Filter} wire clears, or the coupler is removed.
 */
public final class FilterCouplerLogic {

    /** Minimum ticks between consecutive mutations on a Create FilteringBehaviour (20 / 5 = 4 Hz). */
    public static final int MIN_WRITE_INTERVAL_TICKS = 5;

    /** Steady-state poll interval (ticks) for observing manual filter changes on the target. */
    public static final int POLL_INTERVAL_TICKS = 10;

    public enum Action {
        NO_OP,
        DEFER_RATE_LIMITED,
        APPLY_OVERRIDE,
        RESTORE_ORIGINAL
    }

    public record TransitionPlan(Action action, boolean captureOriginalBeforeApply) {
        public static final TransitionPlan NONE = new TransitionPlan(Action.NO_OP, false);
        public static final TransitionPlan DEFER = new TransitionPlan(Action.DEFER_RATE_LIMITED, false);
        public static final TransitionPlan RESTORE = new TransitionPlan(Action.RESTORE_ORIGINAL, false);
    }

    private FilterCouplerLogic() {}

    /**
     * Extracts a normalized {@link MatchSpec} from a wired {@code Filter} input. Accepts native
     * {@link WireValue.ItemFilterValue} directly or parses a string wire (e.g. {@code minecraft:iron_ingot}
     * or {@code #c:ingots/iron}). Returns {@link MatchSpec#EMPTY} for blank or non-filter signals.
     */
    public static MatchSpec parseFilterInput(WireValue value) {
        if (value == null) {
            return MatchSpec.EMPTY;
        }
        if (value instanceof WireValue.ItemFilterValue f) {
            return f.spec() == null ? MatchSpec.EMPTY : f.spec();
        }
        if (value instanceof WireValue.StringValue s) {
            String raw = s.value();
            if (raw == null || raw.isBlank()) {
                return MatchSpec.EMPTY;
            }
            return MatchSpec.parse(WireValue.truncateString(raw.trim(), 128));
        }
        return MatchSpec.EMPTY;
    }

    /**
     * Plans the next filter transition for a linked Create {@code FilteringBehaviour}.
     *
     * @param enabled          true when the {@code Enable} input is truthy
     * @param wiredSpec        parsed {@link MatchSpec} on the {@code Filter} input ({@link MatchSpec#EMPTY} if unwired/blank)
     * @param hasActiveOverride true when the coupler currently owns a live override on the target
     * @param lastAppliedSpec  last {@link MatchSpec} written by this coupler
     * @param lastWriteTick    game tick of the previous write ({@link Long#MIN_VALUE} if never written)
     * @param nowTick          current server game tick
     * @param forceImmediate   true on block/chip removal or target change to bypass rate limiting for safe restore
     */
    public static TransitionPlan planTransition(
            boolean enabled,
            MatchSpec wiredSpec,
            boolean hasActiveOverride,
            MatchSpec lastAppliedSpec,
            long lastWriteTick,
            long nowTick,
            boolean forceImmediate
    ) {
        MatchSpec desired = (enabled && wiredSpec != null) ? wiredSpec : MatchSpec.EMPTY;
        MatchSpec applied = lastAppliedSpec == null ? MatchSpec.EMPTY : lastAppliedSpec;
        boolean rateReady = forceImmediate
                || lastWriteTick == Long.MIN_VALUE
                || (nowTick - lastWriteTick) >= MIN_WRITE_INTERVAL_TICKS;

        if (desired.isEmpty()) {
            if (!hasActiveOverride) {
                return TransitionPlan.NONE;
            }
            return rateReady ? TransitionPlan.RESTORE : TransitionPlan.DEFER;
        }

        if (hasActiveOverride && desired.equals(applied)) {
            return TransitionPlan.NONE;
        }
        if (!rateReady) {
            return TransitionPlan.DEFER;
        }
        return new TransitionPlan(Action.APPLY_OVERRIDE, !hasActiveOverride);
    }

    /** Formats a compact human-readable label for Jade / chat inspection. */
    public static String formatFilterSummary(MatchSpec spec) {
        if (spec == null || spec.isEmpty()) {
            return "<empty>";
        }
        return spec.toSpecString();
    }
}

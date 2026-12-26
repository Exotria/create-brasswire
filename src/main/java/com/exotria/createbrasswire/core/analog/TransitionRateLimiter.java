package com.exotria.createbrasswire.core.analog;

/**
 * Per-node cooldown limiter preventing fast wire oscillators from spamming Redstone neighbor updates.
 */
public final class TransitionRateLimiter {
    private long lastTransitionTick = Long.MIN_VALUE;
    private long lastBlockedTick = Long.MIN_VALUE;

    public boolean canTransition(long currentTick, int minIntervalTicks) {
        if (minIntervalTicks <= 0 || lastTransitionTick == Long.MIN_VALUE) {
            return true;
        }
        if (currentTick - lastTransitionTick >= minIntervalTicks) {
            return true;
        }
        lastBlockedTick = currentTick;
        return false;
    }

    public void recordTransition(long currentTick) {
        this.lastTransitionTick = currentTick;
    }

    /**
     * Returns true if a transition was rate-limited recently (within the last 20 ticks), for HUD diagnostics.
     */
    public boolean isRateLimited(long currentTick) {
        return lastBlockedTick != Long.MIN_VALUE && (currentTick - lastBlockedTick) <= 20;
    }

    public long getLastTransitionTick() {
        return lastTransitionTick;
    }

    public void reset() {
        lastTransitionTick = Long.MIN_VALUE;
        lastBlockedTick = Long.MIN_VALUE;
    }
}

package com.exotria.createbrasswire.core.graph;

import com.exotria.createbrasswire.core.port.GridPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Pure-Java scheduler consolidating two low-overhead tick patterns for a wire graph host:
 *
 * <ol>
 *     <li><b>Staggered periodic polling</b> ({@link #registerPoll(GridPos, int)}): spreads polling
 *     sensors/bridges across {@code [0, intervalTicks - 1]} using a deterministic 3D coordinate
 *     hash so large bases never hit a thundering-herd spike on {@code tick % interval == 0}.</li>
 *     <li><b>Event-driven active ticks</b> ({@link #requestActiveTick(GridPos)}): runs transient
 *     countdowns/flushes (momentary buttons, rate-limited transitions, 1-tick pulses) and lets
 *     idle blocks sleep at {@code 0} CPU cost the moment their predicate returns {@code false}.</li>
 * </ol>
 */
public final class StaggeredPollScheduler {

    private record PollEntry(int intervalTicks, int phase) {}

    private final Map<GridPos, PollEntry> pollEntries = new LinkedHashMap<>();
    private final LinkedHashSet<GridPos> activeTicks = new LinkedHashSet<>();

    /**
     * Registers or updates a periodic staggered poll for {@code pos}.
     *
     * @param pos           block position to poll
     * @param intervalTicks poll interval in server ticks (clamped to {@code >= 1})
     */
    public void registerPoll(GridPos pos, int intervalTicks) {
        Objects.requireNonNull(pos, "pos");
        int interval = Math.max(1, intervalTicks);
        int phase = interval == 1 ? 0 : Math.floorMod(mixPositionHash(pos), interval);
        pollEntries.put(pos, new PollEntry(interval, phase));
    }

    /**
     * Removes {@code pos} from periodic polling.
     */
    public void unregisterPoll(GridPos pos) {
        if (pos != null) {
            pollEntries.remove(pos);
        }
    }

    /**
     * Requests that {@code pos} receive active-tick callbacks starting on the next host tick until
     * its handler returns {@code false}.
     */
    public void requestActiveTick(GridPos pos) {
        Objects.requireNonNull(pos, "pos");
        activeTicks.add(pos);
    }

    /**
     * Cancels any pending active-tick callback for {@code pos}.
     */
    public void cancelActiveTick(GridPos pos) {
        if (pos != null) {
            activeTicks.remove(pos);
        }
    }

    /**
     * Removes {@code pos} from both periodic polling and active-tick queues.
     */
    public void removeAll(GridPos pos) {
        unregisterPoll(pos);
        cancelActiveTick(pos);
    }

    /**
     * Invokes {@code consumer} for every registered polling position whose staggered phase falls
     * on {@code currentTick}. Safe against re-entrant register/unregister calls inside the callback.
     *
     * @return number of positions polled on this tick
     */
    public int collectDuePolls(long currentTick, Consumer<GridPos> consumer) {
        Objects.requireNonNull(consumer, "consumer");
        if (pollEntries.isEmpty()) {
            return 0;
        }
        List<GridPos> due = null;
        for (Map.Entry<GridPos, PollEntry> entry : pollEntries.entrySet()) {
            PollEntry pe = entry.getValue();
            if (pe.intervalTicks() == 1 || Math.floorMod(currentTick - pe.phase(), pe.intervalTicks()) == 0) {
                if (due == null) {
                    due = new ArrayList<>();
                }
                due.add(entry.getKey());
            }
        }
        if (due == null) {
            return 0;
        }
        for (GridPos pos : due) {
            // Re-check in case an earlier callback unregistered this position
            if (pollEntries.containsKey(pos)) {
                consumer.accept(pos);
            }
        }
        return due.size();
    }

    /**
     * Drains all currently active wake-up positions, keeping only those whose callback returns
     * {@code true} (still active) for the next tick. Safe against re-entrant {@link #requestActiveTick}
     * or {@link #cancelActiveTick} calls inside the callback.
     *
     * @return number of active positions ticked on this pass
     */
    public int drainActiveTicks(Predicate<GridPos> tickAndContinue) {
        Objects.requireNonNull(tickAndContinue, "tickAndContinue");
        if (activeTicks.isEmpty()) {
            return 0;
        }
        List<GridPos> snapshot = new ArrayList<>(activeTicks);
        activeTicks.clear();
        for (GridPos pos : snapshot) {
            if (tickAndContinue.test(pos)) {
                activeTicks.add(pos);
            }
        }
        return snapshot.size();
    }

    public int getRegisteredPollCount() {
        return pollEntries.size();
    }

    public int getActiveTickCount() {
        return activeTicks.size();
    }

    public boolean isPolling(GridPos pos) {
        return pos != null && pollEntries.containsKey(pos);
    }

    /** Returns the registered poll interval in ticks for {@code pos}, or {@code 0} if not polled. */
    public int getPollInterval(GridPos pos) {
        if (pos == null) {
            return 0;
        }
        PollEntry pe = pollEntries.get(pos);
        return pe != null ? pe.intervalTicks() : 0;
    }

    public boolean isActiveTicking(GridPos pos) {
        return pos != null && activeTicks.contains(pos);
    }

    /**
     * Deterministic 3D integer avalanche hash (Murmur3-style finalizer) so adjacent blocks spread
     * evenly across staggered poll buckets rather than bunching on one tick.
     */
    public static int mixPositionHash(GridPos pos) {
        int h = pos.x() * 0x9E3779B1;
        h ^= Integer.rotateLeft(pos.y() * 0x85EBCA77, 13);
        h ^= Integer.rotateLeft(pos.z() * 0xC2B2AE3D, 17);
        h ^= (h >>> 16);
        h *= 0x85EBCA6B;
        h ^= (h >>> 13);
        h *= 0xC2B2AE35;
        h ^= (h >>> 16);
        return h;
    }
}

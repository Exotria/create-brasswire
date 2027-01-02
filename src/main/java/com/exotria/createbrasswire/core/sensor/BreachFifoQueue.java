package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure-Java bounded FIFO queue for {@code Hull / Perimeter Breach Detector} ({@code chip:breach_detector}).
 *
 * <p>Stores up to {@link #DEFAULT_CAPACITY} unique breached block positions in encounter order so
 * multi-block explosions do not overwrite {@code BreachPos}. Deduplicates by integer block cell
 * ({@code floor(x), floor(y), floor(z)}) and rejects overflow past capacity so the active queue head
 * never shifts out from under a slewing {@code Wired Articulated Arm} mid-repair.
 */
public final class BreachFifoQueue {

    public static final int DEFAULT_CAPACITY = 32;

    private final int capacity;
    private final ArrayDeque<Vec3d> entries;
    private final Set<GridPos> activeCells;
    private boolean prevResetHigh = false;
    private boolean prevPopNextHigh = false;

    public BreachFifoQueue() {
        this(DEFAULT_CAPACITY);
    }

    public BreachFifoQueue(int capacity) {
        this.capacity = Math.max(1, capacity);
        this.entries = new ArrayDeque<>(this.capacity);
        this.activeCells = new HashSet<>(this.capacity * 2);
    }

    public int capacity() {
        return capacity;
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public Vec3d headOrZero() {
        Vec3d head = entries.peekFirst();
        return head != null ? head : Vec3d.ZERO;
    }

    public List<Vec3d> snapshot() {
        return new ArrayList<>(entries);
    }

    public boolean isPrevResetHigh() {
        return prevResetHigh;
    }

    public boolean isPrevPopNextHigh() {
        return prevPopNextHigh;
    }

    public void setEdgeState(boolean prevResetHigh, boolean prevPopNextHigh) {
        this.prevResetHigh = prevResetHigh;
        this.prevPopNextHigh = prevPopNextHigh;
    }

    /**
     * Enqueues {@code pos} if finite, below capacity, and not already queued for the same block cell.
     *
     * @return {@code true} if newly added to the queue
     */
    public boolean enqueue(Vec3d pos) {
        if (pos == null
                || !Double.isFinite(pos.x())
                || !Double.isFinite(pos.y())
                || !Double.isFinite(pos.z())
                || entries.size() >= capacity) {
            return false;
        }
        GridPos cell = cellOf(pos);
        if (!activeCells.add(cell)) {
            return false;
        }
        entries.addLast(pos);
        return true;
    }

    /**
     * Enqueues each position in {@code positions} in encounter order up to capacity.
     *
     * @return number of newly queued entries
     */
    public int enqueueAll(Iterable<Vec3d> positions) {
        if (positions == null) {
            return 0;
        }
        int added = 0;
        for (Vec3d pos : positions) {
            if (entries.size() >= capacity) {
                break;
            }
            if (enqueue(pos)) {
                added++;
            }
        }
        return added;
    }

    /**
     * Advances to the next queued breach by removing the current head.
     *
     * @return {@code true} if a head entry was removed
     */
    public boolean popNext() {
        Vec3d removed = entries.pollFirst();
        if (removed == null) {
            return false;
        }
        activeCells.remove(cellOf(removed));
        return true;
    }

    /**
     * Clears the entire queue.
     *
     * @return {@code true} if the queue was non-empty prior to clearing
     */
    public boolean clear() {
        if (entries.isEmpty()) {
            return false;
        }
        entries.clear();
        activeCells.clear();
        return true;
    }

    /**
     * Evaluates rising-edge {@code Reset} (priority) and {@code [Adv] PopNext} signals.
     *
     * @return {@code true} if queue state mutated
     */
    public boolean evaluateSignals(boolean resetHigh, boolean popNextHigh) {
        boolean risingReset = resetHigh && !prevResetHigh;
        boolean risingPop = popNextHigh && !prevPopNextHigh;
        prevResetHigh = resetHigh;
        prevPopNextHigh = popNextHigh;

        if (risingReset) {
            return clear();
        }
        if (risingPop) {
            return popNext();
        }
        return false;
    }

    private static GridPos cellOf(Vec3d pos) {
        return new GridPos(
                (int) Math.floor(pos.x()),
                (int) Math.floor(pos.y()),
                (int) Math.floor(pos.z())
        );
    }
}

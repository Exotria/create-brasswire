package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.graph.StaggeredPollScheduler;
import com.exotria.createbrasswire.core.port.GridPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StaggeredPollSchedulerTest {

    @Test
    void idleSchedulerPerformsZeroWork() {
        StaggeredPollScheduler scheduler = new StaggeredPollScheduler();
        List<GridPos> seen = new ArrayList<>();
        assertEquals(0, scheduler.collectDuePolls(100L, seen::add));
        assertEquals(0, scheduler.drainActiveTicks(pos -> {
            seen.add(pos);
            return false;
        }));
        assertTrue(seen.isEmpty());
    }

    @Test
    void staggeredPollingSpreadsAdjacentBlocksAcrossIntervalAndFiresOncePerCycle() {
        StaggeredPollScheduler scheduler = new StaggeredPollScheduler();
        int interval = 20;
        List<GridPos> positions = new ArrayList<>();
        for (int x = 0; x < 40; x++) {
            GridPos p = new GridPos(x, 64, 0);
            positions.add(p);
            scheduler.registerPoll(p, interval);
        }

        Map<GridPos, Integer> fireCounts = new HashMap<>();
        int maxOnSingleTick = 0;
        for (long tick = 0; tick < interval; tick++) {
            List<GridPos> dueThisTick = new ArrayList<>();
            scheduler.collectDuePolls(tick, dueThisTick::add);
            maxOnSingleTick = Math.max(maxOnSingleTick, dueThisTick.size());
            for (GridPos p : dueThisTick) {
                fireCounts.merge(p, 1, Integer::sum);
            }
        }

        // Every block fired exactly once over one full 20-tick cycle
        assertEquals(40, fireCounts.size());
        for (GridPos p : positions) {
            assertEquals(1, fireCounts.getOrDefault(p, 0));
        }
        // Staggering prevents all 40 blocks from firing on the same tick
        assertTrue(maxOnSingleTick < 15, "Expected polls to spread across ticks, max was " + maxOnSingleTick);
    }

    @Test
    void pollSupportsEveryTickIntervalAndSafeReEntrantUnregister() {
        StaggeredPollScheduler scheduler = new StaggeredPollScheduler();
        GridPos p1 = new GridPos(1, 64, 1);
        GridPos p2 = new GridPos(2, 64, 1);
        scheduler.registerPoll(p1, 1);
        scheduler.registerPoll(p2, 1);

        List<GridPos> polled = new ArrayList<>();
        scheduler.collectDuePolls(10L, pos -> {
            polled.add(pos);
            if (pos.equals(p1)) {
                scheduler.unregisterPoll(p2);
            }
        });

        assertEquals(List.of(p1), polled);
        assertEquals(1, scheduler.getRegisteredPollCount());
        assertFalse(scheduler.isPolling(p2));
    }

    @Test
    void activeTicksRunUntilPredicateReturnsFalseThenSleepAtZeroCost() {
        StaggeredPollScheduler scheduler = new StaggeredPollScheduler();
        GridPos btn = new GridPos(5, 64, 5);
        Map<GridPos, Integer> remaining = new HashMap<>();
        remaining.put(btn, 3);

        scheduler.requestActiveTick(btn);
        assertEquals(1, scheduler.getActiveTickCount());

        // Tick 1: 3 -> 2 (stays active)
        assertEquals(1, scheduler.drainActiveTicks(pos -> {
            int r = remaining.merge(pos, -1, Integer::sum);
            return r > 0;
        }));
        assertTrue(scheduler.isActiveTicking(btn));

        // Tick 2: 2 -> 1 (stays active)
        assertEquals(1, scheduler.drainActiveTicks(pos -> {
            int r = remaining.merge(pos, -1, Integer::sum);
            return r > 0;
        }));
        assertTrue(scheduler.isActiveTicking(btn));

        // Tick 3: 1 -> 0 (goes back to sleep!)
        assertEquals(1, scheduler.drainActiveTicks(pos -> {
            int r = remaining.merge(pos, -1, Integer::sum);
            return r > 0;
        }));
        assertFalse(scheduler.isActiveTicking(btn));
        assertEquals(0, scheduler.getActiveTickCount());

        // Tick 4: 0 CPU cost
        assertEquals(0, scheduler.drainActiveTicks(pos -> true));
    }

    @Test
    void activeTickCallbackCanSafelyScheduleAnotherPositionMidDrain() {
        StaggeredPollScheduler scheduler = new StaggeredPollScheduler();
        GridPos first = new GridPos(0, 64, 0);
        GridPos second = new GridPos(1, 64, 0);
        scheduler.requestActiveTick(first);

        List<GridPos> order = new ArrayList<>();
        scheduler.drainActiveTicks(pos -> {
            order.add(pos);
            if (pos.equals(first)) {
                scheduler.requestActiveTick(second);
            }
            return false;
        });

        assertEquals(List.of(first), order);
        assertFalse(scheduler.isActiveTicking(first));
        assertTrue(scheduler.isActiveTicking(second));

        scheduler.drainActiveTicks(pos -> {
            order.add(pos);
            return false;
        });
        assertEquals(List.of(first, second), order);
        assertEquals(0, scheduler.getActiveTickCount());
    }
}

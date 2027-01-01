package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.log.BlackBoxLogic;
import com.exotria.createbrasswire.core.log.BlackBoxLogic.StepResult;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.value.LogBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlackBoxLogicTest {

    private static final String[] DEF_LABELS = BlackBoxLogic.DEFAULT_WATCH_LABELS.toArray(String[]::new);
    private static final byte[] DEF_SEVS = {
            LogBuffer.SEVERITY_WARN,
            LogBuffer.SEVERITY_WARN,
            LogBuffer.SEVERITY_WARN,
            LogBuffer.SEVERITY_WARN
    };

    @Test
    void manualTriggerLogsOnlyOnRisingEdgeAndClampsSeverity() {
        LogBuffer buf = LogBuffer.EMPTY;

        // First rising edge logs with blank message defaulting to "Event" and severity clamped to 2
        StepResult s1 = BlackBoxLogic.evaluateStep(
                buf, 32, 100L, true, false, "   ", 9.0, false, false,
                false, null, null, DEF_LABELS, DEF_SEVS);
        assertTrue(s1.appendedAny());
        assertFalse(s1.cleared());
        assertEquals(1, s1.buffer().size());
        assertEquals("Event", s1.buffer().latestMessage());
        assertEquals(LogBuffer.SEVERITY_CRIT, s1.buffer().latest().severity());
        assertTrue(s1.buffer().hasCrit());

        // Steady high does NOT re-log
        StepResult s2 = BlackBoxLogic.evaluateStep(
                s1.buffer(), 32, 101L, true, s1.nextPrevTrigger(), "Ignored", 0.0, false, s1.nextPrevClear(),
                false, null, null, DEF_LABELS, DEF_SEVS);
        assertFalse(s2.appendedAny());
        assertEquals(1, s2.buffer().size());

        // Falling edge then rising edge logs a second entry with clamped negative severity -> INFO
        StepResult s3 = BlackBoxLogic.evaluateStep(
                s2.buffer(), 32, 102L, false, s2.nextPrevTrigger(), "", 0.0, false, s2.nextPrevClear(),
                false, null, null, DEF_LABELS, DEF_SEVS);
        assertFalse(s3.appendedAny());

        StepResult s4 = BlackBoxLogic.evaluateStep(
                s3.buffer(), 32, 105L, true, s3.nextPrevTrigger(), "Nominal", -3.0, false, s3.nextPrevClear(),
                false, null, null, DEF_LABELS, DEF_SEVS);
        assertTrue(s4.appendedAny());
        assertEquals(2, s4.buffer().size());
        assertEquals("Nominal", s4.buffer().latestMessage());
        assertEquals(LogBuffer.SEVERITY_INFO, s4.buffer().latest().severity());
    }

    @Test
    void ringBufferEvictsOldestAndUpdatesHasCritWhenCritEvicted() {
        int cap = 8;
        LogBuffer buf = LogBuffer.EMPTY;
        buf = BlackBoxLogic.appendBounded(buf, cap, 1L, LogBuffer.SEVERITY_CRIT, "Early Crit");
        assertTrue(buf.hasCrit());

        for (int i = 2; i <= 12; i++) {
            buf = BlackBoxLogic.appendBounded(buf, cap, i, LogBuffer.SEVERITY_INFO, "Msg " + i);
        }

        assertEquals(cap, buf.size());
        assertEquals("Msg 5", buf.entries().get(0).message());
        assertEquals("Msg 12", buf.latestMessage());
        assertFalse(buf.hasCrit());

        assertEquals(8, BlackBoxLogic.clampCapacity(1));
        assertEquals(64, BlackBoxLogic.clampCapacity(200));
    }

    @Test
    void clearRisingEdgeWipesBufferAndDoesNotSpamSteadyHigh() {
        LogBuffer buf = BlackBoxLogic.appendBounded(LogBuffer.EMPTY, 32, 10L, LogBuffer.SEVERITY_WARN, "Warn");
        StepResult cleared = BlackBoxLogic.evaluateStep(
                buf, 32, 11L, false, false, "", 0.0, true, false,
                false, null, null, DEF_LABELS, DEF_SEVS);
        assertTrue(cleared.cleared());
        assertTrue(cleared.buffer().isEmpty());

        StepResult steadyClear = BlackBoxLogic.evaluateStep(
                cleared.buffer(), 32, 12L, false, false, "", 0.0, true, cleared.nextPrevClear(),
                false, null, null, DEF_LABELS, DEF_SEVS);
        assertFalse(steadyClear.cleared());
        assertTrue(steadyClear.buffer().isEmpty());
    }

    @Test
    void autoWatchCapturesIndependentSimultaneousFaultEdgesInOrder() {
        String[] labels = {"Overheat", "", "Low Water", "Overstress"};
        byte[] sevs = {
                LogBuffer.SEVERITY_CRIT,
                LogBuffer.SEVERITY_INFO,
                LogBuffer.SEVERITY_WARN,
                LogBuffer.SEVERITY_CRIT
        };

        boolean[] highs1 = {true, true, false, true};
        StepResult r1 = BlackBoxLogic.evaluateStep(
                LogBuffer.EMPTY, 32, 50L, false, false, "", 0.0, false, false,
                true, highs1, new boolean[4], labels, sevs);
        assertTrue(r1.appendedAny());
        assertEquals(3, r1.buffer().size());
        assertEquals("Overheat", r1.buffer().entries().get(0).message());
        assertEquals(LogBuffer.SEVERITY_CRIT, r1.buffer().entries().get(0).severity());
        assertEquals("Fault 2", r1.buffer().entries().get(1).message());
        assertEquals(LogBuffer.SEVERITY_INFO, r1.buffer().entries().get(1).severity());
        assertEquals("Overstress", r1.buffer().entries().get(2).message());
        assertTrue(r1.buffer().hasCrit());

        // Steady highs on channels 0,1,3 do not re-log; new rising edge on channel 2 logs "Low Water"
        boolean[] highs2 = {true, true, true, true};
        StepResult r2 = BlackBoxLogic.evaluateStep(
                r1.buffer(), 32, 51L, false, false, "", 0.0, false, false,
                true, highs2, r1.nextPrevFaults(), labels, sevs);
        assertTrue(r2.appendedAny());
        assertEquals(4, r2.buffer().size());
        assertEquals("Low Water", r2.buffer().latestMessage());
        assertEquals(LogBuffer.SEVERITY_WARN, r2.buffer().latest().severity());

        // Disabled Auto-Watch ignores fault edges even when high
        StepResult r3 = BlackBoxLogic.evaluateStep(
                LogBuffer.EMPTY, 32, 60L, false, false, "", 0.0, false, false,
                false, highs2, new boolean[4], labels, sevs);
        assertFalse(r3.appendedAny());
        assertTrue(r3.buffer().isEmpty());
    }

    @Test
    void portSchemasAndStatePolicyBehaveCorrectly() {
        assertEquals(9, BlackBoxLogic.portsFor(false).size());
        assertEquals(13, BlackBoxLogic.portsFor(true).size());
        assertTrue(BlackBoxLogic.portsFor(true).stream()
                .map(PortSpec::id)
                .anyMatch("Fault_4"::equals));
        assertEquals(PortDirection.OUTPUT, BlackBoxLogic.portsFor(false).stream()
                .filter(p -> p.id().equals("Log"))
                .findFirst().orElseThrow().direction());

        assertFalse(ChipStatePolicy.isBlackBoxStateful("", 0, 32, false, DEF_LABELS, DEF_SEVS));
        assertTrue(ChipStatePolicy.isBlackBoxStateful("Flight Rec", 0, 32, false, DEF_LABELS, DEF_SEVS));
        assertTrue(ChipStatePolicy.isBlackBoxStateful("", 1, 32, false, DEF_LABELS, DEF_SEVS));
        assertTrue(ChipStatePolicy.isBlackBoxStateful("", 0, 64, false, DEF_LABELS, DEF_SEVS));
        assertTrue(ChipStatePolicy.isBlackBoxStateful("", 0, 32, true, DEF_LABELS, DEF_SEVS));
        assertTrue(ChipStatePolicy.isBlackBoxStateful("", 0, 32, false, new String[]{"Alarm", "Fault 2", "Fault 3", "Fault 4"}, DEF_SEVS));
        assertTrue(ChipStatePolicy.isBlackBoxStateful("", 0, 32, false, DEF_LABELS, new byte[]{2, 1, 1, 1}));
    }

    @Test
    void viewerFiltersNewestFirstAndCyclesPresetsAndSeverities() {
        assertTrue(BlackBoxLogic.filterEntriesNewestFirst(null, 0).isEmpty());
        assertTrue(BlackBoxLogic.filterEntriesNewestFirst(LogBuffer.EMPTY, 0).isEmpty());

        LogBuffer buf = LogBuffer.EMPTY;
        buf = BlackBoxLogic.appendBounded(buf, 32, 10L, LogBuffer.SEVERITY_INFO, "Info 1");
        buf = BlackBoxLogic.appendBounded(buf, 32, 20L, LogBuffer.SEVERITY_WARN, "Warn 1");
        buf = BlackBoxLogic.appendBounded(buf, 32, 30L, LogBuffer.SEVERITY_CRIT, "Crit 1");
        buf = BlackBoxLogic.appendBounded(buf, 32, 40L, LogBuffer.SEVERITY_INFO, "Info 2");

        var all = BlackBoxLogic.filterEntriesNewestFirst(buf, LogBuffer.SEVERITY_INFO);
        assertEquals(4, all.size());
        assertEquals("Info 2", all.get(0).message());
        assertEquals("Info 1", all.get(3).message());

        var warnPlus = BlackBoxLogic.filterEntriesNewestFirst(buf, LogBuffer.SEVERITY_WARN);
        assertEquals(2, warnPlus.size());
        assertEquals("Crit 1", warnPlus.get(0).message());
        assertEquals("Warn 1", warnPlus.get(1).message());

        var critOnly = BlackBoxLogic.filterEntriesNewestFirst(buf, LogBuffer.SEVERITY_CRIT);
        assertEquals(1, critOnly.size());
        assertEquals("Crit 1", critOnly.get(0).message());

        assertEquals(16, BlackBoxLogic.nextCapacityPreset(8));
        assertEquals(32, BlackBoxLogic.nextCapacityPreset(16));
        assertEquals(48, BlackBoxLogic.nextCapacityPreset(32));
        assertEquals(64, BlackBoxLogic.nextCapacityPreset(48));
        assertEquals(16, BlackBoxLogic.nextCapacityPreset(64));

        assertEquals("INF", BlackBoxLogic.severityBadge(LogBuffer.SEVERITY_INFO));
        assertEquals("WRN", BlackBoxLogic.severityBadge(LogBuffer.SEVERITY_WARN));
        assertEquals("CRT", BlackBoxLogic.severityBadge(LogBuffer.SEVERITY_CRIT));
        assertEquals(LogBuffer.SEVERITY_WARN, BlackBoxLogic.nextSeverity(LogBuffer.SEVERITY_INFO));
        assertEquals(LogBuffer.SEVERITY_CRIT, BlackBoxLogic.nextSeverity(LogBuffer.SEVERITY_WARN));
        assertEquals(LogBuffer.SEVERITY_INFO, BlackBoxLogic.nextSeverity(LogBuffer.SEVERITY_CRIT));
    }
}

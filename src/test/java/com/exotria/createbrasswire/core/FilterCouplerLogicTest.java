package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.logistics.FilterCouplerLogic;
import com.exotria.createbrasswire.core.logistics.FilterCouplerLogic.Action;
import com.exotria.createbrasswire.core.logistics.FilterCouplerLogic.TransitionPlan;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FilterCouplerLogicTest {

    @Test
    void parseFilterInputAcceptsItemFilterAndStrings() {
        MatchSpec iron = MatchSpec.ofItem("minecraft:iron_ingot", 4);
        assertEquals(iron, FilterCouplerLogic.parseFilterInput(WireValue.ofItemFilter(iron)));

        MatchSpec tag = FilterCouplerLogic.parseFilterInput(WireValue.ofString("#c:ingots/iron"));
        assertTrue(tag.isTag());
        assertEquals("c:ingots/iron", tag.id());

        assertTrue(FilterCouplerLogic.parseFilterInput(WireValue.EMPTY_STRING).isEmpty());
        assertTrue(FilterCouplerLogic.parseFilterInput(WireValue.ZERO).isEmpty());
    }

    @Test
    void firstApplyCapturesOriginalAndSuppressesIdenticalRewrite() {
        MatchSpec iron = MatchSpec.ofItem("minecraft:iron_ingot");
        TransitionPlan first = FilterCouplerLogic.planTransition(
                true, iron, false, MatchSpec.EMPTY, Long.MIN_VALUE, 100L, false);
        assertEquals(Action.APPLY_OVERRIDE, first.action());
        assertTrue(first.captureOriginalBeforeApply());

        // Identical desired spec while override is active -> NO_OP
        TransitionPlan same = FilterCouplerLogic.planTransition(
                true, iron, true, iron, 100L, 101L, false);
        assertEquals(Action.NO_OP, same.action());
    }

    @Test
    void rapidFilterChangesAreRateLimitedTo4Hz() {
        MatchSpec iron = MatchSpec.ofItem("minecraft:iron_ingot");
        MatchSpec gold = MatchSpec.ofItem("minecraft:gold_ingot");

        // 2 ticks after previous write -> deferred
        TransitionPlan deferred = FilterCouplerLogic.planTransition(
                true, gold, true, iron, 100L, 102L, false);
        assertEquals(Action.DEFER_RATE_LIMITED, deferred.action());

        // 5 ticks after previous write -> allowed without re-capturing original
        TransitionPlan allowed = FilterCouplerLogic.planTransition(
                true, gold, true, iron, 100L, 105L, false);
        assertEquals(Action.APPLY_OVERRIDE, allowed.action());
        assertFalse(allowed.captureOriginalBeforeApply());
    }

    @Test
    void droppingEnableOrClearingWireRestoresOriginalSafely() {
        MatchSpec iron = MatchSpec.ofItem("minecraft:iron_ingot");

        // Disable while rate-limited -> defer unless forced
        TransitionPlan deferRestore = FilterCouplerLogic.planTransition(
                false, iron, true, iron, 100L, 102L, false);
        assertEquals(Action.DEFER_RATE_LIMITED, deferRestore.action());

        // Force immediate (e.g. chip removed) -> restore immediately
        TransitionPlan forcedRestore = FilterCouplerLogic.planTransition(
                false, iron, true, iron, 100L, 102L, true);
        assertEquals(Action.RESTORE_ORIGINAL, forcedRestore.action());

        // Cleared wire after cooldown -> restore
        TransitionPlan normalRestore = FilterCouplerLogic.planTransition(
                true, MatchSpec.EMPTY, true, iron, 100L, 105L, false);
        assertEquals(Action.RESTORE_ORIGINAL, normalRestore.action());

        // Already restored -> NO_OP
        TransitionPlan idle = FilterCouplerLogic.planTransition(
                false, MatchSpec.EMPTY, false, MatchSpec.EMPTY, 105L, 110L, false);
        assertEquals(Action.NO_OP, idle.action());
    }
}

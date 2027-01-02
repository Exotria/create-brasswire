package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.ic.BrassIcEngine;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.IcBlueprint;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.IcNode;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.IcWire;
import com.exotria.createbrasswire.core.ic.BrassIcEngine.ValidationResult;
import com.exotria.createbrasswire.core.ic.PrecisionEtcherLogic;
import com.exotria.createbrasswire.core.ic.PrecisionEtcherLogic.EtchStep;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PrecisionEtcherAndBrassIcTest {

    @Test
    void precisionEtcherModelsSurgeWarningPureFieldBonusAndOverclockRejects() {
        EtchStep clean = PrecisionEtcherLogic.evaluateStep(0.0, 0.98, 0.0);
        assertEquals(PrecisionEtcherLogic.BASE_SU_LOAD, clean.incomingSurgeSu(), 1e-4);
        assertFalse(clean.stalled());
        assertTrue(clean.pureFieldBonus());
        assertEquals(0.0, clean.rejectProbability(), 0.02);

        EtchStep overclocked = PrecisionEtcherLogic.evaluateStep(1.0, 0.70, 0.1);
        assertEquals(PrecisionEtcherLogic.MAX_OVERCLOCK_SU_LOAD, overclocked.incomingSurgeSu(), 1e-4);
        assertTrue(overclocked.speedMultiplier() > clean.speedMultiplier());
        assertTrue(overclocked.rejectProbability() > 0.2);
        assertFalse(overclocked.pureFieldBonus());

        EtchStep severeDrift = PrecisionEtcherLogic.evaluateStep(0.8, 0.1, 0.9);
        assertTrue(severeDrift.stalled());
        assertEquals(0.0, severeDrift.speedMultiplier(), 1e-6);
    }

    @Test
    void brassIcEvaluatesMultiGateSubCircuitAndSleepsAtZeroCpuWhenDisabled() {
        Map<String, GateState> states = new LinkedHashMap<>();
        Map<String, WireValue> out = BrassIcEngine.evaluate(
                IcBlueprint.DEFAULT_PASSTHROUGH, true, 10L,
                Map.of("In_1", WireValue.ofNumber(12.0), "In_2", WireValue.ofNumber(5.0)), states);
        assertEquals(60.0, out.get("Out_1").asNumber(), 1e-4);

        // Clamps above 100
        Map<String, WireValue> clamped = BrassIcEngine.evaluate(
                IcBlueprint.DEFAULT_PASSTHROUGH, true, 11L,
                Map.of("In_1", WireValue.ofNumber(50.0), "In_2", WireValue.ofNumber(4.0)), states);
        assertEquals(100.0, clamped.get("Out_1").asNumber(), 1e-4);

        // Master Enable=0 returns empty immediately without mutating state
        Map<String, WireValue> disabled = BrassIcEngine.evaluate(
                IcBlueprint.DEFAULT_PASSTHROUGH, false, 12L,
                Map.of("In_1", WireValue.ofNumber(10.0), "In_2", WireValue.ofNumber(2.0)), states);
        assertTrue(disabled.isEmpty());
    }

    @Test
    void brassIcAllowsNestingUpToDepth3AndRejectsDepth4OrExcessNodes() {
        // Depth 1: adds 10
        IcBlueprint d1 = new IcBlueprint(
                "Add10", List.of("In_1"), List.of("Out_1"),
                List.of(IcNode.gate("g0", "add", Map.of("B", WireValue.ofNumber(10.0)))),
                List.of(new IcWire("$IN", "In_1", "g0", "A"), new IcWire("g0", "Out", "$OUT", "Out_1"))
        );
        // Depth 2: wraps d1 and multiplies by 2
        IcBlueprint d2 = new IcBlueprint(
                "Wrap2", List.of("In_1"), List.of("Out_1"),
                List.of(
                        IcNode.nested("c1", d1, Map.of()),
                        IcNode.gate("g1", "multiply", Map.of("B", WireValue.ofNumber(2.0)))
                ),
                List.of(
                        new IcWire("$IN", "In_1", "c1", "In_1"),
                        new IcWire("c1", "Out_1", "g1", "A"),
                        new IcWire("g1", "Out", "$OUT", "Out_1")
                )
        );
        // Depth 3: wraps d2 and adds 1 -> ((x + 10) * 2) + 1
        IcBlueprint d3 = new IcBlueprint(
                "Wrap3", List.of("In_1"), List.of("Out_1"),
                List.of(
                        IcNode.nested("c2", d2, Map.of()),
                        IcNode.gate("g2", "add", Map.of("B", WireValue.ofNumber(1.0)))
                ),
                List.of(
                        new IcWire("$IN", "In_1", "c2", "In_1"),
                        new IcWire("c2", "Out_1", "g2", "A"),
                        new IcWire("g2", "Out", "$OUT", "Out_1")
                )
        );

        ValidationResult v3 = BrassIcEngine.validate(d3);
        assertTrue(v3.valid(), "Depth 3 must be accepted: " + v3.error());
        assertEquals(3, v3.nestingDepth());
        assertEquals(3, v3.flattenedNodes());

        Map<String, WireValue> eval3 = BrassIcEngine.evaluate(
                d3, true, 1L, Map.of("In_1", WireValue.ofNumber(5.0)), new LinkedHashMap<>());
        assertEquals(31.0, eval3.get("Out_1").asNumber(), 1e-4);

        // Depth 4 MUST be rejected!
        IcBlueprint d4 = new IcBlueprint(
                "TooDeep", List.of("In_1"), List.of("Out_1"),
                List.of(IcNode.nested("c3", d3, Map.of())),
                List.of(new IcWire("$IN", "In_1", "c3", "In_1"), new IcWire("c3", "Out_1", "$OUT", "Out_1"))
        );
        ValidationResult v4 = BrassIcEngine.validate(d4);
        assertFalse(v4.valid());
        assertTrue(v4.error().contains("Nesting depth"));

        // > 32 flattened nodes MUST be rejected!
        List<IcNode> manyNodes = new ArrayList<>();
        for (int i = 0; i < 33; i++) {
            manyNodes.add(IcNode.gate("n" + i, "add", Map.of()));
        }
        IcBlueprint bloated = new IcBlueprint("Bloated", List.of(), List.of(), manyNodes, List.of());
        ValidationResult vBloated = BrassIcEngine.validate(bloated);
        assertFalse(vBloated.valid());
        assertTrue(vBloated.error().contains("Flattened internal node count"));
    }
}

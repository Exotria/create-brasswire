package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.tool.PortPickerModel;
import com.exotria.createbrasswire.core.tool.PulseCatcher;
import com.exotria.createbrasswire.core.tool.ToolgunSpliceMath;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ToolgunQolPackTest {

    private static WireNode stubNode(List<PortSpec> ports, Map<String, WireConnection> wired) {
        return new WireNode() {
            @Override public List<PortSpec> getPorts() { return ports; }
            @Override public WireValue getOutputValue(String portId) { return WireValue.ZERO; }
            @Override public Map<String, WireConnection> getInputConnections() { return wired; }
            @Override public WireValue getCachedInputValue(String portId) { return WireValue.ZERO; }
            @Override public void setCachedInputValue(String portId, WireValue value) {}
            @Override public WireValue getConstantOverride(String portId) { return null; }
            @Override public boolean evaluate(WireEvaluationContext context) { return false; }
        };
    }

    @Test
    void pulseCatcherStretchesOneTickPulseAcrossFiveHzSnapshots() {
        PulseCatcher catcher = new PulseCatcher();

        // Steady 0 before pulse
        catcher.sample("out:Finished", WireValue.ZERO, 100);
        assertFalse(catcher.isPulsing("out:Finished", 100));
        assertEquals("0", catcher.formatWithPulse("out:Finished", WireValue.ZERO, 100));

        // 1-tick pulse fires on tick 101 and immediately drops back to 0 on tick 102
        catcher.sample("out:Finished", WireValue.ONE, 101);
        catcher.sample("out:Finished", WireValue.ZERO, 102);

        // Next 5 Hz snapshot at tick 104 STILL displays the stretched pulse!
        assertTrue(catcher.isPulsing("out:Finished", 104));
        assertEquals("1 ⚡", catcher.formatWithPulse("out:Finished", WireValue.ZERO, 104));

        // Still stretched at tick 111 (101 + 10)
        assertTrue(catcher.isPulsing("out:Finished", 111));
        assertEquals("1 ⚡", catcher.formatWithPulse("out:Finished", WireValue.ZERO, 111));

        // Expires cleanly at tick 112
        assertFalse(catcher.isPulsing("out:Finished", 112));
        assertEquals("0", catcher.formatWithPulse("out:Finished", WireValue.ZERO, 112));
    }

    @Test
    void pulseCatcherTextModeHandlesTraceNodeAndEdgeStrings() {
        PulseCatcher catcher = new PulseCatcher();
        catcher.sampleText("e:0", "0", 10);
        catcher.sampleText("e:0", "1", 11);
        catcher.sampleText("e:0", "0", 12);
        assertEquals("1 ⚡", catcher.formatTextWithPulse("e:0", "0", 15));
        assertEquals("0", catcher.formatTextWithPulse("e:0", "0", 25));

        assertFalse(PulseCatcher.isTruthyCompact("0"));
        assertFalse(PulseCatcher.isTruthyCompact("0.0"));
        assertFalse(PulseCatcher.isTruthyCompact(""));
        assertTrue(PulseCatcher.isTruthyCompact("1"));
        assertTrue(PulseCatcher.isTruthyCompact("ACTIVE"));
    }

    @Test
    void autoMatchPairsMatchingNamesWithTypeSafetyAndAdvancedFiltering() {
        WireNode source = stubNode(List.of(
                PortSpec.numberOutput("Pitch"),
                PortSpec.numberOutput("Yaw"),
                PortSpec.numberOutput("Roll"),
                PortSpec.stringOutput("Speed"), // deliberate type mismatch vs numeric Speed input
                PortSpec.numberOutput("ExtraAdv").asAdvanced()
        ), Map.of());

        WireNode receiver = stubNode(List.of(
                PortSpec.numberInput("pitch"),
                PortSpec.numberInput("Yaw"),
                PortSpec.numberInput("Roll"),
                PortSpec.numberInput("Speed"),
                PortSpec.numberInput("ExtraAdv").asAdvanced()
        ), Map.of());

        // Simple mode skips ExtraAdv and rejects String->Number Speed mismatch
        List<PortPickerModel.AutoMatchPair> simple = PortPickerModel.findAutoMatches(receiver, source, false);
        assertEquals(3, simple.size());
        assertEquals("pitch", simple.get(0).inputPortId());
        assertEquals("Pitch", simple.get(0).outputPortId());
        assertEquals("Yaw", simple.get(1).inputPortId());
        assertEquals("Roll", simple.get(2).inputPortId());

        // Advanced mode includes ExtraAdv
        List<PortPickerModel.AutoMatchPair> adv = PortPickerModel.findAutoMatches(receiver, source, true);
        assertEquals(4, adv.size());
        assertEquals("ExtraAdv", adv.get(3).inputPortId());
    }

    @Test
    void spliceMathDetectsSingleInOutGatesAndRejectsMultiChannelBlocks() {
        WireGateOp notGate = GateRegistry.get("not");
        WireNode notNode = stubNode(notGate.ports(), Map.of());
        ToolgunSpliceMath.SpliceCandidate notCand = ToolgunSpliceMath.findSplicePorts(notNode, PortType.NUMBER);
        assertNotNull(notCand);
        assertEquals("A", notCand.inputPortId());
        assertEquals("Out", notCand.outputPortId());

        WireGateOp blockerGate = GateRegistry.get("signal_blocker");
        WireNode blockerNode = stubNode(blockerGate.ports(), Map.of());
        ToolgunSpliceMath.SpliceCandidate strCand = ToolgunSpliceMath.findSplicePorts(blockerNode, PortType.STRING);
        assertNotNull(strCand);
        assertEquals("In", strCand.inputPortId());
        assertEquals("Out", strCand.outputPortId());

        // Priority Arbiter has 8 simple inputs -> rejected as too ambiguous for 1-click splice
        WireGateOp arbiter = GateRegistry.get("priority_arbiter");
        WireNode arbiterNode = stubNode(arbiter.ports(), Map.of());
        assertNull(ToolgunSpliceMath.findSplicePorts(arbiterNode, PortType.NUMBER));
    }

    @Test
    void autoMatchPairEncodingRoundTripsCleanly() {
        Map<String, String> pairs = new LinkedHashMap<>();
        pairs.put("Pitch", "Pitch");
        pairs.put("Yaw", "Yaw");
        pairs.put("Roll", "Roll");
        String encoded = ToolgunSpliceMath.encodeAutoMatchPairs(pairs);
        assertEquals("Pitch=Pitch,Yaw=Yaw,Roll=Roll", encoded);
        assertEquals(pairs, ToolgunSpliceMath.decodeAutoMatchPairs(encoded));
    }
}

package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.FormulaEvaluator;
import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.RichStringFormatter;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for {@link FormulaEvaluator} ("E2-Lite" Formula Gate) and
 * {@link RichStringFormatter} (upgraded Format Gate).
 */
class FormulaAndFormatTest {

    private static Map<String, WireValue> evalGate(String gateId, Map<String, WireValue> inputs) {
        WireGateOp op = GateRegistry.get(gateId);
        Map<String, WireValue> out = new LinkedHashMap<>();
        WireEvaluationContext wireCtx = new WireEvaluationContext() {
            @Override public long currentTick() { return 1L; }
            @Override public WireValue getInput(String inputPortId) {
                if (inputs.containsKey(inputPortId)) {
                    return inputs.get(inputPortId);
                }
                for (PortSpec spec : op.ports()) {
                    if (spec.id().equals(inputPortId)) {
                        return spec.defaultValue();
                    }
                }
                return WireValue.ZERO;
            }
            @Override public boolean isConnected(String inputPortId) { return inputs.containsKey(inputPortId); }
            @Override public boolean isSourceUnloaded(String inputPortId) { return false; }
            @Override public void requestNextTick() {}
        };
        op.evaluate(new GateEvalContext(wireCtx, new GateState(), out, 200, 1024));
        return out;
    }

    @Test
    void formulaHandlesPrecedenceVariablesTrigAndTernary() {
        FormulaEvaluator.EvalResult r1 = FormulaEvaluator.evaluate(
                "2 + 3 * 4", WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO);
        assertTrue(r1.valid());
        assertEquals(14.0, r1.value().asNumber(), 1e-9);

        // Right-associative exponentiation: 2^(3^2) = 512
        FormulaEvaluator.EvalResult r2 = FormulaEvaluator.evaluate(
                "2 ^ 3 ^ 2", WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO);
        assertTrue(r2.valid());
        assertEquals(512.0, r2.value().asNumber(), 1e-9);

        // Degree trig + variables + ternary + clamp + lerp
        FormulaEvaluator.EvalResult r3 = FormulaEvaluator.evaluate(
                "A > 10 ? lerp(B, C, clamp(sin(D), 0, 1)) : -A",
                WireValue.ofNumber(15), WireValue.ofNumber(100), WireValue.ofNumber(200), WireValue.ofNumber(30)
        );
        assertTrue(r3.valid());
        assertEquals(150.0, r3.value().asNumber(), 1e-6);
    }

    @Test
    void formulaSupportsVectorMathAndComponentAccessors() {
        WireValue vA = WireValue.ofVector(new Vec3d(3.0, 4.0, 0.0));
        WireValue vB = WireValue.ofVector(new Vec3d(0.0, 4.0, 4.0));

        assertEquals(5.0, FormulaEvaluator.evaluate("A.len", vA, vB, WireValue.ZERO, WireValue.ZERO).value().asNumber(), 1e-9);
        assertEquals(5.0, FormulaEvaluator.evaluate("sqrt(A.x^2 + A.y^2)", vA, vB, WireValue.ZERO, WireValue.ZERO).value().asNumber(), 1e-9);
        assertEquals(5.0, FormulaEvaluator.evaluate("dist(A, B)", vA, vB, WireValue.ZERO, WireValue.ZERO).value().asNumber(), 1e-9);
        assertEquals(16.0, FormulaEvaluator.evaluate("dot(A, B)", vA, vB, WireValue.ZERO, WireValue.ZERO).value().asNumber(), 1e-9);

        Vec3d scaled = FormulaEvaluator.evaluate("(A + B) * 0.5", vA, vB, WireValue.ZERO, WireValue.ZERO).value().asVector();
        assertEquals(new Vec3d(1.5, 4.0, 2.0), scaled);

        Vec3d composed = FormulaEvaluator.evaluate("vec(A.x, 0, B.z)", vA, vB, WireValue.ZERO, WireValue.ZERO).value().asVector();
        assertEquals(new Vec3d(3.0, 0.0, 4.0), composed);
    }

    @Test
    void formulaSanitizesDivideByZeroNanInfinityAndMalformedSyntax() {
        // Divide/mod by zero, sqrt of negative, log of zero, overflow -> all safely sanitize to 0.0
        for (String safeZeroExpr : new String[]{"10 / 0", "10 % 0", "sqrt(-9)", "ln(0)", "1e308 * 1e308"}) {
            FormulaEvaluator.EvalResult res = FormulaEvaluator.evaluate(
                    safeZeroExpr, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO);
            assertTrue(res.valid(), "Expected valid evaluation for: " + safeZeroExpr);
            assertEquals(0.0, res.value().asNumber(), 1e-9, "Expected sanitized 0.0 for: " + safeZeroExpr);
        }

        // Malformed expressions fail cleanly with descriptive errors
        for (String bad : new String[]{"", "A + * B", "(A + B", "unknown(1)", "foo + 1", "A ? 1"}) {
            FormulaEvaluator.EvalResult res = FormulaEvaluator.evaluate(
                    bad, WireValue.ofNumber(1), WireValue.ofNumber(2), WireValue.ZERO, WireValue.ZERO);
            assertFalse(res.valid(), "Expected invalid for: " + bad);
            assertFalse(res.error().isEmpty(), "Expected error message for: " + bad);
            assertEquals(WireValue.ZERO, res.value());
        }

        // Excessive nesting is rejected safely without StackOverflowError
        String deep = "(".repeat(40) + "1" + ")".repeat(40);
        FormulaEvaluator.EvalResult deepRes = FormulaEvaluator.evaluate(
                deep, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO);
        assertFalse(deepRes.valid());

        // Built-in presets must all compile cleanly
        for (FormulaEvaluator.Preset preset : FormulaEvaluator.PRESETS) {
            FormulaEvaluator.EvalResult res = FormulaEvaluator.evaluate(
                    preset.expression(),
                    WireValue.ofVector(new Vec3d(3, 4, 5)),
                    WireValue.ofVector(new Vec3d(1, 2, 3)),
                    WireValue.ofNumber(0.5),
                    WireValue.ofNumber(1.0)
            );
            assertTrue(res.valid(), "Preset '" + preset.name() + "' failed: " + res.error());
        }
    }

    @Test
    void formulaGateIntegratesWithGateRegistry() {
        Map<String, WireValue> out = evalGate("formula", Map.of(
                "Expr", WireValue.ofString("remap(A, 0, 15, 0, 100)"),
                "A", WireValue.ofNumber(7.5)
        ));
        assertTrue(out.get("Valid").asBoolean());
        assertEquals("", out.get("Error").asString());
        assertEquals(50.0, out.get("Out").asNumber(), 1e-9);
    }

    @Test
    void richStringFormatterSupportsSpecifiersEscapesAndMalformedFallbacks() {
        assertEquals("ALT: 128.4m | SPD: 42", RichStringFormatter.format(
                "ALT: {0:0.1f}m | SPD: {1:0.0f}",
                WireValue.ofNumber(128.44),
                WireValue.ofNumber(41.8)
        ));

        assertEquals("HDG 045 | VS +3.2 | FUEL 75.5% | 0x00FF", RichStringFormatter.format(
                "HDG {0:03d} | VS {1:+0.1f} | FUEL {2:0.1%} | 0x{3:04X}",
                WireValue.ofNumber(45),
                WireValue.ofNumber(3.24),
                WireValue.ofNumber(0.755),
                WireValue.ofNumber(255)
        ));

        assertEquals("POS (12.3, 64.0, -5.2) BIOME PLAINS {ok}", RichStringFormatter.format(
                "POS {0:vec1} BIOME {1:upper} {{ok}}",
                WireValue.ofVector(new Vec3d(12.34, 64.0, -5.19)),
                WireValue.ofString("plains")
        ));

        // Malformed / edge-case specs never throw!
        assertEquals("42 | 42 | {9} | {unclosed", RichStringFormatter.format(
                "{0:00d} | {0:bogus} | {9} | {unclosed",
                WireValue.ofNumber(42)
        ));

        // End-to-end format gate in GateRegistry
        Map<String, WireValue> gateOut = evalGate("format", Map.of(
                "Template", WireValue.ofString("RPM:{0:0.0f} SU:{1:0.1f}%"),
                "A", WireValue.ofNumber(256.0),
                "B", WireValue.ofNumber(87.46)
        ));
        assertEquals("RPM:256 SU:87.5%", gateOut.get("Out").asString());
    }
}

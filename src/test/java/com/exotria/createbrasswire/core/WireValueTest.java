package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WireValueTest {

    @Test
    void sanitizesNanInfinityAndNegativeZero() {
        assertEquals(0.0, WireValue.ofNumber(Double.NaN).asNumber());
        assertEquals(0.0, WireValue.ofNumber(Double.POSITIVE_INFINITY).asNumber());
        assertEquals(0.0, WireValue.ofNumber(Double.NEGATIVE_INFINITY).asNumber());
        assertEquals(WireValue.ZERO, WireValue.ofNumber(-0.0));

        WireValue.VectorValue v = WireValue.ofVector(Double.NaN, Double.POSITIVE_INFINITY, -3.5);
        assertEquals(0.0, v.x());
        assertEquals(0.0, v.y());
        assertEquals(-3.5, v.z());
    }

    @Test
    void truthinessFollowsWireRules() {
        assertFalse(WireValue.ZERO.asBoolean());
        assertTrue(WireValue.ofNumber(0.001).asBoolean());
        assertTrue(WireValue.ofNumber(-5.0).asBoolean());

        assertFalse(WireValue.EMPTY_STRING.asBoolean());
        assertTrue(WireValue.ofString("0").asBoolean());

        assertFalse(WireValue.ZERO_VECTOR.asBoolean());
        assertTrue(WireValue.ofVector(0, 0, 0.1).asBoolean());
    }

    @Test
    void truncatesStringsToConfiguredLimit() {
        String longText = "a".repeat(2048);
        WireValue.StringValue sv = WireValue.ofString(longText);
        assertEquals(WireValue.DEFAULT_MAX_STRING_LENGTH, sv.value().length());

        WireValue.StringValue custom = WireValue.ofString("abcdef", 4);
        assertEquals("abcd", custom.value());
    }

    @Test
    void crossTypeCoercionsAndCompactFormatting() {
        assertEquals("42", WireValue.ofNumber(42.0).formatCompact());
        assertEquals("3.1416", WireValue.ofNumber(Math.PI).formatCompact());
        assertEquals(12.5, WireValue.ofString(" 12.5 ").asNumber(), 1e-9);
        assertEquals(0.0, WireValue.ofString("not_a_number").asNumber(), 1e-9);

        WireValue.VectorValue v = WireValue.ofVector(3.0, 4.0, 0.0);
        assertEquals(5.0, v.asNumber(), 1e-9);
        assertEquals("(3, 4, 0)", v.formatCompact());
        assertEquals(new Vec3d(3.0, 4.0, 0.0), v.asVector());
    }

    @Test
    void portTypeCompatibilityMatrix() {
        assertTrue(PortType.NUMBER.isCompatibleWith(PortType.NUMBER));
        assertTrue(PortType.NUMBER.isCompatibleWith(PortType.STRING));
        assertTrue(PortType.NUMBER.isCompatibleWith(PortType.ANY));
        assertTrue(PortType.VECTOR.isCompatibleWith(PortType.ANY));
        assertFalse(PortType.STRING.isCompatibleWith(PortType.NUMBER));
        assertFalse(PortType.VECTOR.isCompatibleWith(PortType.NUMBER));
    }
}

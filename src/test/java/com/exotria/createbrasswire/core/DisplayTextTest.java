package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.display.DisplayTextFormatter;
import com.exotria.createbrasswire.core.display.DisplayTextParser;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisplayTextTest {

    @Test
    void parsesStandardCreateDisplayLinkStrings() {
        var rpm = DisplayTextParser.parse("Speed: 128 RPM", 0, "");
        assertTrue(rpm.valid());
        assertEquals(128.0, rpm.number(), 1e-9);

        var su = DisplayTextParser.parse("Stress: 1,250.5 SU", 0, "");
        assertTrue(su.valid());
        assertEquals(1250.5, su.number(), 1e-9);

        var neg = DisplayTextParser.parse("Alt -42.75 m", 0, "");
        assertTrue(neg.valid());
        assertEquals(-42.75, neg.number(), 1e-9);
    }

    @Test
    void selectsRequestedNumericTokenIndex() {
        var first = DisplayTextParser.parse("Fill: 12 / 64 stacks", 0, "");
        var second = DisplayTextParser.parse("Fill: 12 / 64 stacks", 1, "");
        assertTrue(first.valid());
        assertTrue(second.valid());
        assertEquals(12.0, first.number(), 1e-9);
        assertEquals(64.0, second.number(), 1e-9);
    }

    @Test
    void supportsCustomRegexAndHandlesInvalidRegexSafely() {
        var matched = DisplayTextParser.parse("Boiler Lvl 4 | 16,384 SU", 0, "([0-9,]+)\\s*SU");
        assertTrue(matched.valid());
        assertEquals(16384.0, matched.number(), 1e-9);

        var malformed = DisplayTextParser.parse("123", 0, "([unclosed");
        assertFalse(malformed.valid());

        var noNumbers = DisplayTextParser.parse("IDLE", 0, "");
        assertFalse(noNumbers.valid());
    }

    @Test
    void formatsNumbersVectorsAndDynamicLabels() {
        assertEquals("RPM: 128.50", DisplayTextFormatter.format(
                WireValue.ofNumber(128.5), "", "RPM", 2, DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE));

        assertEquals("Speed 129", DisplayTextFormatter.format(
                WireValue.ofNumber(128.6), "Speed", "Fallback", 0, DisplayTextFormatter.TemplateMode.LABEL_SPACE_VALUE));

        assertEquals("42.1", DisplayTextFormatter.format(
                WireValue.ofNumber(42.12), "Ignored", "Ignored", 1, DisplayTextFormatter.TemplateMode.VALUE_ONLY));

        assertEquals("Pos: (1.0, 2.5, -3.0)", DisplayTextFormatter.format(
                WireValue.ofVector(1.0, 2.5, -3.0), "", "Pos", 1, DisplayTextFormatter.TemplateMode.LABEL_COLON_VALUE));
    }
}

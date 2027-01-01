package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.analog.KeypadLogic;
import com.exotria.createbrasswire.core.analog.KeypadLogic.KeyAction;
import com.exotria.createbrasswire.core.analog.KeypadLogic.SubmitOutcome;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TerminalPostAndKeypadTest {

    @Test
    void keypadNumericEditingHandlesZeroDecimalSignAndLimits() {
        String s = "";
        s = KeypadLogic.applyKey(s, KeyAction.DIGIT, '0', false);
        assertEquals("0", s);
        s = KeypadLogic.applyKey(s, KeyAction.DIGIT, '5', false);
        assertEquals("5", s);
        s = KeypadLogic.applyKey(s, KeyAction.DECIMAL, '.', false);
        assertEquals("5.", s);
        s = KeypadLogic.applyKey(s, KeyAction.DECIMAL, '.', false);
        assertEquals("5.", s); // only one decimal
        s = KeypadLogic.applyKey(s, KeyAction.DIGIT, '2', false);
        s = KeypadLogic.applyKey(s, KeyAction.SIGN_TOGGLE, '-', false);
        assertEquals("-5.2", s);
        s = KeypadLogic.applyKey(s, KeyAction.SIGN_TOGGLE, '-', false);
        assertEquals("5.2", s);
        s = KeypadLogic.applyKey(s, KeyAction.BACKSPACE, ' ', false);
        assertEquals("5.", s);
        s = KeypadLogic.applyKey(s, KeyAction.CLEAR, ' ', false);
        assertEquals("", s);
        s = KeypadLogic.applyKey(s, KeyAction.DECIMAL, '.', false);
        assertEquals("0.", s);

        String capped = "";
        for (int i = 0; i < 20; i++) {
            capped = KeypadLogic.applyKey(capped, KeyAction.DIGIT, '9', false);
        }
        assertEquals(KeypadLogic.MAX_ENTRY_LEN, capped.length());
    }

    @Test
    void keypadSubmitValidatesNumericAndPinModesWithoutLeakingPinValue() {
        assertFalse(KeypadLogic.evaluateSubmit("", false, "").valid());
        assertFalse(KeypadLogic.evaluateSubmit("-", false, "").valid());
        assertFalse(KeypadLogic.evaluateSubmit(".", false, "").valid());

        SubmitOutcome negZero = KeypadLogic.evaluateSubmit("-0.0", false, "");
        assertTrue(negZero.valid());
        assertEquals(0, Double.compare(negZero.numericValue(), 0.0));

        SubmitOutcome parsed = KeypadLogic.evaluateSubmit("-12.5", false, "");
        assertTrue(parsed.valid());
        assertEquals(-12.5, parsed.numericValue(), 1e-9);
        assertFalse(parsed.codeMatch());
        assertFalse(parsed.codeFail());

        // PIN mode: empty stored PIN never matches
        SubmitOutcome emptyPin = KeypadLogic.evaluateSubmit("1234", true, "");
        assertTrue(emptyPin.valid());
        assertFalse(emptyPin.codeMatch());
        assertTrue(emptyPin.codeFail());
        assertEquals(0.0, emptyPin.numericValue());

        SubmitOutcome wrong = KeypadLogic.evaluateSubmit("9999", true, "2468");
        assertTrue(wrong.valid());
        assertFalse(wrong.codeMatch());
        assertTrue(wrong.codeFail());
        assertEquals(0.0, wrong.numericValue());

        SubmitOutcome right = KeypadLogic.evaluateSubmit("2468", true, "2468");
        assertTrue(right.valid());
        assertTrue(right.codeMatch());
        assertFalse(right.codeFail());
        assertEquals(0.0, right.numericValue());
    }

    @Test
    void keypadDisplayMaskingAndPulseSanitizationWork() {
        assertEquals("0", KeypadLogic.formatDisplayBuffer("", false, false));
        assertEquals("----", KeypadLogic.formatDisplayBuffer("", true, true));
        assertEquals("\u2022\u2022\u2022\u2022", KeypadLogic.formatDisplayBuffer("1234", true, true));
        assertEquals("1234", KeypadLogic.formatDisplayBuffer("1234", true, false));
        assertEquals("42.5", KeypadLogic.formatDisplayBuffer("42.5", false, true));

        assertEquals(1, KeypadLogic.sanitizePulseTicks(0));
        assertEquals(10, KeypadLogic.sanitizePulseTicks(10));
        assertEquals(KeypadLogic.MAX_PULSE_TICKS, KeypadLogic.sanitizePulseTicks(9999));
    }

    @Test
    void terminalPostAndKeypadAreCatalogedWithCorrectStatePolicies() {
        for (String id : new String[]{"chip:terminal_post", "chip:keypad"}) {
            ChipCatalogEntry entry = ChipCatalog.byIdOrNull(id);
            assertNotNull(entry, "Missing catalog entry: " + id);
            assertEquals(ChipTier.TIER_1, entry.tier());
            assertTrue(entry.isWireGateBoardChip());
        }

        assertFalse(ChipStatePolicy.isTerminalPostStateful("", true));
        assertTrue(ChipStatePolicy.isTerminalPostStateful("", false));
        assertTrue(ChipStatePolicy.isTerminalPostStateful("BUS_A", true));

        assertFalse(ChipStatePolicy.isKeypadStateful("", false, "", false, KeypadLogic.DEFAULT_PULSE_TICKS, 0.0));
        assertTrue(ChipStatePolicy.isKeypadStateful("DOOR", false, "", false, KeypadLogic.DEFAULT_PULSE_TICKS, 0.0));
        assertTrue(ChipStatePolicy.isKeypadStateful("", true, "", false, KeypadLogic.DEFAULT_PULSE_TICKS, 0.0));
        assertTrue(ChipStatePolicy.isKeypadStateful("", false, "1234", false, KeypadLogic.DEFAULT_PULSE_TICKS, 0.0));
        assertTrue(ChipStatePolicy.isKeypadStateful("", false, "", false, KeypadLogic.DEFAULT_PULSE_TICKS, 42.0));
    }
}

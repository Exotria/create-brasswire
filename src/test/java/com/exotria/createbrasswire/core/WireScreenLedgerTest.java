package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.screen.WireScreenLedger;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.CellError;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.CellRef;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.CellSpec;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.EvaluatedCell;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerDocument;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerSnapshot;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerTouchHit;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.LedgerViewportMetrics;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.ReactiveSheetState;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.TouchHitKind;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-Java unit tests for {@link WireScreenLedger} (8x16 spreadsheet AST engine, cycle detection,
 * reactive caching, viewport/touch math, and compact serialization).
 */
class WireScreenLedgerTest {

    @Test
    void literalsCheckboxesTextLabelsAndNumberFormatting() {
        LedgerDocument doc = LedgerDocument.DEFAULT
                .withCellEdit(0, 0, "Header")
                .withCellEdit(1, 0, "42.00")
                .withCellEdit(2, 0, "-0.0")
                .withCellEdit(3, 0, "3.14159")
                .withCellEdit(0, 1, "[ ]")
                .withCellEdit(1, 1, "[X]")
                .withDecimals(2);

        assertFalse(doc.cellSpec(0, 1).isChecked());
        assertTrue(doc.cellSpec(1, 1).isChecked());
        assertEquals("[ ]", doc.cellSpec(0, 1).editorText());
        assertEquals("[X]", doc.cellSpec(1, 1).editorText());

        doc = doc.toggleCheckboxAt(0, 1);
        assertTrue(doc.cellSpec(0, 1).isChecked());

        // Clearing a cell removes it from the sparse map
        doc = doc.withCellEdit(0, 2, "temp").withCellEdit(0, 2, "   ");
        assertTrue(doc.cellSpec(0, 2).isEmpty());

        LedgerSnapshot snap = WireScreenLedger.evaluate(doc, null, -1, -1);
        assertEquals("Header", snap.cell(0, 0).displayText());
        assertEquals("42", snap.cell(1, 0).displayText());
        assertEquals("0", snap.cell(2, 0).displayText());
        assertEquals("3.14", snap.cell(3, 0).displayText());
        assertEquals("[X]", snap.cell(0, 1).displayText());
        assertEquals(1.0, snap.cell(0, 1).value().asNumber(), 1e-9);
        assertEquals("0", WireScreenLedger.formatLedgerNumber(-0.0, 3));
        assertEquals("3.5", WireScreenLedger.formatLedgerNumber(3.50, 2));
        assertEquals("1.23e+09", WireScreenLedger.formatLedgerNumber(1.23e9, 2));
    }

    @Test
    void operatorsPrecedenceStringsRoundAndRangeVsTernaryDisambiguation() {
        LedgerDocument doc = LedgerDocument.DEFAULT
                .withDimensions(6, 8)
                .withCellEdit(0, 0, "10")   // A1
                .withCellEdit(0, 1, "20")   // A2
                .withCellEdit(0, 2, "30")   // A3
                .withCellEdit(0, 3, "40")   // A4
                .withCellEdit(1, 0, "1")    // B1
                .withCellEdit(1, 1, "2")    // B2
                .withCellEdit(1, 2, "3")    // B3
                .withCellEdit(1, 3, "4")    // B4
                .withCellEdit(2, 0, "1")    // C1 (true)
                .withCellEdit(2, 1, "0")    // C2 (false)
                // Precedence & right-associative ^
                .withCellEdit(3, 0, "=2 + 3 * 4")
                .withCellEdit(3, 1, "=2 ^ 3 ^ 2")
                // Strings, == / !=, CONCAT, ROUND
                .withCellEdit(3, 2, "=\"Brass\" == \"Brass\"")
                .withCellEdit(3, 3, "=\"Brass\" != \"Copper\"")
                .withCellEdit(3, 4, "=CONCAT(\"RPM: \", 64.00)")
                .withCellEdit(3, 5, "=ROUND(3.14159, 2)")
                .withCellEdit(3, 6, "=ROUND(3.6)")
                // Range vs ternary disambiguation
                .withCellEdit(4, 0, "=C1 ? A1 : A4")
                .withCellEdit(4, 1, "=C2 ? A1 : A4")
                .withCellEdit(4, 2, "=SUM(A1:A4)")
                .withCellEdit(4, 3, "=SUM($B$4:$A$1)")
                .withCellEdit(4, 4, "=SUM(C1 ? A1 : A4, B1:B4)")
                // ROW() / COL() and trig in degrees
                .withCellEdit(5, 0, "=ROW()*10 + COL()")
                .withCellEdit(5, 1, "=SIN(90) + COS(0)");

        LedgerSnapshot snap = WireScreenLedger.evaluate(doc, null, -1, -1);
        assertEquals(14.0, snap.cell(3, 0).value().asNumber(), 1e-9);
        assertEquals(512.0, snap.cell(3, 1).value().asNumber(), 1e-9);
        assertEquals(1.0, snap.cell(3, 2).value().asNumber(), 1e-9);
        assertEquals(1.0, snap.cell(3, 3).value().asNumber(), 1e-9);
        assertEquals("RPM: 64", snap.cell(3, 4).displayText());
        assertEquals(3.14, snap.cell(3, 5).value().asNumber(), 1e-9);
        assertEquals(4.0, snap.cell(3, 6).value().asNumber(), 1e-9);

        assertEquals(10.0, snap.cell(4, 0).value().asNumber(), 1e-9);
        assertEquals(40.0, snap.cell(4, 1).value().asNumber(), 1e-9);
        assertEquals(100.0, snap.cell(4, 2).value().asNumber(), 1e-9);
        assertEquals(110.0, snap.cell(4, 3).value().asNumber(), 1e-9);
        assertEquals(20.0, snap.cell(4, 4).value().asNumber(), 1e-9);

        assertEquals(16.0, snap.cell(5, 0).value().asNumber(), 1e-9);
        assertEquals(2.0, snap.cell(5, 1).value().asNumber(), 1e-9);
    }

    @Test
    void aggregatesSkipBlanksAndTextLabelsWhileCountingExplicitZeros() {
        LedgerDocument doc = LedgerDocument.DEFAULT
                .withDimensions(4, 8)
                .withCellEdit(0, 0, "Label")  // A1 (text)
                .withCellEdit(0, 1, "0")      // A2 (explicit 0)
                // A3 blank
                .withCellEdit(0, 3, "10")     // A4
                .withCellEdit(0, 4, "20")     // A5
                .withCellEdit(1, 0, "=SUM(A1:A5)")
                .withCellEdit(1, 1, "=AVG(A1:A5)")
                .withCellEdit(1, 2, "=AVERAGE(A1:A5)")
                .withCellEdit(1, 3, "=MIN(A1:A5)")
                .withCellEdit(1, 4, "=MAX(A1:A5)")
                .withCellEdit(1, 5, "=COUNT(A1:A5)")
                .withCellEdit(1, 6, "=COUNTA(A1:A5)")
                .withCellEdit(2, 0, "[ ]")
                .withCellEdit(2, 1, "[X]")
                .withCellEdit(2, 2, "=ANY(C1:C2)")
                .withCellEdit(2, 3, "=ALL(C1:C2)")
                .withCellEdit(2, 4, "=ALL(C2:C2)");

        LedgerSnapshot snap = WireScreenLedger.evaluate(doc, null, -1, -1);
        assertEquals(30.0, snap.cell(1, 0).value().asNumber(), 1e-9);
        assertEquals(10.0, snap.cell(1, 1).value().asNumber(), 1e-9); // (0+10+20)/3
        assertEquals(10.0, snap.cell(1, 2).value().asNumber(), 1e-9);
        assertEquals(0.0, snap.cell(1, 3).value().asNumber(), 1e-9);
        assertEquals(20.0, snap.cell(1, 4).value().asNumber(), 1e-9);
        assertEquals(3.0, snap.cell(1, 5).value().asNumber(), 1e-9);
        assertEquals(4.0, snap.cell(1, 6).value().asNumber(), 1e-9);
        assertEquals(1.0, snap.cell(2, 2).value().asNumber(), 1e-9);
        assertEquals(0.0, snap.cell(2, 3).value().asNumber(), 1e-9);
        assertEquals(1.0, snap.cell(2, 4).value().asNumber(), 1e-9);
    }

    @Test
    void mathSafetyAndErrorBadges() {
        String deep = "=" + "(".repeat(30) + "1" + ")".repeat(30);
        LedgerDocument doc = LedgerDocument.DEFAULT
                .withDimensions(4, 16)
                // Math safety sanitizes to 0.0 with CellError.NONE
                .withCellEdit(0, 0, "=10 / 0")
                .withCellEdit(0, 1, "=10 % 0")
                .withCellEdit(0, 2, "=SQRT(-9)")
                .withCellEdit(0, 3, "=LN(0)")
                .withCellEdit(0, 4, "=1e308 * 1e308")
                // Syntax errors
                .withCellEdit(1, 0, "=")
                .withCellEdit(1, 1, "=1 + * 2")
                .withCellEdit(1, 2, "=(A1 + 1")
                .withCellEdit(1, 3, "=A1:A4")
                .withCellEdit(1, 4, "=SIN(A1:A4)")
                .withCellEdit(1, 5, deep)
                .withCellEdit(1, 6, "=FOO + 1")
                // Reference errors
                .withCellEdit(2, 0, "=I1")
                .withCellEdit(2, 1, "=A17")
                .withCellEdit(2, 2, "=Z99")
                .withCellEdit(2, 3, "=IN0")
                .withCellEdit(2, 4, "=IN17")
                .withCellEdit(2, 5, "=SUM(A1:I4)");

        LedgerSnapshot snap = WireScreenLedger.evaluate(doc, null, -1, -1);
        for (int r = 0; r <= 4; r++) {
            EvaluatedCell ec = snap.cell(0, r);
            assertEquals(CellError.NONE, ec.error(), "Expected NONE at A" + (r + 1));
            assertEquals(0.0, ec.value().asNumber(), 1e-9);
            assertTrue(Double.isFinite(ec.value().asNumber()));
        }
        for (int r = 0; r <= 6; r++) {
            EvaluatedCell ec = snap.cell(1, r);
            assertEquals(CellError.SYNTAX, ec.error(), "Expected SYNTAX at B" + (r + 1));
            assertEquals("#ERR!", ec.displayText());
            assertEquals(0.0, ec.value().asNumber(), 1e-9);
        }
        for (int r = 0; r <= 5; r++) {
            EvaluatedCell ec = snap.cell(2, r);
            assertEquals(CellError.REF, ec.error(), "Expected REF at C" + (r + 1));
            assertEquals("#REF!", ec.displayText());
            assertEquals(0.0, ec.value().asNumber(), 1e-9);
        }
    }

    @Test
    void cycleDetectionPropagationShortCircuitAndDiamondDag() {
        LedgerDocument doc = LedgerDocument.DEFAULT
                .withDimensions(6, 8)
                // Self-cycle A1
                .withCellEdit(0, 0, "=A1 + 1")
                // 2-cycle B1 <-> B2
                .withCellEdit(1, 0, "=B2")
                .withCellEdit(1, 1, "=B1")
                // Downstream propagation C1 -> B1
                .withCellEdit(2, 0, "=B1 + 5")
                // Conditional short-circuit (untaken cycle B1 vs taken cycle B1)
                .withCellEdit(2, 1, "=IF(0, B1, 42)")
                .withCellEdit(2, 2, "=IF(1, B1, 42)")
                .withCellEdit(2, 3, "=0 && B1")
                .withCellEdit(2, 4, "=1 || B1")
                // Range cycle: D1=10, D2=20 stay clean; D3=SUM(D1:D4) cycles
                .withCellEdit(3, 0, "10")
                .withCellEdit(3, 1, "20")
                .withCellEdit(3, 2, "=SUM(D1:D4)")
                // Diamond DAG: E1=7, E2=E1*2, E3=E1*3, E4=E2+E3 -> 35 (no false cycle)
                .withCellEdit(4, 0, "7")
                .withCellEdit(4, 1, "=E1 * 2")
                .withCellEdit(4, 2, "=E1 * 3")
                .withCellEdit(4, 3, "=E2 + E3");

        LedgerSnapshot snap = WireScreenLedger.evaluate(doc, null, -1, -1);
        assertEquals(CellError.CYCLE, snap.cell(0, 0).error());
        assertEquals("#CYCLE!", snap.cell(0, 0).displayText());
        assertEquals(CellError.CYCLE, snap.cell(1, 0).error());
        assertEquals(CellError.CYCLE, snap.cell(1, 1).error());
        assertEquals(CellError.CYCLE, snap.cell(2, 0).error());
        assertEquals(CellError.NONE, snap.cell(2, 1).error());
        assertEquals(42.0, snap.cell(2, 1).value().asNumber(), 1e-9);
        assertEquals(CellError.CYCLE, snap.cell(2, 2).error());
        assertEquals(CellError.NONE, snap.cell(2, 3).error());
        assertEquals(0.0, snap.cell(2, 3).value().asNumber(), 1e-9);
        assertEquals(CellError.NONE, snap.cell(2, 4).error());
        assertEquals(1.0, snap.cell(2, 4).value().asNumber(), 1e-9);

        assertEquals(CellError.NONE, snap.cell(3, 0).error());
        assertEquals(10.0, snap.cell(3, 0).value().asNumber(), 1e-9);
        assertEquals(CellError.NONE, snap.cell(3, 1).error());
        assertEquals(20.0, snap.cell(3, 1).value().asNumber(), 1e-9);
        assertEquals(CellError.CYCLE, snap.cell(3, 2).error());

        assertEquals(CellError.NONE, snap.cell(4, 3).error());
        assertEquals(35.0, snap.cell(4, 3).value().asNumber(), 1e-9);
    }

    @Test
    void bidirectionalWireBindingsAndReactiveCache() {
        LedgerDocument doc = LedgerDocument.DEFAULT
                .withDimensions(4, 4)
                .withCellEdit(0, 0, "=IN1 + IN_2")   // A1 references In_1 and In_2
                .withCellEdit(0, 1, "2")              // A2 selects channel 2
                .withCellEdit(1, 0, "=A1 * 10")       // B1 -> bound to Out_1
                .withOutputBinding(1, new CellRef(1, 0));

        WireValue[] inputs = new WireValue[16];
        inputs[0] = WireValue.ofNumber(3.0);
        inputs[1] = WireValue.ofNumber(4.0);
        inputs[4] = WireValue.ofNumber(99.0); // In_5 unreferenced

        ReactiveSheetState reactive = new ReactiveSheetState();
        LedgerSnapshot s1 = reactive.evaluateIfDirty(doc, inputs, 1, 0);
        assertEquals(1L, reactive.evaluationCount());
        assertEquals(70.0, s1.boundOutputValue(1).asNumber(), 1e-9);
        assertTrue(s1.hasOutputBinding(1));
        assertFalse(s1.hasOutputBinding(2));
        assertEquals(2, s1.selectedCol1Based());
        assertEquals(1, s1.selectedRow1Based());
        assertEquals(70.0, s1.selectedValue().asNumber(), 1e-9);

        // Idle re-eval -> 0 extra evaluations
        reactive.evaluateIfDirty(doc, inputs, 1, 0);
        assertEquals(1L, reactive.evaluationCount());

        // Changing unreferenced In_5 -> 0 extra evaluations
        inputs[4] = WireValue.ofNumber(1234.0);
        reactive.evaluateIfDirty(doc, inputs, 1, 0);
        assertEquals(1L, reactive.evaluationCount());

        // Changing referenced In_1 -> triggers re-eval
        inputs[0] = WireValue.ofNumber(5.0);
        LedgerSnapshot s2 = reactive.evaluateIfDirty(doc, inputs, 1, 0);
        assertEquals(2L, reactive.evaluationCount());
        assertEquals(90.0, s2.boundOutputValue(1).asNumber(), 1e-9);
        assertFalse(s1.visuallyEquals(s2));

        // Changing selection -> triggers re-eval
        LedgerSnapshot s3 = reactive.evaluateIfDirty(doc, inputs, 0, 1);
        assertEquals(3L, reactive.evaluationCount());
        assertEquals(1, s3.selectedCol1Based());
        assertEquals(2, s3.selectedRow1Based());
        assertEquals(2.0, s3.selectedValue().asNumber(), 1e-9);

        // Dynamic IN(A2) reads channel 2
        LedgerDocument dyn = doc.withCellEdit(2, 0, "=IN(A2)");
        LedgerSnapshot s4 = WireScreenLedger.evaluate(dyn, inputs, -1, -1);
        assertEquals(4.0, s4.cell(2, 0).value().asNumber(), 1e-9);
    }

    @Test
    void viewportTouchHitTestingRowWindowAndCompactCodecRoundTrip() {
        LedgerViewportMetrics vp = WireScreenLedger.computeViewport(120.0f, 120.0f, 8, 16, true, 99, 99);
        assertTrue(vp.needsHScroll());
        assertTrue(vp.needsVScroll());
        assertEquals(8 - vp.visibleCols(), vp.scrollCol());
        assertEquals(16 - vp.visibleRows(), vp.scrollRow());

        LedgerTouchHit vUp = WireScreenLedger.hitTestTouch(vp, 0.99, 0.2);
        LedgerTouchHit vDown = WireScreenLedger.hitTestTouch(vp, 0.99, 0.8);
        LedgerTouchHit hLeft = WireScreenLedger.hitTestTouch(vp, 0.2, 0.99);
        LedgerTouchHit hRight = WireScreenLedger.hitTestTouch(vp, 0.7, 0.99);
        LedgerTouchHit hdr = WireScreenLedger.hitTestTouch(vp, 0.02, 0.02);
        LedgerTouchHit cell = WireScreenLedger.hitTestTouch(vp, 0.30, 0.25);

        assertEquals(TouchHitKind.SCROLL_UP, vUp.kind());
        assertEquals(TouchHitKind.SCROLL_DOWN, vDown.kind());
        assertEquals(TouchHitKind.SCROLL_LEFT, hLeft.kind());
        assertEquals(TouchHitKind.SCROLL_RIGHT, hRight.kind());
        assertEquals(TouchHitKind.HEADER_OR_NONE, hdr.kind());
        assertEquals(TouchHitKind.CELL, cell.kind());
        assertTrue(cell.col() >= vp.scrollCol() && cell.col() < 8);
        assertTrue(cell.row() >= vp.scrollRow() && cell.row() < 16);

        assertEquals(5, WireScreenLedger.resolveRowWindow(2, true, 5.2, 1, 16, 8));
        assertEquals(2, WireScreenLedger.resolveRowWindow(2, true, 5.2, 5, 16, 8));
        assertEquals(8, WireScreenLedger.resolveRowWindow(2, true, 99.0, 1, 16, 8));

        LedgerDocument orig = new LedgerDocument(6, 12, 3, false, null, null)
                .withCellEdit(0, 0, "=CONCAT(\"A|B\", \"\\\\C\")")
                .withCellEdit(1, 0, "Line1\nLine2")
                .withCell(2, 0, new CellSpec("1", true))
                .withOutputBinding(3, new CellRef(0, 0));

        String encoded = WireScreenLedger.encodeCompact(orig);
        LedgerDocument decoded = WireScreenLedger.decodeCompact(encoded);
        assertEquals(orig, decoded);
        assertEquals(new CellRef(0, 0), decoded.outputBinding(3));
        assertTrue(decoded.cellSpec(2, 0).isChecked());
        assertEquals("=CONCAT(\"A|B\", \"\\\\C\")", decoded.cellSpec(0, 0).raw());
    }
}

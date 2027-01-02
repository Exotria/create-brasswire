package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Pure-Java reactive {@code 8 × 16} spreadsheet document, compiled AST formula engine,
 * static + dynamic {@code #CYCLE!} detector, compact codec, and viewport/touch hit-testing
 * math for {@code WireScreen} / {@code WireTouchscreen} Ledger Mode.
 *
 * <p>Has zero Minecraft imports so all evaluation, dependency analysis, and serialization logic
 * runs in headless JUnit tests. Compiles cell ASTs once per document edit and caches evaluations
 * via {@link ReactiveSheetState} so idle sheets and unreferenced wire updates incur zero cost.
 */
public final class WireScreenLedger {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_COLS = 8;   // A..H
    public static final int MAX_ROWS = 16;  // 1..16
    public static final int MAX_CELLS = MAX_COLS * MAX_ROWS; // 128

    public static final int DEFAULT_COLS = 4;
    public static final int DEFAULT_ROWS = 8;
    public static final int DEFAULT_DECIMALS = 2;

    public static final int MAX_INPUT_CHANNELS = 16;
    public static final int MAX_OUTPUT_CHANNELS = 8;

    public static final int MAX_CELL_LEN = 128;
    public static final int MAX_CELL_DISPLAY_LEN = 24;
    public static final int MAX_AST_DEPTH = 24;
    public static final int MAX_COMPACT_SERIALIZED_LEN = 16384;

    static final double EPS = 1e-12;
    static final double EQ_EPS = 1e-6;
    static final int ALL_INPUTS_MASK = (1 << MAX_INPUT_CHANNELS) - 1;

    private static final Pattern CELL_REF_PATTERN = Pattern.compile("^\\$?([A-Ha-h])\\$?(1[0-6]|[1-9])$");
    static final Pattern CELL_LIKE_PATTERN = Pattern.compile("(?i)^\\$?[A-Z]{1,2}\\$?[0-9]{1,3}$");
    static final Pattern INPUT_REF_PATTERN = Pattern.compile("(?i)^IN_?([0-9]+)$");

    private WireScreenLedger() {}

    public static int cellIndex(int col, int row) {
        return row * MAX_COLS + col;
    }

    // ---- Core Data Types ----

    public record CellRef(int col, int row) {
        public CellRef {
            if (col < 0 || col >= MAX_COLS || row < 0 || row >= MAX_ROWS) {
                throw new IllegalArgumentException("CellRef out of bounds: (" + col + ", " + row + ")");
            }
        }

        public int flatIndex() {
            return cellIndex(col, row);
        }

        public static String colName(int col) {
            return String.valueOf((char) ('A' + col));
        }

        public String format() {
            return colName(col) + (row + 1);
        }

        public static CellRef parse(String token) {
            if (token == null || token.isEmpty()) {
                return null;
            }
            var m = CELL_REF_PATTERN.matcher(token.trim());
            if (!m.matches()) {
                return null;
            }
            int col = Character.toUpperCase(m.group(1).charAt(0)) - 'A';
            int row = Integer.parseInt(m.group(2)) - 1;
            if (col < 0 || col >= MAX_COLS || row < 0 || row >= MAX_ROWS) {
                return null;
            }
            return new CellRef(col, row);
        }
    }

    public record CellRange(int c0, int r0, int c1, int r1) {
        public CellRange {
            int minC = Math.min(c0, c1);
            int maxC = Math.max(c0, c1);
            int minR = Math.min(r0, r1);
            int maxR = Math.max(r0, r1);
            if (minC < 0 || maxC >= MAX_COLS || minR < 0 || maxR >= MAX_ROWS) {
                throw new IllegalArgumentException("CellRange out of bounds");
            }
            c0 = minC;
            r0 = minR;
            c1 = maxC;
            r1 = maxR;
        }

        public static CellRange of(CellRef a, CellRef b) {
            return new CellRange(a.col(), a.row(), b.col(), b.row());
        }
    }

    public enum CellError {
        NONE(""),
        CYCLE("#CYCLE!"),
        SYNTAX("#ERR!"),
        REF("#REF!");

        private final String badge;

        CellError(String badge) {
            this.badge = badge;
        }

        public String badge() {
            return badge;
        }
    }

    public record CellSpec(String raw, boolean checkbox) {
        public static final CellSpec EMPTY = new CellSpec("", false);

        public CellSpec {
            raw = sanitizeRaw(raw, MAX_CELL_LEN);
        }

        public static CellSpec fromUserEdit(String input) {
            String cleaned = sanitizeRaw(input, MAX_CELL_LEN);
            if (cleaned.equals("[ ]")) {
                return new CellSpec("0", true);
            }
            if (cleaned.equals("[x]") || cleaned.equals("[X]")) {
                return new CellSpec("1", true);
            }
            return cleaned.isEmpty() ? EMPTY : new CellSpec(cleaned, false);
        }

        public boolean isEmpty() {
            return !checkbox && raw.isEmpty();
        }

        public boolean isFormula() {
            return !checkbox && raw.startsWith("=");
        }

        public boolean isChecked() {
            if (!checkbox) {
                return false;
            }
            if (raw.equals("1") || raw.equalsIgnoreCase("true") || raw.equalsIgnoreCase("[x]")) {
                return true;
            }
            Double n = tryParseFiniteDouble(raw);
            return n != null && Math.abs(n) > EQ_EPS;
        }

        public CellSpec toggled() {
            if (!checkbox) {
                return this;
            }
            return new CellSpec(isChecked() ? "0" : "1", true);
        }

        public String editorText() {
            return checkbox ? (isChecked() ? "[X]" : "[ ]") : raw;
        }
    }

    public record EvaluatedCell(
            WireValue value,
            String displayText,
            CellError error,
            boolean checkbox,
            boolean checked,
            boolean formula,
            int boundOutChannel
    ) {
        public static final EvaluatedCell BLANK =
                new EvaluatedCell(WireValue.ZERO, "", CellError.NONE, false, false, false, 0);

        public EvaluatedCell {
            value = value == null ? WireValue.ZERO : value;
            displayText = displayText == null ? "" : displayText;
            error = error == null ? CellError.NONE : error;
        }
    }

    public record LedgerSnapshot(
            int cols,
            int rows,
            EvaluatedCell[] cells,
            int selectedCol1Based,
            int selectedRow1Based,
            WireValue selectedValue,
            boolean[] boundOutputsPresent,
            WireValue[] boundOutputValues
    ) {
        public LedgerSnapshot {
            cols = clampInt(cols, 1, MAX_COLS);
            rows = clampInt(rows, 1, MAX_ROWS);
            selectedValue = selectedValue == null ? WireValue.ZERO : selectedValue;
            cells = cells == null ? new EvaluatedCell[MAX_CELLS] : cells.clone();
            boundOutputsPresent = boundOutputsPresent == null
                    ? new boolean[MAX_OUTPUT_CHANNELS]
                    : Arrays.copyOf(boundOutputsPresent, MAX_OUTPUT_CHANNELS);
            boundOutputValues = boundOutputValues == null
                    ? filledZeros(MAX_OUTPUT_CHANNELS)
                    : Arrays.copyOf(boundOutputValues, MAX_OUTPUT_CHANNELS);
        }

        public EvaluatedCell cell(int col, int row) {
            if (col < 0 || col >= MAX_COLS || row < 0 || row >= MAX_ROWS) {
                return EvaluatedCell.BLANK;
            }
            EvaluatedCell c = cells[cellIndex(col, row)];
            return c == null ? EvaluatedCell.BLANK : c;
        }

        public boolean hasOutputBinding(int channel1Based) {
            return channel1Based >= 1 && channel1Based <= MAX_OUTPUT_CHANNELS
                    && boundOutputsPresent[channel1Based - 1];
        }

        public WireValue boundOutputValue(int channel1Based) {
            if (!hasOutputBinding(channel1Based)) {
                return WireValue.ZERO;
            }
            WireValue v = boundOutputValues[channel1Based - 1];
            return v == null ? WireValue.ZERO : v;
        }

        public boolean visuallyEquals(LedgerSnapshot other) {
            if (other == null) {
                return false;
            }
            if (cols != other.cols || rows != other.rows
                    || selectedCol1Based != other.selectedCol1Based
                    || selectedRow1Based != other.selectedRow1Based) {
                return false;
            }
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    EvaluatedCell a = cell(c, r);
                    EvaluatedCell b = other.cell(c, r);
                    if (a.error() != b.error()
                            || a.checkbox() != b.checkbox()
                            || a.checked() != b.checked()
                            || a.boundOutChannel() != b.boundOutChannel()
                            || !Objects.equals(a.displayText(), b.displayText())) {
                        return false;
                    }
                }
            }
            return true;
        }
    }

    // ---- Document Model & Compiled Plan ----

    public static final class LedgerDocument {
        public static final LedgerDocument DEFAULT = new LedgerDocument(
                DEFAULT_COLS, DEFAULT_ROWS, DEFAULT_DECIMALS, true, Map.of(), new CellRef[MAX_OUTPUT_CHANNELS]
        );

        private final int cols;
        private final int rows;
        private final int decimals;
        private final boolean showHeaders;
        private final Map<CellRef, CellSpec> cells;
        private final CellRef[] outputBindings;
        private final WireScreenLedgerFormula.CompiledSheetPlan plan;

        public LedgerDocument(
                int cols,
                int rows,
                int decimals,
                boolean showHeaders,
                Map<CellRef, CellSpec> cells,
                CellRef[] outputBindings
        ) {
            this.cols = clampInt(cols, 1, MAX_COLS);
            this.rows = clampInt(rows, 1, MAX_ROWS);
            this.decimals = clampInt(decimals, 0, 4);
            this.showHeaders = showHeaders;

            Map<CellRef, CellSpec> sparse = new LinkedHashMap<>();
            if (cells != null) {
                for (Map.Entry<CellRef, CellSpec> e : cells.entrySet()) {
                    CellRef ref = e.getKey();
                    CellSpec spec = e.getValue();
                    if (ref != null && spec != null && !spec.isEmpty()) {
                        sparse.put(ref, spec);
                    }
                }
            }
            this.cells = Collections.unmodifiableMap(sparse);

            CellRef[] binds = new CellRef[MAX_OUTPUT_CHANNELS];
            if (outputBindings != null) {
                for (int i = 0; i < MAX_OUTPUT_CHANNELS && i < outputBindings.length; i++) {
                    binds[i] = outputBindings[i];
                }
            }
            this.outputBindings = binds;
            this.plan = WireScreenLedgerFormula.compilePlan(this.cells);
        }

        public int cols() { return cols; }
        public int rows() { return rows; }
        public int decimals() { return decimals; }
        public boolean showHeaders() { return showHeaders; }
        public Map<CellRef, CellSpec> cells() { return cells; }
        public int referencedInputMask() { return plan.referencedInputMask; }

        WireScreenLedgerFormula.CompiledSheetPlan compiledPlan() { return plan; }

        public CellSpec cellSpec(int col, int row) {
            if (col < 0 || col >= MAX_COLS || row < 0 || row >= MAX_ROWS) {
                return CellSpec.EMPTY;
            }
            return cells.getOrDefault(new CellRef(col, row), CellSpec.EMPTY);
        }

        public CellRef outputBinding(int channel1Based) {
            if (channel1Based < 1 || channel1Based > MAX_OUTPUT_CHANNELS) {
                return null;
            }
            return outputBindings[channel1Based - 1];
        }

        public int boundOutputChannel(int col, int row) {
            for (int i = 0; i < MAX_OUTPUT_CHANNELS; i++) {
                CellRef ref = outputBindings[i];
                if (ref != null && ref.col() == col && ref.row() == row) {
                    return i + 1;
                }
            }
            return 0;
        }

        public LedgerDocument withCell(int col, int row, CellSpec spec) {
            CellRef ref = new CellRef(col, row);
            Map<CellRef, CellSpec> next = new LinkedHashMap<>(cells);
            if (spec == null || spec.isEmpty()) {
                next.remove(ref);
            } else {
                next.put(ref, spec);
            }
            return new LedgerDocument(cols, rows, decimals, showHeaders, next, outputBindings);
        }

        public LedgerDocument withCellEdit(int col, int row, String userInput) {
            return withCell(col, row, CellSpec.fromUserEdit(userInput));
        }

        public LedgerDocument withCheckbox(int col, int row, boolean checked) {
            return withCell(col, row, new CellSpec(checked ? "1" : "0", true));
        }

        public LedgerDocument toggleCheckboxAt(int col, int row) {
            CellSpec cur = cellSpec(col, row);
            if (!cur.checkbox()) {
                return this;
            }
            return withCell(col, row, cur.toggled());
        }

        public LedgerDocument withDimensions(int newCols, int newRows) {
            return new LedgerDocument(newCols, newRows, decimals, showHeaders, cells, outputBindings);
        }

        public LedgerDocument withDecimals(int newDecimals) {
            return new LedgerDocument(cols, rows, newDecimals, showHeaders, cells, outputBindings);
        }

        public LedgerDocument withShowHeaders(boolean newShowHeaders) {
            return new LedgerDocument(cols, rows, decimals, newShowHeaders, cells, outputBindings);
        }

        public LedgerDocument withOutputBinding(int channel1Based, CellRef refOrNull) {
            if (channel1Based < 1 || channel1Based > MAX_OUTPUT_CHANNELS) {
                throw new IllegalArgumentException("Output channel out of bounds: " + channel1Based);
            }
            CellRef[] nextBinds = outputBindings.clone();
            if (refOrNull != null) {
                for (int i = 0; i < MAX_OUTPUT_CHANNELS; i++) {
                    if (refOrNull.equals(nextBinds[i])) {
                        nextBinds[i] = null;
                    }
                }
            }
            nextBinds[channel1Based - 1] = refOrNull;
            return new LedgerDocument(cols, rows, decimals, showHeaders, cells, nextBinds);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof LedgerDocument that)) return false;
            return cols == that.cols
                    && rows == that.rows
                    && decimals == that.decimals
                    && showHeaders == that.showHeaders
                    && Objects.equals(cells, that.cells)
                    && Arrays.equals(outputBindings, that.outputBindings);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(cols, rows, decimals, showHeaders, cells);
            result = 31 * result + Arrays.hashCode(outputBindings);
            return result;
        }
    }

    // ---- Reactive Cache ----

    public static final class ReactiveSheetState {
        private LedgerDocument lastDoc;
        private final WireValue[] lastInputs = filledZeros(MAX_INPUT_CHANNELS);
        private int lastSelCol = Integer.MIN_VALUE;
        private int lastSelRow = Integer.MIN_VALUE;
        private LedgerSnapshot cached;
        private long evalCount = 0L;

        public LedgerSnapshot evaluateIfDirty(
                LedgerDocument doc,
                WireValue[] inputs,
                int selectedCol,
                int selectedRow
        ) {
            LedgerDocument safeDoc = doc == null ? LedgerDocument.DEFAULT : doc;
            boolean dirty = cached == null
                    || !safeDoc.equals(lastDoc)
                    || selectedCol != lastSelCol
                    || selectedRow != lastSelRow;

            if (!dirty) {
                int mask = safeDoc.referencedInputMask();
                for (int i = 0; i < MAX_INPUT_CHANNELS; i++) {
                    if ((mask & (1 << i)) == 0) {
                        continue;
                    }
                    WireValue cur = inputAt(inputs, i);
                    if (!Objects.equals(cur, lastInputs[i])) {
                        dirty = true;
                        break;
                    }
                }
            }

            if (!dirty) {
                return cached;
            }

            for (int i = 0; i < MAX_INPUT_CHANNELS; i++) {
                lastInputs[i] = inputAt(inputs, i);
            }
            lastDoc = safeDoc;
            lastSelCol = selectedCol;
            lastSelRow = selectedRow;
            cached = evaluate(safeDoc, inputs, selectedCol, selectedRow);
            evalCount++;
            return cached;
        }

        public long evaluationCount() {
            return evalCount;
        }
    }

    // ---- Compact Pure-Java Codec ----

    public static String encodeCompact(LedgerDocument doc) {
        LedgerDocument safe = doc == null ? LedgerDocument.DEFAULT : doc;
        StringBuilder sb = new StringBuilder(256);
        sb.append("v=").append(SCHEMA_VERSION)
                .append(";cols=").append(safe.cols())
                .append(";rows=").append(safe.rows())
                .append(";dec=").append(safe.decimals())
                .append(";hdr=").append(safe.showHeaders() ? 1 : 0);

        for (int ch = 1; ch <= MAX_OUTPUT_CHANNELS; ch++) {
            CellRef ref = safe.outputBinding(ch);
            if (ref != null) {
                sb.append('\n').append('O').append(ch).append('=').append(ref.format());
            }
        }
        for (Map.Entry<CellRef, CellSpec> e : safe.cells().entrySet()) {
            CellSpec spec = e.getValue();
            sb.append('\n')
                    .append(e.getKey().format())
                    .append('|')
                    .append(spec.checkbox() ? '1' : '0')
                    .append('|')
                    .append(escapeField(spec.raw()));
        }
        String out = sb.toString();
        return out.length() > MAX_COMPACT_SERIALIZED_LEN ? out.substring(0, MAX_COMPACT_SERIALIZED_LEN) : out;
    }

    public static LedgerDocument decodeCompact(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return LedgerDocument.DEFAULT;
        }
        int cols = DEFAULT_COLS;
        int rows = DEFAULT_ROWS;
        int dec = DEFAULT_DECIMALS;
        boolean hdr = true;
        Map<CellRef, CellSpec> cells = new LinkedHashMap<>();
        CellRef[] bindings = new CellRef[MAX_OUTPUT_CHANNELS];

        String[] lines = encoded.split("\\r?\\n");
        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("v=")) {
                for (String part : line.split(";")) {
                    int eq = part.indexOf('=');
                    if (eq <= 0) continue;
                    String k = part.substring(0, eq).trim();
                    String v = part.substring(eq + 1).trim();
                    try {
                        switch (k) {
                            case "cols" -> cols = Integer.parseInt(v);
                            case "rows" -> rows = Integer.parseInt(v);
                            case "dec" -> dec = Integer.parseInt(v);
                            case "hdr" -> hdr = !v.equals("0") && !v.equalsIgnoreCase("false");
                            default -> {}
                        }
                    } catch (NumberFormatException ignored) {}
                }
                continue;
            }
            if (line.length() >= 3 && line.charAt(0) == 'O') {
                int eq = line.indexOf('=');
                if (eq > 1) {
                    try {
                        int ch = Integer.parseInt(line.substring(1, eq));
                        CellRef ref = CellRef.parse(line.substring(eq + 1));
                        if (ch >= 1 && ch <= MAX_OUTPUT_CHANNELS && ref != null) {
                            bindings[ch - 1] = ref;
                        }
                    } catch (NumberFormatException ignored) {}
                    continue;
                }
            }
            int p1 = line.indexOf('|');
            if (p1 <= 0) continue;
            int p2 = line.indexOf('|', p1 + 1);
            if (p2 <= p1) continue;
            CellRef ref = CellRef.parse(line.substring(0, p1));
            if (ref == null) continue;
            boolean checkbox = line.substring(p1 + 1, p2).equals("1");
            String raw = unescapeField(line.substring(p2 + 1));
            CellSpec spec = new CellSpec(raw, checkbox);
            if (!spec.isEmpty()) {
                cells.put(ref, spec);
            }
        }
        return new LedgerDocument(cols, rows, dec, hdr, cells, bindings);
    }

    private static String escapeField(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length() + 4);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\t' -> sb.append("\\t");
                case '|' -> sb.append("\\p");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String unescapeField(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                switch (next) {
                    case '\\' -> sb.append('\\');
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'p' -> sb.append('|');
                    default -> sb.append(next);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    // ---- Evaluation Engine ----

    public static LedgerSnapshot evaluate(
            LedgerDocument doc,
            WireValue[] inputs,
            int selectedCol,
            int selectedRow
    ) {
        LedgerDocument safeDoc = doc == null ? LedgerDocument.DEFAULT : doc;
        WireScreenLedgerFormula.CompiledSheetPlan plan = safeDoc.compiledPlan();
        WireScreenLedgerFormula.EvalContext ctx = new WireScreenLedgerFormula.EvalContext(plan, inputs);
        EvaluatedCell[] outCells = new EvaluatedCell[MAX_CELLS];
        Arrays.fill(outCells, EvaluatedCell.BLANK);

        for (int r = 0; r < MAX_ROWS; r++) {
            for (int c = 0; c < MAX_COLS; c++) {
                int idx = cellIndex(c, r);
                CellSpec spec = plan.specs[idx];
                int boundCh = safeDoc.boundOutputChannel(c, r);
                if (spec == null && boundCh == 0) {
                    continue;
                }
                if (spec == null) {
                    outCells[idx] = new EvaluatedCell(WireValue.ZERO, "", CellError.NONE, false, false, false, boundCh);
                    continue;
                }
                WireScreenLedgerFormula.EvalVal ev = ctx.evalCell(idx);
                if (ev.error() != CellError.NONE) {
                    outCells[idx] = new EvaluatedCell(
                            WireValue.ZERO,
                            ev.error().badge(),
                            ev.error(),
                            spec.checkbox(),
                            spec.isChecked(),
                            spec.isFormula(),
                            boundCh
                    );
                } else if (spec.checkbox()) {
                    boolean checked = ev.value().asBoolean();
                    outCells[idx] = new EvaluatedCell(
                            WireValue.ofBoolean(checked),
                            checked ? "[X]" : "[ ]",
                            CellError.NONE,
                            true,
                            checked,
                            false,
                            boundCh
                    );
                } else if (ev.empty()) {
                    outCells[idx] = new EvaluatedCell(WireValue.ZERO, "", CellError.NONE, false, false, spec.isFormula(), boundCh);
                } else if (ev.value().type() == PortType.STRING) {
                    outCells[idx] = new EvaluatedCell(
                            ev.value(),
                            truncateDisplay(ev.value().asString()),
                            CellError.NONE,
                            false,
                            false,
                            spec.isFormula(),
                            boundCh
                    );
                } else {
                    double sanitized = WireValue.sanitize(ev.value().asNumber());
                    WireValue clean = WireValue.ofNumber(sanitized);
                    outCells[idx] = new EvaluatedCell(
                            clean,
                            truncateDisplay(formatLedgerNumber(sanitized, safeDoc.decimals())),
                            CellError.NONE,
                            false,
                            false,
                            spec.isFormula(),
                            boundCh
                    );
                }
            }
        }

        int selCol1 = 0;
        int selRow1 = 0;
        WireValue selVal = WireValue.ZERO;
        if (selectedCol >= 0 && selectedCol < safeDoc.cols() && selectedRow >= 0 && selectedRow < safeDoc.rows()) {
            selCol1 = selectedCol + 1;
            selRow1 = selectedRow + 1;
            EvaluatedCell ec = outCells[cellIndex(selectedCol, selectedRow)];
            selVal = (ec != null && ec.error() == CellError.NONE) ? ec.value() : WireValue.ZERO;
        }

        boolean[] outPresent = new boolean[MAX_OUTPUT_CHANNELS];
        WireValue[] outVals = filledZeros(MAX_OUTPUT_CHANNELS);
        for (int i = 0; i < MAX_OUTPUT_CHANNELS; i++) {
            CellRef bind = safeDoc.outputBindings[i];
            if (bind != null) {
                outPresent[i] = true;
                EvaluatedCell ec = outCells[bind.flatIndex()];
                outVals[i] = (ec != null && ec.error() == CellError.NONE) ? ec.value() : WireValue.ZERO;
            }
        }

        return new LedgerSnapshot(safeDoc.cols(), safeDoc.rows(), outCells, selCol1, selRow1, selVal, outPresent, outVals);
    }

    public static String formatLedgerNumber(double value, int decimals) {
        double v = WireValue.sanitize(value);
        if (Math.abs(v) < EPS) {
            return "0";
        }
        if (Math.abs(v) >= 1e9) {
            return String.format(Locale.ROOT, "%.2e", v);
        }
        int dec = clampInt(decimals, 0, 4);
        String fmt = String.format(Locale.ROOT, "%." + dec + "f", v);
        if (dec > 0 && fmt.indexOf('.') >= 0) {
            int end = fmt.length();
            while (end > 0 && fmt.charAt(end - 1) == '0') {
                end--;
            }
            if (end > 0 && fmt.charAt(end - 1) == '.') {
                end--;
            }
            fmt = fmt.substring(0, end);
        }
        return fmt.equals("-0") ? "0" : fmt;
    }

    private static String truncateDisplay(String s) {
        if (s == null) return "";
        return s.length() > MAX_CELL_DISPLAY_LEN ? s.substring(0, MAX_CELL_DISPLAY_LEN - 1) + "…" : s;
    }

    // ---- Viewport, Row-Window & Touch Hit-Testing ----

    public record LedgerViewportMetrics(
            int totalCols,
            int totalRows,
            int scrollCol,
            int scrollRow,
            int visibleCols,
            int visibleRows,
            boolean showHeaders,
            boolean needsHScroll,
            boolean needsVScroll,
            float headerColW,
            float headerRowH,
            float cellW,
            float cellH,
            float vScrollW,
            float hScrollH
    ) {}

    public enum TouchHitKind {
        CELL,
        SCROLL_UP,
        SCROLL_DOWN,
        SCROLL_LEFT,
        SCROLL_RIGHT,
        HEADER_OR_NONE
    }

    public record LedgerTouchHit(TouchHitKind kind, int col, int row) {
        public static final LedgerTouchHit NONE = new LedgerTouchHit(TouchHitKind.HEADER_OR_NONE, -1, -1);
    }

    public static LedgerViewportMetrics computeViewport(
            float widthPx,
            float heightPx,
            int totalCols,
            int totalRows,
            boolean showHeaders,
            int scrollCol,
            int scrollRow
    ) {
        int safeCols = clampInt(totalCols, 1, MAX_COLS);
        int safeRows = clampInt(totalRows, 1, MAX_ROWS);
        float w = Math.max(24.0f, widthPx);
        float h = Math.max(20.0f, heightPx);

        float headerColW = showHeaders ? 14.0f : 0.0f;
        float headerRowH = showHeaders ? 10.0f : 0.0f;
        float minCellW = 22.0f;
        float minCellH = 11.0f;

        float availW = Math.max(minCellW, w - headerColW);
        float availH = Math.max(minCellH, h - headerRowH);

        int visCols = clampInt((int) Math.floor(availW / minCellW), 1, safeCols);
        int visRows = clampInt((int) Math.floor(availH / minCellH), 1, safeRows);
        boolean needsH = visCols < safeCols;
        boolean needsV = visRows < safeRows;

        float vScrollW = needsV ? 7.0f : 0.0f;
        float hScrollH = needsH ? 7.0f : 0.0f;

        if (needsV || needsH) {
            availW = Math.max(minCellW, w - headerColW - vScrollW);
            availH = Math.max(minCellH, h - headerRowH - hScrollH);
            visCols = clampInt((int) Math.floor(availW / minCellW), 1, safeCols);
            visRows = clampInt((int) Math.floor(availH / minCellH), 1, safeRows);
            needsH = visCols < safeCols;
            needsV = visRows < safeRows;
            vScrollW = needsV ? 7.0f : 0.0f;
            hScrollH = needsH ? 7.0f : 0.0f;
            availW = Math.max(minCellW, w - headerColW - vScrollW);
            availH = Math.max(minCellH, h - headerRowH - hScrollH);
        }

        int maxScrollCol = Math.max(0, safeCols - visCols);
        int maxScrollRow = Math.max(0, safeRows - visRows);
        int clampedSC = clampInt(scrollCol, 0, maxScrollCol);
        int clampedSR = clampInt(scrollRow, 0, maxScrollRow);

        float cellW = availW / visCols;
        float cellH = availH / visRows;

        return new LedgerViewportMetrics(
                safeCols, safeRows, clampedSC, clampedSR, visCols, visRows,
                showHeaders, needsH, needsV, headerColW, headerRowH, cellW, cellH, vScrollW, hScrollH
        );
    }

    public static int resolveRowWindow(
            int currentScrollRow,
            boolean wireConnected,
            double wiredRowValue,
            int lastWiredRowValue,
            int totalRows,
            int visibleRows
    ) {
        int maxScroll = Math.max(0, totalRows - Math.max(1, visibleRows));
        int safeCurrent = clampInt(currentScrollRow, 0, maxScroll);
        if (!wireConnected || !Double.isFinite(wiredRowValue)) {
            return safeCurrent;
        }
        int nextWire = (int) Math.floor(wiredRowValue + 0.5);
        if (nextWire != lastWiredRowValue) {
            return clampInt(nextWire, 0, maxScroll);
        }
        return safeCurrent;
    }

    public static LedgerTouchHit hitTestTouch(LedgerViewportMetrics vp, double localU, double localV) {
        if (vp == null || !Double.isFinite(localU) || !Double.isFinite(localV)) {
            return LedgerTouchHit.NONE;
        }
        double u = Math.max(0.0, Math.min(1.0, localU));
        double v = Math.max(0.0, Math.min(1.0, localV));

        float gridW = vp.visibleCols() * vp.cellW();
        float gridH = vp.visibleRows() * vp.cellH();
        float totalW = vp.headerColW() + gridW + vp.vScrollW();
        float totalH = vp.headerRowH() + gridH + vp.hScrollH();

        double px = u * totalW;
        double py = v * totalH;

        if (vp.needsVScroll() && px >= vp.headerColW() + gridW) {
            return new LedgerTouchHit(py < totalH * 0.5 ? TouchHitKind.SCROLL_UP : TouchHitKind.SCROLL_DOWN, -1, -1);
        }
        if (vp.needsHScroll() && py >= vp.headerRowH() + gridH) {
            return new LedgerTouchHit(px < totalW * 0.5 ? TouchHitKind.SCROLL_LEFT : TouchHitKind.SCROLL_RIGHT, -1, -1);
        }
        if (px < vp.headerColW() || py < vp.headerRowH()) {
            return LedgerTouchHit.NONE;
        }
        int c = clampInt((int) Math.floor((px - vp.headerColW()) / vp.cellW()), 0, vp.visibleCols() - 1);
        int r = clampInt((int) Math.floor((py - vp.headerRowH()) / vp.cellH()), 0, vp.visibleRows() - 1);
        return new LedgerTouchHit(TouchHitKind.CELL, vp.scrollCol() + c, vp.scrollRow() + r);
    }


    // ---- Shared Utilities ----

    static WireValue inputAt(WireValue[] inputs, int idx) {
        if (inputs == null || idx < 0 || idx >= inputs.length || inputs[idx] == null) {
            return WireValue.ZERO;
        }
        return inputs[idx];
    }

    private static WireValue[] filledZeros(int size) {
        WireValue[] arr = new WireValue[size];
        Arrays.fill(arr, WireValue.ZERO);
        return arr;
    }

    static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static Double tryParseFiniteDouble(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            double d = Double.parseDouble(raw);
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String sanitizeRaw(String raw, int maxLen) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLen));
        for (int i = 0; i < raw.length() && sb.length() < maxLen; i++) {
            char c = raw.charAt(i);
            if (c >= 32 && c != 127) {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }
}

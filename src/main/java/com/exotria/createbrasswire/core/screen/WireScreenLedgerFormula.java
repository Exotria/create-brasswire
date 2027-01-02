package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.screen.WireScreenLedger.CellError;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.CellRange;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.CellRef;
import com.exotria.createbrasswire.core.screen.WireScreenLedger.CellSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.exotria.createbrasswire.core.screen.WireScreenLedger.*;

/**
 * Package-private compiled AST formula engine, 4-token range-vs-ternary parser, and static
 * bitmask + dynamic {@code #CYCLE!} detector backing {@link WireScreenLedger}.
 *
 * <p>Kept strictly pure-Java (zero Minecraft imports) alongside {@link WireScreenLedger}.
 */
final class WireScreenLedgerFormula {

    private WireScreenLedgerFormula() {}

    // ---- Internal Compiled Sheet Plan & AST ----

    record EvalVal(WireValue value, CellError error, boolean empty, boolean numericCapable) {
        static final EvalVal EMPTY = new EvalVal(WireValue.ZERO, CellError.NONE, true, false);

        static EvalVal num(double n) {
            return new EvalVal(WireValue.ofNumber(WireValue.sanitize(n)), CellError.NONE, false, true);
        }

        static EvalVal str(String s) {
            return new EvalVal(WireValue.ofString(s == null ? "" : s, MAX_CELL_LEN), CellError.NONE, false, false);
        }

        static EvalVal ofWire(WireValue v) {
            if (v == null) return num(0.0);
            if (v.type() == PortType.STRING) return str(v.asString());
            return num(v.asNumber());
        }

        static EvalVal err(CellError e) {
            return new EvalVal(WireValue.ZERO, e == null ? CellError.SYNTAX : e, false, false);
        }

        boolean isError() {
            return error != CellError.NONE;
        }
    }

    private record CompiledCell(
            Expr expr,
            CellError compileError,
            long depsLo,
            long depsHi,
            int inputMask
    ) {}

    static final class CompiledSheetPlan {
        final CellSpec[] specs = new CellSpec[MAX_CELLS];
        final CompiledCell[] compiled = new CompiledCell[MAX_CELLS];
        final boolean[] inStaticCycle = new boolean[MAX_CELLS];
        int referencedInputMask = 0;
    }

    static CompiledSheetPlan compilePlan(Map<CellRef, CellSpec> cells) {
        CompiledSheetPlan plan = new CompiledSheetPlan();
        for (Map.Entry<CellRef, CellSpec> e : cells.entrySet()) {
            CellRef ref = e.getKey();
            CellSpec spec = e.getValue();
            int idx = ref.flatIndex();
            plan.specs[idx] = spec;

            if (spec.checkbox()) {
                EvalVal val = EvalVal.num(spec.isChecked() ? 1.0 : 0.0);
                plan.compiled[idx] = new CompiledCell(ctx -> val, CellError.NONE, 0L, 0L, 0);
            } else if (spec.isFormula()) {
                String exprText = spec.raw().substring(1).trim();
                CompiledCell cc = compileFormula(exprText, ref.col(), ref.row());
                plan.compiled[idx] = cc;
                plan.referencedInputMask |= cc.inputMask();
            } else {
                Double parsed = tryParseFiniteDouble(spec.raw());
                EvalVal val = parsed != null ? EvalVal.num(parsed) : EvalVal.str(spec.raw());
                plan.compiled[idx] = new CompiledCell(ctx -> val, CellError.NONE, 0L, 0L, 0);
            }
        }

        // Static reachability DFS using 2x64-bit masks to detect any u ->+ u cycle once per edit
        for (int u = 0; u < MAX_CELLS; u++) {
            CompiledCell root = plan.compiled[u];
            if (root == null || root.compileError() != CellError.NONE || (root.depsLo() == 0L && root.depsHi() == 0L)) {
                continue;
            }
            if (canReachSelf(plan, u)) {
                plan.inStaticCycle[u] = true;
            }
        }
        return plan;
    }

    private static boolean canReachSelf(CompiledSheetPlan plan, int startIdx) {
        long visitedLo = 0L;
        long visitedHi = 0L;
        int[] stack = new int[MAX_CELLS];
        int sp = 0;

        CompiledCell start = plan.compiled[startIdx];
        long dLo = start.depsLo();
        long dHi = start.depsHi();
        for (int i = 0; i < 64; i++) {
            if ((dLo & (1L << i)) != 0L) {
                if (i == startIdx) return true;
                visitedLo |= (1L << i);
                stack[sp++] = i;
            }
        }
        for (int i = 0; i < 64; i++) {
            if ((dHi & (1L << i)) != 0L) {
                int idx = 64 + i;
                if (idx == startIdx) return true;
                visitedHi |= (1L << i);
                stack[sp++] = idx;
            }
        }

        while (sp > 0) {
            int cur = stack[--sp];
            CompiledCell cc = plan.compiled[cur];
            if (cc == null || cc.compileError() != CellError.NONE) {
                continue;
            }
            long cLo = cc.depsLo();
            long cHi = cc.depsHi();
            for (int i = 0; i < 64; i++) {
                if ((cLo & (1L << i)) != 0L) {
                    if (i == startIdx) return true;
                    long bit = 1L << i;
                    if ((visitedLo & bit) == 0L) {
                        visitedLo |= bit;
                        stack[sp++] = i;
                    }
                }
            }
            for (int i = 0; i < 64; i++) {
                if ((cHi & (1L << i)) != 0L) {
                    int idx = 64 + i;
                    if (idx == startIdx) return true;
                    long bit = 1L << i;
                    if ((visitedHi & bit) == 0L) {
                        visitedHi |= bit;
                        stack[sp++] = idx;
                    }
                }
            }
        }
        return false;
    }

    static final class EvalContext {
        private static final byte UNVISITED = 0;
        private static final byte VISITING = 1;
        private static final byte VISITED = 2;

        final CompiledSheetPlan plan;
        final WireValue[] inputs;
        final byte[] visitState = new byte[MAX_CELLS];
        final EvalVal[] memo = new EvalVal[MAX_CELLS];

        EvalContext(CompiledSheetPlan plan, WireValue[] inputs) {
            this.plan = plan;
            this.inputs = inputs;
        }

        EvalVal evalCell(int idx) {
            if (idx < 0 || idx >= MAX_CELLS) {
                return EvalVal.err(CellError.REF);
            }
            if (visitState[idx] == VISITED) {
                return memo[idx];
            }
            if (plan.inStaticCycle[idx] || visitState[idx] == VISITING) {
                EvalVal cyc = EvalVal.err(CellError.CYCLE);
                memo[idx] = cyc;
                visitState[idx] = VISITED;
                return cyc;
            }
            CompiledCell cc = plan.compiled[idx];
            if (cc == null) {
                memo[idx] = EvalVal.EMPTY;
                visitState[idx] = VISITED;
                return EvalVal.EMPTY;
            }
            if (cc.compileError() != CellError.NONE) {
                EvalVal err = EvalVal.err(cc.compileError());
                memo[idx] = err;
                visitState[idx] = VISITED;
                return err;
            }
            visitState[idx] = VISITING;
            EvalVal res;
            try {
                res = cc.expr().eval(this);
                if (res == null) {
                    res = EvalVal.EMPTY;
                }
            } catch (RuntimeException ex) {
                res = EvalVal.err(CellError.SYNTAX);
            }
            memo[idx] = res;
            visitState[idx] = VISITED;
            return res;
        }

        EvalVal getInput(int ch1Based) {
            if (ch1Based < 1 || ch1Based > MAX_INPUT_CHANNELS) {
                return EvalVal.err(CellError.REF);
            }
            return EvalVal.ofWire(inputAt(inputs, ch1Based - 1));
        }
    }

    // ---- Tokenizer & Recursive-Descent Parser ----

    @FunctionalInterface
    private interface Expr {
        EvalVal eval(EvalContext ctx);
    }

    private sealed interface FnArg permits ScalarArg, RangeArg, BadRangeArg {}
    private record ScalarArg(Expr expr) implements FnArg {}
    private record RangeArg(CellRange range) implements FnArg {}
    private record BadRangeArg() implements FnArg {}

    private enum TokenType {
        NUMBER, STRING, IDENT,
        PLUS, MINUS, STAR, SLASH, PERCENT, CARET,
        BANG, LT, LE, GT, GE, EQ, NE, AND, OR,
        QUESTION, COLON, LPAREN, RPAREN, COMMA,
        EOF
    }

    private record Token(TokenType type, String text, double numberValue) {}

    private static final class ParseException extends RuntimeException {
        ParseException(String message) { super(message); }
    }

    private static CompiledCell compileFormula(String expr, int selfCol, int selfRow) {
        if (expr == null || expr.isEmpty()) {
            return new CompiledCell(null, CellError.SYNTAX, 0L, 0L, 0);
        }
        try {
            List<Token> tokens = tokenize(expr);
            Parser parser = new Parser(tokens, selfCol, selfRow);
            Expr root = parser.parseExpression(0);
            if (parser.peek(0).type() != TokenType.EOF) {
                return new CompiledCell(null, CellError.SYNTAX, 0L, 0L, 0);
            }
            return new CompiledCell(root, CellError.NONE, parser.depsLo, parser.depsHi, parser.inputMask);
        } catch (ParseException ex) {
            return new CompiledCell(null, CellError.SYNTAX, 0L, 0L, 0);
        }
    }

    private static List<Token> tokenize(String s) {
        List<Token> out = new ArrayList<>();
        int i = 0;
        int n = s.length();
        while (i < n) {
            char ch = s.charAt(i);
            if (Character.isWhitespace(ch)) {
                i++;
                continue;
            }
            if (ch == '"') {
                i++;
                StringBuilder sb = new StringBuilder();
                boolean closed = false;
                while (i < n) {
                    char c = s.charAt(i++);
                    if (c == '\\' && i < n) {
                        char esc = s.charAt(i++);
                        if (esc == '"' || esc == '\\') {
                            sb.append(esc);
                        } else if (esc == 'n') {
                            sb.append('\n');
                        } else {
                            sb.append(esc);
                        }
                    } else if (c == '"') {
                        closed = true;
                        break;
                    } else {
                        sb.append(c);
                    }
                }
                if (!closed) {
                    throw new ParseException("Unclosed string literal");
                }
                out.add(new Token(TokenType.STRING, sb.toString(), 0.0));
                continue;
            }
            if (Character.isDigit(ch) || (ch == '.' && i + 1 < n && Character.isDigit(s.charAt(i + 1)))) {
                int start = i;
                boolean hasDot = false;
                while (i < n) {
                    char c = s.charAt(i);
                    if (Character.isDigit(c)) {
                        i++;
                    } else if (c == '.' && !hasDot) {
                        hasDot = true;
                        i++;
                    } else {
                        break;
                    }
                }
                if (i < n && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                    i++;
                    if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
                        i++;
                    }
                    int expStart = i;
                    while (i < n && Character.isDigit(s.charAt(i))) {
                        i++;
                    }
                    if (i == expStart) {
                        throw new ParseException("Invalid exponent");
                    }
                }
                String numStr = s.substring(start, i);
                try {
                    out.add(new Token(TokenType.NUMBER, numStr, Double.parseDouble(numStr)));
                } catch (NumberFormatException ex) {
                    throw new ParseException("Invalid number");
                }
                continue;
            }
            if (Character.isLetter(ch) || ch == '_' || ch == '$') {
                int start = i;
                while (i < n) {
                    char c = s.charAt(i);
                    if (Character.isLetterOrDigit(c) || c == '_' || c == '$') {
                        i++;
                    } else {
                        break;
                    }
                }
                out.add(new Token(TokenType.IDENT, s.substring(start, i), 0.0));
                continue;
            }
            if (i + 1 < n) {
                String two = s.substring(i, i + 2);
                TokenType tt = switch (two) {
                    case "<=" -> TokenType.LE;
                    case ">=" -> TokenType.GE;
                    case "==" -> TokenType.EQ;
                    case "!=" -> TokenType.NE;
                    case "&&" -> TokenType.AND;
                    case "||" -> TokenType.OR;
                    default -> null;
                };
                if (tt != null) {
                    out.add(new Token(tt, two, 0.0));
                    i += 2;
                    continue;
                }
            }
            TokenType single = switch (ch) {
                case '+' -> TokenType.PLUS;
                case '-' -> TokenType.MINUS;
                case '*' -> TokenType.STAR;
                case '/' -> TokenType.SLASH;
                case '%' -> TokenType.PERCENT;
                case '^' -> TokenType.CARET;
                case '!' -> TokenType.BANG;
                case '<' -> TokenType.LT;
                case '>' -> TokenType.GT;
                case '?' -> TokenType.QUESTION;
                case ':' -> TokenType.COLON;
                case '(' -> TokenType.LPAREN;
                case ')' -> TokenType.RPAREN;
                case ',' -> TokenType.COMMA;
                default -> null;
            };
            if (single == null) {
                throw new ParseException("Unexpected char");
            }
            out.add(new Token(single, String.valueOf(ch), 0.0));
            i++;
        }
        out.add(new Token(TokenType.EOF, "", 0.0));
        return out;
    }

    private static boolean isCellLikeIdent(Token t) {
        if (t.type() != TokenType.IDENT) {
            return false;
        }
        return CELL_LIKE_PATTERN.matcher(t.text()).matches()
                && !INPUT_REF_PATTERN.matcher(t.text()).matches();
    }

    private static final class Parser {
        private final List<Token> tokens;
        private final int selfCol;
        private final int selfRow;
        private int pos = 0;
        long depsLo = 0L;
        long depsHi = 0L;
        int inputMask = 0;

        Parser(List<Token> tokens, int selfCol, int selfRow) {
            this.tokens = tokens;
            this.selfCol = selfCol;
            this.selfRow = selfRow;
        }

        Token peek(int offset) {
            int idx = pos + offset;
            if (idx < 0 || idx >= tokens.size()) {
                return tokens.get(tokens.size() - 1);
            }
            return tokens.get(idx);
        }

        Token next() {
            Token t = peek(0);
            if (t.type() != TokenType.EOF) {
                pos++;
            }
            return t;
        }

        boolean match(TokenType type) {
            if (peek(0).type() == type) {
                pos++;
                return true;
            }
            return false;
        }

        void expect(TokenType type, String msg) {
            if (!match(type)) {
                throw new ParseException(msg);
            }
        }

        void recordDep(int flatIdx) {
            if (flatIdx < 64) {
                depsLo |= (1L << flatIdx);
            } else {
                depsHi |= (1L << (flatIdx - 64));
            }
        }

        Expr parseExpression(int depth) {
            if (depth > MAX_AST_DEPTH) {
                throw new ParseException("Nesting too deep");
            }
            return parseTernary(depth + 1);
        }

        private Expr parseTernary(int depth) {
            Expr cond = parseOr(depth);
            if (match(TokenType.QUESTION)) {
                Expr thenExpr = parseExpression(depth + 1);
                expect(TokenType.COLON, "Expected ':'");
                Expr elseExpr = parseExpression(depth + 1);
                return ctx -> {
                    EvalVal c = cond.eval(ctx);
                    if (c.isError()) return c;
                    return c.value().asBoolean() ? thenExpr.eval(ctx) : elseExpr.eval(ctx);
                };
            }
            return cond;
        }

        private Expr parseOr(int depth) {
            Expr left = parseAnd(depth);
            while (match(TokenType.OR)) {
                Expr a = left;
                Expr b = parseAnd(depth);
                left = ctx -> {
                    EvalVal va = a.eval(ctx);
                    if (va.isError()) return va;
                    if (va.value().asBoolean()) return EvalVal.num(1.0);
                    EvalVal vb = b.eval(ctx);
                    if (vb.isError()) return vb;
                    return EvalVal.num(vb.value().asBoolean() ? 1.0 : 0.0);
                };
            }
            return left;
        }

        private Expr parseAnd(int depth) {
            Expr left = parseComparison(depth);
            while (match(TokenType.AND)) {
                Expr a = left;
                Expr b = parseComparison(depth);
                left = ctx -> {
                    EvalVal va = a.eval(ctx);
                    if (va.isError()) return va;
                    if (!va.value().asBoolean()) return EvalVal.num(0.0);
                    EvalVal vb = b.eval(ctx);
                    if (vb.isError()) return vb;
                    return EvalVal.num(vb.value().asBoolean() ? 1.0 : 0.0);
                };
            }
            return left;
        }

        private Expr parseComparison(int depth) {
            Expr left = parseAdditive(depth);
            while (true) {
                TokenType tt = peek(0).type();
                if (tt != TokenType.LT && tt != TokenType.LE && tt != TokenType.GT
                        && tt != TokenType.GE && tt != TokenType.EQ && tt != TokenType.NE) {
                    break;
                }
                next();
                Expr a = left;
                Expr b = parseAdditive(depth);
                left = ctx -> {
                    EvalVal va = a.eval(ctx);
                    if (va.isError()) return va;
                    EvalVal vb = b.eval(ctx);
                    if (vb.isError()) return vb;
                    if ((tt == TokenType.EQ || tt == TokenType.NE)
                            && (va.value().type() == PortType.STRING || vb.value().type() == PortType.STRING)
                            && (!va.numericCapable() || !vb.numericCapable())) {
                        boolean eq = va.value().asString().equals(vb.value().asString());
                        return EvalVal.num((tt == TokenType.EQ ? eq : !eq) ? 1.0 : 0.0);
                    }
                    double x = va.value().asNumber();
                    double y = vb.value().asNumber();
                    boolean res = switch (tt) {
                        case LT -> x < y;
                        case LE -> x <= y;
                        case GT -> x > y;
                        case GE -> x >= y;
                        case EQ -> Math.abs(x - y) <= EQ_EPS;
                        default -> Math.abs(x - y) > EQ_EPS;
                    };
                    return EvalVal.num(res ? 1.0 : 0.0);
                };
            }
            return left;
        }

        private Expr parseAdditive(int depth) {
            Expr left = parseMultiplicative(depth);
            while (peek(0).type() == TokenType.PLUS || peek(0).type() == TokenType.MINUS) {
                TokenType op = next().type();
                Expr a = left;
                Expr b = parseMultiplicative(depth);
                left = ctx -> {
                    EvalVal va = a.eval(ctx);
                    if (va.isError()) return va;
                    EvalVal vb = b.eval(ctx);
                    if (vb.isError()) return vb;
                    double x = va.value().asNumber();
                    double y = vb.value().asNumber();
                    return EvalVal.num(op == TokenType.PLUS ? x + y : x - y);
                };
            }
            return left;
        }

        private Expr parseMultiplicative(int depth) {
            Expr left = parsePower(depth);
            while (peek(0).type() == TokenType.STAR || peek(0).type() == TokenType.SLASH || peek(0).type() == TokenType.PERCENT) {
                TokenType op = next().type();
                Expr a = left;
                Expr b = parsePower(depth);
                left = ctx -> {
                    EvalVal va = a.eval(ctx);
                    if (va.isError()) return va;
                    EvalVal vb = b.eval(ctx);
                    if (vb.isError()) return vb;
                    double x = va.value().asNumber();
                    double y = vb.value().asNumber();
                    if (op == TokenType.STAR) {
                        return EvalVal.num(x * y);
                    }
                    if (Math.abs(y) <= EPS) {
                        return EvalVal.num(0.0);
                    }
                    return EvalVal.num(op == TokenType.SLASH ? x / y : x % y);
                };
            }
            return left;
        }

        private Expr parsePower(int depth) {
            Expr base = parseUnary(depth);
            if (match(TokenType.CARET)) {
                Expr exp = parsePower(depth + 1);
                return ctx -> {
                    EvalVal vb = base.eval(ctx);
                    if (vb.isError()) return vb;
                    EvalVal ve = exp.eval(ctx);
                    if (ve.isError()) return ve;
                    return EvalVal.num(Math.pow(vb.value().asNumber(), ve.value().asNumber()));
                };
            }
            return base;
        }

        private Expr parseUnary(int depth) {
            if (depth > MAX_AST_DEPTH) {
                throw new ParseException("Nesting too deep");
            }
            if (match(TokenType.MINUS)) {
                Expr inner = parseUnary(depth + 1);
                return ctx -> {
                    EvalVal v = inner.eval(ctx);
                    return v.isError() ? v : EvalVal.num(-v.value().asNumber());
                };
            }
            if (match(TokenType.PLUS)) {
                return parseUnary(depth + 1);
            }
            if (match(TokenType.BANG)) {
                Expr inner = parseUnary(depth + 1);
                return ctx -> {
                    EvalVal v = inner.eval(ctx);
                    return v.isError() ? v : EvalVal.num(v.value().asBoolean() ? 0.0 : 1.0);
                };
            }
            return parsePrimary(depth);
        }

        private Expr parsePrimary(int depth) {
            Token t = peek(0);
            if (t.type() == TokenType.NUMBER) {
                next();
                EvalVal lit = EvalVal.num(t.numberValue());
                return ctx -> lit;
            }
            if (t.type() == TokenType.STRING) {
                next();
                EvalVal lit = EvalVal.str(t.text());
                return ctx -> lit;
            }
            if (t.type() == TokenType.LPAREN) {
                next();
                Expr inner = parseExpression(depth + 1);
                expect(TokenType.RPAREN, "Expected ')'");
                return inner;
            }
            if (t.type() == TokenType.IDENT) {
                next();
                if (match(TokenType.LPAREN)) {
                    List<FnArg> args = new ArrayList<>();
                    if (peek(0).type() != TokenType.RPAREN) {
                        args.add(parseFnArg(depth + 1));
                        while (match(TokenType.COMMA)) {
                            args.add(parseFnArg(depth + 1));
                        }
                    }
                    expect(TokenType.RPAREN, "Expected ')'");
                    return buildFunction(t.text().toUpperCase(Locale.ROOT), args);
                }
                return resolveIdentifier(t.text());
            }
            throw new ParseException("Unexpected token");
        }

        private FnArg parseFnArg(int depth) {
            // 4-token lookahead disambiguates cell ranges (A1:B4) from ternary expressions (C1 ? A1 : A4)
            if (isCellLikeIdent(peek(0))
                    && peek(1).type() == TokenType.COLON
                    && isCellLikeIdent(peek(2))
                    && (peek(3).type() == TokenType.COMMA || peek(3).type() == TokenType.RPAREN)) {
                Token t0 = next();
                next(); // ':'
                Token t2 = next();
                CellRef r0 = CellRef.parse(t0.text());
                CellRef r1 = CellRef.parse(t2.text());
                if (r0 == null || r1 == null) {
                    return new BadRangeArg();
                }
                CellRange range = CellRange.of(r0, r1);
                for (int r = range.r0(); r <= range.r1(); r++) {
                    for (int c = range.c0(); c <= range.c1(); c++) {
                        recordDep(cellIndex(c, r));
                    }
                }
                return new RangeArg(range);
            }
            return new ScalarArg(parseExpression(depth));
        }

        private Expr resolveIdentifier(String raw) {
            if (raw.indexOf('$') < 0) {
                String upper = raw.toUpperCase(Locale.ROOT);
                switch (upper) {
                    case "PI" -> { return ctx -> EvalVal.num(Math.PI); }
                    case "E" -> { return ctx -> EvalVal.num(Math.E); }
                    case "TAU" -> { return ctx -> EvalVal.num(Math.PI * 2.0); }
                    case "TRUE" -> { return ctx -> EvalVal.num(1.0); }
                    case "FALSE" -> { return ctx -> EvalVal.num(0.0); }
                    default -> {}
                }
                var inMatch = INPUT_REF_PATTERN.matcher(raw);
                if (inMatch.matches()) {
                    int ch;
                    try {
                        ch = Integer.parseInt(inMatch.group(1));
                    } catch (NumberFormatException ex) {
                        return ctx -> EvalVal.err(CellError.REF);
                    }
                    if (ch < 1 || ch > MAX_INPUT_CHANNELS) {
                        return ctx -> EvalVal.err(CellError.REF);
                    }
                    inputMask |= (1 << (ch - 1));
                    return ctx -> ctx.getInput(ch);
                }
            }
            if (CELL_LIKE_PATTERN.matcher(raw).matches()) {
                CellRef ref = CellRef.parse(raw);
                if (ref == null) {
                    return ctx -> EvalVal.err(CellError.REF);
                }
                int flat = ref.flatIndex();
                recordDep(flat);
                return ctx -> ctx.evalCell(flat);
            }
            throw new ParseException("Unknown identifier");
        }

        private Expr buildFunction(String name, List<FnArg> args) {
            return switch (name) {
                case "SUM" -> buildAggregate(args, AggOp.SUM);
                case "AVG", "AVERAGE" -> buildAggregate(args, AggOp.AVG);
                case "MIN" -> buildAggregate(args, AggOp.MIN);
                case "MAX" -> buildAggregate(args, AggOp.MAX);
                case "COUNT" -> buildAggregate(args, AggOp.COUNT);
                case "COUNTA" -> buildAggregate(args, AggOp.COUNTA);
                case "ANY" -> buildAggregate(args, AggOp.ANY);
                case "ALL" -> buildAggregate(args, AggOp.ALL);
                case "IF" -> {
                    List<Expr> s = requireScalars(args, 3);
                    yield ctx -> {
                        EvalVal cond = s.get(0).eval(ctx);
                        if (cond.isError()) return cond;
                        return cond.value().asBoolean() ? s.get(1).eval(ctx) : s.get(2).eval(ctx);
                    };
                }
                case "CONCAT" -> {
                    if (args.isEmpty()) throw new ParseException("CONCAT requires args");
                    List<Expr> s = requireAllScalars(args);
                    yield ctx -> {
                        StringBuilder sb = new StringBuilder();
                        for (Expr e : s) {
                            EvalVal ev = e.eval(ctx);
                            if (ev.isError()) return ev;
                            if (ev.value().type() == PortType.STRING) {
                                sb.append(ev.value().asString());
                            } else {
                                sb.append(formatLedgerNumber(ev.value().asNumber(), DEFAULT_DECIMALS));
                            }
                            if (sb.length() >= MAX_CELL_LEN) {
                                break;
                            }
                        }
                        return EvalVal.str(sb.toString());
                    };
                }
                case "IN" -> {
                    Expr chExpr = requireScalars(args, 1).get(0);
                    inputMask = ALL_INPUTS_MASK;
                    yield ctx -> {
                        EvalVal v = chExpr.eval(ctx);
                        if (v.isError()) return v;
                        int ch = (int) Math.round(v.value().asNumber());
                        return ctx.getInput(ch);
                    };
                }
                case "ROW" -> {
                    requireScalars(args, 0);
                    double row1 = selfRow + 1;
                    yield ctx -> EvalVal.num(row1);
                }
                case "COL" -> {
                    requireScalars(args, 0);
                    double col1 = selfCol + 1;
                    yield ctx -> EvalVal.num(col1);
                }
                case "ROUND" -> {
                    if (args.size() == 1) {
                        Expr a = requireScalars(args, 1).get(0);
                        yield ctx -> {
                            EvalVal v = a.eval(ctx);
                            return v.isError() ? v : EvalVal.num(Math.round(v.value().asNumber()));
                        };
                    }
                    List<Expr> s = requireScalars(args, 2);
                    yield ctx -> {
                        EvalVal vx = s.get(0).eval(ctx);
                        if (vx.isError()) return vx;
                        EvalVal vp = s.get(1).eval(ctx);
                        if (vp.isError()) return vp;
                        double x = WireValue.sanitize(vx.value().asNumber());
                        int places = clampInt((int) Math.round(vp.value().asNumber()), 0, 6);
                        double rounded = BigDecimal.valueOf(x).setScale(places, RoundingMode.HALF_UP).doubleValue();
                        return EvalVal.num(rounded);
                    };
                }
                case "ABS" -> unaryNum(args, Math::abs);
                case "SQRT" -> unaryNum(args, x -> x < 0.0 ? 0.0 : Math.sqrt(x));
                case "SIN" -> unaryNum(args, x -> Math.sin(Math.toRadians(x)));
                case "COS" -> unaryNum(args, x -> Math.cos(Math.toRadians(x)));
                case "TAN" -> unaryNum(args, x -> Math.tan(Math.toRadians(x)));
                case "ASIN" -> unaryNum(args, x -> Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, x)))));
                case "ACOS" -> unaryNum(args, x -> Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, x)))));
                case "ATAN" -> unaryNum(args, x -> Math.toDegrees(Math.atan(x)));
                case "FLOOR" -> unaryNum(args, Math::floor);
                case "CEIL" -> unaryNum(args, Math::ceil);
                case "SIGN" -> unaryNum(args, Math::signum);
                case "LN" -> unaryNum(args, x -> x <= 0.0 ? 0.0 : Math.log(x));
                case "LOG10" -> unaryNum(args, x -> x <= 0.0 ? 0.0 : Math.log10(x));
                case "EXP" -> unaryNum(args, Math::exp);
                case "RAD" -> unaryNum(args, Math::toRadians);
                case "DEG" -> unaryNum(args, Math::toDegrees);
                case "POW" -> binaryNum(args, Math::pow);
                case "MOD" -> binaryNum(args, (x, y) -> Math.abs(y) <= EPS ? 0.0 : x % y);
                case "ATAN2" -> binaryNum(args, (y, x) -> Math.toDegrees(Math.atan2(y, x)));
                case "CLAMP" -> {
                    List<Expr> s = requireScalars(args, 3);
                    yield ctx -> {
                        EvalVal vv = s.get(0).eval(ctx);
                        if (vv.isError()) return vv;
                        EvalVal vlo = s.get(1).eval(ctx);
                        if (vlo.isError()) return vlo;
                        EvalVal vhi = s.get(2).eval(ctx);
                        if (vhi.isError()) return vhi;
                        double lo = vlo.value().asNumber();
                        double hi = vhi.value().asNumber();
                        if (lo > hi) { double tmp = lo; lo = hi; hi = tmp; }
                        return EvalVal.num(Math.max(lo, Math.min(hi, vv.value().asNumber())));
                    };
                }
                case "LERP" -> {
                    List<Expr> s = requireScalars(args, 3);
                    yield ctx -> {
                        EvalVal va = s.get(0).eval(ctx);
                        if (va.isError()) return va;
                        EvalVal vb = s.get(1).eval(ctx);
                        if (vb.isError()) return vb;
                        EvalVal vt = s.get(2).eval(ctx);
                        if (vt.isError()) return vt;
                        double a = va.value().asNumber();
                        double b = vb.value().asNumber();
                        double t = vt.value().asNumber();
                        return EvalVal.num(a + (b - a) * t);
                    };
                }
                case "REMAP" -> {
                    List<Expr> s = requireScalars(args, 5);
                    yield ctx -> {
                        EvalVal vv = s.get(0).eval(ctx);
                        if (vv.isError()) return vv;
                        EvalVal vi0 = s.get(1).eval(ctx);
                        if (vi0.isError()) return vi0;
                        EvalVal vi1 = s.get(2).eval(ctx);
                        if (vi1.isError()) return vi1;
                        EvalVal vo0 = s.get(3).eval(ctx);
                        if (vo0.isError()) return vo0;
                        EvalVal vo1 = s.get(4).eval(ctx);
                        if (vo1.isError()) return vo1;
                        double span = vi1.value().asNumber() - vi0.value().asNumber();
                        if (Math.abs(span) <= EPS) {
                            return EvalVal.num(vo0.value().asNumber());
                        }
                        double t = (vv.value().asNumber() - vi0.value().asNumber()) / span;
                        return EvalVal.num(vo0.value().asNumber() + t * (vo1.value().asNumber() - vo0.value().asNumber()));
                    };
                }
                default -> throw new ParseException("Unknown function");
            };
        }

        private enum AggOp { SUM, AVG, MIN, MAX, COUNT, COUNTA, ANY, ALL }

        private static Expr buildAggregate(List<FnArg> args, AggOp op) {
            if (args.isEmpty()) {
                throw new ParseException("Aggregate requires arguments");
            }
            return ctx -> {
                double sum = 0.0;
                double min = Double.POSITIVE_INFINITY;
                double max = Double.NEGATIVE_INFINITY;
                int numCount = 0;
                int nonEmptyCount = 0;
                boolean anyTrue = false;
                boolean allTrue = true;

                for (FnArg arg : args) {
                    if (arg instanceof BadRangeArg) {
                        return EvalVal.err(CellError.REF);
                    }
                    if (arg instanceof RangeArg ra) {
                        CellRange rg = ra.range();
                        for (int r = rg.r0(); r <= rg.r1(); r++) {
                            for (int c = rg.c0(); c <= rg.c1(); c++) {
                                EvalVal ev = ctx.evalCell(cellIndex(c, r));
                                if (ev.isError()) return ev;
                                if (ev.empty()) continue;
                                nonEmptyCount++;
                                boolean b = ev.value().asBoolean();
                                if (b) anyTrue = true; else allTrue = false;
                                if (ev.numericCapable()) {
                                    double n = ev.value().asNumber();
                                    sum += n;
                                    if (n < min) min = n;
                                    if (n > max) max = n;
                                    numCount++;
                                }
                            }
                        }
                    } else if (arg instanceof ScalarArg sa) {
                        EvalVal ev = sa.expr().eval(ctx);
                        if (ev.isError()) return ev;
                        if (ev.empty()) continue;
                        nonEmptyCount++;
                        boolean b = ev.value().asBoolean();
                        if (b) anyTrue = true; else allTrue = false;
                        if (ev.numericCapable()) {
                            double n = ev.value().asNumber();
                            sum += n;
                            if (n < min) min = n;
                            if (n > max) max = n;
                            numCount++;
                        }
                    }
                }
                return switch (op) {
                    case SUM -> EvalVal.num(sum);
                    case AVG -> EvalVal.num(numCount == 0 ? 0.0 : sum / numCount);
                    case MIN -> EvalVal.num(numCount == 0 ? 0.0 : min);
                    case MAX -> EvalVal.num(numCount == 0 ? 0.0 : max);
                    case COUNT -> EvalVal.num(numCount);
                    case COUNTA -> EvalVal.num(nonEmptyCount);
                    case ANY -> EvalVal.num(anyTrue ? 1.0 : 0.0);
                    case ALL -> EvalVal.num(nonEmptyCount > 0 && allTrue ? 1.0 : 0.0);
                };
            };
        }

        private static List<Expr> requireScalars(List<FnArg> args, int expected) {
            if (args.size() != expected) {
                throw new ParseException("Wrong argument count");
            }
            return requireAllScalars(args);
        }

        private static List<Expr> requireAllScalars(List<FnArg> args) {
            List<Expr> out = new ArrayList<>(args.size());
            for (FnArg a : args) {
                if (a instanceof ScalarArg sa) {
                    out.add(sa.expr());
                } else {
                    throw new ParseException("Range not allowed here");
                }
            }
            return out;
        }

        private static Expr unaryNum(List<FnArg> args, java.util.function.DoubleUnaryOperator fn) {
            Expr a = requireScalars(args, 1).get(0);
            return ctx -> {
                EvalVal v = a.eval(ctx);
                return v.isError() ? v : EvalVal.num(fn.applyAsDouble(v.value().asNumber()));
            };
        }

        private static Expr binaryNum(List<FnArg> args, java.util.function.DoubleBinaryOperator fn) {
            List<Expr> s = requireScalars(args, 2);
            return ctx -> {
                EvalVal va = s.get(0).eval(ctx);
                if (va.isError()) return va;
                EvalVal vb = s.get(1).eval(ctx);
                if (vb.isError()) return vb;
                return EvalVal.num(fn.applyAsDouble(va.value().asNumber(), vb.value().asNumber()));
            };
        }
    }
}

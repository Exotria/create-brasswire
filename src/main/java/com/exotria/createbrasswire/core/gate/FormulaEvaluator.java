package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java safe 1-line mathematical & vector expression engine ("E2-Lite") for the {@code formula} gate.
 *
 * <p>Supports variables {@code A, B, C, D} (numbers or {@link Vec3d} with {@code .x/.y/.z} field access),
 * constants {@code PI, E, TAU}, arithmetic/power/comparison/logical/ternary operators, and common
 * math/vector functions ({@code abs, sqrt, sin, cos, tan, asin, acos, atan, atan2, min, max, clamp,
 * lerp, remap, floor, ceil, round, sign, pow, mod, ln, log10, exp, rad, deg, vec, len, norm, dot,
 * cross, dist, if, rand}). All trig functions operate in degrees to match Brasswire's native gate convention.
 *
 * <p>Enforces strict length/depth bounds, sanitizes all {@code NaN}/{@code Infinity} results to {@code 0.0},
 * and caches parsed ASTs in a small bounded LRU map so per-tick evaluation performs zero re-parsing.
 */
public final class FormulaEvaluator {

    public static final int MAX_EXPRESSION_LENGTH = 256;
    public static final int MAX_AST_DEPTH = 24;
    private static final int CACHE_CAPACITY = 64;

    public record EvalResult(WireValue value, boolean valid, String error) {
        public static EvalResult ok(WireValue value) {
            return new EvalResult(value == null ? WireValue.ZERO : value, true, "");
        }

        public static EvalResult fail(String error) {
            return new EvalResult(WireValue.ZERO, false, error == null ? "Syntax error" : error);
        }
    }

    public record Preset(String name, String expression) {}

    /** Curated 1-click example formulas for the Formula Gate config UI help popover. */
    public static final List<Preset> PRESETS = List.of(
            new Preset("Linear Mix", "lerp(A, B, clamp(C, 0, 1))"),
            new Preset("Pythagoras", "sqrt(A^2 + B^2)"),
            new Preset("Deadband Clamp", "abs(A) < 0.05 ? 0 : clamp(A * B, -1, 1)"),
            new Preset("Horiz Speed", "sqrt(A.x^2 + A.z^2)"),
            new Preset("Vector Distance", "dist(A, B)")
    );

    private static final Map<String, CompiledFormula> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(CACHE_CAPACITY, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CompiledFormula> eldest) {
                    return size() > CACHE_CAPACITY;
                }
            }
    );

    private FormulaEvaluator() {}

    public static EvalResult evaluate(String expression, WireValue a, WireValue b, WireValue c, WireValue d) {
        String expr = expression == null ? "" : expression.trim();
        if (expr.isEmpty()) {
            return EvalResult.fail("Empty expression");
        }
        if (expr.length() > MAX_EXPRESSION_LENGTH) {
            return EvalResult.fail("Expression too long (max " + MAX_EXPRESSION_LENGTH + ")");
        }
        CompiledFormula compiled = CACHE.computeIfAbsent(expr, FormulaEvaluator::compile);
        if (!compiled.valid()) {
            return EvalResult.fail(compiled.error());
        }
        try {
            WireValue[] vars = new WireValue[]{
                    a == null ? WireValue.ZERO : a,
                    b == null ? WireValue.ZERO : b,
                    c == null ? WireValue.ZERO : c,
                    d == null ? WireValue.ZERO : d
            };
            WireValue result = sanitizeValue(compiled.root().eval(vars));
            return EvalResult.ok(result);
        } catch (RuntimeException ex) {
            return EvalResult.fail(ex.getMessage() == null ? "Evaluation error" : ex.getMessage());
        }
    }

    private record CompiledFormula(Expr root, boolean valid, String error) {}

    private static CompiledFormula compile(String expr) {
        try {
            List<Token> tokens = tokenize(expr);
            Parser parser = new Parser(tokens);
            Expr root = parser.parseExpression(0);
            if (parser.peek().type != TokenType.EOF) {
                return new CompiledFormula(null, false, "Unexpected token '" + parser.peek().text + "'");
            }
            return new CompiledFormula(root, true, "");
        } catch (ParseException ex) {
            return new CompiledFormula(null, false, ex.getMessage());
        }
    }

    private static WireValue sanitizeValue(WireValue val) {
        if (val == null) {
            return WireValue.ZERO;
        }
        if (val.type() == PortType.VECTOR) {
            Vec3d v = val.asVector();
            return WireValue.ofVector(new Vec3d(
                    WireValue.sanitize(v.x()),
                    WireValue.sanitize(v.y()),
                    WireValue.sanitize(v.z())
            ));
        }
        return WireValue.ofNumber(WireValue.sanitize(val.asNumber()));
    }

    // -------------------------------------------------------------------------
    // Tokenizer
    // -------------------------------------------------------------------------

    private enum TokenType {
        NUMBER, IDENT,
        PLUS, MINUS, STAR, SLASH, PERCENT, CARET,
        BANG, LT, LE, GT, GE, EQ, NE, AND, OR,
        QUESTION, COLON, LPAREN, RPAREN, COMMA, DOT,
        EOF
    }

    private record Token(TokenType type, String text, double numberValue) {}

    private static final class ParseException extends RuntimeException {
        ParseException(String message) {
            super(message);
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
                        throw new ParseException("Invalid scientific notation");
                    }
                }
                String numStr = s.substring(start, i);
                try {
                    out.add(new Token(TokenType.NUMBER, numStr, Double.parseDouble(numStr)));
                } catch (NumberFormatException ex) {
                    throw new ParseException("Invalid number: " + numStr);
                }
                continue;
            }
            if (Character.isLetter(ch) || ch == '_') {
                int start = i;
                while (i < n && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_')) {
                    i++;
                }
                out.add(new Token(TokenType.IDENT, s.substring(start, i), 0.0));
                continue;
            }
            // Two-character operators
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
                case '.' -> TokenType.DOT;
                default -> null;
            };
            if (single == null) {
                throw new ParseException("Unexpected character '" + ch + "'");
            }
            out.add(new Token(single, String.valueOf(ch), 0.0));
            i++;
        }
        out.add(new Token(TokenType.EOF, "", 0.0));
        return out;
    }

    // -------------------------------------------------------------------------
    // Recursive-Descent AST & Parser
    // -------------------------------------------------------------------------

    @FunctionalInterface
    private interface Expr {
        WireValue eval(WireValue[] vars);
    }

    private static final class Parser {
        private final List<Token> tokens;
        private int pos = 0;

        Parser(List<Token> tokens) {
            this.tokens = tokens;
        }

        Token peek() {
            return tokens.get(pos);
        }

        Token next() {
            Token t = tokens.get(pos);
            if (t.type != TokenType.EOF) {
                pos++;
            }
            return t;
        }

        boolean match(TokenType type) {
            if (peek().type == type) {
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

        Expr parseExpression(int depth) {
            if (depth > MAX_AST_DEPTH) {
                throw new ParseException("Expression nested too deeply");
            }
            return parseTernary(depth + 1);
        }

        private Expr parseTernary(int depth) {
            Expr cond = parseOr(depth);
            if (match(TokenType.QUESTION)) {
                Expr thenExpr = parseExpression(depth + 1);
                expect(TokenType.COLON, "Expected ':' in ternary expression");
                Expr elseExpr = parseExpression(depth + 1);
                return vars -> cond.eval(vars).asBoolean() ? thenExpr.eval(vars) : elseExpr.eval(vars);
            }
            return cond;
        }

        private Expr parseOr(int depth) {
            Expr left = parseAnd(depth);
            while (match(TokenType.OR)) {
                Expr a = left;
                Expr b = parseAnd(depth);
                left = vars -> WireValue.ofBoolean(a.eval(vars).asBoolean() || b.eval(vars).asBoolean());
            }
            return left;
        }

        private Expr parseAnd(int depth) {
            Expr left = parseComparison(depth);
            while (match(TokenType.AND)) {
                Expr a = left;
                Expr b = parseComparison(depth);
                left = vars -> WireValue.ofBoolean(a.eval(vars).asBoolean() && b.eval(vars).asBoolean());
            }
            return left;
        }

        private Expr parseComparison(int depth) {
            Expr left = parseAdditive(depth);
            while (true) {
                TokenType tt = peek().type;
                if (tt != TokenType.LT && tt != TokenType.LE && tt != TokenType.GT
                        && tt != TokenType.GE && tt != TokenType.EQ && tt != TokenType.NE) {
                    break;
                }
                next();
                Expr a = left;
                Expr b = parseAdditive(depth);
                left = vars -> {
                    double x = a.eval(vars).asNumber();
                    double y = b.eval(vars).asNumber();
                    boolean res = switch (tt) {
                        case LT -> x < y;
                        case LE -> x <= y;
                        case GT -> x > y;
                        case GE -> x >= y;
                        case EQ -> Math.abs(x - y) <= 1e-6;
                        default -> Math.abs(x - y) > 1e-6;
                    };
                    return WireValue.ofBoolean(res);
                };
            }
            return left;
        }

        private Expr parseAdditive(int depth) {
            Expr left = parseMultiplicative(depth);
            while (peek().type == TokenType.PLUS || peek().type == TokenType.MINUS) {
                TokenType op = next().type;
                Expr a = left;
                Expr b = parseMultiplicative(depth);
                left = vars -> {
                    WireValue va = a.eval(vars);
                    WireValue vb = b.eval(vars);
                    if (va.type() == PortType.VECTOR || vb.type() == PortType.VECTOR) {
                        Vec3d v1 = va.asVector();
                        Vec3d v2 = vb.asVector();
                        return WireValue.ofVector(op == TokenType.PLUS ? v1.add(v2) : v1.subtract(v2));
                    }
                    return WireValue.ofNumber(op == TokenType.PLUS ? va.asNumber() + vb.asNumber() : va.asNumber() - vb.asNumber());
                };
            }
            return left;
        }

        private Expr parseMultiplicative(int depth) {
            Expr left = parsePower(depth);
            while (peek().type == TokenType.STAR || peek().type == TokenType.SLASH || peek().type == TokenType.PERCENT) {
                TokenType op = next().type;
                Expr a = left;
                Expr b = parsePower(depth);
                left = vars -> {
                    WireValue va = a.eval(vars);
                    WireValue vb = b.eval(vars);
                    if (op == TokenType.STAR) {
                        if (va.type() == PortType.VECTOR && vb.type() != PortType.VECTOR) {
                            return WireValue.ofVector(va.asVector().scale(vb.asNumber()));
                        }
                        if (vb.type() == PortType.VECTOR && va.type() != PortType.VECTOR) {
                            return WireValue.ofVector(vb.asVector().scale(va.asNumber()));
                        }
                        return WireValue.ofNumber(va.asNumber() * vb.asNumber());
                    }
                    double denom = vb.asNumber();
                    if (Math.abs(denom) <= 1e-12) {
                        return va.type() == PortType.VECTOR ? WireValue.ofVector(Vec3d.ZERO) : WireValue.ZERO;
                    }
                    if (op == TokenType.SLASH) {
                        if (va.type() == PortType.VECTOR) {
                            return WireValue.ofVector(va.asVector().scale(1.0 / denom));
                        }
                        return WireValue.ofNumber(va.asNumber() / denom);
                    }
                    return WireValue.ofNumber(va.asNumber() % denom);
                };
            }
            return left;
        }

        private Expr parsePower(int depth) {
            Expr base = parseUnary(depth);
            if (match(TokenType.CARET)) {
                Expr exp = parsePower(depth + 1); // right-associative
                return vars -> WireValue.ofNumber(Math.pow(base.eval(vars).asNumber(), exp.eval(vars).asNumber()));
            }
            return base;
        }

        private Expr parseUnary(int depth) {
            if (depth > MAX_AST_DEPTH) {
                throw new ParseException("Expression nested too deeply");
            }
            if (match(TokenType.MINUS)) {
                Expr inner = parseUnary(depth + 1);
                return vars -> {
                    WireValue v = inner.eval(vars);
                    return v.type() == PortType.VECTOR
                            ? WireValue.ofVector(v.asVector().scale(-1.0))
                            : WireValue.ofNumber(-v.asNumber());
                };
            }
            if (match(TokenType.PLUS)) {
                return parseUnary(depth + 1);
            }
            if (match(TokenType.BANG)) {
                Expr inner = parseUnary(depth + 1);
                return vars -> WireValue.ofBoolean(!inner.eval(vars).asBoolean());
            }
            return parsePostfix(depth);
        }

        private Expr parsePostfix(int depth) {
            Expr expr = parsePrimary(depth);
            while (match(TokenType.DOT)) {
                Token field = next();
                if (field.type != TokenType.IDENT) {
                    throw new ParseException("Expected component name (.x, .y, .z) after '.'");
                }
                String f = field.text.toLowerCase(Locale.ROOT);
                Expr target = expr;
                expr = switch (f) {
                    case "x" -> vars -> WireValue.ofNumber(target.eval(vars).asVector().x());
                    case "y" -> vars -> WireValue.ofNumber(target.eval(vars).asVector().y());
                    case "z" -> vars -> WireValue.ofNumber(target.eval(vars).asVector().z());
                    case "len", "length" -> vars -> WireValue.ofNumber(target.eval(vars).asVector().length());
                    default -> throw new ParseException("Unknown field '." + field.text + "'");
                };
            }
            return expr;
        }

        private Expr parsePrimary(int depth) {
            Token t = peek();
            if (t.type == TokenType.NUMBER) {
                next();
                WireValue lit = WireValue.ofNumber(t.numberValue);
                return vars -> lit;
            }
            if (t.type == TokenType.LPAREN) {
                next();
                Expr inner = parseExpression(depth + 1);
                expect(TokenType.RPAREN, "Missing closing ')'");
                return inner;
            }
            if (t.type == TokenType.IDENT) {
                next();
                String name = t.text.toLowerCase(Locale.ROOT);
                if (match(TokenType.LPAREN)) {
                    List<Expr> args = new ArrayList<>();
                    if (peek().type != TokenType.RPAREN) {
                        args.add(parseExpression(depth + 1));
                        while (match(TokenType.COMMA)) {
                            args.add(parseExpression(depth + 1));
                        }
                    }
                    expect(TokenType.RPAREN, "Missing ')' after function arguments");
                    return buildFunction(name, args);
                }
                return switch (name) {
                    case "a" -> vars -> vars[0];
                    case "b" -> vars -> vars[1];
                    case "c" -> vars -> vars[2];
                    case "d" -> vars -> vars[3];
                    case "pi" -> vars -> WireValue.ofNumber(Math.PI);
                    case "e" -> vars -> WireValue.ofNumber(Math.E);
                    case "tau" -> vars -> WireValue.ofNumber(Math.PI * 2.0);
                    default -> throw new ParseException("Unknown variable '" + t.text + "' (use A, B, C, D)");
                };
            }
            throw new ParseException("Unexpected token '" + t.text + "'");
        }

        private Expr buildFunction(String name, List<Expr> args) {
            return switch (name) {
                case "abs" -> unaryNum(name, args, Math::abs);
                case "sqrt" -> unaryNum(name, args, x -> x < 0.0 ? 0.0 : Math.sqrt(x));
                case "sin" -> unaryNum(name, args, x -> Math.sin(Math.toRadians(x)));
                case "cos" -> unaryNum(name, args, x -> Math.cos(Math.toRadians(x)));
                case "tan" -> unaryNum(name, args, x -> Math.tan(Math.toRadians(x)));
                case "asin" -> unaryNum(name, args, x -> Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, x)))));
                case "acos" -> unaryNum(name, args, x -> Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, x)))));
                case "atan" -> unaryNum(name, args, x -> Math.toDegrees(Math.atan(x)));
                case "floor" -> unaryNum(name, args, Math::floor);
                case "ceil" -> unaryNum(name, args, Math::ceil);
                case "round" -> unaryNum(name, args, x -> (double) Math.round(x));
                case "sign" -> unaryNum(name, args, Math::signum);
                case "ln" -> unaryNum(name, args, x -> x <= 0.0 ? 0.0 : Math.log(x));
                case "log10" -> unaryNum(name, args, x -> x <= 0.0 ? 0.0 : Math.log10(x));
                case "exp" -> unaryNum(name, args, Math::exp);
                case "rad" -> unaryNum(name, args, Math::toRadians);
                case "deg" -> unaryNum(name, args, Math::toDegrees);
                case "min" -> binaryNum(name, args, Math::min);
                case "max" -> binaryNum(name, args, Math::max);
                case "pow" -> binaryNum(name, args, Math::pow);
                case "atan2" -> binaryNum(name, args, (y, x) -> Math.toDegrees(Math.atan2(y, x)));
                case "mod" -> binaryNum(name, args, (x, y) -> Math.abs(y) <= 1e-12 ? 0.0 : x % y);
                case "clamp" -> {
                    requireArgs(name, args, 3);
                    yield vars -> {
                        double v = args.get(0).eval(vars).asNumber();
                        double lo = args.get(1).eval(vars).asNumber();
                        double hi = args.get(2).eval(vars).asNumber();
                        if (lo > hi) {
                            double tmp = lo; lo = hi; hi = tmp;
                        }
                        return WireValue.ofNumber(Math.max(lo, Math.min(hi, v)));
                    };
                }
                case "lerp" -> {
                    requireArgs(name, args, 3);
                    yield vars -> {
                        double a = args.get(0).eval(vars).asNumber();
                        double b = args.get(1).eval(vars).asNumber();
                        double t = args.get(2).eval(vars).asNumber();
                        return WireValue.ofNumber(a + (b - a) * t);
                    };
                }
                case "remap" -> {
                    requireArgs(name, args, 5);
                    yield vars -> {
                        double v = args.get(0).eval(vars).asNumber();
                        double inMin = args.get(1).eval(vars).asNumber();
                        double inMax = args.get(2).eval(vars).asNumber();
                        double outMin = args.get(3).eval(vars).asNumber();
                        double outMax = args.get(4).eval(vars).asNumber();
                        double span = inMax - inMin;
                        if (Math.abs(span) <= 1e-12) {
                            return WireValue.ofNumber(outMin);
                        }
                        double t = (v - inMin) / span;
                        return WireValue.ofNumber(outMin + t * (outMax - outMin));
                    };
                }
                case "if" -> {
                    requireArgs(name, args, 3);
                    yield vars -> args.get(0).eval(vars).asBoolean()
                            ? args.get(1).eval(vars)
                            : args.get(2).eval(vars);
                }
                case "vec" -> {
                    requireArgs(name, args, 3);
                    yield vars -> WireValue.ofVector(new Vec3d(
                            args.get(0).eval(vars).asNumber(),
                            args.get(1).eval(vars).asNumber(),
                            args.get(2).eval(vars).asNumber()
                    ));
                }
                case "len", "length" -> {
                    requireArgs(name, args, 1);
                    yield vars -> WireValue.ofNumber(args.get(0).eval(vars).asVector().length());
                }
                case "norm", "normalize" -> {
                    requireArgs(name, args, 1);
                    yield vars -> WireValue.ofVector(args.get(0).eval(vars).asVector().normalize());
                }
                case "dot" -> {
                    requireArgs(name, args, 2);
                    yield vars -> WireValue.ofNumber(args.get(0).eval(vars).asVector().dot(args.get(1).eval(vars).asVector()));
                }
                case "cross" -> {
                    requireArgs(name, args, 2);
                    yield vars -> WireValue.ofVector(args.get(0).eval(vars).asVector().cross(args.get(1).eval(vars).asVector()));
                }
                case "dist" -> {
                    requireArgs(name, args, 2);
                    yield vars -> WireValue.ofNumber(args.get(0).eval(vars).asVector().distanceTo(args.get(1).eval(vars).asVector()));
                }
                case "x" -> {
                    requireArgs(name, args, 1);
                    yield vars -> WireValue.ofNumber(args.get(0).eval(vars).asVector().x());
                }
                case "y" -> {
                    requireArgs(name, args, 1);
                    yield vars -> WireValue.ofNumber(args.get(0).eval(vars).asVector().y());
                }
                case "z" -> {
                    requireArgs(name, args, 1);
                    yield vars -> WireValue.ofNumber(args.get(0).eval(vars).asVector().z());
                }
                case "rand" -> {
                    if (args.isEmpty()) {
                        yield vars -> WireValue.ofNumber(java.util.concurrent.ThreadLocalRandom.current().nextDouble());
                    }
                    if (args.size() == 2) {
                        yield vars -> {
                            double a = args.get(0).eval(vars).asNumber();
                            double b = args.get(1).eval(vars).asNumber();
                            if (!Double.isFinite(a) || !Double.isFinite(b)) {
                                return WireValue.ZERO;
                            }
                            double lo = Math.min(a, b);
                            double hi = Math.max(a, b);
                            if (hi - lo <= 0.0) {
                                return WireValue.ofNumber(lo);
                            }
                            double span = hi - lo;
                            if (!Double.isFinite(span)) {
                                return WireValue.ZERO;
                            }
                            return WireValue.ofNumber(lo + java.util.concurrent.ThreadLocalRandom.current().nextDouble() * span);
                        };
                    }
                    throw new ParseException("rand() expects 0 or 2 arg(s), got " + args.size());
                }
                default -> throw new ParseException("Unknown function '" + name + "'");
            };
        }

        private static void requireArgs(String name, List<Expr> args, int expected) {
            if (args.size() != expected) {
                throw new ParseException(name + "() expects " + expected + " arg(s), got " + args.size());
            }
        }

        private static Expr unaryNum(String name, List<Expr> args, java.util.function.DoubleUnaryOperator fn) {
            requireArgs(name, args, 1);
            return vars -> WireValue.ofNumber(fn.applyAsDouble(args.get(0).eval(vars).asNumber()));
        }

        private static Expr binaryNum(String name, List<Expr> args, java.util.function.DoubleBinaryOperator fn) {
            requireArgs(name, args, 2);
            return vars -> WireValue.ofNumber(fn.applyAsDouble(
                    args.get(0).eval(vars).asNumber(),
                    args.get(1).eval(vars).asNumber()
            ));
        }
    }
}

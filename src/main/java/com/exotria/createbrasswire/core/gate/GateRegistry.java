package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.exotria.createbrasswire.core.port.PortSpec.anyInput;
import static com.exotria.createbrasswire.core.port.PortSpec.anyOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.numberInput;
import static com.exotria.createbrasswire.core.port.PortSpec.numberOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.stringInput;
import static com.exotria.createbrasswire.core.port.PortSpec.stringOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.vectorInput;
import static com.exotria.createbrasswire.core.port.PortSpec.vectorOutput;

/**
 * Central registry of all v1 universal {@code WireGateBlock} operations across all 6 categories.
 */
public final class GateRegistry {
    public static final String DEFAULT_GATE_ID = "add";

    private static final Pattern NUMBER_TOKEN_PATTERN = Pattern.compile("[-+]?(?:\\d+\\.\\d+|\\d+\\.?|\\.\\d+)(?:[eE][-+]?\\d+)?");

    private static final Map<String, WireGateOp> GATES = new LinkedHashMap<>();

    static {
        registerArithmetic();
        registerComparison();
        registerLogic();
        registerMemoryAndTime();
        registerString();
        registerVector();
    }

    private GateRegistry() {}

    public static void register(WireGateOp op) {
        GATES.put(op.id(), op);
    }

    public static WireGateOp get(String id) {
        if (id == null) {
            return GATES.get(DEFAULT_GATE_ID);
        }
        return GATES.getOrDefault(id, GATES.get(DEFAULT_GATE_ID));
    }

    public static boolean contains(String id) {
        return id != null && GATES.containsKey(id);
    }

    public static Collection<WireGateOp> all() {
        return Collections.unmodifiableCollection(GATES.values());
    }

    public static List<WireGateOp> byCategory(GateCategory category) {
        List<WireGateOp> list = new ArrayList<>();
        for (WireGateOp op : GATES.values()) {
            if (op.category() == category) {
                list.add(op);
            }
        }
        return list;
    }

    /**
     * Extracts the {@code index}-th numeric token from formatted text (e.g. Create Display Link strings
     * like {@code "128 RPM"}, {@code "64.5%"}, or {@code "-12 mB/t"}).
     */
    public static Double extractNumberToken(String text, int index) {
        if (text == null || text.isEmpty() || index < 0) {
            return null;
        }
        Matcher matcher = NUMBER_TOKEN_PATTERN.matcher(text);
        int found = 0;
        while (matcher.find()) {
            if (found == index) {
                try {
                    double parsed = Double.parseDouble(matcher.group());
                    return Double.isFinite(parsed) ? parsed : null;
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
            found++;
        }
        return null;
    }

    private static void add(
            String id,
            String name,
            String desc,
            GateCategory category,
            List<PortSpec> ports,
            java.util.function.Consumer<GateEvalContext> eval
    ) {
        register(new SimpleGateOp(id, name, desc, category, ports, eval));
    }

    private static void registerArithmetic() {
        add("add", "Add", "Sum of A, B, C, D", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B"), numberInput("C"), numberInput("D"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", ctx.num("A") + ctx.num("B") + ctx.num("C") + ctx.num("D")));

        add("subtract", "Subtract", "A - B", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", ctx.num("A") - ctx.num("B")));

        add("multiply", "Multiply", "Product of connected inputs (defaults C=1, D=1)", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B"), numberInput("C", 1.0), numberInput("D", 1.0), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", ctx.num("A") * ctx.num("B") * ctx.num("C") * ctx.num("D")));

        add("divide", "Divide", "A / B (0 when B == 0)", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B", 1.0), numberOutput("Out")),
                ctx -> {
                    double b = ctx.num("B");
                    ctx.outNumber("Out", b == 0.0 ? 0.0 : ctx.num("A") / b);
                });

        add("modulo", "Modulo", "A % B (0 when B == 0)", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B", 1.0), numberOutput("Out")),
                ctx -> {
                    double b = ctx.num("B");
                    ctx.outNumber("Out", b == 0.0 ? 0.0 : ctx.num("A") % b);
                });

        add("power", "Power", "Base ^ Exp", GateCategory.ARITHMETIC,
                List.of(numberInput("Base"), numberInput("Exp", 1.0), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.pow(ctx.num("Base"), ctx.num("Exp"))));

        add("sqrt", "Square Root", "sqrt(A) (0 when A < 0)", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberOutput("Out")),
                ctx -> {
                    double a = ctx.num("A");
                    ctx.outNumber("Out", a < 0.0 ? 0.0 : Math.sqrt(a));
                });

        add("abs", "Absolute", "|A|", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.abs(ctx.num("A"))));

        add("negate", "Negate", "-A", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", -ctx.num("A")));

        add("min", "Min", "min(A, B)", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.min(ctx.num("A"), ctx.num("B"))));

        add("max", "Max", "max(A, B)", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.max(ctx.num("A"), ctx.num("B"))));

        add("clamp", "Clamp", "Clamps Value to [Min, Max]", GateCategory.ARITHMETIC,
                List.of(numberInput("Value"), numberInput("Min", 0.0), numberInput("Max", 15.0), numberOutput("Out")),
                ctx -> {
                    double min = ctx.num("Min");
                    double max = ctx.num("Max");
                    double lo = Math.min(min, max);
                    double hi = Math.max(min, max);
                    ctx.outNumber("Out", Math.max(lo, Math.min(hi, ctx.num("Value"))));
                });

        add("round", "Round", "Nearest integer", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.rint(ctx.num("A"))));

        add("floor", "Floor", "Round down", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.floor(ctx.num("A"))));

        add("ceil", "Ceil", "Round up", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.ceil(ctx.num("A"))));

        add("sign", "Sign", "-1, 0, or +1", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.signum(ctx.num("A"))));

        add("lerp", "Lerp", "A + (B - A) * T", GateCategory.ARITHMETIC,
                List.of(numberInput("A"), numberInput("B"), numberInput("T"), numberOutput("Out")),
                ctx -> {
                    double a = ctx.num("A");
                    double b = ctx.num("B");
                    ctx.outNumber("Out", a + (b - a) * ctx.num("T"));
                });

        add("remap", "Remap", "Maps Value from [InMin, InMax] to [OutMin, OutMax]", GateCategory.ARITHMETIC,
                List.of(
                        numberInput("Value"),
                        numberInput("InMin", 0.0),
                        numberInput("InMax", 1.0),
                        numberInput("OutMin", 0.0),
                        numberInput("OutMax", 15.0),
                        numberOutput("Out")
                ),
                ctx -> {
                    double inMin = ctx.num("InMin");
                    double inMax = ctx.num("InMax");
                    double outMin = ctx.num("OutMin");
                    double outMax = ctx.num("OutMax");
                    double span = inMax - inMin;
                    if (Math.abs(span) <= 1e-12) {
                        ctx.outNumber("Out", outMin);
                    } else {
                        double t = (ctx.num("Value") - inMin) / span;
                        ctx.outNumber("Out", outMin + t * (outMax - outMin));
                    }
                });

        add("sin", "Sin (deg)", "sin(Angle in degrees)", GateCategory.ARITHMETIC,
                List.of(numberInput("Angle"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.sin(Math.toRadians(ctx.num("Angle")))));

        add("cos", "Cos (deg)", "cos(Angle in degrees)", GateCategory.ARITHMETIC,
                List.of(numberInput("Angle"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.cos(Math.toRadians(ctx.num("Angle")))));

        add("tan", "Tan (deg)", "tan(Angle in degrees)", GateCategory.ARITHMETIC,
                List.of(numberInput("Angle"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.tan(Math.toRadians(ctx.num("Angle")))));

        add("atan2", "Atan2 (deg)", "atan2(Y, X) in degrees", GateCategory.ARITHMETIC,
                List.of(numberInput("Y"), numberInput("X"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", Math.toDegrees(Math.atan2(ctx.num("Y"), ctx.num("X")))));
    }

    private static void registerComparison() {
        add("equal", "Equal", "1 if |A - B| <= Epsilon", GateCategory.COMPARISON,
                List.of(numberInput("A"), numberInput("B"), numberInput("Epsilon", 1e-6), numberOutput("Out")),
                ctx -> ctx.outBool("Out", Math.abs(ctx.num("A") - ctx.num("B")) <= Math.abs(ctx.num("Epsilon"))));

        add("not_equal", "Not Equal", "1 if |A - B| > Epsilon", GateCategory.COMPARISON,
                List.of(numberInput("A"), numberInput("B"), numberInput("Epsilon", 1e-6), numberOutput("Out")),
                ctx -> ctx.outBool("Out", Math.abs(ctx.num("A") - ctx.num("B")) > Math.abs(ctx.num("Epsilon"))));

        add("less", "Less Than", "1 if A < B", GateCategory.COMPARISON,
                List.of(numberInput("A"), numberInput("B"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", ctx.num("A") < ctx.num("B")));

        add("less_or_equal", "Less or Equal", "1 if A <= B", GateCategory.COMPARISON,
                List.of(numberInput("A"), numberInput("B"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", ctx.num("A") <= ctx.num("B")));

        add("greater", "Greater Than", "1 if A > B", GateCategory.COMPARISON,
                List.of(numberInput("A"), numberInput("B"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", ctx.num("A") > ctx.num("B")));

        add("greater_or_equal", "Greater or Equal", "1 if A >= B", GateCategory.COMPARISON,
                List.of(numberInput("A"), numberInput("B"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", ctx.num("A") >= ctx.num("B")));

        add("in_range", "In Range", "1 if Min <= Value <= Max", GateCategory.COMPARISON,
                List.of(numberInput("Value"), numberInput("Min"), numberInput("Max", 15.0), numberOutput("Out")),
                ctx -> {
                    double v = ctx.num("Value");
                    double lo = Math.min(ctx.num("Min"), ctx.num("Max"));
                    double hi = Math.max(ctx.num("Min"), ctx.num("Max"));
                    ctx.outBool("Out", v >= lo && v <= hi);
                });
    }

    private static void registerLogic() {
        add("and", "AND", "1 if all connected/primary inputs are truthy", GateCategory.LOGIC,
                List.of(anyInput("A"), anyInput("B"), anyInput("C"), anyInput("D"), numberOutput("Out")),
                ctx -> {
                    boolean result = ctx.bool("A") && ctx.bool("B");
                    if (ctx.isConnected("C")) result &= ctx.bool("C");
                    if (ctx.isConnected("D")) result &= ctx.bool("D");
                    ctx.outBool("Out", result);
                });

        add("or", "OR", "1 if any input is truthy", GateCategory.LOGIC,
                List.of(anyInput("A"), anyInput("B"), anyInput("C"), anyInput("D"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", ctx.bool("A") || ctx.bool("B") || ctx.bool("C") || ctx.bool("D")));

        add("xor", "XOR", "1 if A and B truthiness differ", GateCategory.LOGIC,
                List.of(anyInput("A"), anyInput("B"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", ctx.bool("A") ^ ctx.bool("B")));

        add("nand", "NAND", "Inverse of AND", GateCategory.LOGIC,
                List.of(anyInput("A"), anyInput("B"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", !(ctx.bool("A") && ctx.bool("B"))));

        add("nor", "NOR", "Inverse of OR", GateCategory.LOGIC,
                List.of(anyInput("A"), anyInput("B"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", !(ctx.bool("A") || ctx.bool("B"))));

        add("not", "NOT", "1 if A is falsy, else 0", GateCategory.LOGIC,
                List.of(anyInput("A"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", !ctx.bool("A")));

        add("mux2", "Mux 2-Way", "Outputs B if Sel truthy, else A", GateCategory.LOGIC,
                List.of(numberInput("Sel"), anyInput("A"), anyInput("B"), anyOutput("Out")),
                ctx -> ctx.out("Out", ctx.bool("Sel") ? ctx.input("B") : ctx.input("A")));

        add("mux4", "Mux 4-Way", "Routes In0..In3 by clamped integer Sel", GateCategory.LOGIC,
                List.of(numberInput("Sel"), anyInput("In0"), anyInput("In1"), anyInput("In2"), anyInput("In3"), anyOutput("Out")),
                ctx -> {
                    int sel = Math.max(0, Math.min(3, (int) Math.round(ctx.num("Sel"))));
                    ctx.out("Out", ctx.input("In" + sel));
                });

        add("demux", "Demux 4-Way", "Routes Value to Out0..Out3 by clamped Sel", GateCategory.LOGIC,
                List.of(numberInput("Sel"), anyInput("Value"), anyOutput("Out0"), anyOutput("Out1"), anyOutput("Out2"), anyOutput("Out3")),
                ctx -> {
                    int sel = Math.max(0, Math.min(3, (int) Math.round(ctx.num("Sel"))));
                    WireValue val = ctx.input("Value");
                    for (int i = 0; i < 4; i++) {
                        ctx.out("Out" + i, i == sel ? val : WireValue.ZERO);
                    }
                });
    }

    private static void registerMemoryAndTime() {
        add("sr_latch", "SR Latch", "Set/Reset latch (Reset-dominant)", GateCategory.MEMORY_TIME,
                List.of(numberInput("Set"), numberInput("Reset"), numberOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    boolean q = s.getBoolean("q", false);
                    if (ctx.bool("Reset")) {
                        q = false;
                    } else if (ctx.bool("Set")) {
                        q = true;
                    }
                    s.putBoolean("q", q);
                    ctx.outBool("Out", q);
                });

        add("d_latch", "D Flip-Flop", "Captures Data on rising edge of Clk", GateCategory.MEMORY_TIME,
                List.of(anyInput("Data"), numberInput("Clk"), anyOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    boolean clk = ctx.bool("Clk");
                    boolean prevClk = s.getBoolean("prevClk", false);
                    WireValue stored = s.getValue("q", WireValue.ZERO);
                    if (clk && !prevClk) {
                        stored = ctx.input("Data");
                        s.putValue("q", stored);
                    }
                    s.putBoolean("prevClk", clk);
                    ctx.out("Out", stored);
                });

        add("toggle_ff", "Toggle Flip-Flop", "Toggles 0/1 on rising edge of Clk", GateCategory.MEMORY_TIME,
                List.of(numberInput("Clk"), numberInput("Reset"), numberOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    boolean q = s.getBoolean("q", false);
                    boolean clk = ctx.bool("Clk");
                    boolean prevClk = s.getBoolean("prevClk", false);
                    if (ctx.bool("Reset")) {
                        q = false;
                    } else if (clk && !prevClk) {
                        q = !q;
                    }
                    s.putBoolean("q", q);
                    s.putBoolean("prevClk", clk);
                    ctx.outBool("Out", q);
                });

        add("counter", "Counter", "Inc/Dec by Step on rising edges", GateCategory.MEMORY_TIME,
                List.of(numberInput("Inc"), numberInput("Dec"), numberInput("Reset"), numberInput("Step", 1.0), numberOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    double count = s.getDouble("count", 0.0);
                    boolean inc = ctx.bool("Inc");
                    boolean dec = ctx.bool("Dec");
                    boolean prevInc = s.getBoolean("prevInc", false);
                    boolean prevDec = s.getBoolean("prevDec", false);
                    double step = ctx.num("Step");

                    if (ctx.bool("Reset")) {
                        count = 0.0;
                    } else {
                        if (inc && !prevInc) count += step;
                        if (dec && !prevDec) count -= step;
                    }
                    s.putDouble("count", count);
                    s.putBoolean("prevInc", inc);
                    s.putBoolean("prevDec", dec);
                    ctx.outNumber("Out", count);
                });

        add("delay_ticks", "Delay (Ticks)", "Delays input by N ticks (capped)", GateCategory.MEMORY_TIME,
                List.of(anyInput("In"), numberInput("Ticks", 5.0), anyOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    if (ctx.hasAnyUnloadedInput()) {
                        ctx.out("Out", s.getValue("lastOut", WireValue.ZERO));
                        return;
                    }
                    int delay = Math.max(0, Math.min(ctx.maxDelayTicks(), (int) Math.round(ctx.num("Ticks"))));
                    WireValue in = ctx.input("In");
                    if (delay == 0) {
                        s.delayBuffer().clear();
                        s.putValue("lastOut", in);
                        ctx.out("Out", in);
                        return;
                    }
                    Deque<WireValue> buf = s.delayBuffer();
                    buf.addLast(in);
                    while (buf.size() > delay + 1) {
                        buf.pollFirst();
                    }
                    WireValue out = buf.size() > delay ? buf.peekFirst() : WireValue.ZERO;
                    s.putValue("lastOut", out);
                    ctx.out("Out", out);
                    // Keep ticking while values in buffer differ from current input
                    for (WireValue v : buf) {
                        if (!v.equals(in)) {
                            ctx.requestNextTick();
                            break;
                        }
                    }
                });

        add("timer_oscillator", "Timer / Oscillator", "Periodic square wave while Run is truthy", GateCategory.MEMORY_TIME,
                List.of(numberInput("Run", 1.0), numberInput("IntervalTicks", 20.0), numberInput("Duty", 0.5), numberOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    if (ctx.hasAnyUnloadedInput()) {
                        // Freeze elapsed time and advance lastTick so chunk reload causes zero jump
                        s.putLong("lastTick", ctx.currentTick());
                        ctx.outBool("Out", s.getBoolean("lastOut", false));
                        return;
                    }
                    if (!ctx.bool("Run")) {
                        s.putLong("elapsed", 0L);
                        s.putBoolean("lastOut", false);
                        ctx.outBool("Out", false);
                        return;
                    }
                    int interval = Math.max(2, (int) Math.round(ctx.num("IntervalTicks")));
                    double duty = Math.max(0.0, Math.min(1.0, ctx.num("Duty")));
                    long lastTick = s.getLong("lastTick", ctx.currentTick() - 1);
                    long elapsed = s.getLong("elapsed", 0L);
                    if (ctx.currentTick() > lastTick) {
                        elapsed = (elapsed + (ctx.currentTick() - lastTick)) % interval;
                    }
                    s.putLong("lastTick", ctx.currentTick());
                    s.putLong("elapsed", elapsed);
                    int highTicks = Math.max(1, Math.min(interval, (int) Math.round(interval * duty)));
                    boolean high = elapsed < highTicks;
                    s.putBoolean("lastOut", high);
                    ctx.outBool("Out", high);
                    ctx.requestNextTick();
                });

        add("edge_detector", "Edge Detector", "1-tick pulses on Rising/Falling/Changed transitions", GateCategory.MEMORY_TIME,
                List.of(anyInput("In"), numberOutput("Rising"), numberOutput("Falling"), numberOutput("Changed")),
                ctx -> {
                    GateState s = ctx.state();
                    WireValue curr = ctx.input("In");
                    WireValue prev = s.getValue("prev", WireValue.ZERO);
                    boolean init = s.getBoolean("init", false);
                    boolean rising = init && !prev.asBoolean() && curr.asBoolean();
                    boolean falling = init && prev.asBoolean() && !curr.asBoolean();
                    boolean changed = init && !prev.equals(curr);
                    s.putValue("prev", curr);
                    s.putBoolean("init", true);
                    ctx.outBool("Rising", rising);
                    ctx.outBool("Falling", falling);
                    ctx.outBool("Changed", changed);
                    if (rising || falling || changed) {
                        ctx.requestNextTick();
                    }
                });

        add("pulse_extender", "Pulse Extender", "Holds output high for HoldTicks after input goes high", GateCategory.MEMORY_TIME,
                List.of(numberInput("In"), numberInput("HoldTicks", 10.0), numberOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    int hold = Math.max(1, Math.min(ctx.maxDelayTicks(), (int) Math.round(ctx.num("HoldTicks"))));
                    long holdUntil = s.getLong("holdUntil", Long.MIN_VALUE);
                    if (ctx.bool("In")) {
                        holdUntil = ctx.currentTick() + hold;
                        s.putLong("holdUntil", holdUntil);
                    }
                    boolean active = ctx.currentTick() < holdUntil;
                    ctx.outBool("Out", active);
                    if (active) {
                        ctx.requestNextTick();
                    }
                });

        add("delta", "Delta", "In - previous In", GateCategory.MEMORY_TIME,
                List.of(numberInput("In"), numberOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    double curr = ctx.num("In");
                    boolean init = s.getBoolean("init", false);
                    double prev = s.getDouble("prev", curr);
                    double diff = init ? (curr - prev) : 0.0;
                    s.putDouble("prev", curr);
                    s.putBoolean("init", true);
                    ctx.outNumber("Out", diff);
                    if (diff != 0.0) {
                        ctx.requestNextTick();
                    }
                });

        add("smoother", "Smoother", "Rate-limited ramp toward Target (units/sec)", GateCategory.MEMORY_TIME,
                List.of(numberInput("Target"), numberInput("Rate", 10.0), numberOutput("Out")),
                ctx -> {
                    GateState s = ctx.state();
                    double target = ctx.num("Target");
                    boolean init = s.getBoolean("init", false);
                    double current = init ? s.getDouble("current", target) : target;
                    if (ctx.hasAnyUnloadedInput()) {
                        ctx.outNumber("Out", current);
                        return;
                    }
                    double ratePerTick = Math.abs(ctx.num("Rate")) / 20.0;
                    if (!init || ratePerTick <= 0.0) {
                        current = target;
                    } else {
                        double diff = target - current;
                        if (Math.abs(diff) <= ratePerTick) {
                            current = target;
                        } else {
                            current += Math.signum(diff) * ratePerTick;
                            ctx.requestNextTick();
                        }
                    }
                    s.putBoolean("init", true);
                    s.putDouble("current", current);
                    ctx.outNumber("Out", current);
                });

        add("pid_controller", "PID Controller", "Discrete PID with anti-windup, chunk-unload freeze, and LinkValid", GateCategory.MEMORY_TIME,
                List.of(
                        numberInput("Setpoint"),
                        numberInput("Process"),
                        numberInput("Kp", 1.0),
                        numberInput("Ki", 0.0),
                        numberInput("Kd", 0.0),
                        numberInput("Reset", 0.0),
                        numberInput("OutMin", -15.0),
                        numberInput("OutMax", 15.0),
                        numberOutput("Out"),
                        numberOutput("Error"),
                        numberOutput("Integral"),
                        numberOutput("LinkValid")
                ),
                ctx -> {
                    GateState s = ctx.state();
                    if (ctx.hasAnyUnloadedInput()) {
                        // Freeze integral & derivative state while any wired input is in an unloaded chunk
                        // (advance lastTick so reload causes no dt windup/derivative spike).
                        s.putLong("lastTick", ctx.currentTick());
                        ctx.outNumber("Out", s.getDouble("lastOut", 0.0));
                        ctx.outNumber("Error", s.getDouble("lastError", 0.0));
                        ctx.outNumber("Integral", s.getDouble("integral", 0.0));
                        ctx.outBool("LinkValid", false);
                        return;
                    }

                    double setpoint = ctx.num("Setpoint");
                    double process = ctx.num("Process");
                    double kp = ctx.num("Kp");
                    double ki = ctx.num("Ki");
                    double kd = ctx.num("Kd");
                    double lo = Math.min(ctx.num("OutMin"), ctx.num("OutMax"));
                    double hi = Math.max(ctx.num("OutMin"), ctx.num("OutMax"));

                    if (ctx.bool("Reset")) {
                        double err = setpoint - process;
                        s.putDouble("integral", 0.0);
                        s.putDouble("prevProcess", process);
                        s.putDouble("lastOut", 0.0);
                        s.putDouble("lastError", err);
                        s.putBoolean("init", true);
                        s.putLong("lastTick", ctx.currentTick());
                        ctx.outNumber("Out", 0.0);
                        ctx.outNumber("Error", err);
                        ctx.outNumber("Integral", 0.0);
                        ctx.outBool("LinkValid", true);
                        return;
                    }

                    boolean init = s.getBoolean("init", false);
                    long lastTick = s.getLong("lastTick", ctx.currentTick() - 1);
                    long dtTicks = Math.max(1L, ctx.currentTick() - lastTick);
                    double dt = dtTicks / 20.0;

                    double error = setpoint - process;
                    double prevProcess = init ? s.getDouble("prevProcess", process) : process;
                    double integral = s.getDouble("integral", 0.0);

                    // Derivative on measurement avoids setpoint kick
                    double dTerm = init ? (-kd * (process - prevProcess) / dt) : 0.0;
                    double pTerm = kp * error;
                    double candidateIntegral = integral + error * dt;
                    double unclamped = pTerm + ki * candidateIntegral + dTerm;

                    // Conditional integration anti-windup: only integrate if not saturating further in same direction
                    boolean saturatingHigh = unclamped > hi && error > 0.0;
                    boolean saturatingLow = unclamped < lo && error < 0.0;
                    if (!saturatingHigh && !saturatingLow) {
                        integral = candidateIntegral;
                        if (Math.abs(ki) > 1e-12) {
                            double maxI = Math.max(Math.abs(lo), Math.abs(hi)) / Math.abs(ki);
                            integral = Math.max(-maxI, Math.min(maxI, integral));
                        }
                    }

                    double output = Math.max(lo, Math.min(hi, pTerm + ki * integral + dTerm));
                    s.putDouble("integral", integral);
                    s.putDouble("prevProcess", process);
                    s.putDouble("lastOut", output);
                    s.putDouble("lastError", error);
                    s.putBoolean("init", true);
                    s.putLong("lastTick", ctx.currentTick());

                    ctx.outNumber("Out", output);
                    ctx.outNumber("Error", error);
                    ctx.outNumber("Integral", integral);
                    ctx.outBool("LinkValid", true);
                    if (Math.abs(error) > 1e-4 && (Math.abs(ki) > 1e-9 || Math.abs(kd) > 1e-9)) {
                        ctx.requestNextTick();
                    }
                });
    }

    private static void registerString() {
        add("concat", "Concat", "Concatenates strings A, B, C, D", GateCategory.STRING,
                List.of(stringInput("A"), stringInput("B"), stringInput("C"), stringInput("D"), stringOutput("Out")),
                ctx -> ctx.outString("Out", ctx.str("A") + ctx.str("B") + ctx.str("C") + ctx.str("D")));

        add("format", "Format", "Replaces {0}, {1}, {2} in Template", GateCategory.STRING,
                List.of(stringInput("Template"), anyInput("A"), anyInput("B"), anyInput("C"), stringOutput("Out")),
                ctx -> {
                    String tpl = ctx.str("Template");
                    String res = tpl
                            .replace("{0}", ctx.input("A").asString())
                            .replace("{1}", ctx.input("B").asString())
                            .replace("{2}", ctx.input("C").asString());
                    ctx.outString("Out", res);
                });

        add("length", "String Length", "Character count of In", GateCategory.STRING,
                List.of(stringInput("In"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", ctx.str("In").length()));

        add("substring", "Substring", "Clamped substring [Start, End)", GateCategory.STRING,
                List.of(stringInput("In"), numberInput("Start", 0.0), numberInput("End", 16.0), stringOutput("Out")),
                ctx -> {
                    String s = ctx.str("In");
                    int start = Math.max(0, Math.min(s.length(), (int) Math.floor(ctx.num("Start"))));
                    int end = Math.max(start, Math.min(s.length(), (int) Math.floor(ctx.num("End"))));
                    ctx.outString("Out", s.substring(start, end));
                });

        add("contains", "Contains", "1 if Haystack contains Needle", GateCategory.STRING,
                List.of(stringInput("Haystack"), stringInput("Needle"), numberOutput("Out")),
                ctx -> ctx.outBool("Out", ctx.str("Haystack").contains(ctx.str("Needle"))));

        add("parse_number", "Parse Number", "Extracts Index-th numeric token from string", GateCategory.STRING,
                List.of(stringInput("In"), numberInput("Index", 0.0), numberOutput("Out"), numberOutput("Valid")),
                ctx -> {
                    int idx = Math.max(0, (int) Math.floor(ctx.num("Index")));
                    Double parsed = extractNumberToken(ctx.str("In"), idx);
                    if (parsed != null) {
                        ctx.outNumber("Out", parsed);
                        ctx.outBool("Valid", true);
                    } else {
                        ctx.outNumber("Out", 0.0);
                        ctx.outBool("Valid", false);
                    }
                });

        add("number_to_string", "Number to String", "Formats number with fixed Decimals", GateCategory.STRING,
                List.of(numberInput("In"), numberInput("Decimals", 2.0), stringOutput("Out")),
                ctx -> {
                    int dec = Math.max(0, Math.min(8, (int) Math.round(ctx.num("Decimals"))));
                    ctx.outString("Out", String.format(Locale.ROOT, "%." + dec + "f", ctx.num("In")));
                });
    }

    private static void registerVector() {
        add("vec_compose", "Vector Compose", "Builds Vector (X, Y, Z)", GateCategory.VECTOR,
                List.of(numberInput("X"), numberInput("Y"), numberInput("Z"), vectorOutput("Out")),
                ctx -> ctx.outVector("Out", new Vec3d(ctx.num("X"), ctx.num("Y"), ctx.num("Z"))));

        add("vec_decompose", "Vector Decompose", "Splits Vector into X, Y, Z", GateCategory.VECTOR,
                List.of(vectorInput("In"), numberOutput("X"), numberOutput("Y"), numberOutput("Z")),
                ctx -> {
                    Vec3d v = ctx.vec("In");
                    ctx.outNumber("X", v.x());
                    ctx.outNumber("Y", v.y());
                    ctx.outNumber("Z", v.z());
                });

        add("vec_add", "Vector Add", "A + B", GateCategory.VECTOR,
                List.of(vectorInput("A"), vectorInput("B"), vectorOutput("Out")),
                ctx -> ctx.outVector("Out", ctx.vec("A").add(ctx.vec("B"))));

        add("vec_sub", "Vector Subtract", "A - B", GateCategory.VECTOR,
                List.of(vectorInput("A"), vectorInput("B"), vectorOutput("Out")),
                ctx -> ctx.outVector("Out", ctx.vec("A").subtract(ctx.vec("B"))));

        add("vec_scale", "Vector Scale", "Vec * Scalar", GateCategory.VECTOR,
                List.of(vectorInput("Vec"), numberInput("Scalar", 1.0), vectorOutput("Out")),
                ctx -> ctx.outVector("Out", ctx.vec("Vec").scale(ctx.num("Scalar"))));

        add("vec_length", "Vector Length", "|In|", GateCategory.VECTOR,
                List.of(vectorInput("In"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", ctx.vec("In").length()));

        add("vec_normalize", "Vector Normalize", "Unit vector (0 if zero length)", GateCategory.VECTOR,
                List.of(vectorInput("In"), vectorOutput("Out")),
                ctx -> ctx.outVector("Out", ctx.vec("In").normalize()));

        add("vec_dot", "Vector Dot", "A · B", GateCategory.VECTOR,
                List.of(vectorInput("A"), vectorInput("B"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", ctx.vec("A").dot(ctx.vec("B"))));

        add("vec_cross", "Vector Cross", "A × B", GateCategory.VECTOR,
                List.of(vectorInput("A"), vectorInput("B"), vectorOutput("Out")),
                ctx -> ctx.outVector("Out", ctx.vec("A").cross(ctx.vec("B"))));

        add("vec_distance", "Vector Distance", "Distance between A and B", GateCategory.VECTOR,
                List.of(vectorInput("A"), vectorInput("B"), numberOutput("Out")),
                ctx -> ctx.outNumber("Out", ctx.vec("A").distanceTo(ctx.vec("B"))));

        add("vec_to_angles", "Vector to Angles", "Direction vector -> Pitch/Yaw (Minecraft deg)", GateCategory.VECTOR,
                List.of(vectorInput("In"), numberOutput("Pitch"), numberOutput("Yaw")),
                ctx -> {
                    Vec3d v = ctx.vec("In");
                    double horiz = Math.sqrt(v.x() * v.x() + v.z() * v.z());
                    if (horiz <= 1e-12 && Math.abs(v.y()) <= 1e-12) {
                        ctx.outNumber("Pitch", 0.0);
                        ctx.outNumber("Yaw", 0.0);
                        return;
                    }
                    double pitch = -Math.toDegrees(Math.atan2(v.y(), horiz));
                    double yaw = Math.toDegrees(Math.atan2(-v.x(), v.z()));
                    ctx.outNumber("Pitch", pitch);
                    ctx.outNumber("Yaw", yaw);
                });
    }
}

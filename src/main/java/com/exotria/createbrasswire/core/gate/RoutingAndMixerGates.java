package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static com.exotria.createbrasswire.core.port.PortSpec.anyInput;
import static com.exotria.createbrasswire.core.port.PortSpec.anyOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.numberInput;
import static com.exotria.createbrasswire.core.port.PortSpec.numberOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.stringInput;
import static com.exotria.createbrasswire.core.port.PortSpec.stringOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.vectorInput;
import static com.exotria.createbrasswire.core.port.PortSpec.vectorOutput;

/**
 * Pure-Java Priority 3 Routing, Mixing, Timing, Quaternion &amp; Bitmask micro-gates registered into
 * {@link GateRegistry}.
 *
 * <p>Extracted into a dedicated class to keep {@link GateRegistry} readable and modular
 * ({@code AGENTS.md} Pillar 6).
 */
public final class RoutingAndMixerGates {

    private static final int MAX_REGEX_LEN = 64;
    private static final int MAX_DEBOUNCE_TICKS = 6000;

    private RoutingAndMixerGates() {}

    static void registerAll() {
        registerPriorityArbiter();
        registerSignalCheck();
        registerStringSplit();
        registerDebounceFilter();
        registerSynchronizer();
        registerSignalBlocker();
        registerMultiStats();
        registerQuatCompose();
        registerControlMixer();
        registerBitmaskGates();
    }

    private static void add(
            String id,
            String name,
            String desc,
            GateCategory category,
            List<PortSpec> ports,
            java.util.function.Consumer<GateEvalContext> eval
    ) {
        GateRegistry.register(new SimpleGateOp(id, name, desc, category, ports, eval));
    }

    /** Shared helper allowing 1-wire {@code Vec3 (Pitch, Yaw, Roll)} OR scalar {@code Pitch/Yaw/Roll} inputs. */
    public static OrientationMath.Quat resolveQuaternionInput(
            GateEvalContext ctx,
            String vecPortId,
            String pitchPortId,
            String yawPortId,
            String rollPortId
    ) {
        if (ctx.isConnected(vecPortId)) {
            Vec3d a = ctx.vec(vecPortId);
            return OrientationMath.fromEuler(a.x(), a.y(), a.z());
        }
        return OrientationMath.fromEuler(ctx.num(pitchPortId), ctx.num(yawPortId), ctx.num(rollPortId));
    }

    private static void registerPriorityArbiter() {
        add("priority_arbiter", "Priority Arbiter", "Ranked exclusive switch: highest-priority active Req wins (1 > 2 > 3 > 4)",
                GateCategory.LOGIC,
                List.of(
                        anyInput("Val_1"), numberInput("Req_1"),
                        anyInput("Val_2"), numberInput("Req_2"),
                        anyInput("Val_3"), numberInput("Req_3"),
                        anyInput("Val_4"), numberInput("Req_4"),
                        anyInput("Fallback").asAdvanced(),
                        anyOutput("Out"),
                        numberOutput("WinnerIndex"),
                        numberOutput("Granted_1"),
                        numberOutput("Granted_2"),
                        numberOutput("Granted_3"),
                        numberOutput("Granted_4")
                ),
                ctx -> {
                    int winner = 0;
                    WireValue outVal = ctx.input("Fallback");
                    for (int i = 1; i <= 4; i++) {
                        if (ctx.bool("Req_" + i)) {
                            winner = i;
                            outVal = ctx.input("Val_" + i);
                            break;
                        }
                    }
                    ctx.out("Out", outVal);
                    ctx.outNumber("WinnerIndex", winner);
                    for (int i = 1; i <= 4; i++) {
                        ctx.outBool("Granted_" + i, winner == i);
                    }
                });
    }

    private static void registerSignalCheck() {
        add("signal_check", "Signal Check", "Pattern & range router (exact, min..max, >=x, * glob, or safe re:regex)",
                GateCategory.STRING,
                List.of(
                        anyInput("In"),
                        stringInput("Pattern"),
                        anyInput("TrueValue"),
                        anyInput("FalseValue"),
                        anyOutput("Out"),
                        numberOutput("Matched"),
                        stringOutput("Cap1").asAdvanced(),
                        stringOutput("Cap2").asAdvanced(),
                        stringOutput("Cap3").asAdvanced()
                ),
                ctx -> {
                    WireValue in = ctx.input("In");
                    String pat = ctx.str("Pattern").trim();
                    String[] caps = new String[]{"", "", ""};
                    boolean matched = matchSignalPattern(in, pat, caps);
                    ctx.outBool("Matched", matched);
                    WireValue routed = matched
                            ? (ctx.isConnected("TrueValue") ? ctx.input("TrueValue") : WireValue.ONE)
                            : (ctx.isConnected("FalseValue") ? ctx.input("FalseValue") : WireValue.ZERO);
                    ctx.out("Out", routed);
                    ctx.outString("Cap1", caps[0]);
                    ctx.outString("Cap2", caps[1]);
                    ctx.outString("Cap3", caps[2]);
                });
    }

    /** Evaluates exact, numeric range/inequality, {@code *}/{@code ?} glob, or bounded safe {@code re:} regex. */
    public static boolean matchSignalPattern(WireValue input, String pattern, String[] outCaps) {
        if (pattern == null || pattern.isEmpty()) {
            return false;
        }
        String text = input == null ? "" : input.asString();
        boolean isNum = input != null && input.type() == PortType.NUMBER;
        double num = input == null ? 0.0 : input.asNumber();

        // 1. Bounded safe regex: re:<expr>
        if (pattern.startsWith("re:")) {
            String expr = pattern.substring(3);
            if (expr.isEmpty() || expr.length() > MAX_REGEX_LEN || isPotentiallyCatastrophicRegex(expr)) {
                return false;
            }
            try {
                Pattern compiled = Pattern.compile(expr);
                Matcher m = compiled.matcher(text);
                if (!m.matches()) {
                    return false;
                }
                if (outCaps != null) {
                    int max = Math.min(outCaps.length, m.groupCount());
                    for (int i = 0; i < max; i++) {
                        String g = m.group(i + 1);
                        outCaps[i] = g == null ? "" : g;
                    }
                }
                return true;
            } catch (PatternSyntaxException ignored) {
                return false;
            }
        }

        // 2. Numeric range & comparison shortcuts: "10..50", ">=10", "<=50", ">10", "<50"
        if (isNum || looksNumeric(text)) {
            double val = isNum ? num : parseDoubleSafe(text, Double.NaN);
            if (Double.isFinite(val)) {
                int dots = pattern.indexOf("..");
                if (dots > 0 && dots + 2 < pattern.length()) {
                    double lo = parseDoubleSafe(pattern.substring(0, dots), Double.NaN);
                    double hi = parseDoubleSafe(pattern.substring(dots + 2), Double.NaN);
                    if (Double.isFinite(lo) && Double.isFinite(hi)) {
                        return val >= Math.min(lo, hi) && val <= Math.max(lo, hi);
                    }
                }
                if (pattern.startsWith(">=")) {
                    double rhs = parseDoubleSafe(pattern.substring(2), Double.NaN);
                    if (Double.isFinite(rhs)) return val >= rhs;
                } else if (pattern.startsWith("<=")) {
                    double rhs = parseDoubleSafe(pattern.substring(2), Double.NaN);
                    if (Double.isFinite(rhs)) return val <= rhs;
                } else if (pattern.startsWith(">")) {
                    double rhs = parseDoubleSafe(pattern.substring(1), Double.NaN);
                    if (Double.isFinite(rhs)) return val > rhs;
                } else if (pattern.startsWith("<")) {
                    double rhs = parseDoubleSafe(pattern.substring(1), Double.NaN);
                    if (Double.isFinite(rhs)) return val < rhs;
                }
                double exactNum = parseDoubleSafe(pattern, Double.NaN);
                if (Double.isFinite(exactNum)) {
                    return Math.abs(val - exactNum) <= 1e-6;
                }
            }
        }

        // 3. Glob wildcards (* and ?) with capture extraction for * segments
        if (pattern.indexOf('*') >= 0 || pattern.indexOf('?') >= 0) {
            return matchGlob(text, pattern, outCaps);
        }

        // 4. Case-insensitive exact string match
        return text.equalsIgnoreCase(pattern);
    }

    private static boolean isPotentiallyCatastrophicRegex(String expr) {
        // Reject nested quantifiers like (a+)+, (.*)*, (\w+){2,} and backreferences
        if (expr.contains("\\1") || expr.contains("\\2") || expr.contains("\\3")) {
            return true;
        }
        int depth = 0;
        boolean groupHasQuantifier = false;
        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (c == '\\') {
                i++;
                continue;
            }
            if (c == '(') {
                depth++;
                groupHasQuantifier = false;
            } else if (c == ')') {
                if (groupHasQuantifier && i + 1 < expr.length()) {
                    char next = expr.charAt(i + 1);
                    if (next == '+' || next == '*' || next == '{') {
                        return true;
                    }
                }
                depth = Math.max(0, depth - 1);
            } else if (depth > 0 && (c == '+' || c == '*' || c == '{')) {
                groupHasQuantifier = true;
            }
        }
        return false;
    }

    private static boolean matchGlob(String text, String glob, String[] outCaps) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                regex.append("(.*?)");
            } else if (c == '?') {
                regex.append("(.)");
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        regex.append('$');
        try {
            Matcher m = Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(text);
            if (!m.matches()) {
                return false;
            }
            if (outCaps != null) {
                int max = Math.min(outCaps.length, m.groupCount());
                for (int i = 0; i < max; i++) {
                    String g = m.group(i + 1);
                    outCaps[i] = g == null ? "" : g;
                }
            }
            return true;
        } catch (PatternSyntaxException ignored) {
            return false;
        }
    }

    private static void registerStringSplit() {
        add("string_split", "String Split", "Splits String In by Delimiter into Part_1..4 and Count",
                GateCategory.STRING,
                List.of(
                        stringInput("In"),
                        stringInput("Delimiter"),
                        numberInput("Trim", 1.0).asAdvanced(),
                        stringOutput("Part_1"),
                        stringOutput("Part_2"),
                        stringOutput("Part_3"),
                        stringOutput("Part_4"),
                        numberOutput("Count")
                ),
                ctx -> {
                    String src = ctx.str("In");
                    String delim = ctx.str("Delimiter");
                    if (delim.isEmpty()) {
                        delim = ",";
                    }
                    boolean trim = ctx.bool("Trim");
                    if (src.isEmpty()) {
                        for (int i = 1; i <= 4; i++) {
                            ctx.outString("Part_" + i, "");
                        }
                        ctx.outNumber("Count", 0);
                        return;
                    }
                    String[] parts = src.split(Pattern.quote(delim), -1);
                    ctx.outNumber("Count", parts.length);
                    for (int i = 0; i < 4; i++) {
                        String p = i < parts.length ? parts[i] : "";
                        if (trim) {
                            p = p.trim();
                        }
                        ctx.outString("Part_" + (i + 1), p);
                    }
                });
    }

    private static void registerDebounceFilter() {
        add("debounce_filter", "Debounce / Filter", "Turns ON only after In stays continuously high for HoldTicks",
                GateCategory.MEMORY_TIME,
                List.of(
                        numberInput("In"),
                        numberInput("HoldTicks", 10.0),
                        numberInput("Reset", 0.0).asAdvanced(),
                        numberOutput("Out"),
                        numberOutput("Progress").asAdvanced()
                ),
                ctx -> {
                    GateState st = ctx.state();
                    long tick = ctx.currentTick();
                    int holdTicks = Math.max(1, Math.min(MAX_DEBOUNCE_TICKS, (int) Math.round(ctx.num("HoldTicks"))));

                    // Chunk-unload freeze: hold progress without jumping elapsed ticks
                    if (ctx.hasAnyUnloadedInput()) {
                        st.putLong("lastTick", tick);
                        boolean prevOut = st.getBoolean("out", false);
                        double prevProg = st.getDouble("prog", 0.0);
                        ctx.outBool("Out", prevOut);
                        ctx.outNumber("Progress", prevProg);
                        return;
                    }

                    boolean reset = ctx.bool("Reset");
                    boolean inHigh = ctx.bool("In");
                    boolean wasHigh = st.getBoolean("wasHigh", false);
                    long lastTick = st.getLong("lastTick", tick);
                    long dt = Math.max(0L, tick - lastTick);
                    double elapsed = st.getDouble("elapsed", 0.0);

                    boolean out;
                    double prog;
                    if (reset || !inHigh) {
                        elapsed = 0.0;
                        out = false;
                        prog = 0.0;
                    } else {
                        if (wasHigh) {
                            elapsed = Math.min(holdTicks, elapsed + dt);
                        } else {
                            elapsed = 0.0;
                        }
                        prog = Math.min(1.0, elapsed / holdTicks);
                        out = elapsed >= holdTicks;
                        if (!out) {
                            ctx.requestNextTick();
                        }
                    }

                    st.putBoolean("wasHigh", inHigh && !reset);
                    st.putLong("lastTick", tick);
                    st.putDouble("elapsed", elapsed);
                    st.putBoolean("out", out);
                    st.putDouble("prog", prog);
                    ctx.outBool("Out", out);
                    ctx.outNumber("Progress", prog);
                });
    }

    private static void registerSynchronizer() {
        add("synchronizer", "Synchronizer", "All-Ready Barrier: fires a 1-tick pulse once all connected In_1..4 have pulsed",
                GateCategory.MEMORY_TIME,
                List.of(
                        numberInput("In_1"),
                        numberInput("In_2"),
                        numberInput("In_3"),
                        numberInput("In_4"),
                        numberInput("Reset", 0.0),
                        numberOutput("Out"),
                        numberOutput("ReadyCount"),
                        numberOutput("ReadyMask").asAdvanced()
                ),
                ctx -> {
                    GateState st = ctx.state();
                    int connectedMask = 0;
                    for (int i = 0; i < 4; i++) {
                        if (ctx.isConnected("In_" + (i + 1))) {
                            connectedMask |= (1 << i);
                        }
                    }
                    // If nothing wired (e.g., constant test), default to requiring In_1 & In_2
                    int requiredMask = connectedMask == 0 ? 0b0011 : connectedMask;

                    boolean reset = ctx.bool("Reset");
                    boolean firingLastTick = st.getBoolean("fired", false);
                    int readyMask = (int) st.getLong("readyMask", 0L);
                    int prevHighMask = (int) st.getLong("prevHigh", 0L);

                    if (reset || firingLastTick) {
                        readyMask = 0;
                    }

                    int curHighMask = 0;
                    for (int i = 0; i < 4; i++) {
                        int bit = (1 << i);
                        boolean high = ctx.bool("In_" + (i + 1));
                        if (high) {
                            curHighMask |= bit;
                            boolean rising = (prevHighMask & bit) == 0;
                            if (!reset && (rising || !firingLastTick) && (requiredMask & bit) != 0) {
                                readyMask |= bit;
                            }
                        }
                    }

                    readyMask &= requiredMask;
                    boolean allReady = !reset && requiredMask != 0 && readyMask == requiredMask;

                    st.putLong("prevHigh", curHighMask);
                    st.putLong("readyMask", allReady ? 0L : readyMask);
                    st.putBoolean("fired", allReady);

                    if (allReady) {
                        ctx.requestNextTick();
                    }
                    ctx.outBool("Out", allReady);
                    ctx.outNumber("ReadyCount", Integer.bitCount(readyMask));
                    ctx.outNumber("ReadyMask", readyMask);
                });
    }

    private static void registerSignalBlocker() {
        add("signal_blocker", "Signal Blocker", "Typed relay: passes In while Allow != 0; outputs 0 or holds last when blocked",
                GateCategory.LOGIC,
                List.of(
                        anyInput("In"),
                        numberInput("Allow", 1.0),
                        numberInput("HoldLast", 0.0).asAdvanced(),
                        anyOutput("Out")
                ),
                ctx -> {
                    GateState st = ctx.state();
                    boolean allow = ctx.bool("Allow");
                    boolean holdLast = ctx.bool("HoldLast");
                    WireValue in = ctx.input("In");
                    if (allow) {
                        st.putValue("last", in);
                        ctx.out("Out", in);
                    } else if (holdLast) {
                        ctx.out("Out", st.getValue("last", WireValue.ZERO));
                    } else {
                        ctx.out("Out", WireValue.ZERO);
                    }
                });
    }

    private static void registerMultiStats() {
        add("multi_stats", "Pick Best / Multi-Stats", "Computes Min, Max, indices, Sum, and Avg across wired In_1..4 (In_1..8 Adv)",
                GateCategory.ARITHMETIC,
                List.of(
                        numberInput("In_1"),
                        numberInput("In_2"),
                        numberInput("In_3"),
                        numberInput("In_4"),
                        numberInput("In_5").asAdvanced(),
                        numberInput("In_6").asAdvanced(),
                        numberInput("In_7").asAdvanced(),
                        numberInput("In_8").asAdvanced(),
                        numberOutput("MinVal"),
                        numberOutput("MinIndex"),
                        numberOutput("MaxVal"),
                        numberOutput("MaxIndex"),
                        numberOutput("Sum"),
                        numberOutput("Avg"),
                        numberOutput("Count").asAdvanced()
                ),
                ctx -> {
                    boolean anyConnected = false;
                    for (int i = 1; i <= 8; i++) {
                        if (ctx.isConnected("In_" + i)) {
                            anyConnected = true;
                            break;
                        }
                    }
                    double minVal = Double.POSITIVE_INFINITY;
                    double maxVal = Double.NEGATIVE_INFINITY;
                    int minIdx = 0;
                    int maxIdx = 0;
                    double sum = 0.0;
                    int count = 0;

                    int upper = anyConnected ? 8 : 4;
                    for (int i = 1; i <= upper; i++) {
                        if (anyConnected && !ctx.isConnected("In_" + i)) {
                            continue;
                        }
                        double v = ctx.num("In_" + i);
                        if (v < minVal) {
                            minVal = v;
                            minIdx = i;
                        }
                        if (v > maxVal) {
                            maxVal = v;
                            maxIdx = i;
                        }
                        sum += v;
                        count++;
                    }

                    if (count == 0) {
                        minVal = 0.0;
                        maxVal = 0.0;
                    }
                    ctx.outNumber("MinVal", minVal);
                    ctx.outNumber("MinIndex", minIdx);
                    ctx.outNumber("MaxVal", maxVal);
                    ctx.outNumber("MaxIndex", maxIdx);
                    ctx.outNumber("Sum", sum);
                    ctx.outNumber("Avg", count > 0 ? sum / count : 0.0);
                    ctx.outNumber("Count", count);
                });
    }

    private static void registerQuatCompose() {
        add("quat_compose", "Quat Compose", "Multiplies 3D rotations A x B via unit quaternions (InvertA/InvertB conjugates)",
                GateCategory.VECTOR,
                List.of(
                        vectorInput("AnglesA"),
                        vectorInput("AnglesB"),
                        numberInput("InvertA", 0.0),
                        numberInput("InvertB", 0.0),
                        numberInput("PitchA").asAdvanced(),
                        numberInput("YawA").asAdvanced(),
                        numberInput("RollA").asAdvanced(),
                        numberInput("PitchB").asAdvanced(),
                        numberInput("YawB").asAdvanced(),
                        numberInput("RollB").asAdvanced(),
                        vectorOutput("Angles"),
                        numberOutput("Pitch"),
                        numberOutput("Yaw"),
                        numberOutput("Roll")
                ),
                ctx -> {
                    OrientationMath.Quat qa = resolveQuaternionInput(ctx, "AnglesA", "PitchA", "YawA", "RollA");
                    OrientationMath.Quat qb = resolveQuaternionInput(ctx, "AnglesB", "PitchB", "YawB", "RollB");
                    if (ctx.bool("InvertA")) {
                        qa = qa.conjugate();
                    }
                    if (ctx.bool("InvertB")) {
                        qb = qb.conjugate();
                    }
                    OrientationMath.EulerAngles out = qa.multiply(qb).toEuler();
                    ctx.outVector("Angles", new Vec3d(out.pitchDeg(), out.yawDeg(), out.rollDeg()));
                    ctx.outNumber("Pitch", out.pitchDeg());
                    ctx.outNumber("Yaw", out.yawDeg());
                    ctx.outNumber("Roll", out.rollDeg());
                });
    }

    private static void registerControlMixer() {
        add("control_mixer", "Brass Control Mixer", "4-axis (Throttle/Pitch/Yaw/Roll) to 4-8 actuator mixer with presets & peak normalization",
                GateCategory.ARITHMETIC,
                List.of(
                        numberInput("Throttle"),
                        numberInput("Pitch"),
                        numberInput("Yaw"),
                        numberInput("Roll"),
                        numberInput("Preset", 0.0),
                        numberInput("Normalize", 1.0).asAdvanced(),
                        numberInput("Gain", 1.0).asAdvanced(),
                        numberOutput("Out_1"),
                        numberOutput("Out_2"),
                        numberOutput("Out_3"),
                        numberOutput("Out_4"),
                        numberOutput("Out_5").asAdvanced(),
                        numberOutput("Out_6").asAdvanced(),
                        numberOutput("Out_7").asAdvanced(),
                        numberOutput("Out_8").asAdvanced()
                ),
                ctx -> {
                    double t = ctx.num("Throttle");
                    double p = ctx.num("Pitch");
                    double y = ctx.num("Yaw");
                    double r = ctx.num("Roll");
                    int preset = Math.max(0, Math.min(3, (int) Math.round(ctx.num("Preset"))));
                    boolean normalize = ctx.bool("Normalize");
                    double gain = ctx.num("Gain");

                    double[] raw = new double[8];
                    switch (preset) {
                        case 0 -> {
                            // Preset 0: Tank / Differential Drive (Out_1=Left, Out_2=Right, Out_3=LeftRear, Out_4=RightRear)
                            raw[0] = t + y;
                            raw[1] = t - y;
                            raw[2] = t + y;
                            raw[3] = t - y;
                        }
                        case 1 -> {
                            // Preset 1: Quadcopter X (FL, FR, RL, RR; plus +5..8 for Octocopter coaxial)
                            raw[0] = t + p + r - y;
                            raw[1] = t + p - r + y;
                            raw[2] = t - p + r + y;
                            raw[3] = t - p - r - y;
                            raw[4] = raw[0];
                            raw[5] = raw[1];
                            raw[6] = raw[2];
                            raw[7] = raw[3];
                        }
                        case 2 -> {
                            // Preset 2: Twin-Prop Airship (Port Engine, Starboard Engine, Pitch Elevator, Rudder)
                            raw[0] = t + y;
                            raw[1] = t - y;
                            raw[2] = p;
                            raw[3] = y;
                            raw[4] = r;
                            raw[5] = -r;
                        }
                        case 3 -> {
                            // Preset 3: V-Tail Aircraft (Main Thrust, Left V-Tail, Right V-Tail, Left/Right Ailerons)
                            raw[0] = t;
                            raw[1] = p + y;
                            raw[2] = p - y;
                            raw[3] = r;
                            raw[4] = -r;
                        }
                    }

                    if (normalize) {
                        double maxAbs = 1.0;
                        for (double v : raw) {
                            maxAbs = Math.max(maxAbs, Math.abs(v));
                        }
                        if (maxAbs > 1.0) {
                            for (int i = 0; i < raw.length; i++) {
                                raw[i] /= maxAbs;
                            }
                        }
                    }

                    for (int i = 0; i < 8; i++) {
                        ctx.outNumber("Out_" + (i + 1), raw[i] * gain);
                    }
                });
    }

    private static void registerBitmaskGates() {
        add("bit_unpack", "Bit Unpack", "Unpacks integer bitmask (Crafter/Bookshelf/FaultMask) into Bit_0..15",
                GateCategory.LOGIC,
                List.of(
                        numberInput("Mask"),
                        numberInput("Shift", 0.0).asAdvanced(),
                        numberOutput("Bit_0"), numberOutput("Bit_1"), numberOutput("Bit_2"), numberOutput("Bit_3"),
                        numberOutput("Bit_4"), numberOutput("Bit_5"), numberOutput("Bit_6"), numberOutput("Bit_7"),
                        numberOutput("Bit_8").asAdvanced(), numberOutput("Bit_9").asAdvanced(),
                        numberOutput("Bit_10").asAdvanced(), numberOutput("Bit_11").asAdvanced(),
                        numberOutput("Bit_12").asAdvanced(), numberOutput("Bit_13").asAdvanced(),
                        numberOutput("Bit_14").asAdvanced(), numberOutput("Bit_15").asAdvanced(),
                        numberOutput("SetCount")
                ),
                ctx -> {
                    long mask = Math.round(ctx.num("Mask"));
                    int shift = Math.max(0, Math.min(31, (int) Math.round(ctx.num("Shift"))));
                    long shifted = mask >>> shift;
                    int setCount = 0;
                    for (int i = 0; i < 16; i++) {
                        boolean on = ((shifted >>> i) & 1L) != 0L;
                        if (on) setCount++;
                        ctx.outBool("Bit_" + i, on);
                    }
                    ctx.outNumber("SetCount", setCount);
                });

        add("bit_pack", "Bit Pack", "Packs Bit_0..15 inputs into an integer bitmask (e.g., Crafter DisableMask / Annunciator)",
                GateCategory.LOGIC,
                List.of(
                        numberInput("Bit_0"), numberInput("Bit_1"), numberInput("Bit_2"), numberInput("Bit_3"),
                        numberInput("Bit_4"), numberInput("Bit_5"), numberInput("Bit_6"), numberInput("Bit_7"),
                        numberInput("Bit_8").asAdvanced(), numberInput("Bit_9").asAdvanced(),
                        numberInput("Bit_10").asAdvanced(), numberInput("Bit_11").asAdvanced(),
                        numberInput("Bit_12").asAdvanced(), numberInput("Bit_13").asAdvanced(),
                        numberInput("Bit_14").asAdvanced(), numberInput("Bit_15").asAdvanced(),
                        numberOutput("Mask"),
                        numberOutput("SetCount")
                ),
                ctx -> {
                    int mask = 0;
                    int setCount = 0;
                    for (int i = 0; i < 16; i++) {
                        if (ctx.bool("Bit_" + i)) {
                            mask |= (1 << i);
                            setCount++;
                        }
                    }
                    ctx.outNumber("Mask", mask);
                    ctx.outNumber("SetCount", setCount);
                });
    }

    private static boolean looksNumeric(String s) {
        if (s == null || s.isBlank()) {
            return false;
        }
        String t = s.trim();
        char c0 = t.charAt(0);
        return (c0 >= '0' && c0 <= '9') || c0 == '-' || c0 == '+' || c0 == '.';
    }

    private static double parseDoubleSafe(String s, double def) {
        try {
            double v = Double.parseDouble(s.trim());
            return Double.isFinite(v) ? v : def;
        } catch (NumberFormatException ignored) {
            return def;
        }
    }
}

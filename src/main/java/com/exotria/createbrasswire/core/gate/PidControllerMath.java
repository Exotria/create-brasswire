package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.value.Vec3d;

/**
 * Pure-Java Self-Diagnosing PID Controller engine ("Brass Regulator" superset).
 *
 * <p>Preserves full manual {@code Kp / Ki / Kd} tuning and conditional anti-windup as the baseline,
 * while layering on:
 * <ul>
 *     <li>Simple-mode {@link Responsiveness} presets ({@code Gentle / Balanced / Snappy})</li>
 *     <li>Configurable {@code Deadband} jitter suppression and explicit {@code IntegralMax} windup clamp</li>
 *     <li>Single-wire {@code Debug} output ({@code Vec3(Setpoint, Process, Output)}) for Oscilloscope plotting</li>
 *     <li>Normalized diegetic error needle position ({@code [-1.0, +1.0]}) + saturation flag</li>
 *     <li>Non-destructive open-loop step-test Auto-Tune that nudges the output once, measures the plant
 *     response curve, and suggests sane starting {@code Kp / Ki / Kd} values</li>
 *     <li>Safe chunk-unload freezing ({@code LinkValid = 0}) and world-load volatile state reset</li>
 * </ul>
 */
public final class PidControllerMath {

    public static final String GATE_ID = "pid_controller";

    // GateState keys
    public static final String KEY_INTEGRAL = "integral";
    public static final String KEY_PREV_PROCESS = "prevProcess";
    public static final String KEY_LAST_OUT = "lastOut";
    public static final String KEY_LAST_ERROR = "lastError";
    public static final String KEY_INIT = "init";
    public static final String KEY_LAST_TICK = "lastTick";
    public static final String KEY_NEEDLE = "needle";
    public static final String KEY_SATURATED = "saturated";

    // Auto-tune keys
    public static final String KEY_TUNE_STATUS = "tuneStatus";
    public static final String KEY_TUNE_PHASE = "tunePhase";
    public static final String KEY_TUNE_TICKS = "tuneTicks";
    public static final String KEY_TUNE_BASE_OUT = "tuneBaseOut";
    public static final String KEY_TUNE_STEP_OUT = "tuneStepOut";
    public static final String KEY_TUNE_BASE_PROC = "tuneBaseProc";
    public static final String KEY_TUNE_PREV_PROC = "tunePrevProc";
    public static final String KEY_TUNE_DEAD_TICKS = "tuneDeadTicks";
    public static final String KEY_TUNE_MAX_RATE = "tuneMaxRate";
    public static final String KEY_TUNE_PEAK_DELTA = "tunePeakDelta";
    public static final String KEY_TUNE_SETTLE_TICKS = "tuneSettleTicks";
    public static final String KEY_TUNE_PREV_TRIG = "tunePrevTrig";
    public static final String KEY_TUNE_ARMED = "tuneArmed";
    public static final String KEY_TUNE_KP = "tuneKp";
    public static final String KEY_TUNE_KI = "tuneKi";
    public static final String KEY_TUNE_KD = "tuneKd";

    private static final int PHASE_NONE = 0;
    private static final int PHASE_BASELINE = 1;
    private static final int PHASE_STEP = 2;

    private static final int BASELINE_TICKS = 4;
    private static final int MAX_STEP_TICKS = 40;
    private static final int SETTLE_REQUIRED_TICKS = 6;
    private static final double RESPONSE_THRESHOLD = 0.02;

    private PidControllerMath() {}

    /**
     * Simple-mode responsiveness presets mapping directly onto {@code Kp / Ki / Kd} inline constants.
     */
    public enum Responsiveness {
        GENTLE("gentle", "Gentle", 0.4, 0.05, 0.15),
        BALANCED("balanced", "Balanced", 1.0, 0.15, 0.25),
        SNAPPY("snappy", "Snappy", 2.2, 0.45, 0.40);

        private final String id;
        private final String displayName;
        private final double kp;
        private final double ki;
        private final double kd;

        Responsiveness(String id, String displayName, double kp, double ki, double kd) {
            this.id = id;
            this.displayName = displayName;
            this.kp = kp;
            this.ki = ki;
            this.kd = kd;
        }

        public String id() { return id; }
        public String displayName() { return displayName; }
        public double kp() { return kp; }
        public double ki() { return ki; }
        public double kd() { return kd; }

        public Responsiveness next() {
            Responsiveness[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        /**
         * Returns the matching preset if the given gains equal a preset within tolerance, or {@code null} if Custom.
         */
        public static Responsiveness match(double kp, double ki, double kd) {
            for (Responsiveness preset : values()) {
                if (Math.abs(preset.kp - kp) < 1e-4
                        && Math.abs(preset.ki - ki) < 1e-4
                        && Math.abs(preset.kd - kd) < 1e-4) {
                    return preset;
                }
            }
            return null;
        }
    }

    public enum TuneStatus {
        IDLE(0, "Idle"),
        TESTING(1, "Testing..."),
        READY(2, "Suggested Ready"),
        NO_RESPONSE(3, "No Response");

        private final int code;
        private final String displayName;

        TuneStatus(int code, String displayName) {
            this.code = code;
            this.displayName = displayName;
        }

        public int code() { return code; }
        public String displayName() { return displayName; }

        public static TuneStatus byCode(long code) {
            for (TuneStatus s : values()) {
                if (s.code == code) return s;
            }
            return IDLE;
        }
    }

    /**
     * Arms a step-test Auto-Tune sequence on the next evaluation tick (used by the GUI Auto-Tune button).
     */
    public static void requestAutoTune(GateState state) {
        if (state != null) {
            state.putBoolean(KEY_TUNE_ARMED, true);
        }
    }

    /**
     * Resets volatile runtime accumulators on server world/chunk load so parked airships or
     * machines never lunge from stale integral windup or interrupted step-tests.
     * Preserves any completed {@link TuneStatus#READY} suggested gains.
     */
    public static void resetVolatileRuntimeState(GateState state) {
        if (state == null) {
            return;
        }
        state.putDouble(KEY_INTEGRAL, 0.0);
        state.putDouble(KEY_PREV_PROCESS, 0.0);
        state.putDouble(KEY_LAST_OUT, 0.0);
        state.putDouble(KEY_LAST_ERROR, 0.0);
        state.putBoolean(KEY_INIT, false);
        state.putDouble(KEY_NEEDLE, 0.0);
        state.putBoolean(KEY_SATURATED, false);
        state.putLong(KEY_TUNE_PHASE, PHASE_NONE);
        state.putLong(KEY_TUNE_TICKS, 0L);
        state.putBoolean(KEY_TUNE_ARMED, false);
        if (getTuneStatus(state) == TuneStatus.TESTING) {
            state.putLong(KEY_TUNE_STATUS, TuneStatus.IDLE.code());
        }
    }

    public static double getNeedle(GateState state) {
        return state == null ? 0.0 : clamp(state.getDouble(KEY_NEEDLE, 0.0), -1.0, 1.0);
    }

    public static boolean isSaturated(GateState state) {
        return state != null && state.getBoolean(KEY_SATURATED, false);
    }

    public static TuneStatus getTuneStatus(GateState state) {
        return state == null ? TuneStatus.IDLE : TuneStatus.byCode(state.getLong(KEY_TUNE_STATUS, TuneStatus.IDLE.code()));
    }

    public static double getSuggestedKp(GateState state) {
        return state == null ? 0.0 : state.getDouble(KEY_TUNE_KP, 0.0);
    }

    public static double getSuggestedKi(GateState state) {
        return state == null ? 0.0 : state.getDouble(KEY_TUNE_KI, 0.0);
    }

    public static double getSuggestedKd(GateState state) {
        return state == null ? 0.0 : state.getDouble(KEY_TUNE_KD, 0.0);
    }

    /**
     * Evaluates one discrete tick of the {@code pid_controller} gate.
     */
    public static void evaluate(GateEvalContext ctx) {
        GateState s = ctx.state();

        // 1. Chunk-border safety: freeze all dynamic state when any wired input is in an unloaded chunk.
        if (ctx.hasAnyUnloadedInput()) {
            // Abort any active step-test so we never hold a synthetic step excitation across an unload.
            if (s.getLong(KEY_TUNE_PHASE, PHASE_NONE) != PHASE_NONE) {
                s.putLong(KEY_TUNE_PHASE, PHASE_NONE);
                s.putLong(KEY_TUNE_TICKS, 0L);
                s.putLong(KEY_TUNE_STATUS, TuneStatus.IDLE.code());
            }
            s.putBoolean(KEY_TUNE_ARMED, false);
            s.putLong(KEY_LAST_TICK, ctx.currentTick());

            double frozenOut = s.getDouble(KEY_LAST_OUT, 0.0);
            double frozenErr = s.getDouble(KEY_LAST_ERROR, 0.0);
            double frozenSetpoint = s.getDouble("lastSetpoint", 0.0);
            double frozenProcess = s.getDouble(KEY_PREV_PROCESS, 0.0);

            ctx.outNumber("Out", frozenOut);
            ctx.outNumber("Error", frozenErr);
            ctx.outNumber("Integral", s.getDouble(KEY_INTEGRAL, 0.0));
            ctx.outBool("LinkValid", false);
            ctx.outVector("Debug", new Vec3d(frozenSetpoint, frozenProcess, frozenOut));
            return;
        }

        double setpoint = sanitize(ctx.num("Setpoint"));
        double process = sanitize(ctx.num("Process"));
        double kp = sanitize(ctx.num("Kp"));
        double ki = sanitize(ctx.num("Ki"));
        double kd = sanitize(ctx.num("Kd"));
        double outMinRaw = sanitize(ctx.num("OutMin"));
        double outMaxRaw = sanitize(ctx.num("OutMax"));
        double lo = Math.min(outMinRaw, outMaxRaw);
        double hi = Math.max(outMinRaw, outMaxRaw);
        double deadband = Math.max(0.0, sanitize(ctx.num("Deadband")));
        double integralMax = Math.max(0.0, sanitize(ctx.num("IntegralMax")));

        boolean autoTuneInput = ctx.bool("AutoTune");
        boolean prevTrig = s.getBoolean(KEY_TUNE_PREV_TRIG, false);
        boolean risingTuneEdge = autoTuneInput && !prevTrig;
        s.putBoolean(KEY_TUNE_PREV_TRIG, autoTuneInput);

        // 2. Explicit Reset clears integral, derivative history, and cancels any active step-test.
        if (ctx.bool("Reset")) {
            double err = setpoint - process;
            s.putDouble(KEY_INTEGRAL, 0.0);
            s.putDouble(KEY_PREV_PROCESS, process);
            s.putDouble(KEY_LAST_OUT, 0.0);
            s.putDouble(KEY_LAST_ERROR, err);
            s.putDouble("lastSetpoint", setpoint);
            s.putBoolean(KEY_INIT, true);
            s.putLong(KEY_LAST_TICK, ctx.currentTick());
            s.putDouble(KEY_NEEDLE, 0.0);
            s.putBoolean(KEY_SATURATED, false);
            s.putLong(KEY_TUNE_PHASE, PHASE_NONE);
            s.putLong(KEY_TUNE_TICKS, 0L);
            s.putBoolean(KEY_TUNE_ARMED, false);
            if (getTuneStatus(s) == TuneStatus.TESTING) {
                s.putLong(KEY_TUNE_STATUS, TuneStatus.IDLE.code());
            }

            ctx.outNumber("Out", 0.0);
            ctx.outNumber("Error", err);
            ctx.outNumber("Integral", 0.0);
            ctx.outBool("LinkValid", true);
            ctx.outVector("Debug", new Vec3d(setpoint, process, 0.0));
            return;
        }

        // 3. Check Auto-Tune trigger (rising edge on wire port OR GUI request).
        boolean armed = s.getBoolean(KEY_TUNE_ARMED, false);
        if ((risingTuneEdge || armed) && s.getLong(KEY_TUNE_PHASE, PHASE_NONE) == PHASE_NONE) {
            s.putBoolean(KEY_TUNE_ARMED, false);
            startStepTest(s, setpoint, process, lo, hi, ctx.currentTick());
        } else {
            s.putBoolean(KEY_TUNE_ARMED, false);
        }

        // 4. Execute Auto-Tune step-test if active.
        long phase = s.getLong(KEY_TUNE_PHASE, PHASE_NONE);
        if (phase != PHASE_NONE) {
            evaluateStepTest(ctx, s, setpoint, process, lo, hi);
            return;
        }

        // 5. Standard discrete PID with derivative-on-measurement, deadband, and anti-windup.
        boolean init = s.getBoolean(KEY_INIT, false);
        long lastTick = s.getLong(KEY_LAST_TICK, ctx.currentTick() - 1);
        long dtTicks = Math.max(1L, ctx.currentTick() - lastTick);
        double dt = dtTicks / 20.0;

        double rawError = setpoint - process;
        double effectiveError = Math.abs(rawError) <= deadband ? 0.0 : rawError;
        double prevProcess = init ? s.getDouble(KEY_PREV_PROCESS, process) : process;
        double integral = s.getDouble(KEY_INTEGRAL, 0.0);

        // Derivative on measurement avoids setpoint kick
        double dTerm = init ? (-kd * (process - prevProcess) / dt) : 0.0;
        double pTerm = kp * effectiveError;
        double candidateIntegral = integral + effectiveError * dt;
        double unclamped = pTerm + ki * candidateIntegral + dTerm;

        // Conditional integration anti-windup: only integrate if not saturating further in same direction
        boolean saturatingHigh = unclamped > hi && effectiveError > 0.0;
        boolean saturatingLow = unclamped < lo && effectiveError < 0.0;
        if (!saturatingHigh && !saturatingLow) {
            integral = candidateIntegral;
            if (integralMax > 0.0) {
                integral = clamp(integral, -integralMax, integralMax);
            } else if (Math.abs(ki) > 1e-12) {
                double maxI = Math.max(Math.abs(lo), Math.abs(hi)) / Math.abs(ki);
                integral = clamp(integral, -maxI, maxI);
            }
        } else if (integralMax > 0.0) {
            integral = clamp(integral, -integralMax, integralMax);
        }

        double rawOut = pTerm + ki * integral + dTerm;
        double output = clamp(rawOut, lo, hi);
        boolean saturated = (rawOut > hi + 1e-6) || (rawOut < lo - 1e-6);
        double needle = computeNeedle(effectiveError, kp, lo, hi, rawOut);

        s.putDouble(KEY_INTEGRAL, integral);
        s.putDouble(KEY_PREV_PROCESS, process);
        s.putDouble(KEY_LAST_OUT, output);
        s.putDouble(KEY_LAST_ERROR, rawError);
        s.putDouble("lastSetpoint", setpoint);
        s.putBoolean(KEY_INIT, true);
        s.putLong(KEY_LAST_TICK, ctx.currentTick());
        s.putDouble(KEY_NEEDLE, needle);
        s.putBoolean(KEY_SATURATED, saturated);

        ctx.outNumber("Out", output);
        ctx.outNumber("Error", rawError);
        ctx.outNumber("Integral", integral);
        ctx.outBool("LinkValid", true);
        ctx.outVector("Debug", new Vec3d(setpoint, process, output));

        if (Math.abs(effectiveError) > 1e-4 && (Math.abs(ki) > 1e-9 || Math.abs(kd) > 1e-9)) {
            ctx.requestNextTick();
        }
    }

    private static void startStepTest(GateState s, double setpoint, double process, double lo, double hi, long currentTick) {
        double span = Math.max(0.0, hi - lo);
        double baseOut = clamp(s.getDouble(KEY_LAST_OUT, (lo + hi) * 0.5), lo, hi);
        double mag = span > 1e-6 ? clamp(span * 0.25, Math.min(0.5, span), span) : 0.0;

        // Nudge toward setpoint if there is headroom; otherwise nudge in whichever direction has headroom.
        double dir = (setpoint - process) < 0.0 ? -1.0 : 1.0;
        double stepOut = clamp(baseOut + dir * mag, lo, hi);
        if (Math.abs(stepOut - baseOut) < Math.min(0.1, span * 0.1)) {
            stepOut = clamp(baseOut - dir * mag, lo, hi);
        }

        s.putLong(KEY_TUNE_PHASE, PHASE_BASELINE);
        s.putLong(KEY_TUNE_TICKS, 0L);
        s.putLong(KEY_TUNE_STATUS, TuneStatus.TESTING.code());
        s.putDouble(KEY_TUNE_BASE_OUT, baseOut);
        s.putDouble(KEY_TUNE_STEP_OUT, stepOut);
        s.putDouble(KEY_TUNE_BASE_PROC, process);
        s.putDouble(KEY_TUNE_PREV_PROC, process);
        s.putLong(KEY_TUNE_DEAD_TICKS, 0L);
        s.putDouble(KEY_TUNE_MAX_RATE, 0.0);
        s.putDouble(KEY_TUNE_PEAK_DELTA, 0.0);
        s.putLong(KEY_TUNE_SETTLE_TICKS, 0L);
        s.putLong(KEY_LAST_TICK, currentTick);
    }

    private static void evaluateStepTest(
            GateEvalContext ctx,
            GateState s,
            double setpoint,
            double process,
            double lo,
            double hi
    ) {
        long phase = s.getLong(KEY_TUNE_PHASE, PHASE_NONE);
        long ticks = s.getLong(KEY_TUNE_TICKS, 0L) + 1L;
        long lastTick = s.getLong(KEY_LAST_TICK, ctx.currentTick() - 1);
        long dtTicks = Math.max(1L, ctx.currentTick() - lastTick);
        double dt = dtTicks / 20.0;

        double baseOut = clamp(s.getDouble(KEY_TUNE_BASE_OUT, 0.0), lo, hi);
        double stepOut = clamp(s.getDouble(KEY_TUNE_STEP_OUT, 0.0), lo, hi);
        double activeOut;
        boolean finished = false;
        boolean settledEarly = false;

        if (phase == PHASE_BASELINE) {
            activeOut = baseOut;
            s.putDouble(KEY_TUNE_BASE_PROC, process);
            s.putDouble(KEY_TUNE_PREV_PROC, process);
            if (ticks >= BASELINE_TICKS) {
                s.putLong(KEY_TUNE_PHASE, PHASE_STEP);
                s.putLong(KEY_TUNE_TICKS, 0L);
                activeOut = stepOut;
            } else {
                s.putLong(KEY_TUNE_TICKS, ticks);
            }
        } else {
            activeOut = stepOut;
            double baseProc = s.getDouble(KEY_TUNE_BASE_PROC, process);
            double prevProc = s.getDouble(KEY_TUNE_PREV_PROC, process);
            double deltaFromBase = process - baseProc;
            double instRate = Math.abs(process - prevProc) / dt;

            long deadTicks = s.getLong(KEY_TUNE_DEAD_TICKS, 0L);
            if (deadTicks == 0L && Math.abs(deltaFromBase) > RESPONSE_THRESHOLD) {
                deadTicks = ticks;
                s.putLong(KEY_TUNE_DEAD_TICKS, deadTicks);
            }

            double maxRate = Math.max(s.getDouble(KEY_TUNE_MAX_RATE, 0.0), instRate);
            s.putDouble(KEY_TUNE_MAX_RATE, maxRate);

            double prevPeak = s.getDouble(KEY_TUNE_PEAK_DELTA, 0.0);
            if (Math.abs(deltaFromBase) > Math.abs(prevPeak)) {
                s.putDouble(KEY_TUNE_PEAK_DELTA, deltaFromBase);
            }

            long settleTicks = s.getLong(KEY_TUNE_SETTLE_TICKS, 0L);
            if (deadTicks > 0L && maxRate > 1e-4 && instRate < maxRate * 0.05) {
                settleTicks++;
            } else {
                settleTicks = 0L;
            }
            s.putLong(KEY_TUNE_SETTLE_TICKS, settleTicks);
            s.putDouble(KEY_TUNE_PREV_PROC, process);
            s.putLong(KEY_TUNE_TICKS, ticks);

            if (settleTicks >= SETTLE_REQUIRED_TICKS) {
                finished = true;
                settledEarly = true;
            } else if (ticks >= MAX_STEP_TICKS) {
                finished = true;
            }
        }

        if (finished) {
            finalizeStepTest(s, stepOut - baseOut, settledEarly);
            // Return cleanly to base output on the concluding tick and reset integral for bumpless handoff.
            activeOut = baseOut;
            s.putDouble(KEY_INTEGRAL, 0.0);
            s.putDouble(KEY_PREV_PROCESS, process);
            s.putBoolean(KEY_INIT, true);
        } else {
            ctx.requestNextTick();
        }

        double rawError = setpoint - process;
        double needle = finished ? 0.0 : clamp((activeOut - baseOut) / Math.max(0.5, (hi - lo) * 0.25), -1.0, 1.0);

        s.putDouble(KEY_LAST_OUT, activeOut);
        s.putDouble(KEY_LAST_ERROR, rawError);
        s.putDouble("lastSetpoint", setpoint);
        s.putLong(KEY_LAST_TICK, ctx.currentTick());
        s.putDouble(KEY_NEEDLE, needle);
        s.putBoolean(KEY_SATURATED, false);

        ctx.outNumber("Out", activeOut);
        ctx.outNumber("Error", rawError);
        ctx.outNumber("Integral", 0.0);
        ctx.outBool("LinkValid", true);
        ctx.outVector("Debug", new Vec3d(setpoint, process, activeOut));
    }

    private static void finalizeStepTest(GateState s, double stepDelta, boolean settledEarly) {
        s.putLong(KEY_TUNE_PHASE, PHASE_NONE);
        s.putLong(KEY_TUNE_TICKS, 0L);

        double totalDelta = Math.abs(s.getDouble(KEY_TUNE_PEAK_DELTA, 0.0));
        double maxRate = s.getDouble(KEY_TUNE_MAX_RATE, 0.0);
        long deadTicks = s.getLong(KEY_TUNE_DEAD_TICKS, 0L);

        if (Math.abs(stepDelta) < 1e-6 || totalDelta < RESPONSE_THRESHOLD || maxRate < 1e-4) {
            s.putLong(KEY_TUNE_STATUS, TuneStatus.NO_RESPONSE.code());
            return;
        }

        double deadTimeSec = Math.max(0.05, Math.max(1L, deadTicks) / 20.0);
        double plantGain = Math.max(1e-3, totalDelta / Math.abs(stepDelta));
        double tau = Math.max(0.15, totalDelta / maxRate);
        // Conservative lambda-tuning heuristic: smooth, low-overshoot starting point for both
        // self-regulating plants (Create RPM/dynamo) and integrating plants (Sable hover/altitude).
        double lambda = Math.max(Math.max(0.6 * tau, 1.5 * deadTimeSec), 0.25);

        double rawKp = tau / (plantGain * (lambda + deadTimeSec));
        double rawKi = rawKp / Math.max(tau, 0.5);
        if (!settledEarly) {
            // Integrating or very slow plant: halve Ki so it doesn't overshoot.
            rawKi *= 0.5;
        }
        double rawKd = rawKp * Math.min(0.35 * deadTimeSec, 0.35);

        s.putDouble(KEY_TUNE_KP, round3(clamp(rawKp, 0.05, 50.0)));
        s.putDouble(KEY_TUNE_KI, round3(clamp(rawKi, 0.0, 20.0)));
        s.putDouble(KEY_TUNE_KD, round3(clamp(rawKd, 0.0, 10.0)));
        s.putLong(KEY_TUNE_STATUS, TuneStatus.READY.code());
    }

    /**
     * Computes the normalized physical error needle position in {@code [-1.0, +1.0]}.
     * Centered ({@code 0.0}) when locked on target, pegged at {@code ±1.0} when output saturates.
     */
    public static double computeNeedle(double effectiveError, double kp, double lo, double hi, double rawOut) {
        if (Math.abs(effectiveError) <= 1e-9) {
            return 0.0;
        }
        if (rawOut >= hi - 1e-6 && effectiveError > 0.0) {
            return 1.0;
        }
        if (rawOut <= lo + 1e-6 && effectiveError < 0.0) {
            return -1.0;
        }
        double halfSpan = Math.max(1.0, (hi - lo) * 0.5);
        double scale = Math.abs(kp) > 1e-6 ? halfSpan / Math.abs(kp) : halfSpan;
        return clamp(effectiveError / Math.max(1e-6, scale), -1.0, 1.0);
    }

    private static double sanitize(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }

    private static double clamp(double v, double lo, double hi) {
        if (!Double.isFinite(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}

package com.exotria.createbrasswire.core.sequencer;

import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamSpan;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamTrack;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackKind;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Arrays;
import java.util.Objects;

/**
 * Pure-Java event-driven evaluation engine for the Brass Cam-Drum / Timeline Sequencer ({@code CamSequencer}).
 *
 * <p>Requests ticks strictly while actively advancing or clearing a 1-tick {@code Finished} / {@code PULSE}
 * edge ({@code 0} idle TPS when paused, finished in {@link PlaybackMode#ONE_SHOT} or Sustain Outro, or
 * driven by wired {@code Scrub}). Supports typed {@code NUMBER}/{@code STRING}/{@code VEC3}/{@code PULSE}
 * tracks, {@code SMOOTH} ease-in/out, live {@code In_1..4} pass-through spans, Intro / Sustain-Loop / Outro
 * regions, live {@code ProgramIn} hot-swapping, and chunk-unload phase freezing.
 */
public final class CamSequencerEngine {

    private CamSequencerEngine() {}

    /** Mutable per-slot runtime playback state persisted on server disk (never synced in full). */
    public static final class RuntimeState {
        private double phase = 0.0;
        private int activeStep = 0;
        private int prevEvaluatedStep = -1;
        private long lastTick = Long.MIN_VALUE;
        private boolean initialized = false;
        private boolean wasAdvancing = false;
        private boolean prevPlay = false;
        private boolean oneShotActive = false;
        private boolean sustainOutroActive = false;
        private boolean manualPlaying = false;
        private boolean running = false;
        private boolean finishedPulse = false;
        private boolean pulseCleanupPending = false;
        private final WireValue[] lastOutputs = new WireValue[CamSequencerData.MAX_TRACKS];

        // Transient cache for [Adv] ProgramIn single-string decoding (never serialized)
        private transient String cachedProgramString = null;
        private transient CamSequencerData cachedProgramData = null;

        public RuntimeState() {
            Arrays.fill(lastOutputs, WireValue.ZERO);
        }

        public double phase() {
            return phase;
        }

        public void setPhase(double phase) {
            this.phase = Double.isFinite(phase) && phase >= 0.0 ? phase : 0.0;
        }

        public int activeStep() {
            return activeStep;
        }

        public void setActiveStep(int activeStep) {
            this.activeStep = Math.max(0, Math.min(CamSequencerData.MAX_STEPS - 1, activeStep));
        }

        public int prevEvaluatedStep() {
            return prevEvaluatedStep;
        }

        public void setPrevEvaluatedStep(int prevEvaluatedStep) {
            this.prevEvaluatedStep = prevEvaluatedStep;
        }

        public long lastTick() {
            return lastTick;
        }

        public void setLastTick(long lastTick) {
            this.lastTick = lastTick;
        }

        public boolean initialized() {
            return initialized;
        }

        public void setInitialized(boolean initialized) {
            this.initialized = initialized;
        }

        public boolean wasAdvancing() {
            return wasAdvancing;
        }

        public void setWasAdvancing(boolean wasAdvancing) {
            this.wasAdvancing = wasAdvancing;
        }

        public boolean prevPlay() {
            return prevPlay;
        }

        public void setPrevPlay(boolean prevPlay) {
            this.prevPlay = prevPlay;
        }

        public boolean oneShotActive() {
            return oneShotActive;
        }

        public void setOneShotActive(boolean oneShotActive) {
            this.oneShotActive = oneShotActive;
        }

        public boolean sustainOutroActive() {
            return sustainOutroActive;
        }

        public void setSustainOutroActive(boolean sustainOutroActive) {
            this.sustainOutroActive = sustainOutroActive;
        }

        public boolean manualPlaying() {
            return manualPlaying;
        }

        public void setManualPlaying(boolean manualPlaying) {
            this.manualPlaying = manualPlaying;
        }

        public boolean running() {
            return running;
        }

        public void setRunning(boolean running) {
            this.running = running;
        }

        public boolean finishedPulse() {
            return finishedPulse;
        }

        public void setFinishedPulse(boolean finishedPulse) {
            this.finishedPulse = finishedPulse;
        }

        public double lastOutput(int trackIndex) {
            return lastOutputValue(trackIndex).asNumber();
        }

        public WireValue lastOutputValue(int trackIndex) {
            if (trackIndex < 0 || trackIndex >= lastOutputs.length) {
                return WireValue.ZERO;
            }
            WireValue v = lastOutputs[trackIndex];
            return v == null ? WireValue.ZERO : v;
        }

        public void setLastOutput(int trackIndex, double value) {
            setLastOutputValue(trackIndex, WireValue.ofNumber(value));
        }

        public void setLastOutputValue(int trackIndex, WireValue value) {
            if (trackIndex >= 0 && trackIndex < lastOutputs.length) {
                lastOutputs[trackIndex] = value == null ? WireValue.ZERO : value;
            }
        }

        CamSequencerData resolveEffectiveData(CamSequencerData baseData, WireEvaluationContext ctx) {
            if (ctx.isConnected("ProgramIn")) {
                String raw = ctx.getInput("ProgramIn").asString();
                if (raw != null && !raw.isBlank()) {
                    if (!Objects.equals(raw, cachedProgramString)) {
                        cachedProgramString = raw;
                        cachedProgramData = CamSequencerPunchcardCodec.decodeSingleString(raw);
                    }
                    if (cachedProgramData != null) {
                        return cachedProgramData;
                    }
                }
            }
            return baseData == null ? CamSequencerData.emptyDefault() : baseData;
        }

        /** Snaps playhead cleanly to step 0 and clears active transport flags. */
        public void resetTransport() {
            this.phase = 0.0;
            this.activeStep = 0;
            this.prevEvaluatedStep = -1;
            this.wasAdvancing = false;
            this.oneShotActive = false;
            this.sustainOutroActive = false;
            this.manualPlaying = false;
            this.running = false;
            this.finishedPulse = false;
            this.pulseCleanupPending = false;
        }

        /** Starts inline GUI preview playback (sets manualPlaying and arms One-Shot if needed). */
        public void startManualPlayback(CamSequencerData data) {
            this.manualPlaying = true;
            this.sustainOutroActive = false;
            if (data != null && (data.playbackMode() == PlaybackMode.ONE_SHOT || data.hasSustainRegion())) {
                if (this.phase >= data.stepCount() - 1e-9) {
                    this.phase = 0.0;
                    this.activeStep = 0;
                    this.prevEvaluatedStep = -1;
                }
                this.oneShotActive = true;
            }
        }

        public void stopManualPlayback() {
            this.manualPlaying = false;
            this.oneShotActive = false;
            this.sustainOutroActive = false;
            this.running = false;
            this.wasAdvancing = false;
        }
    }

    /** Immutable snapshot of evaluated sequencer outputs for one tick. */
    public record EvalOutput(
            WireValue[] trackValues,
            int activeStep,
            boolean running,
            boolean finished,
            boolean scrubPositional
    ) {
        public WireValue trackValue(int index) {
            if (index < 0 || index >= trackValues.length) {
                return WireValue.ZERO;
            }
            WireValue v = trackValues[index];
            return v == null ? WireValue.ZERO : v;
        }

        /** Backwards-compatible numeric accessor. */
        public double trackOutput(int index) {
            return trackValue(index).asNumber();
        }
    }

    /**
     * Evaluates one tick of the sequencer against {@link WireEvaluationContext}, updating {@code state}
     * in place and calling {@link WireEvaluationContext#requestNextTick()} only when required.
     */
    public static EvalOutput evaluate(
            CamSequencerData data,
            RuntimeState state,
            WireEvaluationContext ctx
    ) {
        CamSequencerData safeData = state.resolveEffectiveData(data, ctx);
        int stepCount = safeData.stepCount();
        long tick = ctx.currentTick();

        // Unloaded-input freeze: preserve exact phase/outputs and advance lastTick to avoid jump on reload.
        if (ctx.hasAnyUnloadedInput()) {
            state.setLastTick(tick);
            state.setRunning(false);
            state.setFinishedPulse(false);
            WireValue[] frozen = new WireValue[CamSequencerData.MAX_TRACKS];
            for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
                frozen[i] = state.lastOutputValue(i);
            }
            int clampedStep = Math.max(0, Math.min(stepCount - 1, state.activeStep()));
            return new EvalOutput(frozen, clampedStep, false, false, false);
        }

        // Positional Scrub Mode: takes priority whenever the Scrub pin is wired (0 idle TPS).
        if (ctx.isConnected("Scrub")) {
            double rawScrub = ctx.getInput("Scrub").asNumber();
            double evalPos = computeScrubPosition(rawScrub, stepCount, safeData.scrubMode());
            int step = Math.max(0, Math.min(stepCount - 1, (int) Math.floor(evalPos + 1e-9)));
            boolean stepEntered = !state.initialized() || step != state.prevEvaluatedStep();
            boolean wrapLoop = safeData.playbackMode() == PlaybackMode.LOOP && !safeData.hasSustainRegion();

            boolean[] anyPulseFired = new boolean[1];
            WireValue[] outs = evaluateTracks(safeData, step, evalPos, wrapLoop, stepEntered, ctx, anyPulseFired);
            state.setInitialized(true);
            state.setLastTick(tick);
            state.setPhase(evalPos);
            state.setActiveStep(step);
            state.setPrevEvaluatedStep(step);
            state.setWasAdvancing(false);
            state.setOneShotActive(false);
            state.setSustainOutroActive(false);
            state.setManualPlaying(false);
            state.setRunning(false);
            state.setFinishedPulse(false);
            state.pulseCleanupPending = anyPulseFired[0];
            state.setPrevPlay(ctx.getInput("Play").asBoolean());
            for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
                state.setLastOutputValue(i, outs[i]);
            }
            if (anyPulseFired[0]) {
                ctx.requestNextTick();
            }
            return new EvalOutput(outs, step, false, false, true);
        }

        int effectiveInterval = resolveIntervalTicks(safeData, ctx);
        PlaybackMode mode = safeData.playbackMode();
        boolean reset = ctx.getInput("Reset").asBoolean();
        boolean playPin = ctx.getInput("Play").asBoolean();
        boolean playRising = playPin && !state.prevPlay();
        boolean playHeld = playPin || state.manualPlaying();

        long dt = (state.initialized() && state.wasAdvancing() && tick > state.lastTick())
                ? (tick - state.lastTick())
                : 0L;
        double deltaSteps = dt / (double) effectiveInterval;

        double phase = state.phase();
        boolean oneShotActive = state.oneShotActive();
        boolean sustainOutro = state.sustainOutroActive();
        boolean running = false;
        boolean finished = false;
        int activeStep = 0;
        double evalPos = 0.0;

        if (reset) {
            phase = 0.0;
            oneShotActive = false;
            sustainOutro = false;
            state.setManualPlaying(false);
            state.setPrevEvaluatedStep(-1);
            activeStep = 0;
            evalPos = 0.0;
        } else if (safeData.hasSustainRegion()) {
            // Intro [0..sustainStart-1] -> Sustain-Loop [sustainStart..sustainEnd] while Play held -> Outro [sustainEnd+1..stepCount-1]
            int susStart = safeData.sustainStartStep();
            int susEnd = safeData.sustainEndStep();
            double susPeriod = (susEnd - susStart) + 1.0;

            if (playHeld) {
                sustainOutro = false;
                if (playRising && phase >= stepCount - 1e-9) {
                    phase = 0.0;
                }
                if (phase < stepCount - 1e-9) {
                    phase += deltaSteps;
                    if (phase >= susEnd + 1.0) {
                        phase = susStart + positiveMod(phase - susStart, susPeriod);
                    }
                    running = true;
                }
            } else {
                // Play dropped: if we were anywhere before the end (and previously running/armed), play out to stepCount
                if ((state.wasAdvancing() || sustainOutro) && phase < stepCount - 1e-9) {
                    sustainOutro = true;
                }
                if (sustainOutro) {
                    // Jump cleanly from inside sustain into outro once passing current step, or advance monotonically
                    if (phase >= susStart && phase < susEnd + 1.0 && deltaSteps > 0.0) {
                        phase += deltaSteps;
                    } else {
                        phase += deltaSteps;
                    }
                    if (phase >= stepCount) {
                        phase = stepCount;
                        sustainOutro = false;
                        state.setManualPlaying(false);
                        running = false;
                        finished = true;
                    } else {
                        running = true;
                    }
                }
            }

            if (phase >= stepCount - 1e-9) {
                activeStep = stepCount - 1;
                evalPos = stepCount - 1;
            } else {
                activeStep = Math.max(0, Math.min(stepCount - 1, (int) Math.floor(phase)));
                evalPos = phase;
            }
        } else {
            sustainOutro = false;
            switch (mode) {
                case ONE_SHOT -> {
                    if (playRising) {
                        oneShotActive = true;
                        if (phase >= stepCount - 1e-9) {
                            phase = 0.0;
                        }
                    } else if (state.manualPlaying() && !oneShotActive && phase < stepCount - 1e-9) {
                        oneShotActive = true;
                    }
                    if (oneShotActive) {
                        phase += deltaSteps;
                        if (phase >= stepCount) {
                            phase = stepCount;
                            oneShotActive = false;
                            state.setManualPlaying(false);
                            running = false;
                            finished = true;
                        } else {
                            running = true;
                        }
                    }
                    if (phase >= stepCount - 1e-9) {
                        activeStep = stepCount - 1;
                        evalPos = stepCount - 1;
                    } else {
                        activeStep = Math.max(0, Math.min(stepCount - 1, (int) Math.floor(phase)));
                        evalPos = phase;
                    }
                }
                case PING_PONG -> {
                    int period = Math.max(2, 2 * stepCount - 2);
                    phase = positiveMod(phase, period);
                    if (playHeld) {
                        phase += deltaSteps;
                        if (phase >= period) {
                            phase = positiveMod(phase, period);
                            finished = true;
                        }
                        running = true;
                    }
                    int phaseStep = Math.max(0, Math.min(period - 1, (int) Math.floor(phase)));
                    double frac = phase - phaseStep;
                    if (phaseStep < stepCount - 1) {
                        activeStep = phaseStep;
                        evalPos = phaseStep + frac;
                    } else {
                        int mirrored = (2 * stepCount - 2) - phaseStep;
                        activeStep = Math.max(0, Math.min(stepCount - 1, mirrored));
                        evalPos = Math.max(0.0, activeStep - frac);
                    }
                }
                case REVERSE -> {
                    phase = positiveMod(phase, stepCount);
                    if (playHeld) {
                        phase += deltaSteps;
                        if (phase >= stepCount) {
                            phase = positiveMod(phase, stepCount);
                            finished = true;
                        }
                        running = true;
                    }
                    int phaseStep = Math.max(0, Math.min(stepCount - 1, (int) Math.floor(phase)));
                    double frac = phase - phaseStep;
                    activeStep = Math.floorMod(stepCount - phaseStep, stepCount);
                    evalPos = positiveMod(activeStep - frac, stepCount);
                }
                case LOOP -> {
                    phase = positiveMod(phase, stepCount);
                    if (playHeld) {
                        phase += deltaSteps;
                        if (phase >= stepCount) {
                            phase = positiveMod(phase, stepCount);
                            finished = true;
                        }
                        running = true;
                    }
                    activeStep = Math.max(0, Math.min(stepCount - 1, (int) Math.floor(phase)));
                    evalPos = phase;
                }
            }
        }

        boolean stepEntered = !reset && running && (activeStep != state.prevEvaluatedStep() || !state.initialized());
        boolean wrapLoop = !safeData.hasSustainRegion() && (mode == PlaybackMode.LOOP || mode == PlaybackMode.REVERSE);
        boolean[] anyPulseFired = new boolean[1];
        WireValue[] outs = evaluateTracks(safeData, activeStep, evalPos, wrapLoop, stepEntered, ctx, anyPulseFired);

        state.setInitialized(true);
        state.setLastTick(tick);
        state.setPhase(phase);
        state.setActiveStep(activeStep);
        state.setPrevEvaluatedStep(reset ? -1 : activeStep);
        state.setPrevPlay(playPin);
        state.setOneShotActive(oneShotActive);
        state.setSustainOutroActive(sustainOutro);
        state.setWasAdvancing(running);
        state.setRunning(running);
        state.setFinishedPulse(finished);
        state.pulseCleanupPending = anyPulseFired[0];
        for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
            state.setLastOutputValue(i, outs[i]);
        }

        if (running || finished || anyPulseFired[0]) {
            ctx.requestNextTick();
        }
        return new EvalOutput(outs, activeStep, running, finished, false);
    }

    public static double computeScrubPosition(double rawScrub, int stepCount, ScrubMode mode) {
        int maxStep = Math.max(1, stepCount - 1);
        double safe = Double.isFinite(rawScrub) ? rawScrub : 0.0;
        if (mode == ScrubMode.STEP_INDEX) {
            return Math.max(0.0, Math.min(maxStep, safe));
        }
        double norm = Math.max(0.0, Math.min(1.0, safe));
        return norm * maxStep;
    }

    private static int resolveIntervalTicks(CamSequencerData data, WireEvaluationContext ctx) {
        if (ctx.isConnected("IntervalTicks")) {
            double wired = ctx.getInput("IntervalTicks").asNumber();
            if (Double.isFinite(wired) && wired > 0.0) {
                return Math.max(
                        CamSequencerData.MIN_INTERVAL_TICKS,
                        Math.min(CamSequencerData.MAX_INTERVAL_TICKS, (int) Math.round(wired))
                );
            }
        }
        return data.intervalTicks();
    }

    private static WireValue[] evaluateTracks(
            CamSequencerData data,
            int activeStep,
            double evalPos,
            boolean wrapLoop,
            boolean stepEntered,
            WireEvaluationContext ctx,
            boolean[] anyPulseFired
    ) {
        WireValue[] outs = new WireValue[CamSequencerData.MAX_TRACKS];
        int stepCount = data.stepCount();
        for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
            if (i >= data.trackCount()) {
                outs[i] = WireValue.ZERO;
                continue;
            }
            CamTrack track = data.track(i);
            CamSpan activeSpan = track.spanAt(activeStep);

            // Live [Adv] In_1..4 pass-through spans take precedence whenever active
            if (activeSpan != null && activeSpan.isPassThrough()) {
                outs[i] = ctx.getInput("In_" + (activeSpan.passInput() + 1));
                continue;
            }

            switch (track.kind()) {
                case STRING -> outs[i] = activeSpan == null
                        ? WireValue.EMPTY_STRING
                        : WireValue.ofString(activeSpan.textValue());
                case VEC3 -> {
                    Vec3d v = track.interpolation() == TrackInterpolation.STEP
                            ? track.evaluateVec3(activeStep, stepCount, wrapLoop)
                            : track.evaluateVec3(evalPos, stepCount, wrapLoop);
                    outs[i] = WireValue.ofVector(v);
                }
                case PULSE -> {
                    if (stepEntered && activeSpan != null && activeSpan.startStep() == activeStep) {
                        outs[i] = WireValue.ofNumber(activeSpan.value());
                        anyPulseFired[0] = true;
                    } else {
                        outs[i] = WireValue.ZERO;
                    }
                }
                case NUMBER -> {
                    double val = track.interpolation() == TrackInterpolation.STEP
                            ? track.evaluate(activeStep, stepCount, wrapLoop)
                            : track.evaluate(evalPos, stepCount, wrapLoop);
                    outs[i] = WireValue.ofNumber(val);
                }
            }
        }
        return outs;
    }

    private static double positiveMod(double value, double modulus) {
        if (!Double.isFinite(value) || modulus <= 0.0) {
            return 0.0;
        }
        double m = value % modulus;
        return m < 0.0 ? m + modulus : m;
    }
}

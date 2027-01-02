package com.exotria.createbrasswire.core.sequencer;

import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamTrack;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Pure-Java event-driven evaluation engine for the Brass Cam-Drum / Timeline Sequencer ({@code CamSequencer}).
 *
 * <p>Requests ticks strictly while actively advancing or clearing a 1-tick {@code Finished} pulse
 * ({@code 0} idle TPS when paused, finished in {@link PlaybackMode#ONE_SHOT}, or driven by wired
 * {@code Scrub}). Freezes elapsed progress across unloaded chunk boundaries so reload causes zero jump.
 */
public final class CamSequencerEngine {

    private CamSequencerEngine() {}

    /** Mutable per-slot runtime playback state persisted on server disk (never synced in full). */
    public static final class RuntimeState {
        private double phase = 0.0;
        private int activeStep = 0;
        private long lastTick = Long.MIN_VALUE;
        private boolean initialized = false;
        private boolean wasAdvancing = false;
        private boolean prevPlay = false;
        private boolean oneShotActive = false;
        private boolean manualPlaying = false;
        private boolean running = false;
        private boolean finishedPulse = false;
        private final double[] lastOutputs = new double[CamSequencerData.MAX_TRACKS];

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
            if (trackIndex < 0 || trackIndex >= lastOutputs.length) {
                return 0.0;
            }
            return lastOutputs[trackIndex];
        }

        public void setLastOutput(int trackIndex, double value) {
            if (trackIndex >= 0 && trackIndex < lastOutputs.length) {
                lastOutputs[trackIndex] = WireValue.sanitize(value);
            }
        }

        /** Snaps playhead cleanly to step 0 and clears active transport flags. */
        public void resetTransport() {
            this.phase = 0.0;
            this.activeStep = 0;
            this.wasAdvancing = false;
            this.oneShotActive = false;
            this.manualPlaying = false;
            this.running = false;
            this.finishedPulse = false;
        }

        /** Starts inline GUI preview playback (sets manualPlaying and arms One-Shot if needed). */
        public void startManualPlayback(CamSequencerData data) {
            this.manualPlaying = true;
            if (data != null && data.playbackMode() == PlaybackMode.ONE_SHOT) {
                this.phase = 0.0;
                this.activeStep = 0;
                this.oneShotActive = true;
            }
        }

        public void stopManualPlayback() {
            this.manualPlaying = false;
            this.oneShotActive = false;
            this.running = false;
            this.wasAdvancing = false;
        }
    }

    /** Immutable snapshot of evaluated sequencer outputs for one tick. */
    public record EvalOutput(
            double[] trackOutputs,
            int activeStep,
            boolean running,
            boolean finished,
            boolean scrubPositional
    ) {
        public double trackOutput(int index) {
            if (index < 0 || index >= trackOutputs.length) {
                return 0.0;
            }
            return trackOutputs[index];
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
        CamSequencerData safeData = data == null ? CamSequencerData.emptyDefault() : data;
        int stepCount = safeData.stepCount();
        long tick = ctx.currentTick();

        // Unloaded-input freeze: preserve exact phase/outputs and advance lastTick to avoid jump on reload.
        if (ctx.hasAnyUnloadedInput()) {
            state.setLastTick(tick);
            state.setRunning(false);
            state.setFinishedPulse(false);
            double[] frozen = new double[CamSequencerData.MAX_TRACKS];
            for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
                frozen[i] = state.lastOutput(i);
            }
            int clampedStep = Math.max(0, Math.min(stepCount - 1, state.activeStep()));
            return new EvalOutput(frozen, clampedStep, false, false, false);
        }

        // Positional Scrub Mode: takes priority whenever the Scrub pin is wired (0 idle TPS).
        if (ctx.isConnected("Scrub")) {
            double rawScrub = ctx.getInput("Scrub").asNumber();
            double evalPos = computeScrubPosition(rawScrub, stepCount, safeData.scrubMode());
            int step = Math.max(0, Math.min(stepCount - 1, (int) Math.floor(evalPos + 1e-9)));
            boolean wrapLoop = safeData.playbackMode() == PlaybackMode.LOOP;

            double[] outs = evaluateTracks(safeData, step, evalPos, wrapLoop);
            state.setInitialized(true);
            state.setLastTick(tick);
            state.setPhase(evalPos);
            state.setActiveStep(step);
            state.setWasAdvancing(false);
            state.setOneShotActive(false);
            state.setManualPlaying(false);
            state.setRunning(false);
            state.setFinishedPulse(false);
            state.setPrevPlay(ctx.getInput("Play").asBoolean());
            for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
                state.setLastOutput(i, outs[i]);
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
        boolean running = false;
        boolean finished = false;
        int activeStep = 0;
        double evalPos = 0.0;

        if (reset) {
            phase = 0.0;
            oneShotActive = false;
            state.setManualPlaying(false);
            activeStep = 0;
            evalPos = 0.0;
        } else {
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
                        // phaseStep == stepCount - 1 is the peak step holding full interval while ramping back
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

        boolean wrapLoop = (mode == PlaybackMode.LOOP || mode == PlaybackMode.REVERSE);
        double[] outs = evaluateTracks(safeData, activeStep, evalPos, wrapLoop);

        state.setInitialized(true);
        state.setLastTick(tick);
        state.setPhase(phase);
        state.setActiveStep(activeStep);
        state.setPrevPlay(playPin);
        state.setOneShotActive(oneShotActive);
        state.setWasAdvancing(running);
        state.setRunning(running);
        state.setFinishedPulse(finished);
        for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
            state.setLastOutput(i, outs[i]);
        }

        if (running || finished) {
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

    private static double[] evaluateTracks(CamSequencerData data, int activeStep, double evalPos, boolean wrapLoop) {
        double[] outs = new double[CamSequencerData.MAX_TRACKS];
        int stepCount = data.stepCount();
        for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
            if (i >= data.trackCount()) {
                outs[i] = 0.0;
                continue;
            }
            CamTrack track = data.track(i);
            if (track.interpolation() == TrackInterpolation.STEP) {
                outs[i] = track.evaluate(activeStep, stepCount, wrapLoop);
            } else {
                outs[i] = track.evaluate(evalPos, stepCount, wrapLoop);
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

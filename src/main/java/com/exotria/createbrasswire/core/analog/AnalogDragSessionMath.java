package com.exotria.createbrasswire.core.analog;

import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Pure-Java stateful integrator for direct-drag analog input sessions.
 *
 * <p>Converts camera-locked mouse deltas into quantized control values with Shift fine control,
 * optional soft center detent capture/breakout, non-spamming tactile audio tick signals, and
 * rate-limited network update gating.
 */
public final class AnalogDragSessionMath {

    public static final double DEFAULT_PIXELS_PER_FULL_SPAN = 220.0;
    public static final double FINE_SENSITIVITY_MULTIPLIER = 0.20;
    public static final int DEFAULT_AUDIO_BUCKETS = 20;
    public static final double DETENT_CAPTURE_NORM = 0.025;
    public static final double DETENT_BREAKOUT_NORM = 0.055;
    public static final double FINE_DETENT_BREAKOUT_SCALE = 0.40;
    public static final long MIN_NETWORK_INTERVAL_MS = 50L;
    public static final double VALUE_EPSILON = 1e-6;

    private static final double MIN_PIXELS_PER_FULL_SPAN = 10.0;
    private static final double DELTA_EPSILON = 1e-12;
    private static final double ANGULAR_Y_WEIGHT = 0.35;
    private static final int MAX_STEP_AUDIO_BUCKETS = 64;

    public enum AudioTickKind {
        NONE,
        STEP_TICK,
        DETENT_SNAP,
        LIMIT_THUD
    }

    public record DragStepResult(
            double value,
            double normalized,
            boolean valueChanged,
            boolean inCenterDetent,
            AudioTickKind audioTick,
            float audioPitch
    ) {}

    private final AnalogControlSpec spec;
    private final double initialValue;
    private final double pixelsPerFullSpan;
    private final double[] detentNorms;

    private double rawNorm;
    private double currentValue;
    private int activeDetentIndex; // -1 when free
    private double detentAccumulator;
    private int lastAudioBucket;
    private int atLimitEdge; // -1 at min, 0 interior, +1 at max
    private double lastSentValue;
    private long lastSentTimeMs = Long.MIN_VALUE;

    public AnalogDragSessionMath(AnalogControlSpec spec, double initialValue) {
        this(spec, initialValue, DEFAULT_PIXELS_PER_FULL_SPAN, 0);
    }

    public AnalogDragSessionMath(AnalogControlSpec spec, double initialValue, int throttleDetents) {
        this(spec, initialValue, DEFAULT_PIXELS_PER_FULL_SPAN, throttleDetents);
    }

    public AnalogDragSessionMath(AnalogControlSpec spec, double initialValue, double pixelsPerFullSpan) {
        this(spec, initialValue, pixelsPerFullSpan, 0);
    }

    public AnalogDragSessionMath(
            AnalogControlSpec spec,
            double initialValue,
            double pixelsPerFullSpan,
            int throttleDetents
    ) {
        this.spec = spec == null ? AnalogControlSpec.defaultSlider() : spec;
        this.pixelsPerFullSpan = Math.max(MIN_PIXELS_PER_FULL_SPAN, WireValue.sanitize(pixelsPerFullSpan));
        this.detentNorms = this.spec.isDegenerate()
                ? new double[0]
                : ControlHardwareModifiers.computeDetentPositions(this.spec.centerDetent(), throttleDetents);
        this.initialValue = this.spec.quantize(initialValue);
        this.currentValue = this.initialValue;
        this.rawNorm = this.spec.toNormalized(this.currentValue);
        this.activeDetentIndex = findCapturedDetent(this.rawNorm, DETENT_CAPTURE_NORM * 0.5);
        this.detentAccumulator = 0.0;
        this.lastAudioBucket = computeAudioBucket(this.rawNorm);
        this.atLimitEdge = computeLimitEdge(this.currentValue);
        this.lastSentValue = this.currentValue;
    }

    public DragStepResult applyMouseDelta(double dx, double dy, boolean fineMode) {
        double safeDx = Double.isFinite(dx) ? dx : 0.0;
        double safeDy = Double.isFinite(dy) ? dy : 0.0;
        double axisDelta = switch (spec.dragAxis()) {
            case VERTICAL -> -safeDy;
            case HORIZONTAL -> safeDx;
            case ANGULAR -> safeDx - safeDy * ANGULAR_Y_WEIGHT;
        };
        double sensitivity = fineMode ? FINE_SENSITIVITY_MULTIPLIER : 1.0;
        double normDelta = (axisDelta / pixelsPerFullSpan) * sensitivity;
        if (spec.isDegenerate() || Math.abs(normDelta) <= DELTA_EPSILON) {
            return new DragStepResult(
                    currentValue,
                    spec.toNormalized(currentValue),
                    false,
                    activeDetentIndex >= 0,
                    AudioTickKind.NONE,
                    1.0f
            );
        }

        boolean wasInDetent = activeDetentIndex >= 0;
        double prevValue = currentValue;
        double prevRaw = rawNorm;

        if (detentNorms.length > 0) {
            if (activeDetentIndex >= 0) {
                detentAccumulator += normDelta;
                double breakout = DETENT_BREAKOUT_NORM * (fineMode ? FINE_DETENT_BREAKOUT_SCALE : 1.0);
                if (Math.abs(detentAccumulator) >= breakout) {
                    double anchor = detentNorms[activeDetentIndex];
                    double overflow = detentAccumulator - Math.copySign(breakout, detentAccumulator);
                    rawNorm = clamp01(anchor + overflow);
                    activeDetentIndex = -1;
                    detentAccumulator = 0.0;
                }
            } else {
                double candidate = clamp01(prevRaw + normDelta);
                double capture = fineMode ? DETENT_CAPTURE_NORM * 0.5 : DETENT_CAPTURE_NORM;
                int hitIdx = findCrossedOrEnteredDetent(prevRaw, candidate, normDelta >= 0.0, capture);
                if (hitIdx >= 0) {
                    rawNorm = detentNorms[hitIdx];
                    activeDetentIndex = hitIdx;
                    detentAccumulator = 0.0;
                } else {
                    rawNorm = candidate;
                }
            }
        } else {
            rawNorm = clamp01(prevRaw + normDelta);
            activeDetentIndex = -1;
            detentAccumulator = 0.0;
        }

        boolean inDetent = activeDetentIndex >= 0;
        double nextValue = inDetent
                ? spec.quantize(spec.fromNormalized(detentNorms[activeDetentIndex]))
                : spec.quantize(spec.fromNormalized(rawNorm));
        double displayNorm = spec.toNormalized(nextValue);
        boolean valueChanged = Math.abs(nextValue - prevValue) > VALUE_EPSILON;

        int newBucket = computeAudioBucket(displayNorm);
        int newEdge = computeLimitEdge(nextValue);

        AudioTickKind audioTick = AudioTickKind.NONE;
        float audioPitch = 1.0f;
        if (inDetent && !wasInDetent) {
            audioTick = AudioTickKind.DETENT_SNAP;
            audioPitch = 1.15f;
        } else if (newEdge != 0 && newEdge != atLimitEdge && valueChanged) {
            audioTick = AudioTickKind.LIMIT_THUD;
            audioPitch = newEdge < 0 ? 0.65f : 0.78f;
        } else if (newBucket != lastAudioBucket) {
            audioTick = AudioTickKind.STEP_TICK;
            audioPitch = (float) (0.75 + 0.60 * displayNorm);
        }

        currentValue = nextValue;
        lastAudioBucket = newBucket;
        atLimitEdge = newEdge;

        return new DragStepResult(currentValue, displayNorm, valueChanged, inDetent, audioTick, audioPitch);
    }

    public boolean shouldSendNetworkUpdate(long nowMs, boolean forceFinal) {
        if (forceFinal) {
            return true;
        }
        if (Math.abs(currentValue - lastSentValue) <= VALUE_EPSILON) {
            return false;
        }
        return lastSentTimeMs == Long.MIN_VALUE || (nowMs - lastSentTimeMs) >= MIN_NETWORK_INTERVAL_MS;
    }

    public void markNetworkSent(long nowMs) {
        this.lastSentValue = this.currentValue;
        this.lastSentTimeMs = nowMs;
    }

    public DragStepResult resetToDefault() {
        double prevValue = currentValue;
        double nextValue = spec.defaultValue();
        double displayNorm = spec.toNormalized(nextValue);
        boolean valueChanged = Math.abs(nextValue - prevValue) > VALUE_EPSILON;

        currentValue = nextValue;
        rawNorm = displayNorm;
        activeDetentIndex = findCapturedDetent(displayNorm, DETENT_CAPTURE_NORM * 0.5);
        detentAccumulator = 0.0;
        lastAudioBucket = computeAudioBucket(displayNorm);
        atLimitEdge = computeLimitEdge(nextValue);

        return new DragStepResult(
                currentValue,
                displayNorm,
                valueChanged,
                activeDetentIndex >= 0,
                valueChanged ? AudioTickKind.STEP_TICK : AudioTickKind.NONE,
                valueChanged ? (float) (0.75 + 0.60 * displayNorm) : 1.0f
        );
    }

    public AnalogControlSpec spec() {
        return spec;
    }

    public double initialValue() {
        return initialValue;
    }

    public double currentValue() {
        return currentValue;
    }

    public double normalized() {
        return spec.toNormalized(currentValue);
    }

    public double[] detentNorms() {
        return detentNorms.clone();
    }

    public boolean isInAnyDetent() {
        return activeDetentIndex >= 0;
    }

    public boolean isInCenterDetent() {
        return activeDetentIndex >= 0 && Math.abs(detentNorms[activeDetentIndex] - 0.5) <= VALUE_EPSILON;
    }

    private int findCapturedDetent(double norm, double tolerance) {
        for (int i = 0; i < detentNorms.length; i++) {
            if (Math.abs(norm - detentNorms[i]) <= tolerance) {
                return i;
            }
        }
        return -1;
    }

    private int findCrossedOrEnteredDetent(double prevRaw, double candidate, boolean movingUp, double capture) {
        if (movingUp) {
            for (int i = 0; i < detentNorms.length; i++) {
                double d = detentNorms[i];
                if ((prevRaw < d && candidate >= d)
                        || (Math.abs(prevRaw - d) > capture && Math.abs(candidate - d) <= capture)) {
                    return i;
                }
            }
        } else {
            for (int i = detentNorms.length - 1; i >= 0; i--) {
                double d = detentNorms[i];
                if ((prevRaw > d && candidate <= d)
                        || (Math.abs(prevRaw - d) > capture && Math.abs(candidate - d) <= capture)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private int computeAudioBucket(double displayNorm) {
        int stepCount = spec.stepCount();
        if (stepCount > 0 && stepCount <= MAX_STEP_AUDIO_BUCKETS) {
            return (int) Math.round(displayNorm * stepCount);
        }
        int bucket = (int) Math.floor(displayNorm * DEFAULT_AUDIO_BUCKETS);
        return Math.max(0, Math.min(DEFAULT_AUDIO_BUCKETS, bucket));
    }

    private int computeLimitEdge(double value) {
        if (spec.isDegenerate()) {
            return 0;
        }
        if (Math.abs(value - spec.min()) <= VALUE_EPSILON) {
            return -1;
        }
        if (Math.abs(value - spec.max()) <= VALUE_EPSILON) {
            return 1;
        }
        return 0;
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}

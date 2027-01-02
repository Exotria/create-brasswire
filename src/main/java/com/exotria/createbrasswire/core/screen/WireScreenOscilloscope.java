package com.exotria.createbrasswire.core.screen;

import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.Objects;

/**
 * Pure-Java client-side rolling buffer and sample extraction logic for the
 * {@code WireScreen} Universal Multi-Channel Oscilloscope / Strip-Chart mode.
 *
 * <p>Keeps all waveform history client-side (zero sample-array streaming over the wire graph),
 * supports 1–3 scalar channels or single-wire {@code Vec3} unpack (such as {@code pid_controller.Debug}),
 * configurable timebase &amp; auto/manual Y-range, and optional target amplitude band /
 * {@code SignalClarity} overlays for {@code Resonant Calibrator} and decoder tuning.
 */
public final class WireScreenOscilloscope {

    public static final int CAPACITY = 64;
    public static final int MAX_CHANNELS = 3;
    public static final int MAX_CATCHUP_STEPS = 8;
    public static final int DEFAULT_TIMEBASE_TICKS = 2;
    public static final int[] TIMEBASE_PRESETS = {1, 2, 4, 10, 20};

    public static final int CH1_RGB = 0x4ADE80; // Phosphor Emerald
    public static final int CH2_RGB = 0x38BDF8; // Avionics Cyan
    public static final int CH3_RGB = 0xFBBF24; // Brass Amber

    public static int channelColorRgb(int ch0Based) {
        return switch (ch0Based) {
            case 1 -> CH2_RGB;
            case 2 -> CH3_RGB;
            default -> CH1_RGB;
        };
    }

    /**
     * Compact immutable telemetry snapshot synced from server to client for oscilloscope sampling.
     */
    public record ScopeSample(
            int channelCount,
            double ch1,
            double ch2,
            double ch3,
            String label1,
            String label2,
            String label3,
            boolean hasTargetBand,
            double targetMin,
            double targetMax,
            boolean hasClarity,
            double signalClarity
    ) {
        public static final ScopeSample EMPTY =
                new ScopeSample(1, 0.0, 0.0, 0.0, "CH1", "CH2", "CH3", false, 0.0, 0.0, false, 0.0);

        public ScopeSample {
            channelCount = Math.max(1, Math.min(MAX_CHANNELS, channelCount));
            ch1 = Double.isFinite(ch1) ? ch1 : 0.0;
            ch2 = Double.isFinite(ch2) ? ch2 : 0.0;
            ch3 = Double.isFinite(ch3) ? ch3 : 0.0;
            label1 = WireScreenLayout.sanitize(label1, WireScreenLayout.MAX_CHAN_LABEL_LEN);
            label2 = WireScreenLayout.sanitize(label2, WireScreenLayout.MAX_CHAN_LABEL_LEN);
            label3 = WireScreenLayout.sanitize(label3, WireScreenLayout.MAX_CHAN_LABEL_LEN);
            if (label1.isEmpty()) label1 = "CH1";
            if (label2.isEmpty()) label2 = "CH2";
            if (label3.isEmpty()) label3 = "CH3";
            targetMin = Double.isFinite(targetMin) ? targetMin : 0.0;
            targetMax = Double.isFinite(targetMax) ? targetMax : 0.0;
            if (hasTargetBand && targetMin > targetMax) {
                double tmp = targetMin;
                targetMin = targetMax;
                targetMax = tmp;
            }
            signalClarity = Double.isFinite(signalClarity)
                    ? Math.max(0.0, Math.min(1.0, signalClarity))
                    : 0.0;
        }

        public double valueOf(int ch0Based) {
            return switch (ch0Based) {
                case 1 -> ch2;
                case 2 -> ch3;
                default -> ch1;
            };
        }

        public String labelOf(int ch0Based) {
            return switch (ch0Based) {
                case 1 -> label2;
                case 2 -> label3;
                default -> label1;
            };
        }

        public boolean visuallyEquals(ScopeSample other) {
            if (other == null) {
                return false;
            }
            return channelCount == other.channelCount
                    && hasTargetBand == other.hasTargetBand
                    && hasClarity == other.hasClarity
                    && Math.abs(ch1 - other.ch1) < 1e-4
                    && Math.abs(ch2 - other.ch2) < 1e-4
                    && Math.abs(ch3 - other.ch3) < 1e-4
                    && Math.abs(targetMin - other.targetMin) < 1e-4
                    && Math.abs(targetMax - other.targetMax) < 1e-4
                    && Math.abs(signalClarity - other.signalClarity) < 1e-4
                    && Objects.equals(label1, other.label1)
                    && Objects.equals(label2, other.label2)
                    && Objects.equals(label3, other.label3);
        }
    }

    public static final int PRE_TRIGGER_SAMPLES = 16;

    /** Single-shot trigger edge mode for capturing fast transients on the Oscilloscope. */
    public enum TriggerMode {
        FREE_RUN(0, "Free"),
        RISING(1, "Rise"),
        FALLING(2, "Fall");

        private final int id;
        private final String label;

        TriggerMode(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public int id() {
            return id;
        }

        public String label() {
            return label;
        }

        public TriggerMode next() {
            TriggerMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static TriggerMode byId(int id) {
            for (TriggerMode m : values()) {
                if (m.id == id) {
                    return m;
                }
            }
            return FREE_RUN;
        }
    }

    public enum TriggerState {
        LIVE,
        ARMED,
        CAPTURING,
        FROZEN
    }

    public record YRange(double min, double max) {}

    // Zero-allocation client-side ring buffer
    private final double[][] ring = new double[MAX_CHANNELS][CAPACITY];
    private int writeIndex = 0;
    private int sampleCount = 0;
    private int activeChannels = 1;
    private long lastSampleTick = Long.MIN_VALUE;
    private int lastTimebaseTicks = DEFAULT_TIMEBASE_TICKS;

    // Single-shot trigger / freeze state
    private TriggerMode lastTriggerMode = TriggerMode.FREE_RUN;
    private double lastTriggerThreshold = 0.5;
    private TriggerState triggerState = TriggerState.LIVE;
    private double lastTriggerChannelSample = Double.NaN;
    private int postTriggerRemaining = 0;
    private int triggerSampleIndex = -1;
    private int lastArmNonce = Integer.MIN_VALUE;

    public void clear() {
        writeIndex = 0;
        sampleCount = 0;
        activeChannels = 1;
        lastSampleTick = Long.MIN_VALUE;
        lastTriggerChannelSample = Double.NaN;
        postTriggerRemaining = 0;
        triggerSampleIndex = -1;
        triggerState = (lastTriggerMode == TriggerMode.FREE_RUN) ? TriggerState.LIVE : TriggerState.ARMED;
        for (int ch = 0; ch < MAX_CHANNELS; ch++) {
            for (int i = 0; i < CAPACITY; i++) {
                ring[ch][i] = 0.0;
            }
        }
    }

    public int size() {
        return sampleCount;
    }

    public int activeChannels() {
        return activeChannels;
    }

    public TriggerMode triggerMode() {
        return lastTriggerMode;
    }

    public double triggerThreshold() {
        return lastTriggerThreshold;
    }

    public TriggerState triggerState() {
        return triggerState;
    }

    public boolean isFrozen() {
        return triggerState == TriggerState.FROZEN;
    }

    /** Returns chronological index of the captured trigger edge ({@code -1} if none). */
    public int triggerSampleIndex() {
        return triggerSampleIndex;
    }

    /** Re-arms single-shot trigger (or toggles manual freeze/live in FREE_RUN mode). */
    public void rearmOrToggleFreeze(TriggerMode mode) {
        TriggerMode safe = mode == null ? TriggerMode.FREE_RUN : mode;
        lastTriggerMode = safe;
        postTriggerRemaining = 0;
        triggerSampleIndex = -1;
        if (safe == TriggerMode.FREE_RUN) {
            triggerState = (triggerState == TriggerState.FROZEN) ? TriggerState.LIVE : TriggerState.FROZEN;
        } else {
            triggerState = TriggerState.ARMED;
            lastTriggerChannelSample = Double.NaN;
        }
    }

    /** Applies an arm-nonce change synced from config without re-triggering on identical nonces. */
    public void syncArmNonce(int nonce, TriggerMode mode) {
        if (lastArmNonce == Integer.MIN_VALUE) {
            lastArmNonce = nonce;
            return;
        }
        if (nonce != lastArmNonce) {
            lastArmNonce = nonce;
            rearmOrToggleFreeze(mode);
        }
    }

    /** Returns the chronological sample at {@code chronologicalIndex} ({@code 0} = oldest). */
    public double getSample(int ch0Based, int chronologicalIndex) {
        if (ch0Based < 0 || ch0Based >= MAX_CHANNELS || chronologicalIndex < 0 || chronologicalIndex >= sampleCount) {
            return 0.0;
        }
        int start = Math.floorMod(writeIndex - sampleCount, CAPACITY);
        return ring[ch0Based][(start + chronologicalIndex) % CAPACITY];
    }

    public void pushRaw(int channels, double c1, double c2, double c3) {
        ring[0][writeIndex] = Double.isFinite(c1) ? c1 : 0.0;
        ring[1][writeIndex] = Double.isFinite(c2) ? c2 : 0.0;
        ring[2][writeIndex] = Double.isFinite(c3) ? c3 : 0.0;
        writeIndex = (writeIndex + 1) % CAPACITY;
        if (sampleCount < CAPACITY) {
            sampleCount++;
        }
        activeChannels = Math.max(1, Math.min(MAX_CHANNELS, channels));
    }

    /**
     * Advances the rolling strip-chart strictly according to {@code gameTime} and {@code timebaseTicks},
     * capping catch-up pushes after frame drops or tab switches to {@link #MAX_CATCHUP_STEPS}.
     */
    public void sampleAtGameTick(long gameTime, int timebaseTicks, ScopeSample sample) {
        sampleAtGameTick(gameTime, timebaseTicks, sample, TriggerMode.FREE_RUN, 0.0);
    }

    /**
     * Advances the oscilloscope with optional single-shot rising/falling edge trigger capture.
     */
    public void sampleAtGameTick(
            long gameTime,
            int timebaseTicks,
            ScopeSample sample,
            TriggerMode triggerMode,
            double triggerThreshold
    ) {
        TriggerMode mode = triggerMode == null ? TriggerMode.FREE_RUN : triggerMode;
        double thresh = Double.isFinite(triggerThreshold) ? triggerThreshold : 0.0;
        lastTriggerThreshold = thresh;

        if (mode != lastTriggerMode) {
            lastTriggerMode = mode;
            postTriggerRemaining = 0;
            triggerSampleIndex = -1;
            lastTriggerChannelSample = Double.NaN;
            triggerState = (mode == TriggerMode.FREE_RUN) ? TriggerState.LIVE : TriggerState.ARMED;
        }

        if (triggerState == TriggerState.FROZEN) {
            lastSampleTick = gameTime;
            return;
        }

        ScopeSample s = sample == null ? ScopeSample.EMPTY : sample;
        int step = Math.max(1, Math.min(40, timebaseTicks));
        if (step != lastTimebaseTicks) {
            lastTimebaseTicks = step;
        }
        if (lastSampleTick == Long.MIN_VALUE || gameTime < lastSampleTick) {
            pushWithTrigger(s, mode, thresh);
            lastSampleTick = gameTime;
            return;
        }
        long elapsed = gameTime - lastSampleTick;
        if (elapsed >= step) {
            int steps = (int) Math.min(MAX_CATCHUP_STEPS, elapsed / step);
            for (int i = 0; i < steps && triggerState != TriggerState.FROZEN; i++) {
                pushWithTrigger(s, mode, thresh);
            }
            lastSampleTick = gameTime - (elapsed % step);
        }
    }

    private void pushWithTrigger(ScopeSample s, TriggerMode mode, double threshold) {
        double ch1 = s.ch1();
        pushRaw(s.channelCount(), ch1, s.ch2(), s.ch3());

        if (mode == TriggerMode.FREE_RUN) {
            lastTriggerChannelSample = ch1;
            return;
        }

        if (triggerState == TriggerState.ARMED) {
            boolean fired = false;
            if (Double.isFinite(lastTriggerChannelSample)) {
                if (mode == TriggerMode.RISING && lastTriggerChannelSample < threshold && ch1 >= threshold) {
                    fired = true;
                } else if (mode == TriggerMode.FALLING && lastTriggerChannelSample > threshold && ch1 <= threshold) {
                    fired = true;
                }
            }
            lastTriggerChannelSample = ch1;
            if (fired) {
                triggerState = TriggerState.CAPTURING;
                postTriggerRemaining = CAPACITY - PRE_TRIGGER_SAMPLES;
                triggerSampleIndex = Math.max(0, sampleCount - 1);
            }
        } else if (triggerState == TriggerState.CAPTURING) {
            lastTriggerChannelSample = ch1;
            if (sampleCount == CAPACITY && triggerSampleIndex > 0) {
                triggerSampleIndex--;
            }
            postTriggerRemaining--;
            if (postTriggerRemaining <= 0) {
                triggerState = TriggerState.FROZEN;
            }
        }
    }

    public YRange computeRange(boolean autoRange, double manualMin, double manualMax, ScopeSample latest) {
        if (!autoRange && Double.isFinite(manualMin) && Double.isFinite(manualMax) && manualMax > manualMin + 1e-6) {
            return new YRange(manualMin, manualMax);
        }
        double lo = Double.POSITIVE_INFINITY;
        double hi = Double.NEGATIVE_INFINITY;
        if (sampleCount > 0) {
            for (int ch = 0; ch < activeChannels; ch++) {
                for (int i = 0; i < sampleCount; i++) {
                    double v = getSample(ch, i);
                    if (Double.isFinite(v)) {
                        if (v < lo) lo = v;
                        if (v > hi) hi = v;
                    }
                }
            }
        } else if (latest != null) {
            for (int ch = 0; ch < latest.channelCount(); ch++) {
                double v = latest.valueOf(ch);
                if (Double.isFinite(v)) {
                    if (v < lo) lo = v;
                    if (v > hi) hi = v;
                }
            }
        }
        if (latest != null && latest.hasTargetBand()) {
            if (Double.isFinite(latest.targetMin())) {
                lo = Math.min(lo, latest.targetMin());
                hi = Math.max(hi, latest.targetMin());
            }
            if (Double.isFinite(latest.targetMax())) {
                lo = Math.min(lo, latest.targetMax());
                hi = Math.max(hi, latest.targetMax());
            }
        }
        if (!Double.isFinite(lo) || !Double.isFinite(hi)) {
            return new YRange(-1.0, 1.0);
        }
        double span = hi - lo;
        if (span < 1e-4) {
            double mid = (lo + hi) * 0.5;
            return new YRange(mid - 1.0, mid + 1.0);
        }
        double pad = span * 0.08;
        return new YRange(lo - pad, hi + pad);
    }

    public static float normalizeY(double value, YRange range) {
        if (range == null || !Double.isFinite(value)) {
            return 0.5f;
        }
        double span = range.max() - range.min();
        if (!Double.isFinite(span) || span < 1e-9) {
            return 0.5f;
        }
        float norm = (float) ((value - range.min()) / span);
        return Math.max(0.0f, Math.min(1.0f, norm));
    }

    public static String clarityBadge(double clarity) {
        double c = Double.isFinite(clarity) ? clarity : 0.0;
        if (c >= 0.90) return "LOCKED";
        if (c >= 0.50) return "TUNING";
        return "NOISY";
    }

    public static int clarityColorRgb(double clarity) {
        double c = Double.isFinite(clarity) ? clarity : 0.0;
        if (c >= 0.90) return CH1_RGB;
        if (c >= 0.50) return CH3_RGB;
        return 0xF87171;
    }

    public static String timebaseDisplay(int ticks) {
        int safe = Math.max(1, ticks);
        long windowSecs = Math.round((safe * CAPACITY) / 20.0);
        return safe + "t (" + windowSecs + "s)";
    }

    public static ScopeSample extractScopeSample(
            WireScreenLayout.ScreenConfig cfg,
            WireValue[] values,
            boolean[] activeMask,
            String[] autoLabels,
            boolean autoBound,
            boolean targetMinConn,
            WireValue targetMinVal,
            boolean targetMaxConn,
            WireValue targetMaxVal,
            boolean clarityConn,
            WireValue clarityVal
    ) {
        WireScreenLayout.ScreenConfig safeCfg = cfg == null ? WireScreenLayout.ScreenConfig.DEFAULT : cfg;
        double qStep = safeCfg.quantizeStep();
        WireValue v0 = valAt(values, 0);
        boolean vecUnpack = v0.type() == PortType.VECTOR
                && !(isActive(activeMask, 1) || isActive(activeMask, 2));

        int chCount;
        double c1;
        double c2;
        double c3;
        String[] labels = new String[MAX_CHANNELS];

        if (vecUnpack) {
            Vec3d v = v0.asVector();
            chCount = 3;
            c1 = WireScreenLayout.quantize(v.x(), qStep);
            c2 = WireScreenLayout.quantize(v.y(), qStep);
            c3 = WireScreenLayout.quantize(v.z(), qStep);
            String[] vecDefaults = {"SP", "PV", "Out"};
            for (int i = 0; i < MAX_CHANNELS; i++) {
                String userLbl = safeCfg.channelLabel(i + 1);
                labels[i] = !WireScreenLayout.isDefaultChannelLabel(i + 1, userLbl)
                        ? userLbl
                        : vecDefaults[i];
            }
        } else {
            chCount = isActive(activeMask, 2) ? 3 : (isActive(activeMask, 1) ? 2 : 1);
            c1 = WireScreenLayout.quantize(v0.asNumber(), qStep);
            c2 = WireScreenLayout.quantize(valAt(values, 1).asNumber(), qStep);
            c3 = WireScreenLayout.quantize(valAt(values, 2).asNumber(), qStep);
            for (int i = 0; i < MAX_CHANNELS; i++) {
                String userLbl = safeCfg.channelLabel(i + 1);
                String autoLbl = (autoBound && autoLabels != null && i < autoLabels.length && autoLabels[i] != null)
                        ? autoLabels[i]
                        : "";
                if (!autoLbl.isEmpty() && WireScreenLayout.isDefaultChannelLabel(i + 1, userLbl)) {
                    labels[i] = WireScreenLayout.sanitize(autoLbl, WireScreenLayout.MAX_CHAN_LABEL_LEN);
                } else if (!WireScreenLayout.isDefaultChannelLabel(i + 1, userLbl)) {
                    labels[i] = userLbl;
                } else {
                    labels[i] = "CH" + (i + 1);
                }
            }
        }

        boolean hasBand = targetMinConn || targetMaxConn;
        double tMin = (targetMinConn && targetMinVal != null) ? targetMinVal.asNumber() : 0.0;
        double tMax = (targetMaxConn && targetMaxVal != null) ? targetMaxVal.asNumber() : 0.0;
        boolean hasClarity = clarityConn;
        double clarity = (clarityConn && clarityVal != null) ? clarityVal.asNumber() : 0.0;

        return new ScopeSample(
                chCount,
                c1, c2, c3,
                labels[0], labels[1], labels[2],
                hasBand, tMin, tMax,
                hasClarity, clarity
        );
    }

    private static WireValue valAt(WireValue[] values, int index) {
        if (values != null && index >= 0 && index < values.length && values[index] != null) {
            return values[index];
        }
        return WireValue.ZERO;
    }

    private static boolean isActive(boolean[] mask, int index) {
        return mask != null && index >= 0 && index < mask.length && mask[index];
    }
}

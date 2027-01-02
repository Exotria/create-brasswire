package com.exotria.createbrasswire.core.sequencer;

import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import static com.exotria.createbrasswire.core.port.PortSpec.anyInput;
import static com.exotria.createbrasswire.core.port.PortSpec.anyOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.numberInput;
import static com.exotria.createbrasswire.core.port.PortSpec.numberOutput;
import static com.exotria.createbrasswire.core.port.PortSpec.stringInput;

/**
 * Pure-Java immutable timeline model for the Brass Cam-Drum / Timeline Sequencer ({@code CamSequencer}).
 *
 * <p>Stores up to {@value #MAX_TRACKS} tracks × {@value #MAX_STEPS} steps of non-overlapping horizontal
 * spans ({@link CamSpan}) with typed track outputs ({@link TrackKind}: {@code NUMBER}, {@code STRING},
 * {@code VEC3}, {@code PULSE}), per-track {@link TrackInterpolation} ({@code STEP}, {@code LINEAR},
 * {@code SMOOTH}), optional live {@code In_1..4} pass-through spans, optional Intro / Sustain-Loop / Outro
 * region markers, tempo ({@code intervalTicks}), {@link PlaybackMode}, and {@link ScrubMode}.
 * Contains zero {@code net.minecraft.*} imports so all span algebra, easing, playback, and Punchcard
 * serialization run headlessly in JUnit 5.
 */
public record CamSequencerData(
        int schemaVersion,
        int trackCount,
        int stepCount,
        int intervalTicks,
        PlaybackMode playbackMode,
        ScrubMode scrubMode,
        int sustainStartStep,
        int sustainEndStep,
        List<CamTrack> tracks
) {
    public static final int SCHEMA_VERSION = 2;
    public static final int SIMPLE_TRACKS = 4;
    public static final int MAX_TRACKS = 8;
    public static final int SIMPLE_STEPS = 16;
    public static final int MAX_STEPS = 32;
    public static final int MIN_STEPS = 2;
    public static final int DEFAULT_INTERVAL_TICKS = 10;
    public static final int MIN_INTERVAL_TICKS = 1;
    public static final int MAX_INTERVAL_TICKS = 1200;
    public static final int MAX_TRACK_NAME_LEN = 16;
    public static final int MAX_SPAN_TEXT_LEN = 96;
    public static final int PASS_THROUGH_CHANNELS = 4;

    /** Canonical port layout shared across stationary 3×3 panels and moving Create contraptions. */
    public static final List<PortSpec> PORTS = List.of(
            numberInput("Play"),
            numberInput("Reset"),
            numberInput("IntervalTicks", 0.0).asAdvanced(),
            numberInput("Scrub", 0.0).asAdvanced(),
            stringInput("ProgramIn").asAdvanced(),
            anyInput("In_1").asAdvanced(),
            anyInput("In_2").asAdvanced(),
            anyInput("In_3").asAdvanced(),
            anyInput("In_4").asAdvanced(),
            anyOutput("Out_1"),
            anyOutput("Out_2"),
            anyOutput("Out_3"),
            anyOutput("Out_4"),
            anyOutput("Out_5").asAdvanced(),
            anyOutput("Out_6").asAdvanced(),
            anyOutput("Out_7").asAdvanced(),
            anyOutput("Out_8").asAdvanced(),
            numberOutput("ActiveStep"),
            numberOutput("Running").asAdvanced(),
            numberOutput("Finished").asAdvanced()
    );

    public enum PlaybackMode {
        LOOP("loop"),
        ONE_SHOT("one_shot"),
        PING_PONG("ping_pong"),
        REVERSE("reverse");

        private final String serializedName;

        PlaybackMode(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static PlaybackMode byName(String name) {
            if (name == null || name.isBlank()) {
                return LOOP;
            }
            for (PlaybackMode m : values()) {
                if (m.serializedName.equalsIgnoreCase(name.trim())) {
                    return m;
                }
            }
            return LOOP;
        }

        public PlaybackMode next(boolean advanced) {
            if (!advanced) {
                return this == LOOP ? ONE_SHOT : LOOP;
            }
            PlaybackMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum TrackInterpolation {
        STEP("step"),
        LINEAR("linear"),
        SMOOTH("smooth");

        private final String serializedName;

        TrackInterpolation(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public TrackInterpolation next() {
            TrackInterpolation[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static TrackInterpolation byName(String name) {
            if (name == null || name.isBlank()) {
                return STEP;
            }
            for (TrackInterpolation t : values()) {
                if (t.serializedName.equalsIgnoreCase(name.trim())) {
                    return t;
                }
            }
            return STEP;
        }
    }

    /** Per-track output value kind (Slice D Timeline superset). */
    public enum TrackKind {
        NUMBER("number", "N"),
        STRING("string", "T"),
        VEC3("vec3", "V"),
        PULSE("pulse", "P");

        private final String serializedName;
        private final String badge;

        TrackKind(String serializedName, String badge) {
            this.serializedName = serializedName;
            this.badge = badge;
        }

        public String serializedName() {
            return serializedName;
        }

        public String badge() {
            return badge;
        }

        public TrackKind next() {
            TrackKind[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static TrackKind byName(String name) {
            if (name == null || name.isBlank()) {
                return NUMBER;
            }
            for (TrackKind k : values()) {
                if (k.serializedName.equalsIgnoreCase(name.trim()) || k.badge.equalsIgnoreCase(name.trim())) {
                    return k;
                }
            }
            return NUMBER;
        }
    }

    public enum ScrubMode {
        /** {@code Scrub} input in {@code [0.0, 1.0]} maps linearly across {@code [0, stepCount - 1]}. */
        NORMALIZED_0_1("normalized"),
        /** {@code Scrub} input maps directly to step coordinates {@code [0, stepCount - 1]}. */
        STEP_INDEX("step_index");

        private final String serializedName;

        ScrubMode(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static ScrubMode byName(String name) {
            if (name == null || name.isBlank()) {
                return NORMALIZED_0_1;
            }
            for (ScrubMode m : values()) {
                if (m.serializedName.equalsIgnoreCase(name.trim())) {
                    return m;
                }
            }
            return NORMALIZED_0_1;
        }
    }

    /**
     * Inclusive step span {@code [startStep..endStep]} holding a typed payload (numeric keyframe,
     * string cue, Vec3 target, or {@code passInput} {@code 0..3} gating live {@code In_1..4}).
     */
    public record CamSpan(
            int startStep,
            int endStep,
            double value,
            String textValue,
            Vec3d vecValue,
            int passInput
    ) {
        /** Backwards-compatible numeric span constructor. */
        public CamSpan(int startStep, int endStep, double value) {
            this(startStep, endStep, value, "", Vec3d.ZERO, -1);
        }

        public static CamSpan ofString(int startStep, int endStep, String text) {
            return new CamSpan(startStep, endStep, 1.0, text == null ? "" : text, Vec3d.ZERO, -1);
        }

        public static CamSpan ofVec3(int startStep, int endStep, Vec3d vec) {
            return new CamSpan(startStep, endStep, 1.0, "", vec == null ? Vec3d.ZERO : vec, -1);
        }

        public static CamSpan ofPassThrough(int startStep, int endStep, int inputChannelIndex) {
            int ch = Math.max(0, Math.min(PASS_THROUGH_CHANNELS - 1, inputChannelIndex));
            return new CamSpan(startStep, endStep, 1.0, "", Vec3d.ZERO, ch);
        }

        public CamSpan {
            int s = Math.max(0, Math.min(MAX_STEPS - 1, startStep));
            int e = Math.max(0, Math.min(MAX_STEPS - 1, endStep));
            if (s > e) {
                int tmp = s;
                s = e;
                e = tmp;
            }
            startStep = s;
            endStep = e;
            value = Double.isFinite(value) ? (value == 0.0 ? 0.0 : value) : 0.0;
            String t = textValue == null ? "" : textValue;
            textValue = t.length() > MAX_SPAN_TEXT_LEN ? t.substring(0, MAX_SPAN_TEXT_LEN) : t;
            vecValue = vecValue == null ? Vec3d.ZERO : sanitizeVec(vecValue);
            passInput = (passInput >= 0 && passInput < PASS_THROUGH_CHANNELS) ? passInput : -1;
        }

        public boolean isPassThrough() {
            return passInput >= 0;
        }

        public boolean contains(int step) {
            return step >= startStep && step <= endStep;
        }

        public int length() {
            return (endStep - startStep) + 1;
        }

        public CamSpan withRange(int newStart, int newEnd) {
            return new CamSpan(newStart, newEnd, value, textValue, vecValue, passInput);
        }

        public boolean samePayload(CamSpan other) {
            if (other == null) {
                return false;
            }
            return passInput == other.passInput
                    && Math.abs(value - other.value) <= 1e-9
                    && Objects.equals(textValue, other.textValue)
                    && Math.abs(vecValue.x() - other.vecValue.x()) <= 1e-9
                    && Math.abs(vecValue.y() - other.vecValue.y()) <= 1e-9
                    && Math.abs(vecValue.z() - other.vecValue.z()) <= 1e-9;
        }

        private static Vec3d sanitizeVec(Vec3d v) {
            double x = Double.isFinite(v.x()) ? (v.x() == 0.0 ? 0.0 : v.x()) : 0.0;
            double y = Double.isFinite(v.y()) ? (v.y() == 0.0 ? 0.0 : v.y()) : 0.0;
            double z = Double.isFinite(v.z()) ? (v.z() == 0.0 ? 0.0 : v.z()) : 0.0;
            return new Vec3d(x, y, z);
        }
    }

    /**
     * Single sequencer output track storing normalized, non-overlapping spans sorted by {@code startStep}.
     */
    public record CamTrack(String name, TrackInterpolation interpolation, TrackKind kind, List<CamSpan> spans) {
        public static final CamTrack EMPTY = new CamTrack("", TrackInterpolation.STEP, TrackKind.NUMBER, List.of());

        /** Backwards-compatible numeric track constructor. */
        public CamTrack(String name, TrackInterpolation interpolation, List<CamSpan> spans) {
            this(name, interpolation, TrackKind.NUMBER, spans);
        }

        public CamTrack {
            name = clampTrackName(name);
            interpolation = interpolation == null ? TrackInterpolation.STEP : interpolation;
            kind = kind == null ? TrackKind.NUMBER : kind;
            spans = normalizeSpans(spans);
        }

        public static String clampTrackName(String raw) {
            if (raw == null) {
                return "";
            }
            String trimmed = raw.trim();
            return trimmed.length() > MAX_TRACK_NAME_LEN ? trimmed.substring(0, MAX_TRACK_NAME_LEN) : trimmed;
        }

        public CamSpan spanAt(int step) {
            for (CamSpan sp : spans) {
                if (sp.contains(step)) {
                    return sp;
                }
                if (sp.startStep() > step) {
                    break;
                }
            }
            return null;
        }

        public boolean isEmpty() {
            return spans.isEmpty();
        }

        /** Evaluates this track as a numeric scalar (supports {@code STEP}, {@code LINEAR}, and {@code SMOOTH}). */
        public double evaluate(double pos, int stepCount, boolean wrapLoop) {
            int clampedSteps = Math.max(MIN_STEPS, Math.min(MAX_STEPS, stepCount));
            if (spans.isEmpty()) {
                return 0.0;
            }
            double safePos = Double.isFinite(pos) ? Math.max(0.0, Math.min(clampedSteps - 1e-9, pos)) : 0.0;
            if (interpolation == TrackInterpolation.STEP) {
                int step = Math.max(0, Math.min(clampedSteps - 1, (int) Math.floor(safePos)));
                CamSpan hit = spanAt(step);
                return hit == null ? 0.0 : hit.value();
            }

            List<CamSpan> active = collectClippedSpans(clampedSteps);
            if (active.isEmpty()) {
                return 0.0;
            }

            for (CamSpan sp : active) {
                if (safePos >= sp.startStep() && safePos <= sp.endStep()) {
                    return sp.value();
                }
            }

            for (int i = 0; i < active.size() - 1; i++) {
                CamSpan prev = active.get(i);
                CamSpan next = active.get(i + 1);
                if (safePos > prev.endStep() && safePos < next.startStep()) {
                    double t = shapeT((safePos - prev.endStep()) / (double) (next.startStep() - prev.endStep()), interpolation);
                    return prev.value() + (next.value() - prev.value()) * t;
                }
            }

            CamSpan first = active.get(0);
            CamSpan last = active.get(active.size() - 1);

            if (safePos < first.startStep()) {
                if (wrapLoop && active.size() >= 2) {
                    double startX = last.endStep() - clampedSteps;
                    double endX = first.startStep();
                    double span = endX - startX;
                    double rawT = span <= 1e-9 ? 1.0 : (safePos - startX) / span;
                    double t = shapeT(rawT, interpolation);
                    return last.value() + (first.value() - last.value()) * t;
                }
                if (first.startStep() <= 0) {
                    return first.value();
                }
                double t = shapeT(safePos / (double) first.startStep(), interpolation);
                return first.value() * t;
            }

            if (wrapLoop && active.size() >= 2) {
                double startX = last.endStep();
                double endX = first.startStep() + clampedSteps;
                double span = endX - startX;
                double rawT = span <= 1e-9 ? 0.0 : (safePos - startX) / span;
                double t = shapeT(rawT, interpolation);
                return last.value() + (first.value() - last.value()) * t;
            }
            return last.value();
        }

        /** Evaluates a {@link TrackKind#VEC3} track with {@code STEP}, {@code LINEAR}, or {@code SMOOTH} easing. */
        public Vec3d evaluateVec3(double pos, int stepCount, boolean wrapLoop) {
            int clampedSteps = Math.max(MIN_STEPS, Math.min(MAX_STEPS, stepCount));
            if (spans.isEmpty()) {
                return Vec3d.ZERO;
            }
            double safePos = Double.isFinite(pos) ? Math.max(0.0, Math.min(clampedSteps - 1e-9, pos)) : 0.0;
            if (interpolation == TrackInterpolation.STEP) {
                int step = Math.max(0, Math.min(clampedSteps - 1, (int) Math.floor(safePos)));
                CamSpan hit = spanAt(step);
                return hit == null ? Vec3d.ZERO : hit.vecValue();
            }

            List<CamSpan> active = collectClippedSpans(clampedSteps);
            if (active.isEmpty()) {
                return Vec3d.ZERO;
            }
            for (CamSpan sp : active) {
                if (safePos >= sp.startStep() && safePos <= sp.endStep()) {
                    return sp.vecValue();
                }
            }
            for (int i = 0; i < active.size() - 1; i++) {
                CamSpan prev = active.get(i);
                CamSpan next = active.get(i + 1);
                if (safePos > prev.endStep() && safePos < next.startStep()) {
                    double t = shapeT((safePos - prev.endStep()) / (double) (next.startStep() - prev.endStep()), interpolation);
                    return lerpVec(prev.vecValue(), next.vecValue(), t);
                }
            }
            CamSpan first = active.get(0);
            CamSpan last = active.get(active.size() - 1);
            if (safePos < first.startStep()) {
                if (wrapLoop && active.size() >= 2) {
                    double startX = last.endStep() - clampedSteps;
                    double endX = first.startStep();
                    double span = endX - startX;
                    double t = shapeT(span <= 1e-9 ? 1.0 : (safePos - startX) / span, interpolation);
                    return lerpVec(last.vecValue(), first.vecValue(), t);
                }
                if (first.startStep() <= 0) {
                    return first.vecValue();
                }
                double t = shapeT(safePos / (double) first.startStep(), interpolation);
                return lerpVec(Vec3d.ZERO, first.vecValue(), t);
            }
            if (wrapLoop && active.size() >= 2) {
                double startX = last.endStep();
                double endX = first.startStep() + clampedSteps;
                double span = endX - startX;
                double t = shapeT(span <= 1e-9 ? 0.0 : (safePos - startX) / span, interpolation);
                return lerpVec(last.vecValue(), first.vecValue(), t);
            }
            return last.vecValue();
        }

        private List<CamSpan> collectClippedSpans(int clampedSteps) {
            List<CamSpan> active = new ArrayList<>(spans.size());
            for (CamSpan sp : spans) {
                if (sp.startStep() >= clampedSteps) {
                    break;
                }
                int clippedEnd = Math.min(sp.endStep(), clampedSteps - 1);
                active.add(sp.withRange(sp.startStep(), clippedEnd));
            }
            return active;
        }

        private static double shapeT(double rawT, TrackInterpolation interp) {
            double t = Math.max(0.0, Math.min(1.0, rawT));
            if (interp == TrackInterpolation.SMOOTH) {
                return t * t * (3.0 - 2.0 * t);
            }
            return t;
        }

        private static Vec3d lerpVec(Vec3d a, Vec3d b, double t) {
            return new Vec3d(
                    a.x() + (b.x() - a.x()) * t,
                    a.y() + (b.y() - a.y()) * t,
                    a.z() + (b.z() - a.z()) * t
            );
        }
    }

    /** Backwards-compatible 7-arg constructor (sustain region disabled). */
    public CamSequencerData(
            int schemaVersion,
            int trackCount,
            int stepCount,
            int intervalTicks,
            PlaybackMode playbackMode,
            ScrubMode scrubMode,
            List<CamTrack> tracks
    ) {
        this(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, scrubMode, -1, -1, tracks);
    }

    public CamSequencerData {
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
        trackCount = Math.max(1, Math.min(MAX_TRACKS, trackCount));
        stepCount = Math.max(MIN_STEPS, Math.min(MAX_STEPS, stepCount));
        intervalTicks = Math.max(MIN_INTERVAL_TICKS, Math.min(MAX_INTERVAL_TICKS, intervalTicks));
        playbackMode = playbackMode == null ? PlaybackMode.LOOP : playbackMode;
        scrubMode = scrubMode == null ? ScrubMode.NORMALIZED_0_1 : scrubMode;

        if (sustainStartStep < 0 || sustainEndStep < 0) {
            sustainStartStep = -1;
            sustainEndStep = -1;
        } else {
            int s0 = Math.max(0, Math.min(stepCount - 1, sustainStartStep));
            int s1 = Math.max(0, Math.min(stepCount - 1, sustainEndStep));
            if (s0 > s1) {
                int tmp = s0;
                s0 = s1;
                s1 = tmp;
            }
            sustainStartStep = s0;
            sustainEndStep = s1;
        }

        List<CamTrack> padded = new ArrayList<>(MAX_TRACKS);
        for (int i = 0; i < MAX_TRACKS; i++) {
            CamTrack t = (tracks != null && i < tracks.size() && tracks.get(i) != null)
                    ? tracks.get(i)
                    : CamTrack.EMPTY;
            padded.add(t);
        }
        tracks = Collections.unmodifiableList(padded);
    }

    public boolean hasSustainRegion() {
        return sustainStartStep >= 0 && sustainEndStep >= sustainStartStep && sustainEndStep < stepCount;
    }

    public static CamSequencerData emptyDefault() {
        return new CamSequencerData(
                SCHEMA_VERSION,
                SIMPLE_TRACKS,
                SIMPLE_STEPS,
                DEFAULT_INTERVAL_TICKS,
                PlaybackMode.LOOP,
                ScrubMode.NORMALIZED_0_1,
                -1,
                -1,
                List.of()
        );
    }

    public CamTrack track(int index) {
        if (index < 0 || index >= MAX_TRACKS) {
            return CamTrack.EMPTY;
        }
        return tracks.get(index);
    }

    public boolean isDefaultEmpty() {
        if (trackCount != SIMPLE_TRACKS
                || stepCount != SIMPLE_STEPS
                || intervalTicks != DEFAULT_INTERVAL_TICKS
                || playbackMode != PlaybackMode.LOOP
                || scrubMode != ScrubMode.NORMALIZED_0_1
                || hasSustainRegion()) {
            return false;
        }
        for (CamTrack t : tracks) {
            if (!t.isEmpty() || !t.name().isEmpty()
                    || t.interpolation() != TrackInterpolation.STEP
                    || t.kind() != TrackKind.NUMBER) {
                return false;
            }
        }
        return true;
    }

    public int totalSpanCount() {
        int count = 0;
        for (int i = 0; i < trackCount; i++) {
            count += tracks.get(i).spans().size();
        }
        return count;
    }

    public CamSequencerData withTrackCount(int newTrackCount) {
        return new CamSequencerData(schemaVersion, newTrackCount, stepCount, intervalTicks, playbackMode, scrubMode, sustainStartStep, sustainEndStep, tracks);
    }

    public CamSequencerData withStepCount(int newStepCount) {
        return new CamSequencerData(schemaVersion, trackCount, newStepCount, intervalTicks, playbackMode, scrubMode, sustainStartStep, sustainEndStep, tracks);
    }

    public CamSequencerData withIntervalTicks(int newIntervalTicks) {
        return new CamSequencerData(schemaVersion, trackCount, stepCount, newIntervalTicks, playbackMode, scrubMode, sustainStartStep, sustainEndStep, tracks);
    }

    public CamSequencerData withPlaybackMode(PlaybackMode newMode) {
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, newMode, scrubMode, sustainStartStep, sustainEndStep, tracks);
    }

    public CamSequencerData withScrubMode(ScrubMode newScrubMode) {
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, newScrubMode, sustainStartStep, sustainEndStep, tracks);
    }

    public CamSequencerData withSustainRegion(int startStep, int endStep) {
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, scrubMode, startStep, endStep, tracks);
    }

    public CamSequencerData withoutSustainRegion() {
        return withSustainRegion(-1, -1);
    }

    public CamSequencerData withTrack(int trackIndex, CamTrack newTrack) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        List<CamTrack> copy = new ArrayList<>(tracks);
        copy.set(trackIndex, newTrack == null ? CamTrack.EMPTY : newTrack);
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, scrubMode, sustainStartStep, sustainEndStep, copy);
    }

    public CamSequencerData withTrackInterpolation(int trackIndex, TrackInterpolation interp) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        return withTrack(trackIndex, new CamTrack(old.name(), interp, old.kind(), old.spans()));
    }

    public CamSequencerData withTrackKind(int trackIndex, TrackKind kind) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        return withTrack(trackIndex, new CamTrack(old.name(), old.interpolation(), kind, old.spans()));
    }

    public CamSequencerData withTrackName(int trackIndex, String name) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        return withTrack(trackIndex, new CamTrack(name, old.interpolation(), old.kind(), old.spans()));
    }

    /** Paints a numeric span {@code [startStep..endStep]} with {@code value} on {@code trackIndex}. */
    public CamSequencerData paintSpan(int trackIndex, int startStep, int endStep, double value) {
        return paintTypedSpan(trackIndex, new CamSpan(startStep, endStep, value));
    }

    /** Paints a typed {@link CamSpan} (numeric, string, Vec3, or pass-through) onto {@code trackIndex}. */
    public CamSequencerData paintTypedSpan(int trackIndex, CamSpan span) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS || span == null) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        List<CamSpan> next = subtractRange(old.spans(), span.startStep(), span.endStep());
        next.add(span);
        return withTrack(trackIndex, new CamTrack(old.name(), old.interpolation(), old.kind(), next));
    }

    /** Erases any span cells intersecting {@code [startStep..endStep]} on {@code trackIndex}. */
    public CamSequencerData eraseSpan(int trackIndex, int startStep, int endStep) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        int s = Math.max(0, Math.min(MAX_STEPS - 1, Math.min(startStep, endStep)));
        int e = Math.max(0, Math.min(MAX_STEPS - 1, Math.max(startStep, endStep)));
        CamTrack old = tracks.get(trackIndex);
        List<CamSpan> next = subtractRange(old.spans(), s, e);
        return withTrack(trackIndex, new CamTrack(old.name(), old.interpolation(), old.kind(), next));
    }

    /** Toggles a single step cell on {@code trackIndex}: erases if occupied, else paints {@code 1.0}. */
    public CamSequencerData toggleStep(int trackIndex, int step) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS || step < 0 || step >= MAX_STEPS) {
            return this;
        }
        CamSpan hit = tracks.get(trackIndex).spanAt(step);
        return hit != null ? eraseSpan(trackIndex, step, step) : paintSpan(trackIndex, step, step, 1.0);
    }

    /** Updates the numeric value of the span containing {@code step} (or creates a 1-step keyframe if empty). */
    public CamSequencerData setSpanValueAt(int trackIndex, int step, double newValue) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS || step < 0 || step >= MAX_STEPS) {
            return this;
        }
        CamSpan hit = tracks.get(trackIndex).spanAt(step);
        if (hit == null) {
            return paintSpan(trackIndex, step, step, newValue);
        }
        return paintTypedSpan(trackIndex, new CamSpan(hit.startStep(), hit.endStep(), newValue, hit.textValue(), hit.vecValue(), -1));
    }

    /** Updates the typed payload of the span at {@code step} (or creates a 1-step span if empty). */
    public CamSequencerData setSpanPayloadAt(int trackIndex, int step, CamSpan payloadTemplate) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS || step < 0 || step >= MAX_STEPS || payloadTemplate == null) {
            return this;
        }
        CamSpan hit = tracks.get(trackIndex).spanAt(step);
        int s = hit == null ? step : hit.startStep();
        int e = hit == null ? step : hit.endStep();
        return paintTypedSpan(trackIndex, payloadTemplate.withRange(s, e));
    }

    /** Clears all spans on a single track while preserving its name, kind, and interpolation mode. */
    public CamSequencerData clearTrack(int trackIndex) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        return withTrack(trackIndex, new CamTrack(old.name(), old.interpolation(), old.kind(), List.of()));
    }

    /** Clears all spans across all tracks while preserving layout settings. */
    public CamSequencerData clearAllTracks() {
        List<CamTrack> cleared = new ArrayList<>(MAX_TRACKS);
        for (CamTrack t : tracks) {
            cleared.add(new CamTrack(t.name(), t.interpolation(), t.kind(), List.of()));
        }
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, scrubMode, sustainStartStep, sustainEndStep, cleared);
    }

    public String summaryTag() {
        return String.format(Locale.ROOT, "%dT×%dS · %dt · %s",
                trackCount, stepCount, intervalTicks, playbackMode.serializedName());
    }

    /** Helper to parse typed editor strings ({@code @In1..@In4}, {@code x,y,z}, text, or number). */
    public static CamSpan parseSpanPayloadForTrack(TrackKind kind, int startStep, int endStep, String rawInput) {
        String raw = rawInput == null ? "" : rawInput.trim();
        if (raw.length() == 4 && raw.toLowerCase(Locale.ROOT).startsWith("@in")) {
            char c = raw.charAt(3);
            if (c >= '1' && c <= '4') {
                return CamSpan.ofPassThrough(startStep, endStep, c - '1');
            }
        }
        return switch (kind) {
            case STRING -> CamSpan.ofString(startStep, endStep, raw);
            case VEC3 -> CamSpan.ofVec3(startStep, endStep, parseVec3Safe(raw));
            case PULSE -> new CamSpan(startStep, endStep, parseDoubleSafe(raw, 1.0));
            case NUMBER -> new CamSpan(startStep, endStep, parseDoubleSafe(raw, 1.0));
        };
    }

    private static Vec3d parseVec3Safe(String raw) {
        if (raw.isEmpty()) {
            return Vec3d.ZERO;
        }
        String cleaned = raw.replace("(", "").replace(")", "").replace("[", "").replace("]", "");
        String[] parts = cleaned.split("[,\\s]+");
        double x = parts.length > 0 ? parseDoubleSafe(parts[0], 0.0) : 0.0;
        double y = parts.length > 1 ? parseDoubleSafe(parts[1], 0.0) : 0.0;
        double z = parts.length > 2 ? parseDoubleSafe(parts[2], 0.0) : 0.0;
        return new Vec3d(x, y, z);
    }

    private static double parseDoubleSafe(String raw, double def) {
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) ? v : def;
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    private static List<CamSpan> subtractRange(List<CamSpan> existing, int eraseStart, int eraseEnd) {
        List<CamSpan> out = new ArrayList<>(existing.size() + 1);
        for (CamSpan sp : existing) {
            if (sp.endStep() < eraseStart || sp.startStep() > eraseEnd) {
                out.add(sp);
                continue;
            }
            if (sp.startStep() < eraseStart) {
                out.add(sp.withRange(sp.startStep(), eraseStart - 1));
            }
            if (sp.endStep() > eraseEnd) {
                out.add(sp.withRange(eraseEnd + 1, sp.endStep()));
            }
        }
        return out;
    }

    private static List<CamSpan> normalizeSpans(List<CamSpan> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<CamSpan> sorted = new ArrayList<>(raw.size());
        for (CamSpan sp : raw) {
            if (sp != null) {
                sorted.add(sp);
            }
        }
        if (sorted.isEmpty()) {
            return List.of();
        }
        sorted.sort(Comparator.comparingInt(CamSpan::startStep).thenComparingInt(CamSpan::endStep));

        List<CamSpan> merged = new ArrayList<>(sorted.size());
        for (CamSpan sp : sorted) {
            if (merged.isEmpty()) {
                merged.add(sp);
                continue;
            }
            CamSpan prev = merged.get(merged.size() - 1);
            if (sp.startStep() <= prev.endStep()) {
                merged.remove(merged.size() - 1);
                if (prev.startStep() < sp.startStep()) {
                    merged.add(prev.withRange(prev.startStep(), sp.startStep() - 1));
                }
                merged.add(sp);
            } else if (sp.startStep() == prev.endStep() + 1 && prev.samePayload(sp)) {
                merged.set(merged.size() - 1, prev.withRange(prev.startStep(), sp.endStep()));
            } else {
                merged.add(sp);
            }
        }
        return Collections.unmodifiableList(merged);
    }
}

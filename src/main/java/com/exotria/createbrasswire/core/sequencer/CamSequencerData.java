package com.exotria.createbrasswire.core.sequencer;

import com.exotria.createbrasswire.core.port.PortSpec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.exotria.createbrasswire.core.port.PortSpec.numberInput;
import static com.exotria.createbrasswire.core.port.PortSpec.numberOutput;

/**
 * Pure-Java immutable timeline model for the Brass Cam-Drum / Timeline Sequencer ({@code CamSequencer}).
 *
 * <p>Stores up to {@value #MAX_TRACKS} tracks × {@value #MAX_STEPS} steps of non-overlapping horizontal
 * spans ({@link CamSpan}) with per-span numeric keyframe values and per-track {@link TrackInterpolation}
 * ({@code STEP} or {@code LINEAR}), plus tempo ({@code intervalTicks}), {@link PlaybackMode}, and
 * {@link ScrubMode}. Contains zero {@code net.minecraft.*} imports so all span algebra, interpolation,
 * playback, and Punchcard serialization run headlessly in JUnit 5.
 */
public record CamSequencerData(
        int schemaVersion,
        int trackCount,
        int stepCount,
        int intervalTicks,
        PlaybackMode playbackMode,
        ScrubMode scrubMode,
        List<CamTrack> tracks
) {
    public static final int SCHEMA_VERSION = 1;
    public static final int SIMPLE_TRACKS = 4;
    public static final int MAX_TRACKS = 8;
    public static final int SIMPLE_STEPS = 16;
    public static final int MAX_STEPS = 32;
    public static final int MIN_STEPS = 2;
    public static final int DEFAULT_INTERVAL_TICKS = 10;
    public static final int MIN_INTERVAL_TICKS = 1;
    public static final int MAX_INTERVAL_TICKS = 1200;
    public static final int MAX_TRACK_NAME_LEN = 16;

    /** Canonical port layout shared across stationary 3×3 panels and moving Create contraptions. */
    public static final List<PortSpec> PORTS = List.of(
            numberInput("Play"),
            numberInput("Reset"),
            numberInput("IntervalTicks", 0.0).asAdvanced(),
            numberInput("Scrub", 0.0).asAdvanced(),
            numberOutput("Out_1"),
            numberOutput("Out_2"),
            numberOutput("Out_3"),
            numberOutput("Out_4"),
            numberOutput("Out_5").asAdvanced(),
            numberOutput("Out_6").asAdvanced(),
            numberOutput("Out_7").asAdvanced(),
            numberOutput("Out_8").asAdvanced(),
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
        LINEAR("linear");

        private final String serializedName;

        TrackInterpolation(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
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
     * Inclusive step span {@code [startStep..endStep]} holding a finite numeric value.
     */
    public record CamSpan(int startStep, int endStep, double value) {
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
        }

        public boolean contains(int step) {
            return step >= startStep && step <= endStep;
        }

        public int length() {
            return (endStep - startStep) + 1;
        }
    }

    /**
     * Single sequencer output track storing normalized, non-overlapping spans sorted by {@code startStep}.
     */
    public record CamTrack(String name, TrackInterpolation interpolation, List<CamSpan> spans) {
        public static final CamTrack EMPTY = new CamTrack("", TrackInterpolation.STEP, List.of());

        public CamTrack {
            name = clampTrackName(name);
            interpolation = interpolation == null ? TrackInterpolation.STEP : interpolation;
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

        /**
         * Evaluates this track at continuous timeline coordinate {@code pos} in {@code [0, stepCount)}.
         *
         * <ul>
         *   <li>In {@link TrackInterpolation#STEP}: returns the active span's value at {@code floor(pos)}, or {@code 0.0}.</li>
         *   <li>In {@link TrackInterpolation#LINEAR}: holds constant across any multi-step span plateau
         *       {@code [s..e]} and linearly interpolates between consecutive spans {@code prev.endStep -> next.startStep}.
         *       When {@code wrapLoop} is true and at least 2 spans exist, wraps across the loop seam
         *       from {@code last.endStep} to {@code first.startStep + stepCount}. Otherwise holds
         *       {@code last.value} after the final span and ramps from {@code 0.0} at step {@code 0}
         *       before the first span.</li>
         * </ul>
         */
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

            // Collect spans visible within [0, clampedSteps - 1]
            List<CamSpan> active = new ArrayList<>(spans.size());
            for (CamSpan sp : spans) {
                if (sp.startStep() >= clampedSteps) {
                    break;
                }
                int clippedEnd = Math.min(sp.endStep(), clampedSteps - 1);
                active.add(new CamSpan(sp.startStep(), clippedEnd, sp.value()));
            }
            if (active.isEmpty()) {
                return 0.0;
            }

            // 1. Inside any span plateau [s..e]
            for (CamSpan sp : active) {
                if (safePos >= sp.startStep() && safePos <= sp.endStep()) {
                    return sp.value();
                }
            }

            // 2. Strictly between two consecutive spans
            for (int i = 0; i < active.size() - 1; i++) {
                CamSpan prev = active.get(i);
                CamSpan next = active.get(i + 1);
                if (safePos > prev.endStep() && safePos < next.startStep()) {
                    double t = (safePos - prev.endStep()) / (double) (next.startStep() - prev.endStep());
                    return prev.value() + (next.value() - prev.value()) * t;
                }
            }

            CamSpan first = active.get(0);
            CamSpan last = active.get(active.size() - 1);

            // 3. Before the first span
            if (safePos < first.startStep()) {
                if (wrapLoop && active.size() >= 2) {
                    double startX = last.endStep() - clampedSteps;
                    double endX = first.startStep();
                    double span = endX - startX;
                    double t = span <= 1e-9 ? 1.0 : (safePos - startX) / span;
                    return last.value() + (first.value() - last.value()) * t;
                }
                if (first.startStep() <= 0) {
                    return first.value();
                }
                double t = safePos / (double) first.startStep();
                return first.value() * t;
            }

            // 4. After the last span
            if (wrapLoop && active.size() >= 2) {
                double startX = last.endStep();
                double endX = first.startStep() + clampedSteps;
                double span = endX - startX;
                double t = span <= 1e-9 ? 0.0 : (safePos - startX) / span;
                return last.value() + (first.value() - last.value()) * t;
            }
            return last.value();
        }
    }

    public CamSequencerData {
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
        trackCount = Math.max(1, Math.min(MAX_TRACKS, trackCount));
        stepCount = Math.max(MIN_STEPS, Math.min(MAX_STEPS, stepCount));
        intervalTicks = Math.max(MIN_INTERVAL_TICKS, Math.min(MAX_INTERVAL_TICKS, intervalTicks));
        playbackMode = playbackMode == null ? PlaybackMode.LOOP : playbackMode;
        scrubMode = scrubMode == null ? ScrubMode.NORMALIZED_0_1 : scrubMode;

        List<CamTrack> padded = new ArrayList<>(MAX_TRACKS);
        for (int i = 0; i < MAX_TRACKS; i++) {
            CamTrack t = (tracks != null && i < tracks.size() && tracks.get(i) != null)
                    ? tracks.get(i)
                    : CamTrack.EMPTY;
            padded.add(t);
        }
        tracks = Collections.unmodifiableList(padded);
    }

    public static CamSequencerData emptyDefault() {
        return new CamSequencerData(
                SCHEMA_VERSION,
                SIMPLE_TRACKS,
                SIMPLE_STEPS,
                DEFAULT_INTERVAL_TICKS,
                PlaybackMode.LOOP,
                ScrubMode.NORMALIZED_0_1,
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
                || scrubMode != ScrubMode.NORMALIZED_0_1) {
            return false;
        }
        for (CamTrack t : tracks) {
            if (!t.isEmpty() || !t.name().isEmpty() || t.interpolation() != TrackInterpolation.STEP) {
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
        return new CamSequencerData(schemaVersion, newTrackCount, stepCount, intervalTicks, playbackMode, scrubMode, tracks);
    }

    public CamSequencerData withStepCount(int newStepCount) {
        return new CamSequencerData(schemaVersion, trackCount, newStepCount, intervalTicks, playbackMode, scrubMode, tracks);
    }

    public CamSequencerData withIntervalTicks(int newIntervalTicks) {
        return new CamSequencerData(schemaVersion, trackCount, stepCount, newIntervalTicks, playbackMode, scrubMode, tracks);
    }

    public CamSequencerData withPlaybackMode(PlaybackMode newMode) {
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, newMode, scrubMode, tracks);
    }

    public CamSequencerData withScrubMode(ScrubMode newScrubMode) {
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, newScrubMode, tracks);
    }

    public CamSequencerData withTrack(int trackIndex, CamTrack newTrack) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        List<CamTrack> copy = new ArrayList<>(tracks);
        copy.set(trackIndex, newTrack == null ? CamTrack.EMPTY : newTrack);
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, scrubMode, copy);
    }

    public CamSequencerData withTrackInterpolation(int trackIndex, TrackInterpolation interp) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        return withTrack(trackIndex, new CamTrack(old.name(), interp, old.spans()));
    }

    public CamSequencerData withTrackName(int trackIndex, String name) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        return withTrack(trackIndex, new CamTrack(name, old.interpolation(), old.spans()));
    }

    /**
     * Paints an inclusive span {@code [startStep..endStep]} with {@code value} on {@code trackIndex},
     * cleanly trimming or splitting any overlapped spans and coalescing touching spans with identical values.
     */
    public CamSequencerData paintSpan(int trackIndex, int startStep, int endStep, double value) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        int s = Math.max(0, Math.min(MAX_STEPS - 1, Math.min(startStep, endStep)));
        int e = Math.max(0, Math.min(MAX_STEPS - 1, Math.max(startStep, endStep)));
        CamTrack old = tracks.get(trackIndex);
        List<CamSpan> next = subtractRange(old.spans(), s, e);
        next.add(new CamSpan(s, e, value));
        return withTrack(trackIndex, new CamTrack(old.name(), old.interpolation(), next));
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
        return withTrack(trackIndex, new CamTrack(old.name(), old.interpolation(), next));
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
        return paintSpan(trackIndex, hit.startStep(), hit.endStep(), newValue);
    }

    /** Clears all spans on a single track while preserving its name and interpolation mode. */
    public CamSequencerData clearTrack(int trackIndex) {
        if (trackIndex < 0 || trackIndex >= MAX_TRACKS) {
            return this;
        }
        CamTrack old = tracks.get(trackIndex);
        return withTrack(trackIndex, new CamTrack(old.name(), old.interpolation(), List.of()));
    }

    /** Clears all spans across all tracks while preserving layout settings. */
    public CamSequencerData clearAllTracks() {
        List<CamTrack> cleared = new ArrayList<>(MAX_TRACKS);
        for (CamTrack t : tracks) {
            cleared.add(new CamTrack(t.name(), t.interpolation(), List.of()));
        }
        return new CamSequencerData(schemaVersion, trackCount, stepCount, intervalTicks, playbackMode, scrubMode, cleared);
    }

    public String summaryTag() {
        return String.format(Locale.ROOT, "%dT×%dS · %dt · %s",
                trackCount, stepCount, intervalTicks, playbackMode.serializedName());
    }

    private static List<CamSpan> subtractRange(List<CamSpan> existing, int eraseStart, int eraseEnd) {
        List<CamSpan> out = new ArrayList<>(existing.size() + 1);
        for (CamSpan sp : existing) {
            if (sp.endStep() < eraseStart || sp.startStep() > eraseEnd) {
                out.add(sp);
                continue;
            }
            if (sp.startStep() < eraseStart) {
                out.add(new CamSpan(sp.startStep(), eraseStart - 1, sp.value()));
            }
            if (sp.endStep() > eraseEnd) {
                out.add(new CamSpan(eraseEnd + 1, sp.endStep(), sp.value()));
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

        // Resolve any accidental overlaps (later span wins) and coalesce touching spans with identical value
        List<CamSpan> merged = new ArrayList<>(sorted.size());
        for (CamSpan sp : sorted) {
            if (merged.isEmpty()) {
                merged.add(sp);
                continue;
            }
            CamSpan prev = merged.get(merged.size() - 1);
            if (sp.startStep() <= prev.endStep()) {
                // Trim previous span before current span starts
                merged.remove(merged.size() - 1);
                if (prev.startStep() < sp.startStep()) {
                    merged.add(new CamSpan(prev.startStep(), sp.startStep() - 1, prev.value()));
                }
                merged.add(sp);
            } else if (sp.startStep() == prev.endStep() + 1 && Math.abs(sp.value() - prev.value()) <= 1e-9) {
                merged.set(merged.size() - 1, new CamSpan(prev.startStep(), sp.endStep(), prev.value()));
            } else {
                merged.add(sp);
            }
        }
        return Collections.unmodifiableList(merged);
    }
}

package com.exotria.createbrasswire.core.sequencer;

import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamSpan;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamTrack;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java 1-click Brass Punchcard Import / Export codec for {@link CamSequencerData}.
 *
 * <p>Exports full {@code 8 × 32} timelines losslessly into a {@link PunchcardData.CardKind#MACRO}
 * card using compact {@code CAM1} track strings packed into slots {@code 0..trackCount-1} (fitting
 * within both 8-slot standard Brass Punchcards and 32-slot High-Density Punchcards). On import,
 * supports both {@code CAM1}-encoded cards (100% lossless) and hand-punched numeric
 * {@code MACRO}/{@code PUNCHED} cards (coalescing contiguous equal non-zero values into spans).
 */
public final class CamSequencerPunchcardCodec {

    public static final String MAGIC_PREFIX = "CAM1|";

    private CamSequencerPunchcardCodec() {}

    /**
     * Exports {@code data} into a stamped {@link PunchcardData.CardKind#MACRO} punchcard.
     */
    public static PunchcardData exportToPunchcard(CamSequencerData data, String cardName, int stripeRgb) {
        CamSequencerData safe = data == null ? CamSequencerData.emptyDefault() : data;
        String finalName = (cardName == null || cardName.isBlank()) ? "Cam Sequence" : cardName;
        int tracks = safe.trackCount();
        List<WireValue> slots = new ArrayList<>(tracks);

        for (int i = 0; i < tracks; i++) {
            String trackBody = encodeTrack(safe.track(i));
            if (i == 0) {
                String header = MAGIC_PREFIX
                        + safe.trackCount() + "|"
                        + safe.stepCount() + "|"
                        + safe.intervalTicks() + "|"
                        + safe.playbackMode().serializedName() + "|"
                        + safe.scrubMode().serializedName() + "#";
                slots.add(WireValue.ofString(header + trackBody));
            } else {
                slots.add(WireValue.ofString(trackBody));
            }
        }
        return PunchcardData.macro(finalName, stripeRgb, slots, tracks, safe.intervalTicks());
    }

    /**
     * Returns {@code true} if {@code card} contains a {@code CAM1}-encoded CamSequencer sequence.
     */
    public static boolean isCamSequenceCard(PunchcardData card) {
        if (card == null || card.isBlank() || card.values().isEmpty()) {
            return false;
        }
        WireValue first = card.valueAt(0);
        return first.type() == PortType.STRING && first.asString().startsWith(MAGIC_PREFIX);
    }

    /**
     * Imports a {@link PunchcardData} into a {@link CamSequencerData}, returning {@code null} only for
     * null, blank, or corrupted cards that cannot be read as a sequence.
     */
    public static CamSequencerData importFromPunchcard(PunchcardData card) {
        if (card == null || card.isBlank() || card.isCorrupted() || card.values().isEmpty()) {
            return null;
        }
        if (isCamSequenceCard(card)) {
            return decodeCam1(card);
        }
        return decodeLegacyNumericCard(card);
    }

    private static CamSequencerData decodeCam1(PunchcardData card) {
        String slot0 = card.valueAt(0).asString();
        int hashIdx = slot0.indexOf('#');
        if (hashIdx < MAGIC_PREFIX.length()) {
            return null;
        }
        String headerPart = slot0.substring(MAGIC_PREFIX.length(), hashIdx);
        String[] meta = headerPart.split("\\|", -1);
        if (meta.length < 4) {
            return null;
        }
        int trackCount = parseIntSafe(meta[0], CamSequencerData.SIMPLE_TRACKS);
        int stepCount = parseIntSafe(meta[1], CamSequencerData.SIMPLE_STEPS);
        int intervalTicks = parseIntSafe(meta[2], CamSequencerData.DEFAULT_INTERVAL_TICKS);
        PlaybackMode mode = PlaybackMode.byName(meta[3]);
        ScrubMode scrub = meta.length >= 5 ? ScrubMode.byName(meta[4]) : ScrubMode.NORMALIZED_0_1;

        List<CamTrack> tracks = new ArrayList<>(CamSequencerData.MAX_TRACKS);
        String track0Raw = slot0.substring(hashIdx + 1);
        tracks.add(decodeTrack(track0Raw));
        for (int i = 1; i < Math.min(CamSequencerData.MAX_TRACKS, card.slotCount()); i++) {
            WireValue v = card.valueAt(i);
            tracks.add(v.type() == PortType.STRING ? decodeTrack(v.asString()) : CamTrack.EMPTY);
        }
        return new CamSequencerData(
                CamSequencerData.SCHEMA_VERSION,
                trackCount,
                stepCount,
                intervalTicks,
                mode,
                scrub,
                tracks
        );
    }

    private static CamSequencerData decodeLegacyNumericCard(PunchcardData card) {
        int trackCount = card.isMacro()
                ? Math.max(1, Math.min(CamSequencerData.MAX_TRACKS, card.stepWidth()))
                : Math.max(1, Math.min(CamSequencerData.MAX_TRACKS, card.slotCount()));
        int rawSteps = card.isMacro() ? Math.max(CamSequencerData.MIN_STEPS, card.stepCount()) : CamSequencerData.SIMPLE_STEPS;
        int stepCount = Math.max(CamSequencerData.MIN_STEPS, Math.min(CamSequencerData.MAX_STEPS, rawSteps));
        int interval = card.stepIntervalTicks() > 0
                ? card.stepIntervalTicks()
                : CamSequencerData.DEFAULT_INTERVAL_TICKS;

        CamSequencerData result = new CamSequencerData(
                CamSequencerData.SCHEMA_VERSION,
                trackCount,
                stepCount,
                interval,
                PlaybackMode.LOOP,
                ScrubMode.NORMALIZED_0_1,
                List.of()
        );

        int stepsToRead = card.isMacro() ? Math.min(stepCount, card.stepCount()) : 1;
        for (int ch = 0; ch < trackCount; ch++) {
            for (int st = 0; st < stepsToRead; st++) {
                double val = card.stepValueAt(st, ch).asNumber();
                if (Math.abs(val) > 1e-9) {
                    result = result.paintSpan(ch, st, st, val);
                }
            }
        }
        return result;
    }

    private static String encodeTrack(CamTrack track) {
        StringBuilder sb = new StringBuilder();
        sb.append(track.interpolation() == TrackInterpolation.LINEAR ? 'L' : 'S');
        sb.append('|');
        sb.append(sanitizeDelimiter(track.name()));
        sb.append('|');
        List<CamSpan> spans = track.spans();
        for (int i = 0; i < spans.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            CamSpan sp = spans.get(i);
            sb.append(sp.startStep());
            if (sp.endStep() != sp.startStep()) {
                sb.append('-').append(sp.endStep());
            }
            if (Math.abs(sp.value() - 1.0) > 1e-9) {
                sb.append('=').append(formatCompactNumber(sp.value()));
            }
        }
        return sb.toString();
    }

    private static CamTrack decodeTrack(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return CamTrack.EMPTY;
        }
        String[] parts = encoded.split("\\|", -1);
        TrackInterpolation interp = (parts.length > 0 && "L".equalsIgnoreCase(parts[0].trim()))
                ? TrackInterpolation.LINEAR
                : TrackInterpolation.STEP;
        String name = parts.length > 1 ? parts[1] : "";
        String spansRaw = parts.length > 2 ? parts[2] : "";
        List<CamSpan> spans = new ArrayList<>();
        if (!spansRaw.isEmpty()) {
            for (String token : spansRaw.split(",")) {
                CamSpan sp = parseSpanToken(token.trim());
                if (sp != null) {
                    spans.add(sp);
                }
            }
        }
        return new CamTrack(name, interp, spans);
    }

    private static CamSpan parseSpanToken(String token) {
        if (token.isEmpty()) {
            return null;
        }
        double value = 1.0;
        String rangePart = token;
        int eqIdx = token.indexOf('=');
        if (eqIdx >= 0) {
            rangePart = token.substring(0, eqIdx);
            value = parseDoubleSafe(token.substring(eqIdx + 1), 1.0);
        }
        int dashIdx = rangePart.indexOf('-');
        int start;
        int end;
        if (dashIdx >= 0) {
            start = parseIntSafe(rangePart.substring(0, dashIdx), -1);
            end = parseIntSafe(rangePart.substring(dashIdx + 1), -1);
        } else {
            start = parseIntSafe(rangePart, -1);
            end = start;
        }
        if (start < 0 || end < 0) {
            return null;
        }
        return new CamSpan(start, end, value);
    }

    private static String sanitizeDelimiter(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw.replace('|', ' ').replace('#', ' ').trim();
    }

    private static String formatCompactNumber(double v) {
        if (!Double.isFinite(v)) {
            return "0";
        }
        if (Math.abs(v - Math.rint(v)) <= 1e-9 && Math.abs(v) < 1e12) {
            return Long.toString(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static int parseIntSafe(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException ignored) {
            return def;
        }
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

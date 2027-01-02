package com.exotria.createbrasswire.core.sequencer;

import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamSpan;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamTrack;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackKind;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java 1-click Brass Punchcard & single-wire {@code ProgramIn} codec for {@link CamSequencerData}.
 *
 * <p>Exports full {@code 8 × 32} timelines losslessly into a {@link PunchcardData.CardKind#MACRO}
 * card using compact {@code CAM1} / {@code CAM2} track strings packed into slots {@code 0..trackCount-1}
 * (fitting within both 8-slot standard Brass Punchcards and 32-slot High-Density Punchcards).
 * Also supports single-string encoding ({@link #encodeSingleString} / {@link #decodeSingleString})
 * for live hot-swapping over the {@code [Adv] ProgramIn (String)} wire.
 */
public final class CamSequencerPunchcardCodec {

    public static final String MAGIC_PREFIX = "CAM1|";
    public static final String MAGIC_PREFIX_V2 = "CAM2|";
    private static final String SINGLE_WIRE_TRACK_SEP = "\n";

    private CamSequencerPunchcardCodec() {}

    /** Exports {@code data} into a stamped {@link PunchcardData.CardKind#MACRO} punchcard. */
    public static PunchcardData exportToPunchcard(CamSequencerData data, String cardName, int stripeRgb) {
        CamSequencerData safe = data == null ? CamSequencerData.emptyDefault() : data;
        String finalName = (cardName == null || cardName.isBlank()) ? "Cam Sequence" : cardName;
        int tracks = safe.trackCount();
        boolean v2 = needsV2Encoding(safe);
        List<WireValue> slots = new ArrayList<>(tracks);

        for (int i = 0; i < tracks; i++) {
            String trackBody = encodeTrack(safe.track(i), v2);
            if (i == 0) {
                slots.add(WireValue.ofString(encodeHeader(safe, v2) + trackBody));
            } else {
                slots.add(WireValue.ofString(trackBody));
            }
        }
        return PunchcardData.macro(finalName, stripeRgb, slots, tracks, safe.intervalTicks());
    }

    /** Encodes a full timeline into a single compact string suitable for {@code [Adv] ProgramIn (String)}. */
    public static String encodeSingleString(CamSequencerData data) {
        CamSequencerData safe = data == null ? CamSequencerData.emptyDefault() : data;
        boolean v2 = needsV2Encoding(safe);
        StringBuilder sb = new StringBuilder();
        sb.append(encodeHeader(safe, v2));
        for (int i = 0; i < safe.trackCount(); i++) {
            if (i > 0) {
                sb.append(SINGLE_WIRE_TRACK_SEP);
            }
            sb.append(encodeTrack(safe.track(i), v2));
        }
        return sb.toString();
    }

    /** Decodes a single-string {@code ProgramIn} payload ({@code CAM1|} or {@code CAM2|}), or {@code null}. */
    public static CamSequencerData decodeSingleString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        boolean v2 = trimmed.startsWith(MAGIC_PREFIX_V2);
        boolean v1 = trimmed.startsWith(MAGIC_PREFIX);
        if (!v1 && !v2) {
            return null;
        }
        String[] trackChunks = trimmed.split("\n", -1);
        List<WireValue> fakeSlots = new ArrayList<>(trackChunks.length);
        for (String chunk : trackChunks) {
            fakeSlots.add(WireValue.ofString(chunk));
        }
        return decodeCamTagged(fakeSlots, v2);
    }

    /** Returns {@code true} if {@code card} contains a {@code CAM1}/{@code CAM2}-encoded sequence. */
    public static boolean isCamSequenceCard(PunchcardData card) {
        if (card == null || card.isBlank() || card.values().isEmpty()) {
            return false;
        }
        WireValue first = card.valueAt(0);
        if (first.type() != PortType.STRING) {
            return false;
        }
        String s = first.asString();
        return s.startsWith(MAGIC_PREFIX) || s.startsWith(MAGIC_PREFIX_V2);
    }

    /** Imports a {@link PunchcardData} into a {@link CamSequencerData}, returning {@code null} if invalid. */
    public static CamSequencerData importFromPunchcard(PunchcardData card) {
        if (card == null || card.isBlank() || card.isCorrupted() || card.values().isEmpty()) {
            return null;
        }
        if (isCamSequenceCard(card)) {
            boolean v2 = card.valueAt(0).asString().startsWith(MAGIC_PREFIX_V2);
            return decodeCamTagged(card.values(), v2);
        }
        return decodeLegacyNumericCard(card);
    }

    private static boolean needsV2Encoding(CamSequencerData data) {
        if (data.hasSustainRegion()) {
            return true;
        }
        for (int i = 0; i < data.trackCount(); i++) {
            CamTrack t = data.track(i);
            if (t.kind() != TrackKind.NUMBER || t.interpolation() == TrackInterpolation.SMOOTH) {
                return true;
            }
            for (CamSpan sp : t.spans()) {
                if (sp.isPassThrough() || !sp.textValue().isEmpty()
                        || sp.vecValue().x() != 0.0 || sp.vecValue().y() != 0.0 || sp.vecValue().z() != 0.0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String encodeHeader(CamSequencerData safe, boolean v2) {
        StringBuilder sb = new StringBuilder();
        sb.append(v2 ? MAGIC_PREFIX_V2 : MAGIC_PREFIX)
                .append(safe.trackCount()).append('|')
                .append(safe.stepCount()).append('|')
                .append(safe.intervalTicks()).append('|')
                .append(safe.playbackMode().serializedName()).append('|')
                .append(safe.scrubMode().serializedName());
        if (v2) {
            sb.append('|');
            if (safe.hasSustainRegion()) {
                sb.append(safe.sustainStartStep()).append('-').append(safe.sustainEndStep());
            }
        }
        sb.append('#');
        return sb.toString();
    }

    private static CamSequencerData decodeCamTagged(List<WireValue> values, boolean v2) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        String slot0 = values.get(0).asString();
        String prefix = v2 ? MAGIC_PREFIX_V2 : MAGIC_PREFIX;
        int hashIdx = slot0.indexOf('#');
        if (hashIdx < prefix.length()) {
            return null;
        }
        String headerPart = slot0.substring(prefix.length(), hashIdx);
        String[] meta = headerPart.split("\\|", -1);
        if (meta.length < 4) {
            return null;
        }
        int trackCount = parseIntSafe(meta[0], CamSequencerData.SIMPLE_TRACKS);
        int stepCount = parseIntSafe(meta[1], CamSequencerData.SIMPLE_STEPS);
        int intervalTicks = parseIntSafe(meta[2], CamSequencerData.DEFAULT_INTERVAL_TICKS);
        PlaybackMode mode = PlaybackMode.byName(meta[3]);
        ScrubMode scrub = meta.length >= 5 ? ScrubMode.byName(meta[4]) : ScrubMode.NORMALIZED_0_1;
        int susStart = -1;
        int susEnd = -1;
        if (v2 && meta.length >= 6 && !meta[5].isBlank()) {
            int dash = meta[5].indexOf('-');
            if (dash > 0) {
                susStart = parseIntSafe(meta[5].substring(0, dash), -1);
                susEnd = parseIntSafe(meta[5].substring(dash + 1), -1);
            }
        }

        List<CamTrack> tracks = new ArrayList<>(CamSequencerData.MAX_TRACKS);
        String track0Raw = slot0.substring(hashIdx + 1);
        tracks.add(decodeTrack(track0Raw, v2));
        for (int i = 1; i < Math.min(CamSequencerData.MAX_TRACKS, values.size()); i++) {
            WireValue v = values.get(i);
            tracks.add(v.type() == PortType.STRING ? decodeTrack(v.asString(), v2) : CamTrack.EMPTY);
        }
        return new CamSequencerData(
                CamSequencerData.SCHEMA_VERSION,
                trackCount,
                stepCount,
                intervalTicks,
                mode,
                scrub,
                susStart,
                susEnd,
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

    private static String encodeTrack(CamTrack track, boolean v2) {
        StringBuilder sb = new StringBuilder();
        char interpChar = switch (track.interpolation()) {
            case LINEAR -> 'L';
            case SMOOTH -> 'E';
            case STEP -> 'S';
        };
        sb.append(interpChar);
        if (v2) {
            sb.append(track.kind().badge());
        }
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
            if (sp.isPassThrough()) {
                sb.append("=@").append(sp.passInput() + 1);
            } else if (v2 && track.kind() == TrackKind.STRING) {
                sb.append("=$").append(escapeSpanText(sp.textValue()));
            } else if (v2 && track.kind() == TrackKind.VEC3) {
                sb.append("=(")
                        .append(formatCompactNumber(sp.vecValue().x())).append(';')
                        .append(formatCompactNumber(sp.vecValue().y())).append(';')
                        .append(formatCompactNumber(sp.vecValue().z())).append(')');
            } else if (Math.abs(sp.value() - 1.0) > 1e-9) {
                sb.append('=').append(formatCompactNumber(sp.value()));
            }
        }
        return sb.toString();
    }

    private static CamTrack decodeTrack(String encoded, boolean v2) {
        if (encoded == null || encoded.isEmpty()) {
            return CamTrack.EMPTY;
        }
        String[] parts = encoded.split("\\|", -1);
        String flags = parts.length > 0 ? parts[0].trim().toUpperCase(Locale.ROOT) : "S";
        TrackInterpolation interp = TrackInterpolation.STEP;
        if (!flags.isEmpty()) {
            interp = switch (flags.charAt(0)) {
                case 'L' -> TrackInterpolation.LINEAR;
                case 'E' -> TrackInterpolation.SMOOTH;
                default -> TrackInterpolation.STEP;
            };
        }
        TrackKind kind = (v2 && flags.length() >= 2)
                ? TrackKind.byName(flags.substring(1, 2))
                : TrackKind.NUMBER;

        String name = parts.length > 1 ? parts[1] : "";
        String spansRaw = parts.length > 2 ? parts[2] : "";
        List<CamSpan> spans = new ArrayList<>();
        if (!spansRaw.isEmpty()) {
            for (String token : spansRaw.split(",")) {
                CamSpan sp = parseSpanToken(token.trim(), kind);
                if (sp != null) {
                    spans.add(sp);
                }
            }
        }
        return new CamTrack(name, interp, kind, spans);
    }

    private static CamSpan parseSpanToken(String token, TrackKind kind) {
        if (token.isEmpty()) {
            return null;
        }
        String rangePart = token;
        String valPart = null;
        int eqIdx = token.indexOf('=');
        if (eqIdx >= 0) {
            rangePart = token.substring(0, eqIdx);
            valPart = token.substring(eqIdx + 1);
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
        if (valPart == null) {
            return new CamSpan(start, end, 1.0);
        }
        if (valPart.startsWith("@") && valPart.length() >= 2) {
            int ch = parseIntSafe(valPart.substring(1), 1) - 1;
            return CamSpan.ofPassThrough(start, end, ch);
        }
        if (valPart.startsWith("$") || kind == TrackKind.STRING) {
            String raw = valPart.startsWith("$") ? valPart.substring(1) : valPart;
            return CamSpan.ofString(start, end, unescapeSpanText(raw));
        }
        if (valPart.startsWith("(") && valPart.endsWith(")")) {
            String inner = valPart.substring(1, valPart.length() - 1);
            String[] coords = inner.split(";");
            double x = coords.length > 0 ? parseDoubleSafe(coords[0], 0.0) : 0.0;
            double y = coords.length > 1 ? parseDoubleSafe(coords[1], 0.0) : 0.0;
            double z = coords.length > 2 ? parseDoubleSafe(coords[2], 0.0) : 0.0;
            return CamSpan.ofVec3(start, end, new Vec3d(x, y, z));
        }
        return new CamSpan(start, end, parseDoubleSafe(valPart, 1.0));
    }

    private static String escapeSpanText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw.replace("%", "%25")
                .replace(",", "%2C")
                .replace("|", "%7C")
                .replace("#", "%23")
                .replace("\n", "%0A");
    }

    private static String unescapeSpanText(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        return encoded.replace("%0A", "\n")
                .replace("%23", "#")
                .replace("%7C", "|")
                .replace("%2C", ",")
                .replace("%25", "%");
    }

    private static String sanitizeDelimiter(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw.replace('|', ' ').replace('#', ' ').replace('\n', ' ').trim();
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

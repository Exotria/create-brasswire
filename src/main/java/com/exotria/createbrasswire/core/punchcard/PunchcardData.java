package com.exotria.createbrasswire.core.punchcard;

import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java immutable payload stored on Brass Punchcards (standard 8-slot and Tier 3 32-slot
 * High-Density / Macro cards).
 *
 * <p>No {@code net.minecraft.*} imports so all validation, corruption math, macro step indexing,
 * and hole-pattern hashing remain headlessly unit-testable.
 */
public record PunchcardData(
        int schemaVersion,
        CardKind kind,
        String cardName,
        int stripeColorRgb,
        List<WireValue> values,
        int stepWidth,
        int stepIntervalTicks,
        CorruptionMode corruptionMode,
        double corruptionSeed
) {
    public static final int SCHEMA_VERSION = 1;
    public static final int STANDARD_MAX_SLOTS = 8;
    public static final int HIGH_DENSITY_MAX_SLOTS = 32;
    public static final int MAX_NAME_LEN = 32;
    public static final int MAX_STEP_INTERVAL_TICKS = 1200;
    public static final int DEFAULT_STRIPE_RGB = 0xD97706;

    public static final PunchcardData BLANK = new PunchcardData(
            SCHEMA_VERSION,
            CardKind.BLANK,
            "",
            DEFAULT_STRIPE_RGB,
            List.of(),
            4,
            0,
            CorruptionMode.OFFSET,
            0.0
    );

    public enum CardKind {
        BLANK("blank"),
        PUNCHED("punched"),
        CORRUPTED("corrupted"),
        MACRO("macro");

        private final String serializedName;

        CardKind(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static CardKind byName(String name) {
            if (name == null || name.isBlank()) {
                return BLANK;
            }
            for (CardKind k : values()) {
                if (k.serializedName.equalsIgnoreCase(name)) {
                    return k;
                }
            }
            return BLANK;
        }
    }

    public enum CorruptionMode {
        OFFSET("offset"),
        SCALE("scale");

        private final String serializedName;

        CorruptionMode(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static CorruptionMode byName(String name) {
            if (name == null || name.isBlank()) {
                return OFFSET;
            }
            for (CorruptionMode m : values()) {
                if (m.serializedName.equalsIgnoreCase(name)) {
                    return m;
                }
            }
            return OFFSET;
        }
    }

    public PunchcardData {
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
        kind = kind == null ? CardKind.BLANK : kind;
        cardName = clampName(cardName);
        stripeColorRgb = stripeColorRgb & 0xFFFFFF;
        if (values == null || values.isEmpty()) {
            values = List.of();
        } else {
            List<WireValue> copy = new ArrayList<>(Math.min(values.size(), HIGH_DENSITY_MAX_SLOTS));
            for (int i = 0; i < Math.min(values.size(), HIGH_DENSITY_MAX_SLOTS); i++) {
                WireValue v = values.get(i);
                copy.add(v == null ? WireValue.ZERO : v);
            }
            values = Collections.unmodifiableList(copy);
        }
        stepWidth = Math.max(1, Math.min(STANDARD_MAX_SLOTS, stepWidth));
        stepIntervalTicks = Math.max(0, Math.min(MAX_STEP_INTERVAL_TICKS, stepIntervalTicks));
        corruptionMode = corruptionMode == null ? CorruptionMode.OFFSET : corruptionMode;
        corruptionSeed = Double.isFinite(corruptionSeed) ? corruptionSeed : 0.0;
    }

    public static String clampName(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.length() > MAX_NAME_LEN ? trimmed.substring(0, MAX_NAME_LEN) : trimmed;
    }

    public static PunchcardData punched(String name, int stripeRgb, List<WireValue> values) {
        return new PunchcardData(SCHEMA_VERSION, CardKind.PUNCHED, name, stripeRgb, values, 4, 0, CorruptionMode.OFFSET, 0.0);
    }

    public static PunchcardData corrupted(String name, int stripeRgb, double secretValue, CorruptionMode mode, double seed) {
        return new PunchcardData(
                SCHEMA_VERSION,
                CardKind.CORRUPTED,
                name,
                stripeRgb,
                List.of(WireValue.ofNumber(secretValue)),
                1,
                0,
                mode == null ? CorruptionMode.OFFSET : mode,
                seed
        );
    }

    public static PunchcardData macro(String name, int stripeRgb, List<WireValue> values, int stepWidth, int stepIntervalTicks) {
        return new PunchcardData(
                SCHEMA_VERSION,
                CardKind.MACRO,
                name,
                stripeRgb,
                values,
                stepWidth,
                stepIntervalTicks,
                CorruptionMode.OFFSET,
                0.0
        );
    }

    public boolean isBlank() {
        return kind == CardKind.BLANK;
    }

    public boolean isPunched() {
        return kind == CardKind.PUNCHED;
    }

    public boolean isCorrupted() {
        return kind == CardKind.CORRUPTED;
    }

    public boolean isMacro() {
        return kind == CardKind.MACRO;
    }

    public boolean isStampedRom() {
        return kind == CardKind.PUNCHED || kind == CardKind.MACRO;
    }

    public int slotCount() {
        return values.size();
    }

    public int stepCount() {
        if (!isMacro() || values.isEmpty()) {
            return isBlank() ? 0 : 1;
        }
        return (values.size() + stepWidth - 1) / stepWidth;
    }

    public WireValue valueAt(int index) {
        if (index < 0 || index >= values.size()) {
            return WireValue.ZERO;
        }
        return values.get(index);
    }

    public WireValue stepValueAt(int stepIndex, int channelIndex) {
        if (!isMacro()) {
            return valueAt(channelIndex);
        }
        if (channelIndex < 0 || channelIndex >= stepWidth) {
            return WireValue.ZERO;
        }
        int steps = stepCount();
        if (steps <= 0) {
            return WireValue.ZERO;
        }
        int wrapped = Math.floorMod(stepIndex, steps);
        return valueAt(wrapped * stepWidth + channelIndex);
    }

    /** Deterministic 16-bit hole-pattern mask derived from the card name and punched values. */
    public int holePatternHash() {
        if (isBlank()) {
            return 0;
        }
        int h = 0x811C9DC5;
        for (int i = 0; i < cardName.length(); i++) {
            h ^= cardName.charAt(i);
            h *= 0x01000193;
        }
        for (WireValue v : values) {
            String s = v.formatCompact();
            h ^= v.type().ordinal() + 1;
            h *= 0x01000193;
            for (int i = 0; i < s.length(); i++) {
                h ^= s.charAt(i);
                h *= 0x01000193;
            }
        }
        h ^= kind.ordinal() * 31;
        int mask = (h ^ (h >>> 16)) & 0xFFFF;
        return mask == 0 ? 0x5A3C : mask;
    }

    public PunchcardData withStripeColor(int rgb) {
        return new PunchcardData(schemaVersion, kind, cardName, rgb, values, stepWidth, stepIntervalTicks, corruptionMode, corruptionSeed);
    }

    public PunchcardData withName(String name) {
        return new PunchcardData(schemaVersion, kind, name, stripeColorRgb, values, stepWidth, stepIntervalTicks, corruptionMode, corruptionSeed);
    }

    /** Returns a clean Blank card preserving only the dye stripe color (used by Ultrasonic Bath wiping). */
    public PunchcardData wipedToBlank() {
        return new PunchcardData(SCHEMA_VERSION, CardKind.BLANK, "", stripeColorRgb, List.of(), 4, 0, CorruptionMode.OFFSET, 0.0);
    }

    @Override
    public String toString() {
        return "PunchcardData{kind=" + kind + ", name='" + cardName + "', slots=" + values.size() + "}";
    }

    public boolean sameContent(PunchcardData other) {
        return other != null
                && kind == other.kind
                && stripeColorRgb == other.stripeColorRgb
                && Objects.equals(cardName, other.cardName)
                && Objects.equals(values, other.values)
                && stepWidth == other.stepWidth
                && stepIntervalTicks == other.stepIntervalTicks
                && corruptionMode == other.corruptionMode
                && Double.compare(corruptionSeed, other.corruptionSeed) == 0;
    }
}

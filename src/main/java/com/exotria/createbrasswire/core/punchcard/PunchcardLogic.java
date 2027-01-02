package com.exotria.createbrasswire.core.punchcard;

import com.exotria.createbrasswire.core.punchcard.PunchcardData.CorruptionMode;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;
import java.util.Locale;

/**
 * Pure-Java helper logic for Brass Punchcard stamping validation, corrupted card signal
 * scrambling, typed value parsing, compact hole-pattern formatting, and Macro step advancement.
 */
public final class PunchcardLogic {

    public record CorruptedSample(double rawSignal, double driftKey, double multiplier, double expectedDecoded) {}

    private PunchcardLogic() {}

    /**
     * Generates deterministic drifting scrambling outputs for a {@link PunchcardData.CardKind#CORRUPTED}
     * card so players can recover the secret value by wiring {@code Subtract(RawSignal, DriftKey)}
     * (OFFSET mode) or {@code Divide(RawSignal, Multiplier)} (SCALE mode).
     */
    public static CorruptedSample sampleCorrupted(PunchcardData card, long worldTime) {
        if (card == null || !card.isCorrupted()) {
            return new CorruptedSample(0.0, 0.0, 1.0, 0.0);
        }
        double secret = card.valueAt(0).asNumber();
        double phase = worldTime * 0.05 + card.corruptionSeed();
        if (card.corruptionMode() == CorruptionMode.SCALE) {
            double multiplier = round2(2.0 + 0.5 * Math.sin(phase));
            if (Math.abs(multiplier) < 0.05) {
                multiplier = 1.0;
            }
            return new CorruptedSample(secret * multiplier, 0.0, multiplier, secret);
        } else {
            double driftKey = round2(12.0 * Math.sin(phase) + 25.0);
            return new CorruptedSample(secret + driftKey, driftKey, 1.0, secret);
        }
    }

    /**
     * Returns {@code true} only when stamping is legal: card must currently be BLANK and the new
     * value list must contain {@code 1..maxSlots} entries (punched cards are immutable ROM).
     */
    public static boolean validateStamp(PunchcardData currentCard, List<WireValue> newValues, int maxSlots) {
        if (currentCard == null || !currentCard.isBlank()) {
            return false;
        }
        if (newValues == null || newValues.isEmpty()) {
            return false;
        }
        int cap = Math.max(1, Math.min(PunchcardData.HIGH_DENSITY_MAX_SLOTS, maxSlots));
        return newValues.size() <= cap;
    }

    /**
     * Parses a user-entered string into a typed {@link WireValue} safely without throwing.
     * Supports {@code number}, {@code string}, {@code vec3}, and {@code item_filter}.
     */
    public static WireValue parseTypedInput(String typeTag, String text) {
        String tag = typeTag == null ? "number" : typeTag.trim().toLowerCase(Locale.ROOT);
        String clean = text == null ? "" : text.trim();
        return switch (tag) {
            case "string", "str" -> WireValue.ofString(clean);
            case "vec3", "vector" -> parseVec3(clean);
            case "item_filter", "filter" -> WireValue.ofItemFilter(MatchSpec.parse(clean));
            default -> {
                if (clean.isEmpty()) {
                    yield WireValue.ZERO;
                }
                try {
                    yield WireValue.ofNumber(Double.parseDouble(clean));
                } catch (NumberFormatException ignored) {
                    yield WireValue.ZERO;
                }
            }
        };
    }

    private static WireValue parseVec3(String text) {
        if (text.isEmpty()) {
            return WireValue.ZERO_VECTOR;
        }
        String[] parts = text.replace("(", "").replace(")", "").split("[,\\s]+");
        double x = parseDoubleSafe(parts.length > 0 ? parts[0] : "0");
        double y = parseDoubleSafe(parts.length > 1 ? parts[1] : "0");
        double z = parseDoubleSafe(parts.length > 2 ? parts[2] : "0");
        return WireValue.ofVector(new Vec3d(x, y, z));
    }

    private static double parseDoubleSafe(String s) {
        try {
            double v = Double.parseDouble(s.trim());
            return Double.isFinite(v) ? v : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    /** Maps a {@link WireValue} type back to the compact UI type tag string. */
    public static String typeTagOf(WireValue v) {
        if (v == null) {
            return "number";
        }
        PortType t = v.type();
        return switch (t) {
            case STRING -> "string";
            case VECTOR -> "vec3";
            case ITEM_FILTER -> "item_filter";
            default -> "number";
        };
    }

    /** Formats a single slot value concisely for tooltips and the Card Deck screen. */
    public static String formatSlotCompact(WireValue v) {
        if (v == null) {
            return "0";
        }
        return switch (v.type()) {
            case STRING -> "\"" + v.asString() + "\"";
            case VECTOR -> {
                Vec3d vec = v.asVector();
                yield String.format(Locale.ROOT, "(%.1f, %.1f, %.1f)", vec.x(), vec.y(), vec.z());
            }
            case ITEM_FILTER -> v.asItemFilter().formatCompact();
            default -> v.formatCompact();
        };
    }

    /** Formats an ASCII 4×2 hole-pattern glyph strip representing the card's deterministic hash. */
    public static String formatHolePatternAscii(int hash16) {
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 8; i++) {
            sb.append(((hash16 >> i) & 1) != 0 ? '●' : '○');
            if (i == 3) {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    /**
     * Computes the next Macro step index given a manual rising edge or timed auto-run trigger.
     */
    public static int computeNextMacroStep(
            int currentStep,
            int stepCount,
            boolean risingEdgeStep,
            boolean autoRun,
            int stepIntervalTicks,
            int ticksSinceStep
    ) {
        if (stepCount <= 1) {
            return 0;
        }
        int wrapped = Math.floorMod(currentStep, stepCount);
        if (risingEdgeStep) {
            return (wrapped + 1) % stepCount;
        }
        if (autoRun && stepIntervalTicks > 0 && ticksSinceStep >= stepIntervalTicks) {
            return (wrapped + 1) % stepCount;
        }
        return wrapped;
    }

    private static double round2(double v) {
        return Math.rint(v * 100.0) / 100.0;
    }
}

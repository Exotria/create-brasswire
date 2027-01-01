package com.exotria.createbrasswire.core.analog;

import com.exotria.createbrasswire.core.value.WireValue;

/**
 * Pure-Java entry-buffer, parsing, and PIN verification logic for the 3x3 {@code Rotary Keypad} chip.
 */
public final class KeypadLogic {

    public static final int MAX_ENTRY_LEN = 12;
    public static final int MAX_PIN_LEN = 8;
    public static final int DEFAULT_PULSE_TICKS = 10;
    public static final int MAX_PULSE_TICKS = 200;

    private KeypadLogic() {}

    public enum KeyAction {
        DIGIT,
        DECIMAL,
        SIGN_TOGGLE,
        BACKSPACE,
        CLEAR
    }

    public record SubmitOutcome(
            boolean valid,
            double numericValue,
            boolean codeMatch,
            boolean codeFail
    ) {}

    public static int sanitizePulseTicks(int raw) {
        return Math.max(1, Math.min(MAX_PULSE_TICKS, raw));
    }

    /** Strips non-digit characters and bounds PIN length to {@link #MAX_PIN_LEN}. */
    public static String sanitizePinCode(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(MAX_PIN_LEN);
        for (int i = 0; i < raw.length() && sb.length() < MAX_PIN_LEN; i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Sanitizes a submitted entry string (digits only in PIN mode; signed decimal in Numeric mode). */
    public static String sanitizeEntry(String raw, boolean pinMode) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (pinMode) {
            return sanitizePinCode(raw);
        }
        StringBuilder sb = new StringBuilder(MAX_ENTRY_LEN);
        boolean seenDot = false;
        for (int i = 0; i < raw.length() && sb.length() < MAX_ENTRY_LEN; i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            } else if (c == '-' && sb.isEmpty()) {
                sb.append(c);
            } else if (c == '.' && !seenDot) {
                seenDot = true;
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Applies a single keypad button press to the working entry buffer. */
    public static String applyKey(String current, KeyAction action, char digitChar, boolean pinMode) {
        String buf = sanitizeEntry(current, pinMode);
        int maxLen = pinMode ? MAX_PIN_LEN : MAX_ENTRY_LEN;
        return switch (action) {
            case CLEAR -> "";
            case BACKSPACE -> buf.isEmpty() ? "" : buf.substring(0, buf.length() - 1);
            case DIGIT -> {
                if (digitChar < '0' || digitChar > '9' || buf.length() >= maxLen) {
                    yield buf;
                }
                if (!pinMode && "0".equals(buf)) {
                    yield Character.toString(digitChar);
                }
                if (!pinMode && "-0".equals(buf)) {
                    yield "-" + digitChar;
                }
                yield buf + digitChar;
            }
            case DECIMAL -> {
                if (pinMode || buf.indexOf('.') >= 0 || buf.length() >= maxLen) {
                    yield buf;
                }
                if (buf.isEmpty() || "-".equals(buf)) {
                    yield buf + "0.";
                }
                yield buf + ".";
            }
            case SIGN_TOGGLE -> {
                if (pinMode) {
                    yield buf;
                }
                if (buf.startsWith("-")) {
                    yield buf.substring(1);
                }
                if (buf.length() >= maxLen) {
                    yield buf;
                }
                yield "-" + buf;
            }
        };
    }

    /** Evaluates a submitted entry against either Numeric mode or PIN Lock mode. */
    public static SubmitOutcome evaluateSubmit(String rawEntry, boolean pinMode, String storedPin) {
        String entry = sanitizeEntry(rawEntry, pinMode);
        if (pinMode) {
            String expected = sanitizePinCode(storedPin);
            if (entry.isEmpty()) {
                return new SubmitOutcome(false, 0.0, false, false);
            }
            boolean match = !expected.isEmpty() && expected.equals(entry);
            return new SubmitOutcome(true, 0.0, match, !match);
        }
        if (entry.isEmpty() || "-".equals(entry) || ".".equals(entry) || "-.".equals(entry)) {
            return new SubmitOutcome(false, 0.0, false, false);
        }
        try {
            double parsed = Double.parseDouble(entry);
            if (!Double.isFinite(parsed)) {
                return new SubmitOutcome(false, 0.0, false, false);
            }
            double clean = WireValue.sanitize(parsed);
            if (clean == 0.0) {
                clean = 0.0; // normalize -0.0
            }
            return new SubmitOutcome(true, clean, false, false);
        } catch (NumberFormatException ignored) {
            return new SubmitOutcome(false, 0.0, false, false);
        }
    }

    /** Formats the live keypad CRT buffer, masking digits when configured in PIN mode. */
    public static String formatDisplayBuffer(String buffer, boolean pinMode, boolean hideDigits) {
        if (buffer == null || buffer.isEmpty()) {
            return pinMode ? "----" : "0";
        }
        if (pinMode && hideDigits) {
            return "\u2022".repeat(buffer.length());
        }
        return buffer;
    }
}

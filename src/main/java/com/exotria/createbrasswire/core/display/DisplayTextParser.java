package com.exotria.createbrasswire.core.display;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Pure-Java parser extracting numeric telemetry from Create Display Link text lines
 * via either auto-token scanning (default) or an optional bounded regex capture group.
 */
public final class DisplayTextParser {

    public static final int MAX_REGEX_LENGTH = 128;
    private static final Pattern NUMBER_TOKEN = Pattern.compile("[+-]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?");

    public record ParseResult(double number, boolean valid) {
        public static final ParseResult INVALID = new ParseResult(0.0, false);
    }

    private DisplayTextParser() {}

    /**
     * Parses a number from {@code rawText}.
     *
     * @param rawText    incoming display text
     * @param tokenIndex 0-based index of the numeric token to extract when {@code customRegex} is blank
     * @param customRegex optional regex (uses group 1 if present, else group 0); blank falls back to token scan
     */
    public static ParseResult parse(String rawText, int tokenIndex, String customRegex) {
        if (rawText == null || rawText.isBlank()) {
            return ParseResult.INVALID;
        }
        String trimmedRegex = customRegex == null ? "" : customRegex.trim();
        if (!trimmedRegex.isEmpty()) {
            if (trimmedRegex.length() > MAX_REGEX_LENGTH) {
                return ParseResult.INVALID;
            }
            try {
                Pattern pattern = Pattern.compile(trimmedRegex);
                Matcher matcher = pattern.matcher(rawText);
                if (!matcher.find()) {
                    return ParseResult.INVALID;
                }
                String captured = matcher.groupCount() >= 1 ? matcher.group(1) : matcher.group(0);
                return parseCleanNumber(captured);
            } catch (PatternSyntaxException | IllegalStateException ignored) {
                return ParseResult.INVALID;
            }
        }

        Matcher m = NUMBER_TOKEN.matcher(rawText);
        List<String> tokens = new ArrayList<>();
        while (m.find()) {
            tokens.add(m.group());
        }
        if (tokens.isEmpty()) {
            return ParseResult.INVALID;
        }
        int idx = Math.max(0, Math.min(tokens.size() - 1, tokenIndex));
        return parseCleanNumber(tokens.get(idx));
    }

    private static ParseResult parseCleanNumber(String token) {
        if (token == null || token.isBlank()) {
            return ParseResult.INVALID;
        }
        try {
            String normalized = token.trim().replace(",", "");
            double val = Double.parseDouble(normalized);
            if (!Double.isFinite(val)) {
                return ParseResult.INVALID;
            }
            return new ParseResult(val, true);
        } catch (NumberFormatException ignored) {
            return ParseResult.INVALID;
        }
    }
}

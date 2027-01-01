package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java rich string template formatter for the {@code format} gate (Create Flap Display Boards,
 * custom telemetry strings, and log lines).
 *
 * <p>Supports placeholders {@code {0}}, {@code {1}}, {@code {2}}, {@code {3}} with optional format
 * specifiers after {@code :}:
 * <ul>
 *   <li>{@code {0:0.1f}} / {@code {0:.2f}} / {@code {0:+0.1f}} — fixed-decimal numbers (optional {@code +} sign and zero-pad width)</li>
 *   <li>{@code {0:d}} / {@code {0:03d}} — rounded integers (optional zero-pad width, e.g. compass headings)</li>
 *   <li>{@code {0:%}} / {@code {0:0.1%}} — percentage ({@code 0.753} → {@code 75.3%})</li>
 *   <li>{@code {0:x}} / {@code {0:X}} / {@code {0:06X}} — hexadecimal</li>
 *   <li>{@code {0:vec}} / {@code {0:vec1}} / {@code {0:vec2}} — formatted {@code (x, y, z)} vector</li>
 *   <li>{@code {0:upper}} / {@code {0:lower}} — string case transform</li>
 *   <li>{@code {{}} and {@code }}}} — literal brace escapes</li>
 * </ul>
 * Malformed specifiers never throw; they safely fall back to the default string representation.
 */
public final class RichStringFormatter {

    public record Preset(String name, String template) {}

    /** Curated 1-click example templates for the Format Gate config UI help popover. */
    public static final List<Preset> PRESETS = List.of(
            new Preset("Flight HUD", "ALT: {0:0.1f}m | SPD: {1:0.0f}"),
            new Preset("Heading", "HDG {0:03d} | VS {1:+0.1f}"),
            new Preset("Fuel %", "FUEL: {0:0.1%} ({1:0.0f}s)"),
            new Preset("Coords", "POS {0:vec1}"),
            new Preset("Hex Mask", "FAULT 0x{0:04X}")
    );

    private static final Pattern FLOAT_SPEC = Pattern.compile("^([+]?)(\\d*)\\.?(\\d+)?f$");
    private static final Pattern INT_SPEC = Pattern.compile("^([+]?)(0?)(\\d*)d$");
    private static final Pattern PCT_SPEC = Pattern.compile("^([+]?)\\d*(?:\\.(\\d+))?%$");
    private static final Pattern HEX_SPEC = Pattern.compile("^(0?)(\\d*)([xX])$");

    private RichStringFormatter() {}

    public static String format(String template, WireValue... args) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(template.length() + 16);
        int i = 0;
        int n = template.length();
        while (i < n) {
            char ch = template.charAt(i);
            if (ch == '{') {
                if (i + 1 < n && template.charAt(i + 1) == '{') {
                    out.append('{');
                    i += 2;
                    continue;
                }
                int close = template.indexOf('}', i + 1);
                if (close < 0) {
                    out.append(template.substring(i));
                    break;
                }
                String token = template.substring(i + 1, close);
                String formatted = formatToken(token, args);
                if (formatted != null) {
                    out.append(formatted);
                } else {
                    out.append('{').append(token).append('}');
                }
                i = close + 1;
                continue;
            }
            if (ch == '}' && i + 1 < n && template.charAt(i + 1) == '}') {
                out.append('}');
                i += 2;
                continue;
            }
            out.append(ch);
            i++;
        }
        return out.toString();
    }

    private static String formatToken(String token, WireValue[] args) {
        if (token.isEmpty()) {
            return null;
        }
        int colon = token.indexOf(':');
        String idxPart = colon < 0 ? token : token.substring(0, colon);
        String spec = colon < 0 ? "" : token.substring(colon + 1).trim();

        int idx;
        try {
            idx = Integer.parseInt(idxPart.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        if (idx < 0 || args == null || idx >= args.length) {
            return null;
        }
        WireValue val = args[idx] == null ? WireValue.ZERO : args[idx];
        if (spec.isEmpty()) {
            return val.asString();
        }
        return applySpec(val, spec);
    }

    private static String applySpec(WireValue val, String spec) {
        String lower = spec.toLowerCase(Locale.ROOT);
        if (lower.equals("upper")) {
            return val.asString().toUpperCase(Locale.ROOT);
        }
        if (lower.equals("lower")) {
            return val.asString().toLowerCase(Locale.ROOT);
        }
        if (lower.startsWith("vec")) {
            int decimals = 1;
            if (lower.length() > 3) {
                try {
                    decimals = Math.max(0, Math.min(6, Integer.parseInt(lower.substring(3))));
                } catch (NumberFormatException ignored) {
                    decimals = 1;
                }
            }
            Vec3d v = val.asVector();
            String fmt = "(%." + decimals + "f, %." + decimals + "f, %." + decimals + "f)";
            return String.format(Locale.ROOT, fmt, v.x(), v.y(), v.z());
        }

        double num = WireValue.sanitize(val.asNumber());

        Matcher fm = FLOAT_SPEC.matcher(spec);
        if (fm.matches()) {
            String plus = fm.group(1);
            String widthStr = fm.group(2);
            String decStr = fm.group(3);
            int dec = decStr == null || decStr.isEmpty() ? 2 : Math.max(0, Math.min(8, Integer.parseInt(decStr)));
            StringBuilder fmt = new StringBuilder("%").append(plus);
            if (!widthStr.isEmpty()) {
                int w = Math.max(0, Math.min(20, Integer.parseInt(widthStr)));
                if (w > 0) {
                    if (widthStr.startsWith("0")) {
                        fmt.append('0');
                    }
                    fmt.append(w);
                }
            }
            fmt.append('.').append(dec).append('f');
            return String.format(Locale.ROOT, fmt.toString(), num);
        }

        Matcher im = INT_SPEC.matcher(spec);
        if (im.matches()) {
            String plus = im.group(1);
            String zero = im.group(2);
            String widthStr = im.group(3);
            StringBuilder fmt = new StringBuilder("%").append(plus);
            if (!widthStr.isEmpty()) {
                int w = Math.max(0, Math.min(20, Integer.parseInt(widthStr)));
                if (w > 0) {
                    fmt.append(zero).append(w);
                }
            }
            fmt.append('d');
            return String.format(Locale.ROOT, fmt.toString(), Math.round(num));
        }

        Matcher pm = PCT_SPEC.matcher(spec);
        if (pm.matches()) {
            String plus = pm.group(1);
            String decStr = pm.group(2);
            int dec = decStr == null || decStr.isEmpty() ? 0 : Math.max(0, Math.min(6, Integer.parseInt(decStr)));
            String fmt = "%" + plus + "." + dec + "f%%";
            return String.format(Locale.ROOT, fmt, num * 100.0);
        }

        Matcher hm = HEX_SPEC.matcher(spec);
        if (hm.matches()) {
            String zero = hm.group(1);
            String widthStr = hm.group(2);
            String verb = hm.group(3);
            StringBuilder fmt = new StringBuilder("%");
            if (!widthStr.isEmpty()) {
                int w = Math.max(0, Math.min(16, Integer.parseInt(widthStr)));
                if (w > 0) {
                    fmt.append(zero).append(w);
                }
            }
            fmt.append(verb);
            long rounded = Math.max(0L, Math.round(num));
            return String.format(Locale.ROOT, fmt.toString(), rounded);
        }

        return val.asString();
    }
}

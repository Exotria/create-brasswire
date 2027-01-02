package com.exotria.createbrasswire.core.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java (zero external dependencies) schemas and JSON parsers for Create: Brasswire's
 * datapack extension registries & NeoForge Data Maps:
 * <ul>
 *   <li><b>Survival Thruster Fluid Fuels</b> ({@code create_brasswire:thruster_fuels})</li>
 *   <li><b>Shipyard Glue Nozzle Fluids</b> ({@code create_brasswire:shipyard_glue_fluids})</li>
 *   <li><b>Automaton Self-Test Bounties</b> ({@code data/brasswire/bounties/*.json})</li>
 *   <li><b>FX Emitter Presets & Allowlists</b> ({@code data/brasswire/fx_presets/*.json})</li>
 * </ul>
 */
public final class BrasswireDataSpecs {

    private BrasswireDataSpecs() {}

    /** NeoForge Fluid Data Map entry tuning a fuel's thrust multiplier and burn rate. */
    public record ThrusterFuelSpec(double thrustMultiplier, double burnMbPerTick, String label) {
        public ThrusterFuelSpec {
            thrustMultiplier = clampFinite(thrustMultiplier, 0.1, 4.0, 1.0);
            burnMbPerTick = clampFinite(burnMbPerTick, 0.05, 50.0, 1.0);
            label = (label == null || label.isBlank()) ? "Fuel" : label.trim();
        }
    }

    /** NeoForge Fluid Data Map entry mapping a fluid/tag to Super Glue or Honey Glue spray rates. */
    public record ShipyardGlueFluidSpec(String glueKind, int mbPerBlock) {
        public ShipyardGlueFluidSpec {
            String k = (glueKind == null) ? "SUPER" : glueKind.trim().toUpperCase(Locale.ROOT);
            glueKind = ("HONEY".equals(k) || "SUPER".equals(k)) ? k : "SUPER";
            mbPerBlock = Math.max(1, Math.min(250, mbPerBlock));
        }

        public boolean isHoneyGlue() {
            return "HONEY".equals(glueKind);
        }
    }

    /** Data-driven Automaton Self-Test Bounty loaded from {@code data/brasswire/bounties/*.json}. */
    public record AutomatonBountySpec(
            String id,
            int tier,
            String title,
            String prompt,
            double targetValue,
            double tolerance
    ) {
        public AutomatonBountySpec {
            id = (id == null || id.isBlank()) ? "unnamed_bounty" : id.trim();
            tier = Math.max(1, Math.min(3, tier));
            title = (title == null || title.isBlank()) ? id : title.trim();
            prompt = (prompt == null) ? "" : prompt.trim();
            targetValue = Double.isFinite(targetValue) ? targetValue : 0.0;
            tolerance = clampFinite(tolerance, 0.001, 1000.0, 0.5);
        }
    }

    /** Data-driven FX Emitter particle preset loaded from {@code data/brasswire/fx_presets/*.json}. */
    public record FxEmitterPresetSpec(
            String id,
            String particleId,
            int defaultCount,
            double defaultSpread,
            double defaultSpeed,
            boolean allowedInSurvival
    ) {
        public FxEmitterPresetSpec {
            id = (id == null || id.isBlank()) ? "spark" : id.trim().toLowerCase(Locale.ROOT);
            particleId = (particleId == null || particleId.isBlank()) ? "minecraft:electric_spark" : particleId.trim();
            defaultCount = Math.max(1, Math.min(32, defaultCount));
            defaultSpread = clampFinite(defaultSpread, 0.0, 4.0, 0.25);
            defaultSpeed = clampFinite(defaultSpeed, 0.0, 2.0, 0.08);
        }
    }

    public record ParsedList<T>(boolean replace, List<T> entries) {}

    /** Parses a {@code data/brasswire/bounties/*.json} document safely; returns parsed list and whether {@code replace=true}. */
    @SuppressWarnings("unchecked")
    public static ParsedList<AutomatonBountySpec> parseBountyJson(String rawJson, List<String> errors) {
        List<AutomatonBountySpec> out = new ArrayList<>();
        if (rawJson == null || rawJson.isBlank()) return new ParsedList<>(false, out);
        try {
            Object root = parseRawJson(rawJson);
            if (!(root instanceof Map<?, ?> obj)) {
                if (errors != null) errors.add("Expected JSON object at root of bounty file");
                return new ParsedList<>(false, out);
            }
            boolean replace = Boolean.TRUE.equals(obj.get("replace"));
            Object arrObj = obj.get("bounties");
            if (arrObj instanceof List<?> arr) {
                for (Object el : arr) {
                    if (!(el instanceof Map<?, ?> b)) continue;
                    String id = str(b, "id", "");
                    if (id.isEmpty()) continue;
                    out.add(new AutomatonBountySpec(
                            id,
                            numInt(b, "tier", 1),
                            str(b, "title", id),
                            str(b, "prompt", ""),
                            numDouble(b, "target", 0.0),
                            numDouble(b, "tolerance", 0.5)
                    ));
                }
            }
            return new ParsedList<>(replace, List.copyOf(out));
        } catch (Exception e) {
            if (errors != null) errors.add("Malformed bounty JSON: " + e.getMessage());
            return new ParsedList<>(false, out);
        }
    }

    /** Parses a {@code data/brasswire/fx_presets/*.json} document safely. */
    public static ParsedList<FxEmitterPresetSpec> parseFxPresetJson(String rawJson, List<String> errors) {
        List<FxEmitterPresetSpec> out = new ArrayList<>();
        if (rawJson == null || rawJson.isBlank()) return new ParsedList<>(false, out);
        try {
            Object root = parseRawJson(rawJson);
            if (!(root instanceof Map<?, ?> obj)) {
                if (errors != null) errors.add("Expected JSON object at root of fx_presets file");
                return new ParsedList<>(false, out);
            }
            boolean replace = Boolean.TRUE.equals(obj.get("replace"));
            Object arrObj = obj.get("presets");
            if (arrObj instanceof List<?> arr) {
                for (Object el : arr) {
                    if (!(el instanceof Map<?, ?> p)) continue;
                    String id = str(p, "id", "");
                    if (id.isEmpty()) continue;
                    boolean allowed = !p.containsKey("allowed_in_survival")
                            || Boolean.TRUE.equals(p.get("allowed_in_survival"));
                    out.add(new FxEmitterPresetSpec(
                            id,
                            str(p, "particle", "minecraft:electric_spark"),
                            numInt(p, "count", 4),
                            numDouble(p, "spread", 0.25),
                            numDouble(p, "speed", 0.08),
                            allowed
                    ));
                }
            }
            return new ParsedList<>(replace, List.copyOf(out));
        } catch (Exception e) {
            if (errors != null) errors.add("Malformed fx_presets JSON: " + e.getMessage());
            return new ParsedList<>(false, out);
        }
    }

    /** Additive merge helper honoring {@code "replace": false} by default (keyed by ID). */
    public static <T> Map<String, T> mergeById(
            Map<String, T> base,
            List<ParsedList<T>> docs,
            java.util.function.Function<T, String> idFn
    ) {
        Map<String, T> merged = new LinkedHashMap<>(base);
        for (ParsedList<T> doc : docs) {
            if (doc.replace()) {
                merged.clear();
            }
            for (T item : doc.entries()) {
                merged.put(idFn.apply(item), item);
            }
        }
        return Map.copyOf(merged);
    }

    /** Zero-dependency strict JSON parser returning {@code Map<String,Object>}, {@code List<Object>}, {@code String}, {@code Double}, {@code Boolean}, or {@code null}. */
    public static Object parseRawJson(String text) {
        if (text == null) throw new IllegalArgumentException("null JSON");
        MiniJson parser = new MiniJson(text);
        Object value = parser.parseValue();
        parser.skipWs();
        if (parser.pos != parser.len) {
            throw new IllegalArgumentException("Trailing characters at index " + parser.pos);
        }
        return value;
    }

    private static final class MiniJson {
        final String s;
        final int len;
        int pos = 0;

        MiniJson(String s) {
            this.s = s;
            this.len = s.length();
        }

        void skipWs() {
            while (pos < len) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++;
                else break;
            }
        }

        Object parseValue() {
            skipWs();
            if (pos >= len) throw new IllegalArgumentException("Unexpected end of JSON");
            char c = s.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> expectLiteral("true", Boolean.TRUE);
                case 'f' -> expectLiteral("false", Boolean.FALSE);
                case 'n' -> expectLiteral("null", null);
                default -> parseNumber();
            };
        }

        Map<String, Object> parseObject() {
            pos++; // '{'
            Map<String, Object> map = new LinkedHashMap<>();
            skipWs();
            if (pos < len && s.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWs();
                if (pos >= len || s.charAt(pos) != '"') {
                    throw new IllegalArgumentException("Expected string key at " + pos);
                }
                String key = parseString();
                skipWs();
                if (pos >= len || s.charAt(pos) != ':') {
                    throw new IllegalArgumentException("Expected ':' at " + pos);
                }
                pos++;
                map.put(key, parseValue());
                skipWs();
                if (pos < len && s.charAt(pos) == ',') {
                    pos++;
                } else if (pos < len && s.charAt(pos) == '}') {
                    pos++;
                    return map;
                } else {
                    throw new IllegalArgumentException("Expected ',' or '}' at " + pos);
                }
            }
        }

        List<Object> parseArray() {
            pos++; // '['
            List<Object> list = new ArrayList<>();
            skipWs();
            if (pos < len && s.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWs();
                if (pos < len && s.charAt(pos) == ',') {
                    pos++;
                } else if (pos < len && s.charAt(pos) == ']') {
                    pos++;
                    return list;
                } else {
                    throw new IllegalArgumentException("Expected ',' or ']' at " + pos);
                }
            }
        }

        String parseString() {
            pos++; // '"'
            StringBuilder sb = new StringBuilder();
            while (pos < len) {
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= len) throw new IllegalArgumentException("Unterminated escape");
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > len) throw new IllegalArgumentException("Bad unicode escape");
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Unknown escape \\" + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        Object expectLiteral(String lit, Object val) {
            if (!s.startsWith(lit, pos)) {
                throw new IllegalArgumentException("Expected " + lit + " at " + pos);
            }
            pos += lit.length();
            return val;
        }

        Double parseNumber() {
            int start = pos;
            if (pos < len && s.charAt(pos) == '-') pos++;
            while (pos < len && Character.isDigit(s.charAt(pos))) pos++;
            if (pos < len && s.charAt(pos) == '.') {
                pos++;
                while (pos < len && Character.isDigit(s.charAt(pos))) pos++;
            }
            if (pos < len && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                pos++;
                if (pos < len && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) pos++;
                while (pos < len && Character.isDigit(s.charAt(pos))) pos++;
            }
            if (pos == start) throw new IllegalArgumentException("Expected number at " + pos);
            return Double.parseDouble(s.substring(start, pos));
        }
    }

    private static double clampFinite(double val, double min, double max, double fallback) {
        if (!Double.isFinite(val)) return fallback;
        return Math.max(min, Math.min(max, val));
    }

    private static String str(Map<?, ?> obj, String key, String def) {
        Object v = obj.get(key);
        return v instanceof String s ? s : def;
    }

    private static int numInt(Map<?, ?> obj, String key, int def) {
        Object v = obj.get(key);
        return v instanceof Number n ? n.intValue() : def;
    }

    private static double numDouble(Map<?, ?> obj, String key, double def) {
        Object v = obj.get(key);
        return v instanceof Number n ? n.doubleValue() : def;
    }
}

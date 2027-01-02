package com.exotria.createbrasswire.core.port;

import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java data-driven Smart Mode anchor override spec, JSON parser, horizontal rotation helper,
 * and priority/specificity lookup engine loaded from {@code data/brasswire/anchors/*.json}.
 *
 * <p>Allows modpacks and built-in rules to pin wires onto static machine housing plates (e.g.,
 * Create's Schematicannon base plate, Mechanical Arm plinth, Deployer rear casing) with zero
 * Minecraft imports so parsing and matching rules run headlessly in JUnit 5.
 */
public final class AnchorOverrideSpec {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_SPECS = 512;
    public static final int MAX_ANCHORS_PER_SPEC = 16;
    public static final int MAX_PROPS_PER_SPEC = 8;

    private static final double NORMAL_MATCH_TOL = 0.045;

    private AnchorOverrideSpec() {
    }

    public enum RailAxis {
        NONE("none"),
        X("x"),
        Y("y"),
        Z("z");

        private final String serialized;

        RailAxis(String serialized) {
            this.serialized = serialized;
        }

        public String serializedName() {
            return serialized;
        }

        public RailAxis rotateCw90() {
            return switch (this) {
                case X -> Z;
                case Z -> X;
                default -> this;
            };
        }

        public static RailAxis byName(String name) {
            if (name != null) {
                for (RailAxis a : values()) {
                    if (a.serialized.equalsIgnoreCase(name) || a.name().equalsIgnoreCase(name)) {
                        return a;
                    }
                }
            }
            return NONE;
        }
    }

    public record AnchorPoint(Vec3d offset, Vec3d normal, RailAxis railAxis, double railHalfSpan) {

        public AnchorPoint {
            Vec3d safeOff = offset == null ? new Vec3d(0.5, 0.5, 0.5) : offset;
            offset = new Vec3d(clamp01(safeOff.x()), clamp01(safeOff.y()), clamp01(safeOff.z()));
            Vec3d safeNorm = normal == null ? new Vec3d(0.0, 1.0, 0.0) : normal.normalize();
            normal = safeNorm.lengthSquared() < 1e-9 ? new Vec3d(0.0, 1.0, 0.0) : safeNorm;
            railAxis = railAxis == null ? RailAxis.NONE : railAxis;
            railHalfSpan = Double.isFinite(railHalfSpan) ? Math.max(0.0, Math.min(0.45, railHalfSpan)) : 0.0;
        }

        /**
         * Rotates this anchor around block center {@code (0.5, y, 0.5)} by {@code steps} clockwise
         * 90° turns looking down {@code -Y} ({@code NORTH=0, EAST=1, SOUTH=2, WEST=3}).
         */
        public AnchorPoint rotateYCw90(int steps) {
            int k = Math.floorMod(steps, 4);
            if (k == 0) {
                return this;
            }
            double dx = offset.x() - 0.5;
            double dz = offset.z() - 0.5;
            double nx = normal.x();
            double nz = normal.z();
            RailAxis axis = railAxis;
            for (int i = 0; i < k; i++) {
                // CW looking down -Y maps (dx, dz) -> (-dz, dx)
                double rdx = -dz;
                double rdz = dx;
                dx = rdx;
                dz = rdz;
                double rnx = -nz;
                double rnz = nx;
                nx = rnx;
                nz = rnz;
                axis = axis.rotateCw90();
            }
            return new AnchorPoint(
                    new Vec3d(0.5 + dx, offset.y(), 0.5 + dz),
                    new Vec3d(nx, normal.y(), nz),
                    axis,
                    railHalfSpan
            );
        }

        /** Returns clean {@code 2 px}-spaced lug stations centered on {@link #offset}. */
        public List<Vec3d> railStations() {
            if (railAxis == RailAxis.NONE || railHalfSpan < 1e-4) {
                return List.of(offset);
            }
            double step = SmartSurfaceAnchor.LUG_RAIL_SPACING;
            int maxIdx = (int) Math.floor((railHalfSpan + 1e-6) / step);
            List<Vec3d> stations = new ArrayList<>(maxIdx * 2 + 1);
            stations.add(offset);
            for (int i = 1; i <= maxIdx; i++) {
                double d = i * step;
                stations.add(shiftAlongAxis(offset, railAxis, d));
                stations.add(shiftAlongAxis(offset, railAxis, -d));
            }
            return stations;
        }

        /** Closest Euclidean distance from {@code p} to this anchor's rail segment. */
        public double distanceToRail(Vec3d p) {
            if (railAxis == RailAxis.NONE || railHalfSpan < 1e-4) {
                return p.distanceTo(offset);
            }
            double t = switch (railAxis) {
                case X -> clamp(p.x() - offset.x(), -railHalfSpan, railHalfSpan);
                case Y -> clamp(p.y() - offset.y(), -railHalfSpan, railHalfSpan);
                case Z -> clamp(p.z() - offset.z(), -railHalfSpan, railHalfSpan);
                default -> 0.0;
            };
            return p.distanceTo(shiftAlongAxis(offset, railAxis, t));
        }

        private static Vec3d shiftAlongAxis(Vec3d base, RailAxis axis, double delta) {
            return switch (axis) {
                case X -> new Vec3d(clamp01(base.x() + delta), base.y(), base.z());
                case Y -> new Vec3d(base.x(), clamp01(base.y() + delta), base.z());
                case Z -> new Vec3d(base.x(), base.y(), clamp01(base.z() + delta));
                default -> base;
            };
        }
    }

    public record BlockAnchorOverride(
            String blockId,
            int priority,
            String rotateWithProperty,
            Map<String, String> whenProperties,
            List<AnchorPoint> anchors
    ) {
        public BlockAnchorOverride {
            blockId = blockId == null ? "" : blockId.trim().toLowerCase(Locale.ROOT);
            rotateWithProperty = rotateWithProperty == null ? "" : rotateWithProperty.trim().toLowerCase(Locale.ROOT);
            Map<String, String> cleanProps = new LinkedHashMap<>();
            if (whenProperties != null) {
                for (Map.Entry<String, String> e : whenProperties.entrySet()) {
                    if (cleanProps.size() >= MAX_PROPS_PER_SPEC) {
                        break;
                    }
                    if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null) {
                        cleanProps.put(
                                e.getKey().trim().toLowerCase(Locale.ROOT),
                                e.getValue().trim().toLowerCase(Locale.ROOT)
                        );
                    }
                }
            }
            whenProperties = Map.copyOf(cleanProps);
            List<AnchorPoint> safeAnchors = new ArrayList<>();
            if (anchors != null) {
                for (AnchorPoint a : anchors) {
                    if (a != null && safeAnchors.size() < MAX_ANCHORS_PER_SPEC) {
                        safeAnchors.add(a);
                    }
                }
            }
            anchors = List.copyOf(safeAnchors);
        }

        public int specificity() {
            return whenProperties.size();
        }

        public boolean matches(String id, Map<String, String> stateProps) {
            if (id == null || !blockId.equals(id.trim().toLowerCase(Locale.ROOT))) {
                return false;
            }
            if (whenProperties.isEmpty()) {
                return true;
            }
            if (stateProps == null || stateProps.isEmpty()) {
                return false;
            }
            for (Map.Entry<String, String> req : whenProperties.entrySet()) {
                String actual = stateProps.get(req.getKey());
                if (actual == null || !req.getValue().equalsIgnoreCase(actual.trim())) {
                    return false;
                }
            }
            return true;
        }

        public List<AnchorPoint> resolvedAnchors(Map<String, String> stateProps) {
            if (rotateWithProperty.isEmpty() || stateProps == null) {
                return anchors;
            }
            String facing = stateProps.get(rotateWithProperty);
            int steps = facingToCwSteps(facing);
            if (steps == 0) {
                return anchors;
            }
            List<AnchorPoint> rotated = new ArrayList<>(anchors.size());
            for (AnchorPoint a : anchors) {
                rotated.add(a.rotateYCw90(steps));
            }
            return rotated;
        }

        public static int facingToCwSteps(String facing) {
            if (facing == null) {
                return 0;
            }
            return switch (facing.trim().toLowerCase(Locale.ROOT)) {
                case "east" -> 1;
                case "south" -> 2;
                case "west" -> 3;
                default -> 0; // north / non-horizontal
            };
        }
    }

    public record LookupTable(Map<String, List<BlockAnchorOverride>> byBlock) {

        public static final LookupTable EMPTY = new LookupTable(Map.of());

        public static LookupTable fromList(List<BlockAnchorOverride> specs) {
            if (specs == null || specs.isEmpty()) {
                return EMPTY;
            }
            Map<String, List<BlockAnchorOverride>> grouped = new LinkedHashMap<>();
            for (BlockAnchorOverride spec : specs) {
                if (spec == null || spec.blockId().isEmpty() || spec.anchors().isEmpty()) {
                    continue;
                }
                grouped.computeIfAbsent(spec.blockId(), k -> new ArrayList<>()).add(spec);
            }
            Comparator<BlockAnchorOverride> order = Comparator
                    .comparingInt(BlockAnchorOverride::specificity).reversed()
                    .thenComparing(Comparator.comparingInt(BlockAnchorOverride::priority).reversed());
            Map<String, List<BlockAnchorOverride>> frozen = new LinkedHashMap<>(grouped.size());
            for (Map.Entry<String, List<BlockAnchorOverride>> entry : grouped.entrySet()) {
                entry.getValue().sort(order);
                frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
            return new LookupTable(Map.copyOf(frozen));
        }

        public BlockAnchorOverride findBest(String blockId, Map<String, String> stateProps) {
            if (blockId == null || byBlock.isEmpty()) {
                return null;
            }
            List<BlockAnchorOverride> candidates = byBlock.get(blockId.trim().toLowerCase(Locale.ROOT));
            if (candidates == null) {
                return null;
            }
            for (BlockAnchorOverride spec : candidates) {
                if (spec.matches(blockId, stateProps)) {
                    return spec;
                }
            }
            return null;
        }

        public SmartSurfaceAnchor.SurfaceHit resolveAnchor(
                String blockId,
                Map<String, String> stateProps,
                Vec3d targetRelToBlock,
                List<Vec3d> existingAnchors
        ) {
            BlockAnchorOverride spec = findBest(blockId, stateProps);
            if (spec == null || spec.anchors().isEmpty()) {
                return null;
            }
            List<AnchorPoint> anchors = spec.resolvedAnchors(stateProps);
            Vec3d target = targetRelToBlock != null ? targetRelToBlock : new Vec3d(0.5, 1.5, 0.5);

            // Sort anchors by outward-facing preference first, then closest distance to target
            List<AnchorPoint> ordered = new ArrayList<>(anchors);
            ordered.sort((a, b) -> {
                Vec3d da = target.subtract(a.offset());
                Vec3d db = target.subtract(b.offset());
                boolean aOut = a.normal().dot(da) >= -0.15;
                boolean bOut = b.normal().dot(db) >= -0.15;
                if (aOut != bOut) {
                    return aOut ? -1 : 1;
                }
                return Double.compare(da.lengthSquared(), db.lengthSquared());
            });

            double minSepSq = SmartSurfaceAnchor.MIN_LUG_SEPARATION * SmartSurfaceAnchor.MIN_LUG_SEPARATION;
            for (AnchorPoint anchor : ordered) {
                Vec3d bestFree = null;
                double bestDistSq = Double.POSITIVE_INFINITY;
                for (Vec3d station : anchor.railStations()) {
                    if (isStationOccupied(station, existingAnchors, minSepSq)) {
                        continue;
                    }
                    double dSq = target.subtract(station).lengthSquared();
                    if (bestFree == null || dSq < bestDistSq - 1e-9) {
                        bestFree = station;
                        bestDistSq = dSq;
                    }
                }
                if (bestFree != null) {
                    return new SmartSurfaceAnchor.SurfaceHit(bestFree, anchor.normal());
                }
            }

            AnchorPoint fallback = ordered.get(0);
            return new SmartSurfaceAnchor.SurfaceHit(fallback.offset(), fallback.normal());
        }

        public Vec3d inferNormal(String blockId, Map<String, String> stateProps, Vec3d localAnchor) {
            if (localAnchor == null) {
                return null;
            }
            BlockAnchorOverride spec = findBest(blockId, stateProps);
            if (spec == null || spec.anchors().isEmpty()) {
                return null;
            }
            Vec3d bestNormal = null;
            double bestDist = NORMAL_MATCH_TOL + 1e-6;
            for (AnchorPoint a : spec.resolvedAnchors(stateProps)) {
                double d = a.distanceToRail(localAnchor);
                if (d < bestDist) {
                    bestDist = d;
                    bestNormal = a.normal();
                }
            }
            return bestNormal;
        }
    }

    /**
     * Parses a JSON string containing either a batch document ({@code {"schema_version": 1, "entries": [...]}})
     * or a single-entry shorthand object ({@code {"block": "...", "anchors": [...]}}). Appends clear,
     * human-readable validation errors to {@code errorsOut} without throwing.
     */
    @SuppressWarnings("unchecked")
    public static List<BlockAnchorOverride> parseJsonString(String rawJson, List<String> errorsOut) {
        List<BlockAnchorOverride> out = new ArrayList<>();
        if (rawJson == null || rawJson.isBlank()) {
            recordError(errorsOut, "JSON text is blank");
            return out;
        }
        Object parsed;
        try {
            parsed = new MiniJsonParser(rawJson).parseValue();
        } catch (IllegalArgumentException ex) {
            recordError(errorsOut, "Invalid JSON syntax: " + ex.getMessage());
            return out;
        }
        if (!(parsed instanceof Map<?, ?> rawRoot)) {
            recordError(errorsOut, "Root JSON must be an object");
            return out;
        }
        Map<String, Object> obj = (Map<String, Object>) rawRoot;
        Object entriesObj = obj.get("entries");
        if (entriesObj instanceof List<?> list) {
            for (int i = 0; i < list.size() && out.size() < MAX_SPECS; i++) {
                BlockAnchorOverride spec = parseEntry(list.get(i), "entries[" + i + "]", errorsOut);
                if (spec != null) {
                    out.add(spec);
                }
            }
        } else {
            BlockAnchorOverride spec = parseEntry(obj, "root", errorsOut);
            if (spec != null) {
                out.add(spec);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static BlockAnchorOverride parseEntry(Object el, String label, List<String> errorsOut) {
        if (!(el instanceof Map<?, ?> rawMap)) {
            recordError(errorsOut, label + ": expected JSON object");
            return null;
        }
        Map<String, Object> obj = (Map<String, Object>) rawMap;
        Object blockObj = obj.get("block");
        if (!(blockObj instanceof String blockRaw)) {
            recordError(errorsOut, label + ": missing string 'block' field");
            return null;
        }
        String blockId = blockRaw.trim().toLowerCase(Locale.ROOT);
        if (blockId.isEmpty() || !blockId.contains(":")) {
            recordError(errorsOut, label + ": invalid block id '" + blockId + "' (expected namespace:path)");
            return null;
        }

        int priority = 0;
        Object prioObj = obj.get("priority");
        if (prioObj instanceof Number num) {
            priority = num.intValue();
        } else if (prioObj != null) {
            recordError(errorsOut, label + " (" + blockId + "): invalid integer 'priority'");
        }

        String rotateWith = (obj.get("rotate_with_property") instanceof String rs) ? rs : "";

        Map<String, String> whenProps = new LinkedHashMap<>();
        if (obj.get("when") instanceof Map<?, ?> wm) {
            for (Map.Entry<?, ?> e : wm.entrySet()) {
                if (e.getKey() instanceof String k && e.getValue() != null) {
                    whenProps.put(k, String.valueOf(e.getValue()));
                }
            }
        }

        if (!(obj.get("anchors") instanceof List<?> anchorsArr)) {
            recordError(errorsOut, label + " (" + blockId + "): missing array 'anchors'");
            return null;
        }
        List<AnchorPoint> anchors = new ArrayList<>();
        for (int j = 0; j < anchorsArr.size() && anchors.size() < MAX_ANCHORS_PER_SPEC; j++) {
            Object aEl = anchorsArr.get(j);
            if (!(aEl instanceof Map<?, ?> rawAnchor)) {
                recordError(errorsOut, label + " (" + blockId + ").anchors[" + j + "]: expected object");
                continue;
            }
            Map<String, Object> ao = (Map<String, Object>) rawAnchor;
            Vec3d off = parseVec3(ao.get("offset"));
            Vec3d norm = parseVec3(ao.get("normal"));
            if (off == null || norm == null) {
                recordError(errorsOut, label + " (" + blockId + ").anchors[" + j + "]: requires 3-number 'offset' and 'normal' arrays");
                continue;
            }
            RailAxis axis = (ao.get("rail_axis") instanceof String as) ? RailAxis.byName(as) : RailAxis.NONE;
            double halfSpan = 0.0;
            Object hsObj = ao.get("rail_half_span");
            if (hsObj instanceof Number hn) {
                halfSpan = hn.doubleValue();
            } else if (hsObj != null) {
                recordError(errorsOut, label + " (" + blockId + ").anchors[" + j + "]: invalid 'rail_half_span'");
            }
            anchors.add(new AnchorPoint(off, norm, axis, halfSpan));
        }

        if (anchors.isEmpty()) {
            recordError(errorsOut, label + " (" + blockId + "): 'anchors' list is empty after validation");
            return null;
        }
        return new BlockAnchorOverride(blockId, priority, rotateWith, whenProps, anchors);
    }

    private static Vec3d parseVec3(Object el) {
        if (!(el instanceof List<?> arr) || arr.size() != 3) {
            return null;
        }
        if (!(arr.get(0) instanceof Number n0)
                || !(arr.get(1) instanceof Number n1)
                || !(arr.get(2) instanceof Number n2)) {
            return null;
        }
        double x = n0.doubleValue();
        double y = n1.doubleValue();
        double z = n2.doubleValue();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return null;
        }
        return new Vec3d(x, y, z);
    }

    /** Minimal strict RFC-8259 recursive-descent JSON parser keeping core/ 100% dependency-free. */
    private static final class MiniJsonParser {
        private final String src;
        private int pos = 0;

        MiniJsonParser(String src) {
            this.src = src;
        }

        Object parseValue() {
            skipWs();
            if (pos >= src.length()) {
                throw new IllegalArgumentException("Unexpected end of input");
            }
            char c = src.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true", Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null", null);
                default -> {
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        yield parseNumber();
                    }
                    throw new IllegalArgumentException("Unexpected char '" + c + "' at index " + pos);
                }
            };
        }

        private Map<String, Object> parseObject() {
            pos++; // '{'
            Map<String, Object> map = new LinkedHashMap<>();
            skipWs();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWs();
                if (!peek('"')) {
                    throw new IllegalArgumentException("Expected string key at index " + pos);
                }
                String key = parseString();
                skipWs();
                expect(':');
                Object val = parseValue();
                map.put(key, val);
                skipWs();
                if (peek('}')) {
                    pos++;
                    return map;
                }
                expect(',');
            }
        }

        private List<Object> parseArray() {
            pos++; // '['
            List<Object> list = new ArrayList<>();
            skipWs();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWs();
                if (peek(']')) {
                    pos++;
                    return list;
                }
                expect(',');
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= src.length()) {
                        throw new IllegalArgumentException("Unterminated escape");
                    }
                    char e = src.charAt(pos++);
                    switch (e) {
                        case '"', '\\', '/' -> sb.append(e);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > src.length()) {
                                throw new IllegalArgumentException("Incomplete unicode escape");
                            }
                            sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Invalid escape '\\" + e + "'");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        private Double parseNumber() {
            int start = pos;
            if (peek('-')) pos++;
            while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            if (peek('.')) {
                pos++;
                while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            }
            if (peek('e') || peek('E')) {
                pos++;
                if (peek('+') || peek('-')) pos++;
                while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            }
            try {
                return Double.parseDouble(src.substring(start, pos));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid number at index " + start);
            }
        }

        private Object parseLiteral(String lit, Object value) {
            if (!src.startsWith(lit, pos)) {
                throw new IllegalArgumentException("Expected '" + lit + "' at index " + pos);
            }
            pos += lit.length();
            return value;
        }

        private void skipWs() {
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        private boolean peek(char ch) {
            return pos < src.length() && src.charAt(pos) == ch;
        }

        private void expect(char ch) {
            if (!peek(ch)) {
                throw new IllegalArgumentException("Expected '" + ch + "' at index " + pos);
            }
            pos++;
        }
    }

    private static boolean isStationOccupied(Vec3d station, List<Vec3d> existing, double minSepSq) {
        if (existing == null || existing.isEmpty()) {
            return false;
        }
        for (Vec3d ex : existing) {
            if (ex != null && station.subtract(ex).lengthSquared() < minSepSq) {
                return true;
            }
        }
        return false;
    }

    private static void recordError(List<String> errorsOut, String msg) {
        if (errorsOut != null) {
            errorsOut.add(msg);
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double clamp01(double v) {
        if (!Double.isFinite(v)) {
            return 0.5;
        }
        return clamp(v, 0.0, 1.0);
    }
}

package com.exotria.createbrasswire.core.value;

import java.util.Collection;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable pure-Java item filter specification carried by {@link PortType#ITEM_FILTER} wires.
 *
 * <p>Represents either an exact item ID (e.g. {@code minecraft:iron_ingot}) or an item tag
 * predicate (e.g. {@code #minecraft:planks}), with an optional non-negative target count
 * ({@code 0} = match any count).
 */
public record MatchSpec(
        Kind kind,
        String id,
        int count
) {
    public static final int MAX_ID_LENGTH = 128;

    public static final MatchSpec EMPTY = new MatchSpec(Kind.EMPTY, "", 0);

    public enum Kind {
        EMPTY("empty"),
        ITEM("item"),
        TAG("tag");

        private final String serializedName;

        Kind(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static Kind byName(String name) {
            if (name == null) {
                return EMPTY;
            }
            for (Kind k : values()) {
                if (k.serializedName.equalsIgnoreCase(name)) {
                    return k;
                }
            }
            return EMPTY;
        }
    }

    public MatchSpec {
        kind = kind == null ? Kind.EMPTY : kind;
        String cleanId = truncate(Objects.requireNonNullElse(id, "").trim(), MAX_ID_LENGTH);
        if (cleanId.startsWith("#")) {
            cleanId = cleanId.substring(1).trim();
        }
        id = cleanId.toLowerCase(Locale.ROOT);
        count = Math.max(0, count);
        if (id.isEmpty()) {
            kind = Kind.EMPTY;
            count = 0;
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        int cap = Math.max(0, maxLength);
        return value.length() > cap ? value.substring(0, cap) : value;
    }

    public static MatchSpec ofItem(String itemId) {
        return ofItem(itemId, 0);
    }

    public static MatchSpec ofItem(String itemId, int count) {
        if (itemId == null || itemId.isBlank()) {
            return EMPTY;
        }
        return new MatchSpec(Kind.ITEM, itemId, count);
    }

    public static MatchSpec ofTag(String tagId) {
        return ofTag(tagId, 0);
    }

    public static MatchSpec ofTag(String tagId, int count) {
        if (tagId == null || tagId.isBlank()) {
            return EMPTY;
        }
        return new MatchSpec(Kind.TAG, tagId, count);
    }

    /**
     * Parses a human-entered spec string such as {@code "minecraft:iron_ingot"},
     * {@code "#minecraft:planks"}, or {@code "create:brass_ingot x16"}.
     */
    public static MatchSpec parse(String raw) {
        if (raw == null) {
            return EMPTY;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return EMPTY;
        }
        int parsedCount = 0;
        String body = trimmed;
        int spaceIdx = trimmed.lastIndexOf(' ');
        if (spaceIdx > 0) {
            String suffix = trimmed.substring(spaceIdx + 1).trim();
            if (suffix.startsWith("x") || suffix.startsWith("X")) {
                try {
                    parsedCount = Math.max(0, Integer.parseInt(suffix.substring(1)));
                    body = trimmed.substring(0, spaceIdx).trim();
                } catch (NumberFormatException ignored) {
                    // Treat whole string as the identifier if suffix is not a valid count
                }
            }
        }
        if (body.startsWith("#")) {
            return ofTag(body.substring(1), parsedCount);
        }
        return ofItem(body, parsedCount);
    }

    public boolean isEmpty() {
        return kind == Kind.EMPTY;
    }

    public boolean isTag() {
        return kind == Kind.TAG;
    }

    public boolean matches(String candidateItemId, Collection<String> candidateTagIds) {
        if (isEmpty() || candidateItemId == null || candidateItemId.isEmpty()) {
            return false;
        }
        if (kind == Kind.ITEM) {
            return id.equalsIgnoreCase(candidateItemId);
        }
        if (candidateTagIds == null || candidateTagIds.isEmpty()) {
            return false;
        }
        for (String tag : candidateTagIds) {
            if (tag != null && id.equalsIgnoreCase(tag.startsWith("#") ? tag.substring(1) : tag)) {
                return true;
            }
        }
        return false;
    }

    public String toSpecString() {
        if (isEmpty()) {
            return "";
        }
        String prefix = kind == Kind.TAG ? "#" + id : id;
        return count > 0 ? prefix + " x" + count : prefix;
    }

    public String formatCompact() {
        if (isEmpty()) {
            return "<empty>";
        }
        String s = toSpecString();
        return s.length() > 32 ? s.substring(0, 29) + "..." : s;
    }
}

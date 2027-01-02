package com.exotria.createbrasswire.core.value;

import com.exotria.createbrasswire.core.port.GridPos;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable pure-Java reference payload carried by {@link PortType#TARGET} wires.
 *
 * <p>Identifies an entity UUID, a Sable sublevel UUID, or a block position (such as a camera or
 * waypoint block) along with its dimension ID and an optional cached display label.
 */
public record TargetRef(
        Kind kind,
        UUID uuid,
        GridPos blockPos,
        String dimensionId,
        String label
) {
    public static final int MAX_LABEL_LENGTH = 64;

    public static final TargetRef EMPTY = new TargetRef(Kind.NONE, null, null, "", "");

    public enum Kind {
        NONE("none"),
        ENTITY("entity"),
        SUBLEVEL("sublevel"),
        BLOCK("block");

        private final String serializedName;

        Kind(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static Kind byName(String name) {
            if (name == null) {
                return NONE;
            }
            for (Kind k : values()) {
                if (k.serializedName.equalsIgnoreCase(name)) {
                    return k;
                }
            }
            return NONE;
        }
    }

    public TargetRef {
        kind = kind == null ? Kind.NONE : kind;
        dimensionId = truncate(Objects.requireNonNullElse(dimensionId, ""), 128);
        label = truncate(Objects.requireNonNullElse(label, ""), MAX_LABEL_LENGTH);
        if (kind == Kind.NONE) {
            uuid = null;
            blockPos = null;
        } else if (kind == Kind.BLOCK) {
            uuid = null;
            if (blockPos == null) {
                kind = Kind.NONE;
            }
        } else {
            blockPos = null;
            if (uuid == null) {
                kind = Kind.NONE;
            }
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        int cap = Math.max(0, maxLength);
        return value.length() > cap ? value.substring(0, cap) : value;
    }

    public static TargetRef ofEntity(UUID entityId, String dimensionId, String label) {
        if (entityId == null) {
            return EMPTY;
        }
        return new TargetRef(Kind.ENTITY, entityId, null, dimensionId, label);
    }

    public static TargetRef ofSublevel(UUID sublevelId, String dimensionId, String label) {
        if (sublevelId == null) {
            return EMPTY;
        }
        return new TargetRef(Kind.SUBLEVEL, sublevelId, null, dimensionId, label);
    }

    public static TargetRef ofBlock(GridPos pos, String dimensionId, String label) {
        if (pos == null) {
            return EMPTY;
        }
        return new TargetRef(Kind.BLOCK, null, pos, dimensionId, label);
    }

    public boolean isValid() {
        return kind != Kind.NONE;
    }

    public String formatCompact() {
        if (!isValid()) {
            return "<none>";
        }
        if (!label.isEmpty()) {
            return label;
        }
        return switch (kind) {
            case ENTITY -> "Entity:" + shortUuid(uuid);
            case SUBLEVEL -> "Sublevel:" + shortUuid(uuid);
            case BLOCK -> "Block:(" + blockPos.x() + "," + blockPos.y() + "," + blockPos.z() + ")";
            case NONE -> "<none>";
        };
    }

    private static String shortUuid(UUID id) {
        return id == null ? "null" : id.toString().substring(0, 8);
    }
}

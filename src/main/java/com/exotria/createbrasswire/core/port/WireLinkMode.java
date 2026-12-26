package com.exotria.createbrasswire.core.port;

/**
 * Defines how a wire connection stores and resolves its remote source endpoint.
 */
public enum WireLinkMode {
    /** Stored as a relative offset inside the same world, contraption, or Sable sublevel frame. */
    LOCAL_RELATIVE("local_relative"),
    /** Optional cross-frame / cross-sublevel link storing absolute coordinates + dimension. */
    CROSS_FRAME("cross_frame");

    private final String serializedName;

    WireLinkMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static WireLinkMode byName(String name) {
        if (name == null) {
            return LOCAL_RELATIVE;
        }
        for (WireLinkMode mode : values()) {
            if (mode.serializedName.equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return LOCAL_RELATIVE;
    }
}

package com.exotria.createbrasswire.core.port;

/**
 * Pure-Java icon presets for non-wireable decorative 3x3 Chip Label Plates.
 */
public enum LabelPlateIcon {
    TEXT("text", "Text", "label_text"),
    WARNING("warning", "Warn", "label_warning"),
    POWER("power", "Power", "label_power"),
    ARROW_UP("arrow_up", "Up", "label_up"),
    ARROW_DOWN("arrow_down", "Down", "label_down"),
    GEAR("gear", "Gear", "label_gear"),
    SHIELD("shield", "Shield", "label_shield"),
    SIGNAL("signal", "Signal", "label_signal");

    public static final int DEFAULT_COLOR_RGB = 0xD9A441; // Brass

    private final String id;
    private final String displayName;
    private final String spriteKey;

    LabelPlateIcon(String id, String displayName, String spriteKey) {
        this.id = id;
        this.displayName = displayName;
        this.spriteKey = spriteKey;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String spriteKey() {
        return spriteKey;
    }

    public static LabelPlateIcon byId(String id) {
        if (id == null || id.isEmpty()) {
            return TEXT;
        }
        for (LabelPlateIcon icon : values()) {
            if (icon.id.equalsIgnoreCase(id)) {
                return icon;
            }
        }
        return TEXT;
    }
}

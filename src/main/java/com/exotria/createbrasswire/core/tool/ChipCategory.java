package com.exotria.createbrasswire.core.tool;

/**
 * Browser categories for the Wiremod-style Toolgun Chip Browser.
 */
public enum ChipCategory {
    ALL("all", "All"),
    LOGIC_MATH("logic_math", "Logic & Math"),
    TIMING_CONTROL("timing_control", "Timing & Control"),
    SIGNAL_DATA("signal_data", "String & Vec"),
    IO_CONTROLS("io_controls", "I/O & Visuals"),
    BRIDGES_SENSORS("bridges_sensors", "Bridges & Sensors");

    private final String id;
    private final String defaultLabel;

    ChipCategory(String id, String defaultLabel) {
        this.id = id;
        this.defaultLabel = defaultLabel;
    }

    public String id() {
        return id;
    }

    public String defaultLabel() {
        return defaultLabel;
    }

    public String translationKey() {
        return "ui.create_brasswire.chip_browser.cat." + id;
    }
}

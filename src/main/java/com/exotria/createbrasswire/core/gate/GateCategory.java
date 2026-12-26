package com.exotria.createbrasswire.core.gate;

public enum GateCategory {
    ARITHMETIC("Arithmetic"),
    COMPARISON("Comparison"),
    LOGIC("Logic"),
    MEMORY_TIME("Memory & Time"),
    STRING("String"),
    VECTOR("Vector");

    private final String displayName;

    GateCategory(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}

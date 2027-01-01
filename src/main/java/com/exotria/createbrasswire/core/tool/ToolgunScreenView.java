package com.exotria.createbrasswire.core.tool;

import java.util.List;
import java.util.Locale;

/**
 * User-selectable main screen view displayed on the Brass Toolgun's diegetic brass monitor.
 *
 * <p>The persistent mode header is always visible across all views; {@link #OSCILLOSCOPE} unlocks
 * when a Tier 3 {@code Toolgun Precision Lens} is installed.
 */
public enum ToolgunScreenView {
    DIAGNOSTICS("diagnostics", false, 0xF59E0B),
    MAGAZINE("magazine", false, 0x22C55E),
    TELEMETRY("telemetry", false, 0x38BDF8),
    OSCILLOSCOPE("oscilloscope", true, 0xA855F7);

    private static final List<ToolgunScreenView> ORDER = List.of(
            DIAGNOSTICS, MAGAZINE, TELEMETRY, OSCILLOSCOPE
    );

    private final String serializedName;
    private final boolean requiresPrecisionLens;
    private final int accentRgb;

    ToolgunScreenView(String serializedName, boolean requiresPrecisionLens, int accentRgb) {
        this.serializedName = serializedName;
        this.requiresPrecisionLens = requiresPrecisionLens;
        this.accentRgb = accentRgb & 0xFFFFFF;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean requiresPrecisionLens() {
        return requiresPrecisionLens;
    }

    public int accentRgb() {
        return accentRgb;
    }

    public String nameTranslationKey() {
        return "toolgun.create_brasswire.screen_view." + serializedName;
    }

    public static List<ToolgunScreenView> ordered() {
        return ORDER;
    }

    public static ToolgunScreenView byNameOrDefault(String name) {
        if (name == null || name.isBlank()) {
            return DIAGNOSTICS;
        }
        String norm = name.trim().toLowerCase(Locale.ROOT);
        for (ToolgunScreenView view : values()) {
            if (view.serializedName.equals(norm)) {
                return view;
            }
        }
        return DIAGNOSTICS;
    }

    /** Returns this view if available for the current lens state, else falls back to {@link #DIAGNOSTICS}. */
    public ToolgunScreenView resolveAvailable(boolean hasPrecisionLens) {
        return (requiresPrecisionLens && !hasPrecisionLens) ? DIAGNOSTICS : this;
    }

    /** Cycles through all views available for {@code hasPrecisionLens}. */
    public ToolgunScreenView step(int delta, boolean hasPrecisionLens) {
        List<ToolgunScreenView> eligible = ORDER.stream()
                .filter(v -> !v.requiresPrecisionLens || hasPrecisionLens)
                .toList();
        if (eligible.isEmpty()) {
            return DIAGNOSTICS;
        }
        int idx = eligible.indexOf(resolveAvailable(hasPrecisionLens));
        if (idx < 0) {
            return DIAGNOSTICS;
        }
        int next = Math.floorMod(idx + delta, eligible.size());
        return eligible.get(next);
    }
}

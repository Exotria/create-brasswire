package com.exotria.createbrasswire.core.graph;

/**
 * Runtime budget and safety configuration for {@link WireGraphEngine}.
 */
public record WireGraphConfig(
        int globalEvalBudgetPerTick,
        int scopeEvalBudgetPerTick,
        int throttleStrikeThreshold,
        int throttledStepIntervalTicks,
        int throttleCooldownTicks,
        int maxFanOutPerPort
) {
    public static final WireGraphConfig DEFAULT = new WireGraphConfig(
            4096,
            128,
            3,
            4,
            40,
            32
    );

    public WireGraphConfig {
        globalEvalBudgetPerTick = Math.max(1, globalEvalBudgetPerTick);
        scopeEvalBudgetPerTick = Math.max(1, scopeEvalBudgetPerTick);
        throttleStrikeThreshold = Math.max(1, throttleStrikeThreshold);
        throttledStepIntervalTicks = Math.max(2, throttledStepIntervalTicks);
        throttleCooldownTicks = Math.max(1, throttleCooldownTicks);
        maxFanOutPerPort = Math.max(1, maxFanOutPerPort);
    }
}

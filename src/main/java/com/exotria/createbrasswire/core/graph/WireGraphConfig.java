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
        int maxFanOutPerPort,
        double maxLocalWireLength
) {
    public static final double DEFAULT_MAX_LOCAL_WIRE_LENGTH = 32.0;

    public static final WireGraphConfig DEFAULT = new WireGraphConfig(
            4096,
            128,
            3,
            4,
            40,
            32,
            DEFAULT_MAX_LOCAL_WIRE_LENGTH
    );

    public WireGraphConfig(
            int globalEvalBudgetPerTick,
            int scopeEvalBudgetPerTick,
            int throttleStrikeThreshold,
            int throttledStepIntervalTicks,
            int throttleCooldownTicks,
            int maxFanOutPerPort
    ) {
        this(globalEvalBudgetPerTick, scopeEvalBudgetPerTick, throttleStrikeThreshold,
                throttledStepIntervalTicks, throttleCooldownTicks, maxFanOutPerPort,
                DEFAULT_MAX_LOCAL_WIRE_LENGTH);
    }

    public WireGraphConfig {
        globalEvalBudgetPerTick = Math.max(1, globalEvalBudgetPerTick);
        scopeEvalBudgetPerTick = Math.max(1, scopeEvalBudgetPerTick);
        throttleStrikeThreshold = Math.max(1, throttleStrikeThreshold);
        throttledStepIntervalTicks = Math.max(2, throttledStepIntervalTicks);
        throttleCooldownTicks = Math.max(1, throttleCooldownTicks);
        maxFanOutPerPort = Math.max(1, maxFanOutPerPort);
        maxLocalWireLength = Double.isFinite(maxLocalWireLength) && maxLocalWireLength > 0.0
                ? maxLocalWireLength : DEFAULT_MAX_LOCAL_WIRE_LENGTH;
    }
}

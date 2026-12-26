package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.port.PortSpec;

import java.util.List;
import java.util.function.Consumer;

/**
 * Concise declarative {@link WireGateOp} backed by a lambda evaluator.
 */
public record SimpleGateOp(
        String id,
        String displayName,
        String description,
        GateCategory category,
        List<PortSpec> ports,
        Consumer<GateEvalContext> evaluator
) implements WireGateOp {

    public SimpleGateOp {
        ports = List.copyOf(ports);
    }

    @Override
    public void evaluate(GateEvalContext ctx) {
        evaluator.accept(ctx);
    }
}

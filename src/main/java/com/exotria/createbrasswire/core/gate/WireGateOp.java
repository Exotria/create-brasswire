package com.exotria.createbrasswire.core.gate;

import com.exotria.createbrasswire.core.port.PortSpec;

import java.util.List;

/**
 * Declarative definition of one operation selectable on the universal {@code WireGateBlock}.
 */
public interface WireGateOp {

    String id();

    String displayName();

    String description();

    GateCategory category();

    List<PortSpec> ports();

    void evaluate(GateEvalContext ctx);
}

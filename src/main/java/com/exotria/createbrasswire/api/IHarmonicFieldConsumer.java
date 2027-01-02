package com.exotria.createbrasswire.api;

/**
 * Public NeoForge capability contract for machines that draw magnetic field load from a nearby
 * or Toolgun-linked {@link IHarmonicFieldProvider} (e.g., Precision Etcher, Resonant Calibrator).
 */
public interface IHarmonicFieldConsumer {

    /** Returns the current load units requested by this machine (0 when idle). */
    double getRequestedFieldLoad();
}

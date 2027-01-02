package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.core.compat.ComputerInterfaceLogic;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.List;
import java.util.Map;

/**
 * Public zero-dependency SPI implemented by Create: Brasswire's Unified {@code Computer Interface}
 * block entity ({@code computer_interface}).
 *
 * <p>Optional soft-compat adapters for <b>CC: Tweaked</b>, <b>OpenComputers: Rebooted</b>,
 * <b>OC2</b>, and <b>Project Red</b> ({@code IBundledTile} / {@code IBundledEmitter}) bind
 * directly to this interface with zero mixins and zero reflection.
 */
public interface IComputerInterfacePeripheral {

    /** Reads a Brasswire input channel by canonical port ID ({@code In_1..In_8}, {@code BusIn}), 1-based index, or alias. */
    WireValue readWireInput(String portRef);

    /**
     * Writes a sanitized, rate-limited value onto a Brasswire output channel
     * ({@code Out_1..Out_8}, {@code BusOut}, 1-based index, or alias) and propagates changes
     * immediately into the Brasswire graph.
     */
    boolean writeWireOutput(String portRef, Object rawValue);

    /** Reads the current 16-bit bundled color bus input mask ({@code 0..65535}). */
    int readBundledInputMask();

    /** Writes a 16-bit bundled color bus output mask ({@code 0..65535}) into the Brasswire graph. */
    boolean writeBundledOutputMask(int mask);

    /** Drains queued input-change events since the last poll (FIFO, bounded). */
    List<ComputerInterfaceLogic.InputChangeEvent> drainWireEvents();

    /** Returns an immutable snapshot of all Brasswire input ports and their current values. */
    Map<String, WireValue> snapshotWireInputs();
}

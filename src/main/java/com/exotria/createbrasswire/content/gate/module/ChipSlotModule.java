package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ToolgunRulerMath;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Polymorphic behavior module occupying a single cell ({@code 0..8}) of a 3x3 Brasswire panel.
 *
 * <p>Replaces the growing union fields and {@code switch} monolith in {@code WireGateBlockEntity}
 * so new modules (Priority 3–5 panels, sensors, FX, bridges) plug in cleanly without duplicating
 * evaluation, NBT persistence, Clipboard copy/paste, Jade summaries, or contraption execution.
 */
public interface ChipSlotModule {

    /** Creates a fresh default module instance for the given {@link ChipSlotKind}. */
    static ChipSlotModule create(ChipSlotKind kind) {
        ChipSlotKind safe = kind == null ? ChipSlotKind.GATE : kind;
        return switch (safe) {
            case GATE -> new GateSlotModule();
            case CONSTANT -> new ConstantSlotModule();
            case BUTTON -> new ButtonSlotModule();
            case INDICATOR -> new IndicatorSlotModule();
            case LABEL_PLATE -> new LabelPlateSlotModule();
            case REDSTONE_BRIDGE -> new RedstoneBridgeSlotModule();
            case FX_EMITTER -> new FxEmitterSlotModule();
            case SABLE_VEHICLE_SENSOR -> new VehicleSensorSlotModule();
            case BLACK_BOX_LOGGER -> new BlackBoxLoggerSlotModule();
            case MICRO_SLIDER -> new MicroSliderSlotModule();
            case MICRO_LEVER -> new MicroLeverSlotModule();
            case MICRO_ROTARY -> new MicroRotarySlotModule();
            case TERMINAL_POST -> new BrassTerminalPostSlotModule();
            case KEYPAD -> new KeypadSlotModule();
            case MINI_DIGITS -> new MiniDigitsSlotModule();
            case MICRO_DIAL -> new MicroDialSlotModule();
            case MICRO_BARGRAPH -> new MicroBargraphSlotModule();
            case MICRO_SCOPE -> new MicroScopeSlotModule();
            case ANNUNCIATOR_LAMP -> new AnnunciatorLampSlotModule();
            case ANNUNCIATOR_CHIME -> new AnnunciatorChimeSlotModule();
            case POD_CONTROLLER -> new PodControllerSlotModule();
            case PACKAGER_ROUTER -> new PackagerRouterSlotModule();
            case SCHEMATICANNON_CONTROLLER -> new SchematicannonControllerSlotModule();
            case MANIFEST_CHIP -> new ManifestChipSlotModule();
            case BLOCK_READER -> new BlockReaderSlotModule();
            case CAM_SEQUENCER -> new CamSequencerSlotModule();
            case CURVE_LUT -> new CurveLutSlotModule();
            case FILTER_COUPLER -> new FilterCouplerSlotModule();
            case SPLINE_TRACK -> new SplineTrackSlotModule();
            case CHRONOMETER -> new ChronometerSlotModule();
            case WEATHER_SENSOR -> new WeatherSensorSlotModule();
            case ACCELEROMETER -> new AccelerometerSlotModule();
            case TARGET_INSPECT -> new TargetInspectorSlotModule();
            case RESONANCE_TAG -> new ResonanceTagSlotModule();
            case TAG_SENSOR -> new TagSensorSlotModule();
            case GPS_COMPASS -> new GpsCompassSlotModule();
            case WIRELESS_TRANSCEIVER -> new WirelessTransceiverSlotModule();
            case BREACH_DETECTOR -> new BreachDetectorSlotModule();
            case ZONE_CENSUS -> new ZoneCensusSlotModule();
            case SUBLEVEL_PROXIMITY -> new SublevelProximitySlotModule();
            case ULTRASONIC_RANGEFINDER -> new UltrasonicRangefinderSlotModule();
            case APPLY_FORCE -> new ApplyForceSlotModule();
            case APPLY_ANG_FORCE -> new ApplyAngForceSlotModule();
            case KEEP_UPRIGHT -> new KeepUprightSlotModule();
            case SABLE_DIRECTORY -> new SableDirectorySlotModule();
            case MEMORY_BANK -> new MemoryBankSlotModule();
            case BATCH_READER -> new BatchReaderSlotModule();
            case ACTION_BROADCASTER -> new ActionBroadcasterSlotModule();
            case BRASS_IC -> new BrassIcSlotModule();
        };
    }

    ChipSlotKind kind();

    default String moduleId() {
        return kind().serializedName();
    }

    String catalogEntryId();

    ChipTier chipTier();

    Item dropItem();

    /** False for Toolgun-flashed 3x3 modules that have no standalone registered block item. */
    default boolean hasDedicatedBlockItem() {
        return true;
    }

    default net.minecraft.world.InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        return net.minecraft.world.InteractionResult.PASS;
    }

    List<PortSpec> getPorts();

    SlotVisual toVisual();

    boolean isStateful(String label, Map<String, WireValue> constants);

    // ---- Lifecycle & graph evaluation ----

    default void onInitDefaults(ChipModuleHost host, int slotIndex) {}

    default void onServerLoad(ChipModuleHost host, int slotIndex) {}

    default void onServerUnload(ChipModuleHost host, int slotIndex) {}

    default void onAddedToBoard(ChipModuleHost host, int slotIndex) {}

    default void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {}

    boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context);

    default boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        return false;
    }

    default int requiredPollIntervalTicks(ChipModuleHost host) {
        return 0;
    }

    default void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {}

    // ---- Persistence, SavedChipData, Clipboard & generic C2S config ----

    void saveModuleNbt(CompoundTag tag, boolean clientSync);

    void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag);

    default void stripTransientSavedChipKeys(CompoundTag tag) {}

    boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender);

    default boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        return false;
    }

    default boolean readClipboard(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag tag,
            @Nullable Player player,
            boolean simulate
    ) {
        return false;
    }

    // ---- Inspection, Jade & optional capabilities ----

    String formatInspectTitle(String slotPrefix, String label);

    default String extraStatusBadge(ChipModuleHost host) {
        return "";
    }

    void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines);

    default boolean isRedstoneBridge() {
        return false;
    }

    default boolean isRedstoneStrongPower() {
        return false;
    }

    default int redstoneActiveOutputSidesMask() {
        return 0;
    }

    default boolean canConnectRedstoneOnSide(BlockState state, Direction querySide) {
        return false;
    }

    default int getRedstoneEmittedSignal(BlockState state, Direction querySide) {
        return 0;
    }

    default void pollRedstoneInput(ChipModuleHost host, int slotIndex) {}

    default boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        return false;
    }

    default boolean applyRulerMeasurement(ChipModuleHost host, int slotIndex, ToolgunRulerMath.Measurement m) {
        return false;
    }
}

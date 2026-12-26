package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Analog (0-15) Redstone <-> Brasswire bridge block entity.
 *
 * <ul>
 *     <li>Supports {@link DirectionMode#READ}, {@link DirectionMode#WRITE}, and {@link DirectionMode#DIRECTIONAL_SPLIT}
 *         so emitted output never feeds back into its own input.</li>
 *     <li>Reads exact 0-15 analog strength or behind-block comparator output ({@code getAnalogOutputSignal}).</li>
 *     <li>Applies independent input/output {@link AnalogScaler} and output hysteresis deadband.</li>
 *     <li>Enforces change-only neighbor updates and per-node {@link TransitionRateLimiter}.</li>
 * </ul>
 */
public class RedstoneBridgeBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    public enum DirectionMode {
        /** Reads Redstone (all sides or back comparator); emits nothing. */
        READ("read"),
        /** Emits Redstone on front face; reads nothing. */
        WRITE("write"),
        /** Reads strictly from back face (facing.getOpposite()) and emits strictly on front face (facing). */
        DIRECTIONAL_SPLIT("directional_split");

        private final String serializedName;

        DirectionMode(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public DirectionMode next() {
            DirectionMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static DirectionMode byName(String name) {
            if (name == null) {
                return DIRECTIONAL_SPLIT;
            }
            for (DirectionMode mode : values()) {
                if (mode.serializedName.equalsIgnoreCase(name)) {
                    return mode;
                }
            }
            return DIRECTIONAL_SPLIT;
        }
    }

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("OutStrength", 0.0),
            PortSpec.numberOutput("InStrength"),
            PortSpec.numberOutput("InActive")
    );

    private DirectionMode directionMode = DirectionMode.DIRECTIONAL_SPLIT;
    private boolean comparatorMode = false;
    private boolean strongPower = true;

    private AnalogScaler inputScaler = AnalogScaler.DEFAULT_RAW_EXACT;
    private AnalogScaler outputScaler = AnalogScaler.DEFAULT_RAW;

    private int lastInputStrength = 0;
    private int emittedStrength = 0;
    private int pendingStrength = 0;
    private boolean hasPendingTransition = false;

    private final TransitionRateLimiter rateLimiter = new TransitionRateLimiter();

    public RedstoneBridgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.REDSTONE_BRIDGE.get(), pos, state);
    }

    public DirectionMode getDirectionMode() {
        return directionMode;
    }

    public boolean isComparatorMode() {
        return comparatorMode;
    }

    public boolean isStrongPower() {
        return strongPower;
    }

    public AnalogScaler getInputScaler() {
        return inputScaler;
    }

    public AnalogScaler getOutputScaler() {
        return outputScaler;
    }

    public int getLastInputStrength() {
        return lastInputStrength;
    }

    public int getEmittedStrength() {
        return emittedStrength;
    }

    public void configure(
            DirectionMode mode,
            boolean comparator,
            boolean strong,
            AnalogScaler inScaler,
            AnalogScaler outScaler,
            String label
    ) {
        DirectionMode prevMode = this.directionMode;
        boolean prevStrong = this.strongPower;
        this.directionMode = mode == null ? DirectionMode.DIRECTIONAL_SPLIT : mode;
        this.comparatorMode = comparator;
        this.strongPower = strong;
        this.inputScaler = inScaler == null ? AnalogScaler.DEFAULT_RAW_EXACT : inScaler;
        this.outputScaler = outScaler == null ? AnalogScaler.DEFAULT_RAW : outScaler;
        this.customLabel = WireValue.truncateString(label == null ? "" : label.trim(), 48);

        if (this.directionMode == DirectionMode.READ && emittedStrength != 0) {
            emittedStrength = 0;
            pendingStrength = 0;
            hasPendingTransition = false;
            notifyRedstoneNeighbors(true);
        } else if (prevMode != this.directionMode || prevStrong != this.strongPower) {
            notifyRedstoneNeighbors(true);
        }
        pollRedstoneInput();
        markDirtyAndSchedule();
        syncToClientsImmediate();
    }

    /**
     * Returns whether Redstone dust on the neighbor side {@code querySide} should visually connect to this bridge.
     */
    public boolean canConnectRedstoneOnSide(BlockState state, Direction querySide) {
        if (directionMode == DirectionMode.WRITE || directionMode == DirectionMode.READ) {
            return true;
        }
        Direction outputFace = state.getValue(AbstractWireBlock.FACING);
        Direction faceBeingQueried = querySide.getOpposite();
        return faceBeingQueried == outputFace || faceBeingQueried == outputFace.getOpposite();
    }

    /**
     * Direction Minecraft passes into {@code Block.getSignal(state, level, pos, side)} is the direction
     * from the querying neighbor toward this block, so {@code side.getOpposite()} is the face of this block
     * touching that neighbor.
     */
    public int getEmittedSignal(BlockState state, Direction querySide) {
        if (directionMode == DirectionMode.READ || emittedStrength <= 0) {
            return 0;
        }
        if (directionMode == DirectionMode.WRITE) {
            // WRITE mode never reads Redstone -> zero self-feedback risk -> emit cleanly on all 6 faces
            return emittedStrength;
        }
        Direction outputFace = state.getValue(AbstractWireBlock.FACING);
        Direction faceBeingQueried = querySide.getOpposite();
        return faceBeingQueried == outputFace ? emittedStrength : 0;
    }

    public void pollRedstoneInput() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (directionMode == DirectionMode.WRITE) {
            updateInputOutputs(0);
            return;
        }

        BlockState state = getBlockState();
        Direction frontFace = state.getValue(AbstractWireBlock.FACING);
        Direction backFace = frontFace.getOpposite();

        int rawStrength;
        if (comparatorMode) {
            BlockPos behindPos = worldPosition.relative(backFace);
            if (!level.isLoaded(behindPos)) {
                return;
            }
            BlockState behindState = level.getBlockState(behindPos);
            rawStrength = behindState.hasAnalogOutputSignal()
                    ? behindState.getAnalogOutputSignal(level, behindPos)
                    : level.getSignal(behindPos, backFace);
        } else if (directionMode == DirectionMode.DIRECTIONAL_SPLIT) {
            // Strictly read only the back face (never touches front output face -> zero self-feedback)
            BlockPos backPos = worldPosition.relative(backFace);
            rawStrength = level.isLoaded(backPos) ? level.getSignal(backPos, backFace) : lastInputStrength;
        } else {
            // READ mode: best signal across all 6 faces
            int best = 0;
            for (Direction dir : Direction.values()) {
                BlockPos neighbor = worldPosition.relative(dir);
                if (level.isLoaded(neighbor)) {
                    best = Math.max(best, level.getSignal(neighbor, dir));
                }
            }
            rawStrength = best;
        }

        updateInputOutputs(Math.max(0, Math.min(15, rawStrength)));
    }

    private void updateInputOutputs(int rawStrength) {
        lastInputStrength = rawStrength;
        double scaled = inputScaler.toWireNumber(rawStrength);
        boolean changedA = setOutputValue("InStrength", WireValue.ofNumber(scaled));
        boolean changedB = setOutputValue("InActive", WireValue.ofBoolean(rawStrength > 0));
        if (changedA || changedB) {
            notifyOutputsChanged();
            syncVisualThrottled();
        }
    }

    public void serverTick() {
        if (level == null || level.isClientSide) {
            return;
        }
        // Comparator containers don't always trigger neighborChanged when inventory changes without a comparator block
        if (comparatorMode && directionMode != DirectionMode.WRITE && (level.getGameTime() % 2 == 0)) {
            pollRedstoneInput();
        }
        // Flush any rate-limited Redstone transition once cooldown elapses
        if (hasPendingTransition && directionMode != DirectionMode.READ) {
            tryCommitOutputStrength(pendingStrength);
        }
    }

    private void tryCommitOutputStrength(int targetStrength) {
        if (level == null || level.isClientSide) {
            return;
        }
        int clamped = Math.max(0, Math.min(15, targetStrength));
        if (clamped == emittedStrength) {
            hasPendingTransition = false;
            return;
        }
        int minTicks = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.redstoneMinTransitionTicks.get()
                : 2;
        long now = level.getGameTime();
        if (!rateLimiter.canTransition(now, minTicks)) {
            pendingStrength = clamped;
            hasPendingTransition = true;
            return;
        }
        emittedStrength = clamped;
        pendingStrength = clamped;
        hasPendingTransition = false;
        rateLimiter.recordTransition(now);
        setChanged();
        notifyRedstoneNeighbors(false);
        syncVisualThrottled();
    }

    private void notifyRedstoneNeighbors(boolean allSides) {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        level.updateNeighborsAt(worldPosition, state.getBlock());
        if (allSides || directionMode == DirectionMode.WRITE) {
            for (Direction dir : Direction.values()) {
                BlockPos adj = worldPosition.relative(dir);
                if (level.isLoaded(adj)) {
                    level.neighborChanged(adj, state.getBlock(), worldPosition);
                    if (strongPower || allSides) {
                        level.updateNeighborsAt(adj, state.getBlock());
                    }
                }
            }
        } else {
            Direction outputFace = state.getValue(AbstractWireBlock.FACING);
            BlockPos frontPos = worldPosition.relative(outputFace);
            if (level.isLoaded(frontPos)) {
                level.neighborChanged(frontPos, state.getBlock(), worldPosition);
                if (strongPower) {
                    level.updateNeighborsAt(frontPos, state.getBlock());
                }
            }
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        if (directionMode != DirectionMode.READ) {
            double desired = context.getInput("OutStrength").asNumber();
            int nextStrength = outputScaler.toRedstoneStrength(desired, emittedStrength);
            tryCommitOutputStrength(nextStrength);
        }
        // Refresh output wire ports from last polled Redstone strength
        double scaledIn = inputScaler.toWireNumber(lastInputStrength);
        boolean c1 = setOutputValue("InStrength", WireValue.ofNumber(scaledIn));
        boolean c2 = setOutputValue("InActive", WireValue.ofBoolean(lastInputStrength > 0));
        return c1 || c2;
    }

    @Override
    public String getInspectTitle() {
        String base = customLabel.isEmpty() ? "Redstone Bridge" : customLabel;
        return base + " [" + directionMode.serializedName() + "]";
    }

    @Override
    public String getExtraStatusBadge() {
        if (level != null && rateLimiter.isRateLimited(level.getGameTime())) {
            return "Rate Limited";
        }
        return "";
    }

    @Override
    public void appendJadeSummary(java.util.List<net.minecraft.network.chat.Component> lines, int slot) {
        if (!customLabel.isEmpty()) {
            lines.add(net.minecraft.network.chat.Component.literal("Label: " + customLabel)
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        String flags = (strongPower ? " | Strong" : " | Weak") + (comparatorMode ? " | Comparator" : "");
        lines.add(net.minecraft.network.chat.Component.literal("Mode: " + directionMode.serializedName() + flags)
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        lines.add(net.minecraft.network.chat.Component.literal("Redstone In: " + lastInputStrength + " | Out: " + emittedStrength)
                .withStyle(net.minecraft.ChatFormatting.RED));
    }

    @Override
    public String getClipboardKey() {
        return "create_brasswire_redstone_bridge";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        tag.putString("DirMode", directionMode.serializedName());
        tag.putBoolean("Comparator", comparatorMode);
        tag.putBoolean("StrongPower", strongPower);
        tag.put("InScaler", writeScaler(inputScaler));
        tag.put("OutScaler", writeScaler(outputScaler));
        tag.putString("Label", customLabel);
        return true;
    }

    @Override
    public boolean readFromClipboard(
            HolderLookup.Provider registries,
            CompoundTag tag,
            Player player,
            Direction side,
            boolean simulate
    ) {
        if (!tag.contains("DirMode")) {
            return false;
        }
        if (!simulate) {
            configure(
                    DirectionMode.byName(tag.getString("DirMode")),
                    tag.getBoolean("Comparator"),
                    !tag.contains("StrongPower") || tag.getBoolean("StrongPower"),
                    readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT),
                    readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW),
                    tag.getString("Label")
            );
        }
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            pollRedstoneInput();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("DirMode", directionMode.serializedName());
        tag.putBoolean("Comparator", comparatorMode);
        tag.putBoolean("StrongPower", strongPower);
        tag.put("InScaler", writeScaler(inputScaler));
        tag.put("OutScaler", writeScaler(outputScaler));
        tag.putInt("LastIn", lastInputStrength);
        tag.putInt("Emitted", emittedStrength);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        directionMode = DirectionMode.byName(tag.getString("DirMode"));
        comparatorMode = tag.getBoolean("Comparator");
        strongPower = !tag.contains("StrongPower") || tag.getBoolean("StrongPower");
        inputScaler = readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
        outputScaler = readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
        lastInputStrength = Math.max(0, Math.min(15, tag.getInt("LastIn")));
        emittedStrength = Math.max(0, Math.min(15, tag.getInt("Emitted")));
        pendingStrength = emittedStrength;
        hasPendingTransition = false;
    }

    public static CompoundTag writeScaler(AnalogScaler scaler) {
        CompoundTag t = new CompoundTag();
        t.putString("Mode", scaler.mode().serializedName());
        t.putDouble("Min", scaler.min());
        t.putDouble("Max", scaler.max());
        t.putDouble("Hyst", scaler.hysteresisDeadband());
        return t;
    }

    public static AnalogScaler readScaler(CompoundTag t, AnalogScaler fallback) {
        if (t == null || t.isEmpty()) {
            return fallback;
        }
        return new AnalogScaler(
                AnalogScaleMode.byName(t.getString("Mode")),
                t.getDouble("Min"),
                t.getDouble("Max"),
                t.getDouble("Hyst")
        );
    }
}

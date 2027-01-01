package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.analog.AnalogScaleMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 multi-slot Analog (0-15) Redstone <-> Brasswire bridge block entity (up to 9 chips per face).
 */
public class RedstoneBridgeBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    public enum DirectionMode {
        READ("read"),
        WRITE("write"),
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

    public static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("OutStrength", 0.0),
            PortSpec.numberOutput("InStrength"),
            PortSpec.numberOutput("InActive")
    );

    public static int defaultInputMask(DirectionMode mode) {
        if (mode == DirectionMode.READ) {
            return RedstoneSideConfig.MASK_ALL;
        }
        if (mode == DirectionMode.WRITE) {
            return RedstoneSideConfig.MASK_NONE;
        }
        return RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK;
    }

    public static int defaultOutputMask(DirectionMode mode) {
        if (mode == DirectionMode.WRITE) {
            return RedstoneSideConfig.MASK_ALL;
        }
        if (mode == DirectionMode.READ) {
            return RedstoneSideConfig.MASK_NONE;
        }
        return RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK;
    }

    public static RedstoneSideConfig.SurfaceMount toSurfaceMount(AttachFace face) {
        return switch (face) {
            case FLOOR -> RedstoneSideConfig.SurfaceMount.FLOOR;
            case CEILING -> RedstoneSideConfig.SurfaceMount.CEILING;
            case WALL -> RedstoneSideConfig.SurfaceMount.WALL;
        };
    }

    public static RedstoneSideConfig.WorldSide toWorldSide(Direction dir) {
        return switch (dir) {
            case DOWN -> RedstoneSideConfig.WorldSide.DOWN;
            case UP -> RedstoneSideConfig.WorldSide.UP;
            case NORTH -> RedstoneSideConfig.WorldSide.NORTH;
            case SOUTH -> RedstoneSideConfig.WorldSide.SOUTH;
            case WEST -> RedstoneSideConfig.WorldSide.WEST;
            case EAST -> RedstoneSideConfig.WorldSide.EAST;
        };
    }

    public static Direction toDirection(RedstoneSideConfig.WorldSide side) {
        return switch (side) {
            case DOWN -> Direction.DOWN;
            case UP -> Direction.UP;
            case NORTH -> Direction.NORTH;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
            case EAST -> Direction.EAST;
        };
    }

    public static Direction resolveWorldDirection(BlockState state, RedstoneSideConfig.RelativeSide rel) {
        AttachFace face = state.hasProperty(AbstractWireBlock.FACE)
                ? state.getValue(AbstractWireBlock.FACE)
                : AttachFace.WALL;
        Direction facing = state.hasProperty(AbstractWireBlock.FACING)
                ? state.getValue(AbstractWireBlock.FACING)
                : Direction.NORTH;
        return toDirection(RedstoneSideConfig.resolveWorldSide(toSurfaceMount(face), toWorldSide(facing), rel));
    }

    public static RedstoneSideConfig.RelativeSide resolveRelativeSide(BlockState state, Direction worldDir) {
        AttachFace face = state.hasProperty(AbstractWireBlock.FACE)
                ? state.getValue(AbstractWireBlock.FACE)
                : AttachFace.WALL;
        Direction facing = state.hasProperty(AbstractWireBlock.FACING)
                ? state.getValue(AbstractWireBlock.FACING)
                : Direction.NORTH;
        return RedstoneSideConfig.resolveRelativeSide(toSurfaceMount(face), toWorldSide(facing), toWorldSide(worldDir));
    }

    public final class BridgeSlot implements WireNode {
        private final int slotIndex;
        private boolean occupied = false;
        private String label = "";
        private DirectionMode directionMode = DirectionMode.DIRECTIONAL_SPLIT;
        private boolean comparatorMode = false;
        private boolean strongPower = true;
        private int inputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK;
        private int outputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK;
        private AnalogScaler inputScaler = AnalogScaler.DEFAULT_RAW_EXACT;
        private AnalogScaler outputScaler = AnalogScaler.DEFAULT_RAW;

        private int lastInputStrength = 0;
        private int emittedStrength = 0;
        private int pendingStrength = 0;
        private boolean hasPendingTransition = false;
        private final TransitionRateLimiter rateLimiter = new TransitionRateLimiter();

        private final Map<String, WireConnection> conns = new LinkedHashMap<>();
        private final Map<String, WireValue> cached = new LinkedHashMap<>();
        private final Map<String, WireValue> consts = new LinkedHashMap<>();
        private final Map<String, WireValue> outs = new LinkedHashMap<>();

        BridgeSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public boolean isOccupied() { return occupied; }
        public String getLabel() { return label; }
        public DirectionMode getDirectionMode() { return directionMode; }
        public boolean isComparatorMode() { return comparatorMode; }
        public boolean isStrongPower() { return strongPower; }
        public int getInputSidesMask() { return inputSidesMask; }
        public int getOutputSidesMask() { return outputSidesMask; }
        public AnalogScaler getInputScaler() { return inputScaler; }
        public AnalogScaler getOutputScaler() { return outputScaler; }
        public int getLastInputStrength() { return lastInputStrength; }
        public int getEmittedStrength() { return emittedStrength; }

        void reset() {
            clear();
            occupied = true;
        }

        void clear() {
            occupied = false;
            label = "";
            directionMode = DirectionMode.DIRECTIONAL_SPLIT;
            comparatorMode = false;
            strongPower = true;
            inputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK;
            outputSidesMask = RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK;
            inputScaler = AnalogScaler.DEFAULT_RAW_EXACT;
            outputScaler = AnalogScaler.DEFAULT_RAW;
            lastInputStrength = 0;
            emittedStrength = 0;
            pendingStrength = 0;
            hasPendingTransition = false;
            conns.clear();
            cached.clear();
            consts.clear();
            outs.clear();
        }

        public SlotVisual toVisual() {
            if (!occupied) return SlotVisual.EMPTY;
            boolean active = switch (directionMode) {
                case READ -> lastInputStrength > 0;
                case WRITE -> emittedStrength > 0;
                case DIRECTIONAL_SPLIT -> lastInputStrength > 0 || emittedStrength > 0;
            };
            String key = switch (directionMode) {
                case READ -> active ? "rs_read_on" : "rs_read_off";
                case WRITE -> active ? "rs_write_on" : "rs_write_off";
                case DIRECTIONAL_SPLIT -> active ? "rs_split_on" : "rs_split_off";
            };
            return SlotVisual.of(key);
        }

        boolean canConnectOnSide(BlockState state, Direction querySide) {
            if (!occupied) return false;
            Direction faceBeingQueried = querySide.getOpposite();
            RedstoneSideConfig.RelativeSide rel = resolveRelativeSide(state, faceBeingQueried);
            return RedstoneSideConfig.canConnectOn(
                    directionMode == DirectionMode.READ,
                    directionMode == DirectionMode.WRITE,
                    inputSidesMask,
                    outputSidesMask,
                    rel
            );
        }

        int getEmittedSignal(BlockState state, Direction querySide) {
            if (!occupied || directionMode == DirectionMode.READ || emittedStrength <= 0) {
                return 0;
            }
            Direction targetFace = querySide.getOpposite();
            RedstoneSideConfig.RelativeSide rel = resolveRelativeSide(state, targetFace);
            return RedstoneSideConfig.allowsOutputOn(false, outputSidesMask, rel) ? emittedStrength : 0;
        }

        void configure(
                DirectionMode mode,
                boolean comparator,
                boolean strong,
                int newInputMask,
                int newOutputMask,
                AnalogScaler inScaler,
                AnalogScaler outScaler,
                String newLabel
        ) {
            DirectionMode prevMode = this.directionMode;
            boolean prevStrong = this.strongPower;
            int prevOutMask = this.outputSidesMask;
            this.directionMode = mode == null ? DirectionMode.DIRECTIONAL_SPLIT : mode;
            this.comparatorMode = comparator;
            this.strongPower = strong;
            this.inputSidesMask = RedstoneSideConfig.sanitizeMask(newInputMask);
            this.outputSidesMask = RedstoneSideConfig.sanitizeMask(newOutputMask);
            this.inputScaler = inScaler == null ? AnalogScaler.DEFAULT_RAW_EXACT : inScaler;
            this.outputScaler = outScaler == null ? AnalogScaler.DEFAULT_RAW : outScaler;
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);

            if (this.directionMode == DirectionMode.READ && emittedStrength != 0) {
                emittedStrength = 0;
                pendingStrength = 0;
                hasPendingTransition = false;
                notifyRedstoneNeighbors(true);
            } else if (prevMode != this.directionMode || prevStrong != this.strongPower || prevOutMask != this.outputSidesMask) {
                notifyRedstoneNeighbors(true);
            }
            pollInput();
            refreshComparatorPollSchedule();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        void pollInput() {
            if (!occupied || level == null || level.isClientSide) return;
            if (directionMode == DirectionMode.WRITE || inputSidesMask == RedstoneSideConfig.MASK_NONE) {
                updateInputOutputs(0);
                return;
            }
            BlockState state = getBlockState();
            int best = 0;
            boolean sawAnyLoaded = false;
            for (RedstoneSideConfig.RelativeSide rel : RedstoneSideConfig.RelativeSide.values()) {
                if (!RedstoneSideConfig.hasSide(inputSidesMask, rel)) {
                    continue;
                }
                Direction dir = resolveWorldDirection(state, rel);
                BlockPos neighbor = worldPosition.relative(dir);
                if (!level.isLoaded(neighbor)) {
                    continue;
                }
                sawAnyLoaded = true;
                int signal;
                if (comparatorMode) {
                    BlockState neighborState = level.getBlockState(neighbor);
                    signal = neighborState.hasAnalogOutputSignal()
                            ? neighborState.getAnalogOutputSignal(level, neighbor)
                            : level.getSignal(neighbor, dir);
                } else {
                    signal = level.getSignal(neighbor, dir);
                }
                best = RedstoneSideConfig.combineStrongestSignal(best, signal);
            }
            if (!sawAnyLoaded) {
                return;
            }
            updateInputOutputs(best);
        }

        private void updateInputOutputs(int rawStrength) {
            boolean visualChanged = (lastInputStrength > 0) != (rawStrength > 0);
            lastInputStrength = rawStrength;
            double scaled = inputScaler.toWireNumber(rawStrength);
            boolean c1 = setOut("InStrength", WireValue.ofNumber(scaled));
            boolean c2 = setOut("InActive", WireValue.ofBoolean(rawStrength > 0));
            if (c1 || c2 || visualChanged) {
                if (c1 || c2) notifyOutputsChanged(slotIndex);
                syncVisualThrottled();
            }
        }

        boolean needsComparatorPoll() {
            return occupied && comparatorMode && directionMode != DirectionMode.WRITE;
        }

        boolean tickPendingTransition() {
            if (!occupied || level == null || level.isClientSide) return false;
            if (hasPendingTransition && directionMode != DirectionMode.READ) {
                tryCommitOutputStrength(pendingStrength);
                return hasPendingTransition;
            }
            return false;
        }

        private void tryCommitOutputStrength(int targetStrength) {
            if (level == null || level.isClientSide) return;
            int clamped = Math.max(0, Math.min(15, targetStrength));
            if (clamped == emittedStrength) {
                hasPendingTransition = false;
                return;
            }
            int minTicks = BrasswireConfig.SERVER_SPEC.isLoaded()
                    ? BrasswireConfig.SERVER.redstoneMinTransitionTicks.get() : 2;
            long now = level.getGameTime();
            if (!rateLimiter.canTransition(now, minTicks)) {
                pendingStrength = clamped;
                hasPendingTransition = true;
                requestActiveTick();
                return;
            }
            emittedStrength = clamped;
            pendingStrength = clamped;
            hasPendingTransition = false;
            rateLimiter.recordTransition(now);
            setChanged();
            notifyRedstoneNeighbors(directionMode == DirectionMode.WRITE);
            syncVisualThrottled();
        }

        private boolean setOut(String portId, WireValue val) {
            WireValue clean = val == null ? WireValue.ZERO : val;
            return !Objects.equals(outs.put(portId, clean), clean);
        }

        @Override public List<PortSpec> getPorts() { return PORTS; }

        @Override
        public WireValue getOutputValue(String portId) {
            WireValue v = outs.get(portId);
            if (v != null) return v;
            PortSpec spec = findPort(portId, PortDirection.OUTPUT);
            return spec != null ? spec.defaultValue() : WireValue.ZERO;
        }

        @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(conns); }
        @Override public WireValue getCachedInputValue(String id) { return cached.get(id); }
        @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cached.remove(id); else cached.put(id, v); }
        @Override public WireValue getConstantOverride(String id) { return consts.get(id); }

        @Override
        public boolean evaluate(WireEvaluationContext context) {
            if (directionMode != DirectionMode.READ) {
                double desired = context.getInput("OutStrength").asNumber();
                int nextStrength = outputScaler.toRedstoneStrength(desired, emittedStrength);
                tryCommitOutputStrength(nextStrength);
            }
            double scaledIn = inputScaler.toWireNumber(lastInputStrength);
            boolean c1 = setOut("InStrength", WireValue.ofNumber(scaledIn));
            boolean c2 = setOut("InActive", WireValue.ofBoolean(lastInputStrength > 0));
            return c1 || c2;
        }

        void setConnection(String inPort, WireConnection conn) {
            if (conn == null) { conns.remove(inPort); cached.remove(inPort); }
            else conns.put(inPort, conn);
            registerInHost();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        boolean removeConnection(String inPort) {
            WireConnection rem = conns.remove(inPort);
            cached.remove(inPort);
            if (rem != null) {
                registerInHost();
                markDirtyAndSchedule(slotIndex);
                syncToClientsImmediate();
                return true;
            }
            return false;
        }

        void removeConnectionInternal(String inPort) {
            if (conns.remove(inPort) != null) {
                cached.remove(inPort);
                setChanged();
                syncToClientsImmediate();
            }
        }

        String getInspectTitle() {
            String prefix = getOccupiedCount() > 1 ? "[#" + (slotIndex + 1) + "] " : "";
            String base = label.isEmpty() ? "Redstone Bridge" : label;
            return prefix + base + " [" + directionMode.serializedName() + "]";
        }

        String getBadge() {
            return (level != null && rateLimiter.isRateLimited(level.getGameTime())) ? "Rate Limited" : "";
        }

        void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            if (!label.isEmpty()) {
                lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            }
            String flags = (strongPower ? " | Strong" : " | Weak") + (comparatorMode ? " | Comparator" : "");
            lines.add(Component.literal("Mode: " + directionMode.serializedName() + flags + slotTag)
                    .withStyle(ChatFormatting.GOLD));
            lines.add(Component.literal("In [" + RedstoneSideConfig.formatMaskSummary(inputSidesMask) + "]: "
                    + lastInputStrength + " | Out [" + RedstoneSideConfig.formatMaskSummary(outputSidesMask) + "]: "
                    + emittedStrength).withStyle(ChatFormatting.RED));
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            if (!label.isEmpty()) t.putString("Label", label);
            t.putString("DirMode", directionMode.serializedName());
            t.putBoolean("Comparator", comparatorMode);
            t.putBoolean("StrongPower", strongPower);
            t.putInt("InSides", inputSidesMask);
            t.putInt("OutSides", outputSidesMask);
            t.put("InScaler", writeScaler(inputScaler));
            t.put("OutScaler", writeScaler(outputScaler));
            t.putInt("LastIn", lastInputStrength);
            t.putInt("Emitted", emittedStrength);
            if (!conns.isEmpty()) t.put("Connections", writeConnectionsTag(conns));
            if (!cached.isEmpty()) t.put("CachedInputs", writeValueMapTag(cached));
            if (!consts.isEmpty()) t.put("Constants", writeValueMapTag(consts));
            if (!outs.isEmpty()) t.put("Outputs", writeValueMapTag(outs));
            return t;
        }

        void load(CompoundTag t) {
            clear();
            occupied = true;
            label = t.getString("Label");
            directionMode = DirectionMode.byName(t.getString("DirMode"));
            comparatorMode = t.getBoolean("Comparator");
            strongPower = !t.contains("StrongPower") || t.getBoolean("StrongPower");
            inputSidesMask = t.contains("InSides")
                    ? RedstoneSideConfig.sanitizeMask(t.getInt("InSides"))
                    : defaultInputMask(directionMode);
            outputSidesMask = t.contains("OutSides")
                    ? RedstoneSideConfig.sanitizeMask(t.getInt("OutSides"))
                    : defaultOutputMask(directionMode);
            inputScaler = readScaler(t.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
            outputScaler = readScaler(t.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
            lastInputStrength = Math.max(0, Math.min(15, t.getInt("LastIn")));
            emittedStrength = Math.max(0, Math.min(15, t.getInt("Emitted")));
            pendingStrength = emittedStrength;
            readConnectionsTag(t, "Connections", conns);
            readValueMapTag(t, "CachedInputs", cached);
            readValueMapTag(t, "Constants", consts);
            readValueMapTag(t, "Outputs", outs);
        }
    }

    private final BridgeSlot[] slots = new BridgeSlot[ChipGridGeometry.MAX_SLOTS];

    public RedstoneBridgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.REDSTONE_BRIDGE.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i] = new BridgeSlot(i);
        }
        slots[4].reset();
    }

    public BridgeSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) slots[i].clear();
        slots[clamped].reset();
        registerInHost();
        slots[clamped].pollInput();
        refreshComparatorPollSchedule();
        markDirtyAndSchedule(clamped);
        syncToClientsImmediate();
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) return false;
        slots[clamped].reset();
        registerInHost();
        slots[clamped].pollInput();
        refreshComparatorPollSchedule();
        markDirtyAndSchedule(clamped);
        syncToClientsImmediate();
        return true;
    }

    @Override
    public ItemStack removeChipSlot(int slot) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (!slots[clamped].isOccupied()) return ItemStack.EMPTY;
        slots[clamped].clear();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), clamped));
        }
        refreshComparatorPollSchedule();
        notifyRedstoneNeighbors(true);
        syncToClientsImmediate();
        return new ItemStack(ModItems.REDSTONE_BRIDGE.get());
    }

    public void configureSlot(
            int slot,
            DirectionMode mode,
            boolean comparator,
            boolean strong,
            int inputSidesMask,
            int outputSidesMask,
            AnalogScaler inScaler,
            AnalogScaler outScaler,
            String label
    ) {
        BridgeSlot bs = getSlot(slot);
        if (bs.isOccupied()) {
            bs.configure(mode, comparator, strong, inputSidesMask, outputSidesMask, inScaler, outScaler, label);
        }
    }

    public boolean canConnectRedstoneOnSide(BlockState state, Direction querySide) {
        for (BridgeSlot bs : slots) {
            if (bs.canConnectOnSide(state, querySide)) return true;
        }
        return false;
    }

    public int getEmittedSignal(BlockState state, Direction querySide) {
        int max = 0;
        for (BridgeSlot bs : slots) {
            max = RedstoneSideConfig.combineStrongestSignal(max, bs.getEmittedSignal(state, querySide));
        }
        return max;
    }

    public int getEmittedDirectSignal(BlockState state, Direction querySide) {
        int max = 0;
        for (BridgeSlot bs : slots) {
            if (bs.isStrongPower()) {
                max = RedstoneSideConfig.combineStrongestSignal(max, bs.getEmittedSignal(state, querySide));
            }
        }
        return max;
    }

    public void pollRedstoneInput() {
        for (BridgeSlot bs : slots) {
            bs.pollInput();
        }
    }

    private void refreshComparatorPollSchedule() {
        if (level == null || level.isClientSide) return;
        for (BridgeSlot bs : slots) {
            if (bs.needsComparatorPoll()) {
                registerScheduledPoll(2);
                return;
            }
        }
        unregisterScheduledPoll();
    }

    @Override
    public boolean onScheduledActiveTick() {
        boolean anyPending = false;
        for (BridgeSlot bs : slots) {
            if (bs.tickPendingTransition()) {
                anyPending = true;
            }
        }
        return anyPending;
    }

    @Override
    public void onScheduledPoll(long gameTime) {
        for (BridgeSlot bs : slots) {
            if (bs.needsComparatorPoll()) {
                bs.pollInput();
            }
        }
    }

    private void notifyRedstoneNeighbors(boolean allSides) {
        if (level == null || level.isClientSide) return;
        BlockState state = getBlockState();
        level.updateNeighborsAt(worldPosition, state.getBlock());
        boolean anyStrong = false;
        int combinedOutMask = allSides ? RedstoneSideConfig.MASK_ALL : RedstoneSideConfig.MASK_NONE;
        for (BridgeSlot bs : slots) {
            if (bs.isOccupied()) {
                if (bs.isStrongPower()) anyStrong = true;
                if (bs.getDirectionMode() != DirectionMode.READ) {
                    combinedOutMask |= bs.getOutputSidesMask();
                }
            }
        }
        for (RedstoneSideConfig.RelativeSide rel : RedstoneSideConfig.RelativeSide.values()) {
            if (!RedstoneSideConfig.hasSide(combinedOutMask, rel)) {
                continue;
            }
            Direction dir = resolveWorldDirection(state, rel);
            BlockPos adj = worldPosition.relative(dir);
            if (level.isLoaded(adj)) {
                level.neighborChanged(adj, state.getBlock(), worldPosition);
                if (anyStrong || allSides) level.updateNeighborsAt(adj, state.getBlock());
            }
        }
    }

    @Override public int getSlotCount() { return ChipGridGeometry.MAX_SLOTS; }
    @Override public boolean isSlotOccupied(int slot) { return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied(); }
    @Override public WireNode getNodeForSlot(int slot) { return isSlotOccupied(slot) ? slots[slot] : null; }
    @Override public SlotVisual getSlotVisual(int slot) { return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY; }
    @Override public void setConnection(int slot, String inPort, WireConnection conn) { if (isSlotOccupied(slot)) slots[slot].setConnection(inPort, conn); }
    @Override public boolean removeConnection(int slot, String inPort) { return isSlotOccupied(slot) && slots[slot].removeConnection(inPort); }
    @Override public void removeConnectionInternal(int slot, String inPort) { if (slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS) slots[slot].removeConnectionInternal(inPort); }

    @Override
    protected boolean transformAllSlotConnections(
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.port.GridPos> offsetTransform,
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> centeredVecTransform
    ) {
        boolean changed = false;
        for (BridgeSlot bs : slots) {
            if (bs.isOccupied() && com.exotria.createbrasswire.core.port.OffsetTransformUtil.transformConnectionMap(bs.conns, offsetTransform, centeredVecTransform)) {
                changed = true;
            }
        }
        return changed;
    }
    @Override
    public boolean isSlotStateful(int slot) {
        if (!isSlotOccupied(slot)) {
            return false;
        }
        BridgeSlot bs = getSlot(slot);
        return com.exotria.createbrasswire.core.tool.ChipStatePolicy.hasCustomLabel(bs.label)
                || bs.directionMode != DirectionMode.DIRECTIONAL_SPLIT
                || bs.comparatorMode
                || !bs.strongPower
                || bs.inputSidesMask != RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK
                || bs.outputSidesMask != RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK
                || !Objects.equals(bs.inputScaler, AnalogScaler.DEFAULT_RAW_EXACT)
                || !Objects.equals(bs.outputScaler, AnalogScaler.DEFAULT_RAW);
    }

    @Override
    public com.exotria.createbrasswire.content.tool.SavedChipData createSavedChipData(int slot) {
        if (!isSlotOccupied(slot) || !isSlotStateful(slot)) {
            return null;
        }
        BridgeSlot bs = getSlot(slot);
        CompoundTag tag = new CompoundTag();
        tag.putString("Kind", com.exotria.createbrasswire.content.base.ChipSlotKind.REDSTONE_BRIDGE.serializedName());
        tag.putString("DirMode", bs.directionMode.serializedName());
        tag.putBoolean("Comparator", bs.comparatorMode);
        tag.putBoolean("StrongPower", bs.strongPower);
        tag.putInt("InSides", bs.inputSidesMask);
        tag.putInt("OutSides", bs.outputSidesMask);
        tag.put("InScaler", writeScaler(bs.inputScaler));
        tag.put("OutScaler", writeScaler(bs.outputScaler));
        tag.putString("Label", bs.label);
        return com.exotria.createbrasswire.content.tool.SavedChipData.of("block:redstone_bridge", bs.label, tag);
    }

    @Override
    public void applySavedChipData(int slot, com.exotria.createbrasswire.content.tool.SavedChipData data) {
        if (data == null || data.isEmpty() || !isSlotOccupied(slot)) {
            return;
        }
        CompoundTag tag = data.configTagCopy();
        if (!tag.contains("DirMode")) {
            return;
        }
        DirectionMode mode = DirectionMode.byName(tag.getString("DirMode"));
        configureSlot(
                slot,
                mode,
                tag.getBoolean("Comparator"),
                !tag.contains("StrongPower") || tag.getBoolean("StrongPower"),
                tag.contains("InSides") ? tag.getInt("InSides") : defaultInputMask(mode),
                tag.contains("OutSides") ? tag.getInt("OutSides") : defaultOutputMask(mode),
                tag.contains("InScaler", Tag.TAG_COMPOUND)
                        ? readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT)
                        : AnalogScaler.DEFAULT_RAW_EXACT,
                tag.contains("OutScaler", Tag.TAG_COMPOUND)
                        ? readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW)
                        : AnalogScaler.DEFAULT_RAW,
                tag.getString("Label")
        );
    }

    @Override public String getInspectTitle(int slot) { return getSlot(slot).getInspectTitle(); }
    @Override public String getExtraStatusBadge(int slot) { return getSlot(slot).getBadge(); }
    @Override public void appendJadeSummary(List<Component> lines, int slot) { if (isSlotOccupied(slot)) slots[slot].appendJade(lines); }
    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public boolean evaluate(WireEvaluationContext context) { return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].evaluate(context); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            pollRedstoneInput();
            refreshComparatorPollSchedule();
        }
    }

    @Override public String getClipboardKey() { return "create_brasswire_redstone_bridge"; }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        BridgeSlot bs = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
        tag.putString("DirMode", bs.directionMode.serializedName());
        tag.putBoolean("Comparator", bs.comparatorMode);
        tag.putBoolean("StrongPower", bs.strongPower);
        tag.putInt("InSides", bs.inputSidesMask);
        tag.putInt("OutSides", bs.outputSidesMask);
        tag.put("InScaler", writeScaler(bs.inputScaler));
        tag.put("OutScaler", writeScaler(bs.outputScaler));
        tag.putString("Label", bs.label);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("DirMode")) return false;
        if (!simulate) {
            int s = ChipGridGeometry.firstOccupiedSlot(getOccupiedMask());
            DirectionMode mode = DirectionMode.byName(tag.getString("DirMode"));
            configureSlot(
                    s,
                    mode,
                    tag.getBoolean("Comparator"),
                    !tag.contains("StrongPower") || tag.getBoolean("StrongPower"),
                    tag.contains("InSides") ? tag.getInt("InSides") : defaultInputMask(mode),
                    tag.contains("OutSides") ? tag.getInt("OutSides") : defaultOutputMask(mode),
                    readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT),
                    readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW),
                    tag.getString("Label")
            );
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (BridgeSlot bs : slots) {
            if (bs.isOccupied()) list.add(bs.save());
        }
        tag.put("Slots", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (BridgeSlot bs : slots) bs.clear();
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) {
                    slots[idx].load(st);
                }
            }
        } else if (tag.contains("DirMode")) {
            slots[4].load(tag);
        }
        if (getOccupiedMask() == 0) slots[4].reset();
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
        if (t == null || t.isEmpty()) return fallback;
        return new AnalogScaler(
                AnalogScaleMode.byName(t.getString("Mode")),
                t.getDouble("Min"),
                t.getDouble("Max"),
                t.getDouble("Hyst")
        );
    }
}

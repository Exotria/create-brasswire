package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity.DirectionMode;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.RedstoneSideConfig;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 panel module bridging 0–15 analog/digital Redstone and Brasswire signals with per-side
 * masks, comparator polling, strong/weak emission, and transition rate limiting.
 */
public final class RedstoneBridgeSlotModule implements ChipSlotModule {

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

    public DirectionMode getDirectionMode() {
        return directionMode;
    }

    public boolean isComparatorMode() {
        return comparatorMode;
    }

    public boolean isStrongPower() {
        return strongPower;
    }

    public int getInputSidesMask() {
        return inputSidesMask;
    }

    public int getOutputSidesMask() {
        return outputSidesMask;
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
            ChipModuleHost host,
            int slotIndex,
            DirectionMode mode,
            boolean comparator,
            boolean strong,
            int inSidesMask,
            int outSidesMask,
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
        this.inputSidesMask = RedstoneSideConfig.sanitizeMask(inSidesMask);
        this.outputSidesMask = RedstoneSideConfig.sanitizeMask(outSidesMask);
        this.inputScaler = inScaler == null ? AnalogScaler.DEFAULT_RAW_EXACT : inScaler;
        this.outputScaler = outScaler == null ? AnalogScaler.DEFAULT_RAW : outScaler;
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));

        if (this.directionMode == DirectionMode.READ && emittedStrength != 0) {
            emittedStrength = 0;
            pendingStrength = 0;
            hasPendingTransition = false;
            host.notifyHostRedstoneNeighbors(true);
        } else if (prevMode != this.directionMode || prevStrong != this.strongPower || prevOutMask != this.outputSidesMask) {
            host.notifyHostRedstoneNeighbors(true);
        }
        pollRedstoneInput(host, slotIndex);
        host.refreshHostPollSchedule();
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.REDSTONE_BRIDGE;
    }

    @Override
    public String catalogEntryId() {
        return "block:redstone_bridge";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.REDSTONE_BRIDGE.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return RedstoneBridgeBlockEntity.PORTS;
    }

    @Override
    public SlotVisual toVisual() {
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

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label)
                || directionMode != DirectionMode.DIRECTIONAL_SPLIT
                || comparatorMode
                || !strongPower
                || inputSidesMask != RedstoneSideConfig.DEFAULT_SPLIT_INPUT_MASK
                || outputSidesMask != RedstoneSideConfig.DEFAULT_SPLIT_OUTPUT_MASK
                || !Objects.equals(inputScaler, AnalogScaler.DEFAULT_RAW_EXACT)
                || !Objects.equals(outputScaler, AnalogScaler.DEFAULT_RAW);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (!host.isContraptionHost()) {
            pollRedstoneInput(host, slotIndex);
            host.refreshHostPollSchedule();
        }
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        if (!host.isContraptionHost()) {
            pollRedstoneInput(host, slotIndex);
            host.refreshHostPollSchedule();
        }
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        if (!host.isContraptionHost()) {
            host.refreshHostPollSchedule();
            host.notifyHostRedstoneNeighbors(true);
        }
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        if (directionMode != DirectionMode.READ) {
            double desired = context.getInput("OutStrength").asNumber();
            int nextStrength = outputScaler.toRedstoneStrength(desired, emittedStrength);
            if (host.isContraptionHost()) {
                int clamped = RedstoneSideConfig.clampStrength(nextStrength);
                if (clamped != emittedStrength) {
                    emittedStrength = clamped;
                    pendingStrength = clamped;
                    hasPendingTransition = false;
                    host.markPersistenceDirty();
                }
            } else {
                tryCommitRedstoneStrength(host, nextStrength);
            }
        }
        double scaledIn = inputScaler.toWireNumber(lastInputStrength);
        boolean c1 = host.setSlotOutput(slotIndex, "InStrength", WireValue.ofNumber(scaledIn));
        boolean c2 = host.setSlotOutput(slotIndex, "InActive", WireValue.ofBoolean(lastInputStrength > 0));
        if (host.isContraptionHost() && (c1 || c2)) {
            host.markPersistenceDirty();
        }
        return c1 || c2;
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        Level level = host.hostLevel();
        if (host.isContraptionHost() || level == null || level.isClientSide) {
            return false;
        }
        if (hasPendingTransition && directionMode != DirectionMode.READ) {
            tryCommitRedstoneStrength(host, pendingStrength);
            return hasPendingTransition;
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return (comparatorMode && directionMode != DirectionMode.WRITE) ? 2 : 0;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (comparatorMode && directionMode != DirectionMode.WRITE) {
            pollRedstoneInput(host, slotIndex);
        }
    }

    @Override
    public boolean isRedstoneBridge() {
        return true;
    }

    @Override
    public boolean isRedstoneStrongPower() {
        return strongPower;
    }

    @Override
    public int redstoneActiveOutputSidesMask() {
        return directionMode != DirectionMode.READ ? outputSidesMask : RedstoneSideConfig.MASK_NONE;
    }

    @Override
    public boolean canConnectRedstoneOnSide(BlockState state, Direction querySide) {
        Direction faceBeingQueried = querySide.getOpposite();
        RedstoneSideConfig.RelativeSide rel = RedstoneBridgeBlockEntity.resolveRelativeSide(state, faceBeingQueried);
        return RedstoneSideConfig.canConnectOn(
                directionMode == DirectionMode.READ,
                directionMode == DirectionMode.WRITE,
                inputSidesMask,
                outputSidesMask,
                rel
        );
    }

    @Override
    public int getRedstoneEmittedSignal(BlockState state, Direction querySide) {
        if (directionMode == DirectionMode.READ || emittedStrength <= 0) {
            return 0;
        }
        Direction targetFace = querySide.getOpposite();
        RedstoneSideConfig.RelativeSide rel = RedstoneBridgeBlockEntity.resolveRelativeSide(state, targetFace);
        return RedstoneSideConfig.allowsOutputOn(false, outputSidesMask, rel) ? emittedStrength : 0;
    }

    @Override
    public void pollRedstoneInput(ChipModuleHost host, int slotIndex) {
        Level level = host.hostLevel();
        BlockState state = host.hostBlockState();
        if (host.isContraptionHost() || level == null || level.isClientSide || state == null) {
            return;
        }
        if (directionMode == DirectionMode.WRITE || inputSidesMask == RedstoneSideConfig.MASK_NONE) {
            updateRedstoneInputOutputs(host, slotIndex, 0);
            return;
        }
        BlockPos pos = host.hostPos();
        int best = 0;
        boolean sawAnyLoaded = false;
        for (RedstoneSideConfig.RelativeSide rel : RedstoneSideConfig.RelativeSide.values()) {
            if (!RedstoneSideConfig.hasSide(inputSidesMask, rel)) {
                continue;
            }
            Direction dir = RedstoneBridgeBlockEntity.resolveWorldDirection(state, rel);
            BlockPos neighbor = pos.relative(dir);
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
        updateRedstoneInputOutputs(host, slotIndex, best);
    }

    private void updateRedstoneInputOutputs(ChipModuleHost host, int slotIndex, int rawStrength) {
        boolean visualChanged = (lastInputStrength > 0) != (rawStrength > 0);
        lastInputStrength = rawStrength;
        double scaled = inputScaler.toWireNumber(rawStrength);
        boolean c1 = host.setSlotOutput(slotIndex, "InStrength", WireValue.ofNumber(scaled));
        boolean c2 = host.setSlotOutput(slotIndex, "InActive", WireValue.ofBoolean(rawStrength > 0));
        if (c1 || c2 || visualChanged) {
            if (c1 || c2) {
                host.notifySlotOutputsChanged(slotIndex);
            }
            if (visualChanged) {
                host.syncVisualsThrottled();
            } else {
                host.markPersistenceDirty();
            }
        }
    }

    private void tryCommitRedstoneStrength(ChipModuleHost host, int targetStrength) {
        Level level = host.hostLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        int clamped = RedstoneSideConfig.clampStrength(targetStrength);
        if (clamped == emittedStrength) {
            hasPendingTransition = false;
            return;
        }
        int minTicks = host.redstoneMinTransitionTicks();
        long now = level.getGameTime();
        if (!rateLimiter.canTransition(now, minTicks)) {
            pendingStrength = clamped;
            hasPendingTransition = true;
            host.requestHostActiveTick();
            return;
        }
        boolean visualChanged = (emittedStrength > 0) != (clamped > 0);
        emittedStrength = clamped;
        pendingStrength = clamped;
        hasPendingTransition = false;
        rateLimiter.recordTransition(now);
        host.markPersistenceDirty();
        host.notifyHostRedstoneNeighbors(false);
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putString("DirMode", directionMode.serializedName());
        tag.putBoolean("Comparator", comparatorMode);
        tag.putBoolean("StrongPower", strongPower);
        tag.putInt("InSides", inputSidesMask);
        tag.putInt("OutSides", outputSidesMask);
        tag.put("InScaler", RedstoneBridgeBlockEntity.writeScaler(inputScaler));
        tag.put("OutScaler", RedstoneBridgeBlockEntity.writeScaler(outputScaler));
        tag.putInt("LastIn", lastInputStrength);
        tag.putInt("Emitted", emittedStrength);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        directionMode = DirectionMode.byName(tag.getString("DirMode"));
        comparatorMode = tag.getBoolean("Comparator");
        strongPower = !tag.contains("StrongPower") || tag.getBoolean("StrongPower");
        inputSidesMask = tag.contains("InSides")
                ? RedstoneSideConfig.sanitizeMask(tag.getInt("InSides"))
                : RedstoneBridgeBlockEntity.defaultInputMask(directionMode);
        outputSidesMask = tag.contains("OutSides")
                ? RedstoneSideConfig.sanitizeMask(tag.getInt("OutSides"))
                : RedstoneBridgeBlockEntity.defaultOutputMask(directionMode);
        inputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
        outputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
        lastInputStrength = RedstoneSideConfig.clampStrength(tag.getInt("LastIn"));
        emittedStrength = RedstoneSideConfig.clampStrength(tag.getInt("Emitted"));
        pendingStrength = emittedStrength;
        hasPendingTransition = false;
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("LastIn");
        tag.remove("Emitted");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        DirectionMode mode = config.contains("DirMode")
                ? DirectionMode.byName(config.getString("DirMode"))
                : directionMode;
        boolean comp = config.contains("Comparator") ? config.getBoolean("Comparator") : comparatorMode;
        boolean strong = config.contains("StrongPower") ? config.getBoolean("StrongPower") : strongPower;
        int inMask = config.contains("InSides")
                ? config.getInt("InSides")
                : RedstoneBridgeBlockEntity.defaultInputMask(mode);
        int outMask = config.contains("OutSides")
                ? config.getInt("OutSides")
                : RedstoneBridgeBlockEntity.defaultOutputMask(mode);
        AnalogScaler inSc = config.contains("InScaler")
                ? RedstoneBridgeBlockEntity.readScaler(config.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT)
                : inputScaler;
        AnalogScaler outSc = config.contains("OutScaler")
                ? RedstoneBridgeBlockEntity.readScaler(config.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW)
                : outputScaler;
        String lbl = config.contains("Label") ? config.getString("Label") : host.getSlotLabel(slotIndex);
        configure(host, slotIndex, mode, comp, strong, inMask, outMask, inSc, outSc, lbl);
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putString("DirMode", directionMode.serializedName());
        tag.putBoolean("Comparator", comparatorMode);
        tag.putBoolean("StrongPower", strongPower);
        tag.putInt("InSides", inputSidesMask);
        tag.putInt("OutSides", outputSidesMask);
        tag.put("InScaler", RedstoneBridgeBlockEntity.writeScaler(inputScaler));
        tag.put("OutScaler", RedstoneBridgeBlockEntity.writeScaler(outputScaler));
        tag.putString("Label", label);
        return true;
    }

    @Override
    public boolean readClipboard(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag tag,
            @Nullable Player player,
            boolean simulate
    ) {
        if (!tag.contains("DirMode")) {
            return false;
        }
        if (simulate) {
            return true;
        }
        DirectionMode mode = DirectionMode.byName(tag.getString("DirMode"));
        configure(
                host,
                slotIndex,
                mode,
                tag.getBoolean("Comparator"),
                !tag.contains("StrongPower") || tag.getBoolean("StrongPower"),
                tag.contains("InSides") ? tag.getInt("InSides") : RedstoneBridgeBlockEntity.defaultInputMask(mode),
                tag.contains("OutSides") ? tag.getInt("OutSides") : RedstoneBridgeBlockEntity.defaultOutputMask(mode),
                RedstoneBridgeBlockEntity.readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT),
                RedstoneBridgeBlockEntity.readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW),
                tag.getString("Label")
        );
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = label.isEmpty() ? "Redstone Bridge" : label;
        return slotPrefix + base + " [" + directionMode.serializedName() + "]";
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        Level level = host.hostLevel();
        return (level != null && rateLimiter.isRateLimited(level.getGameTime())) ? "Rate Limited" : "";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String flags = (strongPower ? " | Strong" : " | Weak") + (comparatorMode ? " | Comparator" : "");
        lines.add(Component.literal("Redstone Bridge (" + directionMode.serializedName() + ")" + flags + slotTag)
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("In [" + RedstoneSideConfig.formatMaskSummary(inputSidesMask) + "]: "
                + lastInputStrength + " | Out [" + RedstoneSideConfig.formatMaskSummary(outputSidesMask) + "]: "
                + emittedStrength).withStyle(ChatFormatting.RED));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

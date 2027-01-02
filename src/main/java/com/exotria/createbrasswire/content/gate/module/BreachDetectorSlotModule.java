package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.BreachDetectorRegistry;
import com.exotria.createbrasswire.core.sensor.BreachFifoQueue;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 1 3x3 {@code Hull / Perimeter Breach Detector} ({@code chip:breach_detector}).
 *
 * <p>Event-driven at {@code 0} polling TPS while stationary: listens to NeoForge block-break and
 * explosion events within {@code Radius (2..24, default 8)} and queues up to {@code 32} breached
 * {@code BlockPos} centers in a bounded FIFO queue. Exposes {@code BreachPos} as the queue head,
 * {@code BreachCount} as remaining holes, {@code [Adv] PopNext} rising-edge pulse to advance to
 * the next hole after each repair, and {@code Reset} (or manual right-click) to clear the queue.
 */
public final class BreachDetectorSlotModule implements ChipSlotModule {

    private static final int SUBLEVEL_POLL_TICKS = 4;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Reset", 0.0),
            PortSpec.numberInput("Radius", BreachDetectorRegistry.DEFAULT_RADIUS),
            PortSpec.numberInput("PopNext", 0.0).asAdvanced(),

            PortSpec.numberOutput("Breached"),
            PortSpec.vectorOutput("BreachPos"),
            PortSpec.numberOutput("BreachCount")
    );

    private final BreachFifoQueue breachQueue = new BreachFifoQueue();
    private double radius = BreachDetectorRegistry.DEFAULT_RADIUS;
    private boolean breached = false;
    private String registeredDim = "";

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.BREACH_DETECTOR; }

    @Override
    public String catalogEntryId() { return "chip:breach_detector"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_1; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return breached
                ? new SlotVisual(true, "breach_detector_alarm", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("breach_detector_armed");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        if (!breached && breachQueue.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (host.hostLevel() instanceof ServerLevel sl) {
            clearAlarm(host, slotIndex);
            sl.playSound(null, host.hostPos(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5f, 1.3f);
            player.displayClientMessage(Component.translatable("message.create_brasswire.breach_reset"), true);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.SUCCESS;
    }

    private void clearAlarm(ChipModuleHost host, int slotIndex) {
        boolean visualChanged = breached;
        breachQueue.clear();
        breached = false;
        if (pushOutputs(host, slotIndex)) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        host.markPersistenceDirty();
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    private boolean pushOutputs(ChipModuleHost host, int slotIndex) {
        boolean hasBreaches = !breachQueue.isEmpty();
        Vec3d head = breachQueue.headOrZero();
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Breached", WireValue.ofBoolean(hasBreaches));
        changed |= host.setSlotOutput(slotIndex, "BreachPos", WireValue.ofVector(head.x(), head.y(), head.z()));
        changed |= host.setSlotOutput(slotIndex, "BreachCount", WireValue.ofNumber(breachQueue.size()));
        return changed;
    }

    private void syncListener(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        if (host.isContraptionHost()) {
            return;
        }
        String dim = sl.dimension().location().toString();
        NodeAddr addr = NodeAddr.of(PosUtil.toGrid(host.hostPos()), slotIndex);
        if (!registeredDim.isEmpty() && !registeredDim.equals(dim)) {
            BreachDetectorRegistry.unregister(registeredDim, addr);
        }
        Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(host.hostPos()));
        BreachDetectorRegistry.registerBatchOrUpdate(
                dim, addr, new Vec3d(global.x, global.y, global.z), radius,
                hits -> onBreachesDetected(host, slotIndex, hits)
        );
        registeredDim = dim;
    }

    private void onBreachesDetected(ChipModuleHost host, int slotIndex, List<Vec3d> hits) {
        boolean wasBreached = breached;
        int added = breachQueue.enqueueAll(hits);
        if (added <= 0) {
            return;
        }
        breached = !breachQueue.isEmpty();
        if (pushOutputs(host, slotIndex)) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        host.markPersistenceDirty();
        if (!wasBreached && breached) {
            host.syncVisualsThrottled();
        }
    }

    private void unregisterSelf(ChipModuleHost host, int slotIndex) {
        if (!registeredDim.isEmpty()) {
            BreachDetectorRegistry.unregister(registeredDim, NodeAddr.of(PosUtil.toGrid(host.hostPos()), slotIndex));
            registeredDim = "";
        }
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            syncListener(host, slotIndex, sl);
            pushOutputs(host, slotIndex);
        }
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            syncListener(host, slotIndex, sl);
            pushOutputs(host, slotIndex);
        }
    }

    @Override
    public void onServerUnload(ChipModuleHost host, int slotIndex) {
        unregisterSelf(host, slotIndex);
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        unregisterSelf(host, slotIndex);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean resetHigh = context.getInput("Reset").asBoolean();
        boolean popNextHigh = context.getInput("PopNext").asBoolean();
        radius = BreachDetectorRegistry.clampRadius(context.getInput("Radius").asNumber());

        if (host.hostLevel() instanceof ServerLevel sl) {
            syncListener(host, slotIndex, sl);
        }

        boolean wasBreached = breached;
        if (breachQueue.evaluateSignals(resetHigh, popNextHigh)) {
            breached = !breachQueue.isEmpty();
            host.markPersistenceDirty();
            if (wasBreached != breached) {
                host.syncVisualsThrottled();
            }
        }
        return pushOutputs(host, slotIndex);
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (host.isContraptionHost()) {
            return 0;
        }
        if (host.hostLevel() instanceof ServerLevel sl && SableHelper.isInSubLevel(sl, host.hostPos())) {
            return SUBLEVEL_POLL_TICKS;
        }
        return 0;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            syncListener(host, slotIndex, sl);
        }
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Breached", breached);
        if (!clientSync) {
            Vec3d head = breachQueue.headOrZero();
            tag.putInt("BreachCount", breachQueue.size());
            tag.putDouble("BreachX", head.x());
            tag.putDouble("BreachY", head.y());
            tag.putDouble("BreachZ", head.z());
            ListTag queueTag = new ListTag();
            for (Vec3d pos : breachQueue.snapshot()) {
                CompoundTag entry = new CompoundTag();
                entry.putDouble("X", pos.x());
                entry.putDouble("Y", pos.y());
                entry.putDouble("Z", pos.z());
                queueTag.add(entry);
            }
            tag.put("Queue", queueTag);
            tag.putBoolean("PrevReset", breachQueue.isPrevResetHigh());
            tag.putBoolean("PrevPopNext", breachQueue.isPrevPopNextHigh());
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        breached = tag.getBoolean("Breached");
        if (tag.contains("Queue", Tag.TAG_LIST)) {
            breachQueue.clear();
            ListTag queueTag = tag.getList("Queue", Tag.TAG_COMPOUND);
            for (int i = 0; i < queueTag.size(); i++) {
                CompoundTag entry = queueTag.getCompound(i);
                breachQueue.enqueue(new Vec3d(entry.getDouble("X"), entry.getDouble("Y"), entry.getDouble("Z")));
            }
            breached = !breachQueue.isEmpty();
            breachQueue.setEdgeState(tag.getBoolean("PrevReset"), tag.getBoolean("PrevPopNext"));
        } else if (tag.contains("BreachX", Tag.TAG_DOUBLE)) {
            // Backwards-compatible migration from pre-FIFO single-breach saves
            breachQueue.clear();
            if (breached) {
                breachQueue.enqueue(new Vec3d(tag.getDouble("BreachX"), tag.getDouble("BreachY"), tag.getDouble("BreachZ")));
            }
            breached = !breachQueue.isEmpty();
            breachQueue.setEdgeState(tag.getBoolean("PrevReset"), tag.getBoolean("PrevPopNext"));
        }
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("Breached");
        tag.remove("BreachCount");
        tag.remove("BreachX");
        tag.remove("BreachY");
        tag.remove("BreachZ");
        tag.remove("Queue");
        tag.remove("PrevReset");
        tag.remove("PrevPopNext");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            return true;
        }
        return false;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return (label == null || label.isEmpty())
                ? slotPrefix + "Breach Detector"
                : slotPrefix + "Breach [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String header = label.isEmpty() ? "Breach Detector" : "Breach (" + label + ")";
        lines.add(Component.literal(slotTag + header).withStyle(ChatFormatting.GOLD));
        if (breached) {
            Vec3d head = breachQueue.headOrZero();
            lines.add(Component.literal(String.format(Locale.ROOT,
                            "BREACH x%d queued @ (%.0f, %.0f, %.0f) [Click to reset]",
                            Math.max(1, breachQueue.size()), head.x(), head.y(), head.z()))
                    .withStyle(ChatFormatting.RED));
        } else {
            lines.add(Component.literal(String.format(Locale.ROOT,
                            "Armed (Radius %.0fm — 0 idle TPS)", radius))
                    .withStyle(ChatFormatting.GREEN));
        }
    }
}

package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.gate.GateEvalContext;
import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.GateState;
import com.exotria.createbrasswire.core.gate.GateStateCodec;
import com.exotria.createbrasswire.core.gate.PidControllerMath;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 panel module backing all {@link GateRegistry} logic, math, timing, string, vector, and PID
 * regulator micro-gates.
 */
public final class GateSlotModule implements ChipSlotModule {

    private String gateId = GateRegistry.DEFAULT_GATE_ID;
    private final GateState gateState = new GateState();

    public String getGateId() {
        return gateId;
    }

    public void setGateIdDirect(String newGateId) {
        this.gateId = GateRegistry.contains(newGateId) ? newGateId : GateRegistry.DEFAULT_GATE_ID;
    }

    public WireGateOp getGateOp() {
        return GateRegistry.get(gateId);
    }

    public boolean isPidGate() {
        return PidControllerMath.GATE_ID.equals(gateId);
    }

    public double getPidNeedleNormalized() {
        return isPidGate() ? PidControllerMath.getNeedle(gateState) : 0.0;
    }

    public boolean isPidSaturated() {
        return isPidGate() && PidControllerMath.isSaturated(gateState);
    }

    public PidControllerMath.TuneStatus getPidTuneStatus() {
        return isPidGate() ? PidControllerMath.getTuneStatus(gateState) : PidControllerMath.TuneStatus.IDLE;
    }

    public double getPidSuggestedKp() {
        return isPidGate() ? PidControllerMath.getSuggestedKp(gateState) : 0.0;
    }

    public double getPidSuggestedKi() {
        return isPidGate() ? PidControllerMath.getSuggestedKi(gateState) : 0.0;
    }

    public double getPidSuggestedKd() {
        return isPidGate() ? PidControllerMath.getSuggestedKd(gateState) : 0.0;
    }

    public void triggerPidAutoTune(ChipModuleHost host, int slotIndex) {
        if (!isPidGate()) {
            return;
        }
        PidControllerMath.requestAutoTune(gateState);
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
    }

    public void configure(
            ChipModuleHost host,
            int slotIndex,
            String newGateId,
            @Nullable Map<String, WireValue> newConstants,
            String newLabel
    ) {
        String validId = GateRegistry.contains(newGateId) ? newGateId : GateRegistry.DEFAULT_GATE_ID;
        boolean gateChanged = !Objects.equals(this.gateId, validId);
        this.gateId = validId;
        if (gateChanged) {
            gateState.clear();
        }
        WireGateOp op = getGateOp();
        host.replaceConstantsAndPrunePorts(slotIndex, newConstants, op.ports(), gateChanged);
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.GATE;
    }

    @Override
    public String catalogEntryId() {
        return "gate:" + gateId;
    }

    @Override
    public ChipTier chipTier() {
        return ChipCatalog.tierForGate(gateId);
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_GATE.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return getGateOp().ports();
    }

    @Override
    public SlotVisual toVisual() {
        return SlotVisual.of("gate_" + gateId);
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isGateStateful(gateId, label, constants);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (isPidGate()) {
            // Reset volatile PID runtime accumulators on chunk/world load so parked airships
            // and machines never lunge from stale integral windup or interrupted step-tests.
            PidControllerMath.resetVolatileRuntimeState(gateState);
        }
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        WireGateOp op = getGateOp();
        boolean pid = isPidGate();
        int prevNeedleBin = pid ? (int) Math.round(getPidNeedleNormalized() * 16.0) : 0;
        boolean prevSat = pid && isPidSaturated();
        PidControllerMath.TuneStatus prevTune = pid ? getPidTuneStatus() : null;

        Map<String, WireValue> nextOutputs = new LinkedHashMap<>();
        GateEvalContext gateCtx = new GateEvalContext(
                context, gateState, nextOutputs, host.maxDelayTicks(), host.maxStringLength());
        op.evaluate(gateCtx);

        boolean changed = false;
        for (PortSpec spec : op.ports()) {
            if (spec.direction() == PortDirection.OUTPUT) {
                WireValue val = nextOutputs.getOrDefault(spec.id(), spec.defaultValue());
                if (host.setSlotOutput(slotIndex, spec.id(), val)) {
                    changed = true;
                }
            }
        }

        if (pid) {
            PidControllerMath.TuneStatus nextTune = getPidTuneStatus();
            int nextNeedleBin = (int) Math.round(getPidNeedleNormalized() * 16.0);
            boolean nextSat = isPidSaturated();
            if (nextTune != prevTune) {
                host.syncClientsImmediate();
            } else if (nextNeedleBin != prevNeedleBin || nextSat != prevSat) {
                host.markPersistenceDirty();
                host.syncVisualsThrottled();
            }
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putString("GateId", gateId);
        CompoundTag stateTag = clientSync
                ? GateStateCodec.toClientSyncTag(gateId, gateState)
                : GateStateCodec.toTag(gateState);
        if (!stateTag.isEmpty()) {
            tag.put("GateState", stateTag);
        } else {
            tag.remove("GateState");
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        String loadedId = tag.getString("GateId");
        gateId = GateRegistry.contains(loadedId) ? loadedId : GateRegistry.DEFAULT_GATE_ID;
        gateState.clear();
        if (tag.contains("GateState", Tag.TAG_COMPOUND)) {
            GateStateCodec.fromTag(gateState, tag.getCompound("GateState"), host.maxDelayTicks());
        }
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("GateState");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        String requestedId = config.getString("GateId");
        if (!GateRegistry.contains(requestedId)) {
            return false;
        }
        Map<String, WireValue> constants = new LinkedHashMap<>();
        AbstractWireBlockEntity.readValueMapTag(config, "Constants", constants);
        if (constants.size() > ModuleConfigPolicy.MAX_CONSTANT_OVERRIDES) {
            return false;
        }
        configure(host, slotIndex, requestedId, constants, config.getString("Label"));
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putString("GateId", gateId);
        tag.putString("Label", label);
        if (constants != null && !constants.isEmpty()) {
            tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constants));
        }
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
        if (!tag.contains("GateId")) {
            return false;
        }
        String id = tag.getString("GateId");
        if (!GateRegistry.contains(id)) {
            return false;
        }
        if (simulate) {
            return true;
        }
        Map<String, WireValue> constants = new LinkedHashMap<>();
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constants);
        configure(host, slotIndex, id, constants, tag.getString("Label"));
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Gate: " + getGateOp().displayName();
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        WireGateOp op = getGateOp();
        lines.add(Component.literal("Gate: " + op.displayName() + slotTag).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("Category: " + op.category().displayName()).withStyle(ChatFormatting.DARK_GRAY));
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (PortSpec spec : getPorts()) {
            if (spec.direction() == PortDirection.OUTPUT && shown < 2) {
                if (shown > 0) sb.append(" | ");
                sb.append(spec.displayName()).append(": ").append(host.getSlotOutput(slotIndex, spec.id()).formatCompact());
                shown++;
            }
        }
        if (sb.length() > 0) {
            lines.add(Component.literal(sb.toString()).withStyle(ChatFormatting.AQUA));
        }
        if (isPidGate()) {
            double needle = getPidNeedleNormalized();
            String stateTxt = isPidSaturated()
                    ? (needle >= 0 ? "SATURATED +" : "SATURATED -")
                    : (Math.abs(needle) < 0.05 ? "LOCKED" : String.format(Locale.ROOT, "ERR %+.0f%%", needle * 100.0));
            ChatFormatting fmt = isPidSaturated()
                    ? ChatFormatting.RED
                    : (Math.abs(needle) < 0.05 ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
            lines.add(Component.literal("Regulator: " + stateTxt).withStyle(fmt));

            PidControllerMath.TuneStatus tune = getPidTuneStatus();
            if (tune == PidControllerMath.TuneStatus.TESTING) {
                lines.add(Component.literal("Auto-Tune: Running Step-Test...").withStyle(ChatFormatting.GOLD));
            } else if (tune == PidControllerMath.TuneStatus.READY) {
                lines.add(Component.literal(String.format(Locale.ROOT,
                        "Auto-Tune: Kp=%.3g Ki=%.3g Kd=%.3g",
                        getPidSuggestedKp(), getPidSuggestedKi(), getPidSuggestedKd()))
                        .withStyle(ChatFormatting.GREEN));
            } else if (tune == PidControllerMath.TuneStatus.NO_RESPONSE) {
                lines.add(Component.literal("Auto-Tune: No plant response").withStyle(ChatFormatting.RED));
            }
        }
    }
}

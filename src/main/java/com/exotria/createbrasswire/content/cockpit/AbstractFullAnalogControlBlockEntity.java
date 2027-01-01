package com.exotria.createbrasswire.content.cockpit;

import com.exotria.createbrasswire.content.analog.AnalogControlNbt;
import com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt;
import com.exotria.createbrasswire.content.analog.IAnalogControlHost;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Shared block-entity base for full-block direct-drag cockpit analog controls.
 *
 * <p>Implements {@link IAnalogControlHost} so {@code ClientAnalogDragController},
 * {@code AnalogDragValuePayload}, {@code AnalogControlConfigPayload}, and
 * {@code AnalogControlConfigScreen} all work with zero duplicate client/network code.
 */
public abstract class AbstractFullAnalogControlBlockEntity extends AbstractWireBlockEntity implements IAnalogControlHost {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberOutput("Value"),
            PortSpec.numberOutput("Normalized").asAdvanced()
    );

    private AnalogControlSpec spec;
    private double value;
    private ControlHardwareModifiers modifiers = ControlHardwareModifiers.NONE;
    private boolean guardOpen = false;
    private boolean unlocked = true;

    protected AbstractFullAnalogControlBlockEntity(
            BlockEntityType<?> type,
            BlockPos pos,
            BlockState state,
            AnalogControlSpec defaultSpec
    ) {
        super(type, pos, state);
        this.spec = defaultSpec;
        this.value = defaultSpec.defaultValue();
        publishOutputs();
    }

    protected abstract String displayTypeName();

    protected abstract AnalogControlSpec defaultSpec();

    /** Maps a normalized {@code [0, 1]} reading onto the 5-position handle blockstate ({@code 0..4}). */
    public static int quantizeHandleStep(double norm01) {
        return com.exotria.createbrasswire.core.analog.CockpitControlMath.quantizeHandleStep(norm01);
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return publishOutputs();
    }

    private boolean publishOutputs() {
        boolean changed = false;
        changed |= setOutputValue("Value", WireValue.ofNumber(value));
        changed |= setOutputValue("Normalized", WireValue.ofNumber(spec.toNormalized(value)));
        return changed;
    }

    private void syncHandleBlockState() {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        if (!state.hasProperty(AbstractFullAnalogControlBlock.STEP)) {
            return;
        }
        int nextStep = quantizeHandleStep(spec.toNormalized(value));
        if (state.getValue(AbstractFullAnalogControlBlock.STEP) != nextStep) {
            level.setBlock(worldPosition, state.setValue(AbstractFullAnalogControlBlock.STEP, nextStep), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public boolean isAnalogControlSlot(int slot) {
        return slot == 0;
    }

    @Override
    @Nullable
    public AnalogControlSpec getAnalogControlSpec(int slot) {
        return slot == 0 ? spec : null;
    }

    @Override
    public double getAnalogControlValue(int slot) {
        return slot == 0 ? value : 0.0;
    }

    @Override
    public ControlHardwareModifiers getAnalogHardwareModifiers(int slot) {
        return slot == 0 ? modifiers : ControlHardwareModifiers.NONE;
    }

    @Override
    public boolean isAnalogControlLocked(int slot) {
        return slot == 0 && modifiers.keyedLock() && !unlocked;
    }

    @Override
    public boolean isAnalogGuardClosed(int slot) {
        return slot == 0 && modifiers.safetyGuard() && !guardOpen;
    }

    @Override
    public void setClientDragPreview(int slot, double previewValue) {
        if (slot == 0) {
            this.value = spec.quantize(previewValue);
        }
    }

    @Override
    public void setAnalogControlValue(int slot, double rawValue, boolean isDragRelease, @Nullable ServerPlayer sender) {
        if (slot != 0) {
            return;
        }
        if (isAnalogControlLocked(0) || isAnalogGuardClosed(0)) {
            return;
        }
        double next = (isDragRelease && modifiers.springReturn())
                ? spec.defaultValue()
                : spec.quantize(rawValue);
        boolean changed = Math.abs(next - value) > 1e-9;
        value = next;
        if (changed) {
            if (publishOutputs()) {
                notifyOutputsChanged();
            }
            syncHandleBlockState();
            if (isDragRelease) {
                syncToClientsImmediate();
            } else {
                syncVisualThrottled();
            }
        } else if (isDragRelease) {
            setChanged();
        }
    }

    @Override
    public boolean applyAnalogControlConfig(
            int slot,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            @Nullable ServerPlayer sender
    ) {
        return applyAnalogControlConfig(slot, min, max, step, defaultValue, centerDetent, label, modifiers, sender);
    }

    @Override
    public boolean applyAnalogControlConfig(
            int slot,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            ControlHardwareModifiers nextModifiers,
            @Nullable ServerPlayer sender
    ) {
        if (slot != 0) {
            return false;
        }
        this.spec = spec.withUserConfig(min, max, step, defaultValue, centerDetent, label);
        this.customLabel = this.spec.label();
        this.modifiers = nextModifiers == null ? ControlHardwareModifiers.NONE : nextModifiers;
        if (!this.modifiers.safetyGuard()) {
            this.guardOpen = false;
        }
        if (!this.modifiers.keyedLock()) {
            this.unlocked = true;
        }
        this.value = this.spec.quantize(this.value);
        if (publishOutputs()) {
            notifyOutputsChanged();
        }
        syncHandleBlockState();
        syncToClientsImmediate();
        return true;
    }

    public InteractionResult onActivate(Player player) {
        if (level == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (modifiers.keyedLock() && ControlHardwareModifiersNbt.isHoldingMatchingKey(player, modifiers)) {
            unlocked = !unlocked;
            level.playSound(null, worldPosition,
                    unlocked ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                    SoundSource.BLOCKS, 0.55f, unlocked ? 1.15f : 0.85f);
            player.displayClientMessage(Component.translatable(
                    unlocked ? "message.create_brasswire.control_unlocked" : "message.create_brasswire.control_locked",
                    displayTypeName()), true);
            syncToClientsImmediate();
            return InteractionResult.CONSUME;
        }
        if (modifiers.keyedLock() && !unlocked) {
            level.playSound(null, worldPosition, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.5f, 1.0f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.control_is_locked", modifiers.displayKeyHint()), true);
            return InteractionResult.CONSUME;
        }
        if (modifiers.safetyGuard()) {
            if (!guardOpen) {
                guardOpen = true;
                level.playSound(null, worldPosition, SoundEvents.COPPER_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.5f, 1.25f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.guard_opened", displayTypeName()), true);
                syncToClientsImmediate();
                return InteractionResult.CONSUME;
            } else if (player.isShiftKeyDown()) {
                guardOpen = false;
                level.playSound(null, worldPosition, SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.9f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.guard_closed", displayTypeName()), true);
                syncToClientsImmediate();
                return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    public String getInspectTitle() {
        String base = displayTypeName() + " [" + spec.formatValue(value) + "]";
        return customLabel.isEmpty() ? base : customLabel + " (" + base + ")";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        AnalogControlNbt.save(tag, spec, value);
        ControlHardwareModifiersNbt.save(tag, modifiers);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN, guardOpen);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED, unlocked);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        AnalogControlSpec def = defaultSpec();
        this.spec = AnalogControlNbt.loadSpec(tag, def);
        this.customLabel = this.spec.label();
        this.value = AnalogControlNbt.loadValue(tag, this.spec);
        this.modifiers = ControlHardwareModifiersNbt.load(tag);
        this.guardOpen = tag.getBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN);
        this.unlocked = !tag.contains(ControlHardwareModifiersNbt.KEY_UNLOCKED)
                || tag.getBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED);
        publishOutputs();
    }
}

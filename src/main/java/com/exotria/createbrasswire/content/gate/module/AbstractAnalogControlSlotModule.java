package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.analog.AnalogControlNbt;
import com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt;
import com.exotria.createbrasswire.content.analog.IAnalogControlSlot;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.analog.AnalogControlSpec;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Shared polymorphic base module for 3x3 direct-drag analog micro-controls
 * ({@code Micro-Slider}, {@code Micro-Lever}, and {@code Micro-Rotary Selector}).
 *
 * <p>Handles quantization, {@code Out} + advanced {@code Normalized} outputs, Flip-Up Safety Guard,
 * Spring-Return, multi-notch Throttle Detents, Keyed Lock, NBT persistence, Clipboard cloning, and
 * Jade summaries without duplicating logic across subclasses.
 */
public abstract class AbstractAnalogControlSlotModule implements ChipSlotModule, IAnalogControlSlot {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberOutput("Out"),
            PortSpec.numberOutput("Normalized").asAdvanced()
    );

    private AnalogControlSpec spec;
    private ControlHardwareModifiers modifiers = ControlHardwareModifiers.NONE;
    private double value;
    private boolean guardOpen = false;
    private boolean unlocked = false;

    protected AbstractAnalogControlSlotModule() {
        this.spec = defaultHardwareSpec();
        this.value = this.spec.defaultValue();
    }

    protected abstract AnalogControlSpec defaultHardwareSpec();

    protected abstract String displayTypeName();

    protected abstract String positionSpriteKey(double normalized);

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_GATE.get();
    }

    @Override
    public boolean hasDedicatedBlockItem() {
        return false;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        boolean guardClosed = modifiers.safetyGuard() && !guardOpen;
        if (modifiers.keyedLock() && !unlocked) {
            return SlotVisual.microControl("micro_locked", guardClosed, 0xFFFFFF);
        }
        return SlotVisual.microControl(positionSpriteKey(spec.toNormalized(value)), guardClosed, 0xFFFFFF);
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        AnalogControlSpec effective = (label != null && !label.isBlank() && spec.label().isBlank())
                ? spec.withUserConfig(spec.min(), spec.max(), spec.step(), spec.defaultValue(), spec.centerDetent(), label)
                : spec;
        return ChipStatePolicy.isAnalogControlStateful(effective, defaultHardwareSpec(), value, modifiers);
    }

    // ---- IAnalogControlSlot ----

    @Override
    public AnalogControlSpec getAnalogSpec(ChipModuleHost host, int slotIndex) {
        String slotLabel = host != null ? host.getSlotLabel(slotIndex) : "";
        if (!slotLabel.isEmpty() && !slotLabel.equals(spec.label())) {
            return spec.withUserConfig(spec.min(), spec.max(), spec.step(), spec.defaultValue(), spec.centerDetent(), slotLabel);
        }
        return spec;
    }

    @Override
    public double getAnalogValue() {
        return value;
    }

    @Override
    public ControlHardwareModifiers getHardwareModifiers() {
        return modifiers;
    }

    @Override
    public boolean isGuardClosed() {
        return modifiers.safetyGuard() && !guardOpen;
    }

    @Override
    public boolean isAnalogLocked() {
        return (modifiers.keyedLock() && !unlocked) || (modifiers.safetyGuard() && !guardOpen);
    }

    @Override
    public void setAnalogValue(
            ChipModuleHost host,
            int slotIndex,
            double newValue,
            boolean isDragRelease,
            @Nullable ServerPlayer sender
    ) {
        double target = (isDragRelease && modifiers.springReturn())
                ? spec.defaultValue()
                : spec.quantize(newValue);
        double prev = this.value;
        this.value = target;
        boolean outChanged = publishOutputs(host, slotIndex);
        if (outChanged) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        if (Math.abs(target - prev) > 1e-9 || isDragRelease) {
            host.markPersistenceDirty();
            if (isDragRelease) {
                host.syncClientsImmediate();
            } else {
                host.syncVisualsThrottled();
            }
        }
    }

    @Override
    public void setClientDragPreview(ChipModuleHost host, int slotIndex, double previewValue) {
        this.value = spec.quantize(previewValue);
    }

    @Override
    public boolean applyAnalogConfig(
            ChipModuleHost host,
            int slotIndex,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            @Nullable ServerPlayer sender
    ) {
        return applyAnalogConfig(host, slotIndex, min, max, step, defaultValue, centerDetent, label, modifiers, sender);
    }

    @Override
    public boolean applyAnalogConfig(
            ChipModuleHost host,
            int slotIndex,
            double min,
            double max,
            double step,
            double defaultValue,
            boolean centerDetent,
            String label,
            ControlHardwareModifiers newModifiers,
            @Nullable ServerPlayer sender
    ) {
        this.spec = spec.withUserConfig(min, max, step, defaultValue, centerDetent, label);
        this.modifiers = newModifiers == null ? ControlHardwareModifiers.NONE : newModifiers;
        if (!this.modifiers.safetyGuard()) {
            this.guardOpen = false;
        }
        if (!this.modifiers.keyedLock()) {
            this.unlocked = false;
        }
        this.value = this.spec.quantize(this.value);
        host.setSlotLabelInternal(slotIndex, this.spec.label());
        if (publishOutputs(host, slotIndex)) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    // ---- Guard & Keyed Lock interaction ----

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        Level level = host.hostLevel();
        if (level == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        // Keyed lock toggle when holding matching key
        if (modifiers.keyedLock() && ControlHardwareModifiersNbt.isHoldingMatchingKey(player, modifiers)) {
            unlocked = !unlocked;
            level.playSound(null, host.hostPos(),
                    unlocked ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                    SoundSource.BLOCKS, 0.55f, unlocked ? 1.15f : 0.85f);
            player.displayClientMessage(Component.translatable(
                    unlocked ? "message.create_brasswire.control_unlocked" : "message.create_brasswire.control_locked",
                    displayTypeName()), true);
            host.markPersistenceDirty();
            host.syncClientsImmediate();
            return InteractionResult.CONSUME;
        }

        if (modifiers.keyedLock() && !unlocked) {
            level.playSound(null, host.hostPos(), SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.5f, 1.0f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.control_is_locked", modifiers.displayKeyHint()), true);
            return InteractionResult.CONSUME;
        }

        if (modifiers.safetyGuard()) {
            if (!guardOpen) {
                guardOpen = true;
                level.playSound(null, host.hostPos(), SoundEvents.COPPER_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.5f, 1.25f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.guard_opened", displayTypeName()), true);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                return InteractionResult.CONSUME;
            } else if (player.isShiftKeyDown()) {
                guardOpen = false;
                level.playSound(null, host.hostPos(), SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.9f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.guard_closed", displayTypeName()), true);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.PASS;
    }

    // ---- Lifecycle & evaluation ----

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        return publishOutputs(host, slotIndex);
    }

    private boolean publishOutputs(ChipModuleHost host, int slotIndex) {
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(value));
        changed |= host.setSlotOutput(slotIndex, "Normalized", WireValue.ofNumber(spec.toNormalized(value)));
        return changed;
    }

    // ---- Persistence, Clipboard & Generic ModuleConfigPayload ----

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        AnalogControlNbt.save(tag, spec, value);
        ControlHardwareModifiersNbt.save(tag, modifiers);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN, guardOpen);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED, unlocked);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        AnalogControlSpec fallback = defaultHardwareSpec();
        AnalogControlSpec loaded = AnalogControlNbt.loadSpec(tag, fallback);
        // Preserve hardware-intrinsic style and dragAxis regardless of serialized tag
        this.spec = fallback.withUserConfig(
                loaded.min(), loaded.max(), loaded.step(), loaded.defaultValue(), loaded.centerDetent(), loaded.label());
        this.value = AnalogControlNbt.loadValue(tag, this.spec);
        this.modifiers = ControlHardwareModifiersNbt.load(tag);
        this.guardOpen = modifiers.safetyGuard() && tag.getBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN);
        this.unlocked = modifiers.keyedLock() && tag.getBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED);
        publishOutputs(host, slotIndex);
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        ControlHardwareModifiersNbt.stripTransientKeys(tag);
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        AnalogControlSpec nextSpec = AnalogControlNbt.loadSpec(config, spec);
        ControlHardwareModifiers nextMods = config.contains(ControlHardwareModifiersNbt.KEY_VERSION)
                || config.contains(ControlHardwareModifiersNbt.KEY_SAFETY_GUARD)
                || config.contains(ControlHardwareModifiersNbt.KEY_SPRING_RETURN)
                || config.contains(ControlHardwareModifiersNbt.KEY_THROTTLE_DETENTS)
                || config.contains(ControlHardwareModifiersNbt.KEY_KEYED_LOCK)
                ? ControlHardwareModifiersNbt.load(config)
                : modifiers;
        return applyAnalogConfig(
                host, slotIndex,
                nextSpec.min(), nextSpec.max(), nextSpec.step(), nextSpec.defaultValue(),
                nextSpec.centerDetent(), nextSpec.label(), nextMods, sender
        );
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        AnalogControlSpec labeled = spec.withUserConfig(
                spec.min(), spec.max(), spec.step(), spec.defaultValue(), spec.centerDetent(), label);
        AnalogControlNbt.save(tag, labeled, value);
        ControlHardwareModifiersNbt.save(tag, modifiers);
        tag.putString("BrasswireAnalogStyle", spec.style().serializedName());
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
        if (!tag.contains(AnalogControlNbt.KEY_VERSION)) {
            return false;
        }
        if (simulate) {
            return true;
        }
        AnalogControlSpec loaded = AnalogControlNbt.loadSpec(tag, spec);
        ControlHardwareModifiers nextMods = ControlHardwareModifiersNbt.load(tag);
        applyAnalogConfig(
                host, slotIndex,
                loaded.min(), loaded.max(), loaded.step(), loaded.defaultValue(),
                loaded.centerDetent(), loaded.label(), nextMods, null
        );
        return true;
    }

    // ---- Inspection & Jade ----

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = displayTypeName();
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (modifiers.keyedLock() && !unlocked) {
            return "LOCKED";
        }
        if (modifiers.safetyGuard() && !guardOpen) {
            return "GUARDED";
        }
        if (modifiers.springReturn()) {
            return "SPRING";
        }
        return "";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(displayTypeName() + slotTag + " ["
                + spec.formatValue(spec.min()) + ".." + spec.formatValue(spec.max()) + "]")
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("Out: " + spec.formatValue(value))
                .withStyle(ChatFormatting.AQUA));
        if (modifiers.keyedLock() && !unlocked) {
            lines.add(Component.literal("Locked (Key: " + modifiers.displayKeyHint() + ")")
                    .withStyle(ChatFormatting.RED));
        } else if (modifiers.safetyGuard() && !guardOpen) {
            lines.add(Component.literal("Guard Closed (Right-click to flip open)")
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

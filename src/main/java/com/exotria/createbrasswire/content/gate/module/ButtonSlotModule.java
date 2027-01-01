package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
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
 * 3x3 panel module implementing illuminated momentary pulse or latching toggle pushbuttons with
 * custom on/off numeric values, RGB cap tinting, {@code Lamp} input, and optional hardware modifiers
 * (flip-up safety guard, spring-return, and keyed lock).
 */
public final class ButtonSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Lamp"),
            PortSpec.numberOutput("Out")
    );

    private boolean toggle = false;
    private boolean active = false;
    private boolean illuminated = false;
    private int pulseDuration = 10;
    private int remainingTicks = 0;
    private double onValue = 1.0;
    private double offValue = 0.0;
    private int colorRgb = 0xE11D48; // Crimson Red default
    private ControlHardwareModifiers modifiers = ControlHardwareModifiers.NONE;
    private boolean guardOpen = false;
    private boolean unlocked = false;

    public boolean isToggle() {
        return toggle;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isIlluminated() {
        return illuminated;
    }

    public int getPulseDuration() {
        return pulseDuration;
    }

    public double getOnValue() {
        return onValue;
    }

    public double getOffValue() {
        return offValue;
    }

    public int getColorRgb() {
        return colorRgb;
    }

    public ControlHardwareModifiers getHardwareModifiers() {
        return modifiers;
    }

    public boolean isGuardOpen() {
        return guardOpen;
    }

    public boolean isGuardClosed() {
        return modifiers.safetyGuard() && !guardOpen;
    }

    public boolean isLocked() {
        return modifiers.keyedLock() && !unlocked;
    }

    public boolean hasActivePulse() {
        return !toggle && active && remainingTicks > 0;
    }

    public void configure(
            ChipModuleHost host,
            int slotIndex,
            boolean newToggle,
            int pulseTicks,
            double newOnVal,
            double newOffVal,
            int newColorRgb,
            String newLabel
    ) {
        configure(host, slotIndex, newToggle, pulseTicks, newOnVal, newOffVal, newColorRgb, newLabel, this.modifiers);
    }

    public void configure(
            ChipModuleHost host,
            int slotIndex,
            boolean newToggle,
            int pulseTicks,
            double newOnVal,
            double newOffVal,
            int newColorRgb,
            String newLabel,
            ControlHardwareModifiers newModifiers
    ) {
        this.modifiers = newModifiers == null ? ControlHardwareModifiers.NONE : newModifiers.forButton();
        this.toggle = !this.modifiers.springReturn() && newToggle;
        this.pulseDuration = ModuleConfigPolicy.sanitizeButtonPulseTicks(pulseTicks);
        this.onValue = ModuleConfigPolicy.sanitizeFiniteOrDefault(newOnVal, 1.0);
        this.offValue = ModuleConfigPolicy.sanitizeFiniteOrDefault(newOffVal, 0.0);
        this.colorRgb = ModuleConfigPolicy.sanitizeRgb24(newColorRgb);
        if (!this.modifiers.safetyGuard()) {
            this.guardOpen = false;
        }
        if (!this.modifiers.keyedLock()) {
            this.unlocked = false;
        }
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));
        if (this.toggle) {
            this.remainingTicks = 0;
        }
        if (!host.hasSlotInputConnection(slotIndex, "Lamp")) {
            this.illuminated = this.active;
        }
        applyOutput(host, slotIndex);
    }

    public boolean toggleMode(ChipModuleHost host, int slotIndex) {
        toggle = !modifiers.springReturn() && !toggle;
        active = false;
        remainingTicks = 0;
        if (!host.hasSlotInputConnection(slotIndex, "Lamp")) {
            illuminated = false;
        }
        applyOutput(host, slotIndex);
        return toggle;
    }

    public boolean press(ChipModuleHost host, int slotIndex) {
        if (toggle) {
            active = !active;
            remainingTicks = 0;
        } else {
            active = true;
            remainingTicks = pulseDuration;
            host.requestHostActiveTick();
        }
        if (!host.hasSlotInputConnection(slotIndex, "Lamp")) {
            illuminated = active;
        }
        applyOutput(host, slotIndex);
        return active;
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        Level level = host.hostLevel();
        if (level == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        if (modifiers.keyedLock() && ControlHardwareModifiersNbt.isHoldingMatchingKey(player, modifiers)) {
            unlocked = !unlocked;
            level.playSound(null, host.hostPos(),
                    unlocked ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                    SoundSource.BLOCKS, 0.55f, unlocked ? 1.15f : 0.85f);
            player.displayClientMessage(Component.translatable(
                    unlocked ? "message.create_brasswire.control_unlocked" : "message.create_brasswire.control_locked",
                    "Button"), true);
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
                        "message.create_brasswire.guard_opened", "Button"), true);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                return InteractionResult.CONSUME;
            } else if (player.isShiftKeyDown()) {
                guardOpen = false;
                level.playSound(null, host.hostPos(), SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.9f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.guard_closed", "Button"), true);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                return InteractionResult.CONSUME;
            }
        }

        boolean on = press(host, slotIndex);
        level.playSound(
                null, host.hostPos(),
                on ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                SoundSource.BLOCKS, 0.5f, on ? 1.15f : 0.9f
        );
        return InteractionResult.CONSUME;
    }

    private void applyOutput(ChipModuleHost host, int slotIndex) {
        if (host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(active ? onValue : offValue))) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        host.syncClientsImmediate();
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.BUTTON;
    }

    @Override
    public String catalogEntryId() {
        return "chip:button";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_1;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_BUTTON.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        int displayRgb = isLocked() ? dimRgb(colorRgb) : colorRgb;
        boolean displayLit = !isLocked() && illuminated;
        return SlotVisual.button(active, displayLit, isGuardClosed(), displayRgb);
    }

    private static int dimRgb(int rgb) {
        int r = ((rgb >> 16) & 0xFF) / 3;
        int g = ((rgb >> 8) & 0xFF) / 3;
        int b = (rgb & 0xFF) / 3;
        return (r << 16) | (g << 8) | b;
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isButtonStateful(label, toggle, pulseDuration, onValue, offValue, colorRgb, modifiers);
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(offValue));
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (hasActivePulse()) {
            host.requestHostActiveTick();
        }
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean outChanged = host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(active ? onValue : offValue));
        boolean nextLit = host.hasSlotInputConnection(slotIndex, "Lamp")
                ? context.getInput("Lamp").asBoolean()
                : active;
        if (nextLit != illuminated) {
            illuminated = nextLit;
            host.syncVisualsThrottled();
        }
        return outChanged;
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        if (!hasActivePulse()) {
            return false;
        }
        remainingTicks--;
        if (remainingTicks == 0) {
            active = false;
            if (!host.hasSlotInputConnection(slotIndex, "Lamp")) {
                illuminated = false;
            }
            applyOutput(host, slotIndex);
            return false;
        }
        return true;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Toggle", toggle);
        tag.putBoolean("Active", active);
        tag.putBoolean("Lit", illuminated);
        tag.putInt("PulseDur", pulseDuration);
        tag.putInt("RemPulse", remainingTicks);
        tag.putDouble("OnVal", onValue);
        tag.putDouble("OffVal", offValue);
        tag.putInt("BtnRgb", colorRgb);
        ControlHardwareModifiersNbt.save(tag, modifiers);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN, guardOpen);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED, unlocked);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        toggle = tag.getBoolean("Toggle");
        active = tag.getBoolean("Active");
        illuminated = tag.contains("Lit") ? tag.getBoolean("Lit") : active;
        pulseDuration = tag.contains("PulseDur")
                ? ModuleConfigPolicy.sanitizeButtonPulseTicks(tag.getInt("PulseDur"))
                : 10;
        remainingTicks = Math.max(0, tag.getInt("RemPulse"));
        onValue = tag.contains("OnVal") ? ModuleConfigPolicy.sanitizeFiniteOrDefault(tag.getDouble("OnVal"), 1.0) : 1.0;
        offValue = tag.contains("OffVal") ? ModuleConfigPolicy.sanitizeFiniteOrDefault(tag.getDouble("OffVal"), 0.0) : 0.0;
        colorRgb = tag.contains("BtnRgb") ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("BtnRgb")) : 0xE11D48;
        modifiers = ControlHardwareModifiersNbt.load(tag).forButton();
        if (modifiers.springReturn()) {
            toggle = false;
        }
        guardOpen = modifiers.safetyGuard() && tag.getBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN);
        unlocked = modifiers.keyedLock() && tag.getBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED);
        host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(active ? onValue : offValue));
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
        boolean nextToggle = config.contains("Toggle") ? config.getBoolean("Toggle") : toggle;
        int nextPulse = config.contains("PulseDur") ? config.getInt("PulseDur") : pulseDuration;
        double nextOn = config.contains("OnVal") ? config.getDouble("OnVal") : onValue;
        double nextOff = config.contains("OffVal") ? config.getDouble("OffVal") : offValue;
        int nextRgb = config.contains("BtnRgb") ? config.getInt("BtnRgb") : colorRgb;
        String nextLabel = config.contains("Label") ? config.getString("Label") : host.getSlotLabel(slotIndex);
        ControlHardwareModifiers nextMods = config.contains(ControlHardwareModifiersNbt.KEY_VERSION)
                || config.contains(ControlHardwareModifiersNbt.KEY_SAFETY_GUARD)
                || config.contains(ControlHardwareModifiersNbt.KEY_SPRING_RETURN)
                || config.contains(ControlHardwareModifiersNbt.KEY_KEYED_LOCK)
                ? ControlHardwareModifiersNbt.load(config).forButton()
                : modifiers;
        configure(host, slotIndex, nextToggle, nextPulse, nextOn, nextOff, nextRgb, nextLabel, nextMods);
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Button (" + (toggle ? "Toggle" : "Momentary") + ")";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (isLocked()) {
            return "LOCKED";
        }
        if (isGuardClosed()) {
            return "GUARDED";
        }
        if (modifiers.springReturn()) {
            return "SPRING";
        }
        return "";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(
                "Wire Button (" + (toggle ? "Toggle" : pulseDuration + "t") + ")" + slotTag
                        + " - " + (active ? "ON" : "OFF"))
                .withStyle(active ? ChatFormatting.GREEN : ChatFormatting.GOLD));
        lines.add(Component.literal(
                "Out: " + WireValue.ofNumber(active ? onValue : offValue).formatCompact()
                        + " [" + WireValue.ofNumber(offValue).formatCompact()
                        + " / " + WireValue.ofNumber(onValue).formatCompact() + "]")
                .withStyle(ChatFormatting.AQUA));
        if (isLocked()) {
            lines.add(Component.literal("Locked (Key: " + modifiers.displayKeyHint() + ")")
                    .withStyle(ChatFormatting.RED));
        } else if (isGuardClosed()) {
            lines.add(Component.literal("Guard Closed (Right-click to flip open)")
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

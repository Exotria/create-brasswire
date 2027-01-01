package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.analog.KeypadLogic;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * 3x3 {@code Rotary Keypad} module supporting Numeric Entry and server-authoritative PIN Lock
 * verification. The stored {@code PinCode} is strictly withheld from client sync packets.
 */
public final class KeypadSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Reset").asAdvanced(),
            PortSpec.numberOutput("Value"),
            PortSpec.numberOutput("Entered"),
            PortSpec.numberOutput("CodeMatch").asAdvanced(),
            PortSpec.numberOutput("CodeFail").asAdvanced()
    );

    private boolean pinMode = false;
    private String pinCode = ""; // Server-only! Never written when clientSync == true
    private boolean hasPinSynced = false;
    private boolean pinLatch = false;
    private boolean hideDigits = true;
    private int pulseTicks = KeypadLogic.DEFAULT_PULSE_TICKS;

    private double lastValue = 0.0;
    private boolean matchedLatched = false;
    private int enteredPulseRem = 0;
    private int matchPulseRem = 0;
    private int failPulseRem = 0;
    private boolean prevReset = false;
    private byte statusLed = 0; // 0 = idle, 1 = ok, 2 = fail

    public boolean isPinMode() {
        return pinMode;
    }

    public boolean hasPinConfigured() {
        return !pinCode.isEmpty() || hasPinSynced;
    }

    public boolean isPinLatch() {
        return pinLatch;
    }

    public boolean isHideDigits() {
        return hideDigits;
    }

    public int getPulseTicks() {
        return pulseTicks;
    }

    public double getLastValue() {
        return lastValue;
    }

    public boolean isMatchedLatched() {
        return matchedLatched;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.KEYPAD;
    }

    @Override
    public String catalogEntryId() {
        return "chip:keypad";
    }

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
        return switch (statusLed) {
            case 1 -> SlotVisual.microControl("keypad_ok", false, 0xFFFFFF);
            case 2 -> SlotVisual.microControl("keypad_fail", false, 0xFFFFFF);
            default -> SlotVisual.microControl("keypad_idle", false, 0xFFFFFF);
        };
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isKeypadStateful(label, pinMode, pinCode, pinLatch, pulseTicks, lastValue);
    }

    @Override
    public void onInitDefaults(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
        if (hasActivePulse()) {
            host.requestHostActiveTick();
        }
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        publishOutputs(host, slotIndex);
    }

    private boolean hasActivePulse() {
        return enteredPulseRem > 0 || matchPulseRem > 0 || failPulseRem > 0;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean resetHigh = context.getInput("Reset").asBoolean();
        boolean changed = false;
        if (resetHigh && !prevReset) {
            matchedLatched = false;
            lastValue = 0.0;
            enteredPulseRem = 0;
            matchPulseRem = 0;
            failPulseRem = 0;
            if (statusLed != 0) {
                statusLed = 0;
                host.syncVisualsThrottled();
            }
            host.markPersistenceDirty();
            changed = true;
        }
        prevReset = resetHigh;
        changed |= publishOutputs(host, slotIndex);
        return changed;
    }

    @Override
    public boolean onActiveTick(ChipModuleHost host, int slotIndex) {
        if (!hasActivePulse()) {
            return false;
        }
        if (enteredPulseRem > 0) enteredPulseRem--;
        if (matchPulseRem > 0) matchPulseRem--;
        if (failPulseRem > 0) failPulseRem--;

        boolean stillActive = hasActivePulse();
        byte targetLed = stillActive ? statusLed : (byte) (matchedLatched ? 1 : 0);
        boolean ledChanged = targetLed != statusLed;
        statusLed = targetLed;

        if (!stillActive) {
            if (publishOutputs(host, slotIndex)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
            if (ledChanged) {
                host.syncVisualsThrottled();
            }
        } else if (enteredPulseRem == 0 || matchPulseRem == 0 || failPulseRem == 0) {
            if (publishOutputs(host, slotIndex)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
        return stillActive;
    }

    private boolean publishOutputs(ChipModuleHost host, int slotIndex) {
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Value", WireValue.ofNumber(lastValue));
        changed |= host.setSlotOutput(slotIndex, "Entered", WireValue.ofBoolean(enteredPulseRem > 0));
        changed |= host.setSlotOutput(slotIndex, "CodeMatch", WireValue.ofBoolean(matchedLatched || matchPulseRem > 0));
        changed |= host.setSlotOutput(slotIndex, "CodeFail", WireValue.ofBoolean(failPulseRem > 0));
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("PinMode", pinMode);
        tag.putBoolean("PinLatch", pinLatch);
        tag.putBoolean("HideDigits", hideDigits);
        tag.putInt("PulseTicks", pulseTicks);
        tag.putDouble("LastVal", lastValue);
        tag.putBoolean("Matched", matchedLatched);
        tag.putByte("Led", statusLed);
        tag.putBoolean("HasPin", hasPinConfigured());
        // Security invariant: never send stored PIN code to clients
        if (!clientSync) {
            tag.putString("PinCode", pinCode);
            tag.putInt("EntRem", enteredPulseRem);
            tag.putInt("MatRem", matchPulseRem);
            tag.putInt("FailRem", failPulseRem);
            tag.putBoolean("PrevReset", prevReset);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        pinMode = tag.getBoolean("PinMode");
        pinLatch = tag.getBoolean("PinLatch");
        hideDigits = !tag.contains("HideDigits", Tag.TAG_ANY_NUMERIC) || tag.getBoolean("HideDigits");
        pulseTicks = tag.contains("PulseTicks", Tag.TAG_ANY_NUMERIC)
                ? KeypadLogic.sanitizePulseTicks(tag.getInt("PulseTicks"))
                : KeypadLogic.DEFAULT_PULSE_TICKS;
        lastValue = tag.contains("LastVal", Tag.TAG_ANY_NUMERIC)
                ? ModuleConfigPolicy.sanitizeFiniteOrDefault(tag.getDouble("LastVal"), 0.0)
                : 0.0;
        matchedLatched = tag.getBoolean("Matched");
        statusLed = tag.getByte("Led");
        if (tag.contains("PinCode", Tag.TAG_STRING)) {
            pinCode = KeypadLogic.sanitizePinCode(tag.getString("PinCode"));
            hasPinSynced = !pinCode.isEmpty();
        } else {
            hasPinSynced = tag.getBoolean("HasPin");
        }
        enteredPulseRem = Math.max(0, tag.getInt("EntRem"));
        matchPulseRem = Math.max(0, tag.getInt("MatRem"));
        failPulseRem = Math.max(0, tag.getInt("FailRem"));
        prevReset = tag.getBoolean("PrevReset");
        publishOutputs(host, slotIndex);
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("Matched");
        tag.remove("Led");
        tag.remove("EntRem");
        tag.remove("MatRem");
        tag.remove("FailRem");
        tag.remove("PrevReset");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        String action = config.getString("Action");
        Level level = host.hostLevel();

        if ("submit".equalsIgnoreCase(action)) {
            KeypadLogic.SubmitOutcome outcome = KeypadLogic.evaluateSubmit(
                    config.getString("Entry"), pinMode, pinCode);
            if (!outcome.valid()) {
                return false;
            }
            enteredPulseRem = pulseTicks;
            if (pinMode) {
                if (outcome.codeMatch()) {
                    matchedLatched = pinLatch;
                    matchPulseRem = pinLatch ? 0 : pulseTicks;
                    failPulseRem = 0;
                    statusLed = 1;
                    if (level != null) {
                        level.playSound(null, host.hostPos(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                                SoundSource.BLOCKS, 0.45f, 1.35f);
                    }
                    if (sender != null) {
                        sender.displayClientMessage(Component.translatable("message.create_brasswire.keypad_pin_ok"), true);
                    }
                } else {
                    matchPulseRem = 0;
                    failPulseRem = pulseTicks;
                    statusLed = 2;
                    if (level != null) {
                        level.playSound(null, host.hostPos(), SoundEvents.CHEST_LOCKED,
                                SoundSource.BLOCKS, 0.45f, 0.85f);
                    }
                    if (sender != null) {
                        sender.displayClientMessage(Component.translatable("message.create_brasswire.keypad_pin_fail"), true);
                    }
                }
            } else {
                lastValue = outcome.numericValue();
                statusLed = 1;
                if (level != null) {
                    level.playSound(null, host.hostPos(), SoundEvents.UI_BUTTON_CLICK.value(),
                            SoundSource.BLOCKS, 0.45f, 1.25f);
                }
            }
            host.requestHostActiveTick();
            if (publishOutputs(host, slotIndex)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
            host.markPersistenceDirty();
            host.syncClientsImmediate();
            return true;
        }

        // Default / "config" branch
        boolean prevMode = pinMode;
        String prevPin = pinCode;
        pinMode = config.contains("PinMode") ? config.getBoolean("PinMode") : pinMode;
        pinLatch = config.contains("PinLatch") ? config.getBoolean("PinLatch") : pinLatch;
        hideDigits = config.contains("HideDigits") ? config.getBoolean("HideDigits") : hideDigits;
        if (config.contains("PulseTicks", Tag.TAG_ANY_NUMERIC)) {
            pulseTicks = KeypadLogic.sanitizePulseTicks(config.getInt("PulseTicks"));
        }
        if (config.getBoolean("ClearPin")) {
            pinCode = "";
            hasPinSynced = false;
        } else if (config.contains("PinCode", Tag.TAG_STRING)) {
            String candidate = KeypadLogic.sanitizePinCode(config.getString("PinCode"));
            if (!candidate.isEmpty()) {
                pinCode = candidate;
                hasPinSynced = true;
            }
        }
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        if (prevMode != pinMode || !prevPin.equals(pinCode)) {
            matchedLatched = false;
            statusLed = 0;
        }
        if (publishOutputs(host, slotIndex)) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        saveModuleNbt(tag, false);
        tag.putString("Label", ModuleConfigPolicy.sanitizeLabel(label));
        tag.putBoolean("BrasswireKeypad", true);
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
        if (!tag.getBoolean("BrasswireKeypad")) {
            return false;
        }
        if (simulate) {
            return true;
        }
        loadModuleNbt(host, slotIndex, tag);
        if (tag.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(tag.getString("Label")));
        }
        host.notifySlotOutputsChanged(slotIndex);
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = pinMode ? "Keypad (PIN Lock)" : "Keypad (Numeric)";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (pinMode) {
            return matchedLatched ? "UNLOCKED" : "PIN LOCK";
        }
        return "";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal("Rotary Keypad" + slotTag + " - " + (pinMode ? "PIN Lock" : "Numeric"))
                .withStyle(ChatFormatting.GOLD));
        if (pinMode) {
            lines.add(Component.literal("Status: " + (matchedLatched ? "UNLOCKED" : "ARMED"))
                    .withStyle(matchedLatched ? ChatFormatting.GREEN : ChatFormatting.AQUA));
        } else {
            lines.add(Component.literal("Value: " + WireValue.ofNumber(lastValue).formatCompact())
                    .withStyle(ChatFormatting.AQUA));
        }
        if (!label.isEmpty()) {
            lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
        }
    }
}

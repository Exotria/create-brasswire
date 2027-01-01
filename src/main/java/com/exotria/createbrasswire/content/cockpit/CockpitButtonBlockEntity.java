package com.exotria.createbrasswire.content.cockpit;

import com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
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
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Full-block configurable cockpit pushbutton supporting Momentary/Toggle modes, configurable
 * {@code OnValue} / {@code OffValue} / {@code PulseDuration} / RGB tint / Label, independent
 * {@code Lamp} backlighting, and Safety Guard / Spring-Return / Keyed Lock hardware modifiers.
 */
public class CockpitButtonBlockEntity extends AbstractWireBlockEntity {

    private static final int DEFAULT_COLOR_RGB = 0xE11D48;
    private static final List<PortSpec> PORTS = List.of(
            PortSpec.input("Lamp", PortType.ANY, WireValue.ZERO).asAdvanced(),
            PortSpec.numberOutput("Out")
    );

    private boolean toggleMode = false;
    private boolean active = false;
    private boolean illuminated = false;
    private int pulseDurationTicks = 10;
    private int remainingPulseTicks = 0;
    private double onValue = 1.0;
    private double offValue = 0.0;
    private int colorRgb = DEFAULT_COLOR_RGB;

    private ControlHardwareModifiers modifiers = ControlHardwareModifiers.NONE;
    private boolean guardOpen = false;
    private boolean unlocked = true;

    public CockpitButtonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COCKPIT_BUTTON.get(), pos, state);
        setOutputValue("Out", WireValue.ofNumber(offValue));
    }

    public boolean isToggleMode() {
        return toggleMode;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isIlluminated() {
        return illuminated;
    }

    public int getPulseDurationTicks() {
        return pulseDurationTicks;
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

    public boolean isUnlocked() {
        return unlocked;
    }

    private void syncBlockStateProps() {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        if (!state.hasProperty(CockpitButtonBlock.PRESSED)) {
            return;
        }
        boolean guarded = modifiers.safetyGuard() && !guardOpen;
        BlockState next = state
                .setValue(CockpitButtonBlock.PRESSED, active)
                .setValue(CockpitButtonBlock.LIT, illuminated)
                .setValue(CockpitButtonBlock.GUARDED, guarded);
        if (!next.equals(state)) {
            level.setBlock(worldPosition, next, Block.UPDATE_CLIENTS);
        }
    }

    private boolean isLampConnected() {
        return getInputConnections().containsKey("Lamp");
    }

    private void applyOutput() {
        if (setOutputValue("Out", WireValue.ofNumber(active ? onValue : offValue))) {
            notifyOutputsChanged();
        }
        syncBlockStateProps();
        syncToClientsImmediate();
    }

    public boolean press() {
        boolean effectiveToggle = !modifiers.springReturn() && toggleMode;
        if (effectiveToggle) {
            active = !active;
            remainingPulseTicks = 0;
        } else {
            active = true;
            remainingPulseTicks = pulseDurationTicks;
            requestActiveTick();
        }
        if (!isLampConnected()) {
            illuminated = active;
        }
        applyOutput();
        return active;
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
                    "Cockpit Button"), true);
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
                        "message.create_brasswire.guard_opened", "Cockpit Button"), true);
                syncBlockStateProps();
                syncToClientsImmediate();
                return InteractionResult.CONSUME;
            } else if (player.isShiftKeyDown()) {
                guardOpen = false;
                level.playSound(null, worldPosition, SoundEvents.COPPER_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.9f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.guard_closed", "Cockpit Button"), true);
                syncBlockStateProps();
                syncToClientsImmediate();
                return InteractionResult.CONSUME;
            }
        }
        boolean on = press();
        level.playSound(null, worldPosition,
                on ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                SoundSource.BLOCKS, 0.55f, on ? 1.15f : 0.9f);
        return InteractionResult.CONSUME;
    }

    public boolean applyClientConfig(CompoundTag cfg, @Nullable ServerPlayer sender) {
        ControlHardwareModifiers nextMods = ControlHardwareModifiersNbt.load(cfg);
        this.modifiers = nextMods;
        this.toggleMode = !nextMods.springReturn() && cfg.getBoolean("Toggle");
        this.pulseDurationTicks = Math.max(1, Math.min(400, cfg.contains("PulseDur") ? cfg.getInt("PulseDur") : 10));
        this.onValue = cfg.contains("OnVal") ? WireValue.sanitize(cfg.getDouble("OnVal")) : 1.0;
        this.offValue = cfg.contains("OffVal") ? WireValue.sanitize(cfg.getDouble("OffVal")) : 0.0;
        this.colorRgb = cfg.contains("BtnRgb") ? ModuleConfigPolicy.sanitizeRgb24(cfg.getInt("BtnRgb")) : DEFAULT_COLOR_RGB;
        if (cfg.contains("Label")) {
            this.customLabel = ModuleConfigPolicy.sanitizeLabel(cfg.getString("Label"));
        }
        if (!modifiers.safetyGuard()) {
            guardOpen = false;
        }
        if (!modifiers.keyedLock()) {
            unlocked = true;
        }
        if (!toggleMode && active && remainingPulseTicks <= 0) {
            active = false;
        }
        if (!isLampConnected()) {
            illuminated = active;
        }
        applyOutput();
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!toggleMode && active && remainingPulseTicks > 0) {
            requestActiveTick();
        }
    }

    @Override
    public boolean onScheduledActiveTick() {
        if (!toggleMode && active && remainingPulseTicks > 0) {
            remainingPulseTicks--;
            if (remainingPulseTicks == 0) {
                active = false;
                if (!isLampConnected()) {
                    illuminated = false;
                }
                applyOutput();
                return false;
            }
            return true;
        }
        return false;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean nextIllum = context.isConnected("Lamp")
                ? context.getInput("Lamp").asBoolean()
                : active;
        if (nextIllum != illuminated) {
            illuminated = nextIllum;
            syncBlockStateProps();
            syncToClientsImmediate();
        }
        return setOutputValue("Out", WireValue.ofNumber(active ? onValue : offValue));
    }

    @Override
    public com.exotria.createbrasswire.content.base.SlotVisual getSlotVisual(int slot) {
        if (slot != 0) {
            return com.exotria.createbrasswire.content.base.SlotVisual.EMPTY;
        }
        return com.exotria.createbrasswire.content.base.SlotVisual.button(
                active, illuminated, modifiers.safetyGuard() && !guardOpen, colorRgb);
    }

    @Override
    public String getInspectTitle() {
        String mode = toggleMode ? "Toggle" : "Momentary";
        String base = "Cockpit Button (" + mode + ")";
        return customLabel.isEmpty() ? base : customLabel + " (" + base + ")";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Toggle", toggleMode);
        tag.putBoolean("Active", active);
        tag.putBoolean("Illum", illuminated);
        tag.putInt("PulseDur", pulseDurationTicks);
        tag.putInt("RemPulse", remainingPulseTicks);
        tag.putDouble("OnVal", onValue);
        tag.putDouble("OffVal", offValue);
        tag.putInt("BtnRgb", colorRgb);
        ControlHardwareModifiersNbt.save(tag, modifiers);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN, guardOpen);
        tag.putBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED, unlocked);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        toggleMode = tag.getBoolean("Toggle");
        active = tag.getBoolean("Active");
        illuminated = tag.getBoolean("Illum");
        pulseDurationTicks = Math.max(1, Math.min(400, tag.contains("PulseDur") ? tag.getInt("PulseDur") : 10));
        remainingPulseTicks = Math.max(0, tag.getInt("RemPulse"));
        onValue = tag.contains("OnVal") ? WireValue.sanitize(tag.getDouble("OnVal")) : 1.0;
        offValue = tag.contains("OffVal") ? WireValue.sanitize(tag.getDouble("OffVal")) : 0.0;
        colorRgb = tag.contains("BtnRgb") ? ModuleConfigPolicy.sanitizeRgb24(tag.getInt("BtnRgb")) : DEFAULT_COLOR_RGB;
        modifiers = ControlHardwareModifiersNbt.load(tag);
        guardOpen = tag.getBoolean(ControlHardwareModifiersNbt.KEY_GUARD_OPEN);
        unlocked = !tag.contains(ControlHardwareModifiersNbt.KEY_UNLOCKED)
                || tag.getBoolean(ControlHardwareModifiersNbt.KEY_UNLOCKED);
        setOutputValue("Out", WireValue.ofNumber(active ? onValue : offValue));
    }
}

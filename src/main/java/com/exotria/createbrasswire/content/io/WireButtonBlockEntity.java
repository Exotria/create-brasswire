package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Emits configurable {@code OnValue} / {@code OffValue} in either Momentary (pulse) or Toggle mode.
 */
public class WireButtonBlockEntity extends AbstractWireBlockEntity {

    private static final List<PortSpec> PORTS = List.of(PortSpec.numberOutput("Out"));

    private boolean toggleMode = false;
    private boolean active = false;
    private int pulseDurationTicks = 10;
    private int remainingPulseTicks = 0;
    private double onValue = 1.0;
    private double offValue = 0.0;

    public WireButtonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_BUTTON.get(), pos, state);
        setOutputValue("Out", WireValue.ofNumber(offValue));
    }

    public boolean isToggleMode() {
        return toggleMode;
    }

    public boolean isActive() {
        return active;
    }

    public boolean toggleMode() {
        this.toggleMode = !this.toggleMode;
        this.active = false;
        this.remainingPulseTicks = 0;
        applyOutput();
        return this.toggleMode;
    }

    public boolean press() {
        if (toggleMode) {
            this.active = !this.active;
            this.remainingPulseTicks = 0;
        } else {
            this.active = true;
            this.remainingPulseTicks = pulseDurationTicks;
            requestActiveTick();
        }
        applyOutput();
        return this.active;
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
                applyOutput();
                return false;
            }
            return true;
        }
        return false;
    }

    private void applyOutput() {
        double v = active ? onValue : offValue;
        if (setOutputValue("Out", WireValue.ofNumber(v))) {
            notifyOutputsChanged();
        }
        syncToClientsImmediate();
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return setOutputValue("Out", WireValue.ofNumber(active ? onValue : offValue));
    }

    @Override
    public String getInspectTitle() {
        String mode = toggleMode ? "Toggle" : "Momentary";
        return customLabel.isEmpty() ? "Wire Button (" + mode + ")" : customLabel;
    }

    @Override
    public com.exotria.createbrasswire.content.base.SlotVisual getSlotVisual(int slot) {
        if (slot != 0) return com.exotria.createbrasswire.content.base.SlotVisual.EMPTY;
        String sprite = toggleMode
                ? (active ? "btn_tog_on" : "btn_tog_off")
                : (active ? "btn_mom_on" : "btn_mom_off");
        return com.exotria.createbrasswire.content.base.SlotVisual.of(sprite);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("ToggleMode", toggleMode);
        tag.putBoolean("Active", active);
        tag.putInt("PulseDuration", pulseDurationTicks);
        tag.putInt("RemainingPulse", remainingPulseTicks);
        tag.putDouble("OnValue", onValue);
        tag.putDouble("OffValue", offValue);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        toggleMode = tag.getBoolean("ToggleMode");
        active = tag.getBoolean("Active");
        pulseDurationTicks = tag.contains("PulseDuration") ? Math.max(1, tag.getInt("PulseDuration")) : 10;
        remainingPulseTicks = Math.max(0, tag.getInt("RemainingPulse"));
        onValue = tag.contains("OnValue") ? WireValue.sanitize(tag.getDouble("OnValue")) : 1.0;
        offValue = tag.contains("OffValue") ? WireValue.sanitize(tag.getDouble("OffValue")) : 0.0;
        setOutputValue("Out", WireValue.ofNumber(active ? onValue : offValue));
    }
}

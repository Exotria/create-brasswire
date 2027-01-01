package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Objects;

/**
 * Displays any incoming wire value (truthy lit state, compact readout, and native RGB tint
 * supporting {@code Vector3 (0-255)}, 24-bit hex {@code Number}, or hex/named {@code String}).
 */
public class WireIndicatorBlockEntity extends AbstractWireBlockEntity {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Value"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(WireColor.DEFAULT_INDICATOR_RGB))
    );

    private WireValue displayedValue = WireValue.ZERO;
    private int tintRgb = WireColor.DEFAULT_INDICATOR_RGB;

    public WireIndicatorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_INDICATOR.get(), pos, state);
    }

    public WireValue getDisplayedValue() {
        return displayedValue;
    }

    public boolean isLit() {
        return displayedValue.asBoolean();
    }

    public int getTintRgb() {
        return tintRgb;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        WireValue nextVal = context.getInput("Value");
        int nextColor = context.isConnected("Color")
                ? WireColor.decodeRgb(context.getInput("Color"), WireColor.DEFAULT_INDICATOR_RGB)
                : WireColor.DEFAULT_INDICATOR_RGB;

        boolean visualChanged = !Objects.equals(displayedValue, nextVal) || tintRgb != nextColor;
        displayedValue = nextVal;
        tintRgb = nextColor;
        if (visualChanged) {
            setChanged();
            syncVisualThrottled();
        }
        return false; // sink node has no outputs
    }

    @Override
    public String getInspectTitle() {
        String base = customLabel.isEmpty() ? "Wire Indicator" : customLabel;
        return base + " [" + displayedValue.formatCompact() + "]";
    }

    @Override
    public com.exotria.createbrasswire.content.base.SlotVisual getSlotVisual(int slot) {
        if (slot != 0) return com.exotria.createbrasswire.content.base.SlotVisual.EMPTY;
        return displayedValue.asBoolean()
                ? com.exotria.createbrasswire.content.base.SlotVisual.tinted("ind_on", tintRgb)
                : com.exotria.createbrasswire.content.base.SlotVisual.of("ind_off");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Displayed", WireValueCodecs.toTag(displayedValue));
        tag.putInt("TintRgb", tintRgb);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Displayed", Tag.TAG_COMPOUND)) {
            displayedValue = WireValueCodecs.fromTag(tag.getCompound("Displayed"));
        }
        tintRgb = tag.contains("TintRgb") ? (tag.getInt("TintRgb") & 0xFFFFFF) : 0x4ADE80;
    }
}

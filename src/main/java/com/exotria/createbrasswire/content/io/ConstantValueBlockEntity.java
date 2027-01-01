package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Emits up to 4 configurable constant outputs ({@code Out1}..{@code Out4}).
 */
public class ConstantValueBlockEntity extends AbstractWireBlockEntity
        implements ClipboardCloneable, com.exotria.createbrasswire.api.IToolgunLinkable {

    public static final int SLOT_COUNT = 4;

    private final WireValue[] slots = new WireValue[]{
            WireValue.ZERO, WireValue.ZERO, WireValue.ZERO, WireValue.ZERO
    };

    public ConstantValueBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONSTANT_VALUE.get(), pos, state);
        syncSlotOutputs();
    }

    public WireValue getSlot(int index) {
        if (index < 0 || index >= SLOT_COUNT) {
            return WireValue.ZERO;
        }
        return slots[index];
    }

    public void configureSlots(List<WireValue> newSlots, String newLabel) {
        for (int i = 0; i < SLOT_COUNT; i++) {
            WireValue val = (newSlots != null && i < newSlots.size() && newSlots.get(i) != null)
                    ? newSlots.get(i)
                    : WireValue.ZERO;
            slots[i] = val;
        }
        this.customLabel = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
        syncSlotOutputs();
        notifyOutputsChanged();
        syncToClientsImmediate();
    }

    public void applyRulerMeasurement(com.exotria.createbrasswire.core.tool.ToolgunRulerMath.Measurement m) {
        if (m == null) return;
        slots[0] = WireValue.ofVector(m.roundedDelta());
        slots[1] = WireValue.ofNumber(m.roundedDistance());
        slots[2] = WireValue.ofVector(m.pitchYawVector());
        syncSlotOutputs();
        notifyOutputsChanged();
        syncToClientsImmediate();
    }

    @Override
    public boolean onToolgunLink(
            net.minecraft.world.level.Level level,
            BlockPos pos,
            int slot,
            com.exotria.createbrasswire.core.value.TargetRef target,
            Player player
    ) {
        if (target == null || !target.isValid()) {
            return false;
        }
        slots[0] = WireValue.ofTarget(target);
        syncSlotOutputs();
        notifyOutputsChanged();
        syncToClientsImmediate();
        return true;
    }

    private void syncSlotOutputs() {
        for (int i = 0; i < SLOT_COUNT; i++) {
            setOutputValue("Out" + (i + 1), slots[i]);
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        List<PortSpec> list = new ArrayList<>(SLOT_COUNT);
        for (int i = 0; i < SLOT_COUNT; i++) {
            PortType t = slots[i].type();
            list.add(PortSpec.output("Out" + (i + 1), t));
        }
        return list;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean changed = false;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (setOutputValue("Out" + (i + 1), slots[i])) {
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public com.exotria.createbrasswire.content.base.SlotVisual getSlotVisual(int slot) {
        if (slot != 0) return com.exotria.createbrasswire.content.base.SlotVisual.EMPTY;
        PortType t = slots[0].type();
        return switch (t) {
            case STRING -> com.exotria.createbrasswire.content.base.SlotVisual.of("const_str");
            case VECTOR -> com.exotria.createbrasswire.content.base.SlotVisual.of("const_vec");
            default -> com.exotria.createbrasswire.content.base.SlotVisual.of("const_num");
        };
    }

    @Override
    public String getClipboardKey() {
        return "create_brasswire_constant";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        CompoundTag slotsTag = new CompoundTag();
        for (int i = 0; i < SLOT_COUNT; i++) {
            slotsTag.put("S" + i, WireValueCodecs.toTag(slots[i]));
        }
        tag.put("Slots", slotsTag);
        tag.putString("Label", customLabel);
        return true;
    }

    @Override
    public boolean readFromClipboard(
            HolderLookup.Provider registries,
            CompoundTag tag,
            Player player,
            Direction side,
            boolean simulate
    ) {
        if (!tag.contains("Slots", Tag.TAG_COMPOUND)) {
            return false;
        }
        if (!simulate) {
            CompoundTag slotsTag = tag.getCompound("Slots");
            List<WireValue> next = new ArrayList<>(SLOT_COUNT);
            for (int i = 0; i < SLOT_COUNT; i++) {
                String k = "S" + i;
                next.add(slotsTag.contains(k, Tag.TAG_COMPOUND)
                        ? WireValueCodecs.fromTag(slotsTag.getCompound(k))
                        : WireValue.ZERO);
            }
            configureSlots(next, tag.getString("Label"));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag slotsTag = new CompoundTag();
        for (int i = 0; i < SLOT_COUNT; i++) {
            slotsTag.put("S" + i, WireValueCodecs.toTag(slots[i]));
        }
        tag.put("Slots", slotsTag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Slots", Tag.TAG_COMPOUND)) {
            CompoundTag slotsTag = tag.getCompound("Slots");
            for (int i = 0; i < SLOT_COUNT; i++) {
                String k = "S" + i;
                slots[i] = slotsTag.contains(k, Tag.TAG_COMPOUND)
                        ? WireValueCodecs.fromTag(slotsTag.getCompound(k))
                        : WireValue.ZERO;
            }
        }
        syncSlotOutputs();
    }
}

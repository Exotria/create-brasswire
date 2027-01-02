package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.bus.LocalGroupBusRegistry;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 3x3 {@code Local Batch Reader} ({@code chip:batch_reader}).
 *
 * <p>Aggregates {@code Sum}, {@code Avg}, {@code Min}, {@code Max}, and {@code Count} across all
 * identically named local group contributors within {@code Radius (4..64m)} with zero idle cost.
 */
public final class BatchReaderSlotModule implements ChipSlotModule {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringInput("GroupName"),
            PortSpec.numberInput("ValueIn", 0.0),
            PortSpec.numberInput("Radius", LocalGroupBusRegistry.DEFAULT_RADIUS).asAdvanced(),

            PortSpec.numberOutput("Sum"),
            PortSpec.numberOutput("Avg"),
            PortSpec.numberOutput("Min"),
            PortSpec.numberOutput("Max"),
            PortSpec.numberOutput("Count")
    );

    private String groupName = "default";
    private int lastCount = 0;
    private double lastSum = 0.0;

    @Override public ChipSlotKind kind() { return ChipSlotKind.BATCH_READER; }
    @Override public String catalogEntryId() { return "chip:batch_reader"; }
    @Override public ChipTier chipTier() { return ChipTier.TIER_2; }
    @Override public Item dropItem() { return ModItems.WIRE_GATE.get(); }
    @Override public boolean hasDedicatedBlockItem() { return false; }
    @Override public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return lastCount > 0
                ? new SlotVisual(true, "batch_reader_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("batch_reader_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    private static String nodeKey(ChipModuleHost host, int slotIndex) {
        var p = host.hostPos();
        return "batch:" + p.getX() + "," + p.getY() + "," + p.getZ() + "#" + slotIndex;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        if (!(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        String rawGroup = context.getInput("GroupName").asString().trim();
        if (rawGroup.isEmpty()) {
            rawGroup = host.getSlotLabel(slotIndex).trim();
        }
        groupName = rawGroup.isEmpty() ? "default" : rawGroup;
        double radius = LocalGroupBusRegistry.clampRadius(context.getInput("Radius").asNumber());
        boolean contributes = host.hasSlotInputConnection(slotIndex, "ValueIn")
                || host.getSlotConstantOverrides(slotIndex).containsKey("ValueIn");
        double valIn = context.getInput("ValueIn").asNumber();

        Vec3 gPos = SableHelper.projectToGlobal(sl, host.hostPos());
        Vec3d pos3 = new Vec3d(gPos.x, gPos.y, gPos.z);
        String dim = sl.dimension().location().toString();

        LocalGroupBusRegistry.upsertBatchMember(dim, new LocalGroupBusRegistry.BatchEntry(
                nodeKey(host, slotIndex), groupName, pos3, radius, contributes, valIn,
                () -> host.registerAndScheduleSlot(slotIndex)
        ));

        LocalGroupBusRegistry.BatchStats stats = LocalGroupBusRegistry.aggregateBatch(dim, groupName, pos3, radius);
        boolean visChanged = (stats.count() > 0) != (lastCount > 0);
        lastCount = stats.count();
        lastSum = stats.sum();
        if (visChanged) {
            host.syncVisualsThrottled();
        }

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Sum", WireValue.ofNumber(stats.sum()));
        changed |= host.setSlotOutput(slotIndex, "Avg", WireValue.ofNumber(stats.avg()));
        changed |= host.setSlotOutput(slotIndex, "Min", WireValue.ofNumber(stats.min()));
        changed |= host.setSlotOutput(slotIndex, "Max", WireValue.ofNumber(stats.max()));
        changed |= host.setSlotOutput(slotIndex, "Count", WireValue.ofNumber(stats.count()));
        return changed;
    }

    @Override
    public void onServerUnload(ChipModuleHost host, int slotIndex) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            LocalGroupBusRegistry.removeBatchMember(sl.dimension().location().toString(), nodeKey(host, slotIndex));
        }
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        onServerUnload(host, slotIndex);
    }

    @Override public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putString("BatchGroup", groupName);
        tag.putInt("BatchCount", lastCount);
    }

    @Override public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        if (tag.contains("BatchGroup", Tag.TAG_STRING)) groupName = tag.getString("BatchGroup");
        lastCount = tag.getInt("BatchCount");
    }

    @Override public void stripTransientSavedChipKeys(CompoundTag tag) { tag.remove("BatchCount"); }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            host.registerAndScheduleSlot(slotIndex);
            return true;
        }
        return false;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return slotPrefix + "Batch Reader [" + groupName + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(slotTag + "Batch Reader ('" + groupName + "')").withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal(String.format(Locale.ROOT, "Count: %d · Sum: %.2f", lastCount, lastSum))
                .withStyle(lastCount > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
    }
}

package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Creative / Admin-only {@code Sable Sublevel Directory Chip} ({@code chip:sable_directory}).
 */
public final class SableDirectorySlotModule implements ChipSlotModule {

    private static final int POLL_INTERVAL_TICKS = 10; // 2 Hz staggered
    private static final int MAX_RESULTS = 64;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringInput("FilterName"),
            PortSpec.numberInput("Index", 0.0),
            PortSpec.numberInput("MaxRange", 128.0).asAdvanced(),

            PortSpec.numberOutput("Count"),
            PortSpec.targetOutput("SelectedSubLevel"),
            PortSpec.stringOutput("SelectedName"),
            PortSpec.vectorOutput("SelectedPos")
    );

    private String filterName = "";
    private int selectedIndex = 0;
    private double maxRange = 128.0;
    private int lastCount = 0;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.SABLE_DIRECTORY; }

    @Override
    public String catalogEntryId() { return "chip:sable_directory"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_3; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return lastCount > 0
                ? new SlotVisual(true, "sable_directory_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("sable_directory_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        filterName = context.getInput("FilterName").asString().trim().toLowerCase(Locale.ROOT);
        selectedIndex = Math.max(0, (int) Math.floor(context.getInput("Index").asNumber()));
        maxRange = Math.max(16.0, Math.min(512.0, context.getInput("MaxRange").asNumber()));
        if (host.hostLevel() instanceof ServerLevel sl) {
            return scanDirectory(host, slotIndex, sl);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return host.isContraptionHost() ? 0 : POLL_INTERVAL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            if (scanDirectory(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private record Entry(TargetRef target, String name, Vec3d pos) {}

    private boolean scanDirectory(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        AABB box = new AABB(host.hostPos()).inflate(maxRange);
        String dimId = sl.dimension().location().toString();
        List<Entry> matches = new ArrayList<>();

        for (SubLevelAccess access : SableCompanion.INSTANCE.getAllIntersecting(sl, new BoundingBox3d(box))) {
            if (access == null || access.getUniqueId() == null) {
                continue;
            }
            String name = access.getName() != null ? access.getName() : access.getUniqueId().toString();
            if (!filterName.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(filterName)) {
                continue;
            }
            Vector3d center = new Vector3d();
            access.boundingBox().center(center);
            matches.add(new Entry(
                    TargetRef.ofSublevel(access.getUniqueId(), dimId, name),
                    name,
                    new Vec3d(center.x, center.y, center.z)
            ));
            if (matches.size() >= MAX_RESULTS) {
                break;
            }
        }
        matches.sort(Comparator.comparing(Entry::name));

        int count = matches.size();
        boolean visChanged = (count > 0) != (lastCount > 0);
        lastCount = count;
        if (visChanged) {
            host.syncVisualsThrottled();
        }

        TargetRef selTarget = TargetRef.EMPTY;
        String selName = "";
        Vec3d selPos = Vec3d.ZERO;
        if (count > 0) {
            Entry pick = matches.get(Math.min(selectedIndex, count - 1));
            selTarget = pick.target();
            selName = pick.name();
            selPos = pick.pos();
        }

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Count", WireValue.ofNumber(count));
        changed |= host.setSlotOutput(slotIndex, "SelectedSubLevel", WireValue.ofTarget(selTarget));
        changed |= host.setSlotOutput(slotIndex, "SelectedName", WireValue.ofString(selName));
        changed |= host.setSlotOutput(slotIndex, "SelectedPos", WireValue.ofVector(selPos));
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("DirCount", lastCount);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        lastCount = tag.getInt("DirCount");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("DirCount");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            return true;
        }
        return false;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return (label == null || label.isEmpty())
                ? slotPrefix + "Sable Directory [Creative]"
                : slotPrefix + "Sable Directory [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        lines.add(Component.literal(slotTag + "Sable Directory [Creative]").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.literal("Sublevels: " + lastCount)
                .withStyle(lastCount > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
    }
}

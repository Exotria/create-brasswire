package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.ResonanceTagRegistry;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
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
import java.util.Map;

/**
 * Tier 1 3x3 {@code Resonance Tag} spatial marker ({@code chip:resonance_tag}).
 *
 * <p>Broadcasts its configured {@code TagName} (from wire or chip Quick Label) and {@code Color}
 * into {@link ResonanceTagRegistry} while {@code Active} is high ({@code 1} by default). Uses
 * {@link SableHelper#projectToGlobal} so tags track cleanly on moving Sable airships.
 */
public final class ResonanceTagSlotModule implements ChipSlotModule {

    private static final int SUBLEVEL_UPDATE_TICKS = 4;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Active", 1.0),
            PortSpec.stringInput("TagName"),
            PortSpec.numberInput("Color", 0.0).asAdvanced(),

            PortSpec.numberOutput("Broadcasting")
    );

    private boolean active = true;
    private String wiredTagName = "";
    private int colorIndex = 0;
    private boolean broadcasting = false;
    private String registeredDim = "";

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.RESONANCE_TAG; }

    @Override
    public String catalogEntryId() { return "chip:resonance_tag"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_1; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        int tint = ResonanceTagRegistry.colorRgbForIndex(colorIndex);
        return broadcasting
                ? new SlotVisual(true, "resonance_tag_on", tint, SlotVisual.ShapeStyle.CHIP, true)
                : new SlotVisual(true, "resonance_tag_off", tint, SlotVisual.ShapeStyle.CHIP, false);
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || (constants != null && !constants.isEmpty());
    }

    private String resolveEffectiveTag(ChipModuleHost host, int slotIndex) {
        String w = ResonanceTagRegistry.normalizeTag(wiredTagName);
        if (!w.isEmpty()) {
            return w;
        }
        return ResonanceTagRegistry.normalizeTag(host.getSlotLabel(slotIndex));
    }

    private void syncRegistry(ChipModuleHost host, int slotIndex) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        String dim = sl.dimension().location().toString();
        NodeAddr addr = NodeAddr.of(PosUtil.toGrid(host.hostPos()), slotIndex);
        String effTag = resolveEffectiveTag(host, slotIndex);
        boolean shouldBroadcast = active && !effTag.isEmpty();

        if (shouldBroadcast) {
            Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(host.hostPos()));
            ResonanceTagRegistry.registerOrUpdate(dim, addr, effTag, colorIndex, new Vec3d(global.x, global.y, global.z));
            registeredDim = dim;
        } else {
            ResonanceTagRegistry.unregister(dim, addr);
            if (!registeredDim.isEmpty() && !registeredDim.equals(dim)) {
                ResonanceTagRegistry.unregister(registeredDim, addr);
            }
            registeredDim = "";
        }

        boolean visualChanged = broadcasting != shouldBroadcast;
        broadcasting = shouldBroadcast;
        if (host.setSlotOutput(slotIndex, "Broadcasting", WireValue.ofBoolean(broadcasting))) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    private void unregisterNow(ChipModuleHost host, int slotIndex) {
        NodeAddr addr = NodeAddr.of(PosUtil.toGrid(host.hostPos()), slotIndex);
        if (!registeredDim.isEmpty()) {
            ResonanceTagRegistry.unregister(registeredDim, addr);
            registeredDim = "";
        } else if (host.hostLevel() instanceof ServerLevel sl) {
            ResonanceTagRegistry.unregister(sl.dimension().location().toString(), addr);
        }
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        syncRegistry(host, slotIndex);
    }

    @Override
    public void onServerUnload(ChipModuleHost host, int slotIndex) {
        unregisterNow(host, slotIndex);
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        unregisterNow(host, slotIndex);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        active = context.getInput("Active").asBoolean();
        wiredTagName = ResonanceTagRegistry.normalizeTag(context.getInput("TagName").asString());
        int nextColor = ResonanceTagRegistry.clampColorIndex((int) Math.rint(context.getInput("Color").asNumber()));
        boolean colorChanged = nextColor != colorIndex;
        colorIndex = nextColor;
        syncRegistry(host, slotIndex);
        if (colorChanged) {
            host.syncVisualsThrottled();
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (host.isContraptionHost() || !broadcasting) {
            return 0;
        }
        // Only poll position updates when hosted inside a moving Sable sublevel
        if (host.hostLevel() != null && SableHelper.isInSubLevel(host.hostLevel(), host.hostPos())) {
            return SUBLEVEL_UPDATE_TICKS;
        }
        return 0;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        syncRegistry(host, slotIndex);
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putBoolean("Act", active);
        tag.putInt("Col", colorIndex);
        tag.putBoolean("Bcast", broadcasting);
        if (!wiredTagName.isEmpty()) {
            tag.putString("Tag", wiredTagName);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        active = !tag.contains("Act") || tag.getBoolean("Act");
        colorIndex = ResonanceTagRegistry.clampColorIndex(tag.getInt("Col"));
        broadcasting = tag.getBoolean("Bcast");
        wiredTagName = ResonanceTagRegistry.normalizeTag(tag.getString("Tag"));
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        if (config.contains("Color", Tag.TAG_INT)) {
            colorIndex = ResonanceTagRegistry.clampColorIndex(config.getInt("Color"));
        }
        syncRegistry(host, slotIndex);
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        host.refreshHostPollSchedule();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String name = (label == null || label.isBlank()) ? "Resonance Tag" : label;
        return slotPrefix + name;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return broadcasting ? "[ON]" : "[OFF]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String tag = resolveEffectiveTag(host, slotIndex);
        lines.add(Component.literal(slotTag + "Resonance Tag ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(broadcasting ? "[" + tag + "]" : "[Inactive]")
                        .withStyle(broadcasting ? ChatFormatting.AQUA : ChatFormatting.GRAY)));
    }
}

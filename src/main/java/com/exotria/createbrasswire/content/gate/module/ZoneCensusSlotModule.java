package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath.Candidate;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath.Category;
import com.exotria.createbrasswire.core.sensor.ZoneCensusMath.CensusResult;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 3x3 pared-down {@code Zone Census} ({@code chip:zone_census}).
 *
 * <p>Hard-bounded room-occupancy & Create belt-spill watchdog ({@code 8x5x8} default, {@code 16m}
 * max half-extent, single category selector, {@code 64}-entity early exit via native
 * {@code Level#getEntities(..., 64)}, 2 Hz staggered poll, excluding Spectator & Invisible players).
 */
public final class ZoneCensusSlotModule implements ChipSlotModule {

    private static final int POLL_INTERVAL_TICKS = 10; // 2 Hz staggered

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Category", 0.0),
            PortSpec.numberInput("Radius", ZoneCensusMath.DEFAULT_HALF_XZ),
            PortSpec.numberInput("HalfHeight", ZoneCensusMath.DEFAULT_HALF_Y).asAdvanced(),

            PortSpec.numberOutput("Count"),
            PortSpec.numberOutput("Triggered"),
            PortSpec.targetOutput("ClosestTarget"),
            PortSpec.vectorOutput("ClosestPos").asAdvanced(),
            PortSpec.numberOutput("ClosestDist").asAdvanced()
    );

    private Category storedCategory = Category.HOSTILES;
    private Category activeCategory = Category.HOSTILES;
    private double halfXZ = ZoneCensusMath.DEFAULT_HALF_XZ;
    private double halfY = ZoneCensusMath.DEFAULT_HALF_Y;

    private int lastCount = 0;
    private boolean lastTriggered = false;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.ZONE_CENSUS; }

    @Override
    public String catalogEntryId() { return "chip:zone_census"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_2; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        return lastTriggered
                ? new SlotVisual(true, "zone_census_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("zone_census_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || storedCategory != Category.HOSTILES
                || (constants != null && !constants.isEmpty());
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            storedCategory = storedCategory.next();
            if (!host.hasSlotInputConnection(slotIndex, "Category")) {
                activeCategory = storedCategory;
            }
            if (pollZone(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
            host.markPersistenceDirty();
            host.syncClientsImmediate();
            sl.playSound(null, host.hostPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.35f, 1.3f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.zone_census_mode", storedCategory.displayName()), true);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        activeCategory = host.hasSlotInputConnection(slotIndex, "Category")
                ? Category.fromIndex(context.getInput("Category").asNumber())
                : storedCategory;
        halfXZ = ZoneCensusMath.clampHalfXZ(context.getInput("Radius").asNumber());
        halfY = ZoneCensusMath.clampHalfY(context.getInput("HalfHeight").asNumber());

        if (host.hostLevel() instanceof ServerLevel sl) {
            return pollZone(host, slotIndex, sl);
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
            if (pollZone(host, slotIndex, sl)) {
                host.notifySlotOutputsChanged(slotIndex);
            }
        }
    }

    private boolean pollZone(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        Vec3 center = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(host.hostPos()));
        AABB box = new AABB(
                center.x - halfXZ, center.y - halfY, center.z - halfXZ,
                center.x + halfXZ, center.y + halfY, center.z + halfXZ
        );

        List<Entity> found = new ArrayList<>(Math.min(16, ZoneCensusMath.HARD_ENTITY_CAP));
        switch (activeCategory) {
            case LOOSE_ITEMS -> sl.getEntities(
                    EntityTypeTest.forClass(ItemEntity.class),
                    box,
                    e -> e.isAlive() && !e.isRemoved(),
                    found,
                    ZoneCensusMath.HARD_ENTITY_CAP
            );
            case PLAYERS -> sl.getEntities(
                    EntityTypeTest.forClass(Player.class),
                    box,
                    p -> p.isAlive() && !p.isSpectator() && !p.isInvisible(),
                    found,
                    ZoneCensusMath.HARD_ENTITY_CAP
            );
            case HOSTILES -> sl.getEntities(
                    EntityTypeTest.forClass(LivingEntity.class),
                    box,
                    e -> e.isAlive() && (e instanceof Enemy),
                    found,
                    ZoneCensusMath.HARD_ENTITY_CAP
            );
            case PASSIVES -> sl.getEntities(
                    EntityTypeTest.forClass(LivingEntity.class),
                    box,
                    e -> e.isAlive() && (e instanceof Animal) && !(e instanceof Enemy),
                    found,
                    ZoneCensusMath.HARD_ENTITY_CAP
            );
            case ALL_LIVING -> sl.getEntities(
                    EntityTypeTest.forClass(LivingEntity.class),
                    box,
                    e -> e.isAlive() && (!(e instanceof Player p) || (!p.isSpectator() && !p.isInvisible())),
                    found,
                    ZoneCensusMath.HARD_ENTITY_CAP
            );
        }

        String dimId = sl.dimension().location().toString();
        List<Candidate> candidates = new ArrayList<>(found.size());
        for (Entity e : found) {
            Vec3 p = e.position();
            candidates.add(new Candidate(
                    TargetRef.ofEntity(e.getUUID(), dimId, e.getName().getString()),
                    new Vec3d(p.x, p.y, p.z)
            ));
        }

        CensusResult res = ZoneCensusMath.summarize(new Vec3d(center.x, center.y, center.z), candidates);
        boolean visualChanged = lastTriggered != res.triggered();
        lastCount = res.count();
        lastTriggered = res.triggered();

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Count", WireValue.ofNumber(res.count()));
        changed |= host.setSlotOutput(slotIndex, "Triggered", WireValue.ofBoolean(res.triggered()));
        changed |= host.setSlotOutput(slotIndex, "ClosestTarget", WireValue.ofTarget(res.closestTarget()));
        changed |= host.setSlotOutput(slotIndex, "ClosestPos",
                WireValue.ofVector(res.closestPos().x(), res.closestPos().y(), res.closestPos().z()));
        changed |= host.setSlotOutput(slotIndex, "ClosestDist", WireValue.ofNumber(res.closestDist()));

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("CensusCategory", storedCategory.index());
        tag.putBoolean("CensusTriggered", lastTriggered);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        storedCategory = tag.contains("CensusCategory", Tag.TAG_INT)
                ? Category.fromIndex(tag.getInt("CensusCategory"))
                : Category.HOSTILES;
        activeCategory = storedCategory;
        lastTriggered = tag.getBoolean("CensusTriggered");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("CensusTriggered");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        boolean changed = false;
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            changed = true;
        }
        if (config.contains("CensusCategory", Tag.TAG_INT)) {
            storedCategory = Category.fromIndex(config.getInt("CensusCategory"));
            activeCategory = storedCategory;
            changed = true;
        }
        return changed;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putInt("CensusCategory", storedCategory.index());
        if (label != null && !label.isEmpty()) {
            tag.putString("Label", label);
        }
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
        if (!tag.contains("CensusCategory", Tag.TAG_INT)) {
            return false;
        }
        if (simulate) {
            return true;
        }
        storedCategory = Category.fromIndex(tag.getInt("CensusCategory"));
        activeCategory = storedCategory;
        if (tag.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(tag.getString("Label")));
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return (label == null || label.isEmpty())
                ? slotPrefix + "Zone Census"
                : slotPrefix + "Census [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String header = label.isEmpty() ? "Zone Census" : "Census (" + label + ")";
        lines.add(Component.literal(slotTag + header).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal(String.format(Locale.ROOT,
                        "%s | %.0fx%.0fx%.0fm | Count: %d",
                        activeCategory.displayName(), halfXZ * 2.0, halfY * 2.0, halfXZ * 2.0, lastCount))
                .withStyle(lastTriggered ? ChatFormatting.AQUA : ChatFormatting.GRAY));
    }
}

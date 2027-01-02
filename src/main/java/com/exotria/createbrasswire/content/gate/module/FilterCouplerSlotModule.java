package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.logistics.CreateBridgeLogic;
import com.exotria.createbrasswire.core.logistics.FilterCouplerLogic;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.filter.AttributeFilterWhitelistMode;
import com.simibubi.create.content.logistics.item.filter.attribute.ItemAttribute;
import com.simibubi.create.content.logistics.item.filter.attribute.attributes.InTagAttribute;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Tier 2 writable 3x3 module ({@code chip:filter_coupler}) that dynamically applies Brasswire's
 * native {@code ItemFilter} ({@link MatchSpec}) wires to an adjacent or Toolgun-linked Create
 * block exposing {@link FilteringBehaviour} (Brass Funnels, Smart Chutes, Smart Observers,
 * Deployers, Rollers, Basins, etc.).
 *
 * <p>Rate-limited ({@code <= 4 Hz}) and non-destructive: captures the target's manually installed
 * filter before applying its first override and restores that original filter cleanly whenever
 * {@code Enable} drops, the {@code Filter} wire clears, the link changes, or the chip is removed.
 */
public final class FilterCouplerSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 1;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Filter"),
            PortSpec.numberInput("Enable", 1.0),

            PortSpec.numberOutput("Applied"),
            PortSpec.itemFilterOutput("CurrentFilter"),
            PortSpec.numberOutput("TargetValid")
    );

    @Nullable
    private GridPos targetOffset = null;
    private boolean targetValid = false;
    private boolean overrideActive = false;
    private MatchSpec desiredSpec = MatchSpec.EMPTY;
    private boolean desiredEnabled = true;
    private MatchSpec appliedSpec = MatchSpec.EMPTY;
    private MatchSpec observedFilter = MatchSpec.EMPTY;
    private CompoundTag savedOriginalFilterTag = new CompoundTag();
    private boolean hasSavedOriginalFilter = false;
    private long lastWriteTick = Long.MIN_VALUE;
    private boolean pendingDeferredWrite = false;

    public boolean hasExplicitLink() {
        return targetOffset != null && !targetOffset.isZero();
    }

    @Nullable
    private BlockPos resolveTargetPos(ChipModuleHost host) {
        if (hasExplicitLink()) {
            return host.hostPos().offset(targetOffset.x(), targetOffset.y(), targetOffset.z());
        }
        BlockState state = host.hostBlockState();
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return null;
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        Direction back = switch (face) {
            case FLOOR -> Direction.DOWN;
            case CEILING -> Direction.UP;
            case WALL -> state.getValue(AbstractWireBlock.FACING).getOpposite();
        };
        return host.hostPos().relative(back);
    }

    @Nullable
    private FilteringBehaviour resolveLoadedFilterBehaviour(ChipModuleHost host) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return null;
        }
        BlockPos pos = resolveTargetPos(host);
        if (pos == null || !sl.isLoaded(pos)) {
            return null;
        }
        if (sl.getBlockEntity(pos) instanceof SmartBlockEntity sbe && !sbe.isRemoved()) {
            return sbe.getBehaviour(FilteringBehaviour.TYPE);
        }
        return null;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.FILTER_COUPLER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:filter_coupler";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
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
        return overrideActive
                ? new SlotVisual(true, "filter_coupler_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("filter_coupler_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isCreateMachineBridgeStateful(label, hasExplicitLink());
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        restoreTargetNowIfLoaded(host);
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        if (host.hostLevel() != null && !host.hostLevel().isClientSide) {
            if (player.isShiftKeyDown()) {
                if (hasExplicitLink()) {
                    restoreTargetNowIfLoaded(host);
                    targetOffset = null;
                    host.markPersistenceDirty();
                    host.syncClientsImmediate();
                    host.refreshHostPollSchedule();
                    player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_link_cleared"), true);
                }
            } else {
                String status = !targetValid ? "No Filter Target" : (overrideActive ? "Override Active" : "Standby");
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.filter_coupler_status",
                        status,
                        FilterCouplerLogic.formatFilterSummary(observedFilter)
                ), true);
            }
        }
        return InteractionResult.sidedSuccess(host.hostLevel() != null && host.hostLevel().isClientSide);
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        if (target == null || target.kind() != TargetRef.Kind.BLOCK || target.blockPos() == null) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.filter_coupler_not_target"), true);
            return false;
        }
        String levelDim = sl.dimension().location().toString();
        if (!target.dimensionId().isEmpty() && !levelDim.equals(target.dimensionId())) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_too_far"), true);
            return false;
        }
        BlockPos targetPos = PosUtil.toBlock(target.blockPos());
        if (!sl.isLoaded(targetPos)
                || !(sl.getBlockEntity(targetPos) instanceof SmartBlockEntity sbe)
                || sbe.getBehaviour(FilteringBehaviour.TYPE) == null) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.filter_coupler_not_target"), true);
            return false;
        }
        GridPos offset = PosUtil.toGrid(targetPos).subtract(PosUtil.toGrid(host.hostPos()));
        if (!CreateBridgeLogic.isBridgeLinkWithinRange(offset)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_too_far"), true);
            return false;
        }
        // Safely restore previous target before re-linking to a new machine.
        restoreTargetNowIfLoaded(host);
        targetOffset = offset;
        host.registerAndScheduleSlot(slotIndex);
        host.refreshHostPollSchedule();
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        desiredEnabled = context.getInput("Enable").asBoolean();
        desiredSpec = FilterCouplerLogic.parseFilterInput(context.getInput("Filter"));
        if (host.hostLevel() instanceof ServerLevel sl) {
            applyOrRestore(host, slotIndex, sl, sl.getGameTime(), false);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (host.isContraptionHost()) {
            return 0;
        }
        return pendingDeferredWrite
                ? FilterCouplerLogic.MIN_WRITE_INTERVAL_TICKS
                : FilterCouplerLogic.POLL_INTERVAL_TICKS;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        BlockPos targetPos = resolveTargetPos(host);
        if (targetPos == null || !sl.isLoaded(targetPos)) {
            // Preserve last-known state across unloaded chunks instead of force-loading.
            return;
        }
        applyOrRestore(host, slotIndex, sl, gameTime, false);
    }

    private void applyOrRestore(
            ChipModuleHost host,
            int slotIndex,
            ServerLevel sl,
            long nowTick,
            boolean forceImmediate
    ) {
        FilteringBehaviour filtering = resolveLoadedFilterBehaviour(host);
        if (filtering == null) {
            clearSnapshot(host, slotIndex);
            return;
        }

        FilterCouplerLogic.TransitionPlan plan = FilterCouplerLogic.planTransition(
                desiredEnabled,
                desiredSpec,
                overrideActive,
                appliedSpec,
                lastWriteTick,
                nowTick,
                forceImmediate
        );

        boolean prevPending = pendingDeferredWrite;
        switch (plan.action()) {
            case DEFER_RATE_LIMITED -> pendingDeferredWrite = true;
            case APPLY_OVERRIDE -> {
                pendingDeferredWrite = false;
                ItemStack toApply = buildFilterStack(desiredSpec);
                if (!toApply.isEmpty()) {
                    if (plan.captureOriginalBeforeApply()) {
                        captureOriginalFilter(filtering.getFilter(), sl.registryAccess());
                    }
                    filtering.setFilter(toApply);
                    overrideActive = true;
                    appliedSpec = desiredSpec;
                    lastWriteTick = nowTick;
                    sl.playSound(null, host.hostPos(), SoundEvents.COPPER_HIT, SoundSource.BLOCKS, 0.25f, 1.55f);
                }
            }
            case RESTORE_ORIGINAL -> {
                pendingDeferredWrite = false;
                restoreOriginalInto(filtering, sl.registryAccess());
                overrideActive = false;
                appliedSpec = MatchSpec.EMPTY;
                lastWriteTick = nowTick;
            }
            case NO_OP -> pendingDeferredWrite = false;
        }

        if (prevPending != pendingDeferredWrite) {
            host.refreshHostPollSchedule();
        }

        syncFromBehaviour(host, slotIndex, filtering);
    }

    private void restoreTargetNowIfLoaded(ChipModuleHost host) {
        if (!overrideActive || !(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        FilteringBehaviour filtering = resolveLoadedFilterBehaviour(host);
        if (filtering != null) {
            restoreOriginalInto(filtering, sl.registryAccess());
        }
        overrideActive = false;
        appliedSpec = MatchSpec.EMPTY;
        hasSavedOriginalFilter = false;
        savedOriginalFilterTag = new CompoundTag();
        pendingDeferredWrite = false;
    }

    private void captureOriginalFilter(ItemStack current, HolderLookup.Provider registries) {
        if (current == null || current.isEmpty()) {
            savedOriginalFilterTag = new CompoundTag();
        } else {
            Tag saved = current.copy().saveOptional(registries);
            savedOriginalFilterTag = saved instanceof CompoundTag ct ? ct : new CompoundTag();
        }
        hasSavedOriginalFilter = true;
    }

    private void restoreOriginalInto(FilteringBehaviour filtering, HolderLookup.Provider registries) {
        ItemStack original = ItemStack.EMPTY;
        if (hasSavedOriginalFilter && !savedOriginalFilterTag.isEmpty()) {
            original = ItemStack.parseOptional(registries, savedOriginalFilterTag);
        }
        filtering.setFilter(original);
        hasSavedOriginalFilter = false;
        savedOriginalFilterTag = new CompoundTag();
    }

    private static ItemStack buildFilterStack(MatchSpec spec) {
        if (spec == null || spec.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ResourceLocation rl = ResourceLocation.tryParse(spec.id());
        if (rl == null) {
            return ItemStack.EMPTY;
        }
        if (spec.isTag()) {
            ItemStack attrFilter = AllItems.ATTRIBUTE_FILTER.asStack();
            TagKey<Item> tagKey = TagKey.create(Registries.ITEM, rl);
            attrFilter.set(AllDataComponents.ATTRIBUTE_FILTER_WHITELIST_MODE, AttributeFilterWhitelistMode.WHITELIST_DISJ);
            attrFilter.set(
                    AllDataComponents.ATTRIBUTE_FILTER_MATCHED_ATTRIBUTES,
                    List.of(new ItemAttribute.ItemAttributeEntry(new InTagAttribute(tagKey), false))
            );
            return attrFilter;
        }
        Item item = BuiltInRegistries.ITEM.get(rl);
        if (item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(item);
    }

    private static MatchSpec readFilterSpec(FilteringBehaviour filtering) {
        ItemStack stack = filtering.getFilter();
        if (stack == null || stack.isEmpty()) {
            return MatchSpec.EMPTY;
        }
        if (stack.is(AllItems.ATTRIBUTE_FILTER.get())) {
            List<ItemAttribute.ItemAttributeEntry> attrs =
                    stack.get(AllDataComponents.ATTRIBUTE_FILTER_MATCHED_ATTRIBUTES);
            if (attrs != null) {
                for (ItemAttribute.ItemAttributeEntry entry : attrs) {
                    if (!entry.inverted() && entry.attribute() instanceof InTagAttribute tagAttr) {
                        return MatchSpec.ofTag(tagAttr.tag().location().toString());
                    }
                }
            }
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return MatchSpec.ofItem(key.toString(), Math.max(1, filtering.isCountVisible() ? filtering.count : 1));
    }

    private void syncFromBehaviour(ChipModuleHost host, int slotIndex, FilteringBehaviour filtering) {
        MatchSpec liveSpec = overrideActive && !appliedSpec.isEmpty() ? appliedSpec : readFilterSpec(filtering);
        boolean visualChanged = !targetValid || (observedFilter.isEmpty() != liveSpec.isEmpty());
        targetValid = true;
        observedFilter = liveSpec;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Applied", WireValue.ofBoolean(overrideActive));
        changed |= host.setSlotOutput(slotIndex, "CurrentFilter", WireValue.ofItemFilter(observedFilter));
        changed |= host.setSlotOutput(slotIndex, "TargetValid", WireValue.ONE);

        if (changed) {
            host.notifySlotOutputsChanged(slotIndex);
            host.markPersistenceDirty();
        }
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    private void clearSnapshot(ChipModuleHost host, int slotIndex) {
        boolean visualChanged = targetValid || overrideActive;
        targetValid = false;
        overrideActive = false;
        appliedSpec = MatchSpec.EMPTY;
        observedFilter = MatchSpec.EMPTY;
        pendingDeferredWrite = false;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Applied", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "CurrentFilter", WireValue.ofItemFilter(MatchSpec.EMPTY));
        changed |= host.setSlotOutput(slotIndex, "TargetValid", WireValue.ZERO);

        if (changed) {
            host.notifySlotOutputsChanged(slotIndex);
            host.markPersistenceDirty();
        }
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("FcVer", SCHEMA_VERSION);
        if (targetOffset != null) {
            tag.putInt("TargetDX", targetOffset.x());
            tag.putInt("TargetDY", targetOffset.y());
            tag.putInt("TargetDZ", targetOffset.z());
        }
        tag.putBoolean("Valid", targetValid);
        tag.putBoolean("Override", overrideActive);
        if (!observedFilter.isEmpty()) {
            tag.putString("ObsFilter", observedFilter.toSpecString());
        }
        if (!clientSync) {
            tag.putBoolean("Enabled", desiredEnabled);
            if (!desiredSpec.isEmpty()) {
                tag.putString("DesFilter", desiredSpec.toSpecString());
            }
            if (!appliedSpec.isEmpty()) {
                tag.putString("AppFilter", appliedSpec.toSpecString());
            }
            if (hasSavedOriginalFilter) {
                tag.putBoolean("HasOrig", true);
                if (!savedOriginalFilterTag.isEmpty()) {
                    tag.put("OrigFilter", savedOriginalFilterTag.copy());
                }
            }
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        if (tag.contains("TargetDX", Tag.TAG_INT)
                && tag.contains("TargetDY", Tag.TAG_INT)
                && tag.contains("TargetDZ", Tag.TAG_INT)) {
            GridPos loaded = new GridPos(tag.getInt("TargetDX"), tag.getInt("TargetDY"), tag.getInt("TargetDZ"));
            targetOffset = CreateBridgeLogic.isBridgeLinkWithinRange(loaded) ? loaded : null;
        } else {
            targetOffset = null;
        }
        targetValid = tag.getBoolean("Valid");
        overrideActive = tag.getBoolean("Override");
        observedFilter = tag.contains("ObsFilter", Tag.TAG_STRING)
                ? MatchSpec.parse(tag.getString("ObsFilter"))
                : MatchSpec.EMPTY;
        desiredEnabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        desiredSpec = tag.contains("DesFilter", Tag.TAG_STRING)
                ? MatchSpec.parse(tag.getString("DesFilter"))
                : MatchSpec.EMPTY;
        appliedSpec = tag.contains("AppFilter", Tag.TAG_STRING)
                ? MatchSpec.parse(tag.getString("AppFilter"))
                : MatchSpec.EMPTY;
        hasSavedOriginalFilter = tag.getBoolean("HasOrig");
        savedOriginalFilterTag = tag.contains("OrigFilter", Tag.TAG_COMPOUND)
                ? tag.getCompound("OrigFilter").copy()
                : new CompoundTag();
        pendingDeferredWrite = false;
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("TargetDX");
        tag.remove("TargetDY");
        tag.remove("TargetDZ");
        tag.remove("Valid");
        tag.remove("Override");
        tag.remove("ObsFilter");
        tag.remove("DesFilter");
        tag.remove("AppFilter");
        tag.remove("HasOrig");
        tag.remove("OrigFilter");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        if (config.getBoolean("ClearLink")) {
            restoreTargetNowIfLoaded(host);
            targetOffset = null;
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        host.refreshHostPollSchedule();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = (label == null || label.isBlank()) ? "Wired Filter Coupler" : label;
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (!targetValid) return "[No Target]";
        return overrideActive ? "[Override]" : "[Standby]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Wired Filter Coupler" : label;
        String status = !targetValid ? "No Target" : (overrideActive ? "Override" : "Standby");
        ChatFormatting col = !targetValid ? ChatFormatting.GRAY : (overrideActive ? ChatFormatting.GREEN : ChatFormatting.GOLD);
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[" + status + "]").withStyle(col)));
        if (!observedFilter.isEmpty()) {
            lines.add(Component.literal("Filter: " + FilterCouplerLogic.formatFilterSummary(observedFilter))
                    .withStyle(ChatFormatting.AQUA));
        }
    }
}

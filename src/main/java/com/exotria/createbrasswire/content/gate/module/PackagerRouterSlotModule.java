package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.logistics.CreateBridgeLogic;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Tier 2 writable 3x3 module that dynamically routes and triggers an adjacent or Toolgun-linked
 * Create 6.0 {@link PackagerBlockEntity} (including Repackagers).
 */
public final class PackagerRouterSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 1;
    private static final int POLL_INTERVAL_TICKS = 10;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.stringInput("Address"),
            PortSpec.numberInput("Trigger", 0.0),
            PortSpec.numberInput("ClearAddress", 0.0).asAdvanced(),

            PortSpec.stringOutput("CurrentAddress"),
            PortSpec.numberOutput("Busy"),
            PortSpec.numberOutput("QueuedPackages"),
            PortSpec.numberOutput("Linked")
    );

    @Nullable
    private GridPos targetOffset = null;
    private boolean lastTriggerInput = false;
    private boolean lastClearInput = false;
    private boolean linked = false;
    private boolean busy = false;
    private int queuedPackages = 0;
    private String currentAddress = "";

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
    private PackagerBlockEntity resolveLoadedPackager(ChipModuleHost host) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return null;
        }
        BlockPos pos = resolveTargetPos(host);
        if (pos == null || !sl.isLoaded(pos)) {
            return null;
        }
        if (sl.getBlockEntity(pos) instanceof PackagerBlockEntity pbe && !pbe.isRemoved()) {
            return pbe;
        }
        return null;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.PACKAGER_ROUTER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:packager_router";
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
        boolean active = busy || (linked && !currentAddress.isEmpty());
        return active
                ? new SlotVisual(true, "packager_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("packager_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isCreateMachineBridgeStateful(label, hasExplicitLink());
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        if (host.hostLevel() != null && !host.hostLevel().isClientSide) {
            if (player.isShiftKeyDown()) {
                if (hasExplicitLink()) {
                    targetOffset = null;
                    host.markPersistenceDirty();
                    host.syncClientsImmediate();
                    host.refreshHostPollSchedule();
                    player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_link_cleared"), true);
                }
            } else {
                String addr = currentAddress.isEmpty() ? "<none>" : currentAddress;
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.packager_status",
                        linked ? "Linked" : "No Packager",
                        addr,
                        busy ? "Busy" : "Idle"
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
            player.displayClientMessage(Component.translatable("message.create_brasswire.packager_not_target"), true);
            return false;
        }
        String levelDim = sl.dimension().location().toString();
        if (!target.dimensionId().isEmpty() && !levelDim.equals(target.dimensionId())) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_too_far"), true);
            return false;
        }
        BlockPos targetPos = PosUtil.toBlock(target.blockPos());
        if (!sl.isLoaded(targetPos) || !(sl.getBlockEntity(targetPos) instanceof PackagerBlockEntity)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.packager_not_target"), true);
            return false;
        }
        GridPos offset = PosUtil.toGrid(targetPos).subtract(PosUtil.toGrid(host.hostPos()));
        if (!CreateBridgeLogic.isBridgeLinkWithinRange(offset)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_too_far"), true);
            return false;
        }
        targetOffset = offset;
        host.registerAndScheduleSlot(slotIndex);
        host.refreshHostPollSchedule();
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        String addr = CreateBridgeLogic.sanitizePackagerAddress(context.getInput("Address").asString());
        boolean trigNow = context.getInput("Trigger").asBoolean();
        boolean clearNow = context.getInput("ClearAddress").asBoolean();
        boolean risingTrig = trigNow && !lastTriggerInput;
        boolean risingClear = clearNow && !lastClearInput;
        lastTriggerInput = trigNow;
        lastClearInput = clearNow;

        PackagerBlockEntity packager = resolveLoadedPackager(host);
        if (packager == null) {
            return false;
        }

        boolean mutated = false;
        if (risingClear) {
            packager.updateSignAddress();
            packager.setChanged();
            packager.sendData();
            mutated = true;
        } else if (!addr.isEmpty() && !addr.equals(packager.signBasedAddress)) {
            packager.signBasedAddress = addr;
            packager.setChanged();
            packager.sendData();
            mutated = true;
        }

        if (risingTrig && packager.animationTicks <= 0 && (packager.heldBox == null || packager.heldBox.isEmpty())) {
            if (!addr.isEmpty()) {
                packager.signBasedAddress = addr;
            } else {
                packager.updateSignAddress();
            }
            packager.attemptToSend(null);
            packager.setChanged();
            packager.sendData();
            if (host.hostLevel() instanceof ServerLevel sl) {
                sl.playSound(null, packager.getBlockPos(), SoundEvents.COPPER_HIT, SoundSource.BLOCKS, 0.35f, 1.35f);
            }
            mutated = true;
        }

        if (mutated) {
            syncFromPackager(host, slotIndex, packager);
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return host.isContraptionHost() ? 0 : POLL_INTERVAL_TICKS;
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
        if (sl.getBlockEntity(targetPos) instanceof PackagerBlockEntity pbe && !pbe.isRemoved()) {
            syncFromPackager(host, slotIndex, pbe);
        } else {
            clearSnapshot(host, slotIndex);
        }
    }

    private void syncFromPackager(ChipModuleHost host, int slotIndex, PackagerBlockEntity pbe) {
        boolean nextLinked = true;
        boolean nextBusy = pbe.animationTicks > 0 || (pbe.heldBox != null && !pbe.heldBox.isEmpty());
        int nextQueued = pbe.queuedExitingPackages == null ? 0 : pbe.queuedExitingPackages.size();
        String nextAddr = pbe.signBasedAddress == null ? "" : pbe.signBasedAddress;

        boolean visualChanged = (linked != nextLinked)
                || (busy != nextBusy)
                || (currentAddress.isEmpty() != nextAddr.isEmpty());
        linked = nextLinked;
        busy = nextBusy;
        queuedPackages = nextQueued;
        currentAddress = nextAddr;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "CurrentAddress", WireValue.ofString(currentAddress));
        changed |= host.setSlotOutput(slotIndex, "Busy", WireValue.ofBoolean(busy));
        changed |= host.setSlotOutput(slotIndex, "QueuedPackages", WireValue.ofNumber(queuedPackages));
        changed |= host.setSlotOutput(slotIndex, "Linked", WireValue.ONE);

        if (changed) {
            host.notifySlotOutputsChanged(slotIndex);
            host.markPersistenceDirty();
        }
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    private void clearSnapshot(ChipModuleHost host, int slotIndex) {
        boolean visualChanged = linked || busy;
        linked = false;
        busy = false;
        queuedPackages = 0;
        currentAddress = "";

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "CurrentAddress", WireValue.EMPTY_STRING);
        changed |= host.setSlotOutput(slotIndex, "Busy", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "QueuedPackages", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Linked", WireValue.ZERO);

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
        tag.putInt("PkgVer", SCHEMA_VERSION);
        if (targetOffset != null) {
            tag.putInt("TargetDX", targetOffset.x());
            tag.putInt("TargetDY", targetOffset.y());
            tag.putInt("TargetDZ", targetOffset.z());
        }
        tag.putBoolean("Linked", linked);
        tag.putBoolean("Busy", busy);
        tag.putInt("Queued", queuedPackages);
        if (!currentAddress.isEmpty()) {
            tag.putString("Addr", currentAddress);
        }
        if (!clientSync) {
            if (lastTriggerInput) tag.putBoolean("LastTrig", true);
            if (lastClearInput) tag.putBoolean("LastClear", true);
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
        linked = tag.getBoolean("Linked");
        busy = tag.getBoolean("Busy");
        queuedPackages = Math.max(0, tag.getInt("Queued"));
        currentAddress = tag.contains("Addr", Tag.TAG_STRING)
                ? CreateBridgeLogic.sanitizePackagerAddress(tag.getString("Addr"))
                : "";
        lastTriggerInput = tag.getBoolean("LastTrig");
        lastClearInput = tag.getBoolean("LastClear");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("TargetDX");
        tag.remove("TargetDY");
        tag.remove("TargetDZ");
        tag.remove("Linked");
        tag.remove("Busy");
        tag.remove("Queued");
        tag.remove("Addr");
        tag.remove("LastTrig");
        tag.remove("LastClear");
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
            targetOffset = null;
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        host.refreshHostPollSchedule();
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = (label == null || label.isBlank()) ? "Packager Route Writer" : label;
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (!linked) return "[No Target]";
        return busy ? "[Busy]" : "[Ready]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Packager Route Writer" : label;
        String status = !linked ? "No Target" : (busy ? "Busy" : "Ready");
        ChatFormatting col = !linked ? ChatFormatting.GRAY : (busy ? ChatFormatting.GOLD : ChatFormatting.GREEN);
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[" + status + "]").withStyle(col)));
        if (!currentAddress.isEmpty()) {
            lines.add(Component.literal("Address: " + currentAddress).withStyle(ChatFormatting.AQUA));
        }
    }
}

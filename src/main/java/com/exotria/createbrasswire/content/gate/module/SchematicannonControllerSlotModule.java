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
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Tier 2 writable 3x3 module that controls and monitors an adjacent or Toolgun-linked
 * Create 6.0 {@link SchematicannonBlockEntity}.
 */
public final class SchematicannonControllerSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 1;
    private static final int POLL_INTERVAL_TICKS = 10;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Run", 0.0),
            PortSpec.numberInput("Pause", 0.0),
            PortSpec.numberInput("Stop", 0.0),

            PortSpec.stringOutput("Status"),
            PortSpec.numberOutput("Progress"),
            PortSpec.stringOutput("MissingItem"),
            PortSpec.numberOutput("FuelLevel"),
            PortSpec.numberOutput("Running"),
            PortSpec.numberOutput("Linked")
    );

    @Nullable
    private GridPos targetOffset = null;
    private boolean lastRunInput = false;
    private boolean lastPauseInput = false;
    private boolean lastStopInput = false;
    private boolean linked = false;
    private boolean running = false;
    private String status = "stopped";
    private double progress = 0.0;
    private String missingItem = "";
    private int fuelLevel = 0;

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
    private SchematicannonBlockEntity resolveLoadedCannon(ChipModuleHost host) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return null;
        }
        BlockPos pos = resolveTargetPos(host);
        if (pos == null || !sl.isLoaded(pos)) {
            return null;
        }
        if (sl.getBlockEntity(pos) instanceof SchematicannonBlockEntity cannon && !cannon.isRemoved()) {
            return cannon;
        }
        return null;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.SCHEMATICANNON_CONTROLLER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:schematicannon_controller";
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
        return running
                ? new SlotVisual(true, "schematicannon_running", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("schematicannon_idle");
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
                int pct = (int) Math.round(progress * 100.0);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.schematicannon_status",
                        linked ? status : "unlinked",
                        pct,
                        fuelLevel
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
            player.displayClientMessage(Component.translatable("message.create_brasswire.schematicannon_not_target"), true);
            return false;
        }
        String levelDim = sl.dimension().location().toString();
        if (!target.dimensionId().isEmpty() && !levelDim.equals(target.dimensionId())) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_too_far"), true);
            return false;
        }
        BlockPos targetPos = PosUtil.toBlock(target.blockPos());
        if (!sl.isLoaded(targetPos) || !(sl.getBlockEntity(targetPos) instanceof SchematicannonBlockEntity)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.schematicannon_not_target"), true);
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
        boolean runNow = context.getInput("Run").asBoolean();
        boolean pauseNow = context.getInput("Pause").asBoolean();
        boolean stopNow = context.getInput("Stop").asBoolean();

        boolean risingRun = runNow && !lastRunInput;
        boolean risingPause = pauseNow && !lastPauseInput;
        boolean risingStop = stopNow && !lastStopInput;

        lastRunInput = runNow;
        lastPauseInput = pauseNow;
        lastStopInput = stopNow;

        if (!risingStop && !risingPause && !risingRun) {
            return false;
        }
        SchematicannonBlockEntity cannon = resolveLoadedCannon(host);
        if (cannon == null) {
            return false;
        }

        // Priority: Stop > Pause > Run
        if (risingStop) {
            cannon.state = SchematicannonBlockEntity.State.STOPPED;
            cannon.statusMsg = "stopped";
        } else if (risingPause) {
            cannon.state = SchematicannonBlockEntity.State.PAUSED;
            cannon.statusMsg = "paused";
        } else {
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            cannon.statusMsg = "running";
        }
        cannon.sendUpdate = true;
        cannon.setChanged();
        syncFromCannon(host, slotIndex, cannon);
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
        if (sl.getBlockEntity(targetPos) instanceof SchematicannonBlockEntity cannon && !cannon.isRemoved()) {
            syncFromCannon(host, slotIndex, cannon);
        } else {
            clearSnapshot(host, slotIndex);
        }
    }

    private void syncFromCannon(ChipModuleHost host, int slotIndex, SchematicannonBlockEntity cannon) {
        String nextStatus = CreateBridgeLogic.formatSchematicannonStatus(
                cannon.state != null ? cannon.state.name() : "STOPPED"
        );
        boolean nextRunning = cannon.state == SchematicannonBlockEntity.State.RUNNING;
        double nextProgress = CreateBridgeLogic.clampProgress(cannon.schematicProgress);
        String nextMissing = (cannon.missingItem == null || cannon.missingItem.isEmpty())
                ? ""
                : BuiltInRegistries.ITEM.getKey(cannon.missingItem.getItem()).toString();
        int nextFuel = Math.max(0, cannon.remainingFuel);

        boolean visualChanged = (running != nextRunning);
        linked = true;
        running = nextRunning;
        status = nextStatus;
        progress = nextProgress;
        missingItem = nextMissing;
        fuelLevel = nextFuel;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Status", WireValue.ofString(status));
        changed |= host.setSlotOutput(slotIndex, "Progress", WireValue.ofNumber(progress));
        changed |= host.setSlotOutput(slotIndex, "MissingItem", WireValue.ofString(missingItem));
        changed |= host.setSlotOutput(slotIndex, "FuelLevel", WireValue.ofNumber(fuelLevel));
        changed |= host.setSlotOutput(slotIndex, "Running", WireValue.ofBoolean(running));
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
        boolean visualChanged = running;
        linked = false;
        running = false;
        status = "stopped";
        progress = 0.0;
        missingItem = "";
        fuelLevel = 0;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Status", WireValue.ofString(status));
        changed |= host.setSlotOutput(slotIndex, "Progress", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "MissingItem", WireValue.EMPTY_STRING);
        changed |= host.setSlotOutput(slotIndex, "FuelLevel", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "Running", WireValue.ZERO);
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
        tag.putInt("CannVer", SCHEMA_VERSION);
        if (targetOffset != null) {
            tag.putInt("TargetDX", targetOffset.x());
            tag.putInt("TargetDY", targetOffset.y());
            tag.putInt("TargetDZ", targetOffset.z());
        }
        tag.putBoolean("Linked", linked);
        tag.putBoolean("Running", running);
        tag.putString("Status", status);
        tag.putDouble("Progress", progress);
        if (!missingItem.isEmpty()) {
            tag.putString("Missing", missingItem);
        }
        tag.putInt("Fuel", fuelLevel);
        if (!clientSync) {
            if (lastRunInput) tag.putBoolean("LastRun", true);
            if (lastPauseInput) tag.putBoolean("LastPause", true);
            if (lastStopInput) tag.putBoolean("LastStop", true);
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
        running = tag.getBoolean("Running");
        status = CreateBridgeLogic.formatSchematicannonStatus(tag.getString("Status"));
        progress = tag.contains("Progress") ? CreateBridgeLogic.clampProgress((float) tag.getDouble("Progress")) : 0.0;
        missingItem = tag.contains("Missing", Tag.TAG_STRING) ? tag.getString("Missing") : "";
        fuelLevel = Math.max(0, tag.getInt("Fuel"));
        lastRunInput = tag.getBoolean("LastRun");
        lastPauseInput = tag.getBoolean("LastPause");
        lastStopInput = tag.getBoolean("LastStop");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("TargetDX");
        tag.remove("TargetDY");
        tag.remove("TargetDZ");
        tag.remove("Linked");
        tag.remove("Running");
        tag.remove("Status");
        tag.remove("Progress");
        tag.remove("Missing");
        tag.remove("Fuel");
        tag.remove("LastRun");
        tag.remove("LastPause");
        tag.remove("LastStop");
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
        String base = (label == null || label.isBlank()) ? "Schematicannon Controller" : label;
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (!linked) return "[No Target]";
        return "[" + status + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Schematicannon Controller" : label;
        ChatFormatting col = !linked ? ChatFormatting.GRAY : (running ? ChatFormatting.GREEN : ChatFormatting.GOLD);
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[" + (linked ? status : "unlinked") + "]").withStyle(col)));
        if (linked) {
            lines.add(Component.literal("Progress: " + Math.round(progress * 100.0) + "% | Fuel: " + fuelLevel)
                    .withStyle(ChatFormatting.AQUA));
        }
    }
}

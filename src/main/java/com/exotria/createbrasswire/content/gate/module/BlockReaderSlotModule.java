package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.foreign.BlockReaderNbtWalker;
import com.exotria.createbrasswire.content.foreign.UniversalCapabilityWireNode;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic;
import com.exotria.createbrasswire.core.foreign.BlockReaderLogic.DiscoveredField;
import com.exotria.createbrasswire.core.logistics.CreateBridgeLogic;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.BlockReaderOpenPayload;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tier 3 Universal Block / NBT / ItemStack Reader Chip ({@code WireBlockReader}) 3x3 panel module.
 *
 * <p>Reads {@code AttachedPos}, {@code Comparator}, {@code BlockName}/{@code BlockId}, NeoForge
 * Energy/Fluid/Item capabilities, wire-indexed inventory inspection ({@code Slot}), and up to 4
 * user-selected live BlockState/NBT paths ({@code FieldA..D}) with rate-limited polling (default
 * 5 Hz, clamped {@code [4..40]} ticks) and zero NBT serialization when no {@code nbt:} path is set.
 */
public final class BlockReaderSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 1;
    private static final String KEY_VERSION = "BrVer";
    private static final String KEY_POLL_TICKS = "PollTicks";
    private static final String KEY_HAS_LINK = "HasLink";
    private static final String KEY_LINK_X = "LinkX";
    private static final String KEY_LINK_Y = "LinkY";
    private static final String KEY_LINK_Z = "LinkZ";
    private static final String KEY_TARGET_VALID = "TgtValid";
    private static final String KEY_BLOCK_NAME = "BlkName";
    private static final String KEY_BLOCK_ID = "BlkId";

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Slot", 0.0),

            PortSpec.vectorOutput("AttachedPos"),
            PortSpec.numberOutput("Comparator"),
            PortSpec.stringOutput("BlockName"),
            PortSpec.stringOutput("BlockId"),
            PortSpec.anyOutput("FieldA"),
            PortSpec.anyOutput("FieldB"),
            PortSpec.anyOutput("FieldC"),
            PortSpec.anyOutput("FieldD"),
            PortSpec.itemFilterOutput("SlotItem"),

            PortSpec.stringOutput("SlotItemId").asAdvanced(),
            PortSpec.numberOutput("SlotItemCount").asAdvanced(),
            PortSpec.numberOutput("SlotDurability").asAdvanced(),
            PortSpec.stringOutput("SlotItemName").asAdvanced(),
            PortSpec.numberOutput("SlotCount").asAdvanced(),
            PortSpec.numberOutput("TotalItems").asAdvanced(),
            PortSpec.numberOutput("Energy").asAdvanced(),
            PortSpec.numberOutput("MaxEnergy").asAdvanced(),
            PortSpec.numberOutput("EnergyFill").asAdvanced(),
            PortSpec.stringOutput("FluidId").asAdvanced(),
            PortSpec.numberOutput("FluidAmount").asAdvanced(),
            PortSpec.numberOutput("FluidCapacity").asAdvanced()
    );

    private final String[] fieldPaths = new String[]{"", "", "", ""};
    private int pollIntervalTicks = BlockReaderLogic.DEFAULT_POLL_INTERVAL_TICKS;
    @Nullable
    private GridPos linkedOffset = null;
    private double lastSlotInput = 0.0;

    // Compact client-synced summary
    private boolean targetValid = false;
    private String lastBlockName = "";
    private String lastBlockId = "";

    public boolean hasExplicitLink() {
        return linkedOffset != null && !linkedOffset.isZero();
    }

    public int getPollIntervalTicks() {
        return pollIntervalTicks;
    }

    public String getFieldPath(int index) {
        return (index >= 0 && index < BlockReaderLogic.FIELD_COUNT) ? fieldPaths[index] : "";
    }

    @Nullable
    private BlockPos resolveTargetPos(ChipModuleHost host) {
        if (hasExplicitLink()) {
            return host.hostPos().offset(linkedOffset.x(), linkedOffset.y(), linkedOffset.z());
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

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.BLOCK_READER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:block_reader";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_3;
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
        if (hasExplicitLink()) {
            return new SlotVisual(true, "block_reader_linked", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true);
        }
        return targetValid ? SlotVisual.of("block_reader_active") : SlotVisual.of("block_reader_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        if ((label != null && !label.isBlank()) || hasExplicitLink()) {
            return true;
        }
        if (pollIntervalTicks != BlockReaderLogic.DEFAULT_POLL_INTERVAL_TICKS) {
            return true;
        }
        for (String p : fieldPaths) {
            if (p != null && !p.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        return host.isContraptionHost() ? 0 : BlockReaderLogic.clampPollInterval(pollIntervalTicks);
    }

    @Override
    public net.minecraft.world.InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        net.minecraft.world.level.Level level = host.hostLevel();
        if (level != null && !level.isClientSide && player instanceof ServerPlayer sp) {
            openPickerForPlayer(host, slotIndex, sp);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level != null && level.isClientSide);
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        sampleTarget(host, slotIndex, false);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        double nextSlot = context.getInput("Slot").asNumber();
        boolean slotChanged = Double.compare(nextSlot, lastSlotInput) != 0;
        lastSlotInput = nextSlot;
        if (slotChanged) {
            return sampleTarget(host, slotIndex, false);
        }
        return false;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        sampleTarget(host, slotIndex, false);
    }

    private boolean sampleTarget(ChipModuleHost host, int slotIndex, boolean forceSync) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        BlockPos targetPos = resolveTargetPos(host);
        if (targetPos == null || !sl.isLoaded(targetPos)) {
            // Hold last-known outputs across unloaded chunk borders (never force-load chunks)
            return false;
        }
        BlockState state = sl.getBlockState(targetPos);
        boolean nextValid = !state.isAir();
        String nextBlockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        String nextBlockName = nextValid ? state.getBlock().getName().getString() : "";
        int comparator = state.hasAnalogOutputSignal() ? state.getAnalogOutputSignal(sl, targetPos) : 0;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "AttachedPos",
                WireValue.ofVector(new Vec3d(targetPos.getX(), targetPos.getY(), targetPos.getZ())));
        changed |= host.setSlotOutput(slotIndex, "Comparator", WireValue.ofNumber(comparator));
        changed |= host.setSlotOutput(slotIndex, "BlockName", WireValue.ofString(nextBlockName));
        changed |= host.setSlotOutput(slotIndex, "BlockId", WireValue.ofString(nextBlockId));

        // NeoForge Energy Capability
        IEnergyStorage energy = UniversalCapabilityWireNode.resolveBestCapability(
                sl, targetPos, Capabilities.EnergyStorage.BLOCK, null);
        if (energy != null) {
            int cur = Math.max(0, energy.getEnergyStored());
            int max = Math.max(0, energy.getMaxEnergyStored());
            double fill = max > 0 ? Math.min(1.0, (double) cur / max) : 0.0;
            changed |= host.setSlotOutput(slotIndex, "Energy", WireValue.ofNumber(cur));
            changed |= host.setSlotOutput(slotIndex, "MaxEnergy", WireValue.ofNumber(max));
            changed |= host.setSlotOutput(slotIndex, "EnergyFill", WireValue.ofNumber(fill));
        } else {
            changed |= host.setSlotOutput(slotIndex, "Energy", WireValue.ZERO);
            changed |= host.setSlotOutput(slotIndex, "MaxEnergy", WireValue.ZERO);
            changed |= host.setSlotOutput(slotIndex, "EnergyFill", WireValue.ZERO);
        }

        // NeoForge Fluid Capability (Tank 0)
        IFluidHandler fluid = UniversalCapabilityWireNode.resolveBestCapability(
                sl, targetPos, Capabilities.FluidHandler.BLOCK, null);
        if (fluid != null && fluid.getTanks() > 0) {
            FluidStack fs = fluid.getFluidInTank(0);
            String fluidId = fs.isEmpty() ? "" : BuiltInRegistries.FLUID.getKey(fs.getFluid()).toString();
            int amt = fs.isEmpty() ? 0 : Math.max(0, fs.getAmount());
            int cap = Math.max(0, fluid.getTankCapacity(0));
            changed |= host.setSlotOutput(slotIndex, "FluidId", WireValue.ofString(fluidId));
            changed |= host.setSlotOutput(slotIndex, "FluidAmount", WireValue.ofNumber(amt));
            changed |= host.setSlotOutput(slotIndex, "FluidCapacity", WireValue.ofNumber(cap));
        } else {
            changed |= host.setSlotOutput(slotIndex, "FluidId", WireValue.EMPTY_STRING);
            changed |= host.setSlotOutput(slotIndex, "FluidAmount", WireValue.ZERO);
            changed |= host.setSlotOutput(slotIndex, "FluidCapacity", WireValue.ZERO);
        }

        // NeoForge ItemHandler Capability + wire-indexed Slot inspection
        IItemHandler items = UniversalCapabilityWireNode.resolveBestCapability(
                sl, targetPos, Capabilities.ItemHandler.BLOCK, null);
        if (items != null) {
            int slotCount = Math.max(0, items.getSlots());
            int scanLimit = Math.min(slotCount, 4096);
            long totalItems = 0L;
            for (int i = 0; i < scanLimit; i++) {
                ItemStack st = items.getStackInSlot(i);
                if (!st.isEmpty()) {
                    totalItems += st.getCount();
                }
            }
            changed |= host.setSlotOutput(slotIndex, "SlotCount", WireValue.ofNumber(slotCount));
            changed |= host.setSlotOutput(slotIndex, "TotalItems", WireValue.ofNumber(totalItems));

            int idx = BlockReaderLogic.clampSlotIndex(lastSlotInput, slotCount);
            ItemStack inspected = idx >= 0 ? items.getStackInSlot(idx) : ItemStack.EMPTY;
            if (!inspected.isEmpty()) {
                String itemId = BuiltInRegistries.ITEM.getKey(inspected.getItem()).toString();
                double durability = BlockReaderLogic.computeDurabilityRatio(
                        false, inspected.getMaxDamage(), inspected.getDamageValue());
                changed |= host.setSlotOutput(slotIndex, "SlotItem",
                        WireValue.ofItemFilter(MatchSpec.ofItem(itemId, inspected.getCount())));
                changed |= host.setSlotOutput(slotIndex, "SlotItemId", WireValue.ofString(itemId));
                changed |= host.setSlotOutput(slotIndex, "SlotItemCount", WireValue.ofNumber(inspected.getCount()));
                changed |= host.setSlotOutput(slotIndex, "SlotDurability", WireValue.ofNumber(durability));
                changed |= host.setSlotOutput(slotIndex, "SlotItemName",
                        WireValue.ofString(inspected.getHoverName().getString()));
            } else {
                changed |= clearSlotItemOutputs(host, slotIndex);
            }
        } else {
            changed |= host.setSlotOutput(slotIndex, "SlotCount", WireValue.ZERO);
            changed |= host.setSlotOutput(slotIndex, "TotalItems", WireValue.ZERO);
            changed |= clearSlotItemOutputs(host, slotIndex);
        }

        // FieldA..FieldD: serialize BlockEntity NBT at most ONCE per poll, and ONLY if any nbt: path is configured
        List<String> pathList = List.of(fieldPaths[0], fieldPaths[1], fieldPaths[2], fieldPaths[3]);
        CompoundTag cachedNbt = null;
        if (BlockReaderLogic.anyNbtPathConfigured(pathList)) {
            BlockEntity be = sl.getBlockEntity(targetPos);
            if (be != null) {
                cachedNbt = be.saveWithoutMetadata(sl.registryAccess());
            }
        }
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            String path = fieldPaths[i];
            WireValue fieldVal = path.isEmpty()
                    ? WireValue.ZERO
                    : BlockReaderNbtWalker.evaluateFieldPath(state, cachedNbt, path);
            changed |= host.setSlotOutput(slotIndex, BlockReaderLogic.fieldPortId(i), fieldVal);
        }

        boolean summaryChanged = targetValid != nextValid || !Objects.equals(lastBlockId, nextBlockId);
        targetValid = nextValid;
        lastBlockName = nextBlockName;
        lastBlockId = nextBlockId;

        if (changed) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        if (forceSync) {
            host.syncClientsImmediate();
        } else if (summaryChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    private static boolean clearSlotItemOutputs(ChipModuleHost host, int slotIndex) {
        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "SlotItem", WireValue.EMPTY_ITEM_FILTER);
        changed |= host.setSlotOutput(slotIndex, "SlotItemId", WireValue.EMPTY_STRING);
        changed |= host.setSlotOutput(slotIndex, "SlotItemCount", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "SlotDurability", WireValue.ZERO);
        changed |= host.setSlotOutput(slotIndex, "SlotItemName", WireValue.EMPTY_STRING);
        return changed;
    }

    public void openPickerForPlayer(ChipModuleHost host, int slotIndex, ServerPlayer player) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return;
        }
        BlockPos targetPos = resolveTargetPos(host);
        if (targetPos == null) {
            targetPos = host.hostPos();
        }
        String blockName = "";
        String blockId = "";
        List<DiscoveredField> fields = List.of();
        if (sl.isLoaded(targetPos)) {
            BlockState state = sl.getBlockState(targetPos);
            blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            blockName = state.isAir() ? "" : state.getBlock().getName().getString();
            fields = BlockReaderNbtWalker.discoverLiveFields(sl, targetPos);
        }
        PacketDistributor.sendToPlayer(player, new BlockReaderOpenPayload(
                host.hostPos(),
                slotIndex,
                host.getSlotLabel(slotIndex),
                blockName,
                blockId,
                targetPos,
                hasExplicitLink(),
                pollIntervalTicks,
                List.of(fieldPaths[0], fieldPaths[1], fieldPaths[2], fieldPaths[3]),
                fields
        ));
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        if (target == null || target.kind() != TargetRef.Kind.BLOCK || target.blockPos() == null) {
            return false;
        }
        String levelDim = sl.dimension().location().toString();
        if (!target.dimensionId().isEmpty() && !target.dimensionId().equals(levelDim)) {
            return false;
        }
        BlockPos targetPos = PosUtil.toBlock(target.blockPos());
        GridPos offset = PosUtil.toGrid(targetPos.subtract(host.hostPos()));
        if (!CreateBridgeLogic.isBridgeLinkWithinRange(offset)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_link_out_of_range",
                    CreateBridgeLogic.MAX_BRIDGE_LINK_DISTANCE), true);
            return false;
        }
        linkedOffset = offset;
        host.markPersistenceDirty();
        host.refreshHostPollSchedule();
        sampleTarget(host, slotIndex, true);
        sl.playSound(null, host.hostPos(), SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.7f, 1.35f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.block_reader_linked",
                targetPos.getX(), targetPos.getY(), targetPos.getZ()), true);
        return true;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt(KEY_VERSION, SCHEMA_VERSION);
        tag.putInt(KEY_POLL_TICKS, pollIntervalTicks);
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            if (!fieldPaths[i].isEmpty()) {
                tag.putString(BlockReaderLogic.fieldPortId(i), fieldPaths[i]);
            }
        }
        if (hasExplicitLink()) {
            tag.putBoolean(KEY_HAS_LINK, true);
            tag.putInt(KEY_LINK_X, linkedOffset.x());
            tag.putInt(KEY_LINK_Y, linkedOffset.y());
            tag.putInt(KEY_LINK_Z, linkedOffset.z());
        }
        if (clientSync) {
            tag.putBoolean(KEY_TARGET_VALID, targetValid);
            if (!lastBlockName.isEmpty()) {
                tag.putString(KEY_BLOCK_NAME, lastBlockName);
            }
            if (!lastBlockId.isEmpty()) {
                tag.putString(KEY_BLOCK_ID, lastBlockId);
            }
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        pollIntervalTicks = tag.contains(KEY_POLL_TICKS)
                ? BlockReaderLogic.clampPollInterval(tag.getInt(KEY_POLL_TICKS))
                : BlockReaderLogic.DEFAULT_POLL_INTERVAL_TICKS;
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            String key = BlockReaderLogic.fieldPortId(i);
            fieldPaths[i] = tag.contains(key) ? BlockReaderLogic.sanitizeFieldPath(tag.getString(key)) : "";
        }
        if (tag.getBoolean(KEY_HAS_LINK)) {
            linkedOffset = new GridPos(tag.getInt(KEY_LINK_X), tag.getInt(KEY_LINK_Y), tag.getInt(KEY_LINK_Z));
        } else {
            linkedOffset = null;
        }
        targetValid = tag.getBoolean(KEY_TARGET_VALID);
        lastBlockName = tag.getString(KEY_BLOCK_NAME);
        lastBlockId = tag.getString(KEY_BLOCK_ID);
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove(KEY_HAS_LINK);
        tag.remove(KEY_LINK_X);
        tag.remove(KEY_LINK_Y);
        tag.remove(KEY_LINK_Z);
        tag.remove(KEY_TARGET_VALID);
        tag.remove(KEY_BLOCK_NAME);
        tag.remove(KEY_BLOCK_ID);
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config == null) {
            return false;
        }
        if (config.contains("Label")) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        if ("unlink".equals(config.getString("Action"))) {
            linkedOffset = null;
            host.markPersistenceDirty();
            host.refreshHostPollSchedule();
            sampleTarget(host, slotIndex, true);
            if (sender != null) {
                sender.displayClientMessage(Component.translatable("message.create_brasswire.block_reader_unlinked"), true);
            }
            return true;
        }
        if (config.contains(KEY_POLL_TICKS)) {
            pollIntervalTicks = BlockReaderLogic.clampPollInterval(config.getInt(KEY_POLL_TICKS));
        }
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            String key = BlockReaderLogic.fieldPortId(i);
            if (config.contains(key)) {
                fieldPaths[i] = BlockReaderLogic.sanitizeFieldPath(config.getString(key));
            }
        }
        host.markPersistenceDirty();
        host.refreshHostPollSchedule();
        sampleTarget(host, slotIndex, true);
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putString("BlockReaderCopy", "1");
        tag.putInt(KEY_POLL_TICKS, pollIntervalTicks);
        for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
            tag.putString(BlockReaderLogic.fieldPortId(i), fieldPaths[i]);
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
        if (!tag.contains("BlockReaderCopy")) {
            return false;
        }
        if (!simulate) {
            pollIntervalTicks = BlockReaderLogic.clampPollInterval(tag.getInt(KEY_POLL_TICKS));
            for (int i = 0; i < BlockReaderLogic.FIELD_COUNT; i++) {
                String key = BlockReaderLogic.fieldPortId(i);
                fieldPaths[i] = tag.contains(key) ? BlockReaderLogic.sanitizeFieldPath(tag.getString(key)) : "";
            }
            host.markPersistenceDirty();
            host.refreshHostPollSchedule();
            sampleTarget(host, slotIndex, true);
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Block Reader";
        if (label != null && !label.isEmpty()) {
            return slotPrefix + label + " (" + base + ")";
        }
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        int active = 0;
        for (String p : fieldPaths) {
            if (!p.isEmpty()) {
                active++;
            }
        }
        if (!targetValid) {
            return "No Target";
        }
        return lastBlockName + (active > 0 ? " [" + active + "f]" : "");
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String targetDesc = targetValid ? lastBlockName : "No Target";
        lines.add(Component.literal(slotTag + "Block Reader: " + targetDesc)
                .withStyle(targetValid ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        int active = 0;
        for (String p : fieldPaths) {
            if (!p.isEmpty()) {
                active++;
            }
        }
        if (active > 0) {
            lines.add(Component.literal(slotTag + "Fields: " + active + "/4 @ " + pollIntervalTicks + "t")
                    .withStyle(ChatFormatting.GOLD));
        }
    }
}

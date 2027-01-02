package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic;
import com.exotria.createbrasswire.core.kinetic.ResonantResourceLogic.MillYieldResult;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Create-linked Resonant Millstone for Dynamic Ore-Resonance Matching.
 *
 * <p>Exposes {@code OreFreq}, {@code RPM}, {@code Busy}, and {@code Matched} as wire outputs so
 * players can wire {@code Clamp(OreFreq * 2 + 16, 32, 128)} into a {@link WiredSpeedRegulatorBlock}
 * driving the mill for guaranteed 3× Resonant Dust and a 25% chance at an intact crystal cluster.
 */
public class ResonantMillBlockEntity extends KineticBlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final int SCHEMA_VERSION = 1;
    private static final double TELEMETRY_EPSILON = 1e-2;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberOutput("OreFreq"),
            PortSpec.numberOutput("RPM"),
            PortSpec.numberOutput("Busy"),
            PortSpec.numberOutput("Matched")
    );

    private final ItemStackHandler inputInv = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() instanceof RawResonantOreItem;
        }

        @Override
        protected void onContentsChanged(int slot) {
            if (level != null && !level.isClientSide) {
                ItemStack s = getStackInSlot(0);
                if (!s.isEmpty() && RawResonantOreItem.getFrequency(s) <= 0.0f) {
                    RawResonantOreItem.ensureFrequency(s, level.random);
                }
            }
            setChanged();
        }
    };

    private final ItemStackHandler outputInv = new ItemStackHandler(4) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return false; // Extraction-only from automation
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    private final IItemHandler combinedHandler = new CombinedInvWrapper(inputInv, outputInv);
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private int millTicks = 0;
    private int matchedTicks = 0;
    private double lastReportedFreq = Double.NaN;
    private double lastReportedRpm = Double.NaN;
    private boolean lastReportedBusy = false;
    private boolean lastReportedMatched = false;
    private boolean wireInit = false;

    public ResonantMillBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RESONANT_MILL.get(), pos, state);
    }

    public ResonantMillBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public IItemHandler getItemHandler() {
        return combinedHandler;
    }

    public ItemStack insertOreFromWorld(ItemStack incoming) {
        if (incoming.isEmpty() || !(incoming.getItem() instanceof RawResonantOreItem)) {
            return incoming;
        }
        ItemStack copy = incoming.copy();
        if (level != null && !level.isClientSide && RawResonantOreItem.getFrequency(copy) <= 0.0f) {
            RawResonantOreItem.ensureFrequency(copy, level.random);
        }
        return ItemHandlerHelper.insertItem(inputInv, copy, false);
    }

    public boolean tryInsertOre(ItemStack incoming, Player player) {
        if (incoming.isEmpty() || !(incoming.getItem() instanceof RawResonantOreItem)) {
            return false;
        }
        if (level == null || level.isClientSide) {
            return true;
        }
        ItemStack one = incoming.copyWithCount(1);
        if (RawResonantOreItem.getFrequency(one) <= 0.0f) {
            RawResonantOreItem.ensureFrequency(one, level.random);
        }
        ItemStack leftover = ItemHandlerHelper.insertItem(inputInv, one, false);
        if (!leftover.isEmpty()) {
            return false;
        }
        if (player == null || !player.getAbilities().instabuild) {
            incoming.shrink(1);
        }
        level.playSound(null, worldPosition, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.6f, 1.2f);
        refreshWireOutputs(RawResonantOreItem.getFrequency(inputInv.getStackInSlot(0)), Math.abs(getSpeed()), true, false);
        return true;
    }

    public boolean tryExtractOutputs(Player player) {
        boolean any = false;
        for (int i = 0; i < outputInv.getSlots(); i++) {
            ItemStack st = outputInv.getStackInSlot(i);
            if (st.isEmpty()) {
                continue;
            }
            if (level == null || level.isClientSide) {
                return true;
            }
            ItemStack extracted = outputInv.extractItem(i, st.getCount(), false);
            if (!extracted.isEmpty()) {
                any = true;
                if (player != null && !player.getInventory().add(extracted)) {
                    player.drop(extracted, false);
                }
            }
        }
        if (any && level != null && !level.isClientSide) {
            level.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.55f, 1.15f);
        }
        return any;
    }

    public void dropContents() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (int i = 0; i < inputInv.getSlots(); i++) {
            ItemStack st = inputInv.getStackInSlot(i);
            if (!st.isEmpty()) {
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, st);
            }
        }
        for (int i = 0; i < outputInv.getSlots(); i++) {
            ItemStack st = outputInv.getStackInSlot(i);
            if (!st.isEmpty()) {
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, st);
            }
        }
    }

    // ---- Simulation tick ----

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) {
            return;
        }

        ItemStack ore = inputInv.getStackInSlot(0);
        boolean hasOre = !ore.isEmpty() && ore.getItem() instanceof RawResonantOreItem;
        double activeFreq = 0.0;
        if (hasOre) {
            activeFreq = RawResonantOreItem.ensureFrequency(ore, level.random);
        }

        double absRpm = isOverStressed() ? 0.0 : Math.abs(getSpeed());
        boolean spinning = absRpm >= 1.0 && !isOverStressed();
        boolean busy = hasOre && spinning;
        boolean matched = busy && ResonantResourceLogic.isRpmMatched(absRpm, activeFreq);

        if (!hasOre) {
            millTicks = 0;
            matchedTicks = 0;
        } else if (spinning) {
            millTicks++;
            if (matched) {
                matchedTicks++;
            }
            if (millTicks >= ResonantResourceLogic.BASE_MILL_TICKS) {
                completeMillingCycle(millTicks, matchedTicks);
                millTicks = 0;
                matchedTicks = 0;
                // Update activeFreq for the next chunk immediately
                ItemStack nextOre = inputInv.getStackInSlot(0);
                if (!nextOre.isEmpty() && nextOre.getItem() instanceof RawResonantOreItem) {
                    activeFreq = RawResonantOreItem.ensureFrequency(nextOre, level.random);
                    busy = true;
                    matched = ResonantResourceLogic.isRpmMatched(absRpm, activeFreq);
                } else {
                    activeFreq = 0.0;
                    busy = false;
                    matched = false;
                }
            }
            setChanged();
        }

        BlockState state = getBlockState();
        if (state.hasProperty(ResonantMillBlock.ACTIVE) && state.hasProperty(ResonantMillBlock.MATCHED)) {
            if (state.getValue(ResonantMillBlock.ACTIVE) != busy || state.getValue(ResonantMillBlock.MATCHED) != matched) {
                level.setBlock(worldPosition, state
                        .setValue(ResonantMillBlock.ACTIVE, busy)
                        .setValue(ResonantMillBlock.MATCHED, matched), Block.UPDATE_CLIENTS);
            }
        }

        refreshWireOutputs(activeFreq, absRpm, busy, matched);
    }

    private void completeMillingCycle(int totalTicks, int tunedTicks) {
        if (level == null || level.isClientSide) {
            return;
        }
        inputInv.extractItem(0, 1, false);
        MillYieldResult result = ResonantResourceLogic.computeMillYield(tunedTicks, totalTicks, level.random.nextDouble());

        ItemStack dust = new ItemStack(ModItems.RESONANT_DUST.get(), result.dustCount());
        depositOutput(dust);

        if (result.intactCrystal()) {
            depositOutput(new ItemStack(ModItems.RESONANT_CRYSTAL_CLUSTER.get(), 1));
        }

        if (result.tuned()) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.9f, 1.25f);
        } else {
            level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.65f, 1.0f);
        }
    }

    private void depositOutput(ItemStack stack) {
        ItemStack rem = stack.copy();
        for (int i = 0; i < outputInv.getSlots() && !rem.isEmpty(); i++) {
            rem = outputInv.insertItem(i, rem, false);
        }
        if (!rem.isEmpty() && level != null) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.05, worldPosition.getZ() + 0.5, rem);
        }
    }

    private void refreshWireOutputs(double freq, double absRpm, boolean busy, boolean matched) {
        boolean changed = false;
        if (!wireInit || Double.isNaN(lastReportedFreq) || Math.abs(freq - lastReportedFreq) >= TELEMETRY_EPSILON) {
            lastReportedFreq = freq;
            changed |= setOutput("OreFreq", WireValue.ofNumber(freq));
        }
        if (!wireInit || Double.isNaN(lastReportedRpm) || Math.abs(absRpm - lastReportedRpm) >= TELEMETRY_EPSILON) {
            lastReportedRpm = absRpm;
            changed |= setOutput("RPM", WireValue.ofNumber(absRpm));
        }
        if (!wireInit || busy != lastReportedBusy) {
            lastReportedBusy = busy;
            changed |= setOutput("Busy", WireValue.ofBoolean(busy));
        }
        if (!wireInit || matched != lastReportedMatched) {
            lastReportedMatched = matched;
            changed |= setOutput("Matched", WireValue.ofBoolean(matched));
        }
        wireInit = true;
        if (changed) {
            setChanged();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
    }

    private boolean setOutput(String portId, WireValue value) {
        WireValue clean = value == null ? WireValue.ZERO : value;
        return !Objects.equals(outputs.put(portId, clean), clean);
    }

    // ---- SmartBlockEntity lifecycle (setRemoved is final in Create 6.0!) ----

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                host.engine().registerNodeWithGrace(addr, this);
                host.engine().scheduleDirty(addr);
                host.engine().notifyOutputsChanged(addr);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void remove() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
        }
        super.remove();
    }

    @Override
    public void invalidate() {
        if (level != null && level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
        }
        super.invalidate();
    }

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) {
            return v;
        }
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Resonant Mill";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (lastReportedMatched) {
            return "[Resonance Locked 3x]";
        }
        if (lastReportedBusy) {
            return "[Milling " + Math.round(millTicks * 100.0 / ResonantResourceLogic.BASE_MILL_TICKS) + "%]";
        }
        return "[Idle]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean base = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        tooltip.add(Component.literal("    Resonant Mill").withStyle(ChatFormatting.GOLD));
        ItemStack ore = inputInv.getStackInSlot(0);
        if (!ore.isEmpty()) {
            float freq = RawResonantOreItem.getFrequency(ore);
            double target = ResonantResourceLogic.computeTargetMillRpm(freq);
            boolean matched = ResonantResourceLogic.isRpmMatched(Math.abs(getSpeed()), freq);
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                    "    OreFreq: %.0f Hz → Target: %.0f RPM", freq, target))
                    .withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                    "    Progress: %d%% | ", Math.round(millTicks * 100.0 / ResonantResourceLogic.BASE_MILL_TICKS)))
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(matched ? "RESONANCE MATCHED (3x)" : "Untuned (1x)")
                            .withStyle(matched ? ChatFormatting.GREEN : ChatFormatting.YELLOW)));
        } else {
            tooltip.add(Component.literal("    Formula: Clamp(OreFreq * 2 + 16, 32, 128)")
                    .withStyle(ChatFormatting.GRAY));
        }
        return base || true;
    }

    // ---- Persistence ----

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("MillVer", SCHEMA_VERSION);
        if (!clientPacket) {
            tag.putInt("MillTicks", millTicks);
            tag.putInt("MatchedTicks", matchedTicks);
            tag.put("InputInv", inputInv.serializeNBT(registries));
            tag.put("OutputInv", outputInv.serializeNBT(registries));
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (!clientPacket) {
            millTicks = Math.max(0, tag.getInt("MillTicks"));
            matchedTicks = Math.max(0, tag.getInt("MatchedTicks"));
            if (tag.contains("InputInv", Tag.TAG_COMPOUND)) {
                inputInv.deserializeNBT(registries, tag.getCompound("InputInv"));
            }
            if (tag.contains("OutputInv", Tag.TAG_COMPOUND)) {
                outputInv.deserializeNBT(registries, tag.getCompound("OutputInv"));
            }
            wireInit = false;
        }
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        // No relative offsets to transform on Resonant Mill.
    }
}

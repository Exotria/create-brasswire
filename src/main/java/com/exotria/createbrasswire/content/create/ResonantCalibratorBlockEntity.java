package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.kinetic.ResonantCalibratorLogic;
import com.exotria.createbrasswire.core.kinetic.ResonantCalibratorLogic.Profile;
import com.exotria.createbrasswire.core.kinetic.ResonantCalibratorLogic.StepResult;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for the Tier 3 {@code Resonant Calibrator} benchtop signal-cleaning trainer.
 *
 * <p>Slot 0 accepts {@code Resonant Shard} / {@code Precision Lens} (-> {@code Calibrated Resonant Lens})
 * or {@code Blank Electron Chip} / {@code Blank Precision Chip} (-> {@code Interdimensional Radio Core}).
 * Slot 1 holds calibrated output items extractable by hand or Create Funnels/Hoppers.
 */
public class ResonantCalibratorBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("ConditionedIn", 0.0),
            PortSpec.numberInput("Profile", -1.0).asAdvanced(),

            PortSpec.numberOutput("ReferenceSignal"),
            PortSpec.numberOutput("TargetSignal"),
            PortSpec.numberOutput("SignalClarity"),
            PortSpec.numberOutput("Progress"),
            PortSpec.numberOutput("Locked"),
            PortSpec.stringOutput("Diagnosis"),
            PortSpec.numberOutput("Error").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final ItemStackHandler inventory = new ItemStackHandler(2) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot == 0 && isAcceptedInput(stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    private double conditionedIn = 0.0;
    private int profileOverride = -1;
    private int completedCycles = 0;
    private double progress = 0.0;
    private double lastClarity = 0.0;
    private boolean locked = false;
    private Profile activeProfile = Profile.JITTER;
    private boolean wireRegistered = false;
    private boolean chunkUnloaded = false;

    public ResonantCalibratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RESONANT_CALIBRATOR.get(), pos, state);
    }

    public IItemHandler getItemHandler() {
        return inventory;
    }

    public boolean isAcceptedInput(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        return item == ModItems.RESONANT_SHARD.get()
                || item == ModItems.PRISTINE_RESONANT_SHARD.get()
                || item == ModItems.PRECISION_LENS.get()
                || item == ModItems.BLANK_ELECTRON_CHIP.get()
                || item == ModItems.BLANK_PRECISION_CHIP.get();
    }

    private ItemStack resolveOutputFor(ItemStack input) {
        if (input.isEmpty()) return ItemStack.EMPTY;
        Item item = input.getItem();
        if (item == ModItems.BLANK_ELECTRON_CHIP.get() || item == ModItems.BLANK_PRECISION_CHIP.get()) {
            return new ItemStack(ModItems.INTERDIMENSIONAL_RADIO_CORE.get(), 1);
        }
        return new ItemStack(ModItems.CALIBRATED_RESONANT_LENS.get(), 1);
    }

    public boolean tryInteractWithItem(Player player, InteractionHand hand, ItemStack held) {
        if (!isAcceptedInput(held)) {
            return false;
        }
        ItemStack remainder = inventory.insertItem(0, held.copyWithCount(1), false);
        if (remainder.isEmpty()) {
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }
            if (level != null) {
                level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 0.7f, 1.25f);
            }
            return true;
        }
        return false;
    }

    public boolean tryExtractByHand(Player player) {
        ItemStack out = inventory.extractItem(1, 64, false);
        if (!out.isEmpty()) {
            if (!player.getInventory().add(out)) {
                player.drop(out, false);
            }
            return true;
        }
        ItemStack in = inventory.extractItem(0, 64, false);
        if (!in.isEmpty()) {
            if (!player.getInventory().add(in)) {
                player.drop(in, false);
            }
            return true;
        }
        return false;
    }

    public void tickServer() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (!wireRegistered) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }

        ItemStack inStack = inventory.getStackInSlot(0);
        ItemStack expectedOut = resolveOutputFor(inStack);
        boolean canAcceptOutput = !expectedOut.isEmpty()
                && inventory.insertItem(1, expectedOut, true).isEmpty();
        boolean hasWork = !inStack.isEmpty() && canAcceptOutput;

        // Sleep cleanly when no workpiece and no incoming ConditionedIn wire
        if (!hasWork && inputConnections.isEmpty() && constantOverrides.isEmpty()) {
            if (locked && getBlockState().hasProperty(ResonantCalibratorBlock.LOCKED)) {
                locked = false;
                sl.setBlock(worldPosition, getBlockState().setValue(ResonantCalibratorBlock.LOCKED, false), Block.UPDATE_ALL);
            }
            return;
        }

        activeProfile = profileOverride >= 0
                ? Profile.byIndex(profileOverride)
                : Profile.byIndex(completedCycles);

        StepResult res = ResonantCalibratorLogic.step(activeProfile, sl.getGameTime(), conditionedIn, progress, hasWork);
        progress = res.nextProgress();
        lastClarity = res.clarity();

        if (res.completed() && hasWork) {
            inventory.extractItem(0, 1, false);
            inventory.insertItem(1, expectedOut, false);
            completedCycles++;
            setChanged();
            sl.playSound(null, worldPosition, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.9f, 1.35f);
            sl.sendParticles(ParticleTypes.END_ROD,
                    worldPosition.getX() + 0.5, worldPosition.getY() + 0.9, worldPosition.getZ() + 0.5,
                    12, 0.25, 0.25, 0.25, 0.04);
        }

        if (res.locked() != locked && getBlockState().hasProperty(ResonantCalibratorBlock.LOCKED)) {
            sl.setBlock(worldPosition, getBlockState().setValue(ResonantCalibratorBlock.LOCKED, res.locked()), Block.UPDATE_ALL);
        }
        locked = res.locked();

        boolean changed = false;
        changed |= putOut("ReferenceSignal", WireValue.ofNumber(res.referenceSignal()));
        changed |= putOut("TargetSignal", WireValue.ofNumber(res.targetSignal()));
        changed |= putOut("SignalClarity", WireValue.ofNumber(res.clarity()));
        changed |= putOut("Progress", WireValue.ofNumber(progress));
        changed |= putOut("Locked", WireValue.ofNumber(locked ? 1.0 : 0.0));
        changed |= putOut("Diagnosis", WireValue.ofString(ResonantCalibratorLogic.formatDiagnosis(activeProfile, res.clarity())));
        changed |= putOut("Error", WireValue.ofNumber(res.error()));
        if (changed) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
    }

    private boolean putOut(String name, WireValue next) { return !Objects.equals(outputs.put(name, next), next); }
    private NodeAddr nodeAddr() { return NodeAddr.of(PosUtil.toGrid(worldPosition), 0); }
    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level == null) return;
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }
    }
    @Override public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                wireRegistered = false;
                LevelWireGraphHost.get(sl).engine().unloadNode(nodeAddr());
            }
        }
        super.onChunkUnloaded();
    }
    @Override public void setRemoved() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                wireRegistered = false;
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }
    @Override public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) return;
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
                }
        );
        if (changed) { setChanged(); syncClient(); }
    }

    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public WireValue getOutputValue(String id) {
        WireValue v = outputs.get(id);
        if (v != null) return v;
        PortSpec spec = findPort(id, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }
    @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(inputConnections); }
    @Override public WireValue getCachedInputValue(String id) { return cachedInputs.get(id); }
    @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cachedInputs.remove(id); else cachedInputs.put(id, v); }
    @Override public WireValue getConstantOverride(String id) { return constantOverrides.get(id); }
    @Override public void setConnection(int slot, String id, WireConnection c) {
        if (c == null) { inputConnections.remove(id); cachedInputs.remove(id); } else { inputConnections.put(id, c); }
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
        setChanged(); syncClient();
    }
    @Override public boolean removeConnection(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); return true; }
        return false;
    }
    @Override public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); }
    }
    @Override public boolean evaluate(WireEvaluationContext ctx) {
        conditionedIn = ctx.getInput("ConditionedIn").asNumber();
        double prof = ctx.getInput("Profile").asNumber();
        profileOverride = Double.isFinite(prof) && prof >= 0.0 ? (int) Math.floor(prof) : -1;
        return false;
    }
    @Override public String getInspectTitle(int slot) { return "Resonant Calibrator"; }
    @Override public String getExtraStatusBadge(int slot) {
        return locked ? String.format(Locale.ROOT, "[LOCK %.0f%%]", progress * 100.0) : "[" + activeProfile.code + "]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Resonant Calibrator").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    " + ResonantCalibratorLogic.formatDiagnosis(activeProfile, lastClarity))
                .withStyle(locked ? ChatFormatting.GREEN : ChatFormatting.AQUA));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    Clarity: %.0f%% · Progress: %.0f%%", lastClarity * 100.0, progress * 100.0))
                .withStyle(ChatFormatting.GRAY));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.put("Inventory", inventory.serializeNBT(r));
        tag.putInt("CompletedCycles", completedCycles);
        tag.putDouble("Progress", progress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("Inventory", Tag.TAG_COMPOUND)) inventory.deserializeNBT(r, tag.getCompound("Inventory"));
        completedCycles = tag.getInt("CompletedCycles");
        progress = tag.getDouble("Progress");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }
    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

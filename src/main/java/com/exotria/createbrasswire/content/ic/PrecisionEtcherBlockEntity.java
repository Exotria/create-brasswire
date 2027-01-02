package com.exotria.createbrasswire.content.ic;

import com.exotria.createbrasswire.api.HarmonicFieldState;
import com.exotria.createbrasswire.api.IHarmonicFieldConsumer;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.ic.PrecisionEtcherLogic;
import com.exotria.createbrasswire.core.ic.PrecisionEtcherLogic.EtchStep;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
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
 * Priority 3 Tier 3 {@code Precision Etcher} block entity ({@code precision_etcher}).
 *
 * <p>2-slot {@link IItemHandler} (Slot 0 accepts {@code blank_chip_t2} / {@code blank_chip_t3};
 * Slot 1 outputs {@code blank_chip_t3}, {@code optical_brass_conduit}, or reusable
 * {@code fouled_chip} rejects that clean right back into blanks via a {@code WireSpeaker}
 * Ultrasonic Bath!). Zero tick work when empty or disabled.
 */
public class PrecisionEtcherBlockEntity extends BlockEntity
        implements IWireNode, IHarmonicFieldConsumer, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Enable", 1.0),
            PortSpec.numberInput("Overclock", 0.0),
            PortSpec.numberInput("RecipeMode", 0.0).asAdvanced(),
            PortSpec.numberInput("JitterIn", 0.0).asAdvanced(),

            PortSpec.numberOutput("IncomingSurgeSU"),
            PortSpec.numberOutput("PhaseDrift"),
            PortSpec.numberOutput("Progress"),
            PortSpec.numberOutput("RejectRate"),
            PortSpec.numberOutput("Active"),
            PortSpec.numberOutput("Stalled").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final ItemStackHandler inventory = new ItemStackHandler(2) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            if (slot == 0) {
                return stack.is(ModItems.BLANK_ELECTRON_CHIP.get()) || stack.is(ModItems.BLANK_PRECISION_CHIP.get());
            }
            return false;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            syncClient();
        }
    };

    private boolean enabled = true;
    private double overclock = 0.0;
    private int recipeMode = PrecisionEtcherLogic.RECIPE_TIER3_BLANK;
    private double kineticJitter = 0.0;
    private double lastFieldPurity = 0.85;
    private double progress = 0.0;
    private boolean active = false;
    private boolean stalled = false;
    private EtchStep lastStep = PrecisionEtcherLogic.evaluateStep(0.0, 0.85, 0.0);
    private boolean chunkUnloaded = false;

    public PrecisionEtcherBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PRECISION_ETCHER.get(), pos, state);
    }

    public IItemHandler getItemHandler() {
        return inventory;
    }

    public boolean tryInsertFromHand(Player player, ItemStack held) {
        if (!inventory.isItemValid(0, held)) {
            return false;
        }
        ItemStack rem = inventory.insertItem(0, held.copyWithCount(1), false);
        if (rem.isEmpty()) {
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }
            if (level instanceof ServerLevel sl) {
                sl.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.5f, 1.2f);
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return true;
        }
        return false;
    }

    public void extractOutputToPlayer(Player player) {
        ItemStack out = inventory.extractItem(1, 64, false);
        if (out.isEmpty()) {
            out = inventory.extractItem(0, 64, false);
        }
        if (!out.isEmpty()) {
            if (!player.getInventory().add(out)) {
                player.drop(out, false);
            }
            if (level instanceof ServerLevel sl) {
                sl.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1.15f);
            }
        }
    }

    @Override
    public double getRequestedFieldLoad() {
        return active ? (1.0 + overclock * 2.0) : 0.0;
    }

    public void applyHarmonicField(HarmonicFieldState state) {
        if (state != null) {
            lastFieldPurity = state.pureField() ? 1.0 : Math.max(0.0, 1.0 - state.fieldNoise());
        }
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        ItemStack input = inventory.getStackInSlot(0);
        boolean hasWork = enabled && !input.isEmpty() && canAcceptOutput();
        if (!hasWork) {
            if (active) {
                active = false;
                updateActiveState(sl, false);
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return;
        }

        EtchStep step = PrecisionEtcherLogic.evaluateStep(overclock, lastFieldPurity, kineticJitter);
        lastStep = step;
        stalled = step.stalled();
        if (!active) {
            active = true;
            updateActiveState(sl, true);
        }

        if (!step.stalled()) {
            progress += step.speedMultiplier() / PrecisionEtcherLogic.BASE_ETCH_TICKS;
            if (progress >= 1.0) {
                progress = 0.0;
                completeEtch(sl, step);
            }
        }

        if ((sl.getGameTime() % 5L) == 0L) {
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    private boolean canAcceptOutput() {
        ItemStack out = inventory.getStackInSlot(1);
        return out.isEmpty() || out.getCount() < out.getMaxStackSize();
    }

    private void completeEtch(ServerLevel sl, EtchStep step) {
        ItemStack in = inventory.getStackInSlot(0);
        if (in.isEmpty()) return;
        boolean fouled = PrecisionEtcherLogic.isFouledOutcome(step.rejectProbability(), sl.getGameTime() ^ worldPosition.asLong());
        ItemStack produced;
        if (fouled) {
            produced = new ItemStack(ModItems.FOULED_CHIP.get(), 1);
        } else if (recipeMode == PrecisionEtcherLogic.RECIPE_OPTICAL_CONDUIT) {
            produced = new ItemStack(ModItems.OPTICAL_BRASS_CONDUIT.get(), step.pureFieldBonus() ? 2 : 1);
        } else {
            produced = new ItemStack(ModItems.BLANK_PRECISION_CHIP.get(), step.pureFieldBonus() ? 2 : 1);
        }

        ItemStack existing = inventory.getStackInSlot(1);
        if (existing.isEmpty()) {
            inventory.setStackInSlot(1, produced);
        } else if (ItemStack.isSameItemSameComponents(existing, produced)
                && existing.getCount() + produced.getCount() <= existing.getMaxStackSize()) {
            existing.grow(produced.getCount());
            inventory.setStackInSlot(1, existing);
        } else {
            return; // wait for output slot to clear (never destroy items!)
        }

        in.shrink(1);
        inventory.setStackInSlot(0, in);
        sl.playSound(null, worldPosition,
                fouled ? SoundEvents.FIRE_EXTINGUISH : SoundEvents.ANVIL_USE,
                SoundSource.BLOCKS, 0.45f, fouled ? 0.8f : 1.45f);
        setChanged();
        syncClient();
    }

    private void updateActiveState(ServerLevel sl, boolean nextActive) {
        BlockState st = getBlockState();
        if (st.hasProperty(PrecisionEtcherBlock.ACTIVE) && st.getValue(PrecisionEtcherBlock.ACTIVE) != nextActive) {
            sl.setBlock(worldPosition, st.setValue(PrecisionEtcherBlock.ACTIVE, nextActive), Block.UPDATE_CLIENTS);
        }
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level == null) return;
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(nodeAddr());
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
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
        if (inputConnections.remove(id) != null) {
            cachedInputs.remove(id);
            setChanged(); syncClient();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return true;
        }
        return false;
    }
    @Override public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); }
    }

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        enabled = ctx.getInput("Enable").asBoolean();
        overclock = PrecisionEtcherLogic.clampOverclock(ctx.getInput("Overclock").asNumber());
        recipeMode = ((int) Math.rint(ctx.getInput("RecipeMode").asNumber())) == 1
                ? PrecisionEtcherLogic.RECIPE_OPTICAL_CONDUIT
                : PrecisionEtcherLogic.RECIPE_TIER3_BLANK;
        kineticJitter = Math.max(0.0, Math.min(1.0, ctx.getInput("JitterIn").asNumber()));

        lastStep = PrecisionEtcherLogic.evaluateStep(overclock, lastFieldPurity, kineticJitter);
        stalled = lastStep.stalled();

        boolean changed = false;
        changed |= putOut("IncomingSurgeSU", WireValue.ofNumber(lastStep.incomingSurgeSu()));
        changed |= putOut("PhaseDrift", WireValue.ofNumber(lastStep.phaseDrift()));
        changed |= putOut("Progress", WireValue.ofNumber(progress));
        changed |= putOut("RejectRate", WireValue.ofNumber(lastStep.rejectProbability()));
        changed |= putOut("Active", WireValue.ofBoolean(active));
        changed |= putOut("Stalled", WireValue.ofBoolean(stalled));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Precision Etcher"; }
    @Override public String getExtraStatusBadge(int slot) {
        if (stalled) return "[DRIFT STALL]";
        return active ? String.format(Locale.ROOT, "[%.0f%% %.0fSU]", progress * 100.0, lastStep.incomingSurgeSu()) : "[IDLE]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Precision Etcher").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Surge: %.0f SU · Drift: %.0f%% · Reject: %.0f%%",
                        lastStep.incomingSurgeSu(), lastStep.phaseDrift() * 100.0, lastStep.rejectProbability() * 100.0))
                .withStyle(stalled ? ChatFormatting.RED : ChatFormatting.AQUA));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.put("Inventory", inventory.serializeNBT(r));
        tag.putDouble("Progress", progress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("Inventory")) inventory.deserializeNBT(r, tag.getCompound("Inventory"));
        progress = tag.getDouble("Progress");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", active);
        tag.putBoolean("Stalled", stalled);
        tag.putDouble("Progress", progress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        active = tag.getBoolean("Active");
        stalled = tag.getBoolean("Stalled");
        progress = tag.getDouble("Progress");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

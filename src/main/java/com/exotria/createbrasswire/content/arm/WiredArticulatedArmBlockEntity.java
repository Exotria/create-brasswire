package com.exotria.createbrasswire.content.arm;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.arm.WiredArmLogic;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.ArmMode;
import com.exotria.createbrasswire.core.arm.WiredArmLogic.SlewResult;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Clearable;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Priority 3 {@code Wired Articulated Arm} block entity ({@code wired_articulated_arm}).
 *
 * <p>Zero idle tick cost when stationary at target. Supports Item Mode (container + world item
 * pickup/deposit respecting optional {@code [Adv] Filter}), Block Mode (atomic NBT transfer with
 * {@code #create_brasswire:arm_immovable} and {@code FakePlayer}/{@code BlockEvent.BreakEvent}
 * claim-mod safety), and Sable Sublevel Grapple Mode.
 */
public class WiredArticulatedArmBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    public static final TagKey<Block> ARM_IMMOVABLE_TAG = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "arm_immovable"));

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.vectorInput("TargetPos"),
            PortSpec.numberInput("Grip", 0.0),
            PortSpec.numberInput("Mode", 0.0),
            PortSpec.numberInput("Speed", 1.0).asAdvanced(),
            PortSpec.itemFilterInput("Filter").asAdvanced(),
            PortSpec.numberInput("WorldCoords", 0.0).asAdvanced(),

            PortSpec.numberOutput("AtTarget"),
            PortSpec.numberOutput("Holding"),
            PortSpec.stringOutput("HeldItem"),
            PortSpec.numberOutput("Blocked"),
            PortSpec.vectorOutput("ActualPos").asAdvanced(),
            PortSpec.numberOutput("PositionError").asAdvanced(),
            PortSpec.numberOutput("LoadStrain").asAdvanced(),
            PortSpec.numberOutput("PayloadMass").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private Vec3d targetOffset = new Vec3d(0.0, 1.5, 0.0);
    private Vec3d actualOffset = new Vec3d(0.0, 1.5, 0.0);
    private ArmMode mode = ArmMode.ITEM;
    private double speedScale = 1.0;
    private MatchSpec itemFilter = MatchSpec.EMPTY;
    private boolean gripCommand = false;
    private boolean prevGripCommand = false;
    private boolean pendingGripAction = false;
    private boolean highSpeed = false;

    private boolean atTarget = true;
    private boolean blocked = false;
    private double positionError = 0.0;
    private double loadStrain = 0.0;

    private ItemStack heldItem = ItemStack.EMPTY;
    @Nullable
    private BlockState heldBlockState = null;
    @Nullable
    private CompoundTag heldBlockNbt = null;
    private boolean clientHoldingFlag = false;
    private boolean chunkUnloaded = false;

    public WiredArticulatedArmBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRED_ARTICULATED_ARM.get(), pos, state);
    }

    public Vec3d getActualOffset() { return actualOffset; }
    public boolean isHighSpeed() { return highSpeed; }
    public boolean isHoldingAnything() {
        if (level != null && level.isClientSide) {
            return clientHoldingFlag || getBlockState().getOptionalValue(WiredArticulatedArmBlock.HOLDING).orElse(false);
        }
        return !heldItem.isEmpty() || heldBlockState != null;
    }

    public double currentPayloadMass() {
        if (heldBlockState != null) {
            return 3.0;
        }
        if (!heldItem.isEmpty()) {
            return 0.5 + (heldItem.getCount() / 64.0);
        }
        return 0.0;
    }

    public boolean installHighSpeedUpgrade(Player player, ItemStack stack) {
        if (highSpeed || !(level instanceof ServerLevel sl)) {
            return false;
        }
        highSpeed = true;
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        setChanged();
        syncClient();
        sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.4f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.arm_upgraded"), true);
        return true;
    }

    public void dropHeldContents() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!heldItem.isEmpty()) {
            Containers.dropItemStack(sl, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5, heldItem.copy());
            heldItem = ItemStack.EMPTY;
        }
        if (heldBlockState != null) {
            ItemStack blockItem = new ItemStack(heldBlockState.getBlock().asItem());
            if (!blockItem.isEmpty()) {
                Containers.dropItemStack(sl, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5, blockItem);
            }
            heldBlockState = null;
            heldBlockNbt = null;
        }
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (atTarget && !pendingGripAction) {
            return; // 0 idle CPU cost when parked at target!
        }

        SlewResult step = WiredArmLogic.slewStep(
                actualOffset, targetOffset, highSpeed, speedScale, currentPayloadMass(), 0.05);
        boolean moved = !step.nextPos().equals(actualOffset);
        actualOffset = step.nextPos();
        positionError = step.positionError();
        atTarget = step.atTarget();
        loadStrain = step.loadStrain();

        if (atTarget && pendingGripAction) {
            pendingGripAction = false;
            executeGripAction(sl, gripCommand);
        }

        if (moved && (sl.getGameTime() % 2L == 0L || atTarget)) {
            syncClient();
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        } else if (atTarget) {
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    private void executeGripAction(ServerLevel sl, boolean grab) {
        blocked = false;
        Vec3 tipWorld = new Vec3(
                worldPosition.getX() + 0.5 + actualOffset.x(),
                worldPosition.getY() + 0.5 + actualOffset.y(),
                worldPosition.getZ() + 0.5 + actualOffset.z()
        );
        BlockPos tipBlock = BlockPos.containing(tipWorld);
        if (WiredArmLogic.isSelfPosition(PosUtil.toGrid(worldPosition), PosUtil.toGrid(tipBlock))) {
            blocked = true;
            return;
        }

        switch (mode) {
            case ITEM -> {
                if (grab) {
                    if (!isHoldingAnything()) {
                        blocked = !tryGrabItem(sl, tipBlock, tipWorld);
                    }
                } else if (!heldItem.isEmpty()) {
                    blocked = !tryReleaseItem(sl, tipBlock, tipWorld);
                }
            }
            case BLOCK -> {
                if (grab) {
                    if (!isHoldingAnything()) {
                        IItemHandler handler = sl.getCapability(Capabilities.ItemHandler.BLOCK, tipBlock, null);
                        if (handler != null) {
                            // Container-to-block pickup: extract 1 matching BlockItem into heldBlockState.
                            // Never fall through to ripping up the supply container itself when out of stock.
                            blocked = !tryExtractBlockFromContainer(sl, tipBlock, handler);
                        } else {
                            blocked = !tryLiftBlockAtomic(sl, tipBlock);
                        }
                    }
                } else if (heldBlockState != null) {
                    blocked = !tryPlaceBlockAtomic(sl, tipBlock);
                }
            }
            case SUBLEVEL_GRAPPLE -> {
                // Safe no-op fallback when Create: Simulated / Sable sublevels aren't grappled
                blocked = grab;
            }
        }
        updateHoldingBlockState(sl);
        setChanged();
        syncClient();
    }

    private java.util.Collection<String> extractTagIdsIfNeeded(ItemStack stack) {
        if (itemFilter == null || !itemFilter.isTag()) {
            return Collections.emptySet();
        }
        List<String> tags = new ArrayList<>(4);
        stack.getTags().forEach(t -> tags.add(t.location().toString()));
        return tags;
    }

    private boolean matchesFilter(ItemStack stack) {
        if (itemFilter == null || itemFilter.isEmpty()) {
            return true;
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return itemFilter.matches(id, extractTagIdsIfNeeded(stack));
    }

    private boolean tryGrabItem(ServerLevel sl, BlockPos tipBlock, Vec3 tipWorld) {
        IItemHandler handler = sl.getCapability(Capabilities.ItemHandler.BLOCK, tipBlock, null);
        if (handler != null) {
            for (int i = 0; i < handler.getSlots(); i++) {
                ItemStack sim = handler.extractItem(i, 64, true);
                if (!sim.isEmpty() && matchesFilter(sim)) {
                    ItemStack taken = handler.extractItem(i, sim.getCount(), false);
                    if (!taken.isEmpty()) {
                        heldItem = taken;
                        sl.playSound(null, tipBlock, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1.2f);
                        return true;
                    }
                }
            }
        }
        AABB box = new AABB(tipWorld.x - 1.2, tipWorld.y - 1.2, tipWorld.z - 1.2,
                tipWorld.x + 1.2, tipWorld.y + 1.2, tipWorld.z + 1.2);
        List<ItemEntity> drops = sl.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && matchesFilter(e.getItem()));
        if (!drops.isEmpty()) {
            ItemEntity ent = drops.getFirst();
            heldItem = ent.getItem().copy();
            ent.discard();
            sl.playSound(null, tipBlock, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1.2f);
            return true;
        }
        return false;
    }

    private boolean tryReleaseItem(ServerLevel sl, BlockPos tipBlock, Vec3 tipWorld) {
        IItemHandler handler = sl.getCapability(Capabilities.ItemHandler.BLOCK, tipBlock, null);
        if (handler != null) {
            ItemStack remaining = heldItem.copy();
            for (int i = 0; i < handler.getSlots() && !remaining.isEmpty(); i++) {
                remaining = handler.insertItem(i, remaining, false);
            }
            heldItem = remaining;
            sl.playSound(null, tipBlock, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.5f, 1.0f);
            return heldItem.isEmpty();
        }
        ItemEntity dropped = new ItemEntity(sl, tipWorld.x, tipWorld.y, tipWorld.z, heldItem.copy());
        dropped.setDeltaMovement(Vec3.ZERO);
        sl.addFreshEntity(dropped);
        heldItem = ItemStack.EMPTY;
        return true;
    }

    private boolean tryExtractBlockFromContainer(ServerLevel sl, BlockPos tipBlock, IItemHandler handler) {
        List<WiredArmLogic.ContainerSlotCandidate> candidates = new ArrayList<>(handler.getSlots());
        for (int i = 0; i < handler.getSlots(); i++) {
            ItemStack sim = handler.extractItem(i, 1, true);
            if (sim.isEmpty()) {
                continue;
            }
            boolean placeable = false;
            if (sim.getItem() instanceof BlockItem bi) {
                Block blk = bi.getBlock();
                placeable = blk != Blocks.AIR && !blk.defaultBlockState().is(ARM_IMMOVABLE_TAG);
            }
            String id = BuiltInRegistries.ITEM.getKey(sim.getItem()).toString();
            candidates.add(new WiredArmLogic.ContainerSlotCandidate(i, id, placeable, extractTagIdsIfNeeded(sim)));
        }
        int slot = WiredArmLogic.selectBlockSupplySlot(candidates, itemFilter);
        if (slot < 0) {
            return false;
        }
        ItemStack taken = handler.extractItem(slot, 1, false);
        if (taken.isEmpty() || !(taken.getItem() instanceof BlockItem blockItem)) {
            return false;
        }
        Block block = blockItem.getBlock();
        if (block == Blocks.AIR) {
            return false;
        }
        heldBlockState = taken.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY)
                .apply(block.defaultBlockState());
        CustomData beData = taken.get(DataComponents.BLOCK_ENTITY_DATA);
        heldBlockNbt = beData != null ? beData.copyTag() : null;
        sl.playSound(null, tipBlock, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1.1f);
        return true;
    }

    private boolean tryLiftBlockAtomic(ServerLevel sl, BlockPos tipBlock) {
        if (!sl.isLoaded(tipBlock)) return false;
        BlockState target = sl.getBlockState(tipBlock);
        if (target.isAir() || target.is(ARM_IMMOVABLE_TAG) || target.getDestroySpeed(sl, tipBlock) < 0.0f) {
            return false;
        }
        FakePlayer fp = FakePlayerFactory.getMinecraft(sl);
        BlockEvent.BreakEvent breakEvt = new BlockEvent.BreakEvent(sl, tipBlock, target, fp);
        NeoForge.EVENT_BUS.post(breakEvt);
        if (breakEvt.isCanceled()) {
            return false;
        }

        BlockEntity be = sl.getBlockEntity(tipBlock);
        CompoundTag savedNbt = null;
        if (be != null) {
            savedNbt = be.saveWithoutMetadata(sl.registryAccess());
            Clearable.tryClear(be); // prevent duplicate item spill on setBlock(AIR)
        }
        if (!sl.setBlock(tipBlock, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)) {
            return false;
        }
        heldBlockState = target;
        heldBlockNbt = savedNbt;
        sl.playSound(null, tipBlock, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.55f, 1.15f);
        return true;
    }

    private boolean tryPlaceBlockAtomic(ServerLevel sl, BlockPos tipBlock) {
        if (!sl.isLoaded(tipBlock) || heldBlockState == null) return false;
        BlockState existing = sl.getBlockState(tipBlock);
        if (!existing.canBeReplaced() || !heldBlockState.canSurvive(sl, tipBlock)) {
            return false;
        }
        // Capture pre-placement snapshot before setBlock because NeoForge EntityPlaceEvent reads
        // placedBlock from snapshot.getCurrentState() when the actor is a Player/FakePlayer.
        FakePlayer fp = FakePlayerFactory.getMinecraft(sl);
        BlockSnapshot snapshot = BlockSnapshot.create(sl.dimension(), sl, tipBlock);
        if (!sl.setBlock(tipBlock, heldBlockState, Block.UPDATE_ALL)) {
            return false;
        }
        if (EventHooks.onBlockPlace(fp, snapshot, Direction.UP)) {
            snapshot.restore(Block.UPDATE_ALL);
            return false;
        }
        if (heldBlockNbt != null) {
            BlockEntity placedBe = sl.getBlockEntity(tipBlock);
            if (placedBe != null) {
                CompoundTag copy = heldBlockNbt.copy();
                copy.putInt("x", tipBlock.getX());
                copy.putInt("y", tipBlock.getY());
                copy.putInt("z", tipBlock.getZ());
                placedBe.loadWithComponents(copy, sl.registryAccess());
                placedBe.setChanged();
            }
        }
        heldBlockState = null;
        heldBlockNbt = null;
        sl.playSound(null, tipBlock, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.55f, 1.0f);
        return true;
    }

    private void updateHoldingBlockState(ServerLevel sl) {
        boolean holding = isHoldingAnything();
        BlockState st = getBlockState();
        if (st.hasProperty(WiredArticulatedArmBlock.HOLDING) && st.getValue(WiredArticulatedArmBlock.HOLDING) != holding) {
            sl.setBlock(worldPosition, st.setValue(WiredArticulatedArmBlock.HOLDING, holding), Block.UPDATE_CLIENTS);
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
        mode = ArmMode.fromId((int) Math.rint(ctx.getInput("Mode").asNumber()));
        speedScale = ctx.getInput("Speed").asNumber();
        itemFilter = ctx.getInput("Filter").asItemFilter();
        boolean worldCoords = ctx.getInput("WorldCoords").asBoolean();

        Vec3d rawTarget = ctx.getInput("TargetPos").asVector();
        Vec3d armCenter = new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        Vec3d nextTarget = WiredArmLogic.resolveTargetOffset(rawTarget, armCenter, worldCoords, highSpeed);
        if (!nextTarget.equals(targetOffset)) {
            targetOffset = nextTarget;
            atTarget = false;
        }

        boolean nextGrip = ctx.getInput("Grip").asBoolean();
        if (nextGrip != prevGripCommand) {
            gripCommand = nextGrip;
            prevGripCommand = nextGrip;
            pendingGripAction = true;
        }

        String heldLabel = "";
        if (heldBlockState != null) {
            heldLabel = BuiltInRegistries.BLOCK.getKey(heldBlockState.getBlock()).toString();
        } else if (!heldItem.isEmpty()) {
            heldLabel = BuiltInRegistries.ITEM.getKey(heldItem.getItem()).toString();
        }

        boolean changed = false;
        changed |= putOut("AtTarget", WireValue.ofBoolean(atTarget));
        changed |= putOut("Holding", WireValue.ofBoolean(isHoldingAnything()));
        changed |= putOut("HeldItem", WireValue.ofString(heldLabel));
        changed |= putOut("Blocked", WireValue.ofBoolean(blocked));
        changed |= putOut("ActualPos", WireValue.ofVector(actualOffset));
        changed |= putOut("PositionError", WireValue.ofNumber(positionError));
        changed |= putOut("LoadStrain", WireValue.ofNumber(loadStrain));
        changed |= putOut("PayloadMass", WireValue.ofNumber(currentPayloadMass()));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Wired Articulated Arm"; }
    @Override public String getExtraStatusBadge(int slot) {
        return "[" + mode.displayName + (isHoldingAnything() ? " HOLDING" : (atTarget ? " READY" : " MOVING")) + "]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Wired Articulated Arm" + (highSpeed ? " (High-Speed)" : "")).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Mode: %s · Tip: (%.1f, %.1f, %.1f)",
                        mode.displayName, actualOffset.x(), actualOffset.y(), actualOffset.z()))
                .withStyle(blocked ? ChatFormatting.RED : ChatFormatting.AQUA));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putDouble("ActX", actualOffset.x());
        tag.putDouble("ActY", actualOffset.y());
        tag.putDouble("ActZ", actualOffset.z());
        tag.putBoolean("HighSpeed", highSpeed);
        if (!heldItem.isEmpty()) {
            tag.put("HeldItem", heldItem.save(r));
        }
        if (heldBlockState != null) {
            tag.put("HeldBlockState", NbtUtils.writeBlockState(heldBlockState));
        }
        if (heldBlockNbt != null) {
            tag.put("HeldBlockNbt", heldBlockNbt.copy());
        }
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("ActX")) {
            actualOffset = new Vec3d(tag.getDouble("ActX"), tag.getDouble("ActY"), tag.getDouble("ActZ"));
        }
        highSpeed = tag.getBoolean("HighSpeed");
        heldItem = tag.contains("HeldItem") ? ItemStack.parseOptional(r, tag.getCompound("HeldItem")) : ItemStack.EMPTY;
        heldBlockState = tag.contains("HeldBlockState")
                ? NbtUtils.readBlockState(r.lookupOrThrow(Registries.BLOCK), tag.getCompound("HeldBlockState"))
                : null;
        heldBlockNbt = tag.contains("HeldBlockNbt") ? tag.getCompound("HeldBlockNbt").copy() : null;
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("ActX", actualOffset.x());
        tag.putDouble("ActY", actualOffset.y());
        tag.putDouble("ActZ", actualOffset.z());
        tag.putBoolean("HighSpeed", highSpeed);
        tag.putBoolean("HoldingFlag", isHoldingAnything());
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        if (tag.contains("ActX")) {
            actualOffset = new Vec3d(tag.getDouble("ActX"), tag.getDouble("ActY"), tag.getDouble("ActZ"));
        }
        highSpeed = tag.getBoolean("HighSpeed");
        clientHoldingFlag = tag.getBoolean("HoldingFlag");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

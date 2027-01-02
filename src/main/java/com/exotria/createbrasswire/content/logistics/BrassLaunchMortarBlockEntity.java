package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic.DropStatus;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic.SupplyDropPlan;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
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
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Priority 5C {@code Brass Launch Mortar} block entity ({@code brass_launch_mortar}).
 *
 * <p>Zero idle tick cost when no drop pod is in flight. Launches a parachuting supply drop
 * capsule from its 9-slot payload bay onto the wired {@code TargetPos (Vec3)} (never force-loading
 * unloaded chunks).
 */
public class BrassLaunchMortarBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.vectorInput("TargetPos"),
            PortSpec.numberInput("Launch", 0.0),
            PortSpec.numberInput("MaxRange", SupplyAndRecallLogic.DEFAULT_MORTAR_RANGE).asAdvanced(),

            PortSpec.numberOutput("Ready"),
            PortSpec.numberOutput("ItemCount"),
            PortSpec.numberOutput("InFlight"),
            PortSpec.stringOutput("Status")
    );

    private final ItemStackHandler payloadBay = new ItemStackHandler(9) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
        }
    };

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private Vec3d targetPos = Vec3d.ZERO;
    private double maxRange = SupplyAndRecallLogic.DEFAULT_MORTAR_RANGE;
    private boolean prevLaunchHigh = false;
    private long lastLaunchTick = -200L;
    private String statusText = "Ready — load supplies and wire TargetPos + Launch.";

    // Active in-flight capsule state
    private boolean inFlight = false;
    private Vec3d activeDropTarget = Vec3d.ZERO;
    private int flightTicksRemaining = 0;
    private final List<ItemStack> inFlightItems = new ArrayList<>();
    private boolean chunkUnloaded = false;

    public BrassLaunchMortarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_LAUNCH_MORTAR.get(), pos, state);
    }

    public IItemHandler getItemHandler() {
        return payloadBay;
    }

    public boolean insertItemFromPlayer(Player player, ItemStack stack) {
        ItemStack rem = stack.copy();
        for (int i = 0; i < payloadBay.getSlots() && !rem.isEmpty(); i++) {
            rem = payloadBay.insertItem(i, rem, false);
        }
        if (rem.getCount() < stack.getCount()) {
            if (!player.getAbilities().instabuild) {
                stack.setCount(rem.getCount());
            }
            player.displayClientMessage(Component.literal("Loaded into Brass Launch Mortar (" + countBayItems() + " items ready)."), true);
            if (level instanceof ServerLevel sl) {
                sl.playSound(null, worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 1.25f);
            }
            return true;
        }
        return false;
    }

    public List<ItemStack> drainAllItems() {
        List<ItemStack> out = new ArrayList<>(inFlightItems);
        inFlightItems.clear();
        inFlight = false;
        for (int i = 0; i < payloadBay.getSlots(); i++) {
            ItemStack st = payloadBay.getStackInSlot(i);
            if (!st.isEmpty()) {
                out.add(st.copy());
                payloadBay.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        return out;
    }

    private int countBayItems() {
        int total = 0;
        for (int i = 0; i < payloadBay.getSlots(); i++) {
            total += payloadBay.getStackInSlot(i).getCount();
        }
        return total;
    }

    private void tryLaunch(ServerLevel sl) {
        if (inFlight) {
            statusText = "Capsule already descending...";
            return;
        }
        long now = sl.getGameTime();
        BlockPos targetBp = BlockPos.containing(targetPos.x(), targetPos.y(), targetPos.z());
        boolean loaded = sl.isLoaded(targetBp);
        SupplyDropPlan plan = SupplyAndRecallLogic.planSupplyDrop(
                new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5),
                targetPos,
                maxRange,
                countBayItems(),
                loaded,
                now - lastLaunchTick
        );
        statusText = plan.message();
        if (plan.status() != DropStatus.LAUNCHED) {
            return;
        }

        // Atomically move payloadBay into inFlightItems
        inFlightItems.clear();
        for (int i = 0; i < payloadBay.getSlots(); i++) {
            ItemStack st = payloadBay.getStackInSlot(i);
            if (!st.isEmpty()) {
                inFlightItems.add(st.copy());
                payloadBay.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
        inFlight = true;
        activeDropTarget = targetPos;
        flightTicksRemaining = plan.flightTicks();
        lastLaunchTick = now;

        sl.playSound(null, worldPosition, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.7f, 1.45f);
        sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                worldPosition.getX() + 0.5, worldPosition.getY() + 1.2, worldPosition.getZ() + 0.5,
                14, 0.25, 0.5, 0.25, 0.08);
        setChanged();
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !inFlight) {
            return; // 0 idle tick cost when no capsule is in flight!
        }
        flightTicksRemaining--;
        if (flightTicksRemaining % 5 == 0) {
            BlockPos bp = BlockPos.containing(activeDropTarget.x(), activeDropTarget.y(), activeDropTarget.z());
            if (sl.isLoaded(bp)) {
                double descentY = activeDropTarget.y() + 1.0 + (flightTicksRemaining * 0.6);
                sl.sendParticles(ParticleTypes.END_ROD, activeDropTarget.x(), descentY, activeDropTarget.z(), 3, 0.2, 0.1, 0.2, 0.0);
                sl.sendParticles(ParticleTypes.CLOUD, activeDropTarget.x(), descentY + 1.5, activeDropTarget.z(), 3, 0.5, 0.1, 0.5, 0.0);
            }
        }
        if (flightTicksRemaining <= 0) {
            deliverDropPod(sl);
        }
    }

    private void deliverDropPod(ServerLevel sl) {
        inFlight = false;
        BlockPos bp = BlockPos.containing(activeDropTarget.x(), activeDropTarget.y(), activeDropTarget.z());
        double dropX = activeDropTarget.x();
        double dropY = activeDropTarget.y() + 0.5;
        double dropZ = activeDropTarget.z();
        if (!sl.isLoaded(bp)) {
            // Target chunk unloaded mid-flight -> safely return cargo to mortar base!
            dropX = worldPosition.getX() + 0.5;
            dropY = worldPosition.getY() + 1.2;
            dropZ = worldPosition.getZ() + 0.5;
            statusText = "Drop zone unloaded mid-flight — supplies returned safely to mortar.";
        } else {
            int surfY = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bp.getX(), bp.getZ());
            if (dropY < surfY - 2.0 && sl.canSeeSky(bp.atY(surfY))) {
                dropY = surfY + 0.5;
            }
            sl.playSound(null, BlockPos.containing(dropX, dropY, dropZ),
                    SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.7f, 1.3f);
            sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, dropX, dropY, dropZ, 16, 0.5, 0.3, 0.5, 0.04);
            statusText = "Supply drop pod delivered!";
        }
        for (ItemStack st : inFlightItems) {
            if (!st.isEmpty()) {
                Containers.dropItemStack(sl, dropX, dropY, dropZ, st);
            }
        }
        inFlightItems.clear();
        setChanged();
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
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

    @Override
    public WireValue getOutputValue(String id) {
        WireValue v = outputs.get(id);
        if (v != null) return v;
        PortSpec spec = findPort(id, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(inputConnections); }
    @Override public WireValue getCachedInputValue(String id) { return cachedInputs.get(id); }
    @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cachedInputs.remove(id); else cachedInputs.put(id, v); }
    @Override public WireValue getConstantOverride(String id) { return constantOverrides.get(id); }

    @Override
    public void setConnection(int slot, String id, WireConnection c) {
        if (c == null) { inputConnections.remove(id); cachedInputs.remove(id); } else { inputConnections.put(id, c); }
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
        setChanged(); syncClient();
    }

    @Override
    public boolean removeConnection(int slot, String id) {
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

    @Override
    public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); }
    }

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        targetPos = ctx.getInput("TargetPos").asVector();
        maxRange = SupplyAndRecallLogic.clampMortarRange(ctx.getInput("MaxRange").asNumber());
        boolean launchHigh = ctx.getInput("Launch").asBoolean();
        if (!prevLaunchHigh && launchHigh && level instanceof ServerLevel sl) {
            tryLaunch(sl);
        }
        prevLaunchHigh = launchHigh;

        int count = countBayItems();
        boolean ready = !inFlight && count > 0
                && (level instanceof ServerLevel sl && (sl.getGameTime() - lastLaunchTick) >= SupplyAndRecallLogic.MORTAR_COOLDOWN_TICKS);

        boolean changed = false;
        changed |= putOut("Ready", WireValue.ofBoolean(ready));
        changed |= putOut("ItemCount", WireValue.ofNumber(count));
        changed |= putOut("InFlight", WireValue.ofBoolean(inFlight));
        changed |= putOut("Status", WireValue.ofString(statusText));
        return changed;
    }

    private boolean putOut(String id, WireValue val) {
        return !Objects.equals(outputs.put(id, val), val);
    }

    @Override public String getInspectTitle(int slot) { return "Brass Launch Mortar"; }
    @Override public String getExtraStatusBadge(int slot) {
        return String.format(Locale.ROOT, "[BAY:%d %s]", countBayItems(), inFlight ? "IN-FLIGHT" : "READY");
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Brass Launch Mortar").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Payload Bay: " + countBayItems() + " items · " + statusText).withStyle(ChatFormatting.AQUA));
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.put("PayloadBay", payloadBay.serializeNBT(r));
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("PayloadBay")) payloadBay.deserializeNBT(r, tag.getCompound("PayloadBay"));
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

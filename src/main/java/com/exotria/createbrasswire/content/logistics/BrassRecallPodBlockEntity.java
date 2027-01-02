package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.telemetry.BrassTransponderItem;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic;
import com.exotria.createbrasswire.core.logistics.SupplyAndRecallLogic.RecallDecision;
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
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
import java.util.Set;
import java.util.UUID;

/**
 * Priority 5C {@code Emergency Recall / Phase-Locked Ejector Pod} block entity
 * ({@code brass_recall_pod}).
 *
 * <p>Zero server tick cost! 100% event-driven on rising edge of {@code Recall}: validates crystal
 * fuel, pilot opt-in consent, and cooldown, then safely yanks the pilot across dimensions into
 * the pod with brief Resistance II and fire/fall-damage clearance.
 */
public class BrassRecallPodBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Recall", 0.0),
            PortSpec.stringInput("NetworkKey").asAdvanced(),

            PortSpec.numberOutput("Ready"),
            PortSpec.numberOutput("CrystalCount"),
            PortSpec.stringOutput("BoundPlayer"),
            PortSpec.stringOutput("Status")
    );

    private final ItemStackHandler crystalSlot = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return isValidCrystal(stack);
        }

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

    private UUID boundPlayerUuid = null;
    private String boundPlayerName = "";
    private String networkKey = "";
    private boolean prevRecallHigh = false;
    private long lastRecallTick = -200L;
    private String statusText = "Right-click to bind pilot & insert a Resonance Crystal.";
    private boolean chunkUnloaded = false;

    public BrassRecallPodBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_RECALL_POD.get(), pos, state);
    }

    public static boolean isValidCrystal(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.is(ModItems.PRISTINE_RESONANT_SHARD.get())
                || stack.is(ModItems.BOTTLED_STORM_CHARGE.get())
                || stack.is(ModItems.PHASE_SHARD.get());
    }

    public IItemHandler getItemHandler() {
        return crystalSlot;
    }

    public void bindPilot(Player player) {
        this.boundPlayerUuid = player.getUUID();
        this.boundPlayerName = player.getGameProfile().getName();
        this.statusText = "Pilot bound: " + boundPlayerName;
        setChanged();
        syncClient();
        player.displayClientMessage(Component.literal("Emergency Recall Pod bound to " + boundPlayerName + "."), true);
        if (level instanceof ServerLevel sl) {
            sl.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.55f, 1.35f);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    public boolean insertCrystalFromPlayer(Player player, ItemStack stack) {
        ItemStack rem = crystalSlot.insertItem(0, stack.copyWithCount(1), false);
        if (rem.isEmpty()) {
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            player.displayClientMessage(Component.literal("Recall Pod fueled (" + getCrystalCount() + " crystals)."), true);
            if (level instanceof ServerLevel sl) {
                sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.BLOCKS, 0.65f, 1.4f);
            }
            return true;
        }
        return false;
    }

    public ItemStack drainCrystals() {
        ItemStack st = crystalSlot.getStackInSlot(0).copy();
        crystalSlot.setStackInSlot(0, ItemStack.EMPTY);
        return st;
    }

    private int getCrystalCount() {
        return crystalSlot.getStackInSlot(0).getCount();
    }

    private void triggerRecall(ServerLevel sl) {
        long now = sl.getGameTime();
        ServerPlayer target = (boundPlayerUuid != null)
                ? sl.getServer().getPlayerList().getPlayer(boundPlayerUuid)
                : null;
        boolean consentAllowed = target != null && !hasMutedTransponder(target);
        RecallDecision dec = SupplyAndRecallLogic.evaluateRecall(
                getCrystalCount() > 0,
                boundPlayerUuid != null,
                target != null && target.isAlive(),
                consentAllowed,
                now - lastRecallTick
        );
        statusText = dec.message();
        if (!dec.shouldTeleport() || target == null) {
            return;
        }
        if (dec.consumeCrystal()) {
            crystalSlot.extractItem(0, 1, false);
        }
        lastRecallTick = now;
        target.stopRiding();
        target.clearFire();
        target.fallDistance = 0.0f;
        target.teleportTo(sl, worldPosition.getX() + 0.5, worldPosition.getY() + 1.05, worldPosition.getZ() + 0.5,
                Set.of(), target.getYRot(), target.getXRot());
        target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 1, false, true));
        target.displayClientMessage(Component.literal("EMERGENCY RECALL ENGAGED — Phase-Locked to Containment Pod!"), true);
        sl.playSound(null, worldPosition, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 1.0f, 0.85f);
        sl.sendParticles(ParticleTypes.PORTAL,
                worldPosition.getX() + 0.5, worldPosition.getY() + 1.5, worldPosition.getZ() + 0.5,
                28, 0.4, 0.8, 0.4, 0.15);
        setChanged();
    }

    private static boolean hasMutedTransponder(ServerPlayer sp) {
        boolean foundAny = false;
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            ItemStack st = sp.getInventory().getItem(i);
            if (st.getItem() instanceof BrassTransponderItem) {
                foundAny = true;
                if (!BrassTransponderItem.isMuted(st)) {
                    return false; // At least one unmuted transponder permits recall!
                }
            }
        }
        return foundAny; // Only block if the player explicitly carries a muted transponder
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
        networkKey = ctx.getInput("NetworkKey").asString();
        boolean recallHigh = ctx.getInput("Recall").asBoolean();
        if (!prevRecallHigh && recallHigh && level instanceof ServerLevel sl) {
            triggerRecall(sl);
        }
        prevRecallHigh = recallHigh;

        int crystals = getCrystalCount();
        boolean ready = boundPlayerUuid != null && crystals > 0
                && (level instanceof ServerLevel sl && (sl.getGameTime() - lastRecallTick) >= SupplyAndRecallLogic.RECALL_COOLDOWN_TICKS);

        boolean changed = false;
        changed |= putOut("Ready", WireValue.ofBoolean(ready));
        changed |= putOut("CrystalCount", WireValue.ofNumber(crystals));
        changed |= putOut("BoundPlayer", WireValue.ofString(boundPlayerName));
        changed |= putOut("Status", WireValue.ofString(statusText));
        return changed;
    }

    private boolean putOut(String id, WireValue val) {
        return !Objects.equals(outputs.put(id, val), val);
    }

    @Override public String getInspectTitle(int slot) { return "Emergency Recall Pod"; }
    @Override public String getExtraStatusBadge(int slot) {
        return String.format(Locale.ROOT, "[%s C:%d]", boundPlayerName.isEmpty() ? "UNBOUND" : boundPlayerName, getCrystalCount());
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Emergency Recall Pod").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Pilot: " + (boundPlayerName.isEmpty() ? "Unbound" : boundPlayerName)
                + " · Crystals: " + getCrystalCount()).withStyle(ChatFormatting.AQUA));
        if (!networkKey.isBlank()) {
            tooltip.add(Component.literal("    Network Key: " + networkKey).withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (boundPlayerUuid != null) tag.putUUID("BoundUuid", boundPlayerUuid);
        tag.putString("BoundName", boundPlayerName);
        tag.put("CrystalSlot", crystalSlot.serializeNBT(r));
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        boundPlayerUuid = tag.hasUUID("BoundUuid") ? tag.getUUID("BoundUuid") : null;
        boundPlayerName = tag.getString("BoundName");
        if (tag.contains("CrystalSlot")) crystalSlot.deserializeNBT(r, tag.getCompound("CrystalSlot"));
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putString("BoundName", boundPlayerName);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        boundPlayerName = tag.getString("BoundName");
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

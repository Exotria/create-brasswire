package com.exotria.createbrasswire.content.drone;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.NoseAttachment;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.WhiskerReadings;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Priority 5C {@code Brass Drone Dock} block entity ({@code brass_drone_dock}).
 *
 * <p>Bridges the live {@link ClockworkDroneEntity} chassis bus straight into Brasswire's wire
 * graph ({@code TargetPos}, {@code FacePos}, {@code DisplayText}, {@code Launch}, {@code Recall}
 * -> {@code MyPos}, {@code MyVel}, {@code FrontDist}, {@code LeftDist}, {@code RightDist},
 * {@code UpDist}, {@code ChargeRatio}, {@code Docked}, {@code TouchCmd}), caches the drone's full
 * blueprint (key, nose attachment, display text), and supports 1-click fail-safe Recall or
 * replacement respawn if the drone was lost or destroyed.
 */
public class BrassDroneDockBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.vectorInput("TargetPos"),
            PortSpec.vectorInput("FacePos"),
            PortSpec.stringInput("DisplayText"),
            PortSpec.numberInput("Launch", 0.0),
            PortSpec.numberInput("Recall", 0.0),
            PortSpec.stringInput("DroneKey").asAdvanced(),

            PortSpec.vectorOutput("MyPos"),
            PortSpec.vectorOutput("MyVel"),
            PortSpec.numberOutput("FrontDist"),
            PortSpec.numberOutput("LeftDist"),
            PortSpec.numberOutput("RightDist"),
            PortSpec.numberOutput("UpDist"),
            PortSpec.numberOutput("ChargeRatio"),
            PortSpec.numberOutput("Docked"),
            PortSpec.numberOutput("TouchCmd")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    // Cached drone blueprint (zero-data-loss respawn!)
    private boolean hasBlueprint = false;
    private boolean docked = false;
    private String droneKey = "drone_1";
    private NoseAttachment cachedNose = NoseAttachment.TOUCHSCREEN;
    private String cachedDisplayText = "100% WIRED DRONE";
    private int cachedCharge = ClockworkDroneLogic.MAX_CHARGE;
    private @Nullable UUID activeDroneUuid = null;

    // Wired commands
    private Vec3d targetPos = Vec3d.ZERO;
    private Vec3d facePos = Vec3d.ZERO;
    private String displayText = "";
    private boolean prevLaunchHigh = false;
    private boolean prevRecallHigh = false;

    // Latest telemetry from live drone
    private Vec3d myPos = Vec3d.ZERO;
    private Vec3d myVel = Vec3d.ZERO;
    private WhiskerReadings whiskers = WhiskerReadings.CLEAR;
    private int touchCmd = 0;
    private boolean chunkUnloaded = false;

    public BrassDroneDockBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_DRONE_DOCK.get(), pos, state);
    }

    public void dockFromItem(String key, int charge, @Nullable Player player) {
        this.hasBlueprint = true;
        this.docked = true;
        this.activeDroneUuid = null;
        if (key != null && !key.isBlank()) this.droneKey = key;
        this.cachedCharge = Math.max(0, Math.min(ClockworkDroneLogic.MAX_CHARGE, charge));
        setChanged();
        syncClient();
        if (player != null) {
            player.displayClientMessage(Component.literal("Clockwork Drone [" + droneKey + "] docked & blueprint cached!"), true);
        }
        if (level instanceof ServerLevel sl) {
            sl.playSound(null, worldPosition, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.4f, 1.45f);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    public void acceptReturningDrone(ClockworkDroneEntity drone) {
        this.hasBlueprint = true;
        this.docked = true;
        this.activeDroneUuid = null;
        this.droneKey = drone.getDroneKey();
        this.cachedNose = drone.getNoseAttachment();
        this.cachedDisplayText = drone.getDisplayText();
        this.cachedCharge = drone.getCharge();
        setChanged();
        syncClient();
        if (level instanceof ServerLevel sl) {
            sl.playSound(null, worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.65f, 1.35f);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    public void handlePlayerClick(Player player) {
        if (!(level instanceof ServerLevel sl)) return;
        if (!hasBlueprint) {
            player.displayClientMessage(Component.literal("Brass Drone Dock empty — right-click with a Clockwork Drone to bind!"), true);
            return;
        }
        if (docked) {
            launchDrone(sl);
            player.displayClientMessage(Component.literal("Launched Clockwork Drone [" + droneKey + "]!"), true);
        } else {
            recallOrRespawnDrone(sl, player);
        }
    }

    /**
     * Launches the cached drone above the dock (idempotent if already airborne).
     */
    public ClockworkDroneEntity launchDrone(ServerLevel sl) {
        if (!hasBlueprint) return null;
        ClockworkDroneEntity live = findLiveDrone(sl);
        if (live != null) {
            docked = false;
            return live;
        }
        String text = !displayText.isBlank() ? displayText : cachedDisplayText;
        ClockworkDroneEntity spawned = ClockworkDroneEntity.spawnFromDock(
                sl, worldPosition, droneKey, cachedNose, text, cachedCharge);
        activeDroneUuid = spawned.getUUID();
        docked = false;
        setChanged();
        syncClient();
        sl.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.6f, 1.4f);
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        return spawned;
    }

    /**
     * Recalls the live drone home—or if it was destroyed/lost, immediately re-stamps a fresh
     * replacement chassis with the exact cached circuit, nose attachment, and screen text in 1 click!
     */
    public void recallOrRespawnDrone(ServerLevel sl, @Nullable Player player) {
        if (!hasBlueprint) return;
        ClockworkDroneEntity live = findLiveDrone(sl);
        if (live != null) {
            live.commandRecallHome();
            if (player != null) {
                player.displayClientMessage(Component.literal("Recalling Clockwork Drone [" + droneKey + "] to Dock..."), true);
            }
            sl.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.6f, 1.5f);
        } else {
            // Lost/destroyed -> 1-click fail-safe replacement back onto the dock!
            activeDroneUuid = null;
            docked = true;
            cachedCharge = ClockworkDroneLogic.MAX_CHARGE;
            setChanged();
            syncClient();
            if (player != null) {
                player.displayClientMessage(Component.literal("Fail-Safe Respawn: Clockwork Drone [" + droneKey + "] restored to Dock!"), true);
            }
            sl.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.55f, 1.4f);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    /**
     * Convenience helper for `/brasswire showcase` to pre-seed a bragging Tour Guide Drone on this dock.
     */
    public void seedShowcaseTourDrone(ServerLevel sl, String key, String marqueeText) {
        this.hasBlueprint = true;
        this.docked = false;
        this.droneKey = key;
        this.cachedNose = NoseAttachment.TOUCHSCREEN;
        this.cachedDisplayText = marqueeText;
        this.displayText = marqueeText;
        this.cachedCharge = ClockworkDroneLogic.MAX_CHARGE;
        launchDrone(sl);
    }

    private @Nullable ClockworkDroneEntity findLiveDrone(ServerLevel sl) {
        if (activeDroneUuid == null) return null;
        Entity e = sl.getEntity(activeDroneUuid);
        return (e instanceof ClockworkDroneEntity drone && drone.isAlive()) ? drone : null;
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !hasBlueprint) {
            return; // 0 idle tick cost when dock is empty!
        }
        long now = sl.getGameTime();
        if ((now + worldPosition.hashCode()) % 5L != 0L) {
            return; // 4 Hz
        }

        if (docked) {
            if (cachedCharge < ClockworkDroneLogic.MAX_CHARGE) {
                cachedCharge = ClockworkDroneLogic.stepDockRecharge(cachedCharge);
                myPos = new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5);
                myVel = Vec3d.ZERO;
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return;
        }

        ClockworkDroneEntity drone = findLiveDrone(sl);
        if (drone == null) {
            return;
        }

        Vec3d effectiveTarget = targetPos.equals(Vec3d.ZERO)
                ? new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 2.4, worldPosition.getZ() + 0.5)
                : targetPos;
        drone.applyFlightCommand(effectiveTarget, facePos, displayText, now);

        myPos = new Vec3d(drone.getX(), drone.getY(), drone.getZ());
        myVel = new Vec3d(drone.getDeltaMovement().x, drone.getDeltaMovement().y, drone.getDeltaMovement().z);
        whiskers = drone.getLastWhiskers();
        cachedCharge = drone.getCharge();
        touchCmd = drone.getTouchState().id();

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
        facePos = ctx.getInput("FacePos").asVector();
        String txt = ctx.getInput("DisplayText").asString();
        if (!txt.isBlank()) {
            displayText = txt;
            cachedDisplayText = txt;
        }
        String keyIn = ctx.getInput("DroneKey").asString();
        if (!keyIn.isBlank()) {
            droneKey = keyIn.trim();
        }
        boolean launchHigh = ctx.getInput("Launch").asBoolean();
        boolean recallHigh = ctx.getInput("Recall").asBoolean();
        if (!prevLaunchHigh && launchHigh && level instanceof ServerLevel sl) {
            launchDrone(sl);
        }
        if (!prevRecallHigh && recallHigh && level instanceof ServerLevel sl) {
            recallOrRespawnDrone(sl, null);
        }
        prevLaunchHigh = launchHigh;
        prevRecallHigh = recallHigh;

        boolean changed = false;
        changed |= putOut("MyPos", WireValue.ofVector(myPos));
        changed |= putOut("MyVel", WireValue.ofVector(myVel));
        changed |= putOut("FrontDist", WireValue.ofNumber(whiskers.front()));
        changed |= putOut("LeftDist", WireValue.ofNumber(whiskers.left()));
        changed |= putOut("RightDist", WireValue.ofNumber(whiskers.right()));
        changed |= putOut("UpDist", WireValue.ofNumber(whiskers.up()));
        changed |= putOut("ChargeRatio", WireValue.ofNumber((double) cachedCharge / ClockworkDroneLogic.MAX_CHARGE));
        changed |= putOut("Docked", WireValue.ofBoolean(docked));
        changed |= putOut("TouchCmd", WireValue.ofNumber(touchCmd));
        return changed;
    }

    private boolean putOut(String id, WireValue val) {
        return !Objects.equals(outputs.put(id, val), val);
    }

    @Override public String getInspectTitle(int slot) { return "Brass Drone Dock [" + droneKey + "]"; }
    @Override public String getExtraStatusBadge(int slot) {
        return String.format(Locale.ROOT, "[%s %.0f%%]",
                !hasBlueprint ? "EMPTY" : (docked ? "DOCKED" : "AIRBORNE"),
                100.0 * cachedCharge / ClockworkDroneLogic.MAX_CHARGE);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Brass Drone Dock [" + droneKey + "]").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    State: " + (!hasBlueprint ? "Empty" : (docked ? "Docked & Charging" : "Airborne"))
                        + " · Charge: " + (int) Math.round(100.0 * cachedCharge / ClockworkDroneLogic.MAX_CHARGE) + "%")
                .withStyle(ChatFormatting.AQUA));
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putBoolean("HasBP", hasBlueprint);
        tag.putBoolean("Docked", docked);
        tag.putString("DroneKey", droneKey);
        tag.putInt("Nose", cachedNose.id());
        tag.putString("DispText", cachedDisplayText);
        tag.putInt("Charge", cachedCharge);
        if (activeDroneUuid != null) tag.putUUID("ActiveUuid", activeDroneUuid);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        hasBlueprint = tag.getBoolean("HasBP");
        docked = tag.getBoolean("Docked");
        if (tag.contains("DroneKey")) droneKey = tag.getString("DroneKey");
        cachedNose = NoseAttachment.fromId(tag.getInt("Nose"));
        cachedDisplayText = tag.getString("DispText");
        cachedCharge = tag.contains("Charge") ? tag.getInt("Charge") : ClockworkDroneLogic.MAX_CHARGE;
        activeDroneUuid = tag.hasUUID("ActiveUuid") ? tag.getUUID("ActiveUuid") : null;
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("HasBP", hasBlueprint);
        tag.putBoolean("Docked", docked);
        tag.putString("DroneKey", droneKey);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        hasBlueprint = tag.getBoolean("HasBP");
        docked = tag.getBoolean("Docked");
        if (tag.contains("DroneKey")) droneKey = tag.getString("DroneKey");
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

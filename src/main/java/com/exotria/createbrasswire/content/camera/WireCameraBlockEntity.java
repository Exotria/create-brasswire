package com.exotria.createbrasswire.content.camera;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.camera.WireCameraLogic;
import com.exotria.createbrasswire.core.camera.WireCameraLogic.CameraPose;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.PeriscopeStatePayload;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Priority 5A {@code Wired Camera & Periscope} block entity ({@code wire_camera}).
 *
 * <p>Computes server-authoritative camera pose with optional {@code [Adv]} {@code DollyOffset}
 * (clamped to server config {@code maxCameraTetherRadius} AND solid-block raycast LOS-clamped
 * to prevent X-ray abuse) and {@code [Adv]} {@code LookAtPos} cutscene tracking. Zero tick work
 * when nobody is actively viewing the Periscope Viewport.
 */
public class WireCameraBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final Map<UUID, WireCameraBlockEntity> ACTIVE_VIEWERS = new ConcurrentHashMap<>();

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Active", 1.0),
            PortSpec.numberInput("Yaw", 0.0),
            PortSpec.numberInput("Pitch", 0.0),
            PortSpec.numberInput("Zoom", 1.0),
            PortSpec.numberInput("Roll", 0.0).asAdvanced(),
            PortSpec.vectorInput("DollyOffset").asAdvanced(),
            PortSpec.vectorInput("LookAtPos").asAdvanced(),
            PortSpec.stringInput("Label").asAdvanced(),

            PortSpec.output("CameraRef", PortType.TARGET),
            PortSpec.vectorOutput("CamPos"),
            PortSpec.vectorOutput("ViewDir"),
            PortSpec.numberOutput("Viewers"),
            PortSpec.numberOutput("LosClamped").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final Set<UUID> viewerIds = ConcurrentHashMap.newKeySet();

    private boolean active = true;
    private double yawOffset = 0.0;
    private double pitchOffset = 0.0;
    private double rollDeg = 0.0;
    private double zoom = 1.0;
    private Vec3d dollyOffset = Vec3d.ZERO;
    private boolean hasLookAt = false;
    private Vec3d lookAtPos = Vec3d.ZERO;
    private String label = "PERISCOPE";

    private CameraPose lastPose = new CameraPose(Vec3d.ZERO, 0, 0, 0, 1.0, true, false);
    private boolean chunkUnloaded = false;

    public WireCameraBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_CAMERA.get(), pos, state);
    }

    public static void detachViewerEverywhere(UUID playerId) {
        if (playerId == null) return;
        WireCameraBlockEntity prev = ACTIVE_VIEWERS.remove(playerId);
        if (prev != null) {
            prev.viewerIds.remove(playerId);
            if (prev.level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(prev.nodeAddr());
            }
        }
    }

    public void attachViewer(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (!active) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.camera_offline"), true);
            return;
        }
        detachViewerEverywhere(player.getUUID());
        viewerIds.add(player.getUUID());
        ACTIVE_VIEWERS.put(player.getUUID(), this);
        CameraPose pose = computePose(sl);
        lastPose = pose;
        sendPoseToViewer(player, pose);
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
    }

    private void detachAllViewers(ServerLevel sl) {
        for (UUID id : viewerIds) {
            ACTIVE_VIEWERS.remove(id, this);
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(id);
            if (sp != null) {
                PacketDistributor.sendToPlayer(sp, new PeriscopeStatePayload(false, "", 0, 0, 0, 0, 0, 0, 1.0f, false));
            }
        }
        viewerIds.clear();
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || viewerIds.isEmpty()) {
            return;
        }
        CameraPose pose = computePose(sl);
        lastPose = pose;

        double maxRange = BrasswireConfig.SERVER.maxPeriscopeViewRange.get();
        double maxRangeSq = maxRange * maxRange;
        Vec3 camOrigin = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));

        boolean removedAny = false;
        Iterator<UUID> it = viewerIds.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(id);
            if (sp == null || sp.serverLevel() != sl || !active || sp.position().distanceToSqr(camOrigin) > maxRangeSq) {
                it.remove();
                ACTIVE_VIEWERS.remove(id, this);
                removedAny = true;
                if (sp != null) {
                    PacketDistributor.sendToPlayer(sp, new PeriscopeStatePayload(false, "", 0, 0, 0, 0, 0, 0, 1.0f, false));
                }
            } else {
                sendPoseToViewer(sp, pose);
            }
        }
        if (removedAny) {
            outputs.put("Viewers", WireValue.ofNumber(viewerIds.size()));
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
    }

    private void sendPoseToViewer(ServerPlayer sp, CameraPose pose) {
        PacketDistributor.sendToPlayer(sp, new PeriscopeStatePayload(
                pose.active(),
                label,
                pose.pos().x(),
                pose.pos().y(),
                pose.pos().z(),
                (float) pose.yawDeg(),
                (float) pose.pitchDeg(),
                (float) pose.rollDeg(),
                (float) pose.zoom(),
                pose.dollyClamped()
        ));
    }

    private CameraPose computePose(ServerLevel sl) {
        Direction facing = getBlockState().hasProperty(WireCameraBlock.FACING)
                ? getBlockState().getValue(WireCameraBlock.FACING)
                : Direction.NORTH;
        Vec3 baseVec = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition)
                .add(facing.getStepX() * 0.55, facing.getStepY() * 0.55, facing.getStepZ() * 0.55));
        Vec3d origin = new Vec3d(baseVec.x, baseVec.y, baseVec.z);

        double maxTether = BrasswireConfig.SERVER.maxCameraTetherRadius.get();
        Vec3d clampedOffset = WireCameraLogic.clampDollyOffset(dollyOffset, maxTether);
        Vec3d desired = new Vec3d(
                origin.x() + clampedOffset.x(),
                origin.y() + clampedOffset.y(),
                origin.z() + clampedOffset.z()
        );

        boolean losClamped = false;
        Vec3d finalPos = desired;
        double offsetLenSq = clampedOffset.x() * clampedOffset.x()
                + clampedOffset.y() * clampedOffset.y()
                + clampedOffset.z() * clampedOffset.z();
        if (offsetLenSq > 1e-4) {
            BlockHitResult hit = sl.clip(new ClipContext(
                    new Vec3(origin.x(), origin.y(), origin.z()),
                    new Vec3(desired.x(), desired.y(), desired.z()),
                    ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty()
            ));
            if (hit.getType() == HitResult.Type.BLOCK) {
                Vec3 hp = hit.getLocation();
                finalPos = WireCameraLogic.applyLosBackoff(origin, new Vec3d(hp.x, hp.y, hp.z));
                losClamped = true;
            }
        }

        double baseYaw = switch (facing) {
            case SOUTH -> 0.0;
            case WEST -> 90.0;
            case NORTH -> 180.0;
            case EAST -> -90.0;
            default -> 0.0;
        };
        double basePitch = switch (facing) {
            case UP -> -90.0;
            case DOWN -> 90.0;
            default -> 0.0;
        };

        return WireCameraLogic.resolvePose(
                finalPos, baseYaw, basePitch,
                yawOffset, pitchOffset, rollDeg, zoom,
                active, losClamped, hasLookAt, lookAtPos
        );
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
                detachAllViewers(sl);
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
                detachAllViewers(sl);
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
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        boolean nextActive = ctx.getInput("Active").asBoolean();
        yawOffset = ctx.getInput("Yaw").asNumber();
        pitchOffset = ctx.getInput("Pitch").asNumber();
        zoom = WireCameraLogic.clampZoom(ctx.getInput("Zoom").asNumber());
        rollDeg = WireCameraLogic.clampRoll(ctx.getInput("Roll").asNumber());
        dollyOffset = ctx.getInput("DollyOffset").asVector();
        hasLookAt = inputConnections.containsKey("LookAtPos") || constantOverrides.containsKey("LookAtPos");
        lookAtPos = hasLookAt ? ctx.getInput("LookAtPos").asVector() : Vec3d.ZERO;
        String rawLbl = ctx.getInput("Label").asString().trim();
        label = rawLbl.isEmpty() ? "PERISCOPE" : rawLbl.substring(0, Math.min(rawLbl.length(), 32));

        if (nextActive != active) {
            active = nextActive;
            if (!active) {
                detachAllViewers(sl);
            }
            BlockState st = getBlockState();
            if (st.hasProperty(WireCameraBlock.ACTIVE) && st.getValue(WireCameraBlock.ACTIVE) != active) {
                sl.setBlock(worldPosition, st.setValue(WireCameraBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
            }
            syncClient();
        }

        CameraPose pose = computePose(sl);
        lastPose = pose;
        String dim = sl.dimension().location().toString();

        boolean changed = false;
        changed |= putOut("CameraRef", WireValue.ofTarget(TargetRef.ofBlock(PosUtil.toGrid(worldPosition), dim, label)));
        changed |= putOut("CamPos", WireValue.ofVector(pose.pos()));
        changed |= putOut("ViewDir", WireValue.ofVector(pose.viewDirection()));
        changed |= putOut("Viewers", WireValue.ofNumber(viewerIds.size()));
        changed |= putOut("LosClamped", WireValue.ofBoolean(pose.dollyClamped()));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Wired Camera [" + label + "]"; }
    @Override public String getExtraStatusBadge(int slot) {
        return active ? String.format(Locale.ROOT, "[%.1fx V=%d]", zoom, viewerIds.size()) : "[OFFLINE]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Wired Camera & Periscope").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Feed: " + label + String.format(Locale.ROOT, " · Zoom: %.1fx", zoom))
                .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.RED));
        tooltip.add(Component.literal("    Right-click to view Periscope Viewport")
                .withStyle(ChatFormatting.GRAY));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putString("CamLabel", label);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("CamLabel")) label = tag.getString("CamLabel");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putString("CamLabel", label);
        tag.putBoolean("Active", active);
        tag.putDouble("Zoom", zoom);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        if (tag.contains("CamLabel")) label = tag.getString("CamLabel");
        active = tag.getBoolean("Active");
        zoom = WireCameraLogic.clampZoom(tag.getDouble("Zoom"));
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

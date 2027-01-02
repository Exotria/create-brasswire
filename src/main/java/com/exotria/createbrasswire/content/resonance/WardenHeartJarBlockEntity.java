package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic.EntityMotionSample;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic.RadarSummary;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Priority 5B compact {@code 1×1 Warden Heart Jar} block entity ({@code warden_heart_jar}).
 *
 * <p>Polls moving living entities through solid walls at {@code 4 Hz} to output seismic
 * {@code VibrationLevel (0..1)}, {@code NearestPos (Vec3)} (feeds directly into Holo-Table pins),
 * {@code EntityCount}, and an accelerating {@code HeartbeatPulse}, plus an overdriven Bio-Acoustic
 * {@code SonicPulse} trigger (60-tick cooldown).
 */
public class WardenHeartJarBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Radius", WardenContainmentLogic.DEFAULT_RADAR_RADIUS).asAdvanced(),
            PortSpec.numberInput("SonicPulse", 0.0).asAdvanced(),

            PortSpec.numberOutput("VibrationLevel"),
            PortSpec.vectorOutput("NearestPos"),
            PortSpec.numberOutput("NearestDist"),
            PortSpec.numberOutput("EntityCount"),
            PortSpec.numberOutput("HeartbeatPulse"),
            PortSpec.numberOutput("SonicReady").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private double radarRadius = WardenContainmentLogic.DEFAULT_RADAR_RADIUS;
    private RadarSummary lastRadar = RadarSummary.QUIET;
    private boolean heartbeatHigh = false;
    private boolean prevSonicHigh = false;
    private long lastSonicTick = -100L;
    private boolean chunkUnloaded = false;

    public WardenHeartJarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WARDEN_HEART_JAR.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        long now = sl.getGameTime();
        if ((now + worldPosition.hashCode()) % 5L != 0L) {
            return;
        }
        Vec3 center = Vec3.atCenterOf(worldPosition);
        AABB box = new AABB(worldPosition).inflate(radarRadius);
        List<LivingEntity> entities = sl.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);

        List<EntityMotionSample> samples = new ArrayList<>(entities.size());
        for (LivingEntity e : entities) {
            double speed = e.isShiftKeyDown() ? 0.0 : e.getDeltaMovement().length();
            double dist = e.position().distanceTo(center);
            samples.add(new EntityMotionSample(new Vec3d(e.getX(), e.getY(), e.getZ()), speed, dist));
        }

        RadarSummary next = WardenContainmentLogic.summarizeSeismicMotion(samples, radarRadius);
        boolean nextBeat = (now % next.heartbeatPeriodTicks()) < 5L;

        boolean changed = Math.abs(next.vibrationLevel() - lastRadar.vibrationLevel()) > 0.02
                || next.movingCount() != lastRadar.movingCount()
                || nextBeat != heartbeatHigh;
        lastRadar = next;

        if (nextBeat != heartbeatHigh) {
            heartbeatHigh = nextBeat;
            BlockState st = getBlockState();
            if (st.hasProperty(WardenHeartJarBlock.PULSING)) {
                sl.setBlock(worldPosition, st.setValue(WardenHeartJarBlock.PULSING, heartbeatHigh), Block.UPDATE_CLIENTS);
            }
        }
        if (changed) {
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    private void fireSonicPulse(ServerLevel sl) {
        long now = sl.getGameTime();
        if ((now - lastSonicTick) < WardenContainmentLogic.SONIC_PULSE_COOLDOWN_TICKS) {
            return;
        }
        lastSonicTick = now;
        Vec3 center = Vec3.atCenterOf(worldPosition);
        sl.playSound(null, worldPosition, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 0.85f, 1.15f);
        sl.sendParticles(ParticleTypes.SONIC_BOOM, center.x, center.y + 0.6, center.z, 1, 0, 0, 0, 0);
        AABB pushBox = new AABB(worldPosition).inflate(8.0);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, pushBox, LivingEntity::isAlive)) {
            Vec3 away = e.position().subtract(center);
            double len = Math.max(0.5, away.length());
            e.push((away.x / len) * 0.9, 0.35, (away.z / len) * 0.9);
            e.hurtMarked = true;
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
        radarRadius = WardenContainmentLogic.clampRadarRadius(ctx.getInput("Radius").asNumber());
        boolean sonicHigh = ctx.getInput("SonicPulse").asBoolean();
        if (!prevSonicHigh && sonicHigh && level instanceof ServerLevel sl) {
            fireSonicPulse(sl);
        }
        prevSonicHigh = sonicHigh;

        boolean sonicReady = level instanceof ServerLevel sl
                && (sl.getGameTime() - lastSonicTick) >= WardenContainmentLogic.SONIC_PULSE_COOLDOWN_TICKS;

        boolean changed = false;
        changed |= putOut("VibrationLevel", WireValue.ofNumber(lastRadar.vibrationLevel()));
        changed |= putOut("NearestPos", WireValue.ofVector(lastRadar.nearestPos()));
        changed |= putOut("NearestDist", WireValue.ofNumber(lastRadar.nearestDistance()));
        changed |= putOut("EntityCount", WireValue.ofNumber(lastRadar.movingCount()));
        changed |= putOut("HeartbeatPulse", WireValue.ofBoolean(heartbeatHigh));
        changed |= putOut("SonicReady", WireValue.ofBoolean(sonicReady));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Warden Heart Jar"; }
    @Override public String getExtraStatusBadge(int slot) {
        return String.format(Locale.ROOT, "[VIB %.0f%% E=%d]", lastRadar.vibrationLevel() * 100.0, lastRadar.movingCount());
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    1×1 Warden Heart Jar").withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Seismic Vibration: %.0f%% · Moving Entities: %d",
                        lastRadar.vibrationLevel() * 100.0, lastRadar.movingCount()))
                .withStyle(lastRadar.movingCount() > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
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

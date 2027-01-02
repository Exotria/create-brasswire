package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.EchoStabilizeStep;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.HarmonicEchoSample;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.LeviathanStage;
import com.exotria.createbrasswire.core.resonance.PhaseAndLeviathanLogic.LeviathanStep;
import com.exotria.createbrasswire.core.value.LogBuffer;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Priority 5B {@code Harmonic Phase Stabilizer} block entity ({@code phase_stabilizer}).
 *
 * <p>Zero idle tick cost when {@code Enable = 0}. When enabled (and
 * {@code resonance.enableResonanceExpansion} is true), tracks nearby out-of-phase Harmonic Echoes
 * (materializing {@code Phase Shards} &amp; {@code Harmonic Filaments} when matched by a
 * {@code WireSpeaker}) and drives the repeatable 3-phase {@code Harmonic Leviathan} puzzle to
 * crystallize a {@code Phase Core}.
 */
public class PhaseStabilizerBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Enable", 0.0),
            PortSpec.numberInput("CarrierLock", 0.0),
            PortSpec.numberInput("PinnedNodes", 0.0),
            PortSpec.numberInput("SonicCollapse", 0.0),

            PortSpec.numberOutput("EchoFreq"),
            PortSpec.vectorOutput("EchoPos"),
            PortSpec.numberOutput("EchoProgress"),
            PortSpec.numberOutput("StaticSpike"),
            PortSpec.numberOutput("LeviathanStage"),
            PortSpec.numberOutput("Alignment"),
            PortSpec.stringOutput("Status"),
            PortSpec.vectorOutput("Node1Pos").asAdvanced(),
            PortSpec.vectorOutput("Node2Pos").asAdvanced(),
            PortSpec.vectorOutput("Node3Pos").asAdvanced(),
            PortSpec.logBufferOutput("TransitLog").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private boolean enabled = false;
    private boolean carrierLock = false;
    private int pinnedNodes = 0;
    private boolean sonicCollapse = false;

    private HarmonicEchoSample currentEcho = new HarmonicEchoSample(0L, Vec3d.ZERO, 30_000.0, 0.0, 1);
    private double echoProgress = 0.0;
    private long lastEchoHarvestTick = -200L;

    private LeviathanStage leviathanStage = LeviathanStage.DORMANT;
    private double leviathanProgress = 0.0;
    private List<Vec3d> leviathanNodes = List.of(Vec3d.ZERO, Vec3d.ZERO, Vec3d.ZERO);
    private String statusText = "Standby (Enable=1 to scan Harmonic Echoes & Leviathan transits).";
    private LogBuffer transitLog = LogBuffer.EMPTY;
    private boolean chunkUnloaded = false;

    public PhaseStabilizerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PHASE_STABILIZER.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !enabled) {
            return; // 0 idle tick cost when disabled!
        }
        if (!BrasswireConfig.SERVER.enableResonanceExpansion.get()) {
            statusText = "Resonance expansion disabled in server config.";
            return;
        }
        long now = sl.getGameTime();
        if ((now + worldPosition.hashCode()) % 5L != 0L) {
            return; // 4 Hz
        }

        Vec3d origin = new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        currentEcho = PhaseAndLeviathanLogic.sampleNearbyEcho(sl.getSeed(), origin, now);

        // 1) Harmonic Echo acoustic stabilization via WireSpeaker
        String dim = sl.dimension().location().toString();
        double netAmp = AcousticFieldRegistry.computeNetAmplitudeAt(dim, origin, currentEcho.frequencyHz());
        EchoStabilizeStep echoStep = PhaseAndLeviathanLogic.stepEchoStabilization(netAmp, echoProgress, 0.25);
        echoProgress = echoStep.nextProgress();
        if (echoStep.stabilizedNow() && (now - lastEchoHarvestTick) >= 80L) {
            lastEchoHarvestTick = now;
            echoProgress = 0.0;
            Containers.dropItemStack(sl, origin.x(), origin.y() + 1.0, origin.z(),
                    new ItemStack(ModItems.PHASE_SHARD.get(), 2));
            Containers.dropItemStack(sl, origin.x(), origin.y() + 1.0, origin.z(),
                    new ItemStack(ModItems.HARMONIC_FILAMENT.get(), 1));
            sl.playSound(null, worldPosition, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.9f, 1.35f);
            sl.sendParticles(ParticleTypes.END_ROD, origin.x(), origin.y() + 1.2, origin.z(),
                    16, 0.4, 0.4, 0.4, 0.05);
            transitLog = transitLog.append(now, 1,
                    String.format(Locale.ROOT, "Echo stabilized @ %.0fHz -> Phase Shards & Filament", currentEcho.frequencyHz()));
        }

        // 2) Harmonic Leviathan 3-phase pausable engineering puzzle
        LeviathanStage prevStage = leviathanStage;
        LeviathanStep lev = PhaseAndLeviathanLogic.stepLeviathan(
                leviathanStage, leviathanProgress, carrierLock, pinnedNodes, sonicCollapse, origin, now, 0.25);
        leviathanStage = lev.nextStage();
        leviathanProgress = lev.nextProgress();
        leviathanNodes = lev.nodePositions();
        statusText = lev.statusText();

        if (leviathanStage != prevStage) {
            transitLog = transitLog.append(now, 2, "Leviathan -> " + leviathanStage.label());
            sl.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8f, 1.2f);
            setChanged();
        }
        if (lev.collapsedNow()) {
            Containers.dropItemStack(sl, origin.x(), origin.y() + 1.2, origin.z(),
                    new ItemStack(ModItems.PHASE_CORE.get(), 1));
            sl.playSound(null, worldPosition, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.7f, 1.4f);
            sl.sendParticles(ParticleTypes.SONIC_BOOM, origin.x(), origin.y() + 1.5, origin.z(),
                    2, 0.3, 0.3, 0.3, 0.0);
            transitLog = transitLog.append(now, 3, "HARMONIC COLLAPSE: Phase Core crystallized!");
            setChanged();
        }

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
        boolean nextEnabled = ctx.getInput("Enable").asBoolean();
        if (!nextEnabled && enabled && leviathanStage == LeviathanStage.CRYSTALLIZED) {
            // Reset cleanly for next repeatable Leviathan transit
            leviathanStage = LeviathanStage.DORMANT;
            leviathanProgress = 0.0;
        }
        if (nextEnabled != enabled && level instanceof ServerLevel sl) {
            BlockState st = getBlockState();
            if (st.hasProperty(PhaseStabilizerBlock.ACTIVE)) {
                sl.setBlock(worldPosition, st.setValue(PhaseStabilizerBlock.ACTIVE, nextEnabled), Block.UPDATE_CLIENTS);
            }
        }
        enabled = nextEnabled;
        carrierLock = ctx.getInput("CarrierLock").asBoolean();
        pinnedNodes = (int) Math.floor(Math.max(0.0, ctx.getInput("PinnedNodes").asNumber()));
        sonicCollapse = ctx.getInput("SonicCollapse").asBoolean();

        Vec3d n1 = leviathanNodes.size() > 0 ? leviathanNodes.get(0) : Vec3d.ZERO;
        Vec3d n2 = leviathanNodes.size() > 1 ? leviathanNodes.get(1) : Vec3d.ZERO;
        Vec3d n3 = leviathanNodes.size() > 2 ? leviathanNodes.get(2) : Vec3d.ZERO;

        boolean changed = false;
        changed |= putOut("EchoFreq", WireValue.ofNumber(enabled ? currentEcho.frequencyHz() : 0.0));
        changed |= putOut("EchoPos", WireValue.ofVector(enabled ? currentEcho.position() : Vec3d.ZERO));
        changed |= putOut("EchoProgress", WireValue.ofNumber(echoProgress));
        changed |= putOut("StaticSpike", WireValue.ofNumber(enabled ? currentEcho.staticSpike() : 0.0));
        changed |= putOut("LeviathanStage", WireValue.ofNumber(leviathanStage.id()));
        changed |= putOut("Alignment", WireValue.ofNumber(leviathanProgress));
        changed |= putOut("Status", WireValue.ofString(statusText));
        changed |= putOut("Node1Pos", WireValue.ofVector(n1));
        changed |= putOut("Node2Pos", WireValue.ofVector(n2));
        changed |= putOut("Node3Pos", WireValue.ofVector(n3));
        changed |= putOut("TransitLog", WireValue.ofLogBuffer(transitLog));
        return changed;
    }

    private boolean putOut(String id, WireValue val) {
        return !Objects.equals(outputs.put(id, val), val);
    }

    @Override public String getInspectTitle(int slot) { return "Harmonic Phase Stabilizer"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        return String.format(Locale.ROOT, "[%s %.0f%%]",
                enabled ? leviathanStage.name() : "IDLE", leviathanProgress * 100.0);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Harmonic Phase Stabilizer").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    " + statusText).withStyle(ChatFormatting.AQUA));
        if (enabled) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Echo Frequency: %.0f Hz · Materialize: %.0f%%",
                            currentEcho.frequencyHz(), echoProgress * 100.0))
                    .withStyle(ChatFormatting.YELLOW));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putInt("Schema", 1);
        tag.putInt("LevStage", leviathanStage.id());
        tag.putDouble("LevProg", leviathanProgress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        leviathanStage = LeviathanStage.fromId(tag.getInt("LevStage"));
        leviathanProgress = tag.getDouble("LevProg");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("LevStage", leviathanStage.id());
        tag.putDouble("LevProg", leviathanProgress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        leviathanStage = LeviathanStage.fromId(tag.getInt("LevStage"));
        leviathanProgress = tag.getDouble("LevProg");
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

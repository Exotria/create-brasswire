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
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.LatentVein;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.exotria.createbrasswire.world.ResonanceSavedData;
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

/**
 * Event-driven Priority 5B {@code Brass Seismic Thumper} block entity ({@code 0} idle TPS).
 *
 * <p>On rising edge of {@code Pulse} (or manual right-click, 40-tick cooldown), scans the
 * deterministic 3D Resonance Cell Grid for the nearest non-depleted Latent Resonant Vein and
 * measures subsurface cave void ratio. When an active {@code WireSpeaker} sustains the matching
 * {@code VeinFreqHz} nearby, pulsing crystallizes Raw Resonant Ore and permanently logs the cell
 * ID as depleted in {@link ResonanceSavedData}.
 */
public class SeismicThumperBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final long COOLDOWN_TICKS = 40L;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Pulse", 0.0),
            PortSpec.numberInput("ScanRadius", 32.0).asAdvanced(),

            PortSpec.numberOutput("VeinDetected"),
            PortSpec.vectorOutput("VeinPos"),
            PortSpec.numberOutput("VeinFreqHz"),
            PortSpec.numberOutput("CaveVoidRatio"),
            PortSpec.numberOutput("Crystallized")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private boolean prevPulseHigh = false;
    private long lastThumpTick = -100L;
    private boolean veinDetected = false;
    private Vec3d veinPos = Vec3d.ZERO;
    private double veinFreqHz = 0.0;
    private double caveVoidRatio = 0.0;
    private boolean crystallizedLastPulse = false;
    private boolean chunkUnloaded = false;

    public SeismicThumperBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SEISMIC_THUMPER.get(), pos, state);
    }

    public void triggerManualThump(@Nullable Player player) {
        if (!(level instanceof ServerLevel sl)) return;
        int radius = BrasswireConfig.SERVER.seismicThumperRadius.get();
        performThump(sl, radius, player);
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
    }

    private void performThump(ServerLevel sl, int scanRadius, @Nullable Player feedbackPlayer) {
        long now = sl.getGameTime();
        if ((now - lastThumpTick) < COOLDOWN_TICKS) {
            return;
        }
        lastThumpTick = now;
        crystallizedLastPulse = false;

        sl.playSound(null, worldPosition, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.7f, 0.55f);
        sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                worldPosition.getX() + 0.5, worldPosition.getY() + 0.15, worldPosition.getZ() + 0.5,
                8, 0.4, 0.05, 0.4, 0.02);

        // Quick low-cost subsurface cave void sampling (only in already-loaded chunks below thumper)
        int airSamples = 0;
        int totalSamples = 0;
        for (int dy = -4; dy >= -28; dy -= 4) {
            for (int dx = -8; dx <= 8; dx += 8) {
                for (int dz = -8; dz <= 8; dz += 8) {
                    BlockPos p = worldPosition.offset(dx, dy, dz);
                    if (p.getY() < sl.getMinBuildHeight() || !sl.isLoaded(p)) continue;
                    totalSamples++;
                    if (sl.getBlockState(p).isAir()) {
                        airSamples++;
                    }
                }
            }
        }
        caveVoidRatio = totalSamples > 0 ? (double) airSamples / totalSamples : 0.0;

        if (!BrasswireConfig.SERVER.enableResonanceExpansion.get()) {
            veinDetected = false;
            veinPos = Vec3d.ZERO;
            veinFreqHz = 0.0;
            updateBlockState(sl);
            return;
        }

        int cappedRadius = Math.max(8, Math.min(BrasswireConfig.SERVER.seismicThumperRadius.get(), scanRadius));
        ResonanceSavedData saved = ResonanceSavedData.get(sl);
        Vec3d origin = new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        LatentVein vein = ResonanceRadarLogic.findNearestVein(sl.getSeed(), origin, cappedRadius, saved::isVeinDepleted);

        if (vein == null) {
            veinDetected = false;
            veinPos = Vec3d.ZERO;
            veinFreqHz = 0.0;
            if (feedbackPlayer != null) {
                feedbackPlayer.displayClientMessage(Component.translatable("message.create_brasswire.thumper_no_vein"), true);
            }
        } else {
            veinDetected = true;
            veinPos = vein.worldPos();
            veinFreqHz = vein.resonanceFreqHz();

            // Check if a nearby WireSpeaker is sustaining the exact resonant frequency!
            String dim = sl.dimension().location().toString();
            double netAmp = AcousticFieldRegistry.computeNetAmplitudeAt(dim, origin, veinFreqHz);
            if (netAmp >= 0.45) {
                saved.markVeinDepleted(vein.cellId());
                crystallizedLastPulse = true;
                veinDetected = false;
                int count = 2 + sl.random.nextInt(3);
                Containers.dropItemStack(sl,
                        worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5,
                        new ItemStack(ModItems.RAW_RESONANT_ORE.get(), count));
                sl.playSound(null, worldPosition, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.9f, 1.25f);
                sl.sendParticles(ParticleTypes.END_ROD,
                        worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5,
                        18, 0.35, 0.35, 0.35, 0.06);
                if (feedbackPlayer != null) {
                    feedbackPlayer.displayClientMessage(Component.translatable(
                            "message.create_brasswire.thumper_crystallized", count), true);
                }
            } else if (feedbackPlayer != null) {
                feedbackPlayer.displayClientMessage(Component.translatable(
                        "message.create_brasswire.thumper_vein_found",
                        String.format(Locale.ROOT, "%.0f", veinFreqHz)), true);
            }
        }
        updateBlockState(sl);
        setChanged();
        syncClient();
    }

    private void updateBlockState(ServerLevel sl) {
        BlockState st = getBlockState();
        if (st.hasProperty(SeismicThumperBlock.VEIN_LOCKED)
                && st.getValue(SeismicThumperBlock.VEIN_LOCKED) != veinDetected) {
            sl.setBlock(worldPosition, st.setValue(SeismicThumperBlock.VEIN_LOCKED, veinDetected), Block.UPDATE_CLIENTS);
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
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        boolean pulseHigh = ctx.getInput("Pulse").asBoolean();
        int reqRadius = (int) Math.rint(ctx.getInput("ScanRadius").asNumber());
        if (!prevPulseHigh && pulseHigh) {
            performThump(sl, reqRadius > 0 ? reqRadius : BrasswireConfig.SERVER.seismicThumperRadius.get(), null);
        }
        prevPulseHigh = pulseHigh;

        boolean changed = false;
        changed |= putOut("VeinDetected", WireValue.ofBoolean(veinDetected));
        changed |= putOut("VeinPos", WireValue.ofVector(veinPos));
        changed |= putOut("VeinFreqHz", WireValue.ofNumber(veinFreqHz));
        changed |= putOut("CaveVoidRatio", WireValue.ofNumber(caveVoidRatio));
        changed |= putOut("Crystallized", WireValue.ofBoolean(crystallizedLastPulse));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Brass Seismic Thumper"; }
    @Override public String getExtraStatusBadge(int slot) {
        return veinDetected ? String.format(Locale.ROOT, "[VEIN %.0fHz]", veinFreqHz) : "[READY]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Brass Seismic Thumper").withStyle(ChatFormatting.GOLD));
        if (veinDetected) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Latent Vein @ (%.0f, %.0f, %.0f) · Tune Speaker: %.0f Hz",
                            veinPos.x(), veinPos.y(), veinPos.z(), veinFreqHz))
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Right-click or pulse to thump · Cave Void: %.0f%%", caveVoidRatio * 100.0))
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putBoolean("VeinDet", veinDetected);
        tag.putDouble("VeinFreq", veinFreqHz);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        veinDetected = tag.getBoolean("VeinDet");
        veinFreqHz = tag.getDouble("VeinFreq");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("VeinDet", veinDetected);
        tag.putDouble("VeinFreq", veinFreqHz);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        veinDetected = tag.getBoolean("VeinDet");
        veinFreqHz = tag.getDouble("VeinFreq");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

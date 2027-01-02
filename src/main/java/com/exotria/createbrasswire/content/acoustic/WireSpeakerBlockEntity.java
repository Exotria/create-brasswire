package com.exotria.createbrasswire.content.acoustic;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry.Band;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry.RepelFamily;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry.TelegraphSample;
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
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
 * Block entity for the Priority 5A {@code Multi-Purpose Brass Speaker / Klaxon} ({@code wire_speaker}).
 */
public class WireSpeakerBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final TagKey<Block> TAG_BRITTLE =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "brittle"));

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Play", 0.0),
            PortSpec.numberInput("FrequencyHz", 440.0),
            PortSpec.numberInput("Volume", 0.75),
            PortSpec.numberInput("Pitch", 1.0),
            PortSpec.stringInput("SoundId"),
            PortSpec.numberInput("PhaseDeg", 0.0).asAdvanced(),
            PortSpec.numberInput("SteamPuff", 0.0).asAdvanced(),
            PortSpec.stringInput("TelegraphKey").asAdvanced(),
            PortSpec.stringInput("TxMessage").asAdvanced(),

            PortSpec.numberOutput("Active"),
            PortSpec.stringOutput("Band"),
            PortSpec.numberOutput("NetAmplitude"),
            PortSpec.numberOutput("Cancelled"),
            PortSpec.stringOutput("RxMessage").asAdvanced(),
            PortSpec.numberOutput("RxActive").asAdvanced(),
            PortSpec.numberOutput("SignalStrength").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private boolean play = false;
    private double frequencyHz = 440.0;
    private double volume = 0.75;
    private double pitch = 1.0;
    private String soundId = "";
    private double phaseDeg = 0.0;
    private boolean steamPuff = false;
    private String telegraphKey = "";
    private String txMessage = "";

    private boolean active = false;
    private boolean cancelled = false;
    private Band currentBand = Band.SILENT;
    private double netAmp = 0.0;
    private boolean wireRegistered = false;
    private boolean chunkUnloaded = false;

    public WireSpeakerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_SPEAKER.get(), pos, state);
    }

    public boolean isUltrasonicBathReady() {
        return active && !cancelled && AcousticFieldRegistry.isUltrasonicCleanerActive(frequencyHz, volume);
    }

    private String registryNodeId() {
        return "spk:" + worldPosition.getX() + "," + worldPosition.getY() + "," + worldPosition.getZ();
    }

    public void tickServer() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!wireRegistered) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }

        // Only process acoustic tick effects at 4 Hz (every 5 ticks) when active OR telegraph key is set
        if ((sl.getGameTime() % 5L) != 0L) {
            return;
        }
        String dim = sl.dimension().location().toString();
        Vec3 gPos = SableHelper.projectToGlobal(sl, worldPosition);
        Vec3d pos3 = new Vec3d(gPos.x, gPos.y, gPos.z);

        double effAmp = play ? Math.max(0.0, Math.min(1.0, volume)) : 0.0;
        currentBand = AcousticFieldRegistry.classifyBand(frequencyHz, effAmp);
        boolean nowActive = currentBand != Band.SILENT;

        if (nowActive) {
            AcousticFieldRegistry.upsertEmitter(dim, new AcousticFieldRegistry.Emitter(
                    registryNodeId(), pos3, frequencyHz, effAmp, phaseDeg, 24.0, telegraphKey, txMessage
            ));
            netAmp = AcousticFieldRegistry.computeNetAmplitudeAt(dim, pos3, frequencyHz);
            cancelled = netAmp < (effAmp * 0.15);
        } else {
            AcousticFieldRegistry.removeEmitter(dim, registryNodeId());
            netAmp = 0.0;
            cancelled = false;
        }

        if (nowActive && !cancelled) {
            if (currentBand == Band.AUDIBLE && (sl.getGameTime() % 10L) == 0L) {
                playAudibleTone(sl, effAmp);
            } else if (currentBand == Band.ULTRASOUND) {
                applyUltrasoundEffects(sl, effAmp);
            } else if (currentBand == Band.INFRASOUND && (sl.getGameTime() % 20L) == 0L) {
                // Subtle low-frequency air ripple visual with zero ear fatigue
                sl.sendParticles(ParticleTypes.SMOKE, gPos.x, gPos.y + 0.5, gPos.z, 2, 0.2, 0.2, 0.2, 0.01);
            }
            if (steamPuff && (sl.getGameTime() % 10L) == 0L) {
                Direction f = getBlockState().getValue(WireSpeakerBlock.FACING);
                sl.sendParticles(ParticleTypes.CLOUD,
                        gPos.x + f.getStepX() * 0.6, gPos.y + f.getStepY() * 0.6, gPos.z + f.getStepZ() * 0.6,
                        3, 0.1, 0.1, 0.1, 0.03);
            }
        }

        TelegraphSample tele = telegraphKey.isEmpty()
                ? TelegraphSample.EMPTY
                : AcousticFieldRegistry.receiveTelegraph(dim, registryNodeId(), pos3, telegraphKey);

        if (nowActive != active && getBlockState().hasProperty(WireSpeakerBlock.ACTIVE)) {
            sl.setBlock(worldPosition, getBlockState().setValue(WireSpeakerBlock.ACTIVE, nowActive), Block.UPDATE_ALL);
        }
        active = nowActive;

        boolean changed = false;
        changed |= putOut("Active", WireValue.ofNumber(active ? 1.0 : 0.0));
        changed |= putOut("Band", WireValue.ofString(currentBand.id));
        changed |= putOut("NetAmplitude", WireValue.ofNumber(netAmp));
        changed |= putOut("Cancelled", WireValue.ofNumber(cancelled ? 1.0 : 0.0));
        changed |= putOut("RxMessage", WireValue.ofString(tele.message()));
        changed |= putOut("RxActive", WireValue.ofNumber(tele.active() ? 1.0 : 0.0));
        changed |= putOut("SignalStrength", WireValue.ofNumber(tele.signalStrength()));
        if (changed) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
    }

    private void playAudibleTone(ServerLevel sl, double effAmp) {
        SoundEvent event = null;
        if (!soundId.isBlank()) {
            ResourceLocation rl = ResourceLocation.tryParse(soundId.trim());
            if (rl != null) {
                event = BuiltInRegistries.SOUND_EVENT.get(rl);
            }
        }
        if (event == null) {
            event = SoundEvents.NOTE_BLOCK_CHIME.value();
        }
        float clampedPitch = (float) Math.max(0.5, Math.min(2.0, Double.isFinite(pitch) ? pitch : 1.0));
        sl.playSound(null, worldPosition, event, SoundSource.BLOCKS, (float) effAmp, clampedPitch);
    }

    private void applyUltrasoundEffects(ServerLevel sl, double effAmp) {
        // 1. Resonant Shattering (#create_brasswire:brittle) in 4-block short cone along FACING
        if (AcousticFieldRegistry.canShatterBrittle(frequencyHz, effAmp)) {
            Direction f = getBlockState().getValue(WireSpeakerBlock.FACING);
            for (int d = 1; d <= 4; d++) {
                BlockPos target = worldPosition.relative(f, d);
                if (!sl.isLoaded(target)) break;
                BlockState bs = sl.getBlockState(target);
                if (bs.is(TAG_BRITTLE)) {
                    sl.destroyBlock(target, true);
                    sl.sendParticles(ParticleTypes.CRIT,
                            target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5,
                            8, 0.25, 0.25, 0.25, 0.08);
                    break;
                }
                if (!bs.isAir()) {
                    break;
                }
            }
            return;
        }

        // 2. Selective Mob Repeller / Herder (gentle non-damaging nudge within 10 blocks)
        RepelFamily fam = AcousticFieldRegistry.classifyRepelFamily(frequencyHz);
        if (fam == RepelFamily.NONE || effAmp < 0.4) {
            return;
        }
        AABB box = new AABB(worldPosition).inflate(10.0);
        Vec3 center = Vec3.atCenterOf(worldPosition);
        List<LivingEntity> mobs = sl.getEntitiesOfClass(LivingEntity.class, box, e -> matchesFamily(e, fam));
        int cap = Math.min(mobs.size(), 12);
        for (int i = 0; i < cap; i++) {
            LivingEntity mob = mobs.get(i);
            Vec3 away = mob.position().subtract(center);
            double len = away.horizontalDistance();
            if (len > 0.1) {
                double push = 0.14 * effAmp;
                mob.push((away.x / len) * push, 0.02, (away.z / len) * push);
                mob.hurtMarked = true;
            }
        }
    }

    private static boolean matchesFamily(LivingEntity e, RepelFamily fam) {
        return switch (fam) {
            case CREEPER -> e instanceof Creeper;
            case UNDEAD -> e instanceof Zombie || e instanceof AbstractSkeleton;
            case ARTHROPOD -> e instanceof Spider || e instanceof Silverfish;
            case PASSIVE -> e instanceof Animal;
            case NONE -> false;
        };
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
                AcousticFieldRegistry.removeEmitter(sl.dimension().location().toString(), registryNodeId());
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
                AcousticFieldRegistry.removeEmitter(sl.dimension().location().toString(), registryNodeId());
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

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        play = ctx.getInput("Play").asBoolean();
        frequencyHz = Math.max(0.0, Math.min(50_000.0, ctx.getInput("FrequencyHz").asNumber()));
        volume = Math.max(0.0, Math.min(1.0, ctx.getInput("Volume").asNumber()));
        pitch = ctx.getInput("Pitch").asNumber();
        soundId = ctx.getInput("SoundId").asString();
        phaseDeg = ctx.getInput("PhaseDeg").asNumber();
        steamPuff = ctx.getInput("SteamPuff").asBoolean();
        telegraphKey = ctx.getInput("TelegraphKey").asString().trim();
        txMessage = ctx.getInput("TxMessage").asString();
        return false;
    }

    @Override public String getInspectTitle(int slot) { return "Brass Speaker / Klaxon"; }
    @Override public String getExtraStatusBadge(int slot) {
        if (cancelled) return "[ANC CANCELLED]";
        return active ? String.format(Locale.ROOT, "[%.0f Hz · %s]", frequencyHz, currentBand.id) : "[IDLE]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Brass Speaker / Klaxon").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    Freq: %.0f Hz (%s) · NetAmp: %.2f", frequencyHz, currentBand.id, netAmp))
                .withStyle(cancelled ? ChatFormatting.RED : (active ? ChatFormatting.AQUA : ChatFormatting.GRAY)));
        if (isUltrasonicBathReady()) {
            tooltip.add(Component.literal("    Ultrasonic Bath Ready (Right-click Punchcards / Wool)")
                    .withStyle(ChatFormatting.GREEN));
        }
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

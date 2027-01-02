package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic;
import com.exotria.createbrasswire.core.resonance.WardenContainmentLogic.TranceStep;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModBlocks;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
 * Priority 5B {@code Sculk-Stasis Bell Jar} block entity ({@code sculk_stasis_jar}).
 *
 * <p>Zero idle tick cost when unprimed. While primed and paired with a 12 Hz infrasonic
 * {@code WireSpeaker}, pacifies a nearby Warden (within 10m) and collapses it cleanly into a
 * compact {@code 1×1 Warden Heart Jar} after 4 seconds, or harvests {@code Sonic Charges} when
 * pulsed via {@code Provoke}.
 */
public class SculkStasisJarBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Provoke", 0.0),

            PortSpec.numberOutput("Primed"),
            PortSpec.numberOutput("WardenNearby"),
            PortSpec.numberOutput("Pacified"),
            PortSpec.numberOutput("TranceProgress")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private boolean primed = false;
    private boolean wardenNearby = false;
    private boolean pacified = false;
    private double tranceProgress = 0.0;
    private boolean prevProvokeHigh = false;
    private long lastHarvestTick = -200L;
    private boolean chunkUnloaded = false;

    public SculkStasisJarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SCULK_STASIS_JAR.get(), pos, state);
    }

    public boolean primeJar(Player player, ItemStack stack) {
        if (primed || !(level instanceof ServerLevel sl)) {
            return false;
        }
        primed = true;
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        BlockState st = getBlockState();
        if (st.hasProperty(SculkStasisJarBlock.PRIMED)) {
            sl.setBlock(worldPosition, st.setValue(SculkStasisJarBlock.PRIMED, true), Block.UPDATE_CLIENTS);
        }
        setChanged();
        syncClient();
        sl.playSound(null, worldPosition, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.BLOCKS, 0.45f, 1.6f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.stasis_jar_primed"), true);
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        return true;
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !primed) {
            return; // 0 idle tick cost when unprimed!
        }
        if ((sl.getGameTime() + worldPosition.hashCode()) % 5L != 0L) {
            return;
        }
        AABB box = new AABB(worldPosition).inflate(10.0);
        List<Warden> wardens = sl.getEntitiesOfClass(Warden.class, box, Warden::isAlive);
        wardenNearby = !wardens.isEmpty();

        Vec3d origin = new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        String dim = sl.dimension().location().toString();
        double infraAmp = AcousticFieldRegistry.computeNetAmplitudeAt(dim, origin, WardenContainmentLogic.PACIFY_FREQ_HZ);

        TranceStep step = WardenContainmentLogic.stepTrance(wardenNearby, primed, infraAmp, tranceProgress, 0.25);
        pacified = step.pacified();
        tranceProgress = step.nextProgress();

        if (pacified && !wardens.isEmpty()) {
            Warden w = wardens.getFirst();
            w.setTarget(null);
            w.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 3, false, false));
            sl.sendParticles(ParticleTypes.SCULK_SOUL, w.getX(), w.getY() + 1.5, w.getZ(), 4, 0.35, 0.4, 0.35, 0.02);

            if (step.readyToCollapse()) {
                w.discard();
                sl.playSound(null, worldPosition, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 0.7f, 1.3f);
                sl.sendParticles(ParticleTypes.SONIC_BOOM, origin.x(), origin.y() + 0.5, origin.z(), 1, 0, 0, 0, 0);
                sl.setBlock(worldPosition, ModBlocks.WARDEN_HEART_JAR.get().defaultBlockState(), Block.UPDATE_ALL);
                return;
            }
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
        boolean provoke = ctx.getInput("Provoke").asBoolean();
        if (!prevProvokeHigh && provoke && wardenNearby && pacified && level instanceof ServerLevel sl) {
            if ((sl.getGameTime() - lastHarvestTick) >= 100L) {
                lastHarvestTick = sl.getGameTime();
                Containers.dropItemStack(sl,
                        worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5,
                        new ItemStack(ModItems.SONIC_CHARGE.get(), 1));
                sl.playSound(null, worldPosition, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 0.8f, 1.3f);
            }
        }
        prevProvokeHigh = provoke;

        boolean changed = false;
        changed |= putOut("Primed", WireValue.ofBoolean(primed));
        changed |= putOut("WardenNearby", WireValue.ofBoolean(wardenNearby));
        changed |= putOut("Pacified", WireValue.ofBoolean(pacified));
        changed |= putOut("TranceProgress", WireValue.ofNumber(tranceProgress));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Sculk-Stasis Bell Jar"; }
    @Override public String getExtraStatusBadge(int slot) {
        if (!primed) return "[UNPRIMED]";
        return pacified ? String.format(Locale.ROOT, "[TRANCE %.0f%%]", tranceProgress * 100.0) : "[PRIMED]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Sculk-Stasis Bell Jar").withStyle(ChatFormatting.DARK_AQUA));
        if (!primed) {
            tooltip.add(Component.literal("    Right-click with Bottled Storm-Charge or Sonic Charge to prime")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Status: PRIMED · Sustain 12 Hz Infrasound · Trance: %.0f%%", tranceProgress * 100.0))
                    .withStyle(pacified ? ChatFormatting.AQUA : ChatFormatting.YELLOW));
        }
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putBoolean("Primed", primed);
        tag.putDouble("Trance", tranceProgress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        primed = tag.getBoolean("Primed");
        tranceProgress = tag.getDouble("Trance");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Primed", primed);
        tag.putDouble("Trance", tranceProgress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        primed = tag.getBoolean("Primed");
        tranceProgress = tag.getDouble("Trance");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

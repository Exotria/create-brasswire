package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic.LockStep;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic;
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
 * Priority 5B {@code Harmonic Vault} block entity ({@code harmonic_vault}).
 *
 * <p>Polls {@link AcousticFieldRegistry#computeNetAmplitudeAt} at {@code 4 Hz} while sealed
 * (zero work once unlocked!) against its drifting ultrasonic {@code TargetFreqHz}. Sustaining
 * a matching {@code WireSpeaker} wave for 5 seconds resonates the vault open.
 */
public class HarmonicVaultBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberOutput("TargetFreqHz"),
            PortSpec.numberOutput("ResonanceMatch"),
            PortSpec.numberOutput("HoldProgress"),
            PortSpec.numberOutput("Unlocked")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private double targetFreqHz = 28000.0;
    private double resonanceMatch = 0.0;
    private double holdProgress = 0.0;
    private boolean unlocked = false;
    private boolean chunkUnloaded = false;

    public HarmonicVaultBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HARMONIC_VAULT.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || unlocked) {
            return; // 0 idle tick cost once unlocked!
        }
        if ((sl.getGameTime() + worldPosition.hashCode()) % 5L != 0L) {
            return;
        }
        targetFreqHz = MakersLockLogic.sampleVaultTargetFreqHz(worldPosition.asLong(), sl.getGameTime());
        String dim = sl.dimension().location().toString();
        Vec3d pos = new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        double amp = AcousticFieldRegistry.computeNetAmplitudeAt(dim, pos, targetFreqHz);
        resonanceMatch = Math.max(0.0, Math.min(1.0, amp));

        LockStep step = MakersLockLogic.stepVaultLock(amp, holdProgress, 0.25);
        holdProgress = step.nextProgress();
        if (step.matchedNow()) {
            sl.sendParticles(ParticleTypes.NOTE, pos.x(), pos.y() + 1.1, pos.z(), 2, 0.25, 0.15, 0.25, 0.0);
        }
        if (step.unlockedNow()) {
            unlockAndReward(sl);
        }
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
    }

    private void unlockAndReward(ServerLevel sl) {
        unlocked = true;
        holdProgress = 1.0;

        BlockState st = getBlockState();
        if (st.hasProperty(HarmonicVaultBlock.UNLOCKED)) {
            sl.setBlock(worldPosition, st.setValue(HarmonicVaultBlock.UNLOCKED, true), Block.UPDATE_CLIENTS);
        }
        int sx = Math.floorDiv(worldPosition.getX(), ResonanceRadarLogic.BEACON_SECTOR_SIZE);
        int sz = Math.floorDiv(worldPosition.getZ(), ResonanceRadarLogic.BEACON_SECTOR_SIZE);
        ResonanceSavedData.get(sl).markBeaconLooted(ResonanceRadarLogic.packCellId(sx, 0, sz));

        double x = worldPosition.getX() + 0.5;
        double y = worldPosition.getY() + 1.1;
        double z = worldPosition.getZ() + 0.5;
        ItemStack loreCard = new ItemStack(ModItems.BRASS_PUNCHCARD.get(), 1);
        BrassPunchcardItem.setCardData(loreCard, new PunchcardData(
                PunchcardData.SCHEMA_VERSION,
                PunchcardData.CardKind.PUNCHED,
                "Makers Archive #04",
                0xB86BFF,
                List.of(WireValue.ofString("ARCHIVE: Infrasound 12 Hz pacifies Deep Dark Wardens. Bell Jar awaits Storm-Charge.")),
                1, 0, PunchcardData.CorruptionMode.OFFSET, 0.0
        ));
        Containers.dropItemStack(sl, x, y, z, loreCard);
        Containers.dropItemStack(sl, x, y, z, new ItemStack(ModItems.BLANK_PRECISION_CHIP.get(), 3));
        Containers.dropItemStack(sl, x, y, z, new ItemStack(ModItems.PRISTINE_RESONANT_SHARD.get(), 2));

        sl.playSound(null, worldPosition, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.45f, 1.5f);
        sl.sendParticles(ParticleTypes.END_ROD, x, y, z, 24, 0.45, 0.45, 0.45, 0.06);
        setChanged();
        syncClient();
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
        boolean changed = false;
        changed |= putOut("TargetFreqHz", WireValue.ofNumber(targetFreqHz));
        changed |= putOut("ResonanceMatch", WireValue.ofNumber(resonanceMatch));
        changed |= putOut("HoldProgress", WireValue.ofNumber(holdProgress));
        changed |= putOut("Unlocked", WireValue.ofBoolean(unlocked));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Harmonic Vault"; }
    @Override public String getExtraStatusBadge(int slot) {
        return unlocked ? "[OPEN]" : String.format(Locale.ROOT, "[%.0fHz %.0f%%]", targetFreqHz, holdProgress * 100.0);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Harmonic Vault (Acoustic Lock)").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (unlocked) {
            tooltip.add(Component.literal("    Status: RESONATED OPEN").withStyle(ChatFormatting.GREEN));
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Drifting Chord: %.0f Hz · Match: %.0f%% · Lock: %.0f%%",
                            targetFreqHz, resonanceMatch * 100.0, holdProgress * 100.0))
                    .withStyle(ChatFormatting.AQUA));
        }
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putBoolean("Unlocked", unlocked);
        tag.putDouble("HoldProgress", holdProgress);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        unlocked = tag.getBoolean("Unlocked");
        holdProgress = tag.getDouble("HoldProgress");
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Unlocked", unlocked);
        tag.putDouble("TargetFreq", targetFreqHz);
        tag.putDouble("HoldProgress", holdProgress);
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        unlocked = tag.getBoolean("Unlocked");
        targetFreqHz = tag.getDouble("TargetFreq");
        holdProgress = tag.getDouble("HoldProgress");
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

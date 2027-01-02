package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic.CacheFormula;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic.LockStep;
import com.exotria.createbrasswire.core.resonance.MakersLockLogic.PinPair;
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
 * Priority 5B {@code Makers Supply Cache} block entity ({@code makers_cache}).
 *
 * <p>Drifts {@code A} and {@code B} at {@code 4 Hz} while sealed (zero work once unlocked!).
 * Holding {@code UnlockIn} within {@code ±0.55} of the etched {@code Formula} for 5 seconds
 * pops open the cache, dispenses Makers loot (including the diegetic Creeper-repel ultrasonic
 * breadcrumb Punchcard!), and permanently silences this sector's beacon.
 */
public class MakersCacheBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("UnlockIn", 0.0),

            PortSpec.numberOutput("A"),
            PortSpec.numberOutput("B"),
            PortSpec.stringOutput("Formula"),
            PortSpec.numberOutput("HoldProgress"),
            PortSpec.numberOutput("Unlocked")
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private CacheFormula formula;
    private double pinA = 0.0;
    private double pinB = 0.0;
    private double lastUnlockIn = Double.NaN;
    private double holdProgress = 0.0;
    private boolean unlocked = false;
    private boolean chunkUnloaded = false;

    public MakersCacheBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MAKERS_CACHE.get(), pos, state);
        this.formula = CacheFormula.fromId(pos.hashCode());
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || unlocked) {
            return; // 0 idle tick cost once unlocked!
        }
        if ((sl.getGameTime() + worldPosition.hashCode()) % 5L != 0L) {
            return;
        }
        PinPair pair = MakersLockLogic.sampleDriftingPins(worldPosition.asLong(), sl.getGameTime());
        pinA = pair.a();
        pinB = pair.b();

        if (inputConnections.containsKey("UnlockIn") || constantOverrides.containsKey("UnlockIn")) {
            LockStep step = MakersLockLogic.stepCacheLock(formula, pinA, pinB, lastUnlockIn, holdProgress, 0.25);
            holdProgress = step.nextProgress();
            if (step.unlockedNow()) {
                unlockAndReward(sl);
            }
        } else if (holdProgress > 0.0) {
            holdProgress = Math.max(0.0, holdProgress - 0.1);
        }
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
    }

    private void unlockAndReward(ServerLevel sl) {
        unlocked = true;
        holdProgress = 1.0;

        BlockState st = getBlockState();
        if (st.hasProperty(MakersCacheBlock.UNLOCKED)) {
            sl.setBlock(worldPosition, st.setValue(MakersCacheBlock.UNLOCKED, true), Block.UPDATE_CLIENTS);
        }
        // Silence this macro-sector's Resonant Dish beacon permanently
        int sx = Math.floorDiv(worldPosition.getX(), ResonanceRadarLogic.BEACON_SECTOR_SIZE);
        int sz = Math.floorDiv(worldPosition.getZ(), ResonanceRadarLogic.BEACON_SECTOR_SIZE);
        ResonanceSavedData.get(sl).markBeaconLooted(ResonanceRadarLogic.packCellId(sx, 0, sz));

        // Dispense Makers Supply Cache rewards + diegetic Creeper Ultrasonic Breadcrumb Punchcard!
        double x = worldPosition.getX() + 0.5;
        double y = worldPosition.getY() + 1.1;
        double z = worldPosition.getZ() + 0.5;
        ItemStack breadcrumbCard = new ItemStack(ModItems.BRASS_PUNCHCARD.get(), 1);
        BrassPunchcardItem.setCardData(breadcrumbCard, new PunchcardData(
                PunchcardData.SCHEMA_VERSION,
                PunchcardData.CardKind.PUNCHED,
                "Creeper Repel (28kHz)",
                0x52E67A,
                List.of(WireValue.ofNumber(28000.0), WireValue.ofString("MAKERS NOTE: 28000 Hz repels Creepers silently.")),
                2, 0, PunchcardData.CorruptionMode.OFFSET, 0.0
        ));
        Containers.dropItemStack(sl, x, y, z, breadcrumbCard);
        Containers.dropItemStack(sl, x, y, z, new ItemStack(ModItems.BLANK_ELECTRON_CHIP.get(), 4));
        Containers.dropItemStack(sl, x, y, z, new ItemStack(ModItems.RESONANT_DUST.get(), 6));

        sl.playSound(null, worldPosition, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 0.7f, 1.25f);
        sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 16, 0.4, 0.4, 0.4, 0.05);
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
        lastUnlockIn = ctx.getInput("UnlockIn").asNumber();
        boolean changed = false;
        changed |= putOut("A", WireValue.ofNumber(pinA));
        changed |= putOut("B", WireValue.ofNumber(pinB));
        changed |= putOut("Formula", WireValue.ofString(formula.plateText));
        changed |= putOut("HoldProgress", WireValue.ofNumber(holdProgress));
        changed |= putOut("Unlocked", WireValue.ofBoolean(unlocked));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Makers Supply Cache"; }
    @Override public String getExtraStatusBadge(int slot) {
        return unlocked ? "[OPEN]" : String.format(Locale.ROOT, "[%s %.0f%%]", formula.plateText, holdProgress * 100.0);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Makers Supply Cache (Logic Lock)").withStyle(ChatFormatting.GOLD));
        if (unlocked) {
            tooltip.add(Component.literal("    Status: UNLOCKED & LOOTED").withStyle(ChatFormatting.GREEN));
        } else {
            tooltip.add(Component.literal("    Etched Plate: UnlockIn = " + formula.plateText).withStyle(ChatFormatting.YELLOW));
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Hold Lock: %.0f%% (hold 5s)", holdProgress * 100.0))
                    .withStyle(ChatFormatting.AQUA));
        }
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putInt("FormulaId", formula.id);
        tag.putBoolean("Unlocked", unlocked);
        tag.putDouble("HoldProgress", holdProgress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("FormulaId")) formula = CacheFormula.fromId(tag.getInt("FormulaId"));
        unlocked = tag.getBoolean("Unlocked");
        holdProgress = tag.getDouble("HoldProgress");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("FormulaId", formula.id);
        tag.putBoolean("Unlocked", unlocked);
        tag.putDouble("HoldProgress", holdProgress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        if (tag.contains("FormulaId")) formula = CacheFormula.fromId(tag.getInt("FormulaId"));
        unlocked = tag.getBoolean("Unlocked");
        holdProgress = tag.getDouble("HoldProgress");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

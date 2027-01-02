package com.exotria.createbrasswire.content.resonance;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.BeaconKind;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.BeaconTarget;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.DishSweepResult;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.exotria.createbrasswire.world.ResonanceSavedData;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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
 * Priority 5B dual-axis {@code Resonant Dish} block entity ({@code resonant_dish}).
 *
 * <p>Cleanly respects {@code resonance.enableResonanceExpansion}: when disabled, only scans live
 * Open-Band Pirate Radio signals without generating Makers Cache / Harmonic Vault / Ghost Ping
 * beacons. Polls at a throttled {@code 2 Hz} only while {@code Active = 1}.
 */
public class ResonantDishBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final int BEARING_CARD_STRIPE_RGB = 0xE6B84C;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Azimuth", 0.0),
            PortSpec.numberInput("Elevation", 0.0),
            PortSpec.numberInput("Active", 1.0),
            PortSpec.numberInput("Mode", 0.0).asAdvanced(),

            PortSpec.numberOutput("SignalStrength"),
            PortSpec.numberOutput("RawSignal"),
            PortSpec.numberOutput("Locked"),
            PortSpec.vectorOutput("BearingVec"),
            PortSpec.stringOutput("SignalType"),
            PortSpec.stringOutput("DecodedMsg"),
            PortSpec.numberOutput("TargetFreqHz").asAdvanced(),
            PortSpec.numberOutput("GhostPing").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private double azimuthDeg = 0.0;
    private double elevationDeg = 0.0;
    private boolean active = true;
    private int scanMode = 0; // 0=All, 1=Resonance Beacons, 2=Pirate Radio
    private boolean lensInstalled = false;
    private DishSweepResult lastSweep = DishSweepResult.EMPTY;
    private boolean chunkUnloaded = false;

    public ResonantDishBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RESONANT_DISH.get(), pos, state);
    }

    public boolean installLens(Player player, ItemStack stack) {
        if (lensInstalled || !(level instanceof ServerLevel sl)) {
            return false;
        }
        lensInstalled = true;
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        setChanged();
        syncClient();
        sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.35f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.dish_lens_installed"), true);
        return true;
    }

    public void stampBearingCard(Player player, ItemStack held) {
        if (!(level instanceof ServerLevel sl)) return;
        PunchcardData card = BrassPunchcardItem.getCardData(held);
        if (!card.isBlank()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.dish_need_blank_card"), true);
            return;
        }
        if (!lastSweep.locked() && !lastSweep.ghostPing()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.dish_no_lock"), true);
            return;
        }
        PunchcardData stamped = new PunchcardData(
                PunchcardData.SCHEMA_VERSION,
                PunchcardData.CardKind.PUNCHED,
                "Signal: " + lastSweep.kind().tag,
                BEARING_CARD_STRIPE_RGB,
                List.of(
                        WireValue.ofVector(lastSweep.bearingVec()),
                        WireValue.ofNumber(lastSweep.targetFreqHz()),
                        WireValue.ofString(lastSweep.decodedMessage())
                ),
                3, 0, PunchcardData.CorruptionMode.OFFSET, 0.0
        );
        BrassPunchcardItem.setCardData(held, stamped);
        sl.playSound(null, worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.55f, 1.35f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.dish_card_stamped", lastSweep.kind().tag), true);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !active) {
            return;
        }
        if ((sl.getGameTime() + worldPosition.hashCode()) % 10L != 0L) {
            return;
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
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        azimuthDeg = ctx.getInput("Azimuth").asNumber();
        elevationDeg = ctx.getInput("Elevation").asNumber();
        active = ctx.getInput("Active").asBoolean();
        scanMode = Math.floorMod((int) Math.rint(ctx.getInput("Mode").asNumber()), 3);

        DishSweepResult result;
        if (!active) {
            result = DishSweepResult.EMPTY;
        } else {
            Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
            Vec3d dishPos = new Vec3d(global.x, global.y, global.z);
            double maxRange = BrasswireConfig.SERVER.resonantDishMaxRange.get() * (lensInstalled ? 1.5 : 1.0);
            List<BeaconTarget> candidates = new ArrayList<>();

            if (scanMode != 2 && BrasswireConfig.SERVER.enableResonanceExpansion.get()) {
                ResonanceSavedData saved = ResonanceSavedData.get(sl);
                candidates.addAll(ResonanceRadarLogic.scanSectorBeacons(
                        sl.getSeed(), dishPos, maxRange, saved::isBeaconLooted));
            }
            if (scanMode != 1) {
                String dim = sl.dimension().location().toString();
                for (var sig : WirelessTransceiverRegistry.sniffActiveTransmitters(dim, dishPos, Math.min(256.0, maxRange))) {
                    if (sig.isOpenBand()) {
                        candidates.add(new BeaconTarget(
                                0L, BeaconKind.OPEN_RADIO, sig.worldPos(), sig.channel(),
                                String.format(Locale.ROOT, "OPEN RADIO Ch:%d (%.0fm)", sig.channel(), sig.distance())
                        ));
                    }
                }
            }
            result = ResonanceRadarLogic.evaluateDishSweep(
                    dishPos, azimuthDeg, elevationDeg, maxRange, lensInstalled, sl.getGameTime(), candidates);
        }

        boolean wasLocked = lastSweep.locked();
        lastSweep = result;
        if (wasLocked != result.locked()) {
            BlockState st = getBlockState();
            if (st.hasProperty(ResonantDishBlock.LOCKED) && st.getValue(ResonantDishBlock.LOCKED) != result.locked()) {
                sl.setBlock(worldPosition, st.setValue(ResonantDishBlock.LOCKED, result.locked()), Block.UPDATE_CLIENTS);
            }
            syncClient();
        }

        boolean changed = false;
        changed |= putOut("SignalStrength", WireValue.ofNumber(result.signalStrength()));
        changed |= putOut("RawSignal", WireValue.ofNumber(result.noisySignal()));
        changed |= putOut("Locked", WireValue.ofBoolean(result.locked()));
        changed |= putOut("BearingVec", WireValue.ofVector(result.bearingVec()));
        changed |= putOut("SignalType", WireValue.ofString(result.kind().tag));
        changed |= putOut("DecodedMsg", WireValue.ofString(result.decodedMessage()));
        changed |= putOut("TargetFreqHz", WireValue.ofNumber(result.targetFreqHz()));
        changed |= putOut("GhostPing", WireValue.ofBoolean(result.ghostPing()));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Resonant Dish"; }
    @Override public String getExtraStatusBadge(int slot) {
        if (!active) return "[OFF]";
        if (lastSweep.locked()) return "[LOCK:" + lastSweep.kind().tag + "]";
        if (lastSweep.ghostPing()) return "[GHOST PING]";
        return String.format(Locale.ROOT, "[AZ %.0f° EL %.0f°]", azimuthDeg, elevationDeg);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Resonant Dish" + (lensInstalled ? " (Calibrated)" : "")).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                        "    Aim: Az %.0f° / El %.0f° · Sig: %.0f%%",
                        azimuthDeg, elevationDeg, lastSweep.signalStrength() * 100.0))
                .withStyle(lastSweep.locked() ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        if (!lastSweep.decodedMessage().isEmpty()) {
            tooltip.add(Component.literal("    " + lastSweep.decodedMessage()).withStyle(ChatFormatting.YELLOW));
        }
        return true;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        tag.putBoolean("CalibLens", lensInstalled);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        lensInstalled = tag.getBoolean("CalibLens");
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("CalibLens", lensInstalled);
        tag.putDouble("Az", azimuthDeg);
        tag.putDouble("El", elevationDeg);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        lensInstalled = tag.getBoolean("CalibLens");
        azimuthDeg = tag.getDouble("Az");
        elevationDeg = tag.getDouble("El");
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

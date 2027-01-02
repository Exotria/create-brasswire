package com.exotria.createbrasswire.content.companion;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.acoustic.AcousticFieldRegistry;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.AgencyDecision;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.BountyPins;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.BountyStep;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.BsideDecodeStep;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.CompanionMode;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.DiscBsideArchive;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.HeadMood;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.SelfTestBounty;
import com.exotria.createbrasswire.core.companion.AutomatonHeadLogic.SharedHeadMind;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic;
import com.exotria.createbrasswire.core.resonance.ResonanceRadarLogic.BeaconTarget;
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
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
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
 * Priority 5B {@code Salvaged Automaton Head} / {@code Replica Automaton Head} block entity.
 *
 * <p>Provides shared {@code HeadID} consciousness, progressive Tier 1–3 Self-Test Bounties
 * ({@code TestA}, {@code TestB}, {@code CalibIn}), Vanilla Music Disc hidden B-side groove
 * decoding via cleaned {@code Brass Phonograph} {@code SubCarrier -> SensorIn}, diegetic mute
 * switch with multi-day re-wire Easter egg, cross-{@code HeadID} peer banter, Micro-Phased
 * Sentinel curiosity homing, and retro-terminal {@code WireTouchscreen} options.
 */
public class AutomatonHeadBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final String HEAD_CARD_PREFIX = "HEAD:";

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Mute", 0.0),
            PortSpec.numberInput("SensorIn", 0.0),
            PortSpec.numberInput("CalibIn", 0.0),
            PortSpec.stringInput("PeerText"),
            PortSpec.numberInput("AgencyAllow", 1.0).asAdvanced(),
            PortSpec.stringInput("TouchIn").asAdvanced(),

            PortSpec.stringOutput("TextOut"),
            PortSpec.numberOutput("TestA"),
            PortSpec.numberOutput("TestB"),
            PortSpec.numberOutput("Out_Freq"),
            PortSpec.numberOutput("NewLogEntry"),
            PortSpec.numberOutput("Out_A").asAdvanced(),
            PortSpec.numberOutput("Out_B").asAdvanced(),
            PortSpec.numberOutput("BountyProgress").asAdvanced(),
            PortSpec.stringOutput("HeadIdOut").asAdvanced(),
            PortSpec.logBufferOutput("BlackBoxLog").asAdvanced(),
            PortSpec.stringOutput("ScreenOut").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private String headId = "UNIT-01";
    private CompanionMode mode = CompanionMode.NORMAL;
    private boolean agencyAllowed = true;
    private boolean muted = false;
    private long mutedSinceTick = -1L;

    // Active Self-Test Bounty state
    private int activeBountyIndex = -1;
    private double testA = 0.0;
    private double testB = 0.0;
    private double lastCalibIn = Double.NaN;
    private double bountyProgress = 0.0;

    // B-Side groove decoder state
    private double lastSensorIn = Double.NaN;
    private double prevSensorIn = Double.NaN;
    private DiscBsideArchive trackingDisc = null;
    private int bsideLockSteps = 0;

    // Cross-HeadID banter & agency state
    private String lastPeerText = "";
    private String lastTouchCommand = "";
    private double outA = 0.0;
    private double outB = 0.0;
    private double outFreq = 0.0;
    private long unreadPulseUntilTick = -1L;
    private String activeAcousticNodeId = null;
    private boolean chunkUnloaded = false;

    public AutomatonHeadBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.AUTOMATON_HEAD.get(), pos, state);
        int unitNum = Math.floorMod(pos.hashCode(), 99) + 1;
        this.headId = String.format(Locale.ROOT, "UNIT-%02d", unitNum);
    }

    public SharedHeadMind mind() {
        return AutomatonHeadLogic.globalMinds().getOrCreate(headId);
    }

    public void handleBareHandInteraction(Player player) {
        if (!(level instanceof ServerLevel sl)) return;
        SharedHeadMind m = mind();
        if (player.isShiftKeyDown()) {
            mode = mode.next();
            if (mode == CompanionMode.BOUNTY_ACTIVE) {
                SelfTestBounty next = SelfTestBounty.firstIncomplete(m.completedBountiesMask());
                activeBountyIndex = next != null ? next.bitIndex() : 0;
                bountyProgress = 0.0;
            } else {
                activeBountyIndex = -1;
                bountyProgress = 0.0;
            }
            m.setLastThought("Mode -> " + mode.label()
                    + (activeBountyIndex >= 0 ? " (" + SelfTestBounty.fromIndex(activeBountyIndex).prompt() + ")" : ""));
            player.displayClientMessage(Component.literal("[Automaton " + headId + "] " + m.lastThought()), true);
        } else {
            SelfTestBounty next = SelfTestBounty.firstIncomplete(m.completedBountiesMask());
            if (next != null) {
                mode = CompanionMode.BOUNTY_ACTIVE;
                activeBountyIndex = next.bitIndex();
                bountyProgress = 0.0;
                m.setMood(HeadMood.FOCUSED);
                m.setLastThought("Self-Test T" + next.tier() + " [" + next.title() + "]: wire " + next.prompt());
            } else {
                mode = CompanionMode.SENTINEL_ORBIT;
                activeBountyIndex = -1;
                m.setMood(HeadMood.CURIOUS);
                m.setLastThought("All Self-Test Bounties complete! Sentinel Curiosity active (" + (int) m.curiosityRange() + "m).");
            }
            player.displayClientMessage(Component.literal("[Automaton " + headId + "] " + m.lastThought()), true);
        }
        sl.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.45f, 1.35f);
        updateLitState(sl, true);
        setChanged();
        syncClient();
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
    }

    public void handlePunchcardInteraction(Player player, ItemStack stack) {
        if (!(level instanceof ServerLevel sl)) return;
        PunchcardData existing = BrassPunchcardItem.getCardData(stack);
        if (existing.kind() == PunchcardData.CardKind.PUNCHED
                && !existing.values().isEmpty()
                && existing.cardName().startsWith(HEAD_CARD_PREFIX)) {
            String targetId = AutomatonHeadLogic.sanitizeHeadId(existing.values().get(0).asString());
            this.headId = targetId;
            SharedHeadMind m = mind();
            m.setLastThought("Consciousness synced to " + headId + "!");
            player.displayClientMessage(Component.literal("[Automaton] Synced HeadID -> " + headId), true);
            sl.playSound(null, worldPosition, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.5f, 1.4f);
            setChanged();
            syncClient();
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            return;
        }
        List<BeaconTarget> beacons = ResonanceRadarLogic.scanSectorBeacons(
                sl.getSeed(),
                new Vec3d(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()),
                128.0,
                ResonanceSavedData.get(sl)::isBeaconLooted
        );
        Vec3d targetVec = beacons.isEmpty()
                ? new Vec3d(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ())
                : beacons.get(0).worldPos();
        PunchcardData stamped = PunchcardData.punched(
                HEAD_CARD_PREFIX + headId,
                0xD97706,
                List.of(
                        WireValue.ofString(headId),
                        WireValue.ofVector(targetVec),
                        WireValue.ofNumber(beacons.isEmpty() ? 28_000.0 : beacons.get(0).carrierFreqHz())
                )
        );
        BrassPunchcardItem.setCardData(stack, stamped);
        player.displayClientMessage(Component.literal("[Automaton " + headId + "] Stamped HeadID & Makers bearing card!"), true);
        sl.playSound(null, worldPosition, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 0.6f, 1.15f);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        long gameTime = sl.getGameTime();
        boolean sensorWired = inputConnections.containsKey("SensorIn") || constantOverrides.containsKey("SensorIn");
        boolean bountyActive = (mode == CompanionMode.BOUNTY_ACTIVE && activeBountyIndex >= 0);
        boolean sentinelActive = (mode == CompanionMode.SENTINEL_ORBIT);

        if (!bountyActive && !sensorWired && !sentinelActive) {
            if ((gameTime + worldPosition.hashCode()) % 40L != 0L) {
                return;
            }
            if (activeAcousticNodeId != null) {
                clearAcousticEmission(sl);
            }
            return;
        }
        if ((gameTime + worldPosition.hashCode()) % 5L != 0L) {
            return;
        }

        SharedHeadMind m = mind();
        boolean dirty = false;

        // 1) Self-Test Bounty live evaluation
        if (bountyActive) {
            SelfTestBounty bounty = SelfTestBounty.fromIndex(activeBountyIndex);
            BountyPins pins = AutomatonHeadLogic.sampleBountyPins(bounty, gameTime);
            testA = pins.testA();
            testB = pins.testB();
            BountyStep step = AutomatonHeadLogic.stepBounty(bounty, testA, testB, lastCalibIn, bountyProgress, 0.25);
            bountyProgress = step.nextProgress();
            dirty = true;
            if (step.completedNow()) {
                boolean fresh = m.markBountyComplete(bounty, gameTime);
                unreadPulseUntilTick = gameTime + 20L;
                m.setMood(HeadMood.AMUSED);
                m.setLastThought("Self-Test PASS [" + bounty.title() + "]! Unlocked: " + bounty.rewardLabel());
                sl.playSound(null, worldPosition, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.5f, 1.35f);
                if (fresh && (bounty == SelfTestBounty.SUM_BRIDGE || bounty == SelfTestBounty.NOISE_REJECT)) {
                    dispenseBearingPunchcard(sl, bounty.title());
                }
                SelfTestBounty next = SelfTestBounty.firstIncomplete(m.completedBountiesMask());
                if (next != null) {
                    activeBountyIndex = next.bitIndex();
                    bountyProgress = 0.0;
                } else {
                    activeBountyIndex = -1;
                    mode = CompanionMode.NORMAL;
                }
                setChanged();
                syncClient();
            }
        } else if (testA != 0.0 || testB != 0.0) {
            testA = 0.0;
            testB = 0.0;
            dirty = true;
        }

        // 2) Vanilla Music Disc hidden B-side subcarrier decoding via SensorIn
        if (sensorWired && Double.isFinite(lastSensorIn)) {
            BsideDecodeStep bside = AutomatonHeadLogic.stepBsideDecode(
                    lastSensorIn, prevSensorIn, trackingDisc, bsideLockSteps, m.decodedDiscsMask());
            prevSensorIn = lastSensorIn;
            trackingDisc = bside.matchedDisc();
            bsideLockSteps = bside.nextLockSteps();
            if (bside.newlyDecoded() && bside.matchedDisc() != null) {
                DiscBsideArchive arc = bside.matchedDisc();
                m.markDiscDecoded(arc, gameTime);
                m.setMood(HeadMood.CURIOUS);
                m.setLastThought(arc.transcript());
                unreadPulseUntilTick = gameTime + 40L;
                sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 1.2f);
                setChanged();
                syncClient();
                dirty = true;
            }
        }

        // 3) Micro-Phased Sentinel curiosity & autonomous agency (1 Hz)
        if (sentinelActive && (gameTime + worldPosition.hashCode()) % 20L == 0L) {
            double range = m.curiosityRange();
            AABB box = new AABB(worldPosition).inflate(Math.min(24.0, range));
            List<Monster> monsters = sl.getEntitiesOfClass(Monster.class, box);
            boolean hostileNear = !monsters.isEmpty();
            boolean creeperNear = monsters.stream().anyMatch(e -> e instanceof Creeper);
            boolean wardenNear = monsters.stream().anyMatch(e -> e instanceof Warden);

            List<BeaconTarget> beacons = ResonanceRadarLogic.scanSectorBeacons(
                    sl.getSeed(),
                    new Vec3d(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()),
                    range,
                    ResonanceSavedData.get(sl)::isBeaconLooted
            );
            boolean cacheNear = !beacons.isEmpty();

            AgencyDecision dec = AutomatonHeadLogic.evaluateAgency(
                    hostileNear, creeperNear, cacheNear, wardenNear, agencyAllowed, m);
            outA = dec.outA();
            outB = dec.outB();
            outFreq = dec.outFreqHz();
            if (!muted) {
                m.setMood(dec.mood());
                m.setLastThought(dec.statusLine());
            }

            if (outFreq > 0.0) {
                String dim = sl.dimension().location().toString();
                activeAcousticNodeId = "automaton_" + worldPosition.asLong();
                AcousticFieldRegistry.upsertEmitter(dim, new AcousticFieldRegistry.Emitter(
                        activeAcousticNodeId,
                        new Vec3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5),
                        outFreq, 0.9, 0.0, 16.0, "", ""
                ));
            } else if (activeAcousticNodeId != null) {
                clearAcousticEmission(sl);
            }

            Player nearest = sl.getNearestPlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, 32.0, false);
            if (nearest != null) {
                double angle = (gameTime * 0.12) % (Math.PI * 2.0);
                sl.sendParticles(ParticleTypes.END_ROD,
                        nearest.getX() + Math.cos(angle) * 1.1,
                        nearest.getEyeY() + 0.25 + Math.sin(angle * 2.0) * 0.15,
                        nearest.getZ() + Math.sin(angle) * 1.1,
                        1, 0.0, 0.0, 0.0, 0.0);
            }
            dirty = true;
        }

        boolean shouldLight = !muted && (bountyActive || sentinelActive || gameTime < unreadPulseUntilTick);
        updateLitState(sl, shouldLight);

        if (dirty) {
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    private void dispenseBearingPunchcard(ServerLevel sl, String bountyTitle) {
        List<BeaconTarget> beacons = ResonanceRadarLogic.scanSectorBeacons(
                sl.getSeed(),
                new Vec3d(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()),
                256.0,
                ResonanceSavedData.get(sl)::isBeaconLooted
        );
        Vec3d posVec = beacons.isEmpty()
                ? new Vec3d(worldPosition.getX() + 64, worldPosition.getY(), worldPosition.getZ() - 32)
                : beacons.get(0).worldPos();
        ItemStack card = new ItemStack(ModItems.BRASS_PUNCHCARD.get());
        BrassPunchcardItem.setCardData(card, PunchcardData.punched(
                "Bounty: " + bountyTitle,
                0xF59E0B,
                List.of(WireValue.ofVector(posVec), WireValue.ofString(headId))
        ));
        Containers.dropItemStack(sl, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5, card);
    }

    private void clearAcousticEmission(ServerLevel sl) {
        if (activeAcousticNodeId != null) {
            AcousticFieldRegistry.removeEmitter(sl.dimension().location().toString(), activeAcousticNodeId);
            activeAcousticNodeId = null;
        }
    }

    private void updateLitState(ServerLevel sl, boolean lit) {
        BlockState st = getBlockState();
        if (st.hasProperty(AutomatonHeadBlock.LIT) && st.getValue(AutomatonHeadBlock.LIT) != lit) {
            sl.setBlock(worldPosition, st.setValue(AutomatonHeadBlock.LIT, lit), Block.UPDATE_CLIENTS);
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
                clearAcousticEmission(sl);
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
                clearAcousticEmission(sl);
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

    // -------------------------------------------------------------------------
    // IWireNode
    // -------------------------------------------------------------------------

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
        long gameTime = (level instanceof ServerLevel sl) ? sl.getGameTime() : 0L;
        SharedHeadMind m = mind();

        boolean newMuted = ctx.getInput("Mute").asBoolean();
        if (newMuted && !muted) {
            muted = true;
            mutedSinceTick = gameTime;
            m.setMood(HeadMood.MUTED);
        } else if (!newMuted && muted) {
            muted = false;
            long dur = mutedSinceTick >= 0 ? Math.max(0L, gameTime - mutedSinceTick) : 0L;
            mutedSinceTick = -1L;
            m.setMood(HeadMood.AMUSED);
            m.setLastThought(AutomatonHeadLogic.evaluateUnmuteGreeting(dur));
            m.appendLog(gameTime, 1, m.lastThought());
            unreadPulseUntilTick = gameTime + 20L;
        }

        agencyAllowed = ctx.getInput("AgencyAllow").asNumber() > 0.5;
        lastSensorIn = ctx.getInput("SensorIn").asNumber();
        lastCalibIn = ctx.getInput("CalibIn").asNumber();

        String peerText = ctx.getInput("PeerText").asString();
        if (!Objects.equals(peerText, lastPeerText)) {
            lastPeerText = peerText;
            String banter = AutomatonHeadLogic.evaluatePeerBanter(headId, "PEER", peerText, gameTime);
            if (banter != null && !muted) {
                m.setMood(HeadMood.AMUSED);
                m.setLastThought(banter);
            }
        }

        String touchCmd = ctx.getInput("TouchIn").asString().trim().toLowerCase(Locale.ROOT);
        if (!touchCmd.isEmpty() && !Objects.equals(touchCmd, lastTouchCommand)) {
            lastTouchCommand = touchCmd;
            applyTouchCommand(touchCmd, m);
        }

        SelfTestBounty activeBounty = (mode == CompanionMode.BOUNTY_ACTIVE && activeBountyIndex >= 0)
                ? SelfTestBounty.fromIndex(activeBountyIndex) : null;
        String textOut = muted ? "" : m.lastThought();
        String screenOut = AutomatonHeadLogic.formatTerminalScreen(m, mode, agencyAllowed, muted, activeBounty, bountyProgress);
        double newLogPulse = (gameTime < unreadPulseUntilTick) ? 1.0 : 0.0;

        boolean changed = false;
        changed |= putOut("TextOut", WireValue.ofString(textOut));
        changed |= putOut("TestA", WireValue.ofNumber(testA));
        changed |= putOut("TestB", WireValue.ofNumber(testB));
        changed |= putOut("Out_Freq", WireValue.ofNumber(outFreq));
        changed |= putOut("NewLogEntry", WireValue.ofNumber(newLogPulse));
        changed |= putOut("Out_A", WireValue.ofNumber(outA));
        changed |= putOut("Out_B", WireValue.ofNumber(outB));
        changed |= putOut("BountyProgress", WireValue.ofNumber(bountyProgress));
        changed |= putOut("HeadIdOut", WireValue.ofString(headId));
        changed |= putOut("BlackBoxLog", WireValue.ofLogBuffer(m.blackBox()));
        changed |= putOut("ScreenOut", WireValue.ofString(screenOut));
        return changed;
    }

    private void applyTouchCommand(String cmd, SharedHeadMind m) {
        switch (cmd) {
            case "bounty" -> {
                SelfTestBounty next = SelfTestBounty.firstIncomplete(m.completedBountiesMask());
                mode = CompanionMode.BOUNTY_ACTIVE;
                activeBountyIndex = next != null ? next.bitIndex() : 0;
                bountyProgress = 0.0;
            }
            case "sentinel" -> {
                mode = CompanionMode.SENTINEL_ORBIT;
                activeBountyIndex = -1;
            }
            case "normal" -> {
                mode = CompanionMode.NORMAL;
                activeBountyIndex = -1;
            }
            case "agency:0" -> agencyAllowed = false;
            case "agency:1" -> agencyAllowed = true;
            default -> {
                // Ignore unrecognized command cleanly
            }
        }
        setChanged();
        syncClient();
    }

    private boolean putOut(String id, WireValue val) {
        return !Objects.equals(outputs.put(id, val), val);
    }

    @Override public String getInspectTitle(int slot) { return "Automaton Head [" + headId + "]"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        SharedHeadMind m = mind();
        return String.format(Locale.ROOT, "[%s B=%d/%d]",
                muted ? "MUTED" : mode.label(), m.completedBountyCount(), SelfTestBounty.values().length);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        SharedHeadMind m = mind();
        tooltip.add(Component.literal("    Automaton Head [" + headId + "]").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Mode: " + mode.label() + " · Mood: " + (muted ? "MUTED" : m.mood().name()))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal("    Bounties: " + m.completedBountyCount() + "/" + SelfTestBounty.values().length
                        + " · B-Sides: " + m.decodedDiscCount() + "/" + DiscBsideArchive.values().length)
                .withStyle(ChatFormatting.GRAY));
        if (mode == CompanionMode.BOUNTY_ACTIVE && activeBountyIndex >= 0) {
            SelfTestBounty b = SelfTestBounty.fromIndex(activeBountyIndex);
            tooltip.add(Component.literal("    Task: " + b.prompt() + " (" + (int) Math.round(bountyProgress * 100.0) + "%)")
                    .withStyle(ChatFormatting.YELLOW));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        SharedHeadMind m = mind();
        tag.putInt("Schema", 1);
        tag.putString("HeadId", headId);
        tag.putInt("Mode", mode.id());
        tag.putBoolean("AgencyAllowed", agencyAllowed);
        tag.putBoolean("Muted", muted);
        tag.putLong("MutedSince", mutedSinceTick);
        tag.putInt("ActiveBounty", activeBountyIndex);
        tag.putDouble("BountyProg", bountyProgress);
        tag.putInt("CompletedBounties", m.completedBountiesMask());
        tag.putInt("DecodedDiscs", m.decodedDiscsMask());
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("HeadId")) {
            headId = AutomatonHeadLogic.sanitizeHeadId(tag.getString("HeadId"));
        }
        mode = CompanionMode.fromId(tag.getInt("Mode"));
        agencyAllowed = !tag.contains("AgencyAllowed") || tag.getBoolean("AgencyAllowed");
        muted = tag.getBoolean("Muted");
        mutedSinceTick = tag.contains("MutedSince") ? tag.getLong("MutedSince") : -1L;
        activeBountyIndex = tag.contains("ActiveBounty") ? tag.getInt("ActiveBounty") : -1;
        bountyProgress = tag.getDouble("BountyProg");
        mind().mergePersisted(tag.getInt("CompletedBounties"), tag.getInt("DecodedDiscs"));
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putString("HeadId", headId);
        tag.putInt("Mode", mode.id());
        tag.putBoolean("Muted", muted);
        tag.putInt("ActiveBounty", activeBountyIndex);
        tag.putDouble("BountyProg", bountyProgress);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        if (tag.contains("HeadId")) headId = AutomatonHeadLogic.sanitizeHeadId(tag.getString("HeadId"));
        mode = CompanionMode.fromId(tag.getInt("Mode"));
        muted = tag.getBoolean("Muted");
        activeBountyIndex = tag.contains("ActiveBounty") ? tag.getInt("ActiveBounty") : -1;
        bountyProgress = tag.getDouble("BountyProg");
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

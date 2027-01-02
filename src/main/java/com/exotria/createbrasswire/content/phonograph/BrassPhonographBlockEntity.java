package com.exotria.createbrasswire.content.phonograph;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.phonograph.PhonographLogic;
import com.exotria.createbrasswire.core.phonograph.PhonographLogic.PlaybackStep;
import com.exotria.createbrasswire.core.phonograph.VinylRecordData;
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
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Tier 2 {@code Brass Phonograph / Record Lathe} block entity.
 *
 * <p>Cuts up to 60s of smooth 4-channel analog curves onto {@link ResurfacedVinylDiscItem} at
 * 10 Hz (compacted strictly under 2 KB in {@code DataComponents}) and replays/scratches them at
 * 20 TPS, OR plays un-wiped Vanilla Music Discs with real audio, {@code TrackId}, rhythmic
 * {@code BeatEnvelope} on {@code Out_1}, and hidden Makers {@code SubCarrier}. Exposes standard
 * {@link IItemHandler} so Create Funnels, Hoppers, and Mechanical Arms automate disc swaps.
 */
public class BrassPhonographBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final int SCHEMA_VERSION = 1;
    private static final int CLIENT_SYNC_INTERVAL_TICKS = 4;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Play", 0.0),
            PortSpec.numberInput("Loop", 0.0),
            PortSpec.numberInput("Speed", 1.0),
            PortSpec.numberInput("Scrub", 0.0),
            PortSpec.numberInput("Record", 0.0),
            PortSpec.numberInput("In_1", 0.0),
            PortSpec.numberInput("In_2", 0.0),
            PortSpec.numberInput("In_3", 0.0),
            PortSpec.numberInput("In_4", 0.0),

            PortSpec.numberOutput("Out_1"),
            PortSpec.numberOutput("Out_2"),
            PortSpec.numberOutput("Out_3"),
            PortSpec.numberOutput("Out_4"),
            PortSpec.numberOutput("Progress"),
            PortSpec.numberOutput("Duration"),
            PortSpec.numberOutput("Playing"),
            PortSpec.numberOutput("Finished"),
            PortSpec.stringOutput("TrackId"),
            PortSpec.numberOutput("SubCarrier").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final ItemStackHandler discInventory = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return isAcceptableDisc(stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            onDiscChanged();
        }
    };

    // Runtime wired inputs
    private boolean playInput = false;
    private boolean loopInput = false;
    private double speedInput = 1.0;
    private boolean scrubWired = false;
    private double scrubInput = 0.0;
    private boolean recordInput = false;
    private final double[] liveInputs = new double[VinylRecordData.CHANNELS];

    // Playback & Lathe state
    private double progress = 0.0;
    private double durationSeconds = 0.0;
    private boolean playing = false;
    private boolean recording = false;
    private boolean finishedPulseHigh = false;
    private String activeTrackId = "";
    private int labelColorRgb = VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
    private boolean vanillaDiscLoaded = false;
    private boolean vanillaAudioStarted = false;

    private final List<double[]> recordingBuffer = new ArrayList<>();
    private int recordTickSubCounter = 0;
    private long lastClientSyncTick = Long.MIN_VALUE;
    private boolean chunkUnloaded = false;

    public BrassPhonographBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_PHONOGRAPH.get(), pos, state);
    }

    public IItemHandler getItemHandler() {
        return discInventory;
    }

    public ItemStack getDiscStack() {
        return discInventory.getStackInSlot(0);
    }

    public boolean hasDisc() {
        return !getDiscStack().isEmpty();
    }

    public int getLabelColorRgb() {
        return labelColorRgb;
    }

    public double getProgress() {
        return progress;
    }

    public boolean isPlaying() {
        return playing;
    }

    public boolean isRecording() {
        return recording;
    }

    public double getSpeedInput() {
        return speedInput;
    }

    public boolean isAcceptableDisc(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof ResurfacedVinylDiscItem) {
            return true;
        }
        if (level != null) {
            return JukeboxSong.fromStack(level.registryAccess(), stack).isPresent();
        }
        return false;
    }

    public ItemStack swapDisc(ItemStack incoming) {
        if (recording) {
            finishRecordingCommit();
        }
        stopVanillaJukeboxAudio();
        ItemStack prev = discInventory.getStackInSlot(0).copy();
        discInventory.setStackInSlot(0, incoming == null ? ItemStack.EMPTY : incoming);
        return prev;
    }

    private void onDiscChanged() {
        stopVanillaJukeboxAudio();
        recording = false;
        recordingBuffer.clear();
        recordTickSubCounter = 0;
        progress = 0.0;
        playing = false;
        finishedPulseHigh = false;
        refreshDiscMetadata();
        refreshOutputs(true);
        setChanged();
        syncClient();
    }

    private void refreshDiscMetadata() {
        ItemStack stack = getDiscStack();
        if (stack.isEmpty()) {
            vanillaDiscLoaded = false;
            durationSeconds = 0.0;
            activeTrackId = "";
            labelColorRgb = VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
            return;
        }
        if (stack.getItem() instanceof ResurfacedVinylDiscItem) {
            vanillaDiscLoaded = false;
            VinylRecordData data = ResurfacedVinylDiscItem.getRecordData(stack);
            durationSeconds = data.durationSeconds();
            activeTrackId = data.title().isEmpty() ? "resurfaced_vinyl" : data.title();
            labelColorRgb = data.labelColorRgb();
            return;
        }
        if (level != null) {
            Optional<Holder<JukeboxSong>> songOpt = JukeboxSong.fromStack(level.registryAccess(), stack);
            if (songOpt.isPresent()) {
                vanillaDiscLoaded = true;
                JukeboxSong song = songOpt.get().value();
                durationSeconds = Math.max(1.0, song.lengthInSeconds());
                String itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                activeTrackId = itemKey;
                labelColorRgb = PhonographLogic.labelColorForDiscId(itemKey);
                return;
            }
        }
        vanillaDiscLoaded = false;
        durationSeconds = 0.0;
        activeTrackId = "";
        labelColorRgb = VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
    }

    public void stopVanillaJukeboxAudio() {
        if (vanillaAudioStarted && level instanceof ServerLevel sl) {
            sl.levelEvent(null, LevelEvent.SOUND_STOP_JUKEBOX_SONG, worldPosition, 0);
        }
        vanillaAudioStarted = false;
    }

    private void startVanillaJukeboxAudioIfNeeded() {
        if (vanillaAudioStarted || !vanillaDiscLoaded || !(level instanceof ServerLevel sl)) {
            return;
        }
        Optional<Holder<JukeboxSong>> songOpt = JukeboxSong.fromStack(sl.registryAccess(), getDiscStack());
        if (songOpt.isPresent()) {
            int id = sl.registryAccess().registryOrThrow(Registries.JUKEBOX_SONG).getId(songOpt.get().value());
            if (id >= 0) {
                sl.levelEvent(null, LevelEvent.SOUND_PLAY_JUKEBOX_SONG, worldPosition, id);
                vanillaAudioStarted = true;
            }
        }
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        playInput = context.getInput("Play").asBoolean();
        loopInput = context.getInput("Loop").asBoolean();
        speedInput = PhonographLogic.sanitizeSpeed(context.getInput("Speed").asNumber());
        scrubWired = inputConnections.containsKey("Scrub") || constantOverrides.containsKey("Scrub");
        scrubInput = PhonographLogic.clampProgress(context.getInput("Scrub").asNumber());
        boolean nextRec = context.getInput("Record").asBoolean();
        for (int c = 0; c < VinylRecordData.CHANNELS; c++) {
            double v = context.getInput("In_" + (c + 1)).asNumber();
            liveInputs[c] = Double.isFinite(v) ? v : 0.0;
        }

        // Start/stop analog lathe recording on Resurfaced Vinyl Disc
        if (nextRec && !recordInput && canRecordOnCurrentDisc()) {
            beginRecording();
        } else if (!nextRec && recording) {
            finishRecordingCommit();
        }
        recordInput = nextRec;

        // Immediate positional scrub response even when idle
        if (!recording && scrubWired && hasDisc()) {
            progress = scrubInput;
            playing = false;
            stopVanillaJukeboxAudio();
            refreshOutputs(false);
            syncClientThrottled();
        }
        return false;
    }

    private boolean canRecordOnCurrentDisc() {
        return getDiscStack().getItem() instanceof ResurfacedVinylDiscItem;
    }

    private void beginRecording() {
        stopVanillaJukeboxAudio();
        recording = true;
        playing = false;
        finishedPulseHigh = false;
        recordingBuffer.clear();
        recordTickSubCounter = 0;
        progress = 0.0;
        syncClient();
    }

    private void finishRecordingCommit() {
        recording = false;
        ItemStack stack = getDiscStack();
        if (stack.getItem() instanceof ResurfacedVinylDiscItem && !recordingBuffer.isEmpty()) {
            VinylRecordData prev = ResurfacedVinylDiscItem.getRecordData(stack);
            String title = prev.title().isEmpty() ? "Analog Lathe Cut" : prev.title();
            VinylRecordData encoded = VinylRecordData.encodeFromRawFrames(
                    title, prev.labelColorRgb(), prev.sourceDiscId(), recordingBuffer);
            ResurfacedVinylDiscItem.setRecordData(stack, encoded);
            refreshDiscMetadata();
            progress = 0.0;
            finishedPulseHigh = true;
        }
        recordingBuffer.clear();
        recordTickSubCounter = 0;
        setChanged();
        refreshOutputs(true);
        syncClient();
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }

        // Clear 1-tick Finished pulse if previously high
        if (finishedPulseHigh) {
            finishedPulseHigh = false;
            if (!recording && !playing) {
                refreshOutputs(false);
            }
        }

        if (!hasDisc()) {
            return;
        }

        if (recording) {
            if (!recordInput || !canRecordOnCurrentDisc()) {
                finishRecordingCommit();
                return;
            }
            if (recordTickSubCounter % VinylRecordData.TICKS_PER_FRAME == 0) {
                recordingBuffer.add(new double[]{liveInputs[0], liveInputs[1], liveInputs[2], liveInputs[3]});
                progress = recordingBuffer.size() / (double) VinylRecordData.MAX_FRAMES;
                durationSeconds = recordingBuffer.size() / (double) VinylRecordData.SAMPLE_RATE_HZ;
                if (recordingBuffer.size() >= VinylRecordData.MAX_FRAMES) {
                    finishRecordingCommit();
                    return;
                }
            }
            recordTickSubCounter++;
            refreshOutputs(false);
            syncClientThrottled();
            return;
        }

        // Zero-cost idle exit when stopped & not scrubbing
        if (!playInput && !playing && !scrubWired) {
            return;
        }

        if (durationSeconds <= 1e-4) {
            if (playing) {
                playing = false;
                stopVanillaJukeboxAudio();
                refreshOutputs(false);
                syncClient();
            }
            return;
        }

        PlaybackStep step = PhonographLogic.stepPlayback(
                progress,
                durationSeconds,
                playInput,
                loopInput,
                speedInput,
                scrubWired,
                scrubInput
        );

        boolean wasPlaying = playing;
        progress = step.nextProgress();
        playing = step.playing();
        finishedPulseHigh = step.finishedPulse();

        if (vanillaDiscLoaded) {
            if (playing && !wasPlaying) {
                startVanillaJukeboxAudioIfNeeded();
            } else if (!playing && wasPlaying) {
                stopVanillaJukeboxAudio();
            } else if (step.finishedPulse() && loopInput) {
                stopVanillaJukeboxAudio();
                startVanillaJukeboxAudioIfNeeded();
            }
        }

        refreshOutputs(false);
        if (wasPlaying != playing || step.finishedPulse()) {
            setChanged();
            syncClient();
        } else if (playing) {
            syncClientThrottled();
        }
    }

    private void refreshOutputs(boolean forceNotify) {
        double[] chOut = new double[VinylRecordData.CHANNELS];
        double subCarrier = 0.0;
        double elapsedSec = progress * durationSeconds;

        ItemStack stack = getDiscStack();
        if (recording) {
            System.arraycopy(liveInputs, 0, chOut, 0, VinylRecordData.CHANNELS);
        } else if (stack.getItem() instanceof ResurfacedVinylDiscItem) {
            VinylRecordData data = ResurfacedVinylDiscItem.getRecordData(stack);
            if (!data.isBlank()) {
                chOut = data.sampleAtProgress(progress);
            }
        } else if (vanillaDiscLoaded && (playing || scrubWired)) {
            chOut[0] = PhonographLogic.beatEnvelope(activeTrackId, elapsedSec);
            subCarrier = PhonographLogic.subCarrierSignal(activeTrackId, elapsedSec);
        }

        boolean changed = false;
        for (int c = 0; c < VinylRecordData.CHANNELS; c++) {
            changed |= setOutput("Out_" + (c + 1), WireValue.ofNumber(chOut[c]));
        }
        changed |= setOutput("Progress", WireValue.ofNumber(progress));
        changed |= setOutput("Duration", WireValue.ofNumber(durationSeconds));
        changed |= setOutput("Playing", WireValue.ofBoolean(playing));
        changed |= setOutput("Finished", WireValue.ofBoolean(finishedPulseHigh));
        changed |= setOutput("TrackId", WireValue.ofString(activeTrackId));
        changed |= setOutput("SubCarrier", WireValue.ofNumber(subCarrier));

        if ((changed || forceNotify) && level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
        }
    }

    private boolean setOutput(String portId, WireValue value) {
        WireValue clean = value == null ? WireValue.ZERO : value;
        return !Objects.equals(outputs.put(portId, clean), clean);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            lastClientSyncTick = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void syncClientThrottled() {
        if (level != null && !level.isClientSide) {
            long now = level.getGameTime();
            if (lastClientSyncTick == Long.MIN_VALUE || now - lastClientSyncTick >= CLIENT_SYNC_INTERVAL_TICKS) {
                syncClient();
            }
        }
    }

    // ---- Lifecycle ----

    @Override
    public void onLoad() {
        super.onLoad();
        chunkUnloaded = false;
        refreshDiscMetadata();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                host.engine().registerNodeWithGrace(addr, this);
                host.engine().scheduleDirty(addr);
                refreshOutputs(true);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        stopVanillaJukeboxAudio();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        stopVanillaJukeboxAudio();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.setRemoved();
    }

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) return v;
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return cachedInputs.get(inputPortId);
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) cachedInputs.remove(inputPortId);
        else cachedInputs.put(inputPortId, value);
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return constantOverrides.get(inputPortId);
    }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        if (level instanceof ServerLevel sl) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
        }
        setChanged();
        syncClient();
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        WireConnection rem = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (rem != null) {
            setChanged();
            syncClient();
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            syncClient();
        }
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Brass Phonograph / Lathe";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (!hasDisc()) return "[Empty]";
        if (recording) return "[REC]";
        if (playing) return "[Playing]";
        return vanillaDiscLoaded ? "[Music Disc]" : "[Vinyl Ready]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Brass Phonograph / Lathe").withStyle(ChatFormatting.GOLD));
        if (!hasDisc()) {
            tooltip.add(Component.literal("    Platter: Empty").withStyle(ChatFormatting.GRAY));
        } else {
            String mode = recording ? "Recording" : (playing ? "Playing" : "Standby");
            ChatFormatting col = recording ? ChatFormatting.RED : (playing ? ChatFormatting.GREEN : ChatFormatting.AQUA);
            tooltip.add(Component.literal("    Disc: " + activeTrackId).withStyle(ChatFormatting.WHITE));
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                    "    %s · %.1f%% (%.1fs)", mode, progress * 100.0, durationSeconds)).withStyle(col));
        }
        return true;
    }

    // ---- Persistence & Sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("PhonoVer", SCHEMA_VERSION);
        tag.putDouble("Prog", progress);
        tag.putDouble("Dur", durationSeconds);
        tag.putDouble("Spd", speedInput);
        tag.putBoolean("Playing", playing);
        tag.putBoolean("PlayIn", playInput);
        tag.putBoolean("LoopIn", loopInput);
        tag.putInt("LabelCol", labelColorRgb);
        if (!activeTrackId.isEmpty()) {
            tag.putString("TrackId", activeTrackId);
        }
        if (hasDisc()) {
            tag.put("DiscInv", discInventory.serializeNBT(registries));
        }
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        if (!constantOverrides.isEmpty()) {
            tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        }
        if (!cachedInputs.isEmpty()) {
            tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        progress = PhonographLogic.clampProgress(tag.getDouble("Prog"));
        durationSeconds = Math.max(0.0, tag.getDouble("Dur"));
        speedInput = tag.contains("Spd") ? PhonographLogic.sanitizeSpeed(tag.getDouble("Spd")) : 1.0;
        playing = tag.getBoolean("Playing");
        playInput = tag.getBoolean("PlayIn");
        loopInput = tag.getBoolean("LoopIn");
        labelColorRgb = tag.contains("LabelCol") ? tag.getInt("LabelCol") : VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
        activeTrackId = tag.getString("TrackId");
        if (tag.contains("DiscInv", Tag.TAG_COMPOUND)) {
            discInventory.deserializeNBT(registries, tag.getCompound("DiscInv"));
        } else {
            discInventory.setStackInSlot(0, ItemStack.EMPTY);
        }
        inputConnections.clear();
        constantOverrides.clear();
        cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("Prog", progress);
        tag.putDouble("Spd", speedInput);
        tag.putBoolean("Playing", playing);
        tag.putBoolean("Rec", recording);
        tag.putInt("LabelCol", labelColorRgb);
        if (hasDisc()) {
            tag.put("DiscInv", discInventory.serializeNBT(registries));
        }
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        progress = PhonographLogic.clampProgress(tag.getDouble("Prog"));
        speedInput = tag.contains("Spd") ? PhonographLogic.sanitizeSpeed(tag.getDouble("Spd")) : 1.0;
        playing = tag.getBoolean("Playing");
        recording = tag.getBoolean("Rec");
        labelColorRgb = tag.contains("LabelCol") ? tag.getInt("LabelCol") : VinylRecordData.DEFAULT_LABEL_COLOR_RGB;
        if (tag.contains("DiscInv", Tag.TAG_COMPOUND)) {
            discInventory.deserializeNBT(registries, tag.getCompound("DiscInv"));
        } else {
            discInventory.setStackInSlot(0, ItemStack.EMPTY);
        }
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider registries) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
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
        if (changed) {
            setChanged();
            syncClient();
        }
    }
}

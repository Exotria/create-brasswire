package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.screen.ScreenSpanLayout;
import com.exotria.createbrasswire.core.screen.WireScreenBezel;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Event-driven, delta-synced {@link AbstractWireBlockEntity} for {@link WireScreenBlock}.
 *
 * <p>Supports progressive 16-channel wiring ({@code In_1..In_16}, auto-migrating legacy
 * {@code ValA..ValD}), Direct-Mount Auto-Bind (reads the mounted backing block's
 * {@link IWireNode} outputs with staggered polling strictly while unwired and mounted on a node),
 * multi-block auto-spanning with per-panel {@code MaxW × MaxH} caps, and rate-limited delta sync.
 */
public class WireScreenBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable, ISpannableScreen {

    public static final int SCHEMA_VERSION = 2;

    public static final List<PortSpec> DEFAULT_PORTS =
            WireScreenLayout.buildPorts(WireScreenLayout.ScreenConfig.DEFAULT, Set.of(), Set.of());
    public static final List<PortSpec> PORTS = DEFAULT_PORTS;

    private WireScreenLayout.ScreenConfig config = WireScreenLayout.ScreenConfig.DEFAULT;
    private List<PortSpec> cachedPorts = DEFAULT_PORTS;
    private WireScreenLayout.ScreenSnapshot snapshot = WireScreenLayout.ScreenSnapshot.EMPTY;

    // Multi-block auto-spanning state (solo 1x1 by default)
    private boolean spanSlave = false;
    private int spanWidth = 1;
    private int spanHeight = 1;
    private int spanTileCol = 0;
    private int spanTileRow = 0;
    private BlockPos spanMasterOffset = BlockPos.ZERO;
    private boolean userConfigured = false;

    private long lastScreenSyncTick = Long.MIN_VALUE;
    private boolean pendingDeferredSync = false;
    private transient com.exotria.createbrasswire.core.screen.WireScreenOscilloscope clientScopeBuffer;

    public WireScreenBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_SCREEN.get(), pos, state);
    }

    @Nullable
    public com.exotria.createbrasswire.core.screen.WireScreenOscilloscope sampleClientOscilloscope(long gameTime) {
        if (snapshot.resolvedMode() != WireScreenLayout.ScreenMode.OSCILLOSCOPE) {
            clientScopeBuffer = null;
            return null;
        }
        if (clientScopeBuffer == null) {
            clientScopeBuffer = new com.exotria.createbrasswire.core.screen.WireScreenOscilloscope();
        }
        clientScopeBuffer.syncArmNonce(config.scopeArmNonce(), config.scopeTriggerMode());
        clientScopeBuffer.sampleAtGameTick(
                gameTime,
                config.scopeTimebaseTicks(),
                snapshot.scopeSample(),
                config.scopeTriggerMode(),
                config.scopeTriggerThreshold()
        );
        return clientScopeBuffer;
    }

    public WireScreenLayout.ScreenConfig getConfig() { return config; }
    public WireScreenLayout.ScreenMode getMode() { return config.mode(); }
    public WireScreenLayout.PhosphorTheme getTheme() { return config.theme(); }
    public String getLabelA() { return config.channelLabel(1); }
    public String getLabelB() { return config.channelLabel(2); }
    public String getLabelC() { return config.channelLabel(3); }
    public String getLabelD() { return config.channelLabel(4); }
    public int getDecimals() { return config.decimals(); }
    public double getBarMin() { return config.barMin(); }
    public double getBarMax() { return config.barMax(); }
    public WireScreenLayout.ScreenSnapshot getSnapshot() { return snapshot; }

    public void configure(WireScreenLayout.ScreenConfig newConfig) {
        this.config = newConfig == null ? WireScreenLayout.ScreenConfig.DEFAULT : newConfig;
        this.customLabel = this.config.title();
        this.userConfigured = true;
        rebuildPorts();
        invalidateWireCapability();
        if (level instanceof ServerLevel sl) {
            refreshAutoBindSchedule();
            if (evaluateCurrentState(null, true)) {
                notifyOutputsChanged();
            }
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
        } else {
            markDirtyAndSchedule(0);
            syncScreenImmediate();
        }
    }

    /** Backwards-compatible 10-arg configuration overload. */
    public void configure(
            WireScreenLayout.ScreenMode newMode,
            WireScreenLayout.PhosphorTheme newTheme,
            String title,
            String newLabelA,
            String newLabelB,
            String newLabelC,
            String newLabelD,
            int newDecimals,
            double newBarMin,
            double newBarMax
    ) {
        List<String> labels = new ArrayList<>(config.channelLabels());
        labels.set(0, WireScreenLayout.sanitize(newLabelA, WireScreenLayout.MAX_CHAN_LABEL_LEN));
        labels.set(1, WireScreenLayout.sanitize(newLabelB, WireScreenLayout.MAX_CHAN_LABEL_LEN));
        labels.set(2, WireScreenLayout.sanitize(newLabelC, WireScreenLayout.MAX_CHAN_LABEL_LEN));
        labels.set(3, WireScreenLayout.sanitize(newLabelD, WireScreenLayout.MAX_CHAN_LABEL_LEN));
        configure(new WireScreenLayout.ScreenConfig(
                newMode == null ? WireScreenLayout.ScreenMode.SINGLE_VALUE : newMode,
                newTheme == null ? WireScreenLayout.PhosphorTheme.WHITE : newTheme,
                title,
                labels,
                newDecimals,
                newBarMin,
                newBarMax,
                config.autoBindMounted(),
                config.autoBindPortIds(),
                config.autoSpan(),
                config.maxSpanW(),
                config.maxSpanH(),
                config.scaleMode(),
                config.formatPattern(),
                config.quantizeStep(),
                config.syncIntervalTicks(),
                config.thresholdEnabled(),
                config.warnThreshold(),
                config.critThreshold(),
                config.thresholdInvert(),
                config.scopeTimebaseTicks(),
                config.scopeAutoRange(),
                config.scopeTriggerMode(),
                config.scopeTriggerThreshold(),
                config.scopeArmNonce()
        ));
    }

    private void rebuildPorts() {
        cachedPorts = WireScreenLayout.buildPorts(config, inputConnections.keySet(), constantOverrides.keySet());
    }

    @Override
    public List<PortSpec> getPorts() {
        return cachedPorts;
    }

    @Override
    public void setConstantOverride(String inputPortId, WireValue value) {
        String mapped = WireScreenLayout.migrateLegacyPortId(inputPortId);
        super.setConstantOverride(mapped, value);
        rebuildPorts();
        invalidateWireCapability();
    }

    @Override
    public void setConnection(String inputPortId, WireConnection connection) {
        String mapped = WireScreenLayout.migrateLegacyPortId(inputPortId);
        super.setConnection(mapped, connection);
    }

    @Override
    public boolean removeConnection(String inputPortId) {
        String mapped = WireScreenLayout.migrateLegacyPortId(inputPortId);
        return super.removeConnection(mapped);
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return evaluateCurrentState(context, false);
    }

    @Override
    public void onScheduledPoll(long gameTime) {
        if (spanSlave || !config.autoBindMounted() || !inputConnections.isEmpty()) {
            unregisterScheduledPoll();
            return;
        }
        if (evaluateCurrentState(null, false)) {
            notifyOutputsChanged();
        }
    }

    public void onBackingBlockNeighborChanged() {
        if (level instanceof ServerLevel) {
            refreshAutoBindSchedule();
            if (evaluateCurrentState(null, false)) {
                notifyOutputsChanged();
            }
        }
    }

    private boolean evaluateCurrentState(@Nullable WireEvaluationContext context, boolean forceSync) {
        if (spanSlave) {
            return false;
        }
        WireScreenLayout.ScreenSnapshot next;
        if (!inputConnections.isEmpty()) {
            next = computeWiredSnapshot(context);
        } else if (config.autoBindMounted() && level != null) {
            next = computeAutoBindSnapshot(level);
        } else {
            next = computeUnwiredSnapshot();
        }

        boolean alarmChanged = updateAnyAlarmOutput(next);

        if (forceSync) {
            this.snapshot = next;
            syncScreenImmediate();
        } else if (!next.visuallyEquals(this.snapshot)) {
            this.snapshot = next;
            setChanged();
            requestRateLimitedSync();
        }
        return alarmChanged;
    }

    private boolean updateAnyAlarmOutput(WireScreenLayout.ScreenSnapshot next) {
        boolean alarm = next.resolvedMode() == WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID
                && next.annunciator().anyAlarm();
        return setOutputValue("AnyAlarm", WireValue.ofNumber(alarm ? 1.0 : 0.0));
    }

    private WireScreenLayout.ScreenSnapshot computeWiredSnapshot(@Nullable WireEvaluationContext context) {
        WireValue[] vals = new WireValue[WireScreenLayout.MAX_INPUT_CHANNELS];
        boolean[] active = new boolean[WireScreenLayout.MAX_INPUT_CHANNELS];
        boolean anyUnloaded = context != null && context.hasAnyUnloadedInput();

        for (int ch = 1; ch <= WireScreenLayout.MAX_INPUT_CHANNELS; ch++) {
            String pid = WireScreenLayout.inputPortId(ch);
            if (context != null) {
                vals[ch - 1] = context.getInput(pid);
                active[ch - 1] = context.isConnected(pid);
            } else {
                WireValue c = cachedInputs.get(pid);
                if (c == null) {
                    c = constantOverrides.get(pid);
                }
                vals[ch - 1] = c == null ? WireValue.ZERO : c;
                active[ch - 1] = inputConnections.containsKey(pid);
            }
        }
        boolean textConn = context != null ? context.isConnected("Text") : inputConnections.containsKey("Text");
        WireValue textVal = context != null ? context.getInput("Text") : cachedInputs.getOrDefault("Text", WireValue.EMPTY_STRING);
        boolean colorConn = context != null ? context.isConnected("Color") : inputConnections.containsKey("Color");
        WireValue colorVal = context != null ? context.getInput("Color") : cachedInputs.getOrDefault("Color", WireValue.ZERO);
        boolean tMinConn = context != null ? context.isConnected("TargetMin") : inputConnections.containsKey("TargetMin");
        WireValue tMinVal = context != null ? context.getInput("TargetMin") : cachedInputs.getOrDefault("TargetMin", WireValue.ZERO);
        boolean tMaxConn = context != null ? context.isConnected("TargetMax") : inputConnections.containsKey("TargetMax");
        WireValue tMaxVal = context != null ? context.getInput("TargetMax") : cachedInputs.getOrDefault("TargetMax", WireValue.ZERO);
        boolean clarityConn = context != null ? context.isConnected("SignalClarity") : inputConnections.containsKey("SignalClarity");
        WireValue clarityVal = context != null ? context.getInput("SignalClarity") : cachedInputs.getOrDefault("SignalClarity", WireValue.ZERO);

        return WireScreenLayout.compute(
                config, vals, active, null, "", false, anyUnloaded,
                textVal, textConn, colorConn, colorVal,
                tMinConn, tMinVal, tMaxConn, tMaxVal, clarityConn, clarityVal
        );
    }

    private WireScreenLayout.ScreenSnapshot computeUnwiredSnapshot() {
        WireValue[] vals = new WireValue[WireScreenLayout.MAX_INPUT_CHANNELS];
        boolean[] active = new boolean[WireScreenLayout.MAX_INPUT_CHANNELS];
        for (int ch = 1; ch <= WireScreenLayout.MAX_INPUT_CHANNELS; ch++) {
            String pid = WireScreenLayout.inputPortId(ch);
            WireValue ov = constantOverrides.get(pid);
            vals[ch - 1] = ov == null ? WireValue.ZERO : ov;
            active[ch - 1] = ov != null;
        }
        WireValue textOv = constantOverrides.getOrDefault("Text", WireValue.EMPTY_STRING);
        WireValue colorOv = constantOverrides.getOrDefault("Color", WireValue.ZERO);
        return WireScreenLayout.compute(
                config, vals, active, null, "", false, false,
                textOv, constantOverrides.containsKey("Text"),
                constantOverrides.containsKey("Color"), colorOv
        );
    }

    private WireScreenLayout.ScreenSnapshot computeAutoBindSnapshot(Level lvl) {
        AutoBindTarget target = resolveAutoBindTarget(lvl);
        if (target == null) {
            boolean unloaded = isMasterBackingUnloaded(lvl);
            if (unloaded) {
                // Keep last-known values visible while dimmed & badged UNLOADED
                return new WireScreenLayout.ScreenSnapshot(
                        snapshot.header(),
                        snapshot.line1(),
                        snapshot.line2(),
                        snapshot.line3(),
                        snapshot.line4(),
                        snapshot.barFraction(),
                        snapshot.accentRgb(),
                        snapshot.resolvedMode(),
                        snapshot.autoBound(),
                        true,
                        snapshot.gridLines(),
                        snapshot.scopeSample(),
                        snapshot.manifestBoard(),
                        snapshot.primaryIconToken(),
                        snapshot.annunciator()
                );
            }
            return computeUnwiredSnapshot();
        }

        List<BoundOutput> outputs = new ArrayList<>(collectBoundOutputs(target.cap()));
        if (config.autoBindPortIds().isEmpty() && !outputs.isEmpty()) {
            if (config.mode() == WireScreenLayout.ScreenMode.OSCILLOSCOPE) {
                for (int i = 0; i < outputs.size(); i++) {
                    BoundOutput bo = outputs.get(i);
                    if ("Debug".equalsIgnoreCase(bo.spec().id())
                            && bo.spec().type() == com.exotria.createbrasswire.core.value.PortType.VECTOR) {
                        outputs.remove(i);
                        outputs.add(0, bo);
                        break;
                    }
                }
            } else if (config.mode() == WireScreenLayout.ScreenMode.MANIFEST_BOARD
                    || config.mode() == WireScreenLayout.ScreenMode.AUTO) {
                for (int i = 0; i < outputs.size(); i++) {
                    BoundOutput bo = outputs.get(i);
                    if ("Manifest".equalsIgnoreCase(bo.spec().id())
                            && bo.spec().type() == com.exotria.createbrasswire.core.value.PortType.STRING) {
                        outputs.remove(i);
                        outputs.add(0, bo);
                        break;
                    }
                }
            }
        }

        WireValue[] vals = new WireValue[WireScreenLayout.MAX_INPUT_CHANNELS];
        boolean[] active = new boolean[WireScreenLayout.MAX_INPUT_CHANNELS];
        String[] labels = new String[WireScreenLayout.MAX_INPUT_CHANNELS];
        boolean tMinConn = false;
        WireValue tMinVal = WireValue.ZERO;
        boolean tMaxConn = false;
        WireValue tMaxVal = WireValue.ZERO;
        boolean clarityConn = false;
        WireValue clarityVal = WireValue.ZERO;

        int count = Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, outputs.size());
        for (int i = 0; i < count; i++) {
            BoundOutput bo = outputs.get(i);
            WireValue outVal = bo.node().getOutputValue(bo.spec().id());
            vals[i] = outVal;
            active[i] = true;
            labels[i] = bo.spec().displayName();
        }
        for (BoundOutput bo : collectAllOutputPorts(target.cap())) {
            String id = bo.spec().id();
            if ("TargetMin".equalsIgnoreCase(id)) {
                tMinConn = true;
                tMinVal = bo.node().getOutputValue(id);
            } else if ("TargetMax".equalsIgnoreCase(id)) {
                tMaxConn = true;
                tMaxVal = bo.node().getOutputValue(id);
            } else if ("SignalClarity".equalsIgnoreCase(id)) {
                clarityConn = true;
                clarityVal = bo.node().getOutputValue(id);
            }
        }

        String header = target.cap().getInspectTitle(0);
        if (header == null || header.isBlank()) {
            header = target.state().getBlock().getName().getString();
        }

        return WireScreenLayout.compute(
                config, vals, active, labels, header, count > 0, false,
                WireValue.EMPTY_STRING, false, false, WireValue.ZERO,
                tMinConn, tMinVal, tMaxConn, tMaxVal, clarityConn, clarityVal
        );
    }

    // ---- Direct-Mount Auto-Bind resolution ----

    public static Direction getSupportDirection(BlockState state) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return Direction.DOWN;
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return Direction.DOWN;
        if (face == AttachFace.CEILING) return Direction.UP;
        return state.getValue(AbstractWireBlock.FACING).getOpposite();
    }

    private record AutoBindTarget(BlockPos pos, BlockState state, IWireNode cap) {}

    private record BoundOutput(WireNode node, PortSpec spec) {}

    private boolean isMasterBackingUnloaded(Level lvl) {
        BlockState st = getBlockState();
        BlockPos backing = worldPosition.relative(getSupportDirection(st));
        return !lvl.isLoaded(backing);
    }

    @Nullable
    private AutoBindTarget resolveAutoBindTarget(Level lvl) {
        BlockState st = getBlockState();
        if (!ScreenSpanManager.hasOrientationProps(st)) {
            return null;
        }
        Direction backDir = getSupportDirection(st);
        AutoBindTarget direct = probeAutoBindPos(lvl, worldPosition.relative(backDir), backDir.getOpposite());
        if (direct != null) {
            return direct;
        }
        if (spanWidth > 1 || spanHeight > 1) {
            ScreenSpanLayout.PlaneBasis basis = ScreenSpanLayout.PlaneBasis.forOrientation(
                    WireTouchscreenBlock.toMountFace(st.getValue(AbstractWireBlock.FACE)),
                    WireTouchscreenBlock.toMountFacing(st.getValue(AbstractWireBlock.FACING))
            );
            for (int r = 0; r < spanHeight; r++) {
                for (int c = 0; c < spanWidth; c++) {
                    if (c == spanTileCol && r == spanTileRow) {
                        continue;
                    }
                    int[] d = basis.offsetBlocks(c - spanTileCol, r - spanTileRow);
                    BlockPos tilePos = worldPosition.offset(d[0], d[1], d[2]);
                    AutoBindTarget found = probeAutoBindPos(lvl, tilePos.relative(backDir), backDir.getOpposite());
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private AutoBindTarget probeAutoBindPos(Level lvl, BlockPos backingPos, Direction sideFromScreen) {
        if (!lvl.isLoaded(backingPos)) {
            return null;
        }
        BlockEntity be = lvl.getBlockEntity(backingPos);
        if (be instanceof ISpannableScreen) {
            return null;
        }
        BlockState backingState = lvl.getBlockState(backingPos);
        if (backingState.isAir()) {
            return null;
        }
        IWireNode cap = BrasswireCapabilities.resolveAnySide(lvl, backingPos, sideFromScreen);
        if (cap == null || cap == this) {
            return null;
        }
        if (collectAllOutputPorts(cap).isEmpty()) {
            return null;
        }
        return new AutoBindTarget(backingPos, backingState, cap);
    }

    private static List<BoundOutput> collectAllOutputPorts(IWireNode cap) {
        List<BoundOutput> core = new ArrayList<>();
        List<BoundOutput> adv = new ArrayList<>();
        int slots = Math.min(9, cap.getSlotCount());
        for (int s = 0; s < slots; s++) {
            if (!cap.isSlotOccupied(s)) {
                continue;
            }
            WireNode node = cap.getNodeForSlot(s);
            if (node == null) {
                continue;
            }
            for (PortSpec spec : node.getPorts()) {
                if (spec.direction() != PortDirection.OUTPUT) {
                    continue;
                }
                if (spec.advanced()) {
                    adv.add(new BoundOutput(node, spec));
                } else {
                    core.add(new BoundOutput(node, spec));
                }
            }
        }
        core.addAll(adv);
        return core;
    }

    private List<BoundOutput> collectBoundOutputs(IWireNode cap) {
        List<BoundOutput> all = collectAllOutputPorts(cap);
        List<String> filter = config.autoBindPortIds();
        if (filter.isEmpty()) {
            return all.size() <= WireScreenLayout.MAX_INPUT_CHANNELS
                    ? all
                    : all.subList(0, WireScreenLayout.MAX_INPUT_CHANNELS);
        }
        List<BoundOutput> selected = new ArrayList<>(Math.min(filter.size(), WireScreenLayout.MAX_INPUT_CHANNELS));
        for (String wantId : filter) {
            for (BoundOutput bo : all) {
                if (bo.spec().id().equals(wantId)) {
                    selected.add(bo);
                    break;
                }
            }
            if (selected.size() >= WireScreenLayout.MAX_INPUT_CHANNELS) {
                break;
            }
        }
        return selected;
    }

    /** Returns discovered output port IDs on the backing {@link IWireNode} for the Config GUI. */
    public List<String> discoverBackingOutputPortIds() {
        if (level == null) {
            return List.of();
        }
        AutoBindTarget target = resolveAutoBindTarget(level);
        if (target == null) {
            return List.of();
        }
        List<BoundOutput> all = collectAllOutputPorts(target.cap());
        List<String> ids = new ArrayList<>(all.size());
        for (BoundOutput bo : all) {
            if (!ids.contains(bo.spec().id())) {
                ids.add(bo.spec().id());
            }
        }
        return ids;
    }

    private void refreshAutoBindSchedule() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (spanSlave || !config.autoBindMounted() || !inputConnections.isEmpty()) {
            unregisterScheduledPoll();
            return;
        }
        AutoBindTarget target = resolveAutoBindTarget(sl);
        if (target == null) {
            unregisterScheduledPoll();
            return;
        }
        int basePoll = Math.max(5, target.cap().passivePollIntervalTicks());
        int pollTicks = Math.max(effectiveMinSyncTicks(), basePoll);
        registerScheduledPoll(pollTicks);
    }

    private int effectiveMinSyncTicks() {
        int serverFloor = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.screenMinSyncIntervalTicks.get()
                : 4;
        return Math.max(serverFloor, config.syncIntervalTicks());
    }

    private void requestRateLimitedSync() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        int minInterval = effectiveMinSyncTicks();
        long now = sl.getGameTime();
        if (lastScreenSyncTick == Long.MIN_VALUE || now - lastScreenSyncTick >= minInterval) {
            pendingDeferredSync = false;
            lastScreenSyncTick = now;
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        } else if (!pendingDeferredSync) {
            pendingDeferredSync = true;
            LevelWireGraphHost.get(sl).scheduleDeferredScreenSync(worldPosition);
        }
    }

    /**
     * Called by {@link LevelWireGraphHost} only for screens with a pending deferred burst flush.
     *
     * @return {@code true} if the screen flushed (and should be removed from the pending set).
     */
    public boolean tryFlushDeferredSync(long now) {
        if (!pendingDeferredSync || level == null || level.isClientSide || isRemoved()) {
            pendingDeferredSync = false;
            return true;
        }
        int minInterval = effectiveMinSyncTicks();
        if (lastScreenSyncTick == Long.MIN_VALUE || now - lastScreenSyncTick >= minInterval) {
            pendingDeferredSync = false;
            lastScreenSyncTick = now;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            return true;
        }
        return false;
    }

    private void syncScreenImmediate() {
        pendingDeferredSync = false;
        setChanged();
        if (level != null && !level.isClientSide) {
            lastScreenSyncTick = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public Vec3 getWireAnchorLocal(int slot) {
        return getCenterAnchorLocal(getBlockState());
    }

    public static Vec3 getCenterAnchorLocal(BlockState state) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return new Vec3(0.5, 0.5, 0.5);
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return new Vec3(0.5, 0.08, 0.5);
        if (face == AttachFace.CEILING) return new Vec3(0.5, 0.92, 0.5);
        Direction facing = state.getValue(AbstractWireBlock.FACING);
        return switch (facing) {
            case NORTH -> new Vec3(0.5, 0.5, 0.92);
            case SOUTH -> new Vec3(0.5, 0.5, 0.08);
            case WEST -> new Vec3(0.92, 0.5, 0.5);
            default -> new Vec3(0.08, 0.5, 0.5);
        };
    }

    public static WireScreenBezel.Surface toBezelSurface(BlockState state) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return null;
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return WireScreenBezel.Surface.FLOOR;
        if (face == AttachFace.CEILING) return WireScreenBezel.Surface.CEILING;
        return switch (state.getValue(AbstractWireBlock.FACING)) {
            case NORTH -> WireScreenBezel.Surface.WALL_NORTH;
            case SOUTH -> WireScreenBezel.Surface.WALL_SOUTH;
            case WEST -> WireScreenBezel.Surface.WALL_WEST;
            default -> WireScreenBezel.Surface.WALL_EAST;
        };
    }

    public static Vec3d computeClosestBezelAnchor(
            BlockState state,
            Vec3d targetRelToScreen,
            List<Vec3d> existingAnchors
    ) {
        WireScreenBezel.Surface surface = toBezelSurface(state);
        if (surface == null) {
            Vec3 fallback = getCenterAnchorLocal(state);
            return new Vec3d(fallback.x, fallback.y, fallback.z);
        }
        return WireScreenBezel.closestBezelAnchor(surface, targetRelToScreen, existingAnchors);
    }

    @Override
    public Vec3d computeSmartEdgeAnchor(int slot, Vec3d targetRelToBlock, List<Vec3d> existingAnchors) {
        return computeClosestBezelAnchor(getBlockState(), targetRelToBlock, existingAnchors);
    }

    @Override
    public String getInspectTitle() {
        WireTouchscreenBlockEntity touchMaster = resolveTouchscreenMaster();
        if (touchMaster != null) {
            return "Linked to " + touchMaster.getInspectTitle();
        }
        WireScreenBlockEntity master = resolveScreenMaster();
        String modeName = master.config.mode() == WireScreenLayout.ScreenMode.AUTO
                ? "Auto (" + master.snapshot.resolvedMode().displayName() + ")"
                : master.config.mode().displayName();
        return master.customLabel.isEmpty()
                ? "Wire Screen [" + modeName + "]"
                : master.customLabel + " [" + modeName + "]";
    }

    @Override
    public String getExtraStatusBadge() {
        WireTouchscreenBlockEntity touchMaster = resolveTouchscreenMaster();
        if (touchMaster != null || spanSlave) {
            return "Linked " + spanWidth + "x" + spanHeight;
        }
        StringBuilder sb = new StringBuilder();
        if (spanWidth > 1 || spanHeight > 1) {
            sb.append(spanWidth).append('x').append(spanHeight);
        }
        if (snapshot.staleUnloaded()) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append("UNLOADED");
        } else if (snapshot.autoBound()) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append("AUTO");
        }
        if (pendingDeferredSync) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append("Throttled");
        }
        return sb.toString();
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        WireTouchscreenBlockEntity touchMaster = resolveTouchscreenMaster();
        if (touchMaster != null) {
            lines.add(Component.literal("Shared Touchscreen Canvas (" + spanWidth + "x" + spanHeight + ")")
                    .withStyle(ChatFormatting.GOLD));
            touchMaster.appendJadeSummary(lines, slot);
            return;
        }
        String spanSuffix = (spanWidth > 1 || spanHeight > 1) ? (" | " + spanWidth + "x" + spanHeight) : "";
        String autoSuffix = snapshot.staleUnloaded() ? " | UNLOADED" : (snapshot.autoBound() ? " | AUTO" : "");
        lines.add(Component.literal("Mode: " + snapshot.resolvedMode().displayName()
                        + " | Theme: " + config.theme().displayName() + spanSuffix + autoSuffix)
                .withStyle(snapshot.staleUnloaded() ? ChatFormatting.YELLOW : ChatFormatting.GOLD));
        if (!snapshot.line1().isEmpty()) {
            String prefix = snapshot.header().isEmpty() ? "Value" : snapshot.header();
            lines.add(Component.literal(prefix + ": " + snapshot.line1())
                    .withStyle(ChatFormatting.AQUA));
        }
    }

    // ---- Spanning (ISpannableScreen) ----

    @Nullable
    public WireTouchscreenBlockEntity resolveTouchscreenMaster() {
        if (!spanSlave || level == null) {
            return null;
        }
        BlockPos masterPos = ScreenSpanManager.resolveMasterPos(worldPosition, spanSlave, spanMasterOffset);
        if (!level.isLoaded(masterPos)) {
            return null;
        }
        return level.getBlockEntity(masterPos) instanceof WireTouchscreenBlockEntity touch ? touch : null;
    }

    public WireScreenBlockEntity resolveScreenMaster() {
        if (!spanSlave || level == null) {
            return this;
        }
        BlockPos masterPos = ScreenSpanManager.resolveMasterPos(worldPosition, spanSlave, spanMasterOffset);
        if (!level.isLoaded(masterPos)) {
            return this;
        }
        return level.getBlockEntity(masterPos) instanceof WireScreenBlockEntity screen ? screen : this;
    }

    @Override
    public boolean isTouchscreenPanel() {
        return false;
    }

    @Override
    public boolean isAutoSpanEnabled() {
        return config.autoSpan();
    }

    @Override
    public int getMaxSpanWidth() {
        return config.maxSpanW();
    }

    @Override
    public int getMaxSpanHeight() {
        return config.maxSpanH();
    }

    @Override
    public boolean isWiredForSpanning() {
        if (!inputConnections.isEmpty()) {
            return true;
        }
        if (level instanceof ServerLevel sl) {
            return LevelWireGraphHost.get(sl).engine()
                    .hasSubscribers(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
        }
        return false;
    }

    @Override
    public boolean isUserConfiguredForSpanning() {
        return userConfigured;
    }

    @Override
    public com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PlacementDepth getSpanDepth() {
        return com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PlacementDepth.BACK;
    }

    @Override
    public BlockState getSpanBlockState() {
        return getBlockState();
    }

    @Override
    public BlockPos getSpanBlockPos() {
        return worldPosition;
    }

    @Override
    public boolean isSpanSlave() {
        return spanSlave;
    }

    @Override
    public int getSpanWidth() {
        return spanWidth;
    }

    @Override
    public int getSpanHeight() {
        return spanHeight;
    }

    @Override
    public int getSpanTileCol() {
        return spanTileCol;
    }

    @Override
    public int getSpanTileRow() {
        return spanTileRow;
    }

    @Override
    public BlockPos getSpanMasterOffset() {
        return spanMasterOffset;
    }

    @Override
    public boolean applySpanState(boolean slave, int width, int height, int tileCol, int tileRow, BlockPos masterOffset) {
        BlockPos safeOff = (slave && masterOffset != null) ? masterOffset.immutable() : BlockPos.ZERO;
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        int safeC = Math.max(0, Math.min(safeW - 1, tileCol));
        int safeR = Math.max(0, Math.min(safeH - 1, tileRow));
        if (this.spanSlave == slave
                && this.spanWidth == safeW
                && this.spanHeight == safeH
                && this.spanTileCol == safeC
                && this.spanTileRow == safeR
                && this.spanMasterOffset.equals(safeOff)) {
            return false;
        }
        boolean spanChanged = (this.spanSlave != slave || this.spanWidth != safeW || this.spanHeight != safeH);
        this.spanSlave = slave;
        this.spanWidth = safeW;
        this.spanHeight = safeH;
        this.spanTileCol = safeC;
        this.spanTileRow = safeR;
        this.spanMasterOffset = safeOff;
        if (spanChanged && level instanceof ServerLevel) {
            refreshAutoBindSchedule();
            if (!slave && inputConnections.isEmpty() && config.autoBindMounted()) {
                evaluateCurrentState(null, true);
                return true;
            }
        }
        syncScreenImmediate();
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        rebuildPorts();
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
            refreshAutoBindSchedule();
            if (!spanSlave && inputConnections.isEmpty() && config.autoBindMounted()) {
                evaluateCurrentState(null, false);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.scheduleChunkUnloadNeighborSplit(sl, worldPosition, getBlockState());
        }
    }

    @Override
    protected void onConnectionsMutated() {
        rebuildPorts();
        invalidateWireCapability();
        if (level instanceof ServerLevel sl) {
            refreshAutoBindSchedule();
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
        }
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        super.transform(be, transform);
        this.spanSlave = false;
        this.spanWidth = 1;
        this.spanHeight = 1;
        this.spanTileCol = 0;
        this.spanTileRow = 0;
        this.spanMasterOffset = BlockPos.ZERO;
    }

    // ---- Create Clipboard ----

    @Override
    public String getClipboardKey() {
        return "create_brasswire_screen";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        writeConfigTag(tag, config);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("ScreenMode") && !tag.contains("ScreenVer")) {
            return false;
        }
        if (!simulate) {
            configure(readConfigTag(tag, tag.getString("Label")));
        }
        return true;
    }

    // ---- Legacy Port Migration ----

    public static <V> void migrateLegacyPortMap(Map<String, V> map) {
        if (map == null || map.isEmpty()) {
            return;
        }
        String[][] pairs = {{"ValA", "In_1"}, {"ValB", "In_2"}, {"ValC", "In_3"}, {"ValD", "In_4"}};
        boolean any = false;
        for (String[] p : pairs) {
            if (map.containsKey(p[0])) {
                any = true;
                break;
            }
        }
        if (!any) {
            return;
        }
        Map<String, V> copy = new LinkedHashMap<>();
        for (Map.Entry<String, V> e : map.entrySet()) {
            String mapped = WireScreenLayout.migrateLegacyPortId(e.getKey());
            copy.putIfAbsent(mapped, e.getValue());
        }
        map.clear();
        map.putAll(copy);
    }

    public static void migrateLegacyPortMaps(
            Map<String, WireConnection> conns,
            Map<String, WireValue> cached,
            Map<String, WireValue> consts
    ) {
        migrateLegacyPortMap(conns);
        migrateLegacyPortMap(cached);
        migrateLegacyPortMap(consts);
    }

    // ---- NBT Persistence & Compact Client Sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeConfigTag(tag, config);
        if (userConfigured) {
            tag.putBoolean("UserCfg", true);
        }
        ScreenSpanManager.writeSpanNbt(tag, spanSlave, spanWidth, spanHeight, spanTileCol, spanTileRow, spanMasterOffset);
        writeSnapshotTag(tag, snapshot);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        migrateLegacyPortMaps(inputConnections, cachedInputs, constantOverrides);
        config = readConfigTag(tag, customLabel);
        customLabel = config.title();
        userConfigured = tag.getBoolean("UserCfg");
        rebuildPorts();
        ScreenSpanManager.LoadedSpanState loadedSpan = ScreenSpanManager.readSpanNbt(tag);
        spanSlave = loadedSpan.slave();
        spanWidth = loadedSpan.width();
        spanHeight = loadedSpan.height();
        spanTileCol = loadedSpan.tileCol();
        spanTileRow = loadedSpan.tileRow();
        spanMasterOffset = loadedSpan.masterOffset();
        snapshot = readSnapshotTag(tag, config.theme().primaryRgb());
    }

    public static void writeConfigTag(CompoundTag tag, WireScreenLayout.ScreenConfig cfg) {
        if (cfg == null) {
            return;
        }
        tag.putInt("ScreenVer", SCHEMA_VERSION);
        tag.putString("ScreenMode", cfg.mode().serializedName());
        tag.putString("Theme", cfg.theme().serializedName());
        tag.putString("Label", cfg.title());
        tag.putString("LabelA", cfg.channelLabel(1));
        tag.putString("LabelB", cfg.channelLabel(2));
        tag.putString("LabelC", cfg.channelLabel(3));
        tag.putString("LabelD", cfg.channelLabel(4));

        ListTag extLabels = new ListTag();
        boolean anyExt = false;
        for (int ch = 1; ch <= WireScreenLayout.MAX_INPUT_CHANNELS; ch++) {
            String l = cfg.channelLabel(ch);
            if (ch > 4 && !l.isEmpty()) anyExt = true;
            extLabels.add(StringTag.valueOf(l));
        }
        if (anyExt) {
            tag.put("ChanLabels", extLabels);
        }

        tag.putInt("Decimals", cfg.decimals());
        tag.putDouble("BarMin", cfg.barMin());
        tag.putDouble("BarMax", cfg.barMax());
        tag.putBoolean("AutoBind", cfg.autoBindMounted());
        if (!cfg.autoBindPortIds().isEmpty()) {
            ListTag portList = new ListTag();
            for (String pid : cfg.autoBindPortIds()) {
                portList.add(StringTag.valueOf(pid));
            }
            tag.put("AutoBindPorts", portList);
        }
        tag.putBoolean("AutoSpan", cfg.autoSpan());
        tag.putInt("MaxSpanW", cfg.maxSpanW());
        tag.putInt("MaxSpanH", cfg.maxSpanH());
        tag.putString("ScaleMode", cfg.scaleMode().serializedName());
        if (!cfg.formatPattern().isEmpty()) {
            tag.putString("Fmt", cfg.formatPattern());
        }
        if (cfg.quantizeStep() > 0.0) {
            tag.putDouble("Quant", cfg.quantizeStep());
        }
        if (cfg.syncIntervalTicks() > 0) {
            tag.putInt("SyncTicks", cfg.syncIntervalTicks());
        }
        if (cfg.thresholdEnabled()) {
            tag.putBoolean("ThrOn", true);
            tag.putDouble("ThrWarn", cfg.warnThreshold());
            tag.putDouble("ThrCrit", cfg.critThreshold());
            tag.putBoolean("ThrInv", cfg.thresholdInvert());
        }
        if (cfg.scopeTimebaseTicks() != com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.DEFAULT_TIMEBASE_TICKS) {
            tag.putInt("ScopeTb", cfg.scopeTimebaseTicks());
        }
        if (!cfg.scopeAutoRange()) {
            tag.putBoolean("ScopeAuto", false);
        }
        if (cfg.scopeTriggerMode() != com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.TriggerMode.FREE_RUN) {
            tag.putInt("ScopeTrigMode", cfg.scopeTriggerMode().id());
            tag.putDouble("ScopeTrigLvl", cfg.scopeTriggerThreshold());
        }
        if (cfg.scopeArmNonce() > 0) {
            tag.putInt("ScopeArmNonce", cfg.scopeArmNonce());
        }
    }

    public static WireScreenLayout.ScreenConfig readConfigTag(CompoundTag tag, String fallbackTitle) {
        if (tag == null) {
            return WireScreenLayout.ScreenConfig.DEFAULT;
        }
        int ver = tag.getInt("ScreenVer");
        String title = tag.contains("Label") ? tag.getString("Label") : (fallbackTitle == null ? "" : fallbackTitle);
        WireScreenLayout.ScreenMode mode = WireScreenLayout.ScreenMode.byName(tag.getString("ScreenMode"));
        WireScreenLayout.PhosphorTheme theme = WireScreenLayout.PhosphorTheme.byName(tag.getString("Theme"));

        List<String> labels = new ArrayList<>(WireScreenLayout.MAX_INPUT_CHANNELS);
        labels.add(tag.contains("LabelA") ? tag.getString("LabelA") : "A");
        labels.add(tag.contains("LabelB") ? tag.getString("LabelB") : "B");
        labels.add(tag.contains("LabelC") ? tag.getString("LabelC") : "C");
        labels.add(tag.contains("LabelD") ? tag.getString("LabelD") : "D");
        for (int ch = 5; ch <= WireScreenLayout.MAX_INPUT_CHANNELS; ch++) {
            labels.add("");
        }
        if (ver >= 2 && tag.contains("ChanLabels", Tag.TAG_LIST)) {
            ListTag ext = tag.getList("ChanLabels", Tag.TAG_STRING);
            for (int i = 0; i < Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, ext.size()); i++) {
                labels.set(i, ext.getString(i));
            }
        }

        int decimals = tag.contains("Decimals") ? tag.getInt("Decimals") : 2;
        double barMin = tag.contains("BarMin") ? tag.getDouble("BarMin") : 0.0;
        double barMax = tag.contains("BarMax") ? tag.getDouble("BarMax") : 100.0;

        boolean autoBind = ver >= 2 ? (!tag.contains("AutoBind") || tag.getBoolean("AutoBind")) : false;
        List<String> autoBindPorts = new ArrayList<>();
        if (ver >= 2 && tag.contains("AutoBindPorts", Tag.TAG_LIST)) {
            ListTag pl = tag.getList("AutoBindPorts", Tag.TAG_STRING);
            for (int i = 0; i < Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, pl.size()); i++) {
                autoBindPorts.add(pl.getString(i));
            }
        }
        boolean autoSpan = !tag.contains("AutoSpan") || tag.getBoolean("AutoSpan");
        int maxSpanW = tag.contains("MaxSpanW") ? tag.getInt("MaxSpanW") : ScreenSpanLayout.MAX_SPAN_WIDTH;
        int maxSpanH = tag.contains("MaxSpanH") ? tag.getInt("MaxSpanH") : ScreenSpanLayout.MAX_SPAN_HEIGHT;
        WireScreenLayout.DisplayScaleMode scaleMode = WireScreenLayout.DisplayScaleMode.byName(tag.getString("ScaleMode"));
        String fmt = tag.getString("Fmt");
        double quant = tag.contains("Quant") ? tag.getDouble("Quant") : 0.0;
        int syncTicks = tag.contains("SyncTicks") ? tag.getInt("SyncTicks") : 0;
        boolean thrOn = tag.getBoolean("ThrOn");
        double thrWarn = tag.contains("ThrWarn") ? tag.getDouble("ThrWarn") : 75.0;
        double thrCrit = tag.contains("ThrCrit") ? tag.getDouble("ThrCrit") : 90.0;
        boolean thrInv = tag.getBoolean("ThrInv");
        int scopeTb = tag.contains("ScopeTb")
                ? tag.getInt("ScopeTb")
                : com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.DEFAULT_TIMEBASE_TICKS;
        boolean scopeAuto = !tag.contains("ScopeAuto") || tag.getBoolean("ScopeAuto");
        var scopeTrigMode = tag.contains("ScopeTrigMode")
                ? com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.TriggerMode.byId(tag.getInt("ScopeTrigMode"))
                : com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.TriggerMode.FREE_RUN;
        double scopeTrigLvl = tag.contains("ScopeTrigLvl") ? tag.getDouble("ScopeTrigLvl") : 0.5;
        int scopeArmNonce = tag.contains("ScopeArmNonce") ? tag.getInt("ScopeArmNonce") : 0;

        return new WireScreenLayout.ScreenConfig(
                mode, theme, title, labels, decimals, barMin, barMax,
                autoBind, autoBindPorts, autoSpan, maxSpanW, maxSpanH,
                scaleMode, fmt, quant, syncTicks, thrOn, thrWarn, thrCrit, thrInv,
                scopeTb, scopeAuto, scopeTrigMode, scopeTrigLvl, scopeArmNonce
        );
    }

    public static void writeSnapshotTag(CompoundTag parent, WireScreenLayout.ScreenSnapshot snap) {
        if (snap == null) return;
        CompoundTag st = new CompoundTag();
        st.putString("H", snap.header());
        st.putString("L1", snap.line1());
        if (!snap.line2().isEmpty()) st.putString("L2", snap.line2());
        if (!snap.line3().isEmpty()) st.putString("L3", snap.line3());
        if (!snap.line4().isEmpty()) st.putString("L4", snap.line4());
        st.putDouble("Bar", snap.barFraction());
        st.putInt("Rgb", snap.accentRgb());
        if (snap.resolvedMode() != WireScreenLayout.ScreenMode.SINGLE_VALUE) {
            st.putString("RM", snap.resolvedMode().serializedName());
        }
        if (snap.autoBound()) {
            st.putBoolean("AB", true);
        }
        if (snap.staleUnloaded()) {
            st.putBoolean("UL", true);
        }
        if (!snap.gridLines().isEmpty()) {
            ListTag gl = new ListTag();
            for (String line : snap.gridLines()) {
                gl.add(StringTag.valueOf(line));
            }
            st.put("GL", gl);
        }
        if (!snap.primaryIconToken().isEmpty()) {
            st.putString("Icon", snap.primaryIconToken());
        }
        if (snap.resolvedMode() == WireScreenLayout.ScreenMode.OSCILLOSCOPE) {
            com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.ScopeSample sc = snap.scopeSample();
            CompoundTag scTag = new CompoundTag();
            scTag.putInt("N", sc.channelCount());
            scTag.putDouble("V1", sc.ch1());
            scTag.putDouble("V2", sc.ch2());
            scTag.putDouble("V3", sc.ch3());
            scTag.putString("L1", sc.label1());
            scTag.putString("L2", sc.label2());
            scTag.putString("L3", sc.label3());
            if (sc.hasTargetBand()) {
                scTag.putBoolean("TB", true);
                scTag.putDouble("TMin", sc.targetMin());
                scTag.putDouble("TMax", sc.targetMax());
            }
            if (sc.hasClarity()) {
                scTag.putBoolean("HC", true);
                scTag.putDouble("Cl", sc.signalClarity());
            }
            st.put("Scope", scTag);
        }
        if (snap.resolvedMode() == WireScreenLayout.ScreenMode.MANIFEST_BOARD && !snap.manifestBoard().isEmpty()) {
            com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestBoardSnapshot mb = snap.manifestBoard();
            CompoundTag mbTag = new CompoundTag();
            mbTag.putInt("Comp", mb.completedRows());
            mbTag.putInt("Tot", mb.totalRows());
            mbTag.putDouble("Prog", mb.overallProgress());
            mbTag.putBoolean("Done", mb.allComplete());
            ListTag rowsTag = new ListTag();
            for (com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestRowEntry row : mb.rows()) {
                CompoundTag rt = new CompoundTag();
                String prefix = row.spec().isTag() ? "#" : "";
                rt.putString("S", prefix + row.spec().id());
                rt.putLong("K", row.inStock());
                rt.putInt("T", row.targetCount());
                if (row.craftable()) rt.putBoolean("C", true);
                if (row.crafting()) rt.putBoolean("G", true);
                rowsTag.add(rt);
            }
            mbTag.put("Rows", rowsTag);
            st.put("Man", mbTag);
        }
        if (snap.resolvedMode() == WireScreenLayout.ScreenMode.ANNUNCIATOR_GRID && !snap.annunciator().isEmpty()) {
            com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.AnnunciatorSnapshot ann = snap.annunciator();
            CompoundTag annTag = new CompoundTag();
            annTag.putInt("N", ann.totalTiles());
            if (ann.bitmaskMode()) annTag.putBoolean("BM", true);
            annTag.putInt("Mask", ann.rawBitmask());
            ListTag tilesTag = new ListTag();
            for (com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.AnnunciatorTile tile : ann.tiles()) {
                CompoundTag tt = new CompoundTag();
                tt.putString("L", tile.label());
                if (tile.active()) tt.putBoolean("A", true);
                tilesTag.add(tt);
            }
            annTag.put("Tiles", tilesTag);
            st.put("Ann", annTag);
        }
        parent.put("Snap", st);
    }

    public static WireScreenLayout.ScreenSnapshot readSnapshotTag(CompoundTag parent, int fallbackRgb) {
        if (!parent.contains("Snap", CompoundTag.TAG_COMPOUND)) {
            return new WireScreenLayout.ScreenSnapshot("", "0", "", "", "", 0.0, fallbackRgb);
        }
        CompoundTag st = parent.getCompound("Snap");
        WireScreenLayout.ScreenMode rm = WireScreenLayout.ScreenMode.byName(st.getString("RM"));
        boolean ab = st.getBoolean("AB");
        boolean ul = st.getBoolean("UL");
        List<String> grid = List.of();
        if (st.contains("GL", Tag.TAG_LIST)) {
            ListTag gl = st.getList("GL", Tag.TAG_STRING);
            List<String> tmp = new ArrayList<>(Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, gl.size()));
            for (int i = 0; i < Math.min(WireScreenLayout.MAX_INPUT_CHANNELS, gl.size()); i++) {
                tmp.add(gl.getString(i));
            }
            grid = tmp;
        }
        String iconTok = st.getString("Icon");

        com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.ScopeSample scopeSample =
                com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.ScopeSample.EMPTY;
        if (st.contains("Scope", Tag.TAG_COMPOUND)) {
            CompoundTag scTag = st.getCompound("Scope");
            scopeSample = new com.exotria.createbrasswire.core.screen.WireScreenOscilloscope.ScopeSample(
                    scTag.contains("N") ? scTag.getInt("N") : 1,
                    scTag.getDouble("V1"),
                    scTag.getDouble("V2"),
                    scTag.getDouble("V3"),
                    scTag.getString("L1"),
                    scTag.getString("L2"),
                    scTag.getString("L3"),
                    scTag.getBoolean("TB"),
                    scTag.getDouble("TMin"),
                    scTag.getDouble("TMax"),
                    scTag.getBoolean("HC"),
                    scTag.getDouble("Cl")
            );
        }

        com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestBoardSnapshot manifestBoard =
                com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestBoardSnapshot.EMPTY;
        if (st.contains("Man", Tag.TAG_COMPOUND)) {
            CompoundTag mbTag = st.getCompound("Man");
            List<com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestRowEntry> rows = new ArrayList<>();
            if (mbTag.contains("Rows", Tag.TAG_LIST)) {
                ListTag rowsTag = mbTag.getList("Rows", Tag.TAG_COMPOUND);
                for (int i = 0; i < Math.min(com.exotria.createbrasswire.core.logistics.CompiledManifestData.MAX_ROWS, rowsTag.size()); i++) {
                    CompoundTag rt = rowsTag.getCompound(i);
                    com.exotria.createbrasswire.core.value.MatchSpec spec =
                            com.exotria.createbrasswire.core.value.MatchSpec.parse(rt.getString("S"));
                    if (!spec.isEmpty()) {
                        rows.add(new com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestRowEntry(
                                spec, rt.getLong("K"), rt.contains("T") ? rt.getInt("T") : 1,
                                rt.getBoolean("C"), rt.getBoolean("G")
                        ));
                    }
                }
            }
            manifestBoard = new com.exotria.createbrasswire.core.screen.WireScreenManifestBoard.ManifestBoardSnapshot(
                    rows,
                    mbTag.getInt("Comp"),
                    mbTag.contains("Tot") ? mbTag.getInt("Tot") : rows.size(),
                    mbTag.getDouble("Prog"),
                    mbTag.getBoolean("Done")
            );
        }

        com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.AnnunciatorSnapshot annunciator =
                com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.AnnunciatorSnapshot.EMPTY;
        if (st.contains("Ann", Tag.TAG_COMPOUND)) {
            CompoundTag annTag = st.getCompound("Ann");
            List<com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.AnnunciatorTile> tiles = new ArrayList<>();
            int activeTiles = 0;
            if (annTag.contains("Tiles", Tag.TAG_LIST)) {
                ListTag tilesTag = annTag.getList("Tiles", Tag.TAG_COMPOUND);
                for (int i = 0; i < Math.min(com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.MAX_TILES, tilesTag.size()); i++) {
                    CompoundTag tt = tilesTag.getCompound(i);
                    boolean active = tt.getBoolean("A");
                    if (active) activeTiles++;
                    tiles.add(new com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.AnnunciatorTile(
                            i + 1, tt.getString("L"), active
                    ));
                }
            }
            int totalTiles = annTag.contains("N")
                    ? annTag.getInt("N")
                    : Math.max(com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.MIN_TILES, tiles.size());
            annunciator = new com.exotria.createbrasswire.core.screen.WireScreenAnnunciator.AnnunciatorSnapshot(
                    tiles, activeTiles, totalTiles, annTag.getBoolean("BM"), annTag.getInt("Mask")
            );
        }

        return new WireScreenLayout.ScreenSnapshot(
                st.getString("H"),
                st.getString("L1"),
                st.getString("L2"),
                st.getString("L3"),
                st.getString("L4"),
                st.getDouble("Bar"),
                st.contains("Rgb") ? (st.getInt("Rgb") & 0xFFFFFF) : fallbackRgb,
                rm,
                ab,
                ul,
                grid,
                scopeSample,
                manifestBoard,
                iconTok,
                annunciator
        );
    }
}

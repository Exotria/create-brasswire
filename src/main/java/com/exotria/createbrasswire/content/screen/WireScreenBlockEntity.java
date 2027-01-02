package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Event-driven, delta-synced {@link AbstractWireBlockEntity} for {@link WireScreenBlock}.
 *
 * <p>Pre-formats and caches a compact {@link WireScreenLayout.ScreenSnapshot} strictly on graph
 * evaluation, rate-limits client sync packets to {@code screenMinSyncIntervalTicks} (default 5 Hz),
 * and defers rapid bursts via {@link LevelWireGraphHost#scheduleDeferredScreenSync(BlockPos)} so
 * idle screens consume zero server ticks and client rendering performs zero per-frame formatting.
 */
public class WireScreenBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable, ISpannableScreen {

    public static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("ValA"),
            PortSpec.anyInput("ValB"),
            PortSpec.anyInput("ValC"),
            PortSpec.anyInput("ValD"),
            PortSpec.stringInput("Text"),
            PortSpec.numberInput("Color", WireScreenLayout.PhosphorTheme.WHITE.primaryRgb())
    );

    private WireScreenLayout.ScreenMode mode = WireScreenLayout.ScreenMode.SINGLE_VALUE;
    private WireScreenLayout.PhosphorTheme theme = WireScreenLayout.PhosphorTheme.WHITE;
    private String labelA = "A";
    private String labelB = "B";
    private String labelC = "C";
    private String labelD = "D";
    private int decimals = 2;
    private double barMin = 0.0;
    private double barMax = 100.0;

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

    public WireScreenBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_SCREEN.get(), pos, state);
    }

    public WireScreenLayout.ScreenMode getMode() { return mode; }
    public WireScreenLayout.PhosphorTheme getTheme() { return theme; }
    public String getLabelA() { return labelA; }
    public String getLabelB() { return labelB; }
    public String getLabelC() { return labelC; }
    public String getLabelD() { return labelD; }
    public int getDecimals() { return decimals; }
    public double getBarMin() { return barMin; }
    public double getBarMax() { return barMax; }
    public WireScreenLayout.ScreenSnapshot getSnapshot() { return snapshot; }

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
        this.mode = newMode == null ? WireScreenLayout.ScreenMode.SINGLE_VALUE : newMode;
        this.theme = newTheme == null ? WireScreenLayout.PhosphorTheme.WHITE : newTheme;
        this.customLabel = WireScreenLayout.sanitize(title, WireScreenLayout.MAX_LABEL_LEN);
        this.labelA = WireScreenLayout.sanitize(newLabelA, 12);
        this.labelB = WireScreenLayout.sanitize(newLabelB, 12);
        this.labelC = WireScreenLayout.sanitize(newLabelC, 12);
        this.labelD = WireScreenLayout.sanitize(newLabelD, 12);
        this.decimals = Math.max(0, Math.min(4, newDecimals));
        this.barMin = Double.isFinite(newBarMin) ? newBarMin : 0.0;
        this.barMax = Double.isFinite(newBarMax) ? newBarMax : 100.0;
        this.userConfigured = true;
        markDirtyAndSchedule(0);
        syncScreenImmediate();
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        WireScreenLayout.ScreenSnapshot next = WireScreenLayout.compute(
                mode,
                theme,
                customLabel,
                labelA,
                labelB,
                labelC,
                labelD,
                decimals,
                barMin,
                barMax,
                context.getInput("ValA"),
                context.getInput("ValB"),
                context.getInput("ValC"),
                context.getInput("ValD"),
                context.getInput("Text"),
                context.isConnected("Text"),
                context.isConnected("Color"),
                context.getInput("Color")
        );
        if (!next.visuallyEquals(this.snapshot)) {
            this.snapshot = next;
            setChanged();
            requestRateLimitedSync();
        }
        return false; // Sink node — never propagates downstream
    }

    private void requestRateLimitedSync() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        int minInterval = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.screenMinSyncIntervalTicks.get()
                : 4;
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
        int minInterval = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.screenMinSyncIntervalTicks.get()
                : 4;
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

    public static com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface toBezelSurface(BlockState state) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return null;
        }
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (face == AttachFace.FLOOR) return com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface.FLOOR;
        if (face == AttachFace.CEILING) return com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface.CEILING;
        return switch (state.getValue(AbstractWireBlock.FACING)) {
            case NORTH -> com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface.WALL_NORTH;
            case SOUTH -> com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface.WALL_SOUTH;
            case WEST -> com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface.WALL_WEST;
            default -> com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface.WALL_EAST;
        };
    }

    /**
     * Computes the block-local {@code [0, 1]^3} anchor on the closest unoccupied point of this
     * screen's 1px brass bezel perimeter to {@code targetRelToScreen} (measured from this block's origin).
     */
    public static com.exotria.createbrasswire.core.value.Vec3d computeClosestBezelAnchor(
            BlockState state,
            com.exotria.createbrasswire.core.value.Vec3d targetRelToScreen,
            List<com.exotria.createbrasswire.core.value.Vec3d> existingAnchors
    ) {
        com.exotria.createbrasswire.core.screen.WireScreenBezel.Surface surface = toBezelSurface(state);
        if (surface == null) {
            Vec3 fallback = getCenterAnchorLocal(state);
            return new com.exotria.createbrasswire.core.value.Vec3d(fallback.x, fallback.y, fallback.z);
        }
        return com.exotria.createbrasswire.core.screen.WireScreenBezel.closestBezelAnchor(
                surface, targetRelToScreen, existingAnchors);
    }

    @Override
    public com.exotria.createbrasswire.core.value.Vec3d computeSmartEdgeAnchor(
            int slot,
            com.exotria.createbrasswire.core.value.Vec3d targetRelToBlock,
            List<com.exotria.createbrasswire.core.value.Vec3d> existingAnchors
    ) {
        return computeClosestBezelAnchor(getBlockState(), targetRelToBlock, existingAnchors);
    }

    @Override
    public String getInspectTitle() {
        WireTouchscreenBlockEntity touchMaster = resolveTouchscreenMaster();
        if (touchMaster != null) {
            return "Linked to " + touchMaster.getInspectTitle();
        }
        WireScreenBlockEntity master = resolveScreenMaster();
        String base = master.customLabel.isEmpty()
                ? "Wire Screen [" + master.mode.displayName() + "]"
                : master.customLabel + " [" + master.mode.displayName() + "]";
        return base;
    }

    @Override
    public String getExtraStatusBadge() {
        WireTouchscreenBlockEntity touchMaster = resolveTouchscreenMaster();
        if (touchMaster != null) {
            return "Linked " + spanWidth + "x" + spanHeight;
        }
        if (spanSlave) {
            return "Linked " + spanWidth + "x" + spanHeight;
        }
        if (spanWidth > 1 || spanHeight > 1) {
            return pendingDeferredSync ? (spanWidth + "x" + spanHeight + " · Throttled") : (spanWidth + "x" + spanHeight);
        }
        return pendingDeferredSync ? "Sync Throttled" : "";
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
        lines.add(Component.literal("Mode: " + mode.displayName() + " | Theme: " + theme.displayName() + spanSuffix)
                .withStyle(ChatFormatting.GOLD));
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
        return true;
    }

    @Override
    public boolean isWiredForSpanning() {
        if (!inputConnections.isEmpty()) {
            return true;
        }
        if (level instanceof ServerLevel sl) {
            return LevelWireGraphHost.get(sl).engine()
                    .hasSubscribers(com.exotria.createbrasswire.core.port.NodeAddr.of(
                            com.exotria.createbrasswire.world.PosUtil.toGrid(worldPosition), 0));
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
        this.spanSlave = slave;
        this.spanWidth = safeW;
        this.spanHeight = safeH;
        this.spanTileCol = safeC;
        this.spanTileRow = safeR;
        this.spanMasterOffset = safeOff;
        syncScreenImmediate();
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
        }
    }

    @Override
    protected void onConnectionsMutated() {
        if (level instanceof ServerLevel sl) {
            ScreenSpanManager.recomputeCluster(sl, worldPosition);
        }
    }

    @Override
    public void transform(net.minecraft.world.level.block.entity.BlockEntity be, com.simibubi.create.content.contraptions.StructureTransform transform) {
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
        tag.putString("ScreenMode", mode.serializedName());
        tag.putString("Theme", theme.serializedName());
        tag.putString("Label", customLabel);
        tag.putString("LabelA", labelA);
        tag.putString("LabelB", labelB);
        tag.putString("LabelC", labelC);
        tag.putString("LabelD", labelD);
        tag.putInt("Decimals", decimals);
        tag.putDouble("BarMin", barMin);
        tag.putDouble("BarMax", barMax);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("ScreenMode")) {
            return false;
        }
        if (!simulate) {
            configure(
                    WireScreenLayout.ScreenMode.byName(tag.getString("ScreenMode")),
                    WireScreenLayout.PhosphorTheme.byName(tag.getString("Theme")),
                    tag.getString("Label"),
                    tag.getString("LabelA"),
                    tag.getString("LabelB"),
                    tag.getString("LabelC"),
                    tag.getString("LabelD"),
                    tag.contains("Decimals") ? tag.getInt("Decimals") : 2,
                    tag.contains("BarMin") ? tag.getDouble("BarMin") : 0.0,
                    tag.contains("BarMax") ? tag.getDouble("BarMax") : 100.0
            );
        }
        return true;
    }

    // ---- NBT Persistence & Compact Client Sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("ScreenMode", mode.serializedName());
        tag.putString("Theme", theme.serializedName());
        tag.putString("LabelA", labelA);
        tag.putString("LabelB", labelB);
        tag.putString("LabelC", labelC);
        tag.putString("LabelD", labelD);
        tag.putInt("Decimals", decimals);
        tag.putDouble("BarMin", barMin);
        tag.putDouble("BarMax", barMax);
        if (userConfigured) {
            tag.putBoolean("UserCfg", true);
        }
        ScreenSpanManager.writeSpanNbt(tag, spanSlave, spanWidth, spanHeight, spanTileCol, spanTileRow, spanMasterOffset);
        writeSnapshotTag(tag, snapshot);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mode = WireScreenLayout.ScreenMode.byName(tag.getString("ScreenMode"));
        theme = WireScreenLayout.PhosphorTheme.byName(tag.getString("Theme"));
        labelA = tag.contains("LabelA") ? WireScreenLayout.sanitize(tag.getString("LabelA"), 12) : "A";
        labelB = tag.contains("LabelB") ? WireScreenLayout.sanitize(tag.getString("LabelB"), 12) : "B";
        labelC = tag.contains("LabelC") ? WireScreenLayout.sanitize(tag.getString("LabelC"), 12) : "C";
        labelD = tag.contains("LabelD") ? WireScreenLayout.sanitize(tag.getString("LabelD"), 12) : "D";
        decimals = tag.contains("Decimals") ? Math.max(0, Math.min(4, tag.getInt("Decimals"))) : 2;
        barMin = tag.contains("BarMin") ? tag.getDouble("BarMin") : 0.0;
        barMax = tag.contains("BarMax") ? tag.getDouble("BarMax") : 100.0;
        userConfigured = tag.getBoolean("UserCfg");
        ScreenSpanManager.LoadedSpanState loadedSpan = ScreenSpanManager.readSpanNbt(tag);
        spanSlave = loadedSpan.slave();
        spanWidth = loadedSpan.width();
        spanHeight = loadedSpan.height();
        spanTileCol = loadedSpan.tileCol();
        spanTileRow = loadedSpan.tileRow();
        spanMasterOffset = loadedSpan.masterOffset();
        snapshot = readSnapshotTag(tag, theme.primaryRgb());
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
        parent.put("Snap", st);
    }

    public static WireScreenLayout.ScreenSnapshot readSnapshotTag(CompoundTag parent, int fallbackRgb) {
        if (!parent.contains("Snap", CompoundTag.TAG_COMPOUND)) {
            return new WireScreenLayout.ScreenSnapshot("", "0", "", "", "", 0.0, fallbackRgb);
        }
        CompoundTag st = parent.getCompound("Snap");
        return new WireScreenLayout.ScreenSnapshot(
                st.getString("H"),
                st.getString("L1"),
                st.getString("L2"),
                st.getString("L3"),
                st.getString("L4"),
                st.getDouble("Bar"),
                st.contains("Rgb") ? (st.getInt("Rgb") & 0xFFFFFF) : fallbackRgb
        );
    }
}

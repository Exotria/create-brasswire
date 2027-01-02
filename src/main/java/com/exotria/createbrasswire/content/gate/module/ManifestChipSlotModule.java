package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.api.IStockSnapshotSource;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.logistics.CompiledManifestDataNbt;
import com.exotria.createbrasswire.core.logistics.CompiledManifestData;
import com.exotria.createbrasswire.core.logistics.CreateBridgeLogic;
import com.exotria.createbrasswire.core.logistics.ManifestLogic;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.EvaluationResult;
import com.exotria.createbrasswire.core.logistics.ManifestLogic.RowStatus;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tier 2 polymorphic 3x3 panel module storing an immutable compiled shopping-list manifest
 * ({@link CompiledManifestData}) and evaluating it in a single pass against a linked or wired
 * {@link IStockSnapshotSource} (never touches {@code RecipeManager} at runtime).
 */
public final class ManifestChipSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 1;
    private static final String KEY_VERSION = "ManifestVer";
    private static final String KEY_LINK_X = "LinkX";
    private static final String KEY_LINK_Y = "LinkY";
    private static final String KEY_LINK_Z = "LinkZ";
    private static final String KEY_HAS_LINK = "HasLink";
    private static final String KEY_PROGRESS = "Prog";
    private static final String KEY_COMPLETE = "Comp";
    private static final String KEY_COMPLETED_ROWS = "CompRows";
    private static final String KEY_STOCK_ONLINE = "StockOn";
    private static final String KEY_STOCK_LABEL = "StockLbl";
    private static final String KEY_ROW_STATUS = "RowStat";

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.targetInput("StockLink"),
            PortSpec.numberOutput("Progress"),
            PortSpec.numberOutput("Complete"),
            PortSpec.stringOutput("Manifest"),
            PortSpec.stringOutput("MissingManifest"),
            PortSpec.itemFilterOutput("FirstMissing").asAdvanced(),
            PortSpec.numberOutput("CompletedRows").asAdvanced(),
            PortSpec.numberOutput("TotalRows").asAdvanced(),
            PortSpec.numberOutput("MissingTotal").asAdvanced()
    );

    private CompiledManifestData compiledManifest = CompiledManifestData.EMPTY;
    @Nullable
    private GridPos linkedStockOffset = null;
    private transient TargetRef wiredStockTarget = TargetRef.EMPTY;

    // Compact client-synced summary for View UI & Jade
    private double progress = 0.0;
    private boolean complete = false;
    private int completedRows = 0;
    private boolean stockOnline = false;
    private String stockLabel = "";
    private List<RowStatus> lastRows = List.of();

    public CompiledManifestData getCompiledManifest() {
        return compiledManifest;
    }

    public boolean hasExplicitLink() {
        return linkedStockOffset != null && !linkedStockOffset.isZero();
    }

    @Nullable
    public GridPos getLinkedStockOffset() {
        return linkedStockOffset;
    }

    public double getProgress() {
        return progress;
    }

    public boolean isComplete() {
        return complete;
    }

    public int getCompletedRows() {
        return completedRows;
    }

    public boolean isStockOnline() {
        return stockOnline;
    }

    public String getStockLabel() {
        return stockLabel;
    }

    public List<RowStatus> getLastRows() {
        return lastRows;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.MANIFEST_CHIP;
    }

    @Override
    public String catalogEntryId() {
        return "chip:manifest_chip";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_GATE.get();
    }

    @Override
    public boolean hasDedicatedBlockItem() {
        return false;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        if (compiledManifest.isEmpty()) {
            return SlotVisual.of("manifest_empty");
        }
        if (complete) {
            return new SlotVisual(true, "manifest_complete", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true);
        }
        return SlotVisual.of("manifest_ready");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return !compiledManifest.isEmpty() || (label != null && !label.isBlank()) || hasExplicitLink();
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (compiledManifest.isEmpty()) {
            return 0;
        }
        if (hasExplicitLink() || wiredStockTarget.isValid()) {
            return NetworkStockLinkLogic.POLL_INTERVAL_TICKS;
        }
        return 0;
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        evaluateNow(host, slotIndex, false);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        TargetRef nextWired = context.getInput("StockLink").asTarget();
        wiredStockTarget = nextWired == null ? TargetRef.EMPTY : nextWired;
        host.refreshHostPollSchedule();
        return evaluateNow(host, slotIndex, false);
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        evaluateNow(host, slotIndex, false);
    }

    @Nullable
    private IStockSnapshotSource resolveSnapshotSource(ChipModuleHost host) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return null;
        }
        if (wiredStockTarget != null && wiredStockTarget.kind() == TargetRef.Kind.BLOCK && wiredStockTarget.blockPos() != null) {
            String dim = sl.dimension().location().toString();
            if (wiredStockTarget.dimensionId().isEmpty() || wiredStockTarget.dimensionId().equals(dim)) {
                BlockPos targetPos = PosUtil.toBlock(wiredStockTarget.blockPos());
                if (sl.isLoaded(targetPos)) {
                    BlockEntity be = sl.getBlockEntity(targetPos);
                    if (be instanceof IStockSnapshotSource src) {
                        return src;
                    }
                }
            }
        }
        if (hasExplicitLink()) {
            BlockPos targetPos = host.hostPos().offset(linkedStockOffset.x(), linkedStockOffset.y(), linkedStockOffset.z());
            if (sl.isLoaded(targetPos)) {
                BlockEntity be = sl.getBlockEntity(targetPos);
                if (be instanceof IStockSnapshotSource src) {
                    return src;
                }
            }
        }
        return null;
    }

    private boolean evaluateNow(ChipModuleHost host, int slotIndex, boolean forceSync) {
        if (compiledManifest.isEmpty()) {
            boolean outChanged = false;
            outChanged |= host.setSlotOutput(slotIndex, "Progress", WireValue.ZERO);
            outChanged |= host.setSlotOutput(slotIndex, "Complete", WireValue.ZERO);
            outChanged |= host.setSlotOutput(slotIndex, "Manifest", WireValue.EMPTY_STRING);
            outChanged |= host.setSlotOutput(slotIndex, "MissingManifest", WireValue.EMPTY_STRING);
            outChanged |= host.setSlotOutput(slotIndex, "FirstMissing", WireValue.EMPTY_ITEM_FILTER);
            outChanged |= host.setSlotOutput(slotIndex, "CompletedRows", WireValue.ZERO);
            outChanged |= host.setSlotOutput(slotIndex, "TotalRows", WireValue.ZERO);
            outChanged |= host.setSlotOutput(slotIndex, "MissingTotal", WireValue.ZERO);

            boolean summaryChanged = progress != 0.0 || complete || completedRows != 0 || stockOnline || !lastRows.isEmpty();
            progress = 0.0;
            complete = false;
            completedRows = 0;
            stockOnline = false;
            stockLabel = "";
            lastRows = List.of();
            if (forceSync) {
                host.syncClientsImmediate();
            } else if (summaryChanged) {
                host.syncVisualsThrottled();
            }
            return outChanged;
        }

        IStockSnapshotSource source = resolveSnapshotSource(host);
        StockNetworkSnapshot snap = source != null ? source.sampleStockSnapshot() : StockNetworkSnapshot.OFFLINE;
        if (snap == null) {
            snap = StockNetworkSnapshot.OFFLINE;
        }
        EvaluationResult res = ManifestLogic.evaluateCompiled(compiledManifest, snap);

        boolean outChanged = false;
        outChanged |= host.setSlotOutput(slotIndex, "Progress", WireValue.ofNumber(res.progress()));
        outChanged |= host.setSlotOutput(slotIndex, "Complete", WireValue.ofBoolean(res.complete()));
        outChanged |= host.setSlotOutput(slotIndex, "Manifest", WireValue.ofString(res.structuredFeed()));
        outChanged |= host.setSlotOutput(slotIndex, "MissingManifest", WireValue.ofString(res.missingManifestString()));
        outChanged |= host.setSlotOutput(slotIndex, "FirstMissing", WireValue.ofItemFilter(res.firstMissing()));
        outChanged |= host.setSlotOutput(slotIndex, "CompletedRows", WireValue.ofNumber(res.completedRows()));
        outChanged |= host.setSlotOutput(slotIndex, "TotalRows", WireValue.ofNumber(res.totalRows()));
        outChanged |= host.setSlotOutput(slotIndex, "MissingTotal", WireValue.ofNumber(res.missingTotalCount()));

        boolean nextOnline = snap.online();
        String nextLabel = snap.networkLabel() == null ? "" : snap.networkLabel();
        boolean summaryChanged = Math.abs(progress - res.progress()) > 1e-4
                || complete != res.complete()
                || completedRows != res.completedRows()
                || stockOnline != nextOnline
                || !Objects.equals(stockLabel, nextLabel)
                || !Objects.equals(lastRows, res.rows());

        progress = res.progress();
        complete = res.complete();
        completedRows = res.completedRows();
        stockOnline = nextOnline;
        stockLabel = nextLabel;
        lastRows = res.rows();

        if (outChanged) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        if (forceSync) {
            host.syncClientsImmediate();
        } else if (summaryChanged) {
            host.syncVisualsThrottled();
        }
        return outChanged;
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        if (target == null || target.kind() != TargetRef.Kind.BLOCK || target.blockPos() == null) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.manifest_not_stock_link"), true);
            return false;
        }
        String levelDim = sl.dimension().location().toString();
        if (!target.dimensionId().isEmpty() && !target.dimensionId().equals(levelDim)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.manifest_not_stock_link"), true);
            return false;
        }
        BlockPos targetPos = PosUtil.toBlock(target.blockPos());
        GridPos offset = PosUtil.toGrid(targetPos.subtract(host.hostPos()));
        if (!CreateBridgeLogic.isBridgeLinkWithinRange(offset)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_link_out_of_range",
                    CreateBridgeLogic.MAX_BRIDGE_LINK_DISTANCE), true);
            return false;
        }
        if (!sl.isLoaded(targetPos) || !(sl.getBlockEntity(targetPos) instanceof IStockSnapshotSource)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.manifest_not_stock_link"), true);
            return false;
        }
        linkedStockOffset = offset;
        host.markPersistenceDirty();
        host.refreshHostPollSchedule();
        evaluateNow(host, slotIndex, true);
        sl.playSound(null, host.hostPos(), SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.7f, 1.35f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.manifest_linked",
                targetPos.getX(), targetPos.getY(), targetPos.getZ()), true);
        return true;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt(KEY_VERSION, SCHEMA_VERSION);
        CompiledManifestDataNbt.writeToTag(tag, compiledManifest);
        if (hasExplicitLink()) {
            tag.putBoolean(KEY_HAS_LINK, true);
            tag.putInt(KEY_LINK_X, linkedStockOffset.x());
            tag.putInt(KEY_LINK_Y, linkedStockOffset.y());
            tag.putInt(KEY_LINK_Z, linkedStockOffset.z());
        }
        if (clientSync) {
            tag.putDouble(KEY_PROGRESS, progress);
            tag.putBoolean(KEY_COMPLETE, complete);
            tag.putInt(KEY_COMPLETED_ROWS, completedRows);
            tag.putBoolean(KEY_STOCK_ONLINE, stockOnline);
            if (!stockLabel.isEmpty()) {
                tag.putString(KEY_STOCK_LABEL, stockLabel);
            }
            ListTag statList = new ListTag();
            for (RowStatus rs : lastRows) {
                CompoundTag st = new CompoundTag();
                st.putLong("S", rs.inStock());
                st.putBoolean("C", rs.craftable());
                st.putBoolean("G", rs.crafting());
                statList.add(st);
            }
            tag.put(KEY_ROW_STATUS, statList);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        compiledManifest = CompiledManifestDataNbt.readFromTag(tag);
        if (tag.getBoolean(KEY_HAS_LINK)) {
            linkedStockOffset = new GridPos(tag.getInt(KEY_LINK_X), tag.getInt(KEY_LINK_Y), tag.getInt(KEY_LINK_Z));
        } else {
            linkedStockOffset = null;
        }
        progress = tag.contains(KEY_PROGRESS) ? tag.getDouble(KEY_PROGRESS) : 0.0;
        complete = tag.getBoolean(KEY_COMPLETE);
        completedRows = tag.getInt(KEY_COMPLETED_ROWS);
        stockOnline = tag.getBoolean(KEY_STOCK_ONLINE);
        stockLabel = tag.getString(KEY_STOCK_LABEL);
        if (tag.contains(KEY_ROW_STATUS, Tag.TAG_LIST) && !compiledManifest.isEmpty()) {
            ListTag statList = tag.getList(KEY_ROW_STATUS, Tag.TAG_COMPOUND);
            List<CompiledManifestData.ManifestRow> rows = compiledManifest.rows();
            List<RowStatus> loaded = new ArrayList<>(rows.size());
            for (int i = 0; i < rows.size(); i++) {
                CompiledManifestData.ManifestRow row = rows.get(i);
                long inStock = 0L;
                boolean craftable = false;
                boolean crafting = false;
                if (i < statList.size()) {
                    CompoundTag st = statList.getCompound(i);
                    inStock = Math.max(0L, st.getLong("S"));
                    craftable = st.getBoolean("C");
                    crafting = st.getBoolean("G");
                }
                loaded.add(new RowStatus(row.spec(), inStock, row.targetCount(), craftable, crafting));
            }
            lastRows = List.copyOf(loaded);
        } else if (!compiledManifest.isEmpty()) {
            List<RowStatus> fallback = new ArrayList<>(compiledManifest.rowCount());
            for (CompiledManifestData.ManifestRow row : compiledManifest.rows()) {
                fallback.add(new RowStatus(row.spec(), 0L, row.targetCount(), false, false));
            }
            lastRows = List.copyOf(fallback);
        } else {
            lastRows = List.of();
        }
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove(KEY_HAS_LINK);
        tag.remove(KEY_LINK_X);
        tag.remove(KEY_LINK_Y);
        tag.remove(KEY_LINK_Z);
        tag.remove(KEY_PROGRESS);
        tag.remove(KEY_COMPLETE);
        tag.remove(KEY_COMPLETED_ROWS);
        tag.remove(KEY_STOCK_ONLINE);
        tag.remove(KEY_STOCK_LABEL);
        tag.remove(KEY_ROW_STATUS);
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        if (config == null) {
            return false;
        }
        String action = config.getString("Action");
        if (config.contains("Label")) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        switch (action) {
            case "compile" -> {
                compiledManifest = CompiledManifestDataNbt.readFromTag(config);
                host.markPersistenceDirty();
                host.refreshHostPollSchedule();
                evaluateNow(host, slotIndex, true);
                return true;
            }
            case "clear" -> {
                compiledManifest = CompiledManifestData.EMPTY;
                host.markPersistenceDirty();
                host.refreshHostPollSchedule();
                evaluateNow(host, slotIndex, true);
                return true;
            }
            case "unlink" -> {
                linkedStockOffset = null;
                host.markPersistenceDirty();
                host.refreshHostPollSchedule();
                evaluateNow(host, slotIndex, true);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        if (compiledManifest.isEmpty()) {
            return false;
        }
        CompiledManifestDataNbt.writeToTag(tag, compiledManifest);
        tag.putString("ManifestChipCopy", "1");
        return true;
    }

    @Override
    public boolean readClipboard(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag tag,
            @Nullable Player player,
            boolean simulate
    ) {
        if (!tag.contains("ManifestChipCopy")) {
            return false;
        }
        if (!simulate) {
            compiledManifest = CompiledManifestDataNbt.readFromTag(tag);
            host.markPersistenceDirty();
            host.refreshHostPollSchedule();
            evaluateNow(host, slotIndex, true);
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String name = !compiledManifest.title().isEmpty() ? compiledManifest.title() : "Manifest Chip";
        if (label != null && !label.isEmpty()) {
            return slotPrefix + label + " (" + name + ")";
        }
        return slotPrefix + name;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        if (compiledManifest.isEmpty()) {
            return "Empty";
        }
        int pct = (int) Math.round(progress * 100.0);
        return (complete ? "Done " : "") + completedRows + "/" + compiledManifest.rowCount() + " (" + pct + "%)";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        if (compiledManifest.isEmpty()) {
            lines.add(Component.literal(slotTag + "Manifest Chip: Empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        int pct = (int) Math.round(progress * 100.0);
        String title = compiledManifest.title().isEmpty() ? "Manifest" : compiledManifest.title();
        lines.add(Component.literal(slotTag + title + ": " + completedRows + "/" + compiledManifest.rowCount() + " (" + pct + "%)")
                .withStyle(complete ? ChatFormatting.GREEN : ChatFormatting.GOLD));
    }
}

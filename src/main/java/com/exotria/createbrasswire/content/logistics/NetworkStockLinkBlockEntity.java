package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.api.IStockNetworkBackend;
import com.exotria.createbrasswire.api.IStockSnapshotSource;
import com.exotria.createbrasswire.api.StockBackendRegistry;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.tool.SavedChipData;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic;
import com.exotria.createbrasswire.core.logistics.StockNetworkKey;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * BlockEntity for {@link NetworkStockLinkBlock}.
 *
 * <p>Polls strictly via {@link LevelWireGraphHost}'s phase-staggered 1 Hz scheduler (zero Minecraft
 * per-block {@code BlockEntityTicker}) and reads from the shared {@code NetworkSnapshotCache} so
 * multiple links or manifests attached to the same storage network share one snapshot per second.
 */
public class NetworkStockLinkBlockEntity extends AbstractWireBlockEntity implements IStockSnapshotSource {

    private static final int SCHEMA_VERSION = 1;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.itemFilterInput("Query"),
            PortSpec.stringInput("QueryId").asAdvanced(),
            PortSpec.numberOutput("InStock"),
            PortSpec.numberOutput("Craftable"),
            PortSpec.numberOutput("Crafting"),
            PortSpec.targetOutput("StockNetwork").asAdvanced(),
            PortSpec.numberOutput("Online").asAdvanced(),
            PortSpec.numberOutput("TotalItems").asAdvanced(),
            PortSpec.stringOutput("Backend").asAdvanced(),
            PortSpec.itemFilterOutput("ActiveQuery").asAdvanced()
    );

    private MatchSpec fallbackFilter = MatchSpec.EMPTY;
    private MatchSpec lastWiredQuery = MatchSpec.EMPTY;

    private transient StockNetworkSnapshot lastKnownSnapshot = StockNetworkSnapshot.OFFLINE;
    @Nullable
    private transient StockNetworkKey lastKnownKey = null;

    // Client-synced compact summary for GUI / Jade / visual inspection
    private boolean online = false;
    private String backendId = "unlinked";
    private String networkLabel = "";
    private long lastInStock = 0L;
    private boolean lastCraftable = false;
    private boolean lastCrafting = false;
    private long lastTotalItems = 0L;
    private MatchSpec lastEffectiveQuery = MatchSpec.EMPTY;

    public NetworkStockLinkBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.NETWORK_STOCK_LINK.get(), pos, state);
    }

    public MatchSpec getFallbackFilter() {
        return fallbackFilter;
    }

    public boolean isOnline() {
        return online;
    }

    public String getBackendId() {
        return backendId;
    }

    public String getNetworkLabel() {
        return networkLabel;
    }

    public long getLastInStock() {
        return lastInStock;
    }

    public boolean isLastCraftable() {
        return lastCraftable;
    }

    public boolean isLastCrafting() {
        return lastCrafting;
    }

    public long getLastTotalItems() {
        return lastTotalItems;
    }

    public MatchSpec getLastEffectiveQuery() {
        return lastEffectiveQuery;
    }

    public boolean isUsingWiredQuery() {
        return lastWiredQuery != null && !lastWiredQuery.isEmpty();
    }

    public void setFallbackFilter(MatchSpec spec) {
        this.fallbackFilter = spec == null ? MatchSpec.EMPTY : spec;
        setChanged();
        pollBackingStorage(true);
    }

    public void applyClientConfig(CompoundTag cfg, @Nullable ServerPlayer player) {
        if (cfg == null || level == null || level.isClientSide) {
            return;
        }
        if (cfg.contains("Label")) {
            this.customLabel = NetworkStockLinkLogic.sanitizeLabel(cfg.getString("Label"));
        }
        if (cfg.contains("FallbackFilter")) {
            this.fallbackFilter = NetworkStockLinkLogic.parseFallbackFilter(cfg.getString("FallbackFilter"));
        }
        setChanged();
        pollBackingStorage(true);
    }

    @Override
    @Nullable
    public StockNetworkKey getStockNetworkKey() {
        return lastKnownKey;
    }

    @Override
    public StockNetworkSnapshot sampleStockSnapshot() {
        if (!(level instanceof ServerLevel sl)) {
            return lastKnownSnapshot;
        }
        Direction attachDir = NetworkStockLinkBlock.getAttachedDirection(getBlockState());
        BlockPos backingPos = worldPosition.relative(attachDir);
        if (!sl.isLoaded(backingPos)) {
            // Hold last-known state across unloaded chunk borders (never force-load chunks)
            return lastKnownSnapshot;
        }
        IStockNetworkBackend.ResolvedStockNetwork resolved =
                StockBackendRegistry.resolve(sl, backingPos, attachDir.getOpposite());
        if (resolved == null) {
            lastKnownKey = null;
            networkLabel = "";
            lastKnownSnapshot = StockNetworkSnapshot.OFFLINE;
            return lastKnownSnapshot;
        }
        lastKnownKey = resolved.key();
        if (resolved.displayLabel() != null && !resolved.displayLabel().isEmpty()) {
            networkLabel = resolved.displayLabel();
        }
        StockNetworkSnapshot snap = LevelWireGraphHost.get(sl)
                .getCachedStorageSnapshot(resolved.key(), resolved.snapshotLoader());
        lastKnownSnapshot = snap != null ? snap : StockNetworkSnapshot.OFFLINE;
        return lastKnownSnapshot;
    }

    public void pollBackingStorage(boolean forceSync) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        StockNetworkSnapshot snap = sampleStockSnapshot();
        MatchSpec effective = NetworkStockLinkLogic.resolveEffectiveQuery(lastWiredQuery, fallbackFilter);
        NetworkStockLinkLogic.EvaluatedOutputs evaluated = NetworkStockLinkLogic.evaluate(snap, effective);

        boolean summaryChanged = online != evaluated.online()
                || !Objects.equals(backendId, evaluated.backendId())
                || lastInStock != evaluated.inStock()
                || lastCraftable != evaluated.craftable()
                || lastCrafting != evaluated.crafting()
                || lastTotalItems != evaluated.totalItems()
                || !Objects.equals(lastEffectiveQuery, evaluated.activeQuery());

        online = evaluated.online();
        backendId = evaluated.backendId();
        lastInStock = evaluated.inStock();
        lastCraftable = evaluated.craftable();
        lastCrafting = evaluated.crafting();
        lastTotalItems = evaluated.totalItems();
        lastEffectiveQuery = evaluated.activeQuery();
        if (!online && lastKnownKey == null) {
            networkLabel = "";
        }

        TargetRef selfRef = TargetRef.ofBlock(
                PosUtil.toGrid(worldPosition),
                sl.dimension().location().toString(),
                getInspectTitle()
        );

        boolean outChanged = false;
        outChanged |= setOutputValue("InStock", WireValue.ofNumber(lastInStock));
        outChanged |= setOutputValue("Craftable", WireValue.ofBoolean(lastCraftable));
        outChanged |= setOutputValue("Crafting", WireValue.ofBoolean(lastCrafting));
        outChanged |= setOutputValue("StockNetwork", WireValue.ofTarget(selfRef));
        outChanged |= setOutputValue("Online", WireValue.ofBoolean(online));
        outChanged |= setOutputValue("TotalItems", WireValue.ofNumber(lastTotalItems));
        outChanged |= setOutputValue("Backend", WireValue.ofString(backendId));
        outChanged |= setOutputValue("ActiveQuery", WireValue.ofItemFilter(lastEffectiveQuery));

        if (outChanged) {
            notifyOutputsChanged();
        }

        BlockState state = getBlockState();
        if (state.hasProperty(NetworkStockLinkBlock.LINK_STATE)) {
            NetworkStockLinkBlock.LinkStateProperty targetProp =
                    NetworkStockLinkBlock.LinkStateProperty.fromLogic(evaluated.visualState());
            if (state.getValue(NetworkStockLinkBlock.LINK_STATE) != targetProp) {
                sl.setBlock(worldPosition, state.setValue(NetworkStockLinkBlock.LINK_STATE, targetProp), Block.UPDATE_CLIENTS);
            }
        }

        if (forceSync) {
            syncToClientsImmediate();
        } else if (summaryChanged) {
            syncVisualThrottled();
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        lastWiredQuery = NetworkStockLinkLogic.parseWireQuery(
                context.getInput("Query"),
                context.getInput("QueryId")
        );
        if (level != null && !level.isClientSide) {
            pollBackingStorage(false);
        }
        return false;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            registerScheduledPoll(NetworkStockLinkLogic.POLL_INTERVAL_TICKS);
            pollBackingStorage(true);
        }
    }

    @Override
    public void onScheduledPoll(long gameTime) {
        if (level != null && !level.isClientSide) {
            pollBackingStorage(false);
        }
    }

    @Override
    public boolean isSlotStateful(int slot) {
        return ChipStatePolicy.hasCustomLabel(customLabel) || !fallbackFilter.isEmpty();
    }

    @Nullable
    @Override
    public SavedChipData createSavedChipData(int slot) {
        if (!isSlotStateful(slot)) {
            return null;
        }
        CompoundTag payload = new CompoundTag();
        if (!fallbackFilter.isEmpty()) {
            payload.putString("FallbackFilter", fallbackFilter.toSpecString());
        }
        return SavedChipData.of("block:network_stock_link", customLabel, payload);
    }

    @Override
    public void applySavedChipData(int slot, @Nullable SavedChipData data) {
        if (data == null || data.isEmpty()) {
            return;
        }
        if (!data.label().isEmpty()) {
            this.customLabel = NetworkStockLinkLogic.sanitizeLabel(data.label());
        }
        CompoundTag payload = data.configTagCopy();
        if (payload != null && payload.contains("FallbackFilter")) {
            this.fallbackFilter = NetworkStockLinkLogic.parseFallbackFilter(payload.getString("FallbackFilter"));
        }
        setChanged();
        if (level != null && !level.isClientSide) {
            pollBackingStorage(true);
        }
    }

    @Override
    public String getInspectTitle() {
        return customLabel.isEmpty() ? "Network Stock Link" : customLabel + " (Stock Link)";
    }

    @Override
    public String getExtraStatusBadge() {
        if (!online) {
            return "Unlinked";
        }
        if (lastCrafting) {
            return "Crafting";
        }
        if (!lastEffectiveQuery.isEmpty()) {
            return lastEffectiveQuery.formatCompact() + " = " + lastInStock;
        }
        return backendId + " (" + lastTotalItems + ")";
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        super.appendJadeSummary(lines, slot);
        if (!online) {
            lines.add(Component.literal("Status: Unlinked").withStyle(ChatFormatting.RED));
            return;
        }
        String src = networkLabel.isEmpty() ? backendId : networkLabel + " [" + backendId + "]";
        lines.add(Component.literal("Backend: " + src).withStyle(ChatFormatting.GOLD));
        if (!lastEffectiveQuery.isEmpty()) {
            lines.add(Component.literal("Query: " + lastEffectiveQuery.formatCompact()
                    + " → " + lastInStock
                    + (lastCraftable ? " (Craftable)" : "")
                    + (lastCrafting ? " [Crafting]" : "")).withStyle(ChatFormatting.AQUA));
        } else {
            lines.add(Component.literal("Total Items: " + lastTotalItems).withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("SchemaVersion", SCHEMA_VERSION);
        if (!fallbackFilter.isEmpty()) {
            tag.putString("FallbackFilter", fallbackFilter.toSpecString());
        }
        tag.putBoolean("Online", online);
        tag.putString("BackendId", backendId == null ? "unlinked" : backendId);
        if (!networkLabel.isEmpty()) {
            tag.putString("NetworkLabel", networkLabel);
        }
        tag.putLong("InStock", lastInStock);
        tag.putBoolean("Craftable", lastCraftable);
        tag.putBoolean("Crafting", lastCrafting);
        tag.putLong("TotalItems", lastTotalItems);
        if (!lastEffectiveQuery.isEmpty()) {
            tag.putString("ActiveQuery", lastEffectiveQuery.toSpecString());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        fallbackFilter = tag.contains("FallbackFilter")
                ? NetworkStockLinkLogic.parseFallbackFilter(tag.getString("FallbackFilter"))
                : MatchSpec.EMPTY;
        online = tag.getBoolean("Online");
        backendId = tag.contains("BackendId") ? tag.getString("BackendId") : "unlinked";
        networkLabel = tag.getString("NetworkLabel");
        lastInStock = Math.max(0L, tag.getLong("InStock"));
        lastCraftable = tag.getBoolean("Craftable");
        lastCrafting = tag.getBoolean("Crafting");
        lastTotalItems = Math.max(0L, tag.getLong("TotalItems"));
        lastEffectiveQuery = tag.contains("ActiveQuery")
                ? NetworkStockLinkLogic.parseFallbackFilter(tag.getString("ActiveQuery"))
                : MatchSpec.EMPTY;
    }
}

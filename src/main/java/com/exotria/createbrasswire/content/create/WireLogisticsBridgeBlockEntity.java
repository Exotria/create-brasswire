package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.logistics.StockPollGuard;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.UUID;

/**
 * Create 6.0 Stock/Logistics bridge block entity.
 *
 * <ul>
 *     <li>Polls {@link LogisticsManager#getSummaryOfNetwork(UUID, boolean)} at 1 Hz (every 20 ticks).</li>
 *     <li>Explicitly guards {@code summary.contributingLinks == 0} via {@link StockPollGuard}.</li>
 *     <li>Dispatches package requests on rising-edge {@code Trigger} with a hard >= 20 tick server cooldown.</li>
 * </ul>
 */
public class WireLogisticsBridgeBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    public static final int POLL_INTERVAL_TICKS = 20;
    public static final int MIN_REQUEST_COOLDOWN_TICKS = 20;
    public static final int MAX_REQUEST_COUNT = 256;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("RequestCount", 0.0),
            PortSpec.stringInput("Address"),
            PortSpec.numberInput("Trigger", 0.0),
            PortSpec.numberOutput("Count"),
            PortSpec.numberOutput("NetworkReady"),
            PortSpec.numberOutput("ContributingLinks")
    );

    private UUID networkId = null;
    private ItemStack filterItem = ItemStack.EMPTY;
    private String defaultAddress = "";
    private int defaultRequestCount = 1;

    private int lastKnownCount = 0;
    private boolean networkReady = false;
    private int lastContributingLinks = 0;
    private boolean prevTriggerHigh = false;
    private long lastRequestTick = Long.MIN_VALUE;

    public WireLogisticsBridgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_LOGISTICS_BRIDGE.get(), pos, state);
    }

    public UUID getNetworkId() {
        return networkId;
    }

    public ItemStack getFilterItem() {
        return filterItem;
    }

    public String getDefaultAddress() {
        return defaultAddress;
    }

    public int getDefaultRequestCount() {
        return defaultRequestCount;
    }

    public int getLastKnownCount() {
        return lastKnownCount;
    }

    public boolean isNetworkReady() {
        return networkReady;
    }

    public int getLastContributingLinks() {
        return lastContributingLinks;
    }

    public void setFilterItem(ItemStack filter) {
        this.filterItem = filter == null ? ItemStack.EMPTY : filter.copyWithCount(1);
        pollNetworkSummary();
        syncToClientsImmediate();
    }

    public void configure(String defaultAddress, int defaultRequestCount, boolean clearFilter, String label) {
        this.defaultAddress = WireValue.truncateString(defaultAddress == null ? "" : defaultAddress.trim(), 64);
        this.defaultRequestCount = Math.max(1, Math.min(MAX_REQUEST_COUNT, defaultRequestCount));
        if (clearFilter) {
            this.filterItem = ItemStack.EMPTY;
        }
        this.customLabel = WireValue.truncateString(label == null ? "" : label.trim(), 48);
        pollNetworkSummary();
        syncToClientsImmediate();
    }

    public void serverTick() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (level.getGameTime() % POLL_INTERVAL_TICKS == 0) {
            pollNetworkSummary();
        }
    }

    public void pollNetworkSummary() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (networkId == null) {
            applyPollResult(new StockPollGuard.StockPollResult(0, false, 0));
            return;
        }
        InventorySummary summary = LogisticsManager.getSummaryOfNetwork(networkId, false);
        if (summary == null) {
            applyPollResult(StockPollGuard.resolve(lastKnownCount, 0, 0));
            return;
        }
        int rawCount = filterItem.isEmpty() ? summary.getTotalCount() : summary.getCountOf(filterItem);
        applyPollResult(StockPollGuard.resolve(lastKnownCount, rawCount, summary.contributingLinks));
    }

    private void applyPollResult(StockPollGuard.StockPollResult res) {
        lastKnownCount = res.count();
        networkReady = res.networkReady();
        lastContributingLinks = res.contributingLinks();

        boolean changed = false;
        changed |= setOutputValue("Count", WireValue.ofNumber(lastKnownCount));
        changed |= setOutputValue("NetworkReady", WireValue.ofBoolean(networkReady));
        changed |= setOutputValue("ContributingLinks", WireValue.ofNumber(lastContributingLinks));
        if (changed) {
            notifyOutputsChanged();
            syncVisualThrottled();
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean triggerHigh = context.getInput("Trigger").asBoolean();
        boolean risingEdge = triggerHigh && !prevTriggerHigh;
        prevTriggerHigh = triggerHigh;

        if (risingEdge && level != null && !level.isClientSide) {
            tryDispatchPackageRequest(context);
        }
        return false;
    }

    private void tryDispatchPackageRequest(WireEvaluationContext context) {
        if (networkId == null || filterItem.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        if (lastRequestTick != Long.MIN_VALUE && now - lastRequestTick < MIN_REQUEST_COOLDOWN_TICKS) {
            return;
        }
        int requested = (int) Math.round(context.getInput("RequestCount").asNumber());
        if (requested <= 0) {
            requested = defaultRequestCount;
        }
        requested = Math.max(1, Math.min(MAX_REQUEST_COUNT, requested));

        String address = context.getInput("Address").asString().trim();
        if (address.isEmpty()) {
            address = defaultAddress;
        }

        BigItemStack orderStack = new BigItemStack(filterItem.copyWithCount(1), requested);
        PackageOrderWithCrafts order = PackageOrderWithCrafts.simple(List.of(orderStack));
        LogisticsManager.broadcastPackageRequest(
                networkId,
                LogisticallyLinkedBehaviour.RequestType.REDSTONE,
                order,
                null,
                address
        );
        lastRequestTick = now;
        setChanged();
    }

    @Override
    public String getInspectTitle() {
        return customLabel.isEmpty() ? "Stock Logistics Bridge" : customLabel + " [Logistics]";
    }

    @Override
    public String getExtraStatusBadge() {
        if (networkId == null) {
            return "Unbound";
        }
        if (!networkReady) {
            return "No Links";
        }
        return "";
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        if (!customLabel.isEmpty()) {
            lines.add(Component.literal("Label: " + customLabel).withStyle(ChatFormatting.GRAY));
        }
        String netText = networkId == null ? "Unbound" : (networkReady ? "Ready (" + lastContributingLinks + " links)" : "Offline");
        lines.add(Component.literal("Network: " + netText)
                .withStyle(networkReady ? ChatFormatting.GREEN : ChatFormatting.RED));
        String itemText = filterItem.isEmpty() ? "All Items" : filterItem.getHoverName().getString();
        lines.add(Component.literal(itemText + ": " + lastKnownCount).withStyle(ChatFormatting.AQUA));
    }

    // ---- Create Clipboard ----

    @Override
    public String getClipboardKey() {
        return "create_brasswire_logistics_bridge";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        if (!filterItem.isEmpty()) {
            tag.put("Filter", filterItem.save(registries));
        }
        tag.putString("DefaultAddress", defaultAddress);
        tag.putInt("DefaultCount", defaultRequestCount);
        tag.putString("Label", customLabel);
        return true;
    }

    @Override
    public boolean readFromClipboard(
            HolderLookup.Provider registries,
            CompoundTag tag,
            Player player,
            Direction side,
            boolean simulate
    ) {
        if (!tag.contains("DefaultCount")) {
            return false;
        }
        if (!simulate) {
            this.filterItem = tag.contains("Filter")
                    ? ItemStack.parseOptional(registries, tag.getCompound("Filter"))
                    : ItemStack.EMPTY;
            configure(tag.getString("DefaultAddress"), tag.getInt("DefaultCount"), false, tag.getString("Label"));
        }
        return true;
    }

    // ---- NBT (uses Create's "Freq" UUID key for LogisticallyLinkedBlockItem compatibility) ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (networkId != null) {
            tag.putUUID("Freq", networkId);
        }
        if (!filterItem.isEmpty()) {
            tag.put("Filter", filterItem.save(registries));
        }
        if (!defaultAddress.isEmpty()) {
            tag.putString("DefaultAddress", defaultAddress);
        }
        tag.putInt("DefaultCount", defaultRequestCount);
        tag.putInt("LastCount", lastKnownCount);
        tag.putBoolean("NetworkReady", networkReady);
        tag.putInt("ContributingLinks", lastContributingLinks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        networkId = tag.hasUUID("Freq") ? tag.getUUID("Freq") : null;
        filterItem = tag.contains("Filter")
                ? ItemStack.parseOptional(registries, tag.getCompound("Filter"))
                : ItemStack.EMPTY;
        defaultAddress = tag.getString("DefaultAddress");
        defaultRequestCount = tag.contains("DefaultCount")
                ? Math.max(1, Math.min(MAX_REQUEST_COUNT, tag.getInt("DefaultCount")))
                : 1;
        lastKnownCount = Math.max(0, tag.getInt("LastCount"));
        networkReady = tag.getBoolean("NetworkReady");
        lastContributingLinks = Math.max(0, tag.getInt("ContributingLinks"));
    }
}

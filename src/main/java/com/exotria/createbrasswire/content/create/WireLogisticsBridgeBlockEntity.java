package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.logistics.StockPollGuard;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBlockItem;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 3x3 multi-slot Create 6.0 Stock/Logistics bridge block entity hosting up to 9 independent
 * item monitors / package requesters on a single block face.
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

    public final class LogisticsSlot implements WireNode {
        private final int slotIndex;
        private boolean occupied = false;
        private String label = "";
        private UUID networkId = null;
        private ItemStack filterItem = ItemStack.EMPTY;
        private String defaultAddress = "";
        private int defaultRequestCount = 1;

        private int lastKnownCount = 0;
        private boolean networkReady = false;
        private int lastContributingLinks = 0;
        private boolean prevTriggerHigh = false;
        private long lastRequestTick = Long.MIN_VALUE;

        private final Map<String, WireConnection> conns = new LinkedHashMap<>();
        private final Map<String, WireValue> cached = new LinkedHashMap<>();
        private final Map<String, WireValue> consts = new LinkedHashMap<>();
        private final Map<String, WireValue> outs = new LinkedHashMap<>();

        LogisticsSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public boolean isOccupied() { return occupied; }
        public String getLabel() { return label; }
        public UUID getNetworkId() { return networkId; }
        public ItemStack getFilterItem() { return filterItem; }
        public String getDefaultAddress() { return defaultAddress; }
        public int getDefaultRequestCount() { return defaultRequestCount; }
        public int getLastKnownCount() { return lastKnownCount; }
        public boolean isNetworkReady() { return networkReady; }
        public int getLastContributingLinks() { return lastContributingLinks; }

        void reset(UUID tunedNetwork) {
            clear();
            occupied = true;
            networkId = tunedNetwork;
        }

        void clear() {
            occupied = false;
            label = "";
            networkId = null;
            filterItem = ItemStack.EMPTY;
            defaultAddress = "";
            defaultRequestCount = 1;
            lastKnownCount = 0;
            networkReady = false;
            lastContributingLinks = 0;
            prevTriggerHigh = false;
            lastRequestTick = Long.MIN_VALUE;
            conns.clear();
            cached.clear();
            consts.clear();
            outs.clear();
        }

        public SlotVisual toVisual() {
            if (!occupied) return SlotVisual.EMPTY;
            if (networkId == null) return SlotVisual.of("lb_unbound");
            return SlotVisual.of(networkReady ? "lb_ready" : "lb_offline");
        }

        void setFilter(ItemStack filter) {
            filterItem = filter == null ? ItemStack.EMPTY : filter.copyWithCount(1);
            pollSummary();
            syncToClientsImmediate();
        }

        void configure(String addr, int reqCount, boolean clearFilter, String newLabel) {
            this.defaultAddress = WireValue.truncateString(addr == null ? "" : addr.trim(), 64);
            this.defaultRequestCount = Math.max(1, Math.min(MAX_REQUEST_COUNT, reqCount));
            if (clearFilter) filterItem = ItemStack.EMPTY;
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            pollSummary();
            syncToClientsImmediate();
        }

        void pollSummary() {
            if (!occupied || !(level instanceof ServerLevel sl)) return;
            if (networkId == null) {
                applyPollResult(new StockPollGuard.StockPollResult(0, false, 0));
                return;
            }
            InventorySummary summary = LevelWireGraphHost.get(sl).getCachedStorageSnapshot(
                    networkId,
                    () -> LogisticsManager.getSummaryOfNetwork(networkId, false)
            );
            if (summary == null) {
                applyPollResult(StockPollGuard.resolve(lastKnownCount, 0, 0));
                return;
            }
            int rawCount = filterItem.isEmpty() ? summary.getTotalCount() : summary.getCountOf(filterItem);
            applyPollResult(StockPollGuard.resolve(lastKnownCount, rawCount, summary.contributingLinks));
        }

        private void applyPollResult(StockPollGuard.StockPollResult res) {
            boolean readyChanged = networkReady != res.networkReady();
            lastKnownCount = res.count();
            networkReady = res.networkReady();
            lastContributingLinks = res.contributingLinks();

            boolean changed = false;
            changed |= setOut("Count", WireValue.ofNumber(lastKnownCount));
            changed |= setOut("NetworkReady", WireValue.ofBoolean(networkReady));
            changed |= setOut("ContributingLinks", WireValue.ofNumber(lastContributingLinks));
            if (changed || readyChanged) {
                if (changed) notifyOutputsChanged(slotIndex);
                syncVisualThrottled();
            }
        }

        private boolean setOut(String id, WireValue v) {
            WireValue clean = v == null ? WireValue.ZERO : v;
            return !Objects.equals(outs.put(id, clean), clean);
        }

        @Override public List<PortSpec> getPorts() { return PORTS; }

        @Override
        public WireValue getOutputValue(String portId) {
            WireValue v = outs.get(portId);
            if (v != null) return v;
            PortSpec spec = findPort(portId, PortDirection.OUTPUT);
            return spec != null ? spec.defaultValue() : WireValue.ZERO;
        }

        @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(conns); }
        @Override public WireValue getCachedInputValue(String id) { return cached.get(id); }
        @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cached.remove(id); else cached.put(id, v); }
        @Override public WireValue getConstantOverride(String id) { return consts.get(id); }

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
            if (networkId == null || filterItem.isEmpty()) return;
            long now = level.getGameTime();
            if (lastRequestTick != Long.MIN_VALUE && now - lastRequestTick < MIN_REQUEST_COOLDOWN_TICKS) return;
            int requested = (int) Math.round(context.getInput("RequestCount").asNumber());
            if (requested <= 0) requested = defaultRequestCount;
            requested = Math.max(1, Math.min(MAX_REQUEST_COUNT, requested));
            String address = context.getInput("Address").asString().trim();
            if (address.isEmpty()) address = defaultAddress;

            BigItemStack orderStack = new BigItemStack(filterItem.copyWithCount(1), requested);
            PackageOrderWithCrafts order = PackageOrderWithCrafts.simple(List.of(orderStack));
            LogisticsManager.broadcastPackageRequest(
                    networkId,
                    LogisticallyLinkedBehaviour.RequestType.REDSTONE,
                    order,
                    null,
                    address
            );
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).invalidateStorageSnapshot(networkId);
            }
            lastRequestTick = now;
            setChanged();
        }

        void setConnection(String inPort, WireConnection conn) {
            if (conn == null) { conns.remove(inPort); cached.remove(inPort); }
            else conns.put(inPort, conn);
            registerInHost();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        boolean removeConnection(String inPort) {
            WireConnection rem = conns.remove(inPort);
            cached.remove(inPort);
            if (rem != null) {
                registerInHost();
                markDirtyAndSchedule(slotIndex);
                syncToClientsImmediate();
                return true;
            }
            return false;
        }

        void removeConnectionInternal(String inPort) {
            if (conns.remove(inPort) != null) {
                cached.remove(inPort);
                setChanged();
                syncToClientsImmediate();
            }
        }

        String getInspectTitle() {
            String prefix = getOccupiedCount() > 1 ? "[#" + (slotIndex + 1) + "] " : "";
            return label.isEmpty() ? prefix + "Stock Logistics Bridge" : prefix + label + " [Logistics]";
        }

        String getBadge() {
            if (networkId == null) return "Unbound";
            if (!networkReady) return "No Links";
            return "";
        }

        void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            if (!label.isEmpty()) lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            String netText = networkId == null ? "Unbound" : (networkReady ? "Ready (" + lastContributingLinks + " links)" : "Offline");
            lines.add(Component.literal("Network" + slotTag + ": " + netText)
                    .withStyle(networkReady ? ChatFormatting.GREEN : ChatFormatting.RED));
            String itemText = filterItem.isEmpty() ? "All Items" : filterItem.getHoverName().getString();
            lines.add(Component.literal(itemText + ": " + lastKnownCount).withStyle(ChatFormatting.AQUA));
        }

        CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            if (!label.isEmpty()) t.putString("Label", label);
            if (networkId != null) t.putUUID("Freq", networkId);
            if (!filterItem.isEmpty()) t.put("Filter", filterItem.save(registries));
            if (!defaultAddress.isEmpty()) t.putString("DefaultAddress", defaultAddress);
            t.putInt("DefaultCount", defaultRequestCount);
            t.putInt("LastCount", lastKnownCount);
            t.putBoolean("NetworkReady", networkReady);
            t.putInt("ContributingLinks", lastContributingLinks);
            if (!conns.isEmpty()) t.put("Connections", writeConnectionsTag(conns));
            if (!cached.isEmpty()) t.put("CachedInputs", writeValueMapTag(cached));
            if (!consts.isEmpty()) t.put("Constants", writeValueMapTag(consts));
            if (!outs.isEmpty()) t.put("Outputs", writeValueMapTag(outs));
            return t;
        }

        void load(CompoundTag t, HolderLookup.Provider registries) {
            clear();
            occupied = true;
            label = t.getString("Label");
            networkId = t.hasUUID("Freq") ? t.getUUID("Freq") : null;
            filterItem = t.contains("Filter") ? ItemStack.parseOptional(registries, t.getCompound("Filter")) : ItemStack.EMPTY;
            defaultAddress = t.getString("DefaultAddress");
            defaultRequestCount = t.contains("DefaultCount") ? Math.max(1, Math.min(MAX_REQUEST_COUNT, t.getInt("DefaultCount"))) : 1;
            lastKnownCount = Math.max(0, t.getInt("LastCount"));
            networkReady = t.getBoolean("NetworkReady");
            lastContributingLinks = Math.max(0, t.getInt("ContributingLinks"));
            readConnectionsTag(t, "Connections", conns);
            readValueMapTag(t, "CachedInputs", cached);
            readValueMapTag(t, "Constants", consts);
            readValueMapTag(t, "Outputs", outs);
        }
    }

    private final LogisticsSlot[] slots = new LogisticsSlot[ChipGridGeometry.MAX_SLOTS];

    public WireLogisticsBridgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_LOGISTICS_BRIDGE.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) slots[i] = new LogisticsSlot(i);
        slots[4].reset(null);
    }

    public LogisticsSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        UUID tuned = LogisticallyLinkedBlockItem.networkFromStack(placedStack);
        for (LogisticsSlot ls : slots) ls.clear();
        slots[clamped].reset(tuned);
        registerInHost();
        slots[clamped].pollSummary();
        refreshPollSchedule();
        syncToClientsImmediate();
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) return false;
        UUID tuned = LogisticallyLinkedBlockItem.networkFromStack(placedStack);
        slots[clamped].reset(tuned);
        registerInHost();
        slots[clamped].pollSummary();
        refreshPollSchedule();
        syncToClientsImmediate();
        return true;
    }

    @Override
    public ItemStack removeChipSlot(int slot) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (!slots[clamped].isOccupied()) return ItemStack.EMPTY;
        slots[clamped].clear();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), clamped));
        }
        refreshPollSchedule();
        syncToClientsImmediate();
        return new ItemStack(ModItems.WIRE_LOGISTICS_BRIDGE.get());
    }

    public void setFilterItem(int slot, ItemStack filter) {
        LogisticsSlot ls = getSlot(slot);
        if (ls.isOccupied()) ls.setFilter(filter);
    }

    public void configureSlot(int slot, String defaultAddress, int defaultRequestCount, boolean clearFilter, String label) {
        LogisticsSlot ls = getSlot(slot);
        if (ls.isOccupied()) ls.configure(defaultAddress, defaultRequestCount, clearFilter, label);
    }

    private void refreshPollSchedule() {
        if (level == null || level.isClientSide) return;
        for (LogisticsSlot ls : slots) {
            if (ls.isOccupied() && ls.networkId != null) {
                registerScheduledPoll(POLL_INTERVAL_TICKS);
                return;
            }
        }
        unregisterScheduledPoll();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            refreshPollSchedule();
        }
    }

    @Override
    public void onScheduledPoll(long gameTime) {
        if (level == null || level.isClientSide) return;
        for (LogisticsSlot ls : slots) {
            if (ls.isOccupied() && ls.networkId != null) {
                ls.pollSummary();
            }
        }
    }

    @Override public int getSlotCount() { return ChipGridGeometry.MAX_SLOTS; }
    @Override public boolean isSlotOccupied(int slot) { return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied(); }
    @Override public WireNode getNodeForSlot(int slot) { return isSlotOccupied(slot) ? slots[slot] : null; }

    @Override
    protected boolean transformAllSlotConnections(
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.port.GridPos> offsetTransform,
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> centeredVecTransform
    ) {
        boolean changed = false;
        for (LogisticsSlot ls : slots) {
            if (ls.isOccupied() && com.exotria.createbrasswire.core.port.OffsetTransformUtil.transformConnectionMap(ls.conns, offsetTransform, centeredVecTransform)) {
                changed = true;
            }
        }
        return changed;
    }
    @Override public SlotVisual getSlotVisual(int slot) { return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY; }
    @Override public void setConnection(int slot, String inPort, WireConnection conn) { if (isSlotOccupied(slot)) slots[slot].setConnection(inPort, conn); }
    @Override public boolean removeConnection(int slot, String inPort) { return isSlotOccupied(slot) && slots[slot].removeConnection(inPort); }
    @Override public void removeConnectionInternal(int slot, String inPort) { if (slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS) slots[slot].removeConnectionInternal(inPort); }
    @Override public String getInspectTitle(int slot) { return getSlot(slot).getInspectTitle(); }
    @Override public String getExtraStatusBadge(int slot) { return getSlot(slot).getBadge(); }
    @Override public void appendJadeSummary(List<Component> lines, int slot) { if (isSlotOccupied(slot)) slots[slot].appendJade(lines); }
    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public boolean evaluate(WireEvaluationContext context) { return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].evaluate(context); }

    @Override public String getClipboardKey() { return "create_brasswire_logistics_bridge"; }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        LogisticsSlot ls = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
        if (!ls.filterItem.isEmpty()) tag.put("Filter", ls.filterItem.save(registries));
        tag.putString("DefaultAddress", ls.defaultAddress);
        tag.putInt("DefaultCount", ls.defaultRequestCount);
        tag.putString("Label", ls.label);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("DefaultCount")) return false;
        if (!simulate) {
            LogisticsSlot ls = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
            ls.filterItem = tag.contains("Filter") ? ItemStack.parseOptional(registries, tag.getCompound("Filter")) : ItemStack.EMPTY;
            ls.configure(tag.getString("DefaultAddress"), tag.getInt("DefaultCount"), false, tag.getString("Label"));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (LogisticsSlot ls : slots) {
            if (ls.isOccupied()) list.add(ls.save(registries));
        }
        tag.put("Slots", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (LogisticsSlot ls : slots) ls.clear();
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) slots[idx].load(st, registries);
            }
        } else if (tag.hasUUID("Freq") || tag.contains("DefaultCount")) {
            // Handles fresh LogisticallyLinkedBlockItem placement (which sets top-level "Freq") & v0.2.0 saves
            slots[4].load(tag, registries);
        }
        if (getOccupiedMask() == 0) slots[4].reset(null);
    }
}

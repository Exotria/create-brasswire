package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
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
import com.simibubi.create.Create;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import net.createmod.catnip.data.Couple;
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

/**
 * 3x3 multi-slot native Create {@link IRedstoneLinkable} bridge hosting up to 9 independent
 * wireless Redstone Link frequencies on a single block face.
 */
public class WireRedstoneLinkBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("OutStrength", 0.0),
            PortSpec.numberOutput("InStrength"),
            PortSpec.numberOutput("InActive")
    );

    public final class LinkSlot implements WireNode, IRedstoneLinkable {
        private final int slotIndex;
        private boolean occupied = false;
        private String label = "";
        private boolean receiving = true;
        private ItemStack freqFirst = ItemStack.EMPTY;
        private ItemStack freqSecond = ItemStack.EMPTY;
        private AnalogScaler inputScaler = AnalogScaler.DEFAULT_RAW_EXACT;
        private AnalogScaler outputScaler = AnalogScaler.DEFAULT_RAW;

        private int receivedStrength = 0;
        private int transmittedStrength = 0;
        private int pendingTransmit = 0;
        private boolean hasPendingTransmit = false;
        private boolean registeredInNetwork = false;
        private boolean pendingGraceZero = false;
        private boolean receivedByNetworkInGrace = false;
        private final TransitionRateLimiter rateLimiter = new TransitionRateLimiter();

        private final Map<String, WireConnection> conns = new LinkedHashMap<>();
        private final Map<String, WireValue> cached = new LinkedHashMap<>();
        private final Map<String, WireValue> consts = new LinkedHashMap<>();
        private final Map<String, WireValue> outs = new LinkedHashMap<>();

        LinkSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public boolean isOccupied() { return occupied; }
        public String getLabel() { return label; }
        public boolean isReceivingMode() { return receiving; }
        public ItemStack getFreqFirst() { return freqFirst; }
        public ItemStack getFreqSecond() { return freqSecond; }
        public AnalogScaler getInputScaler() { return inputScaler; }
        public AnalogScaler getOutputScaler() { return outputScaler; }
        public int getReceivedStrengthValue() { return receivedStrength; }

        void reset() {
            clear();
            occupied = true;
        }

        void clear() {
            removeFromLinkNetwork();
            occupied = false;
            label = "";
            receiving = true;
            freqFirst = ItemStack.EMPTY;
            freqSecond = ItemStack.EMPTY;
            inputScaler = AnalogScaler.DEFAULT_RAW_EXACT;
            outputScaler = AnalogScaler.DEFAULT_RAW;
            receivedStrength = 0;
            transmittedStrength = 0;
            pendingTransmit = 0;
            hasPendingTransmit = false;
            pendingGraceZero = false;
            receivedByNetworkInGrace = false;
            conns.clear();
            cached.clear();
            consts.clear();
            outs.clear();
        }

        public SlotVisual toVisual() {
            if (!occupied) return SlotVisual.EMPTY;
            if (receiving) {
                return SlotVisual.of(receivedStrength > 0 ? "rl_rx_on" : "rl_rx_off");
            }
            return SlotVisual.of(transmittedStrength > 0 ? "rl_tx_on" : "rl_tx_off");
        }

        void addToLinkNetwork() {
            if (occupied && level != null && !level.isClientSide && !isRemoved() && !registeredInNetwork) {
                Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, this);
                registeredInNetwork = true;
                Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, this);
            }
        }

        void removeFromLinkNetwork() {
            if (level != null && !level.isClientSide && registeredInNetwork) {
                registeredInNetwork = false;
                Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, this);
            }
        }

        void setFreqFirst(ItemStack stack) {
            removeFromLinkNetwork();
            freqFirst = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
            addToLinkNetwork();
            syncToClientsImmediate();
        }

        void setFreqSecond(ItemStack stack) {
            removeFromLinkNetwork();
            freqSecond = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
            addToLinkNetwork();
            syncToClientsImmediate();
        }

        void configure(boolean receivingMode, boolean clearFreq, AnalogScaler inScaler, AnalogScaler outScaler, String newLabel) {
            removeFromLinkNetwork();
            this.receiving = receivingMode;
            if (clearFreq) {
                freqFirst = ItemStack.EMPTY;
                freqSecond = ItemStack.EMPTY;
            }
            this.inputScaler = inScaler == null ? AnalogScaler.DEFAULT_RAW_EXACT : inScaler;
            this.outputScaler = outScaler == null ? AnalogScaler.DEFAULT_RAW : outScaler;
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            if (this.receiving) {
                transmittedStrength = 0;
                pendingTransmit = 0;
                hasPendingTransmit = false;
            } else {
                receivedStrength = 0;
                updateReceiveOutputs(0);
            }
            addToLinkNetwork();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        boolean tickSlot() {
            if (!occupied || level == null || level.isClientSide) {
                return false;
            }
            boolean keepActive = false;
            if (hasPendingTransmit && !receiving) {
                tryCommitTransmit(pendingTransmit);
                keepActive |= hasPendingTransmit;
            }
            if (pendingGraceZero && receiving) {
                if (com.exotria.createbrasswire.core.logistics.CreateBridgeLogic.isInGracePeriod(
                        loadedAtGameTime, level.getGameTime())) {
                    keepActive = true;
                } else {
                    pendingGraceZero = false;
                    int prevStr = receivedStrength;
                    receivedByNetworkInGrace = false;
                    Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, this);
                    if (!receivedByNetworkInGrace && prevStr > 0) {
                        updateReceiveOutputs(0);
                    }
                }
            }
            return keepActive;
        }

        private void tryCommitTransmit(int target) {
            if (level == null || level.isClientSide) return;
            int clamped = Math.max(0, Math.min(15, target));
            if (clamped == transmittedStrength) {
                hasPendingTransmit = false;
                return;
            }
            int minTicks = BrasswireConfig.SERVER_SPEC.isLoaded()
                    ? BrasswireConfig.SERVER.redstoneMinTransitionTicks.get() : 2;
            long now = level.getGameTime();
            if (!rateLimiter.canTransition(now, minTicks)) {
                pendingTransmit = clamped;
                hasPendingTransmit = true;
                requestActiveTick();
                return;
            }
            transmittedStrength = clamped;
            pendingTransmit = clamped;
            hasPendingTransmit = false;
            rateLimiter.recordTransition(now);
            setChanged();
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, this);
            syncVisualThrottled();
        }

        private void updateReceiveOutputs(int strength) {
            int clamped = Math.max(0, Math.min(15, strength));
            boolean visualChanged = (receivedStrength > 0) != (clamped > 0);
            receivedStrength = clamped;
            double scaled = inputScaler.toWireNumber(clamped);
            boolean c1 = setOut("InStrength", WireValue.ofNumber(scaled));
            boolean c2 = setOut("InActive", WireValue.ofBoolean(clamped > 0));
            if (c1 || c2 || visualChanged) {
                if (c1 || c2) notifyOutputsChanged(slotIndex);
                syncVisualThrottled();
            }
        }

        private boolean setOut(String id, WireValue v) {
            WireValue clean = v == null ? WireValue.ZERO : v;
            return !Objects.equals(outs.put(id, clean), clean);
        }

        // ---- IRedstoneLinkable ----

        @Override public int getTransmittedStrength() { return (occupied && !receiving) ? transmittedStrength : 0; }
        @Override
        public void setReceivedStrength(int power) {
            if (!occupied || !receiving || level == null || level.isClientSide) {
                return;
            }
            if (power == 0
                    && receivedStrength > 0
                    && com.exotria.createbrasswire.core.logistics.CreateBridgeLogic.isInGracePeriod(
                    loadedAtGameTime, level.getGameTime())) {
                pendingGraceZero = true;
                requestActiveTick();
                return;
            }
            pendingGraceZero = false;
            receivedByNetworkInGrace = true;
            updateReceiveOutputs(power);
        }
        @Override public boolean isListening() { return occupied && receiving; }
        @Override public boolean isAlive() { return occupied && !isRemoved() && level != null && level.isLoaded(worldPosition); }

        @Override
        public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
            return Couple.create(
                    RedstoneLinkNetworkHandler.Frequency.of(freqFirst),
                    RedstoneLinkNetworkHandler.Frequency.of(freqSecond)
            );
        }

        @Override
        public BlockPos getLocation() {
            if (level == null) {
                return worldPosition;
            }
            return BlockPos.containing(
                    com.exotria.createbrasswire.compat.sable.SableHelper.projectToGlobal(level, worldPosition));
        }

        // ---- WireNode ----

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
            if (!receiving) {
                double desired = context.getInput("OutStrength").asNumber();
                int nextStrength = outputScaler.toRedstoneStrength(desired, transmittedStrength);
                tryCommitTransmit(nextStrength);
            }
            double scaledIn = inputScaler.toWireNumber(receiving ? receivedStrength : 0);
            boolean c1 = setOut("InStrength", WireValue.ofNumber(scaledIn));
            boolean c2 = setOut("InActive", WireValue.ofBoolean(receiving && receivedStrength > 0));
            return c1 || c2;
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
            String modeTag = receiving ? "RX" : "TX";
            return label.isEmpty()
                    ? prefix + "Wire Redstone Link [" + modeTag + "]"
                    : prefix + label + " [Link " + modeTag + "]";
        }

        String getBadge() {
            return (level != null && rateLimiter.isRateLimited(level.getGameTime())) ? "Rate Limited" : "";
        }

        void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            if (!label.isEmpty()) lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            String f1 = freqFirst.isEmpty() ? "-" : freqFirst.getHoverName().getString();
            String f2 = freqSecond.isEmpty() ? "-" : freqSecond.getHoverName().getString();
            lines.add(Component.literal("Mode: " + (receiving ? "Receive" : "Transmit") + slotTag + " | Freq: [" + f1 + ", " + f2 + "]")
                    .withStyle(ChatFormatting.GOLD));
            int str = receiving ? receivedStrength : transmittedStrength;
            lines.add(Component.literal("Signal: " + str + " / 15").withStyle(ChatFormatting.RED));
        }

        CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            if (!label.isEmpty()) t.putString("Label", label);
            t.putBoolean("Receiving", receiving);
            if (!freqFirst.isEmpty()) t.put("Freq1", freqFirst.save(registries));
            if (!freqSecond.isEmpty()) t.put("Freq2", freqSecond.save(registries));
            t.put("InScaler", RedstoneBridgeBlockEntity.writeScaler(inputScaler));
            t.put("OutScaler", RedstoneBridgeBlockEntity.writeScaler(outputScaler));
            t.putInt("Received", receivedStrength);
            t.putInt("Transmitted", transmittedStrength);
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
            receiving = !t.contains("Receiving") || t.getBoolean("Receiving");
            freqFirst = t.contains("Freq1") ? ItemStack.parseOptional(registries, t.getCompound("Freq1")) : ItemStack.EMPTY;
            freqSecond = t.contains("Freq2") ? ItemStack.parseOptional(registries, t.getCompound("Freq2")) : ItemStack.EMPTY;
            inputScaler = RedstoneBridgeBlockEntity.readScaler(t.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
            outputScaler = RedstoneBridgeBlockEntity.readScaler(t.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
            receivedStrength = Math.max(0, Math.min(15, t.getInt("Received")));
            transmittedStrength = Math.max(0, Math.min(15, t.getInt("Transmitted")));
            pendingTransmit = transmittedStrength;
            readConnectionsTag(t, "Connections", conns);
            readValueMapTag(t, "CachedInputs", cached);
            readValueMapTag(t, "Constants", consts);
            readValueMapTag(t, "Outputs", outs);
        }
    }

    private final LinkSlot[] slots = new LinkSlot[ChipGridGeometry.MAX_SLOTS];
    private long loadedAtGameTime = -1L;

    public WireRedstoneLinkBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_REDSTONE_LINK.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) slots[i] = new LinkSlot(i);
        slots[4].reset();
    }

    public LinkSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (LinkSlot ls : slots) ls.clear();
        slots[clamped].reset();
        slots[clamped].addToLinkNetwork();
        registerInHost();
        syncToClientsImmediate();
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) return false;
        slots[clamped].reset();
        slots[clamped].addToLinkNetwork();
        registerInHost();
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
        syncToClientsImmediate();
        return new ItemStack(ModItems.WIRE_REDSTONE_LINK.get());
    }

    public void setFrequencyFirst(int slot, ItemStack stack) {
        LinkSlot ls = getSlot(slot);
        if (ls.isOccupied()) ls.setFreqFirst(stack);
    }

    public void setFrequencySecond(int slot, ItemStack stack) {
        LinkSlot ls = getSlot(slot);
        if (ls.isOccupied()) ls.setFreqSecond(stack);
    }

    public void configureSlot(int slot, boolean receivingMode, boolean clearFreq, AnalogScaler inScaler, AnalogScaler outScaler, String label) {
        LinkSlot ls = getSlot(slot);
        if (ls.isOccupied()) ls.configure(receivingMode, clearFreq, inScaler, outScaler, label);
    }

    @Override
    public boolean onScheduledActiveTick() {
        boolean anyPending = false;
        for (LinkSlot ls : slots) {
            if (ls.tickSlot()) {
                anyPending = true;
            }
        }
        return anyPending;
    }

    @Override public int getSlotCount() { return ChipGridGeometry.MAX_SLOTS; }
    @Override public boolean isSlotOccupied(int slot) { return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied(); }
    @Override public WireNode getNodeForSlot(int slot) { return isSlotOccupied(slot) ? slots[slot] : null; }
    @Override public SlotVisual getSlotVisual(int slot) { return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY; }
    @Override public void setConnection(int slot, String inPort, WireConnection conn) { if (isSlotOccupied(slot)) slots[slot].setConnection(inPort, conn); }
    @Override public boolean removeConnection(int slot, String inPort) { return isSlotOccupied(slot) && slots[slot].removeConnection(inPort); }
    @Override public void removeConnectionInternal(int slot, String inPort) { if (slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS) slots[slot].removeConnectionInternal(inPort); }

    @Override
    protected boolean transformAllSlotConnections(
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.port.GridPos> offsetTransform,
            java.util.function.UnaryOperator<com.exotria.createbrasswire.core.value.Vec3d> centeredVecTransform
    ) {
        boolean changed = false;
        for (LinkSlot ls : slots) {
            if (ls.isOccupied() && com.exotria.createbrasswire.core.port.OffsetTransformUtil.transformConnectionMap(ls.conns, offsetTransform, centeredVecTransform)) {
                changed = true;
            }
        }
        return changed;
    }
    @Override public String getInspectTitle(int slot) { return getSlot(slot).getInspectTitle(); }
    @Override public String getExtraStatusBadge(int slot) { return getSlot(slot).getBadge(); }
    @Override public void appendJadeSummary(List<Component> lines, int slot) { if (isSlotOccupied(slot)) slots[slot].appendJade(lines); }
    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public boolean evaluate(WireEvaluationContext context) { return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].evaluate(context); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            loadedAtGameTime = level.getGameTime();
        }
        boolean anyHeld = false;
        for (LinkSlot ls : slots) {
            ls.addToLinkNetwork();
            if (ls.isOccupied() && ls.isReceivingMode() && ls.receivedStrength > 0) {
                anyHeld = true;
            }
        }
        if (anyHeld && level != null && !level.isClientSide) {
            requestActiveTick();
        }
    }

    @Override
    public void setRemoved() {
        for (LinkSlot ls : slots) ls.removeFromLinkNetwork();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        for (LinkSlot ls : slots) ls.removeFromLinkNetwork();
        super.onChunkUnloaded();
    }

    @Override public String getClipboardKey() { return "create_brasswire_redstone_link"; }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        LinkSlot ls = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
        tag.putBoolean("Receiving", ls.receiving);
        if (!ls.freqFirst.isEmpty()) tag.put("Freq1", ls.freqFirst.save(registries));
        if (!ls.freqSecond.isEmpty()) tag.put("Freq2", ls.freqSecond.save(registries));
        tag.put("InScaler", RedstoneBridgeBlockEntity.writeScaler(ls.inputScaler));
        tag.put("OutScaler", RedstoneBridgeBlockEntity.writeScaler(ls.outputScaler));
        tag.putString("Label", ls.label);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("Receiving")) return false;
        if (!simulate) {
            LinkSlot ls = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
            ls.removeFromLinkNetwork();
            ls.receiving = tag.getBoolean("Receiving");
            ls.freqFirst = tag.contains("Freq1") ? ItemStack.parseOptional(registries, tag.getCompound("Freq1")) : ItemStack.EMPTY;
            ls.freqSecond = tag.contains("Freq2") ? ItemStack.parseOptional(registries, tag.getCompound("Freq2")) : ItemStack.EMPTY;
            ls.inputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
            ls.outputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
            ls.label = WireValue.truncateString(tag.getString("Label"), 48);
            ls.addToLinkNetwork();
            markDirtyAndSchedule(ls.slotIndex);
            syncToClientsImmediate();
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (LinkSlot ls : slots) {
            if (ls.isOccupied()) list.add(ls.save(registries));
        }
        tag.put("Slots", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (LinkSlot ls : slots) ls.clear();
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) slots[idx].load(st, registries);
            }
        } else if (tag.contains("Receiving")) {
            slots[4].load(tag, registries);
        }
        if (getOccupiedMask() == 0) slots[4].reset();
    }
}

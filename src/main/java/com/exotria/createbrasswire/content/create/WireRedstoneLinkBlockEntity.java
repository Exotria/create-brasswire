package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.io.RedstoneBridgeBlockEntity;
import com.exotria.createbrasswire.core.analog.AnalogScaler;
import com.exotria.createbrasswire.core.analog.TransitionRateLimiter;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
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
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Native Create {@link IRedstoneLinkable} bridge connecting Brasswire signals to Create's
 * wireless Redstone Link network with exact 0-15 analog scaling, hysteresis, and rate limiting.
 */
public class WireRedstoneLinkBlockEntity extends AbstractWireBlockEntity
        implements IRedstoneLinkable, ClipboardCloneable {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("OutStrength", 0.0),
            PortSpec.numberOutput("InStrength"),
            PortSpec.numberOutput("InActive")
    );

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

    private final TransitionRateLimiter rateLimiter = new TransitionRateLimiter();

    public WireRedstoneLinkBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_REDSTONE_LINK.get(), pos, state);
    }

    public boolean isReceivingMode() {
        return receiving;
    }

    public ItemStack getFreqFirst() {
        return freqFirst;
    }

    public ItemStack getFreqSecond() {
        return freqSecond;
    }

    public AnalogScaler getInputScaler() {
        return inputScaler;
    }

    public AnalogScaler getOutputScaler() {
        return outputScaler;
    }

    public int getReceivedStrengthValue() {
        return receivedStrength;
    }

    public void setFrequencyFirst(ItemStack stack) {
        removeFromLinkNetwork();
        this.freqFirst = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
        addToLinkNetwork();
        syncToClientsImmediate();
    }

    public void setFrequencySecond(ItemStack stack) {
        removeFromLinkNetwork();
        this.freqSecond = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
        addToLinkNetwork();
        syncToClientsImmediate();
    }

    public void configure(
            boolean receivingMode,
            boolean clearFreq,
            AnalogScaler inScaler,
            AnalogScaler outScaler,
            String label
    ) {
        removeFromLinkNetwork();
        this.receiving = receivingMode;
        if (clearFreq) {
            this.freqFirst = ItemStack.EMPTY;
            this.freqSecond = ItemStack.EMPTY;
        }
        this.inputScaler = inScaler == null ? AnalogScaler.DEFAULT_RAW_EXACT : inScaler;
        this.outputScaler = outScaler == null ? AnalogScaler.DEFAULT_RAW : outScaler;
        this.customLabel = WireValue.truncateString(label == null ? "" : label.trim(), 48);
        if (this.receiving) {
            this.transmittedStrength = 0;
            this.pendingTransmit = 0;
            this.hasPendingTransmit = false;
        } else {
            this.receivedStrength = 0;
            updateReceiveOutputs(0);
        }
        addToLinkNetwork();
        markDirtyAndSchedule();
        syncToClientsImmediate();
    }

    private void addToLinkNetwork() {
        if (level != null && !level.isClientSide && !isRemoved()) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, this);
            registeredInNetwork = true;
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, this);
        }
    }

    private void removeFromLinkNetwork() {
        if (level != null && !level.isClientSide && registeredInNetwork) {
            registeredInNetwork = false;
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, this);
        }
    }

    public void serverTick() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (hasPendingTransmit && !receiving) {
            tryCommitTransmit(pendingTransmit);
        }
    }

    private void tryCommitTransmit(int target) {
        if (level == null || level.isClientSide) {
            return;
        }
        int clamped = Math.max(0, Math.min(15, target));
        if (clamped == transmittedStrength) {
            hasPendingTransmit = false;
            return;
        }
        int minTicks = BrasswireConfig.SERVER_SPEC.isLoaded()
                ? BrasswireConfig.SERVER.redstoneMinTransitionTicks.get()
                : 2;
        long now = level.getGameTime();
        if (!rateLimiter.canTransition(now, minTicks)) {
            pendingTransmit = clamped;
            hasPendingTransmit = true;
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
        receivedStrength = clamped;
        double scaled = inputScaler.toWireNumber(clamped);
        boolean c1 = setOutputValue("InStrength", WireValue.ofNumber(scaled));
        boolean c2 = setOutputValue("InActive", WireValue.ofBoolean(clamped > 0));
        if (c1 || c2) {
            notifyOutputsChanged();
            syncVisualThrottled();
        }
    }

    // ---- IRedstoneLinkable ----

    @Override
    public int getTransmittedStrength() {
        return receiving ? 0 : transmittedStrength;
    }

    @Override
    public void setReceivedStrength(int power) {
        if (receiving && level != null && !level.isClientSide) {
            updateReceiveOutputs(power);
        }
    }

    @Override
    public boolean isListening() {
        return receiving;
    }

    @Override
    public boolean isAlive() {
        return !isRemoved() && level != null && level.isLoaded(worldPosition);
    }

    @Override
    public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey() {
        return Couple.create(
                RedstoneLinkNetworkHandler.Frequency.of(freqFirst),
                RedstoneLinkNetworkHandler.Frequency.of(freqSecond)
        );
    }

    @Override
    public BlockPos getLocation() {
        return worldPosition;
    }

    // ---- WireNode ----

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        if (!receiving) {
            double desired = context.getInput("OutStrength").asNumber();
            int nextStrength = outputScaler.toRedstoneStrength(desired, transmittedStrength);
            tryCommitTransmit(nextStrength);
        }
        double scaledIn = inputScaler.toWireNumber(receiving ? receivedStrength : 0);
        boolean c1 = setOutputValue("InStrength", WireValue.ofNumber(scaledIn));
        boolean c2 = setOutputValue("InActive", WireValue.ofBoolean(receiving && receivedStrength > 0));
        return c1 || c2;
    }

    @Override
    public String getInspectTitle() {
        String modeTag = receiving ? "RX" : "TX";
        return customLabel.isEmpty()
                ? "Wire Redstone Link [" + modeTag + "]"
                : customLabel + " [Link " + modeTag + "]";
    }

    @Override
    public String getExtraStatusBadge() {
        if (level != null && rateLimiter.isRateLimited(level.getGameTime())) {
            return "Rate Limited";
        }
        return "";
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        if (!customLabel.isEmpty()) {
            lines.add(Component.literal("Label: " + customLabel).withStyle(ChatFormatting.GRAY));
        }
        String f1 = freqFirst.isEmpty() ? "-" : freqFirst.getHoverName().getString();
        String f2 = freqSecond.isEmpty() ? "-" : freqSecond.getHoverName().getString();
        lines.add(Component.literal("Mode: " + (receiving ? "Receive" : "Transmit") + " | Freq: [" + f1 + ", " + f2 + "]")
                .withStyle(ChatFormatting.GOLD));
        int str = receiving ? receivedStrength : transmittedStrength;
        lines.add(Component.literal("Signal: " + str + " / 15").withStyle(ChatFormatting.RED));
    }

    // ---- Lifecycle ----

    @Override
    public void onLoad() {
        super.onLoad();
        addToLinkNetwork();
    }

    @Override
    public void setRemoved() {
        removeFromLinkNetwork();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        removeFromLinkNetwork();
        super.onChunkUnloaded();
    }

    // ---- Create Clipboard ----

    @Override
    public String getClipboardKey() {
        return "create_brasswire_redstone_link";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        tag.putBoolean("Receiving", receiving);
        if (!freqFirst.isEmpty()) {
            tag.put("Freq1", freqFirst.save(registries));
        }
        if (!freqSecond.isEmpty()) {
            tag.put("Freq2", freqSecond.save(registries));
        }
        tag.put("InScaler", RedstoneBridgeBlockEntity.writeScaler(inputScaler));
        tag.put("OutScaler", RedstoneBridgeBlockEntity.writeScaler(outputScaler));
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
        if (!tag.contains("Receiving")) {
            return false;
        }
        if (!simulate) {
            removeFromLinkNetwork();
            this.receiving = tag.getBoolean("Receiving");
            this.freqFirst = tag.contains("Freq1")
                    ? ItemStack.parseOptional(registries, tag.getCompound("Freq1"))
                    : ItemStack.EMPTY;
            this.freqSecond = tag.contains("Freq2")
                    ? ItemStack.parseOptional(registries, tag.getCompound("Freq2"))
                    : ItemStack.EMPTY;
            this.inputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
            this.outputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
            this.customLabel = WireValue.truncateString(tag.getString("Label"), 48);
            addToLinkNetwork();
            markDirtyAndSchedule();
            syncToClientsImmediate();
        }
        return true;
    }

    // ---- NBT ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Receiving", receiving);
        if (!freqFirst.isEmpty()) {
            tag.put("Freq1", freqFirst.save(registries));
        }
        if (!freqSecond.isEmpty()) {
            tag.put("Freq2", freqSecond.save(registries));
        }
        tag.put("InScaler", RedstoneBridgeBlockEntity.writeScaler(inputScaler));
        tag.put("OutScaler", RedstoneBridgeBlockEntity.writeScaler(outputScaler));
        tag.putInt("Received", receivedStrength);
        tag.putInt("Transmitted", transmittedStrength);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        receiving = !tag.contains("Receiving") || tag.getBoolean("Receiving");
        freqFirst = tag.contains("Freq1")
                ? ItemStack.parseOptional(registries, tag.getCompound("Freq1"))
                : ItemStack.EMPTY;
        freqSecond = tag.contains("Freq2")
                ? ItemStack.parseOptional(registries, tag.getCompound("Freq2"))
                : ItemStack.EMPTY;
        inputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("InScaler"), AnalogScaler.DEFAULT_RAW_EXACT);
        outputScaler = RedstoneBridgeBlockEntity.readScaler(tag.getCompound("OutScaler"), AnalogScaler.DEFAULT_RAW);
        receivedStrength = Math.max(0, Math.min(15, tag.getInt("Received")));
        transmittedStrength = Math.max(0, Math.min(15, tag.getInt("Transmitted")));
        pendingTransmit = transmittedStrength;
        hasPendingTransmit = false;
    }
}

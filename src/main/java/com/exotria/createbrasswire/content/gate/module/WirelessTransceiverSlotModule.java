package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry;
import com.exotria.createbrasswire.core.wireless.WirelessTransceiverRegistry.ReceiveState;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 3x3 {@code Short-Range Keyed Wireless Transceiver} ({@code chip:wireless_transceiver}).
 *
 * <p>Bidirectional typed ({@code ANY}) wireless link keyed by a private {@code NetworkKey} +
 * {@code Channel (0..999)} within {@code 8..128} blocks (default {@code 64}m, Sable-aware).
 * Right-click with a blank Brass Punchcard to stamp a Sync Key Card, then right-click a partner
 * transceiver to pair them instantly. Zero idle TPS when stationary.
 */
public final class WirelessTransceiverSlotModule implements ChipSlotModule {

    private static final int SUBLEVEL_POLL_TICKS = 4;
    private static final int SYNC_CARD_STRIPE_RGB = 0x4CE0D8;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Tx"),
            PortSpec.stringInput("Key"),
            PortSpec.numberInput("Channel", 0.0).asAdvanced(),
            PortSpec.numberInput("Range", WirelessTransceiverRegistry.DEFAULT_RANGE).asAdvanced(),
            PortSpec.numberInput("OpenBand", 0.0).asAdvanced(),

            PortSpec.anyOutput("Rx"),
            PortSpec.numberOutput("SignalStrength"),
            PortSpec.numberOutput("Linked")
    );

    private String storedKey = "";
    private int storedChannel = 0;
    private boolean storedOpenBand = false;

    private String wiredKey = "";
    private int effectiveChannel = 0;
    private double effectiveRange = WirelessTransceiverRegistry.DEFAULT_RANGE;
    private boolean wiredOpenBand = false;
    private boolean txConnected = false;
    private WireValue lastTxValue = WireValue.ZERO;

    private boolean linked = false;
    private double lastSignal = 0.0;

    private String registeredDim = "";
    private String registeredKey = "";
    private int registeredChannel = 0;

    @Override
    public ChipSlotKind kind() { return ChipSlotKind.WIRELESS_TRANSCEIVER; }

    @Override
    public String catalogEntryId() { return "chip:wireless_transceiver"; }

    @Override
    public ChipTier chipTier() { return ChipTier.TIER_2; }

    @Override
    public Item dropItem() { return ModItems.WIRE_GATE.get(); }

    @Override
    public boolean hasDedicatedBlockItem() { return false; }

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public SlotVisual toVisual() {
        if (linked && txConnected) {
            return new SlotVisual(true, "wireless_transceiver_tx", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true);
        }
        if (linked) {
            return new SlotVisual(true, "wireless_transceiver_linked", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true);
        }
        return SlotVisual.of("wireless_transceiver_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label) || !storedKey.isEmpty() || storedChannel != 0 || storedOpenBand;
    }

    private boolean isEffectiveOpenBand(ChipModuleHost host, int slotIndex) {
        if (host.hasSlotInputConnection(slotIndex, "OpenBand")) {
            return wiredOpenBand;
        }
        return storedOpenBand || wiredOpenBand;
    }

    private String resolveEffectiveKey(ChipModuleHost host, int slotIndex) {
        if (isEffectiveOpenBand(host, slotIndex)) {
            return WirelessTransceiverRegistry.OPEN_BAND_KEY;
        }
        String w = WirelessTransceiverRegistry.sanitizeKey(wiredKey);
        if (!w.isEmpty()) {
            return w;
        }
        String s = WirelessTransceiverRegistry.sanitizeKey(storedKey);
        if (!s.isEmpty()) {
            return s;
        }
        return WirelessTransceiverRegistry.sanitizeKey(host.getSlotLabel(slotIndex));
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() && player.isShiftKeyDown()) {
            if (host.hostLevel() instanceof ServerLevel sl) {
                storedOpenBand = !storedOpenBand;
                syncBusAndOutputs(host, slotIndex, sl);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                sl.playSound(null, host.hostPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.45f, storedOpenBand ? 1.35f : 0.85f);
                player.displayClientMessage(Component.translatable(
                        storedOpenBand ? "message.create_brasswire.wireless_open_band_on"
                                : "message.create_brasswire.wireless_open_band_off"), true);
            }
            return InteractionResult.sidedSuccess(host.hostLevel() != null && host.hostLevel().isClientSide);
        }
        if (!(held.getItem() instanceof BrassPunchcardItem)) {
            return InteractionResult.PASS;
        }
        if (host.hostLevel() instanceof ServerLevel sl) {
            PunchcardData card = BrassPunchcardItem.getCardData(held);
            if (card.isBlank()) {
                // Stamp a Sync Key Card from this transceiver (auto-generating a unique key if blank)
                String key = resolveEffectiveKey(host, slotIndex);
                if (key.isEmpty()) {
                    int code = Math.floorMod((int) (sl.getGameTime() * 31L + host.hostPos().hashCode() + slotIndex * 997), 9000) + 1000;
                    key = "BW-" + code;
                    storedKey = key;
                    host.markPersistenceDirty();
                }
                int ch = host.hasSlotInputConnection(slotIndex, "Channel") ? effectiveChannel : storedChannel;
                PunchcardData stamped = new PunchcardData(
                        PunchcardData.SCHEMA_VERSION,
                        PunchcardData.CardKind.PUNCHED,
                        "Sync: " + key,
                        SYNC_CARD_STRIPE_RGB,
                        List.of(WireValue.ofString(key), WireValue.ofNumber(ch)),
                        2,
                        0,
                        PunchcardData.CorruptionMode.OFFSET,
                        0.0
                );
                BrassPunchcardItem.setCardData(held, stamped);
                syncBusAndOutputs(host, slotIndex, sl);
                sl.playSound(null, host.hostPos(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.5f, 1.35f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.wireless_key_stamped", key, ch), true);
                return InteractionResult.SUCCESS;
            }
            if (card.kind() == PunchcardData.CardKind.PUNCHED && !card.values().isEmpty()) {
                String cardKey = WirelessTransceiverRegistry.sanitizeKey(card.values().get(0).asString());
                if (!cardKey.isEmpty()) {
                    storedKey = cardKey;
                    if (card.values().size() >= 2) {
                        storedChannel = WirelessTransceiverRegistry.clampChannel(card.values().get(1).asNumber());
                    }
                    syncBusAndOutputs(host, slotIndex, sl);
                    host.markPersistenceDirty();
                    host.syncClientsImmediate();
                    sl.playSound(null, host.hostPos(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.55f, 1.4f);
                    player.displayClientMessage(Component.translatable(
                            "message.create_brasswire.wireless_key_paired", storedKey, storedChannel), true);
                    return InteractionResult.SUCCESS;
                }
            }
        }
        return InteractionResult.sidedSuccess(host.hostLevel() != null && host.hostLevel().isClientSide);
    }

    private void syncBusAndOutputs(ChipModuleHost host, int slotIndex, ServerLevel sl) {
        if (host.isContraptionHost()) {
            return;
        }
        String dim = sl.dimension().location().toString();
        NodeAddr selfAddr = NodeAddr.of(PosUtil.toGrid(host.hostPos()), slotIndex);
        String effKey = resolveEffectiveKey(host, slotIndex);
        int effCh = host.hasSlotInputConnection(slotIndex, "Channel") ? effectiveChannel : storedChannel;

        // Unregister old bus binding if dimension/key/channel changed
        if (!registeredKey.isEmpty()
                && (!registeredDim.equals(dim) || !registeredKey.equals(effKey) || registeredChannel != effCh)) {
            List<Runnable> oldPeers = WirelessTransceiverRegistry.unregister(
                    registeredDim, registeredKey, registeredChannel, selfAddr);
            for (Runnable r : oldPeers) {
                r.run();
            }
            registeredDim = "";
            registeredKey = "";
            registeredChannel = 0;
        }

        Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(host.hostPos()));
        Vec3d worldPos = new Vec3d(global.x, global.y, global.z);

        if (!effKey.isEmpty()) {
            Runnable notifySelf = () -> host.registerAndScheduleSlot(slotIndex);
            List<Runnable> peers = WirelessTransceiverRegistry.registerOrUpdate(
                    dim, effKey, effCh, selfAddr, worldPos, effectiveRange, txConnected, lastTxValue, notifySelf);
            registeredDim = dim;
            registeredKey = effKey;
            registeredChannel = effCh;
            for (Runnable r : peers) {
                r.run();
            }
        }

        ReceiveState rx = effKey.isEmpty()
                ? ReceiveState.UNLINKED
                : WirelessTransceiverRegistry.resolveReceive(dim, effKey, effCh, selfAddr, worldPos, effectiveRange);

        boolean visualChanged = linked != rx.linked();
        linked = rx.linked();
        lastSignal = rx.signalStrength();

        boolean outChanged = false;
        outChanged |= host.setSlotOutput(slotIndex, "Rx", rx.rxValue());
        outChanged |= host.setSlotOutput(slotIndex, "SignalStrength", WireValue.ofNumber(lastSignal));
        outChanged |= host.setSlotOutput(slotIndex, "Linked", WireValue.ofBoolean(linked));
        if (outChanged) {
            host.notifySlotOutputsChanged(slotIndex);
        }
        if (visualChanged) {
            host.syncVisualsThrottled();
        }
    }

    private void unregisterSelf(ChipModuleHost host, int slotIndex) {
        if (!registeredKey.isEmpty()) {
            NodeAddr selfAddr = NodeAddr.of(PosUtil.toGrid(host.hostPos()), slotIndex);
            List<Runnable> peers = WirelessTransceiverRegistry.unregister(
                    registeredDim, registeredKey, registeredChannel, selfAddr);
            registeredDim = "";
            registeredKey = "";
            registeredChannel = 0;
            for (Runnable r : peers) {
                r.run();
            }
        }
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            syncBusAndOutputs(host, slotIndex, sl);
        }
    }

    @Override
    public void onAddedToBoard(ChipModuleHost host, int slotIndex) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            syncBusAndOutputs(host, slotIndex, sl);
        }
    }

    @Override
    public void onServerUnload(ChipModuleHost host, int slotIndex) {
        unregisterSelf(host, slotIndex);
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        unregisterSelf(host, slotIndex);
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        txConnected = host.hasSlotInputConnection(slotIndex, "Tx");
        lastTxValue = txConnected ? context.getInput("Tx") : WireValue.ZERO;
        wiredKey = WirelessTransceiverRegistry.sanitizeKey(context.getInput("Key").asString());
        effectiveChannel = WirelessTransceiverRegistry.clampChannel(context.getInput("Channel").asNumber());
        effectiveRange = WirelessTransceiverRegistry.clampRange(context.getInput("Range").asNumber());
        wiredOpenBand = context.getInput("OpenBand").asBoolean();

        if (host.hostLevel() instanceof ServerLevel sl) {
            syncBusAndOutputs(host, slotIndex, sl);
        }
        return false; // syncBusAndOutputs already notifies downstream when outputs actually change
    }

    @Override
    public int requiredPollIntervalTicks(ChipModuleHost host) {
        if (host.isContraptionHost()) {
            return 0;
        }
        if (host.hostLevel() instanceof ServerLevel sl && SableHelper.isInSubLevel(sl, host.hostPos())) {
            return SUBLEVEL_POLL_TICKS;
        }
        return 0;
    }

    @Override
    public void onScheduledPoll(ChipModuleHost host, int slotIndex, long gameTime) {
        if (host.hostLevel() instanceof ServerLevel sl) {
            syncBusAndOutputs(host, slotIndex, sl);
        }
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        if (!storedKey.isEmpty()) {
            tag.putString("WirelessKey", storedKey);
        }
        if (storedChannel != 0) {
            tag.putInt("WirelessChannel", storedChannel);
        }
        if (storedOpenBand) {
            tag.putBoolean("WirelessOpenBand", true);
        }
        tag.putBoolean("WirelessLinked", linked);
        tag.putBoolean("WirelessTx", txConnected);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        storedKey = tag.contains("WirelessKey", Tag.TAG_STRING)
                ? WirelessTransceiverRegistry.sanitizeKey(tag.getString("WirelessKey")) : "";
        storedChannel = tag.contains("WirelessChannel", Tag.TAG_INT)
                ? WirelessTransceiverRegistry.clampChannel(tag.getInt("WirelessChannel")) : 0;
        storedOpenBand = tag.getBoolean("WirelessOpenBand");
        linked = tag.getBoolean("WirelessLinked");
        txConnected = tag.getBoolean("WirelessTx");
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("WirelessLinked");
        tag.remove("WirelessTx");
    }

    @Override
    public boolean applyClientConfig(ChipModuleHost host, int slotIndex, CompoundTag config, @Nullable ServerPlayer sender) {
        boolean changed = false;
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
            changed = true;
        }
        if (config.contains("WirelessKey", Tag.TAG_STRING)) {
            storedKey = WirelessTransceiverRegistry.sanitizeKey(config.getString("WirelessKey"));
            changed = true;
        }
        if (config.contains("WirelessChannel", Tag.TAG_INT)) {
            storedChannel = WirelessTransceiverRegistry.clampChannel(config.getInt("WirelessChannel"));
            changed = true;
        }
        if (config.contains("WirelessOpenBand")) {
            storedOpenBand = config.getBoolean("WirelessOpenBand");
            changed = true;
        }
        if (changed && host.hostLevel() instanceof ServerLevel sl) {
            syncBusAndOutputs(host, slotIndex, sl);
        }
        return changed;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        if (storedKey.isEmpty() && storedChannel == 0 && !storedOpenBand && (label == null || label.isEmpty())) {
            return false;
        }
        tag.putString("WirelessKey", storedKey);
        tag.putInt("WirelessChannel", storedChannel);
        tag.putBoolean("WirelessOpenBand", storedOpenBand);
        if (label != null && !label.isEmpty()) {
            tag.putString("Label", label);
        }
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
        if (!tag.contains("WirelessKey", Tag.TAG_STRING)
                && !tag.contains("WirelessChannel", Tag.TAG_INT)
                && !tag.contains("WirelessOpenBand")) {
            return false;
        }
        if (simulate) {
            return true;
        }
        if (tag.contains("WirelessKey", Tag.TAG_STRING)) {
            storedKey = WirelessTransceiverRegistry.sanitizeKey(tag.getString("WirelessKey"));
        }
        if (tag.contains("WirelessChannel", Tag.TAG_INT)) {
            storedChannel = WirelessTransceiverRegistry.clampChannel(tag.getInt("WirelessChannel"));
        }
        if (tag.contains("WirelessOpenBand")) {
            storedOpenBand = tag.getBoolean("WirelessOpenBand");
        }
        if (tag.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(tag.getString("Label")));
        }
        if (host.hostLevel() instanceof ServerLevel sl) {
            syncBusAndOutputs(host, slotIndex, sl);
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        return (label == null || label.isEmpty())
                ? slotPrefix + "Wireless Transceiver"
                : slotPrefix + "Wireless [" + label + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String key = resolveEffectiveKey(host, slotIndex);
        int ch = host.hasSlotInputConnection(slotIndex, "Channel") ? effectiveChannel : storedChannel;
        String header = label.isEmpty() ? "Wireless Transceiver" : "Wireless (" + label + ")";
        lines.add(Component.literal(slotTag + header).withStyle(ChatFormatting.GOLD));
        if (WirelessTransceiverRegistry.isOpenBandKey(key)) {
            lines.add(Component.literal("Mode: [OPEN BAND] Ch:" + ch
                            + (linked ? String.format(Locale.ROOT, " [LINKED %.0f%%]", lastSignal * 100.0) : " [BROADCASTING]"))
                    .withStyle(linked ? ChatFormatting.AQUA : ChatFormatting.YELLOW));
        } else if (key.isEmpty()) {
            lines.add(Component.literal("Key: <unset — click w/ Punchcard or Shift+Click for Open-Band>").withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.literal("Key: \"" + key + "\" Ch:" + ch
                            + (linked ? String.format(Locale.ROOT, " [LINKED %.0f%%]", lastSignal * 100.0) : " [SEARCHING]"))
                    .withStyle(linked ? ChatFormatting.AQUA : ChatFormatting.DARK_GRAY));
        }
    }
}

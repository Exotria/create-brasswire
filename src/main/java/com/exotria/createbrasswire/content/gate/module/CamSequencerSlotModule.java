package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.content.punchcard.PunchcardDataNbt;
import com.exotria.createbrasswire.content.sequencer.CamSequencerNbt;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerEngine;
import com.exotria.createbrasswire.core.sequencer.CamSequencerPunchcardCodec;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Tier 2 polymorphic 3x3 panel module for the Brass Cam-Drum Sequencer ({@code CamSequencer}).
 *
 * <p>Runs identically on stationary 3x3 {@code WireGateBlockEntity} panels and moving Create
 * contraptions using {@link CamSequencerEngine}, hosts a physical 1-slot Brass Punchcard cartridge
 * (with atomic eject/drop and zero SavedChip/Clipboard item duplication), and uses a static base
 * sprite ({@code cam_sequencer_bg}) so live playhead sweeps render via {@code MiniReadoutRenderer}
 * with zero chunk remeshes.
 */
public final class CamSequencerSlotModule implements ChipSlotModule {

    private static final String KEY_HAS_CARD = "HasCard";
    private static final String KEY_CARD_HD = "CardHd";
    private static final String KEY_CARD_DATA = "CardData";
    private static final String KEY_CLIPBOARD_MARKER = "CamSeqCopy";

    private CamSequencerData data = CamSequencerData.emptyDefault();
    private final CamSequencerEngine.RuntimeState runtimeState = new CamSequencerEngine.RuntimeState();

    // Physical 1-slot Brass Punchcard cartridge (stripped from SavedChipData & Clipboard so cloning never dupes cards)
    private boolean hasCartridge = false;
    private boolean cartridgeHighDensity = false;
    private PunchcardData cartridgeData = PunchcardData.BLANK;

    public CamSequencerData getData() {
        return data;
    }

    public int getActiveStep() {
        return runtimeState.activeStep();
    }

    public boolean isRunning() {
        return runtimeState.running();
    }

    public boolean isManualPlaying() {
        return runtimeState.manualPlaying();
    }

    public boolean hasCartridge() {
        return hasCartridge;
    }

    public boolean isCartridgeHighDensity() {
        return cartridgeHighDensity;
    }

    public PunchcardData getCartridgeData() {
        return cartridgeData;
    }

    /** Reconstructs the physical Brass Punchcard ItemStack currently seated in the cartridge slot. */
    public ItemStack buildCartridgeStack() {
        if (!hasCartridge) {
            return ItemStack.EMPTY;
        }
        Item item = cartridgeHighDensity
                ? ModItems.HIGH_DENSITY_PUNCHCARD.get()
                : ModItems.BRASS_PUNCHCARD.get();
        ItemStack stack = new ItemStack(item);
        BrassPunchcardItem.setCardData(stack, cartridgeData);
        return stack;
    }

    /** Drops any seated Brass Punchcard cartridge into the world and clears the slot (anti-dupe safe). */
    public void dropCartridgeIfPresent(@Nullable Level level, BlockPos pos) {
        if (!hasCartridge) {
            return;
        }
        ItemStack drop = buildCartridgeStack();
        clearCartridge();
        if (level != null && !level.isClientSide && !drop.isEmpty()) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
        }
    }

    private void clearCartridge() {
        hasCartridge = false;
        cartridgeHighDensity = false;
        cartridgeData = PunchcardData.BLANK;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.CAM_SEQUENCER;
    }

    @Override
    public String catalogEntryId() {
        return "chip:cam_sequencer";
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
        return CamSequencerData.PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        // Static base sprite so playhead sweeps never trigger chunk remeshes; MiniReadoutRenderer draws live pins.
        return SlotVisual.of("cam_sequencer_bg");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return !data.isDefaultEmpty()
                || (label != null && !label.isBlank())
                || (constants != null && !constants.isEmpty());
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        // If playback was active before unload, schedule evaluation on load without jumping elapsed time.
        if (runtimeState.running() || runtimeState.manualPlaying() || runtimeState.oneShotActive()) {
            host.registerAndScheduleSlot(slotIndex);
        }
    }

    @Override
    public void onRemovedFromBoard(ChipModuleHost host, int slotIndex) {
        if (!host.isContraptionHost()) {
            dropCartridgeIfPresent(host.hostLevel(), host.hostPos());
        }
    }

    @Override
    public InteractionResult onActivate(ChipModuleHost host, int slotIndex, Player player) {
        Level level = host.hostLevel();
        if (level == null || host.isContraptionHost()) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getMainHandItem();
        if (held.getItem() instanceof BrassPunchcardItem) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                handlePunchcardRightClick(host, slotIndex, sp, InteractionHand.MAIN_HAND);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    private void handlePunchcardRightClick(
            ChipModuleHost host,
            int slotIndex,
            ServerPlayer player,
            InteractionHand hand
    ) {
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof BrassPunchcardItem cardItem)) {
            return;
        }
        PunchcardData incoming = BrassPunchcardItem.getCardData(held);
        if (incoming.isCorrupted()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_corrupted"), true);
            return;
        }

        // Shift+Right-click with a blank card stamps the current timeline directly onto the held card
        if (player.isShiftKeyDown() && incoming.isBlank()) {
            String cardName = host.getSlotLabel(slotIndex);
            if (cardName.isEmpty()) {
                cardName = "Cam-Drum Sequence";
            }
            PunchcardData stamped = CamSequencerPunchcardCodec.exportToPunchcard(
                    data, cardName, incoming.stripeColorRgb());
            ItemStack single = held.copyWithCount(1);
            BrassPunchcardItem.setCardData(single, stamped);
            if (held.getCount() == 1) {
                player.setItemInHand(hand, single);
            } else {
                held.shrink(1);
                giveOrDrop(player, single);
            }
            playClickSound(host, 1.35f);
            player.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_stamped",
                    stamped.cardName()), true);
            return;
        }

        // Insert into 1-slot cartridge (returning any existing card cleanly)
        ItemStack previous = buildCartridgeStack();
        hasCartridge = true;
        cartridgeHighDensity = cardItem.isMacroCapable();
        cartridgeData = incoming;
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        if (!previous.isEmpty()) {
            giveOrDrop(player, previous);
        }

        if (!incoming.isBlank()) {
            CamSequencerData imported = CamSequencerPunchcardCodec.importFromPunchcard(incoming);
            if (imported != null) {
                data = imported;
                runtimeState.resetTransport();
                host.registerAndScheduleSlot(slotIndex);
                playClickSound(host, 1.25f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_loaded",
                        incoming.cardName().isEmpty() ? "Punchcard" : incoming.cardName()), true);
            } else {
                playClickSound(host, 0.9f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_inserted_blank"), true);
            }
        } else {
            playClickSound(host, 1.05f);
            player.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_inserted_blank"), true);
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        int prevStep = runtimeState.activeStep();
        boolean prevRunning = runtimeState.running();

        CamSequencerEngine.EvalOutput out = CamSequencerEngine.evaluate(data, runtimeState, context);

        boolean changed = false;
        for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
            changed |= host.setSlotOutput(slotIndex, "Out_" + (i + 1), WireValue.ofNumber(out.trackOutput(i)));
        }
        changed |= host.setSlotOutput(slotIndex, "ActiveStep", WireValue.ofNumber(out.activeStep()));
        changed |= host.setSlotOutput(slotIndex, "Running", WireValue.ofBoolean(out.running()));
        changed |= host.setSlotOutput(slotIndex, "Finished", WireValue.ofBoolean(out.finished()));

        if (out.activeStep() != prevStep || out.running() != prevRunning) {
            host.markPersistenceDirty();
            host.syncVisualsThrottled();
        } else if (changed) {
            host.markPersistenceDirty();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        CamSequencerNbt.writeConfigToTag(tag, data);
        if (hasCartridge) {
            tag.putBoolean(KEY_HAS_CARD, true);
            tag.putBoolean(KEY_CARD_HD, cartridgeHighDensity);
            tag.put(KEY_CARD_DATA, PunchcardDataNbt.toTag(cartridgeData));
        }
        if (clientSync) {
            CamSequencerNbt.writeClientPlayheadSummary(tag, runtimeState);
        } else {
            CamSequencerNbt.writeServerRuntimeToTag(tag, runtimeState);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        data = CamSequencerNbt.readConfigFromTag(tag);
        if (tag.getBoolean(KEY_HAS_CARD)) {
            hasCartridge = true;
            cartridgeHighDensity = tag.getBoolean(KEY_CARD_HD);
            cartridgeData = tag.contains(KEY_CARD_DATA, Tag.TAG_COMPOUND)
                    ? PunchcardDataNbt.fromTag(tag.getCompound(KEY_CARD_DATA))
                    : PunchcardData.BLANK;
        } else {
            clearCartridge();
        }
        CamSequencerNbt.readRuntimeFromTag(tag, runtimeState);
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        CamSequencerNbt.stripTransientKeys(tag);
        // Never duplicate a physical Punchcard item inside SavedChipData / Clipboard / Pick-Block
        tag.remove(KEY_HAS_CARD);
        tag.remove(KEY_CARD_HD);
        tag.remove(KEY_CARD_DATA);
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        if (config == null) {
            return false;
        }
        String action = config.getString("Action");
        if (config.contains("Label")) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }

        switch (action) {
            case "save_timeline" -> {
                data = CamSequencerNbt.readConfigFromTag(config);
                if (runtimeState.activeStep() >= data.stepCount()) {
                    runtimeState.setActiveStep(0);
                    runtimeState.setPhase(0.0);
                }
                host.markPersistenceDirty();
                host.registerAndScheduleSlot(slotIndex);
                host.syncClientsImmediate();
                return true;
            }
            case "transport" -> {
                String cmd = config.getString("Cmd");
                switch (cmd) {
                    case "play" -> runtimeState.startManualPlayback(data);
                    case "stop" -> runtimeState.stopManualPlayback();
                    case "reset" -> runtimeState.resetTransport();
                    case "step" -> {
                        runtimeState.stopManualPlayback();
                        int next = (runtimeState.activeStep() + 1) % Math.max(1, data.stepCount());
                        runtimeState.setActiveStep(next);
                        runtimeState.setPhase(next);
                    }
                    default -> {
                        return false;
                    }
                }
                host.markPersistenceDirty();
                host.registerAndScheduleSlot(slotIndex);
                host.syncClientsImmediate();
                return true;
            }
            case "insert_hand_card" -> {
                if (sender == null) {
                    return false;
                }
                InteractionHand cardHand = findHeldPunchcardHand(sender);
                if (cardHand == null) {
                    sender.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_hold_card"), true);
                    return true;
                }
                handlePunchcardRightClick(host, slotIndex, sender, cardHand);
                return true;
            }
            case "eject_card" -> {
                if (!hasCartridge) {
                    return true;
                }
                ItemStack out = buildCartridgeStack();
                clearCartridge();
                if (sender != null) {
                    giveOrDrop(sender, out);
                } else if (host.hostLevel() != null && !host.hostLevel().isClientSide) {
                    Containers.dropItemStack(host.hostLevel(),
                            host.hostPos().getX() + 0.5, host.hostPos().getY() + 0.5, host.hostPos().getZ() + 0.5, out);
                }
                playClickSound(host, 0.95f);
                host.markPersistenceDirty();
                host.syncClientsImmediate();
                return true;
            }
            case "import_card" -> {
                PunchcardData source = hasCartridge ? cartridgeData : null;
                if ((source == null || source.isBlank()) && sender != null) {
                    InteractionHand h = findHeldPunchcardHand(sender);
                    if (h != null) {
                        source = BrassPunchcardItem.getCardData(sender.getItemInHand(h));
                    }
                }
                if (source == null || source.isBlank() || source.isCorrupted()) {
                    if (sender != null) {
                        sender.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_no_stamped_card"), true);
                    }
                    return true;
                }
                CamSequencerData imported = CamSequencerPunchcardCodec.importFromPunchcard(source);
                if (imported == null) {
                    return true;
                }
                data = imported;
                runtimeState.resetTransport();
                playClickSound(host, 1.25f);
                host.markPersistenceDirty();
                host.registerAndScheduleSlot(slotIndex);
                host.syncClientsImmediate();
                if (sender != null) {
                    sender.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_loaded",
                            source.cardName().isEmpty() ? "Punchcard" : source.cardName()), true);
                }
                return true;
            }
            case "stamp_card" -> {
                String cardName = config.contains("CardName") && !config.getString("CardName").isBlank()
                        ? config.getString("CardName").trim()
                        : host.getSlotLabel(slotIndex);
                if (cardName.isEmpty()) {
                    cardName = "Cam-Drum Sequence";
                }
                if (hasCartridge) {
                    if (!cartridgeData.isBlank() && !CamSequencerPunchcardCodec.isCamSequenceCard(cartridgeData)) {
                        if (sender != null) {
                            sender.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_readonly"), true);
                        }
                        return true;
                    }
                    cartridgeData = CamSequencerPunchcardCodec.exportToPunchcard(
                            data, cardName, cartridgeData.stripeColorRgb());
                    playClickSound(host, 1.35f);
                    host.markPersistenceDirty();
                    host.syncClientsImmediate();
                    if (sender != null) {
                        sender.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_stamped",
                                cartridgeData.cardName()), true);
                    }
                    return true;
                }
                // Fallback: stamp onto a blank Brass Punchcard held in sender's hand
                if (sender != null) {
                    InteractionHand h = findHeldPunchcardHand(sender);
                    if (h != null) {
                        ItemStack held = sender.getItemInHand(h);
                        PunchcardData existing = BrassPunchcardItem.getCardData(held);
                        if (existing.isBlank()) {
                            PunchcardData stamped = CamSequencerPunchcardCodec.exportToPunchcard(
                                    data, cardName, existing.stripeColorRgb());
                            ItemStack single = held.copyWithCount(1);
                            BrassPunchcardItem.setCardData(single, stamped);
                            if (held.getCount() == 1) {
                                sender.setItemInHand(h, single);
                            } else {
                                held.shrink(1);
                                giveOrDrop(sender, single);
                            }
                            playClickSound(host, 1.35f);
                            sender.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_card_stamped",
                                    stamped.cardName()), true);
                            return true;
                        }
                    }
                    sender.displayClientMessage(Component.translatable("message.create_brasswire.cam_seq_need_blank_card"), true);
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        CamSequencerNbt.writeConfigToTag(tag, data);
        tag.putBoolean(KEY_CLIPBOARD_MARKER, true);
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
        if (!tag.getBoolean(KEY_CLIPBOARD_MARKER)) {
            return false;
        }
        if (!simulate) {
            data = CamSequencerNbt.readConfigFromTag(tag);
            runtimeState.resetTransport();
            host.markPersistenceDirty();
            host.registerAndScheduleSlot(slotIndex);
            host.syncClientsImmediate();
        }
        return true;
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "Cam-Drum Sequencer";
        if (label != null && !label.isEmpty()) {
            return slotPrefix + label + " (" + base + ")";
        }
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        String stepStr = (runtimeState.activeStep() + 1) + "/" + data.stepCount();
        String mode = data.playbackMode().serializedName().toUpperCase(java.util.Locale.ROOT);
        return (runtimeState.running() ? "▶ " : "❚❚ ") + stepStr + " · " + mode;
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String header = !label.isEmpty() ? label : "Cam-Drum Sequencer";
        String stateText = runtimeState.running() ? "Playing" : "Paused";
        lines.add(Component.literal(slotTag + header + ": Step " + (runtimeState.activeStep() + 1)
                        + "/" + data.stepCount() + " (" + stateText + ", " + data.intervalTicks() + "t)")
                .withStyle(runtimeState.running() ? ChatFormatting.GREEN : ChatFormatting.GOLD));
        if (hasCartridge) {
            String cardTitle = cartridgeData.cardName().isEmpty()
                    ? (cartridgeData.isBlank() ? "Blank Card" : "Punchcard")
                    : cartridgeData.cardName();
            lines.add(Component.literal("  Cartridge: " + cardTitle).withStyle(ChatFormatting.AQUA));
        }
    }

    @Nullable
    private static InteractionHand findHeldPunchcardHand(Player player) {
        if (player.getMainHandItem().getItem() instanceof BrassPunchcardItem) {
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().getItem() instanceof BrassPunchcardItem) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static void playClickSound(ChipModuleHost host, float pitch) {
        Level level = host.hostLevel();
        if (level != null && !level.isClientSide) {
            level.playSound(null, host.hostPos(), SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.7f, pitch);
        }
    }
}

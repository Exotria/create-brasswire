package com.exotria.createbrasswire.content.punchcard;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.punchcard.PunchcardLogic;
import com.exotria.createbrasswire.core.punchcard.PunchcardLogic.CorruptedSample;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Bidirectional single-slot Reader / Writer for {@link BrassPunchcardItem}.
 *
 * <p>Reads {@code CardPresent}, {@code CardName}, {@code Out_1..Out_8} (plus {@code RawSignal} /
 * {@code DriftKey} / {@code Multiplier} for Corrupted cards and {@code ActiveStep} for Macro
 * cards). Writes live wires {@code In_1..In_8} onto a slotted Blank card on a rising {@code Punch}
 * edge or via the Card Deck GUI.
 */
public class BrassCardDeckBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final int SCHEMA_VERSION = 1;
    private static final int CORRUPTED_SYNC_INTERVAL = 4;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Punch", 0.0),
            PortSpec.numberInput("Step", 0.0),
            PortSpec.numberInput("AutoRun", 0.0).asAdvanced(),
            PortSpec.anyInput("In_1"),
            PortSpec.anyInput("In_2"),
            PortSpec.anyInput("In_3"),
            PortSpec.anyInput("In_4"),
            PortSpec.anyInput("In_5").asAdvanced(),
            PortSpec.anyInput("In_6").asAdvanced(),
            PortSpec.anyInput("In_7").asAdvanced(),
            PortSpec.anyInput("In_8").asAdvanced(),

            PortSpec.numberOutput("CardPresent"),
            PortSpec.stringOutput("CardName"),
            PortSpec.anyOutput("Out_1"),
            PortSpec.anyOutput("Out_2"),
            PortSpec.anyOutput("Out_3"),
            PortSpec.anyOutput("Out_4"),
            PortSpec.anyOutput("Out_5").asAdvanced(),
            PortSpec.anyOutput("Out_6").asAdvanced(),
            PortSpec.anyOutput("Out_7").asAdvanced(),
            PortSpec.anyOutput("Out_8").asAdvanced(),
            PortSpec.numberOutput("RawSignal").asAdvanced(),
            PortSpec.numberOutput("DriftKey").asAdvanced(),
            PortSpec.numberOutput("Multiplier").asAdvanced(),
            PortSpec.numberOutput("ActiveStep").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final ItemStackHandler cardInventory = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() instanceof BrassPunchcardItem;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            onCardChanged();
        }
    };

    private boolean lastPunchHigh = false;
    private boolean lastStepHigh = false;
    private boolean autoRunHigh = false;
    private int activeStep = 0;
    private int ticksSinceStep = 0;
    private int corruptedTickCounter = 0;
    private boolean chunkUnloaded = false;

    public BrassCardDeckBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_CARD_DECK.get(), pos, state);
    }

    public IItemHandler getItemHandler() {
        return cardInventory;
    }

    public ItemStack getCardStack() {
        return cardInventory.getStackInSlot(0);
    }

    public PunchcardData getCardData() {
        return BrassPunchcardItem.getCardData(getCardStack());
    }

    public int getActiveStep() {
        return activeStep;
    }

    public boolean tryInsertCard(ItemStack incoming, Player player) {
        if (incoming.isEmpty() || !(incoming.getItem() instanceof BrassPunchcardItem)) {
            return false;
        }
        if (!cardInventory.getStackInSlot(0).isEmpty()) {
            return false;
        }
        if (level == null || level.isClientSide) {
            return true;
        }
        cardInventory.setStackInSlot(0, incoming.copyWithCount(1));
        if (player == null || !player.getAbilities().instabuild) {
            incoming.shrink(1);
        }
        level.playSound(null, worldPosition, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 0.7f, 1.3f);
        return true;
    }

    public boolean tryExtractCard(Player player) {
        ItemStack held = cardInventory.getStackInSlot(0);
        if (held.isEmpty()) {
            return false;
        }
        if (level == null || level.isClientSide) {
            return true;
        }
        ItemStack extracted = cardInventory.extractItem(0, 1, false);
        if (extracted.isEmpty()) {
            return false;
        }
        if (player != null && !player.getInventory().add(extracted)) {
            player.drop(extracted, false);
        }
        level.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 1.15f);
        return true;
    }

    private void onCardChanged() {
        activeStep = 0;
        ticksSinceStep = 0;
        corruptedTickCounter = 0;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            BrassCardDeckBlock.CardDeckVisualState vis = BrassCardDeckBlock.CardDeckVisualState.fromCard(getCardStack());
            if (state.hasProperty(BrassCardDeckBlock.CARD_STATE) && state.getValue(BrassCardDeckBlock.CARD_STATE) != vis) {
                level.setBlock(worldPosition, state.setValue(BrassCardDeckBlock.CARD_STATE, vis), Block.UPDATE_CLIENTS);
            }
            refreshOutputs(true);
            syncClient();
        }
    }

    // ---- Tick (strictly active only for Corrupted drifting cards or auto-running Macro cards) ----

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        ItemStack cardStack = getCardStack();
        if (cardStack.isEmpty()) {
            return;
        }
        PunchcardData data = BrassPunchcardItem.getCardData(cardStack);
        if (data.isCorrupted()) {
            corruptedTickCounter++;
            if (corruptedTickCounter >= CORRUPTED_SYNC_INTERVAL) {
                corruptedTickCounter = 0;
                refreshOutputs(false);
            }
            return;
        }
        if (data.isMacro() && autoRunHigh && data.stepIntervalTicks() > 0 && data.stepCount() > 1) {
            ticksSinceStep++;
            int next = PunchcardLogic.computeNextMacroStep(
                    activeStep, data.stepCount(), false, true, data.stepIntervalTicks(), ticksSinceStep
            );
            if (next != activeStep) {
                activeStep = next;
                ticksSinceStep = 0;
                setChanged();
                refreshOutputs(false);
                syncClient();
            }
        }
    }

    // ---- Wire evaluation ----

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean punchNow = context.getInput("Punch").asBoolean();
        boolean punchRising = punchNow && !lastPunchHigh;
        lastPunchHigh = punchNow;

        boolean stepNow = context.getInput("Step").asBoolean();
        boolean stepRising = stepNow && !lastStepHigh;
        lastStepHigh = stepNow;

        autoRunHigh = context.getInput("AutoRun").asBoolean();

        ItemStack cardStack = getCardStack();
        PunchcardData data = BrassPunchcardItem.getCardData(cardStack);

        if (punchRising && !cardStack.isEmpty() && data.isBlank()) {
            List<WireValue> liveVals = new ArrayList<>(PunchcardData.STANDARD_MAX_SLOTS);
            for (int i = 1; i <= PunchcardData.STANDARD_MAX_SLOTS; i++) {
                liveVals.add(context.getInput("In_" + i));
            }
            stampValuesOntoCard(data.cardName(), data.stripeColorRgb(), liveVals, false, 4, 0, null);
            return false;
        }

        if (stepRising && data.isMacro() && data.stepCount() > 1) {
            activeStep = PunchcardLogic.computeNextMacroStep(activeStep, data.stepCount(), true, autoRunHigh, data.stepIntervalTicks(), ticksSinceStep);
            ticksSinceStep = 0;
            refreshOutputs(false);
            syncClient();
        }
        setChanged();
        return false;
    }

    // ---- Client config via ModuleConfigPayload ("card_deck") ----

    public void applyClientConfig(CompoundTag cfg, ServerPlayer player) {
        if (cfg == null || level == null || level.isClientSide) {
            return;
        }
        String action = cfg.getString("Action");
        ItemStack cardStack = getCardStack();
        PunchcardData current = BrassPunchcardItem.getCardData(cardStack);

        switch (action) {
            case "extract" -> tryExtractCard(player);
            case "recolor" -> {
                if (!cardStack.isEmpty()) {
                    int rgb = cfg.contains("StripeRgb") ? cfg.getInt("StripeRgb") : current.stripeColorRgb();
                    String name = current.isBlank() && cfg.contains("CardName") ? cfg.getString("CardName") : current.cardName();
                    BrassPunchcardItem.setCardData(cardStack, current.withStripeColor(rgb).withName(name));
                    onCardChanged();
                }
            }
            case "stamp_live" -> {
                if (cardStack.isEmpty()) {
                    return;
                }
                List<WireValue> liveVals = new ArrayList<>(PunchcardData.STANDARD_MAX_SLOTS);
                for (int i = 1; i <= PunchcardData.STANDARD_MAX_SLOTS; i++) {
                    String portId = "In_" + i;
                    WireValue val = cachedInputs.getOrDefault(portId, constantOverrides.getOrDefault(portId, WireValue.ZERO));
                    liveVals.add(val);
                }
                String name = cfg.contains("CardName") ? cfg.getString("CardName") : current.cardName();
                int rgb = cfg.contains("StripeRgb") ? cfg.getInt("StripeRgb") : current.stripeColorRgb();
                stampValuesOntoCard(name, rgb, liveVals, false, 4, 0, player);
            }
            case "stamp" -> {
                if (cardStack.isEmpty()) {
                    return;
                }
                List<WireValue> parsed = new ArrayList<>();
                if (cfg.contains("Slots", Tag.TAG_LIST)) {
                    ListTag list = cfg.getList("Slots", Tag.TAG_COMPOUND);
                    int cap = Math.min(list.size(), BrassPunchcardItem.getMaxSlots(cardStack));
                    for (int i = 0; i < cap; i++) {
                        CompoundTag entry = list.getCompound(i);
                        parsed.add(PunchcardLogic.parseTypedInput(entry.getString("Type"), entry.getString("Value")));
                    }
                }
                String name = cfg.contains("CardName") ? cfg.getString("CardName") : current.cardName();
                int rgb = cfg.contains("StripeRgb") ? cfg.getInt("StripeRgb") : current.stripeColorRgb();
                boolean asMacro = cfg.getBoolean("Macro") && BrassPunchcardItem.isMacroCapable(cardStack);
                int stepWidth = cfg.contains("StepWidth") ? cfg.getInt("StepWidth") : 4;
                int stepInterval = cfg.contains("StepInterval") ? cfg.getInt("StepInterval") : 0;
                stampValuesOntoCard(name, rgb, parsed, asMacro, stepWidth, stepInterval, player);
            }
            default -> {}
        }
    }

    private void stampValuesOntoCard(
            String name,
            int stripeRgb,
            List<WireValue> newValues,
            boolean asMacro,
            int stepWidth,
            int stepInterval,
            Player notifyPlayer
    ) {
        ItemStack cardStack = getCardStack();
        if (cardStack.isEmpty()) {
            return;
        }
        PunchcardData current = BrassPunchcardItem.getCardData(cardStack);
        int maxSlots = BrassPunchcardItem.getMaxSlots(cardStack);
        if (!PunchcardLogic.validateStamp(current, newValues, maxSlots)) {
            if (notifyPlayer != null && !current.isBlank()) {
                notifyPlayer.displayClientMessage(Component.translatable("message.create_brasswire.card_deck_readonly"), true);
            }
            return;
        }
        PunchcardData stamped = asMacro
                ? PunchcardData.macro(name, stripeRgb, newValues, stepWidth, stepInterval)
                : PunchcardData.punched(name, stripeRgb, newValues);
        BrassPunchcardItem.setCardData(cardStack, stamped);
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.45f, 1.55f);
        }
        if (notifyPlayer != null) {
            notifyPlayer.displayClientMessage(Component.translatable("message.create_brasswire.card_deck_stamped", stamped.slotCount()), true);
        }
        onCardChanged();
    }

    private void refreshOutputs(boolean forceNotify) {
        ItemStack cardStack = getCardStack();
        boolean present = !cardStack.isEmpty();
        PunchcardData data = BrassPunchcardItem.getCardData(cardStack);

        boolean changed = false;
        changed |= setOutput("CardPresent", WireValue.ofBoolean(present));
        changed |= setOutput("CardName", WireValue.ofString(present ? data.cardName() : ""));
        changed |= setOutput("ActiveStep", WireValue.ofNumber(data.isMacro() ? activeStep : 0));

        if (present && data.isCorrupted() && level != null) {
            CorruptedSample sample = PunchcardLogic.sampleCorrupted(data, level.getGameTime());
            changed |= setOutput("RawSignal", WireValue.ofNumber(sample.rawSignal()));
            changed |= setOutput("DriftKey", WireValue.ofNumber(sample.driftKey()));
            changed |= setOutput("Multiplier", WireValue.ofNumber(sample.multiplier()));
            for (int i = 1; i <= PunchcardData.STANDARD_MAX_SLOTS; i++) {
                changed |= setOutput("Out_" + i, WireValue.ZERO);
            }
        } else {
            changed |= setOutput("RawSignal", WireValue.ZERO);
            changed |= setOutput("DriftKey", WireValue.ZERO);
            changed |= setOutput("Multiplier", WireValue.ONE);
            for (int i = 1; i <= PunchcardData.STANDARD_MAX_SLOTS; i++) {
                WireValue val = present && data.isStampedRom()
                        ? (data.isMacro() ? data.stepValueAt(activeStep, i - 1) : data.valueAt(i - 1))
                        : WireValue.ZERO;
                changed |= setOutput("Out_" + i, val);
            }
        }

        if ((changed || forceNotify) && level instanceof ServerLevel sl) {
            setChanged();
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
        }
    }

    private boolean setOutput(String portId, WireValue value) {
        WireValue clean = value == null ? WireValue.ZERO : value;
        return !Objects.equals(outputs.put(portId, clean), clean);
    }

    // ---- Lifecycle ----

    @Override
    public void onLoad() {
        super.onLoad();
        chunkUnloaded = false;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                host.engine().registerNodeWithGrace(addr, this);
                host.engine().scheduleDirty(addr);
                refreshOutputs(true);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.setRemoved();
    }

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) {
            return v;
        }
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return cachedInputs.get(inputPortId);
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) cachedInputs.remove(inputPortId);
        else cachedInputs.put(inputPortId, value);
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return constantOverrides.get(inputPortId);
    }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        if (level instanceof ServerLevel sl) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
        }
        setChanged();
        syncClient();
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        WireConnection rem = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (rem != null) {
            setChanged();
            syncClient();
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            syncClient();
        }
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Brass Card Deck";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        ItemStack stack = getCardStack();
        if (stack.isEmpty()) {
            return "[Empty]";
        }
        PunchcardData data = BrassPunchcardItem.getCardData(stack);
        return switch (data.kind()) {
            case BLANK -> "[Blank Ready]";
            case PUNCHED -> "[" + data.slotCount() + " slots]";
            case CORRUPTED -> "[Corrupted — Decode]";
            case MACRO -> "[Step " + (activeStep + 1) + "/" + data.stepCount() + "]";
        };
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---- Persistence & sync ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("DeckVer", SCHEMA_VERSION);
        tag.putInt("ActiveStep", activeStep);
        tag.putBoolean("LastPunch", lastPunchHigh);
        tag.putBoolean("LastStep", lastStepHigh);
        tag.putBoolean("AutoRun", autoRunHigh);
        if (!getCardStack().isEmpty()) {
            tag.put("CardInv", cardInventory.serializeNBT(registries));
        }
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        if (!constantOverrides.isEmpty()) {
            tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        }
        if (!cachedInputs.isEmpty()) {
            tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        activeStep = Math.max(0, tag.getInt("ActiveStep"));
        lastPunchHigh = tag.getBoolean("LastPunch");
        lastStepHigh = tag.getBoolean("LastStep");
        autoRunHigh = tag.getBoolean("AutoRun");
        if (tag.contains("CardInv", Tag.TAG_COMPOUND)) {
            cardInventory.deserializeNBT(registries, tag.getCompound("CardInv"));
        } else {
            cardInventory.setStackInSlot(0, ItemStack.EMPTY);
        }
        inputConnections.clear();
        constantOverrides.clear();
        cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ActiveStep", activeStep);
        if (!getCardStack().isEmpty()) {
            tag.put("CardInv", cardInventory.serializeNBT(registries));
        }
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        activeStep = Math.max(0, tag.getInt("ActiveStep"));
        if (tag.contains("CardInv", Tag.TAG_COMPOUND)) {
            cardInventory.deserializeNBT(registries, tag.getCompound("CardInv"));
        } else {
            cardInventory.setStackInSlot(0, ItemStack.EMPTY);
        }
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider registries) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) {
            return;
        }
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
                }
        );
        if (changed) {
            setChanged();
            syncClient();
        }
    }
}

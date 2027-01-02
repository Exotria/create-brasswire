package com.exotria.createbrasswire.content.punchcard;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.punchcard.PunchcardCarouselLogic;
import com.exotria.createbrasswire.core.punchcard.PunchcardCarouselLogic.IndexStepInput;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.core.punchcard.PunchcardLogic;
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
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 16-slot indexed Brass Punchcard Carousel BlockEntity exposing wired {@code SelectIndex},
 * {@code SelectName}, {@code Next}, and {@code Prev} indexing for mechanical speed-dialing
 * and time-sliced multi-band arrays.
 */
public class BrassPunchcardCarouselBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity {

    private static final int SCHEMA_VERSION = 1;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("SelectIndex", 0.0),
            PortSpec.stringInput("SelectName"),
            PortSpec.numberInput("Next", 0.0),
            PortSpec.numberInput("Prev", 0.0),
            PortSpec.numberInput("Step", 0.0).asAdvanced(),

            PortSpec.numberOutput("CardPresent"),
            PortSpec.numberOutput("ActiveIndex"),
            PortSpec.stringOutput("CardName"),
            PortSpec.anyOutput("Out_1"),
            PortSpec.anyOutput("Out_2"),
            PortSpec.anyOutput("Out_3"),
            PortSpec.anyOutput("Out_4"),
            PortSpec.anyOutput("Out_5").asAdvanced(),
            PortSpec.anyOutput("Out_6").asAdvanced(),
            PortSpec.anyOutput("Out_7").asAdvanced(),
            PortSpec.anyOutput("Out_8").asAdvanced(),
            PortSpec.numberOutput("LoadedCount").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final ItemStackHandler cards = new ItemStackHandler(PunchcardCarouselLogic.SLOT_COUNT) {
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
            if (slot == activeIndex) {
                macroStep = 0;
            }
            onInventoryOrSelectionChanged(true);
        }
    };

    private int activeIndex = 0;
    private int macroStep = 0;
    private boolean skipEmptyOnStep = true;
    private boolean lastNextHigh = false;
    private boolean lastPrevHigh = false;
    private boolean lastStepHigh = false;
    private boolean chunkUnloaded = false;

    public BrassPunchcardCarouselBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BRASS_PUNCHCARD_CAROUSEL.get(), pos, state);
    }

    public IItemHandler getItemHandler() {
        return cards;
    }

    public int getActiveIndex() {
        return activeIndex;
    }

    public boolean isSkipEmptyOnStep() {
        return skipEmptyOnStep;
    }

    public ItemStack getCardInSlot(int slot) {
        return cards.getStackInSlot(PunchcardCarouselLogic.clampIndex(slot));
    }

    public boolean tryInsertCard(ItemStack incoming, Player player) {
        if (incoming.isEmpty() || !(incoming.getItem() instanceof BrassPunchcardItem)) {
            return false;
        }
        int targetSlot = -1;
        if (cards.getStackInSlot(activeIndex).isEmpty()) {
            targetSlot = activeIndex;
        } else {
            for (int i = 0; i < PunchcardCarouselLogic.SLOT_COUNT; i++) {
                if (cards.getStackInSlot(i).isEmpty()) {
                    targetSlot = i;
                    break;
                }
            }
        }
        if (targetSlot < 0) {
            return false;
        }
        if (level == null || level.isClientSide) {
            return true;
        }
        cards.setStackInSlot(targetSlot, incoming.copyWithCount(1));
        if (player == null || !player.getAbilities().instabuild) {
            incoming.shrink(1);
        }
        level.playSound(null, worldPosition, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 0.65f, 1.25f);
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.carousel_inserted", targetSlot), true);
        }
        return true;
    }

    public boolean tryExtractActiveOrLast(Player player) {
        if (!cards.getStackInSlot(activeIndex).isEmpty()) {
            return tryExtractSlot(activeIndex, player);
        }
        for (int i = PunchcardCarouselLogic.MAX_INDEX; i >= 0; i--) {
            if (!cards.getStackInSlot(i).isEmpty()) {
                return tryExtractSlot(i, player);
            }
        }
        return false;
    }

    public boolean tryExtractSlot(int slot, Player player) {
        int clamped = PunchcardCarouselLogic.clampIndex(slot);
        ItemStack held = cards.getStackInSlot(clamped);
        if (held.isEmpty()) {
            return false;
        }
        if (level == null || level.isClientSide) {
            return true;
        }
        ItemStack extracted = cards.extractItem(clamped, 1, false);
        if (extracted.isEmpty()) {
            return false;
        }
        if (player != null && !player.getInventory().add(extracted)) {
            player.drop(extracted, false);
        }
        level.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 1.15f);
        return true;
    }

    public void dropAllCards() {
        if (level == null || level.isClientSide) {
            return;
        }
        for (int i = 0; i < PunchcardCarouselLogic.SLOT_COUNT; i++) {
            ItemStack st = cards.getStackInSlot(i);
            if (!st.isEmpty()) {
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, st);
            }
        }
    }

    public void serverTick() {
        // Zero idle work; only refresh when actively stepping or reading via wire graph.
    }

    // ---- Wire evaluation ----

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean nextNow = context.getInput("Next").asBoolean();
        boolean nextRising = nextNow && !lastNextHigh;
        lastNextHigh = nextNow;

        boolean prevNow = context.getInput("Prev").asBoolean();
        boolean prevRising = prevNow && !lastPrevHigh;
        lastPrevHigh = prevNow;

        boolean stepNow = context.getInput("Step").asBoolean();
        boolean stepRising = stepNow && !lastStepHigh;
        lastStepHigh = stepNow;

        boolean[] occ = new boolean[PunchcardCarouselLogic.SLOT_COUNT];
        String[] names = new String[PunchcardCarouselLogic.SLOT_COUNT];
        for (int i = 0; i < PunchcardCarouselLogic.SLOT_COUNT; i++) {
            ItemStack st = cards.getStackInSlot(i);
            occ[i] = !st.isEmpty();
            names[i] = occ[i] ? BrassPunchcardItem.getCardData(st).cardName() : "";
        }

        int resolved = PunchcardCarouselLogic.resolveActiveIndex(new IndexStepInput(
                activeIndex,
                context.isConnected("SelectIndex"),
                context.getInput("SelectIndex").asNumber(),
                context.isConnected("SelectName"),
                context.getInput("SelectName").asString(),
                nextRising,
                prevRising,
                skipEmptyOnStep,
                occ,
                names
        ));

        boolean changed = false;
        if (resolved != activeIndex) {
            activeIndex = resolved;
            macroStep = 0;
            changed = true;
            if (level != null && !level.isClientSide) {
                level.playSound(null, worldPosition, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.35f, 1.35f);
            }
        } else if (stepRising) {
            PunchcardData activeData = BrassPunchcardItem.getCardData(cards.getStackInSlot(activeIndex));
            if (activeData.isMacro() && activeData.stepCount() > 1) {
                macroStep = PunchcardLogic.computeNextMacroStep(macroStep, activeData.stepCount(), true, false, 0, 0);
                changed = true;
            }
        }

        if (changed) {
            onInventoryOrSelectionChanged(false);
        } else {
            setChanged();
        }
        return false;
    }

    // ---- Client config via ModuleConfigPayload ("card_carousel") ----

    public void applyClientConfig(CompoundTag cfg, ServerPlayer player) {
        if (cfg == null || level == null || level.isClientSide) {
            return;
        }
        switch (cfg.getString("Action")) {
            case "select" -> {
                int nextIdx = PunchcardCarouselLogic.clampIndex(cfg.getInt("Index"));
                if (nextIdx != activeIndex) {
                    activeIndex = nextIdx;
                    macroStep = 0;
                    level.playSound(null, worldPosition, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.4f, 1.3f);
                    onInventoryOrSelectionChanged(false);
                }
            }
            case "toggle_skip_empty" -> {
                skipEmptyOnStep = !skipEmptyOnStep;
                setChanged();
                syncClient();
            }
            case "extract" -> tryExtractSlot(cfg.getInt("Index"), player);
            default -> {}
        }
    }

    private void onInventoryOrSelectionChanged(boolean forceNotify) {
        setChanged();
        if (level != null && !level.isClientSide) {
            boolean present = !cards.getStackInSlot(activeIndex).isEmpty();
            BlockState state = getBlockState();
            if (state.hasProperty(BrassPunchcardCarouselBlock.CARD_PRESENT)
                    && state.getValue(BrassPunchcardCarouselBlock.CARD_PRESENT) != present) {
                level.setBlock(worldPosition, state.setValue(BrassPunchcardCarouselBlock.CARD_PRESENT, present), Block.UPDATE_CLIENTS);
            }
            refreshOutputs(forceNotify);
            syncClient();
        }
    }

    private void refreshOutputs(boolean forceNotify) {
        ItemStack activeStack = cards.getStackInSlot(activeIndex);
        boolean present = !activeStack.isEmpty();
        PunchcardData data = BrassPunchcardItem.getCardData(activeStack);

        int loaded = 0;
        for (int i = 0; i < PunchcardCarouselLogic.SLOT_COUNT; i++) {
            if (!cards.getStackInSlot(i).isEmpty()) {
                loaded++;
            }
        }

        boolean changed = false;
        changed |= setOutput("CardPresent", WireValue.ofBoolean(present));
        changed |= setOutput("ActiveIndex", WireValue.ofNumber(activeIndex));
        changed |= setOutput("CardName", WireValue.ofString(present ? data.cardName() : ""));
        changed |= setOutput("LoadedCount", WireValue.ofNumber(loaded));
        for (int i = 1; i <= PunchcardData.STANDARD_MAX_SLOTS; i++) {
            WireValue val = present && data.isStampedRom()
                    ? (data.isMacro() ? data.stepValueAt(macroStep, i - 1) : data.valueAt(i - 1))
                    : WireValue.ZERO;
            changed |= setOutput("Out_" + i, val);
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
        return "Brass Punchcard Carousel";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        ItemStack st = cards.getStackInSlot(activeIndex);
        if (st.isEmpty()) {
            return "[#" + activeIndex + " Empty]";
        }
        String name = BrassPunchcardItem.getCardData(st).cardName();
        return "[#" + activeIndex + (name.isEmpty() ? " Card]" : " " + name + "]");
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
        tag.putInt("CarouselVer", SCHEMA_VERSION);
        tag.putInt("ActiveIndex", activeIndex);
        tag.putInt("MacroStep", macroStep);
        tag.putBoolean("SkipEmpty", skipEmptyOnStep);
        tag.putBoolean("LastNext", lastNextHigh);
        tag.putBoolean("LastPrev", lastPrevHigh);
        tag.putBoolean("LastStep", lastStepHigh);
        tag.put("Cards", cards.serializeNBT(registries));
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
        activeIndex = PunchcardCarouselLogic.clampIndex(tag.getInt("ActiveIndex"));
        macroStep = Math.max(0, tag.getInt("MacroStep"));
        skipEmptyOnStep = !tag.contains("SkipEmpty") || tag.getBoolean("SkipEmpty");
        lastNextHigh = tag.getBoolean("LastNext");
        lastPrevHigh = tag.getBoolean("LastPrev");
        lastStepHigh = tag.getBoolean("LastStep");
        if (tag.contains("Cards", Tag.TAG_COMPOUND)) {
            cards.deserializeNBT(registries, tag.getCompound("Cards"));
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
        tag.putInt("ActiveIndex", activeIndex);
        tag.putBoolean("SkipEmpty", skipEmptyOnStep);
        tag.put("Cards", cards.serializeNBT(registries));
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        activeIndex = PunchcardCarouselLogic.clampIndex(tag.getInt("ActiveIndex"));
        skipEmptyOnStep = !tag.contains("SkipEmpty") || tag.getBoolean("SkipEmpty");
        if (tag.contains("Cards", Tag.TAG_COMPOUND)) {
            cards.deserializeNBT(registries, tag.getCompound("Cards"));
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

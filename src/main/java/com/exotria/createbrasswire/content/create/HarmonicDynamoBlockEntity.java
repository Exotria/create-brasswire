package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.HarmonicFieldState;
import com.exotria.createbrasswire.api.IHarmonicFieldConsumer;
import com.exotria.createbrasswire.api.IHarmonicFieldProvider;
import com.exotria.createbrasswire.api.IToolgunLinkable;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic.DynamoStepInput;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic.DynamoStepResult;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Create-linked spinning electromagnet generating a local magnetic field bus with narrow resonance,
 * load-dependent target RPM drift, magnetic core hysteresis, and a Pure Field lock cycle that
 * charges slotted {@link ResonantCapacitorItem}s and grants yield/zero-reject bonuses.
 */
public class HarmonicDynamoBlockEntity extends KineticBlockEntity
        implements IWireNode, IHarmonicFieldProvider, IToolgunLinkable, TransformableBlockEntity {

    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_LINKED_CONSUMERS = 8;
    private static final long LEASE_TTL_TICKS = 40L;
    private static final int CONSUMER_SCAN_INTERVAL = 10;
    private static final int CLIENT_SYNC_INTERVAL = 4;
    private static final double TELEMETRY_EPSILON = 1e-3;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberOutput("FieldStrength"),
            PortSpec.numberOutput("TargetDelta"),
            PortSpec.numberOutput("FieldNoise"),
            PortSpec.numberOutput("PureField")
    );

    private record LoadLease(double loadUnits, long expiresAtTick) {}

    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private final Map<BlockPos, LoadLease> activeLeases = new LinkedHashMap<>();
    private final List<BlockPos> linkedConsumerOffsets = new ArrayList<>();

    private final ItemStackHandler capacitorInventory = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() instanceof ResonantCapacitorItem;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            if (level != null && !level.isClientSide) {
                pendingClientSync = true;
            }
        }
    };

    // Server simulation state
    private double fluxRpm = 0.0;
    private int pureCycleTicks = 0;
    private HarmonicFieldState currentField = HarmonicFieldState.EMPTY;
    private double cachedExternalLoad = 0.0;
    private long lastConsumerScanTick = Long.MIN_VALUE;
    private long lastClientSyncTick = Long.MIN_VALUE;
    private boolean pendingClientSync = false;

    // Client-visible quantized visual snapshot
    private float needleNormalized = -1.0f;
    private float syncedFieldStrength = 0.0f;
    private boolean syncedPureField = false;
    private int syncedCapCharge = 0;

    // Wire-graph change-detection cache
    private double lastOutStrength = Double.NaN;
    private double lastOutDelta = Double.NaN;
    private double lastOutNoise = Double.NaN;
    private boolean lastOutPure = false;
    private boolean wireInitialized = false;

    public HarmonicDynamoBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HARMONIC_DYNAMO.get(), pos, state);
    }

    public HarmonicDynamoBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public IItemHandler getItemHandler() {
        return capacitorInventory;
    }

    public ItemStack getCapacitorStack() {
        return capacitorInventory.getStackInSlot(0);
    }

    public float getNeedleNormalized() {
        return needleNormalized;
    }

    public boolean isPureFieldSynced() {
        return syncedPureField;
    }

    public float getSyncedFieldStrength() {
        return syncedFieldStrength;
    }

    public int getSyncedCapacitorCharge() {
        return syncedCapCharge;
    }

    public boolean tryInsertCapacitor(ItemStack incoming, Player player) {
        if (incoming.isEmpty() || !(incoming.getItem() instanceof ResonantCapacitorItem)) {
            return false;
        }
        if (!capacitorInventory.getStackInSlot(0).isEmpty()) {
            return false;
        }
        if (level == null || level.isClientSide) {
            return true;
        }
        ItemStack inserted = incoming.copyWithCount(1);
        capacitorInventory.setStackInSlot(0, inserted);
        if (player == null || !player.getAbilities().instabuild) {
            incoming.shrink(1);
        }
        level.playSound(null, worldPosition, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.7f, 1.25f);
        syncClientNow(level.getGameTime());
        return true;
    }

    public boolean tryExtractCapacitor(Player player) {
        ItemStack held = capacitorInventory.getStackInSlot(0);
        if (held.isEmpty()) {
            return false;
        }
        if (level == null || level.isClientSide) {
            return true;
        }
        ItemStack extracted = capacitorInventory.extractItem(0, 1, false);
        if (extracted.isEmpty()) {
            return false;
        }
        if (player != null && !player.getInventory().add(extracted)) {
            player.drop(extracted, false);
        }
        level.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.55f, 1.1f);
        syncClientNow(level.getGameTime());
        return true;
    }

    // ---- IHarmonicFieldProvider ----

    @Override
    public HarmonicFieldState getFieldState() {
        return currentField;
    }

    @Override
    public double getBusRadius() {
        return BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.dynamoBusRadius.get() : 8.0;
    }

    @Override
    public void reportConsumerLoad(BlockPos consumerPos, double loadUnits, long gameTime) {
        if (consumerPos == null || level == null || level.isClientSide) {
            return;
        }
        double clean = HarmonicDynamoLogic.sanitizeBusLoad(loadUnits);
        BlockPos key = consumerPos.immutable();
        if (clean <= 0.0) {
            activeLeases.remove(key);
        } else {
            double maxR = getBusRadius();
            if (key.distSqr(worldPosition) <= maxR * maxR) {
                activeLeases.put(key, new LoadLease(clean, gameTime + LEASE_TTL_TICKS));
            }
        }
    }

    // ---- IToolgunLinkable ----

    @Override
    public boolean onToolgunLink(net.minecraft.world.level.Level targetLevel, BlockPos pos, int slot, TargetRef target, Player player) {
        if (target == null || target.kind() != TargetRef.Kind.BLOCK || target.blockPos() == null) {
            return false;
        }
        if (targetLevel == null || targetLevel.isClientSide) {
            return false;
        }
        String currentDim = targetLevel.dimension().location().toString();
        if (target.dimensionId() != null && !target.dimensionId().isBlank() && !currentDim.equals(target.dimensionId())) {
            return false;
        }
        BlockPos targetPos = PosUtil.toBlock(target.blockPos());
        if (targetPos.equals(worldPosition) || !targetLevel.isLoaded(targetPos)) {
            return false;
        }
        double maxR = getBusRadius();
        if (targetPos.distSqr(worldPosition) > maxR * maxR) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("message.create_brasswire.dynamo_link_out_of_range"), true);
            }
            return false;
        }
        IHarmonicFieldConsumer consumer = BrasswireCapabilities.resolveHarmonicConsumer(targetLevel, targetPos);
        if (consumer == null) {
            return false;
        }

        BlockPos rel = targetPos.subtract(worldPosition).immutable();
        if (linkedConsumerOffsets.remove(rel)) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("message.create_brasswire.dynamo_link_removed"), true);
            }
        } else {
            if (linkedConsumerOffsets.size() >= MAX_LINKED_CONSUMERS) {
                if (player != null) {
                    player.displayClientMessage(Component.translatable("message.create_brasswire.dynamo_link_full"), true);
                }
                return false;
            }
            linkedConsumerOffsets.add(rel);
            if (player != null) {
                player.displayClientMessage(Component.translatable("message.create_brasswire.dynamo_link_added"), true);
            }
        }
        lastConsumerScanTick = Long.MIN_VALUE;
        setChanged();
        return true;
    }

    // ---- Simulation tick ----

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) {
            return;
        }

        long now = level.getGameTime();
        if (lastConsumerScanTick == Long.MIN_VALUE || (now - lastConsumerScanTick) >= CONSUMER_SCAN_INTERVAL || now < lastConsumerScanTick) {
            lastConsumerScanTick = now;
            cachedExternalLoad = pollExternalBusLoad(now);
        }

        ItemStack cap = capacitorInventory.getStackInSlot(0);
        boolean capNeedsCharge = !cap.isEmpty() && !ResonantCapacitorItem.isFull(cap);
        double totalLoad = HarmonicDynamoLogic.sanitizeBusLoad(
                cachedExternalLoad + (capNeedsCharge ? HarmonicDynamoLogic.CAPACITOR_LOAD_UNITS : 0.0)
        );

        DynamoStepResult step = HarmonicDynamoLogic.step(new DynamoStepInput(
                fluxRpm,
                pureCycleTicks,
                getSpeed(),
                isOverStressed(),
                totalLoad
        ));

        fluxRpm = step.fluxRpm();
        pureCycleTicks = step.pureCycleTicks();
        currentField = new HarmonicFieldState(
                step.fieldStrength(),
                step.targetDelta(),
                step.fieldNoise(),
                step.pureField(),
                totalLoad,
                step.targetRpm()
        );

        int capChargeNow = cap.isEmpty() ? 0 : ResonantCapacitorItem.getCharge(cap);
        if (capNeedsCharge && step.pureField()) {
            int nextCharge = HarmonicDynamoLogic.stepCapacitorCharge(capChargeNow, true);
            if (nextCharge != capChargeNow) {
                ResonantCapacitorItem.setCharge(cap, nextCharge);
                capChargeNow = nextCharge;
                setChanged();
            }
        }

        // Update blockstate light/texture tier only when the discrete VisualTier flips
        BlockState state = getBlockState();
        HarmonicDynamoBlock.FieldVisualState nextVis = HarmonicDynamoBlock.FieldVisualState.fromTier(step.visualTier());
        if (state.hasProperty(HarmonicDynamoBlock.FIELD_STATE) && state.getValue(HarmonicDynamoBlock.FIELD_STATE) != nextVis) {
            level.setBlock(worldPosition, state.setValue(HarmonicDynamoBlock.FIELD_STATE, nextVis), Block.UPDATE_CLIENTS);
        }

        // Quantized client visual sync (5 Hz max, only on visible delta)
        float nextNeedle = (float) step.needleNormalized();
        float nextStrength = (float) step.fieldStrength();
        boolean visualChanged = Math.abs(nextNeedle - needleNormalized) >= 0.015f
                || Math.abs(nextStrength - syncedFieldStrength) >= 0.02f
                || step.pureField() != syncedPureField
                || capChargeNow != syncedCapCharge;
        if (visualChanged) {
            needleNormalized = nextNeedle;
            syncedFieldStrength = nextStrength;
            syncedPureField = step.pureField();
            syncedCapCharge = capChargeNow;
            pendingClientSync = true;
        }
        if (pendingClientSync && (lastClientSyncTick == Long.MIN_VALUE || (now - lastClientSyncTick) >= CLIENT_SYNC_INTERVAL || now < lastClientSyncTick)) {
            syncClientNow(now);
        }

        refreshWireOutputs(step);
    }

    private void syncClientNow(long now) {
        lastClientSyncTick = now;
        pendingClientSync = false;
        setChanged();
        sendData();
    }

    private double pollExternalBusLoad(long now) {
        double maxR = getBusRadius();
        double maxRSqr = maxR * maxR;
        Map<BlockPos, Double> combined = new LinkedHashMap<>();

        // Expire stale push leases
        Iterator<Map.Entry<BlockPos, LoadLease>> it = activeLeases.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, LoadLease> entry = it.next();
            if (entry.getValue().expiresAtTick() < now || entry.getKey().distSqr(worldPosition) > maxRSqr) {
                it.remove();
            } else {
                combined.put(entry.getKey(), entry.getValue().loadUnits());
            }
        }

        if (level != null) {
            // Check 6 direct adjacent neighbors without force-loading
            for (Direction dir : Direction.values()) {
                BlockPos neighbor = worldPosition.relative(dir);
                if (!level.isLoaded(neighbor)) {
                    continue;
                }
                IHarmonicFieldConsumer consumer = BrasswireCapabilities.resolveHarmonicConsumer(level, neighbor, dir.getOpposite());
                if (consumer != null) {
                    double req = HarmonicDynamoLogic.sanitizeBusLoad(consumer.getRequestedFieldLoad());
                    if (req > 0.0) {
                        combined.merge(neighbor.immutable(), req, Math::max);
                    }
                }
            }

            // Check Toolgun-linked relative offsets without force-loading
            for (BlockPos rel : linkedConsumerOffsets) {
                BlockPos abs = worldPosition.offset(rel);
                if (!level.isLoaded(abs) || abs.distSqr(worldPosition) > maxRSqr) {
                    continue;
                }
                IHarmonicFieldConsumer consumer = BrasswireCapabilities.resolveHarmonicConsumer(level, abs);
                if (consumer != null) {
                    double req = HarmonicDynamoLogic.sanitizeBusLoad(consumer.getRequestedFieldLoad());
                    if (req > 0.0) {
                        combined.merge(abs.immutable(), req, Math::max);
                    }
                }
            }
        }

        double total = 0.0;
        for (double load : combined.values()) {
            total += load;
        }
        return HarmonicDynamoLogic.sanitizeBusLoad(total);
    }

    private void refreshWireOutputs(DynamoStepResult step) {
        boolean changed = false;
        if (!wireInitialized || Double.isNaN(lastOutStrength) || Math.abs(step.fieldStrength() - lastOutStrength) >= TELEMETRY_EPSILON) {
            lastOutStrength = step.fieldStrength();
            changed |= setOutput("FieldStrength", WireValue.ofNumber(step.fieldStrength()));
        }
        if (!wireInitialized || Double.isNaN(lastOutDelta) || Math.abs(step.targetDelta() - lastOutDelta) >= TELEMETRY_EPSILON) {
            lastOutDelta = step.targetDelta();
            changed |= setOutput("TargetDelta", WireValue.ofNumber(step.targetDelta()));
        }
        if (!wireInitialized || Double.isNaN(lastOutNoise) || Math.abs(step.fieldNoise() - lastOutNoise) >= TELEMETRY_EPSILON) {
            lastOutNoise = step.fieldNoise();
            changed |= setOutput("FieldNoise", WireValue.ofNumber(step.fieldNoise()));
        }
        if (!wireInitialized || step.pureField() != lastOutPure) {
            lastOutPure = step.pureField();
            changed |= setOutput("PureField", WireValue.ofBoolean(step.pureField()));
        }
        wireInitialized = true;
        if (changed) {
            setChanged();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
    }

    private boolean setOutput(String portId, WireValue value) {
        WireValue clean = value == null ? WireValue.ZERO : value;
        return !Objects.equals(outputs.put(portId, clean), clean);
    }

    // ---- SmartBlockEntity lifecycle (setRemoved is final in Create 6.0!) ----

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost host = LevelWireGraphHost.get(sl);
                host.engine().registerNodeWithGrace(addr, this);
                host.engine().scheduleDirty(addr);
                host.engine().notifyOutputsChanged(addr);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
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
    public void remove() {
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
        }
        super.remove();
    }

    @Override
    public void invalidate() {
        if (level != null && level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
        }
        super.invalidate();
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
    public String getInspectTitle(int slot) {
        return "Harmonic Dynamo";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (isOverStressed()) {
            return "[Overstressed]";
        }
        if (currentField.pureField() || syncedPureField) {
            return "[Pure Field]";
        }
        if (currentField.fieldNoise() >= HarmonicDynamoLogic.NOISY_VISUAL_THRESHOLD) {
            return "[Noisy]";
        }
        return (currentField.isActive() || syncedFieldStrength > 0.01f) ? "[Active]" : "[Idle]";
    }

    // ---- Goggle tooltip ----

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean base = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        boolean isPure = currentField.pureField() || syncedPureField;
        double strength = level != null && !level.isClientSide ? currentField.fieldStrength() : syncedFieldStrength;
        double noise = currentField.fieldNoise();
        double targetRpm = currentField.targetRpm();
        double delta = currentField.targetDelta();

        String stateLabel = isOverStressed() ? "Overstressed"
                : (isPure ? "PURE FIELD (1.5x Yield)"
                : (noise >= HarmonicDynamoLogic.NOISY_VISUAL_THRESHOLD ? "Noisy"
                : (strength > 0.01 ? "Active" : "Idle")));
        ChatFormatting stateColor = isOverStressed() ? ChatFormatting.RED
                : (isPure ? ChatFormatting.GREEN
                : (noise >= HarmonicDynamoLogic.NOISY_VISUAL_THRESHOLD ? ChatFormatting.GOLD
                : (strength > 0.01 ? ChatFormatting.AQUA : ChatFormatting.GRAY)));

        tooltip.add(Component.literal("    Harmonic Dynamo").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    Field: %.0f%% | Noise: %.0f%%", strength * 100.0, noise * 100.0))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    Target RPM: %.1f (Δ %+.1f) | Load: %.1f", targetRpm, delta, currentField.busLoad()))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("    State: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(stateLabel).withStyle(stateColor)));

        ItemStack cap = capacitorInventory.getStackInSlot(0);
        if (!cap.isEmpty()) {
            int pct = Math.round(ResonantCapacitorItem.getCharge(cap) * 100.0f / HarmonicDynamoLogic.CAPACITOR_MAX_CHARGE);
            tooltip.add(Component.literal("    Capacitor: " + pct + "%")
                    .withStyle(pct >= 100 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        return base || true;
    }

    // ---- Persistence ----

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("DynamoVer", SCHEMA_VERSION);
        tag.putFloat("Needle", needleNormalized);
        tag.putFloat("SyncedStrength", syncedFieldStrength);
        tag.putBoolean("SyncedPure", syncedPureField);
        tag.putInt("SyncedCapCharge", syncedCapCharge);

        ItemStack cap = capacitorInventory.getStackInSlot(0);
        if (!cap.isEmpty()) {
            tag.put("Capacitor", capacitorInventory.serializeNBT(registries));
        }

        if (!clientPacket) {
            tag.putDouble("FluxRpm", fluxRpm);
            tag.putInt("PureCycleTicks", pureCycleTicks);
            if (!outputs.isEmpty()) {
                tag.put("Outputs", AbstractWireBlockEntity.writeValueMapTag(outputs));
            }
            if (!linkedConsumerOffsets.isEmpty()) {
                ListTag list = new ListTag();
                for (BlockPos rel : linkedConsumerOffsets) {
                    CompoundTag entry = new CompoundTag();
                    entry.putInt("x", rel.getX());
                    entry.putInt("y", rel.getY());
                    entry.putInt("z", rel.getZ());
                    list.add(entry);
                }
                tag.put("LinkedConsumers", list);
            }
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        needleNormalized = tag.contains("Needle") ? tag.getFloat("Needle") : -1.0f;
        syncedFieldStrength = tag.contains("SyncedStrength") ? tag.getFloat("SyncedStrength") : 0.0f;
        syncedPureField = tag.getBoolean("SyncedPure");
        syncedCapCharge = tag.getInt("SyncedCapCharge");

        if (tag.contains("Capacitor", Tag.TAG_COMPOUND)) {
            capacitorInventory.deserializeNBT(registries, tag.getCompound("Capacitor"));
        } else {
            capacitorInventory.setStackInSlot(0, ItemStack.EMPTY);
        }

        if (!clientPacket) {
            fluxRpm = tag.contains("FluxRpm") && Double.isFinite(tag.getDouble("FluxRpm")) ? tag.getDouble("FluxRpm") : 0.0;
            pureCycleTicks = Math.max(0, Math.min(HarmonicDynamoLogic.PURE_FIELD_HOLD_TICKS, tag.getInt("PureCycleTicks")));
            outputs.clear();
            AbstractWireBlockEntity.readValueMapTag(tag, "Outputs", outputs);
            linkedConsumerOffsets.clear();
            if (tag.contains("LinkedConsumers", Tag.TAG_LIST)) {
                ListTag list = tag.getList("LinkedConsumers", Tag.TAG_COMPOUND);
                for (int i = 0; i < Math.min(list.size(), MAX_LINKED_CONSUMERS); i++) {
                    CompoundTag entry = list.getCompound(i);
                    linkedConsumerOffsets.add(new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z")));
                }
            }
            wireInitialized = false;
            lastConsumerScanTick = Long.MIN_VALUE;
        }
    }

    // ---- Schematicannon transform ----

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null || linkedConsumerOffsets.isEmpty()) {
            return;
        }
        List<BlockPos> rotated = new ArrayList<>(linkedConsumerOffsets.size());
        for (BlockPos rel : linkedConsumerOffsets) {
            rotated.add(transform.applyWithoutOffset(rel).immutable());
        }
        linkedConsumerOffsets.clear();
        linkedConsumerOffsets.addAll(rotated);
        lastConsumerScanTick = Long.MIN_VALUE;
        setChanged();
    }
}

package com.exotria.createbrasswire.content.compat;

import com.exotria.createbrasswire.api.IComputerInterfacePeripheral;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.compat.ComputerInterfaceLogic;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for the Unified {@code Computer Interface & Bundled Bus Bridge}
 * ({@code computer_interface}).
 *
 * <p>Event-driven with {@code 0} idle tick cost: Brasswire input updates fire through
 * {@link #evaluate(WireEvaluationContext)} into {@link ComputerInterfaceLogic}, while external
 * scripts/peripherals call {@link IComputerInterfacePeripheral} methods to push sanitized,
 * rate-limited outputs directly into {@link LevelWireGraphHost}.
 */
public class ComputerInterfaceBlockEntity extends BlockEntity
        implements IWireNode, IComputerInterfacePeripheral, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = buildPorts();

    private static List<PortSpec> buildPorts() {
        List<PortSpec> list = new ArrayList<>();
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            list.add(PortSpec.anyInput(ComputerInterfaceLogic.inputPortId(i)));
        }
        list.add(PortSpec.numberInput("BusIn", 0.0).asAdvanced());
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            list.add(PortSpec.anyOutput(ComputerInterfaceLogic.outputPortId(i)));
        }
        list.add(PortSpec.numberOutput("BusOut").asAdvanced());
        list.add(PortSpec.numberOutput("Online"));
        return List.copyOf(list);
    }

    private final ComputerInterfaceLogic logic = new ComputerInterfaceLogic();
    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private boolean chunkUnloaded = false;

    public ComputerInterfaceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER_INTERFACE.get(), pos, state);
        refreshOutputs();
    }

    public ComputerInterfaceLogic logic() {
        return logic;
    }

    private long currentTick() {
        return level != null ? level.getGameTime() : 0L;
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void refreshOutputs() {
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            outputs.put(ComputerInterfaceLogic.outputPortId(i), logic.getOutput(i));
        }
        outputs.put("BusOut", WireValue.ofNumber(logic.bundledOutputMask()));
        outputs.put("Online", WireValue.ofBoolean(logic.isOnline(currentTick())));
    }

    // --- Lifecycle ---

    @Override
    public void onLoad() {
        super.onLoad();
        if (level == null) return;
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(nodeAddr());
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
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) return;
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

    // --- IComputerInterfacePeripheral ---

    @Override
    public WireValue readWireInput(String portRef) {
        return logic.readInput(portRef, currentTick());
    }

    @Override
    public boolean writeWireOutput(String portRef, Object rawValue) {
        boolean changed = logic.writeOutput(portRef, rawValue, currentTick());
        if (changed) {
            refreshOutputs();
            setChanged();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
        }
        return changed;
    }

    @Override
    public int readBundledInputMask() {
        return logic.bundledInputMask();
    }

    @Override
    public boolean writeBundledOutputMask(int mask) {
        boolean changed = logic.writeBundledOutput(mask, currentTick());
        if (changed) {
            refreshOutputs();
            setChanged();
            syncClient();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
        }
        return changed;
    }

    @Override
    public List<ComputerInterfaceLogic.InputChangeEvent> drainWireEvents() {
        return logic.drainEvents();
    }

    @Override
    public Map<String, WireValue> snapshotWireInputs() {
        return logic.snapshotAllInputs();
    }

    // --- IWireNode ---

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public WireValue getOutputValue(String id) {
        if ("Online".equals(id)) {
            return WireValue.ofBoolean(logic.isOnline(currentTick()));
        }
        WireValue v = outputs.get(id);
        if (v != null) return v;
        PortSpec spec = findPort(id, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String id) {
        return cachedInputs.get(id);
    }

    @Override
    public void setCachedInputValue(String id, WireValue v) {
        if (v == null) cachedInputs.remove(id);
        else cachedInputs.put(id, v);
    }

    @Override
    public WireValue getConstantOverride(String id) {
        return constantOverrides.get(id);
    }

    @Override
    public void setConnection(int slot, String id, WireConnection c) {
        if (c == null) {
            inputConnections.remove(id);
            cachedInputs.remove(id);
        } else {
            inputConnections.put(id, c);
        }
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
        setChanged();
        syncClient();
    }

    @Override
    public boolean removeConnection(int slot, String id) {
        if (inputConnections.remove(id) != null) {
            cachedInputs.remove(id);
            setChanged();
            syncClient();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) {
            cachedInputs.remove(id);
            setChanged();
            syncClient();
        }
    }

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        long tick = currentTick();
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            String pid = ComputerInterfaceLogic.inputPortId(i);
            logic.updateWireInput(i, ctx.getInput(pid), tick);
        }
        logic.updateWireBundledInput(ComputerInterfaceLogic.clampBundledMask(ctx.getInput("BusIn").asNumber()), tick);

        boolean outChanged = false;
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            String pid = ComputerInterfaceLogic.outputPortId(i);
            WireValue next = logic.getOutput(i);
            if (!Objects.equals(outputs.put(pid, next), next)) {
                outChanged = true;
            }
        }
        WireValue nextBus = WireValue.ofNumber(logic.bundledOutputMask());
        if (!Objects.equals(outputs.put("BusOut", nextBus), nextBus)) {
            outChanged = true;
        }
        WireValue nextOnline = WireValue.ofBoolean(logic.isOnline(tick));
        if (!Objects.equals(outputs.put("Online", nextOnline), nextOnline)) {
            outChanged = true;
        }
        return outChanged;
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Computer Interface";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        return String.format(Locale.ROOT, "[%s BUS:%04X]",
                logic.isOnline(currentTick()) ? "ONLINE" : "STANDBY",
                logic.bundledOutputMask());
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Computer Interface").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Peripheral: " + (logic.isOnline(currentTick()) ? "ONLINE" : "STANDBY"))
                .withStyle(logic.isOnline(currentTick()) ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    Bundled Bus: IN 0x%04X · OUT 0x%04X",
                logic.bundledInputMask(), logic.bundledOutputMask())).withStyle(ChatFormatting.AQUA));
        return true;
    }

    // --- Persistence & Sync ---

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));

        Map<String, WireValue> nonZeroOuts = new LinkedHashMap<>();
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            WireValue v = logic.getOutput(i);
            if (!v.equals(WireValue.ZERO)) {
                nonZeroOuts.put(ComputerInterfaceLogic.outputPortId(i), v);
            }
        }
        if (!nonZeroOuts.isEmpty()) tag.put("Outputs", AbstractWireBlockEntity.writeValueMapTag(nonZeroOuts));
        tag.putInt("BundledOut", logic.bundledOutputMask());

        CompoundTag aliasTag = new CompoundTag();
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            if (!logic.getInputAlias(i).isEmpty()) aliasTag.putString("in_" + i, logic.getInputAlias(i));
            if (!logic.getOutputAlias(i).isEmpty()) aliasTag.putString("out_" + i, logic.getOutputAlias(i));
        }
        if (!aliasTag.isEmpty()) tag.put("Aliases", aliasTag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        inputConnections.clear();
        constantOverrides.clear();
        cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);

        Map<String, WireValue> restoredOuts = new LinkedHashMap<>();
        AbstractWireBlockEntity.readValueMapTag(tag, "Outputs", restoredOuts);
        for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
            logic.restoreOutput(i, restoredOuts.getOrDefault(ComputerInterfaceLogic.outputPortId(i), WireValue.ZERO));
        }
        logic.restoreBundledOutputMask(tag.getInt("BundledOut"));
        if (tag.contains("Aliases")) {
            CompoundTag aliasTag = tag.getCompound("Aliases");
            for (int i = 0; i < ComputerInterfaceLogic.CHANNEL_COUNT; i++) {
                logic.setInputAlias(i, aliasTag.getString("in_" + i));
                logic.setOutputAlias(i, aliasTag.getString("out_" + i));
            }
        }
        refreshOutputs();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("BundledOut", logic.bundledOutputMask());
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        logic.restoreBundledOutputMask(tag.getInt("BundledOut"));
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        refreshOutputs();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) {
            handleUpdateTag(pkt.getTag(), r);
        }
    }
}

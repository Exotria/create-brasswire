package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.SculkAcousticLogic;
import com.exotria.createbrasswire.core.sensor.SculkAcousticLogic.AcousticEvent;
import com.exotria.createbrasswire.core.sensor.SculkAcousticLogic.FourSlotBuffer;
import com.exotria.createbrasswire.core.sensor.SculkAcousticRegistry;
import com.exotria.createbrasswire.core.value.TargetRef;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipBlockStateContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for {@link WireSculkSensorBlock} ({@code wire_sculk_sensor}).
 *
 * <p>Captures up to 4 concurrent overlapping vibrations/sounds across Infrasound, Audible, and
 * Ultrasound bands while honoring Wool occlusion ({@link BlockTags#OCCLUDES_VIBRATION_SIGNALS}).
 */
public class WireSculkSensorBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Radius", SculkAcousticLogic.DEFAULT_RADIUS),
            PortSpec.numberInput("MinFreq", 0.0),
            PortSpec.numberInput("MaxFreq", 100_000.0),
            PortSpec.stringInput("FilterName").asAdvanced(),

            PortSpec.numberOutput("Active"),
            PortSpec.stringOutput("SoundName"),
            PortSpec.vectorOutput("Position"),
            PortSpec.numberOutput("Distance"),
            PortSpec.numberOutput("Frequency"),
            PortSpec.targetOutput("Source"),
            PortSpec.numberOutput("HeartbeatFreq").asAdvanced(),
            PortSpec.numberOutput("Agitation").asAdvanced(),
            PortSpec.numberOutput("ActiveSlots").asAdvanced(),
            PortSpec.stringOutput("Slot2_Sound").asAdvanced(),
            PortSpec.numberOutput("Slot2_Freq").asAdvanced(),
            PortSpec.stringOutput("Slot3_Sound").asAdvanced(),
            PortSpec.numberOutput("Slot3_Freq").asAdvanced(),
            PortSpec.stringOutput("Slot4_Sound").asAdvanced(),
            PortSpec.numberOutput("Slot4_Freq").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private final FourSlotBuffer buffer = new FourSlotBuffer();

    private double radius = SculkAcousticLogic.DEFAULT_RADIUS;
    private double minFreq = 0.0;
    private double maxFreq = 100_000.0;
    private String filterName = "";

    private String registeredDim = "";
    private boolean chunkUnloaded = false;

    public WireSculkSensorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_SCULK_SENSOR.get(), pos, state);
    }

    /** Returns {@code true} if any {@link BlockTags#OCCLUDES_VIBRATION_SIGNALS} (Wool) block lies between A and B. */
    public static boolean isWoolOccluded(ServerLevel sl, Vec3d a, Vec3d b) {
        Vec3 start = new Vec3(a.x(), a.y(), a.z());
        Vec3 end = new Vec3(b.x(), b.y(), b.z());
        HitResult hit = sl.isBlockInLine(new ClipBlockStateContext(
                start, end, state -> state.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS)));
        return hit.getType() == HitResult.Type.BLOCK;
    }

    private void onAcousticReceived(ServerLevel sl, AcousticEvent event) {
        if (!SculkAcousticLogic.matchesFilter(event.soundName(), event.frequencyHz(), minFreq, maxFreq, filterName)) {
            return;
        }
        buffer.push(event, SculkAcousticLogic.DEFAULT_EVENT_TTL_TICKS);
        BlockState state = getBlockState();
        if (state.hasProperty(WireSculkSensorBlock.POWERED) && !state.getValue(WireSculkSensorBlock.POWERED)) {
            sl.setBlock(worldPosition, state.setValue(WireSculkSensorBlock.POWERED, true), Block.UPDATE_CLIENTS);
        }
        if (!sl.getBlockTicks().hasScheduledTick(worldPosition, state.getBlock())) {
            sl.scheduleTick(worldPosition, state.getBlock(), 4);
        }
        pushOutputs(sl);
    }

    public boolean tickDecay(ServerLevel sl, int deltaTicks) {
        if (buffer.tickDecay(deltaTicks)) {
            pushOutputs(sl);
        }
        return buffer.isActive();
    }

    private void syncListener(ServerLevel sl) {
        String dim = sl.dimension().location().toString();
        NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
        if (!registeredDim.isEmpty() && !registeredDim.equals(dim)) {
            SculkAcousticRegistry.unregister(registeredDim, addr);
        }
        Vec3 global = SableHelper.projectToGlobal(sl, Vec3.atCenterOf(worldPosition));
        SculkAcousticRegistry.registerOrUpdate(
                dim, addr, new Vec3d(global.x, global.y, global.z), radius,
                ev -> onAcousticReceived(sl, ev)
        );
        registeredDim = dim;
    }

    private void unregisterListener() {
        if (!registeredDim.isEmpty()) {
            SculkAcousticRegistry.unregister(registeredDim, NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            registeredDim = "";
        }
    }

    private void pushOutputs(ServerLevel sl) {
        if (writeOutputsFromBuffer()) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(addr);
        }
    }

    private boolean writeOutputsFromBuffer() {
        AcousticEvent s0 = buffer.getSlot(0);
        AcousticEvent s1 = buffer.getSlot(1);
        AcousticEvent s2 = buffer.getSlot(2);
        AcousticEvent s3 = buffer.getSlot(3);

        boolean changed = false;
        changed |= setOut("Active", WireValue.ofBoolean(s0 != null));
        changed |= setOut("SoundName", WireValue.ofString(s0 != null ? s0.soundName() : ""));
        changed |= setOut("Position", s0 != null
                ? WireValue.ofVector(s0.worldPos().x(), s0.worldPos().y(), s0.worldPos().z())
                : WireValue.ofVector(0, 0, 0));
        changed |= setOut("Distance", WireValue.ofNumber(s0 != null ? s0.distance() : 0.0));
        changed |= setOut("Frequency", WireValue.ofNumber(s0 != null ? s0.frequencyHz() : 0.0));
        changed |= setOut("Source", WireValue.ofTarget(s0 != null ? s0.source() : TargetRef.EMPTY));
        changed |= setOut("HeartbeatFreq", WireValue.ofNumber(s0 != null ? s0.wardenHeartbeatHz() : 0.0));
        changed |= setOut("Agitation", WireValue.ofNumber(s0 != null ? s0.wardenAgitation() : 0.0));
        changed |= setOut("ActiveSlots", WireValue.ofNumber(buffer.activeCount()));

        changed |= setOut("Slot2_Sound", WireValue.ofString(s1 != null ? s1.soundName() : ""));
        changed |= setOut("Slot2_Freq", WireValue.ofNumber(s1 != null ? s1.frequencyHz() : 0.0));
        changed |= setOut("Slot3_Sound", WireValue.ofString(s2 != null ? s2.soundName() : ""));
        changed |= setOut("Slot3_Freq", WireValue.ofNumber(s2 != null ? s2.frequencyHz() : 0.0));
        changed |= setOut("Slot4_Sound", WireValue.ofString(s3 != null ? s3.soundName() : ""));
        changed |= setOut("Slot4_Freq", WireValue.ofNumber(s3 != null ? s3.frequencyHz() : 0.0));
        return changed;
    }

    private boolean setOut(String portId, WireValue value) {
        WireValue prev = outputs.get(portId);
        if (Objects.equals(prev, value)) {
            return false;
        }
        outputs.put(portId, value);
        return true;
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                syncListener(sl);
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
                LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        unregisterListener();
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
        unregisterListener();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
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

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) return v;
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) { return cachedInputs.get(inputPortId); }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) cachedInputs.remove(inputPortId);
        else cachedInputs.put(inputPortId, value);
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) { return constantOverrides.get(inputPortId); }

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
    public boolean evaluate(WireEvaluationContext context) {
        radius = SculkAcousticLogic.clampRadius(context.getInput("Radius").asNumber());
        minFreq = Math.max(0.0, context.getInput("MinFreq").asNumber());
        double rawMax = context.getInput("MaxFreq").asNumber();
        maxFreq = (Double.isFinite(rawMax) && rawMax > 0.0) ? rawMax : 100_000.0;
        filterName = context.getInput("FilterName").asString();
        if (level instanceof ServerLevel sl) {
            syncListener(sl);
        }
        return writeOutputsFromBuffer();
    }

    @Override
    public String getInspectTitle(int slot) { return "Wired Sculk Acoustic Sensor"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        int c = buffer.activeCount();
        return c > 0 ? "[" + c + " Active]" : "[Listening]";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("Radius", radius);
        tag.putDouble("MinFreq", minFreq);
        tag.putDouble("MaxFreq", maxFreq);
        if (!filterName.isEmpty()) {
            tag.putString("FilterName", filterName);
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
        radius = tag.contains("Radius") ? SculkAcousticLogic.clampRadius(tag.getDouble("Radius")) : SculkAcousticLogic.DEFAULT_RADIUS;
        minFreq = Math.max(0.0, tag.getDouble("MinFreq"));
        maxFreq = tag.contains("MaxFreq") ? tag.getDouble("MaxFreq") : 100_000.0;
        filterName = tag.getString("FilterName");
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
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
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
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Wired Sculk Acoustic Sensor").withStyle(ChatFormatting.GOLD));
        AcousticEvent latest = buffer.getSlot(0);
        if (latest != null) {
            String band = SculkAcousticLogic.isInfrasound(latest.frequencyHz()) ? "INFRASOUND"
                    : (SculkAcousticLogic.isUltrasound(latest.frequencyHz()) ? "ULTRASOUND" : "AUDIBLE");
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    [%s] %s · %.0f Hz @ %.1fm", band, latest.soundName(), latest.frequencyHz(), latest.distance()))
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Listening (%.0fm | %.0f–%.0f Hz | 4 slots)", radius, minFreq, maxFreq))
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }
}

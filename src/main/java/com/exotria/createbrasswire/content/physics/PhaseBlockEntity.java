package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.PhaseBlockLogic;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for the chunk-baked {@code Phase / Fading Block} ({@code phase_block}).
 *
 * <p>Drives {@link PhaseBlock#SOLID}, color tinting, static block-model mimic via {@link ModelData},
 * and rate-limited {@link PhaseBlock#LIGHT} ({@code <= 2 Hz}) with zero BER overhead.
 */
public class PhaseBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    public static final ModelProperty<BlockState> MIMIC_STATE_PROP = new ModelProperty<>();
    public static final ModelProperty<Integer> TINT_RGB_PROP = new ModelProperty<>();
    public static final ModelProperty<Boolean> SOLID_PROP = new ModelProperty<>();

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Solid", 1.0),
            PortSpec.anyInput("Color"),
            PortSpec.numberInput("Light", 0.0).asAdvanced(),
            PortSpec.numberInput("Invert", 0.0).asAdvanced(),

            PortSpec.numberOutput("IsSolid"),
            PortSpec.numberOutput("CurrentLight"),
            PortSpec.stringOutput("MimicBlock").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    @Nullable
    private BlockState mimicState = null;
    private int tintRgb = PhaseBlockLogic.DEFAULT_COLOR_RGB;
    private int desiredLight = 0;
    private long lastLightUpdateTick = -100L;
    private boolean wireRegistered = false;
    private boolean chunkUnloaded = false;

    public PhaseBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PHASE_BLOCK.get(), pos, state);
    }

    @Nullable
    public BlockState getMimicState() {
        return mimicState;
    }

    public boolean hasMimicState() {
        return mimicState != null;
    }

    public int getTintRgb() {
        return tintRgb;
    }

    public void setMimicState(@Nullable BlockState nextMimic) {
        if (Objects.equals(this.mimicState, nextMimic)) {
            return;
        }
        this.mimicState = nextMimic;
        setChanged();
        syncVisuals();
        if (level instanceof ServerLevel sl) {
            if (updateOutputs()) {
                LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
            }
        }
    }

    public void tickServer() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (!wireRegistered) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            if (updateOutputs()) {
                LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
            }
        }
        // Only runs when a rate-limited Light change is pending (0 cost when steady)
        BlockState state = getBlockState();
        if (state.hasProperty(PhaseBlock.LIGHT)) {
            int curLight = state.getValue(PhaseBlock.LIGHT);
            long now = sl.getGameTime();
            if (PhaseBlockLogic.canApplyLightChange(curLight, desiredLight, now, lastLightUpdateTick)) {
                lastLightUpdateTick = now;
                sl.setBlock(worldPosition, state.setValue(PhaseBlock.LIGHT, desiredLight), Block.UPDATE_ALL);
                if (updateOutputs()) {
                    LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
                }
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level == null) {
            return;
        }
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            requestModelDataUpdate();
        } else if (level instanceof ServerLevel sl) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                wireRegistered = false;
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
                wireRegistered = false;
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }

    private void syncVisuals() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        } else if (level != null) {
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    @Override
    public ModelData getModelData() {
        boolean solid = !getBlockState().hasProperty(PhaseBlock.SOLID) || getBlockState().getValue(PhaseBlock.SOLID);
        ModelData.Builder builder = ModelData.builder()
                .with(TINT_RGB_PROP, tintRgb)
                .with(SOLID_PROP, solid);
        if (mimicState != null) {
            builder.with(MIMIC_STATE_PROP, mimicState);
        }
        return builder.build();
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
        if (value == null) {
            cachedInputs.remove(inputPortId);
        } else {
            cachedInputs.put(inputPortId, value);
        }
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
            NodeAddr addr = nodeAddr();
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
        }
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        WireConnection rem = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (rem != null) {
            setChanged();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        boolean solidIn = ctx.getInput("Solid").asBoolean();
        boolean invertIn = ctx.getInput("Invert").asBoolean();
        boolean nextSolid = PhaseBlockLogic.resolveSolid(solidIn, invertIn);

        int nextTint = (inputConnections.containsKey("Color") || constantOverrides.containsKey("Color"))
                ? PhaseBlockLogic.parseColorRgb(ctx.getInput("Color"), PhaseBlockLogic.DEFAULT_COLOR_RGB)
                : PhaseBlockLogic.DEFAULT_COLOR_RGB;

        desiredLight = PhaseBlockLogic.clampLight(ctx.getInput("Light").asNumber());

        BlockState state = getBlockState();
        BlockState updated = state;
        boolean stateChanged = false;
        if (state.hasProperty(PhaseBlock.SOLID) && state.getValue(PhaseBlock.SOLID) != nextSolid) {
            updated = updated.setValue(PhaseBlock.SOLID, nextSolid);
            stateChanged = true;
        }
        if (state.hasProperty(PhaseBlock.LIGHT)) {
            int curLight = state.getValue(PhaseBlock.LIGHT);
            long now = sl.getGameTime();
            if (PhaseBlockLogic.canApplyLightChange(curLight, desiredLight, now, lastLightUpdateTick)) {
                lastLightUpdateTick = now;
                updated = updated.setValue(PhaseBlock.LIGHT, desiredLight);
                stateChanged = true;
            }
        }
        if (stateChanged) {
            sl.setBlock(worldPosition, updated, Block.UPDATE_ALL);
        }

        if (nextTint != tintRgb) {
            tintRgb = nextTint;
            setChanged();
            syncVisuals();
        }
        return updateOutputs();
    }

    private boolean updateOutputs() {
        BlockState state = getBlockState();
        boolean isSolid = !state.hasProperty(PhaseBlock.SOLID) || state.getValue(PhaseBlock.SOLID);
        int curLight = state.hasProperty(PhaseBlock.LIGHT) ? state.getValue(PhaseBlock.LIGHT) : 0;
        String mimicId = "";
        if (mimicState != null) {
            ResourceLocation key = BuiltInRegistries.BLOCK.getKey(mimicState.getBlock());
            mimicId = key != null ? key.toString() : "";
        }
        boolean changed = false;
        changed |= putOut("IsSolid", WireValue.ofNumber(isSolid ? 1.0 : 0.0));
        changed |= putOut("CurrentLight", WireValue.ofNumber(curLight));
        changed |= putOut("MimicBlock", WireValue.ofString(mimicId));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        WireValue prev = outputs.put(name, next);
        return !Objects.equals(prev, next);
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Phase / Fading Block";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        boolean solid = !getBlockState().hasProperty(PhaseBlock.SOLID) || getBlockState().getValue(PhaseBlock.SOLID);
        return solid ? "[SOLID]" : "[FADED]";
    }

    @Override
    public void transform(BlockEntity blockEntity, StructureTransform transform) {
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
            syncVisuals();
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean solid = !getBlockState().hasProperty(PhaseBlock.SOLID) || getBlockState().getValue(PhaseBlock.SOLID);
        int curLight = getBlockState().hasProperty(PhaseBlock.LIGHT) ? getBlockState().getValue(PhaseBlock.LIGHT) : 0;
        tooltip.add(Component.literal("    Phase / Fading Block").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    State: %s · Light: %d · Tint: #%06X", solid ? "SOLID" : "FADED", curLight, tintRgb & 0xFFFFFF))
                .withStyle(solid ? ChatFormatting.GREEN : ChatFormatting.AQUA));
        if (mimicState != null) {
            tooltip.add(Component.literal("    Mimic: " + mimicState.getBlock().getName().getString())
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("TintRgb", tintRgb);
        tag.putInt("DesiredLight", desiredLight);
        if (mimicState != null) {
            tag.put("MimicState", NbtUtils.writeBlockState(mimicState));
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
        if (tag.contains("TintRgb", Tag.TAG_INT)) {
            tintRgb = tag.getInt("TintRgb") & 0xFFFFFF;
        }
        desiredLight = tag.getInt("DesiredLight");
        if (tag.contains("MimicState", Tag.TAG_COMPOUND)) {
            mimicState = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("MimicState"));
        } else {
            mimicState = null;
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
        tag.putInt("TintRgb", tintRgb);
        if (mimicState != null) {
            tag.put("MimicState", NbtUtils.writeBlockState(mimicState));
        }
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        int prevTint = tintRgb;
        BlockState prevMimic = mimicState;
        if (tag.contains("TintRgb", Tag.TAG_INT)) {
            tintRgb = tag.getInt("TintRgb") & 0xFFFFFF;
        }
        if (tag.contains("MimicState", Tag.TAG_COMPOUND)) {
            mimicState = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("MimicState"));
        } else {
            mimicState = null;
        }
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        if (level != null && level.isClientSide && (prevTint != tintRgb || !Objects.equals(prevMimic, mimicState))) {
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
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
}

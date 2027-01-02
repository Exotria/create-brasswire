package com.exotria.createbrasswire.content.holo;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.FlightTrackBuffer;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.HoloMode;
import com.exotria.createbrasswire.core.holo.HoloProjectorLogic.PrimitiveShape;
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
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Event-driven Priority 5A {@code Brass Hologram Emitter & Topographic Holo-Table} block entity
 * ({@code 0} idle server TPS).
 */
public class HoloProjectorBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Active", 1.0),
            PortSpec.numberInput("Mode", 0.0),
            PortSpec.stringInput("Text"),
            PortSpec.vectorInput("Offset"),
            PortSpec.anyInput("Color"),
            PortSpec.numberInput("Scale", 1.0),
            PortSpec.numberInput("Yaw", 0.0).asAdvanced(),
            PortSpec.numberInput("Pitch", 0.0).asAdvanced(),
            PortSpec.numberInput("Shape", 0.0).asAdvanced(),
            PortSpec.numberInput("FaceCamera", 1.0).asAdvanced(),
            PortSpec.vectorInput("Pin1").asAdvanced(),
            PortSpec.vectorInput("Pin2").asAdvanced(),
            PortSpec.vectorInput("Pin3").asAdvanced(),
            PortSpec.vectorInput("TrackPos").asAdvanced(),
            PortSpec.numberInput("Record", 0.0).asAdvanced(),
            PortSpec.numberInput("Scrub", 1.0).asAdvanced(),
            PortSpec.numberInput("ClearTrack", 0.0).asAdvanced(),

            PortSpec.numberOutput("ActiveOut"),
            PortSpec.numberOutput("ModeId"),
            PortSpec.numberOutput("TrackSamples").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private boolean active = true;
    private int storedMode = 0;
    private HoloMode effectiveMode = HoloMode.PRIMITIVE;
    private PrimitiveShape shape = PrimitiveShape.CUBE;
    private String text = "";
    private Vec3d offset = new Vec3d(0.0, 1.35, 0.0);
    private int colorRgb = HoloProjectorLogic.DEFAULT_HOLO_RGB;
    private double scale = 1.0;
    private double yawDeg = 0.0;
    private double pitchDeg = 0.0;
    private boolean faceCamera = true;
    private boolean calibratedLensInstalled = false;

    private final List<Vec3d> pins = new ArrayList<>();
    private final FlightTrackBuffer flightTrack = new FlightTrackBuffer();
    private double scrub = 1.0;
    private boolean prevClearHigh = false;
    private boolean chunkUnloaded = false;

    public HoloProjectorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HOLO_PROJECTOR.get(), pos, state);
    }

    public boolean isHoloActive() { return active; }
    public HoloMode getEffectiveMode() { return effectiveMode; }
    public PrimitiveShape getShape() { return shape; }
    public String getText() { return text; }
    public Vec3d getOffset() { return offset; }
    public int getColorRgb() { return colorRgb; }
    public double getScale() { return scale; }
    public double getYawDeg() { return yawDeg; }
    public double getPitchDeg() { return pitchDeg; }
    public boolean isFaceCamera() { return faceCamera; }
    public boolean hasCalibratedLens() { return calibratedLensInstalled; }
    public List<Vec3d> getPins() { return pins; }
    public List<Vec3d> getFlightTrackSnapshot() { return flightTrack.snapshot(); }
    public Vec3d getScrubMarkerPos() { return flightTrack.sampleScrub(scrub); }

    public double getTopoWorldRadius() {
        return calibratedLensInstalled
                ? HoloProjectorLogic.LENS_TOPO_WORLD_RADIUS
                : HoloProjectorLogic.BASE_TOPO_WORLD_RADIUS;
    }

    public boolean installCalibratedLens(Player player, ItemStack stack) {
        if (calibratedLensInstalled || !(level instanceof ServerLevel sl)) {
            return false;
        }
        calibratedLensInstalled = true;
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        setChanged();
        syncClient();
        sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.35f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.holo_lens_installed"), true);
        return true;
    }

    public void cycleStoredMode(Player player) {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        storedMode = (storedMode + 1) % 4;
        effectiveMode = HoloMode.fromId(storedMode);
        setChanged();
        syncClient();
        LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        sl.playSound(null, worldPosition, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.45f, 1.2f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.holo_mode", effectiveMode.displayName), true);
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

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
        if (changed) { setChanged(); syncClient(); }
    }

    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public WireValue getOutputValue(String id) {
        WireValue v = outputs.get(id);
        if (v != null) return v;
        PortSpec spec = findPort(id, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }
    @Override public Map<String, WireConnection> getInputConnections() { return Collections.unmodifiableMap(inputConnections); }
    @Override public WireValue getCachedInputValue(String id) { return cachedInputs.get(id); }
    @Override public void setCachedInputValue(String id, WireValue v) { if (v == null) cachedInputs.remove(id); else cachedInputs.put(id, v); }
    @Override public WireValue getConstantOverride(String id) { return constantOverrides.get(id); }
    @Override public void setConnection(int slot, String id, WireConnection c) {
        if (c == null) { inputConnections.remove(id); cachedInputs.remove(id); } else { inputConnections.put(id, c); }
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
        }
        setChanged(); syncClient();
    }
    @Override public boolean removeConnection(int slot, String id) {
        if (inputConnections.remove(id) != null) {
            cachedInputs.remove(id);
            setChanged(); syncClient();
            if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().scheduleDirty(nodeAddr());
            }
            return true;
        }
        return false;
    }
    @Override public void removeConnectionInternal(int slot, String id) {
        if (inputConnections.remove(id) != null) { cachedInputs.remove(id); setChanged(); syncClient(); }
    }

    @Override
    public boolean evaluate(WireEvaluationContext ctx) {
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        boolean nextActive = ctx.getInput("Active").asBoolean();
        boolean modeWired = inputConnections.containsKey("Mode") || constantOverrides.containsKey("Mode");
        int rawMode = (int) Math.rint(ctx.getInput("Mode").asNumber());
        String rawText = ctx.getInput("Text").asString().trim();
        if (rawText.length() > 64) rawText = rawText.substring(0, 64);

        HoloMode nextMode = HoloProjectorLogic.resolveMode(rawMode, modeWired, storedMode, !rawText.isEmpty());
        PrimitiveShape nextShape = PrimitiveShape.fromId((int) Math.rint(ctx.getInput("Shape").asNumber()));

        boolean offsetWired = inputConnections.containsKey("Offset") || constantOverrides.containsKey("Offset");
        Vec3d nextOffset = offsetWired
                ? HoloProjectorLogic.clampOffset(ctx.getInput("Offset").asVector())
                : new Vec3d(0.0, 1.35, 0.0);

        int fallbackRgb = nextMode == HoloMode.BILLBOARD_TEXT
                ? HoloProjectorLogic.DEFAULT_TEXT_RGB
                : HoloProjectorLogic.DEFAULT_HOLO_RGB;
        int nextColor = HoloProjectorLogic.parseColorRgb(ctx.getInput("Color"), fallbackRgb);
        double nextScale = HoloProjectorLogic.clampScale(ctx.getInput("Scale").asNumber());
        double nextYaw = ctx.getInput("Yaw").asNumber();
        double nextPitch = ctx.getInput("Pitch").asNumber();
        boolean nextFaceCam = ctx.getInput("FaceCamera").asBoolean();

        List<Vec3d> nextPins = new ArrayList<>(3);
        for (int i = 1; i <= 3; i++) {
            String p = "Pin" + i;
            if (inputConnections.containsKey(p) || constantOverrides.containsKey(p)) {
                nextPins.add(ctx.getInput(p).asVector());
            }
        }

        boolean clearHigh = ctx.getInput("ClearTrack").asBoolean();
        if (!prevClearHigh && clearHigh) {
            flightTrack.clear();
        }
        prevClearHigh = clearHigh;

        boolean trackChanged = false;
        if (ctx.getInput("Record").asBoolean()
                && (inputConnections.containsKey("TrackPos") || constantOverrides.containsKey("TrackPos"))) {
            int before = flightTrack.size();
            flightTrack.record(ctx.getInput("TrackPos").asVector());
            trackChanged = flightTrack.size() != before;
        }
        double nextScrub = Math.max(0.0, Math.min(1.0, ctx.getInput("Scrub").asNumber()));

        boolean visualChanged = nextActive != active
                || nextMode != effectiveMode
                || nextShape != shape
                || !rawText.equals(text)
                || !nextOffset.equals(offset)
                || nextColor != colorRgb
                || Math.abs(nextScale - scale) > 1e-3
                || Math.abs(nextYaw - yawDeg) > 1e-2
                || Math.abs(nextPitch - pitchDeg) > 1e-2
                || nextFaceCam != faceCamera
                || !nextPins.equals(pins)
                || Math.abs(nextScrub - scrub) > 1e-3
                || trackChanged;

        boolean activeFlipped = nextActive != active;
        active = nextActive;
        effectiveMode = nextMode;
        shape = nextShape;
        text = rawText;
        offset = nextOffset;
        colorRgb = nextColor;
        scale = nextScale;
        yawDeg = Double.isFinite(nextYaw) ? nextYaw : 0.0;
        pitchDeg = Double.isFinite(nextPitch) ? nextPitch : 0.0;
        faceCamera = nextFaceCam;
        pins.clear();
        pins.addAll(nextPins);
        scrub = Double.isFinite(nextScrub) ? nextScrub : 1.0;

        if (activeFlipped) {
            BlockState st = getBlockState();
            if (st.hasProperty(HoloProjectorBlock.ACTIVE) && st.getValue(HoloProjectorBlock.ACTIVE) != active) {
                sl.setBlock(worldPosition, st.setValue(HoloProjectorBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
            }
        }
        if (visualChanged) {
            syncClient();
        }

        boolean changed = false;
        changed |= putOut("ActiveOut", WireValue.ofBoolean(active));
        changed |= putOut("ModeId", WireValue.ofNumber(effectiveMode.id));
        changed |= putOut("TrackSamples", WireValue.ofNumber(flightTrack.size()));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        return !Objects.equals(outputs.put(name, next), next);
    }

    @Override public String getInspectTitle(int slot) { return "Brass Hologram Emitter"; }
    @Override public String getExtraStatusBadge(int slot) {
        return active ? "[" + effectiveMode.displayName + "]" : "[OFF]";
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Brass Hologram Emitter").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("    Mode: " + effectiveMode.displayName
                        + (calibratedLensInstalled ? " · 64m Calibrated Lens" : " · 32m Standard"))
                .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        return true;
    }

    private void writeHoloSyncTag(CompoundTag tag) {
        tag.putBoolean("HoloActive", active);
        tag.putInt("StoredMode", storedMode);
        tag.putInt("HoloMode", effectiveMode.id);
        tag.putInt("HoloShape", shape.id);
        if (!text.isEmpty()) tag.putString("HoloText", text);
        tag.putDouble("OffX", offset.x());
        tag.putDouble("OffY", offset.y());
        tag.putDouble("OffZ", offset.z());
        tag.putInt("HoloColor", colorRgb);
        tag.putDouble("HoloScale", scale);
        tag.putDouble("HoloYaw", yawDeg);
        tag.putDouble("HoloPitch", pitchDeg);
        tag.putBoolean("FaceCam", faceCamera);
        tag.putBoolean("CalibLens", calibratedLensInstalled);
        tag.putDouble("Scrub", scrub);
        if (!pins.isEmpty()) {
            ListTag pinList = new ListTag();
            for (Vec3d p : pins) {
                pinList.add(DoubleTag.valueOf(p.x()));
                pinList.add(DoubleTag.valueOf(p.y()));
                pinList.add(DoubleTag.valueOf(p.z()));
            }
            tag.put("HoloPins", pinList);
        }
        List<Vec3d> track = flightTrack.snapshot();
        if (!track.isEmpty()) {
            ListTag trList = new ListTag();
            for (Vec3d p : track) {
                trList.add(DoubleTag.valueOf(p.x()));
                trList.add(DoubleTag.valueOf(p.y()));
                trList.add(DoubleTag.valueOf(p.z()));
            }
            tag.put("FlightTrack", trList);
        }
    }

    private void readHoloSyncTag(CompoundTag tag) {
        active = !tag.contains("HoloActive") || tag.getBoolean("HoloActive");
        storedMode = tag.getInt("StoredMode");
        effectiveMode = HoloMode.fromId(tag.getInt("HoloMode"));
        shape = PrimitiveShape.fromId(tag.getInt("HoloShape"));
        text = tag.getString("HoloText");
        if (tag.contains("OffX")) {
            offset = HoloProjectorLogic.clampOffset(new Vec3d(tag.getDouble("OffX"), tag.getDouble("OffY"), tag.getDouble("OffZ")));
        }
        colorRgb = tag.contains("HoloColor") ? tag.getInt("HoloColor") : HoloProjectorLogic.DEFAULT_HOLO_RGB;
        scale = tag.contains("HoloScale") ? HoloProjectorLogic.clampScale(tag.getDouble("HoloScale")) : 1.0;
        yawDeg = tag.getDouble("HoloYaw");
        pitchDeg = tag.getDouble("HoloPitch");
        faceCamera = !tag.contains("FaceCam") || tag.getBoolean("FaceCam");
        calibratedLensInstalled = tag.getBoolean("CalibLens");
        scrub = tag.contains("Scrub") ? tag.getDouble("Scrub") : 1.0;

        pins.clear();
        if (tag.contains("HoloPins", Tag.TAG_LIST)) {
            ListTag list = tag.getList("HoloPins", Tag.TAG_DOUBLE);
            for (int i = 0; i + 2 < list.size(); i += 3) {
                pins.add(new Vec3d(list.getDouble(i), list.getDouble(i + 1), list.getDouble(i + 2)));
            }
        }
        flightTrack.clear();
        if (tag.contains("FlightTrack", Tag.TAG_LIST)) {
            ListTag list = tag.getList("FlightTrack", Tag.TAG_DOUBLE);
            for (int i = 0; i + 2 < list.size(); i += 3) {
                flightTrack.record(new Vec3d(list.getDouble(i), list.getDouble(i + 1), list.getDouble(i + 2)));
            }
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        writeHoloSyncTag(tag);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        if (!constantOverrides.isEmpty()) tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        if (!cachedInputs.isEmpty()) tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        readHoloSyncTag(tag);
        inputConnections.clear(); constantOverrides.clear(); cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag tag = new CompoundTag();
        writeHoloSyncTag(tag);
        if (!inputConnections.isEmpty()) tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        return tag;
    }

    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider r) {
        readHoloSyncTag(tag);
        inputConnections.clear(); AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag(), r);
    }
}

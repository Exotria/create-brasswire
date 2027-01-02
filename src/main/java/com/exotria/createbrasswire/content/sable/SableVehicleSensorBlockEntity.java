package com.exotria.createbrasswire.content.sable;

import com.exotria.createbrasswire.compat.create.contraption.ContraptionWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.sable.OrientationMath;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 multi-slot Sable / Contraption Vehicle Sensor block entity (up to 9 chips per face).
 *
 * <p>Outputs world-projected position, velocity (blocks/sec or blocks/tick), speed, Euler attitude
 * ({@code Pitch}, {@code Yaw}, {@code Roll}, {@code Heading}), {@code AngVel}, and {@code InSubLevel}.
 * Automatically transitions to contraption-live telemetry when mounted on a moving Create contraption.
 */
public class SableVehicleSensorBlockEntity extends AbstractWireBlockEntity implements ClipboardCloneable {

    private static final List<PortSpec> PORTS = ContraptionWireNode.VEHICLE_SENSOR_PORTS;

    public final class SensorSlot implements WireNode {
        private final int slotIndex;
        private boolean occupied = false;
        private String label = "";
        private boolean blocksPerSecond = true;
        private boolean activeSubLevel = false;
        private final Map<String, WireValue> outs = new LinkedHashMap<>();

        SensorSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public boolean isOccupied() {
            return occupied;
        }

        public String getLabel() {
            return label;
        }

        public boolean isBlocksPerSecond() {
            return blocksPerSecond;
        }

        public boolean isActiveSubLevel() {
            return activeSubLevel;
        }

        void reset() {
            clear();
            occupied = true;
        }

        void clear() {
            occupied = false;
            label = "";
            blocksPerSecond = true;
            activeSubLevel = false;
            outs.clear();
        }

        public SlotVisual toVisual() {
            if (!occupied) {
                return SlotVisual.EMPTY;
            }
            return SlotVisual.of(activeSubLevel ? "vs_active" : "vs_idle");
        }

        void configure(boolean bps, String newLabel) {
            this.blocksPerSecond = bps;
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
            if (level != null && !level.isClientSide) {
                SableHelper.TelemetrySnapshot snap = SableHelper.sampleTelemetry(level, worldPosition);
                applySnapshot(snap);
            }
            syncToClientsImmediate();
        }

        boolean applySnapshot(SableHelper.TelemetrySnapshot snap) {
            if (!occupied) {
                return false;
            }
            double unitScale = blocksPerSecond ? 20.0 : 1.0;
            Vec3d vel = new Vec3d(
                    snap.velocityBlocksPerTick().x() * unitScale,
                    snap.velocityBlocksPerTick().y() * unitScale,
                    snap.velocityBlocksPerTick().z() * unitScale
            );
            Vec3d localVelRaw = snap.localVelocityBlocksPerTick() == null ? Vec3d.ZERO : snap.localVelocityBlocksPerTick();
            Vec3d localVel = new Vec3d(
                    localVelRaw.x() * unitScale,
                    localVelRaw.y() * unitScale,
                    localVelRaw.z() * unitScale
            );
            double speed = Math.sqrt(vel.x() * vel.x() + vel.y() * vel.y() + vel.z() * vel.z());
            OrientationMath.EulerAngles angles = snap.orientation();

            boolean visualChanged = activeSubLevel != snap.inSubLevel();
            activeSubLevel = snap.inSubLevel();

            boolean changed = false;
            changed |= setOutApprox("InSubLevel", WireValue.ofBoolean(snap.inSubLevel()));
            changed |= setOutApprox("Position", WireValue.ofVector(snap.globalPosition()));
            changed |= setOutApprox("Velocity", WireValue.ofVector(vel));
            changed |= setOutApprox("Speed", WireValue.ofNumber(speed));
            changed |= setOutApprox("Pitch", WireValue.ofNumber(angles.pitchDeg()));
            changed |= setOutApprox("Yaw", WireValue.ofNumber(angles.yawDeg()));
            changed |= setOutApprox("Roll", WireValue.ofNumber(angles.rollDeg()));
            changed |= setOutApprox("Heading", WireValue.ofNumber(angles.headingDeg()));
            changed |= setOutApprox("AngVel", WireValue.ofVector(snap.angularVelocityDegPerSec()));
            changed |= setOutApprox("LocalVelocity", WireValue.ofVector(localVel));
            changed |= setOutApprox("SubLevel", WireValue.ofTarget(snap.subLevelTarget()));

            if (changed) {
                notifyOutputsChanged(slotIndex);
            }
            return changed || visualChanged;
        }

        private boolean setOutApprox(String portId, WireValue newValue) {
            WireValue sanitized = newValue == null ? WireValue.ZERO : newValue;
            WireValue prev = outs.get(portId);
            if (prev != null && approxEqual(prev, sanitized)) {
                return false;
            }
            outs.put(portId, sanitized);
            return true;
        }

        @Override
        public List<PortSpec> getPorts() {
            return PORTS;
        }

        @Override
        public WireValue getOutputValue(String portId) {
            WireValue v = outs.get(portId);
            if (v != null) {
                return v;
            }
            PortSpec spec = findPort(portId, PortDirection.OUTPUT);
            return spec != null ? spec.defaultValue() : WireValue.ZERO;
        }

        @Override
        public Map<String, WireConnection> getInputConnections() {
            return Collections.emptyMap();
        }

        @Override
        public WireValue getCachedInputValue(String inputPortId) {
            return null;
        }

        @Override
        public void setCachedInputValue(String inputPortId, WireValue value) {
        }

        @Override
        public WireValue getConstantOverride(String inputPortId) {
            return null;
        }

        @Override
        public boolean evaluate(WireEvaluationContext context) {
            return false;
        }

        String getInspectTitle() {
            String prefix = getOccupiedCount() > 1 ? "[#" + (slotIndex + 1) + "] " : "";
            String state = activeSubLevel ? "Sublevel" : "World";
            return label.isEmpty()
                    ? prefix + "Vehicle Sensor [" + state + "]"
                    : prefix + label + " [Sensor: " + state + "]";
        }

        String getBadge() {
            return activeSubLevel ? "Sublevel Active" : "Static";
        }

        void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            if (!label.isEmpty()) {
                lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.literal(
                    (activeSubLevel ? "Sublevel Active" : "Static World") + slotTag
                            + " | Units: " + (blocksPerSecond ? "m/s" : "m/tick"))
                    .withStyle(activeSubLevel ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            double spd = getOutputValue("Speed").asNumber();
            double pitch = getOutputValue("Pitch").asNumber();
            double hdg = getOutputValue("Heading").asNumber();
            double roll = getOutputValue("Roll").asNumber();
            lines.add(Component.literal(String.format(
                    Locale.ROOT,
                    "Spd: %.2f | Hdg: %.1f° | P/R: %.1f° / %.1f°",
                    spd, hdg, pitch, roll
            )).withStyle(ChatFormatting.GREEN));
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            if (!label.isEmpty()) {
                t.putString("Label", label);
            }
            t.putBoolean("BlocksPerSec", blocksPerSecond);
            t.putBoolean("ActiveSub", activeSubLevel);
            if (!outs.isEmpty()) {
                t.put("Outputs", writeValueMapTag(outs));
            }
            return t;
        }

        void load(CompoundTag t) {
            clear();
            occupied = true;
            label = t.getString("Label");
            blocksPerSecond = !t.contains("BlocksPerSec") || t.getBoolean("BlocksPerSec");
            activeSubLevel = t.getBoolean("ActiveSub");
            readValueMapTag(t, "Outputs", outs);
        }
    }

    private final SensorSlot[] slots = new SensorSlot[ChipGridGeometry.MAX_SLOTS];

    public SableVehicleSensorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SABLE_VEHICLE_SENSOR.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i] = new SensorSlot(i);
        }
        slots[4].reset();
    }

    public SensorSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (SensorSlot ss : slots) {
            ss.clear();
        }
        slots[clamped].reset();
        registerInHost();
        if (level != null && !level.isClientSide) {
            slots[clamped].applySnapshot(SableHelper.sampleTelemetry(level, worldPosition));
            refreshTelemetryPollSchedule();
        }
        syncToClientsImmediate();
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) {
            return false;
        }
        slots[clamped].reset();
        registerInHost();
        if (level != null && !level.isClientSide) {
            slots[clamped].applySnapshot(SableHelper.sampleTelemetry(level, worldPosition));
            refreshTelemetryPollSchedule();
        }
        syncToClientsImmediate();
        return true;
    }

    @Override
    public ItemStack removeChipSlot(int slot) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (!slots[clamped].isOccupied()) {
            return ItemStack.EMPTY;
        }
        slots[clamped].clear();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), clamped));
            refreshTelemetryPollSchedule();
        }
        syncToClientsImmediate();
        return new ItemStack(ModItems.SABLE_VEHICLE_SENSOR.get());
    }

    public void configureSlot(int slot, boolean blocksPerSecond, String label) {
        SensorSlot ss = getSlot(slot);
        if (ss.isOccupied()) {
            ss.configure(blocksPerSecond, label);
        }
    }

    private void refreshTelemetryPollSchedule() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (getOccupiedCount() > 0 && SableHelper.isInSubLevel(level, worldPosition)) {
            registerScheduledPoll(1);
        } else {
            unregisterScheduledPoll();
        }
    }

    @Override
    public void onScheduledPoll(long gameTime) {
        if (level == null || level.isClientSide) {
            return;
        }
        SableHelper.TelemetrySnapshot snap = SableHelper.sampleTelemetry(level, worldPosition);
        boolean anyChanged = false;
        for (SensorSlot ss : slots) {
            if (ss.isOccupied() && ss.applySnapshot(snap)) {
                anyChanged = true;
            }
        }
        if (anyChanged) {
            setChanged();
            syncVisualThrottled();
        }
    }

    @Override public int getSlotCount() { return ChipGridGeometry.MAX_SLOTS; }
    @Override public boolean isSlotOccupied(int slot) { return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied(); }
    @Override public WireNode getNodeForSlot(int slot) { return isSlotOccupied(slot) ? slots[slot] : null; }
    @Override public SlotVisual getSlotVisual(int slot) { return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY; }
    @Override public String getInspectTitle(int slot) { return getSlot(slot).getInspectTitle(); }
    @Override public String getExtraStatusBadge(int slot) { return getSlot(slot).getBadge(); }
    @Override public void appendJadeSummary(List<Component> lines, int slot) { if (isSlotOccupied(slot)) slots[slot].appendJade(lines); }
    @Override public List<PortSpec> getPorts() { return PORTS; }
    @Override public boolean evaluate(WireEvaluationContext context) { return false; }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            SableHelper.TelemetrySnapshot snap = SableHelper.sampleTelemetry(level, worldPosition);
            for (SensorSlot ss : slots) {
                if (ss.isOccupied()) {
                    ss.applySnapshot(snap);
                }
            }
            refreshTelemetryPollSchedule();
        }
    }

    @Override
    public String getClipboardKey() {
        return "create_brasswire_vehicle_sensor";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        SensorSlot ss = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
        tag.putBoolean("BlocksPerSec", ss.blocksPerSecond);
        tag.putString("Label", ss.label);
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side, boolean simulate) {
        if (!tag.contains("BlocksPerSec")) {
            return false;
        }
        if (!simulate) {
            SensorSlot ss = slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())];
            ss.configure(tag.getBoolean("BlocksPerSec"), tag.getString("Label"));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (SensorSlot ss : slots) {
            if (ss.isOccupied()) {
                list.add(ss.save());
            }
        }
        tag.put("Slots", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (SensorSlot ss : slots) {
            ss.clear();
        }
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) {
                    slots[idx].load(st);
                }
            }
        }
        if (getOccupiedMask() == 0) {
            slots[4].reset();
        }
    }

    private static boolean approxEqual(WireValue a, WireValue b) {
        if (a.type() != b.type()) {
            return false;
        }
        if (a.type() == PortType.NUMBER) {
            return Math.abs(a.asNumber() - b.asNumber()) < 1e-4;
        }
        if (a.type() == PortType.VECTOR) {
            Vec3d va = a.asVector();
            Vec3d vb = b.asVector();
            return Math.abs(va.x() - vb.x()) < 1e-4
                    && Math.abs(va.y() - vb.y()) < 1e-4
                    && Math.abs(va.z() - vb.z()) < 1e-4;
        }
        return Objects.equals(a, b);
    }
}

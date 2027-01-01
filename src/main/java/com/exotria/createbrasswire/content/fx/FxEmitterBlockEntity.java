package com.exotria.createbrasswire.content.fx;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import com.exotria.createbrasswire.core.port.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.port.WireNode;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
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
import java.util.function.UnaryOperator;

/**
 * 3x3 multi-slot Consolidated FX Emitter block entity (up to 9 independent emitter chips per face).
 *
 * <p>Event-driven sink node with zero idle server ticks: evaluates wire inputs into a compact,
 * validated per-slot snapshot and delta-syncs to tracking clients so particles, trails, and
 * Tesla arcs render locally within each player's FPS budget.
 */
public class FxEmitterBlockEntity extends AbstractWireBlockEntity
        implements ClipboardCloneable, com.exotria.createbrasswire.api.IToolgunLinkable, IFxEmitterHost {

    public final class FxSlot implements WireNode, IFxEmitterHost.SlotView {
        private int slotIndex;
        private boolean occupied = false;
        private String label = "";

        // Configured defaults
        private FxMode mode = FxMode.PARTICLES;
        private String particleId = FxEmitterSpec.DEFAULT_PARTICLE_ID;
        private boolean allowUnrestrictedParticle = false;
        private int defaultColorRgb = FxEmitterSpec.DEFAULT_PARTICLE_RGB;
        private double defaultRateHz = FxEmitterSpec.DEFAULT_RATE_HZ;
        private double defaultSize = FxEmitterSpec.DEFAULT_SIZE;
        private double defaultSpread = FxEmitterSpec.DEFAULT_SPREAD;
        private double defaultWidth = FxEmitterSpec.DEFAULT_WIDTH;
        private double defaultLifetimeSec = FxEmitterSpec.DEFAULT_LIFETIME_SEC;
        private double defaultIntensity = FxEmitterSpec.DEFAULT_ARC_INTENSITY;
        private TargetRef boundTarget = TargetRef.EMPTY;

        // Live evaluated snapshot (synced to clients)
        private boolean active = false;
        private String liveParticleId = FxEmitterSpec.DEFAULT_PARTICLE_ID;
        private int liveColorRgb = FxEmitterSpec.DEFAULT_PARTICLE_RGB;
        private double liveRateHz = FxEmitterSpec.DEFAULT_RATE_HZ;
        private double liveSize = FxEmitterSpec.DEFAULT_SIZE;
        private double liveSpread = FxEmitterSpec.DEFAULT_SPREAD;
        private double liveWidth = FxEmitterSpec.DEFAULT_WIDTH;
        private double liveLifetimeSec = FxEmitterSpec.DEFAULT_LIFETIME_SEC;
        private double liveIntensity = FxEmitterSpec.DEFAULT_ARC_INTENSITY;
        private boolean hasCustomPos = false;
        private Vec3d livePos = Vec3d.ZERO;
        private Vec3d liveVelocity = Vec3d.ZERO;
        private boolean hasCustomStart = false;
        private Vec3d liveStartPos = Vec3d.ZERO;
        private boolean hasCustomEnd = false;
        private Vec3d liveEndPos = Vec3d.ZERO;
        private TargetRef liveTarget = TargetRef.EMPTY;

        // Wire state
        private final Map<String, WireConnection> slotConnections = new LinkedHashMap<>();
        private final Map<String, WireValue> slotCachedInputs = new LinkedHashMap<>();

        FxSlot(int slotIndex) {
            this.slotIndex = slotIndex;
        }

        public int getSlotIndex() { return slotIndex; }
        public boolean isOccupied() { return occupied; }
        public String getLabel() { return label; }
        public FxMode getMode() { return mode; }
        public String getParticleId() { return particleId; }
        public int getDefaultColorRgb() { return defaultColorRgb; }
        public double getDefaultRateHz() { return defaultRateHz; }
        public double getDefaultSize() { return defaultSize; }
        public double getDefaultSpread() { return defaultSpread; }
        public double getDefaultWidth() { return defaultWidth; }
        public double getDefaultLifetimeSec() { return defaultLifetimeSec; }
        public double getDefaultIntensity() { return defaultIntensity; }

        public boolean isActive() { return occupied && active; }
        public String getLiveParticleId() { return liveParticleId; }
        public int getLiveColorRgb() { return liveColorRgb; }
        public double getLiveRateHz() { return liveRateHz; }
        public double getLiveSize() { return liveSize; }
        public double getLiveSpread() { return liveSpread; }
        public double getLiveWidth() { return liveWidth; }
        public double getLiveLifetimeSec() { return liveLifetimeSec; }
        public double getLiveIntensity() { return liveIntensity; }
        public boolean hasCustomPos() { return hasCustomPos; }
        public Vec3d getLivePos() { return livePos; }
        public Vec3d getLiveVelocity() { return liveVelocity; }
        public boolean hasCustomStart() { return hasCustomStart; }
        public Vec3d getLiveStartPos() { return liveStartPos; }
        public boolean hasCustomEnd() { return hasCustomEnd; }
        public Vec3d getLiveEndPos() { return liveEndPos; }
        public TargetRef getLiveTarget() { return liveTarget; }

        void reset() {
            clear();
            occupied = true;
        }

        void clear() {
            occupied = false;
            label = "";
            mode = FxMode.PARTICLES;
            particleId = FxEmitterSpec.DEFAULT_PARTICLE_ID;
            allowUnrestrictedParticle = false;
            defaultColorRgb = FxEmitterSpec.DEFAULT_PARTICLE_RGB;
            defaultRateHz = FxEmitterSpec.DEFAULT_RATE_HZ;
            defaultSize = FxEmitterSpec.DEFAULT_SIZE;
            defaultSpread = FxEmitterSpec.DEFAULT_SPREAD;
            defaultWidth = FxEmitterSpec.DEFAULT_WIDTH;
            defaultLifetimeSec = FxEmitterSpec.DEFAULT_LIFETIME_SEC;
            defaultIntensity = FxEmitterSpec.DEFAULT_ARC_INTENSITY;
            boundTarget = TargetRef.EMPTY;
            resetRuntimeState();
            slotConnections.clear();
            slotCachedInputs.clear();
        }

        void resetRuntimeState() {
            active = false;
            liveParticleId = particleId;
            liveColorRgb = defaultColorRgb;
            liveRateHz = defaultRateHz;
            liveSize = defaultSize;
            liveSpread = defaultSpread;
            liveWidth = defaultWidth;
            liveLifetimeSec = defaultLifetimeSec;
            liveIntensity = defaultIntensity;
            hasCustomPos = false;
            livePos = Vec3d.ZERO;
            liveVelocity = Vec3d.ZERO;
            hasCustomStart = false;
            liveStartPos = Vec3d.ZERO;
            hasCustomEnd = false;
            liveEndPos = Vec3d.ZERO;
            liveTarget = boundTarget;
        }

        public SlotVisual toVisual() {
            if (!occupied) {
                return SlotVisual.EMPTY;
            }
            return active
                    ? SlotVisual.tinted(mode.spriteKey(), liveColorRgb)
                    : SlotVisual.of(mode.spriteKey());
        }

        void configure(
                FxMode newMode,
                String newParticleId,
                boolean allowFullRegistry,
                int newColorRgb,
                double newRateHz,
                double newSize,
                double newSpread,
                double newWidth,
                double newLifetimeSec,
                double newIntensity,
                String newLabel
        ) {
            if (!occupied) {
                return;
            }
            FxMode resolvedMode = newMode == null ? FxMode.PARTICLES : newMode;
            boolean modeChanged = resolvedMode != this.mode;
            this.mode = resolvedMode;
            this.allowUnrestrictedParticle = allowFullRegistry;
            this.particleId = FxEmitterSpec.resolveAllowedParticleId(newParticleId, allowFullRegistry);
            this.defaultColorRgb = newColorRgb & 0xFFFFFF;
            this.defaultRateHz = FxEmitterSpec.clampRateHz(newRateHz);
            this.defaultSize = FxEmitterSpec.clampSize(newSize);
            this.defaultSpread = FxEmitterSpec.clampSpread(newSpread);
            this.defaultWidth = FxEmitterSpec.clampWidth(newWidth);
            this.defaultLifetimeSec = FxEmitterSpec.clampLifetimeSec(newLifetimeSec);
            this.defaultIntensity = FxEmitterSpec.clampArcIntensity(newIntensity);
            this.label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);

            if (modeChanged) {
                List<PortSpec> validPorts = FxEmitterSpec.portsForMode(this.mode);
                slotConnections.keySet().removeIf(portId -> findInputIn(validPorts, portId) == null);
                slotCachedInputs.keySet().removeIf(portId -> findInputIn(validPorts, portId) == null);
                invalidateWireCapability();
            }
            this.liveParticleId = this.particleId;
            this.liveColorRgb = this.defaultColorRgb;
            registerInHost();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        @Override
        public List<PortSpec> getPorts() {
            return FxEmitterSpec.portsForMode(mode);
        }

        @Override
        public WireValue getOutputValue(String portId) {
            return WireValue.ZERO;
        }

        @Override
        public Map<String, WireConnection> getInputConnections() {
            return Collections.unmodifiableMap(slotConnections);
        }

        @Override
        public WireValue getCachedInputValue(String inputPortId) {
            return slotCachedInputs.get(inputPortId);
        }

        @Override
        public void setCachedInputValue(String inputPortId, WireValue value) {
            if (value == null) {
                slotCachedInputs.remove(inputPortId);
            } else {
                slotCachedInputs.put(inputPortId, value);
            }
        }

        @Override
        public WireValue getConstantOverride(String inputPortId) {
            return null;
        }

        @Override
        public boolean evaluate(WireEvaluationContext ctx) {
            boolean nextActive = ctx.isConnected("Active") && ctx.getInput("Active").asBoolean();
            int nextColor = ctx.isConnected("Color")
                    ? FxEmitterSpec.decodeColor(ctx.getInput("Color"), defaultColorRgb)
                    : defaultColorRgb;
            TargetRef nextTarget = ctx.isConnected("Target") ? ctx.getInput("Target").asTarget() : boundTarget;

            boolean allowFull = allowUnrestrictedParticle
                    || (BrasswireConfig.SERVER_SPEC.isLoaded() && BrasswireConfig.SERVER.fxAllowAllParticlesInSurvival.get());
            String nextParticle = particleId;
            double nextRate = defaultRateHz;
            double nextSize = defaultSize;
            double nextSpread = defaultSpread;
            double nextWidth = defaultWidth;
            double nextLife = defaultLifetimeSec;
            double nextIntensity = defaultIntensity;
            boolean nextHasPos = false;
            Vec3d nextPos = Vec3d.ZERO;
            Vec3d nextVel = Vec3d.ZERO;
            boolean nextHasStart = false;
            Vec3d nextStart = Vec3d.ZERO;
            boolean nextHasEnd = false;
            Vec3d nextEnd = Vec3d.ZERO;

            switch (mode) {
                case PARTICLES -> {
                    if (ctx.isConnected("Rate")) nextRate = FxEmitterSpec.clampRateHz(ctx.getInput("Rate").asNumber());
                    if (ctx.isConnected("Size")) nextSize = FxEmitterSpec.clampSize(ctx.getInput("Size").asNumber());
                    if (ctx.isConnected("Spread")) nextSpread = FxEmitterSpec.clampSpread(ctx.getInput("Spread").asNumber());
                    if (ctx.isConnected("Pos")) {
                        nextHasPos = true;
                        nextPos = ctx.getInput("Pos").asVector();
                    }
                    if (ctx.isConnected("Velocity")) {
                        nextVel = FxEmitterSpec.clampVelocity(ctx.getInput("Velocity").asVector());
                    }
                    if (ctx.isConnected("ParticleId")) {
                        String raw = ctx.getInput("ParticleId").asString();
                        if (!raw.isBlank()) {
                            nextParticle = FxEmitterSpec.resolveAllowedParticleId(raw, allowFull);
                        }
                    }
                }
                case TRAIL -> {
                    if (ctx.isConnected("Width")) nextWidth = FxEmitterSpec.clampWidth(ctx.getInput("Width").asNumber());
                    if (ctx.isConnected("Lifetime")) nextLife = FxEmitterSpec.clampLifetimeSec(ctx.getInput("Lifetime").asNumber());
                }
                case TESLA_ARC -> {
                    if (ctx.isConnected("StartPos")) {
                        nextHasStart = true;
                        nextStart = ctx.getInput("StartPos").asVector();
                    }
                    if (ctx.isConnected("EndPos")) {
                        nextHasEnd = true;
                        nextEnd = ctx.getInput("EndPos").asVector();
                    }
                    if (ctx.isConnected("Intensity")) {
                        nextIntensity = FxEmitterSpec.clampArcIntensity(ctx.getInput("Intensity").asNumber());
                    }
                }
            }

            boolean criticalChanged = (nextActive != active)
                    || (nextColor != liveColorRgb)
                    || !Objects.equals(nextParticle, liveParticleId);
            boolean detailChanged = criticalChanged
                    || Math.abs(nextRate - liveRateHz) > 0.05
                    || Math.abs(nextSize - liveSize) > 0.02
                    || Math.abs(nextSpread - liveSpread) > 0.02
                    || Math.abs(nextWidth - liveWidth) > 0.005
                    || Math.abs(nextLife - liveLifetimeSec) > 0.05
                    || Math.abs(nextIntensity - liveIntensity) > 0.05
                    || nextHasPos != hasCustomPos
                    || !Objects.equals(nextPos, livePos)
                    || !Objects.equals(nextVel, liveVelocity)
                    || nextHasStart != hasCustomStart
                    || !Objects.equals(nextStart, liveStartPos)
                    || nextHasEnd != hasCustomEnd
                    || !Objects.equals(nextEnd, liveEndPos)
                    || !Objects.equals(nextTarget, liveTarget);

            active = nextActive;
            liveParticleId = nextParticle;
            liveColorRgb = nextColor;
            liveRateHz = nextRate;
            liveSize = nextSize;
            liveSpread = nextSpread;
            liveWidth = nextWidth;
            liveLifetimeSec = nextLife;
            liveIntensity = nextIntensity;
            hasCustomPos = nextHasPos;
            livePos = nextPos;
            liveVelocity = nextVel;
            hasCustomStart = nextHasStart;
            liveStartPos = nextStart;
            hasCustomEnd = nextHasEnd;
            liveEndPos = nextEnd;
            liveTarget = nextTarget;

            if (criticalChanged) {
                syncToClientsImmediate();
            } else if (detailChanged) {
                setChanged();
                syncVisualThrottled();
            }
            return false; // Sink node — never propagates downstream
        }

        void setConnection(String inputPortId, WireConnection conn) {
            if (conn == null) {
                slotConnections.remove(inputPortId);
                slotCachedInputs.remove(inputPortId);
            } else {
                slotConnections.put(inputPortId, conn);
            }
            registerInHost();
            markDirtyAndSchedule(slotIndex);
            syncToClientsImmediate();
        }

        boolean removeConnection(String inputPortId) {
            WireConnection removed = slotConnections.remove(inputPortId);
            slotCachedInputs.remove(inputPortId);
            if (removed != null) {
                registerInHost();
                markDirtyAndSchedule(slotIndex);
                syncToClientsImmediate();
                return true;
            }
            return false;
        }

        void removeConnectionInternal(String inputPortId) {
            if (slotConnections.remove(inputPortId) != null) {
                slotCachedInputs.remove(inputPortId);
                setChanged();
                syncToClientsImmediate();
            }
        }

        String getInspectTitle() {
            String slotPrefix = getOccupiedCount() > 1 ? "[#" + (slotIndex + 1) + "] " : "";
            String base = "FX Emitter (" + mode.displayName() + ")";
            return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
        }

        void appendJade(List<Component> lines) {
            int total = getOccupiedCount();
            String slotTag = total > 1 ? " [#" + (slotIndex + 1) + "/" + total + "]" : "";
            lines.add(Component.literal("FX Emitter (" + mode.displayName() + ")" + slotTag)
                    .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            if (!label.isEmpty()) {
                lines.add(Component.literal("Label: " + label).withStyle(ChatFormatting.GRAY));
            }
            String stateStr = active ? "ACTIVE" : "Idle";
            String detail = switch (mode) {
                case PARTICLES -> String.format(Locale.ROOT, "%s | %s (%.1f Hz)", stateStr, liveParticleId, liveRateHz);
                case TRAIL -> String.format(Locale.ROOT, "%s | Width %.2f, %.1fs", stateStr, liveWidth, liveLifetimeSec);
                case TESLA_ARC -> String.format(Locale.ROOT, "%s | Intensity %.1f", stateStr, liveIntensity);
            };
            lines.add(Component.literal(detail).withStyle(active ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        }

        CompoundTag saveToTag() {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", slotIndex);
            t.putString("Mode", mode.serializedName());
            t.putString("ParticleId", particleId);
            if (allowUnrestrictedParticle) t.putBoolean("Unrestricted", true);
            t.putInt("DefColor", defaultColorRgb);
            t.putDouble("DefRate", defaultRateHz);
            t.putDouble("DefSize", defaultSize);
            t.putDouble("DefSpread", defaultSpread);
            t.putDouble("DefWidth", defaultWidth);
            t.putDouble("DefLife", defaultLifetimeSec);
            t.putDouble("DefIntensity", defaultIntensity);
            if (!label.isEmpty()) t.putString("Label", label);

            // Live synced state
            t.putBoolean("Active", active);
            t.putString("LiveParticle", liveParticleId);
            t.putInt("LiveColor", liveColorRgb);
            t.putDouble("LiveRate", liveRateHz);
            t.putDouble("LiveSize", liveSize);
            t.putDouble("LiveSpread", liveSpread);
            t.putDouble("LiveWidth", liveWidth);
            t.putDouble("LiveLife", liveLifetimeSec);
            t.putDouble("LiveIntensity", liveIntensity);
            if (hasCustomPos) {
                t.putBoolean("HasPos", true);
                t.put("LivePos", WireValueCodecs.toTag(WireValue.ofVector(livePos)));
            }
            if (!liveVelocity.equals(Vec3d.ZERO)) {
                t.put("LiveVel", WireValueCodecs.toTag(WireValue.ofVector(liveVelocity)));
            }
            if (hasCustomStart) {
                t.putBoolean("HasStart", true);
                t.put("LiveStart", WireValueCodecs.toTag(WireValue.ofVector(liveStartPos)));
            }
            if (hasCustomEnd) {
                t.putBoolean("HasEnd", true);
                t.put("LiveEnd", WireValueCodecs.toTag(WireValue.ofVector(liveEndPos)));
            }
            if (boundTarget.isValid()) {
                t.put("BoundTarget", WireValueCodecs.toTag(WireValue.ofTarget(boundTarget)));
            }
            if (liveTarget.isValid()) {
                t.put("LiveTarget", WireValueCodecs.toTag(WireValue.ofTarget(liveTarget)));
            }

            if (!slotConnections.isEmpty()) {
                t.put("Connections", writeConnectionsTag(slotConnections));
            }
            if (!slotCachedInputs.isEmpty()) {
                t.put("CachedInputs", writeValueMapTag(slotCachedInputs));
            }
            return t;
        }

        void loadFromTag(CompoundTag t) {
            clear();
            occupied = true;
            mode = FxMode.byName(t.getString("Mode"));
            allowUnrestrictedParticle = t.getBoolean("Unrestricted");
            particleId = FxEmitterSpec.sanitizeParticleId(t.getString("ParticleId"));
            defaultColorRgb = t.contains("DefColor") ? (t.getInt("DefColor") & 0xFFFFFF) : FxEmitterSpec.DEFAULT_PARTICLE_RGB;
            defaultRateHz = t.contains("DefRate") ? FxEmitterSpec.clampRateHz(t.getDouble("DefRate")) : FxEmitterSpec.DEFAULT_RATE_HZ;
            defaultSize = t.contains("DefSize") ? FxEmitterSpec.clampSize(t.getDouble("DefSize")) : FxEmitterSpec.DEFAULT_SIZE;
            defaultSpread = t.contains("DefSpread") ? FxEmitterSpec.clampSpread(t.getDouble("DefSpread")) : FxEmitterSpec.DEFAULT_SPREAD;
            defaultWidth = t.contains("DefWidth") ? FxEmitterSpec.clampWidth(t.getDouble("DefWidth")) : FxEmitterSpec.DEFAULT_WIDTH;
            defaultLifetimeSec = t.contains("DefLife") ? FxEmitterSpec.clampLifetimeSec(t.getDouble("DefLife")) : FxEmitterSpec.DEFAULT_LIFETIME_SEC;
            defaultIntensity = t.contains("DefIntensity") ? FxEmitterSpec.clampArcIntensity(t.getDouble("DefIntensity")) : FxEmitterSpec.DEFAULT_ARC_INTENSITY;
            label = t.getString("Label");
            boundTarget = t.contains("BoundTarget", Tag.TAG_COMPOUND)
                    ? WireValueCodecs.fromTag(t.getCompound("BoundTarget")).asTarget()
                    : TargetRef.EMPTY;

            active = t.getBoolean("Active");
            liveParticleId = t.contains("LiveParticle") ? FxEmitterSpec.sanitizeParticleId(t.getString("LiveParticle")) : particleId;
            liveColorRgb = t.contains("LiveColor") ? (t.getInt("LiveColor") & 0xFFFFFF) : defaultColorRgb;
            liveRateHz = t.contains("LiveRate") ? FxEmitterSpec.clampRateHz(t.getDouble("LiveRate")) : defaultRateHz;
            liveSize = t.contains("LiveSize") ? FxEmitterSpec.clampSize(t.getDouble("LiveSize")) : defaultSize;
            liveSpread = t.contains("LiveSpread") ? FxEmitterSpec.clampSpread(t.getDouble("LiveSpread")) : defaultSpread;
            liveWidth = t.contains("LiveWidth") ? FxEmitterSpec.clampWidth(t.getDouble("LiveWidth")) : defaultWidth;
            liveLifetimeSec = t.contains("LiveLife") ? FxEmitterSpec.clampLifetimeSec(t.getDouble("LiveLife")) : defaultLifetimeSec;
            liveIntensity = t.contains("LiveIntensity") ? FxEmitterSpec.clampArcIntensity(t.getDouble("LiveIntensity")) : defaultIntensity;
            hasCustomPos = t.getBoolean("HasPos");
            livePos = t.contains("LivePos", Tag.TAG_COMPOUND) ? WireValueCodecs.fromTag(t.getCompound("LivePos")).asVector() : Vec3d.ZERO;
            liveVelocity = t.contains("LiveVel", Tag.TAG_COMPOUND) ? WireValueCodecs.fromTag(t.getCompound("LiveVel")).asVector() : Vec3d.ZERO;
            hasCustomStart = t.getBoolean("HasStart");
            liveStartPos = t.contains("LiveStart", Tag.TAG_COMPOUND) ? WireValueCodecs.fromTag(t.getCompound("LiveStart")).asVector() : Vec3d.ZERO;
            hasCustomEnd = t.getBoolean("HasEnd");
            liveEndPos = t.contains("LiveEnd", Tag.TAG_COMPOUND) ? WireValueCodecs.fromTag(t.getCompound("LiveEnd")).asVector() : Vec3d.ZERO;
            liveTarget = t.contains("LiveTarget", Tag.TAG_COMPOUND) ? WireValueCodecs.fromTag(t.getCompound("LiveTarget")).asTarget() : boundTarget;

            readConnectionsTag(t, "Connections", slotConnections);
            readValueMapTag(t, "CachedInputs", slotCachedInputs);
        }
    }

    private final FxSlot[] slots = new FxSlot[ChipGridGeometry.MAX_SLOTS];

    public FxEmitterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FX_EMITTER.get(), pos, state);
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            slots[i] = new FxSlot(i);
        }
        slots[4].reset();
    }

    public FxSlot getSlot(int slot) {
        return slots[ChipGridGeometry.clampSlot(slot)];
    }

    @Override
    public boolean hasAnyFxEmitter() {
        return getOccupiedMask() != 0;
    }

    @Override
    @javax.annotation.Nullable
    public IFxEmitterHost.SlotView getFxSlotView(int slot) {
        return isSlotOccupied(slot) ? slots[slot] : null;
    }

    @Override
    public String getSlotCustomLabel(int slot) {
        return isSlotOccupied(slot) ? getSlot(slot).label : "";
    }

    @Override
    public void setSlotCustomLabel(int slot, String newLabel) {
        if (!isSlotOccupied(slot)) {
            return;
        }
        getSlot(slot).label = WireValue.truncateString(newLabel == null ? "" : newLabel.trim(), 48);
        setChanged();
        syncToClientsImmediate();
    }

    @Override
    public boolean onToolgunLink(
            net.minecraft.world.level.Level level,
            BlockPos pos,
            int slot,
            TargetRef target,
            Player player
    ) {
        if (target == null || !target.isValid() || !isSlotOccupied(slot)) {
            return false;
        }
        FxSlot fx = getSlot(slot);
        fx.boundTarget = target;
        fx.liveTarget = target;
        markDirtyAndSchedule(slot);
        syncToClientsImmediate();
        return true;
    }

    public void configureSlot(
            int slot,
            FxMode mode,
            String particleId,
            boolean allowFullRegistry,
            int colorRgb,
            double rateHz,
            double size,
            double spread,
            double width,
            double lifetimeSec,
            double intensity,
            String label
    ) {
        getSlot(slot).configure(mode, particleId, allowFullRegistry, colorRgb, rateHz, size, spread, width, lifetimeSec, intensity, label);
    }

    @Override
    public void onLoad() {
        if (level instanceof ServerLevel) {
            // Reset transient active FX state on server world/chunk load until inputs re-evaluate.
            for (FxSlot slot : slots) {
                if (slot.isOccupied()) {
                    slot.resetRuntimeState();
                }
            }
        }
        super.onLoad();
    }

    @Override
    public void initInitialSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        for (FxSlot s : slots) s.clear();
        slots[clamped].reset();
        syncSlotsToGraph();
        syncToClientsImmediate();
    }

    @Override
    public boolean addChipSlot(int slot, ItemStack placedStack) {
        int clamped = ChipGridGeometry.clampSlot(slot);
        if (slots[clamped].isOccupied()) {
            return false;
        }
        slots[clamped].reset();
        syncSlotsToGraph();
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
        }
        invalidateWireCapability();
        syncToClientsImmediate();
        return new ItemStack(ModItems.FX_EMITTER.get());
    }

    @Override
    public ItemStack getDropForSlot(int slot) {
        return isSlotOccupied(slot) ? new ItemStack(ModItems.FX_EMITTER.get()) : ItemStack.EMPTY;
    }

    private void syncSlotsToGraph() {
        invalidateWireCapability();
        if (level instanceof ServerLevel sl) {
            LevelWireGraphHost host = LevelWireGraphHost.get(sl);
            for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), i);
                if (slots[i].isOccupied()) {
                    host.engine().registerNode(addr, slots[i]);
                    host.engine().scheduleDirty(addr);
                } else {
                    host.engine().unregisterNode(addr);
                }
            }
        }
    }

    @Override
    public int getSlotCount() {
        return ChipGridGeometry.MAX_SLOTS;
    }

    @Override
    public boolean isSlotOccupied(int slot) {
        return slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS && slots[slot].isOccupied();
    }

    @Override
    public WireNode getNodeForSlot(int slot) {
        return isSlotOccupied(slot) ? slots[slot] : null;
    }

    @Override
    public SlotVisual getSlotVisual(int slot) {
        return isSlotOccupied(slot) ? slots[slot].toVisual() : SlotVisual.EMPTY;
    }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (isSlotOccupied(slot)) {
            slots[slot].setConnection(inputPortId, connection);
        }
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        return isSlotOccupied(slot) && slots[slot].removeConnection(inputPortId);
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (slot >= 0 && slot < ChipGridGeometry.MAX_SLOTS) {
            slots[slot].removeConnectionInternal(inputPortId);
        }
    }

    @Override
    protected boolean remapSlots(int[] oldToNewSlot) {
        if (OffsetTransformUtil.isIdentitySlotRemap(oldToNewSlot)) {
            return false;
        }
        FxSlot[] relocated = new FxSlot[ChipGridGeometry.MAX_SLOTS];
        for (int oldIdx = 0; oldIdx < ChipGridGeometry.MAX_SLOTS; oldIdx++) {
            int newIdx = oldToNewSlot[oldIdx];
            FxSlot s = slots[oldIdx];
            s.slotIndex = newIdx;
            OffsetTransformUtil.remapSameBlockSourceSlots(s.slotConnections, oldToNewSlot);
            relocated[newIdx] = s;
        }
        System.arraycopy(relocated, 0, slots, 0, ChipGridGeometry.MAX_SLOTS);
        invalidateWireCapability();
        registerInHost();
        return true;
    }

    @Override
    protected boolean transformAllSlotConnections(UnaryOperator<GridPos> offsetTransform, UnaryOperator<Vec3d> centeredVecTransform) {
        boolean changed = false;
        for (FxSlot s : slots) {
            if (s.isOccupied() && OffsetTransformUtil.transformConnectionMap(s.slotConnections, offsetTransform, centeredVecTransform)) {
                changed = true;
            }
        }
        return changed;
    }

    @Override
    public String getInspectTitle(int slot) {
        return getSlot(slot).getInspectTitle();
    }

    @Override
    public void appendJadeSummary(List<Component> lines, int slot) {
        FxSlot s = getSlot(slot);
        if (s.isOccupied()) {
            s.appendJade(lines);
        }
    }

    @Override
    public List<PortSpec> getPorts() {
        return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].getPorts();
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].evaluate(context);
    }

    @Override
    public boolean isSlotStateful(int slot) {
        if (!isSlotOccupied(slot)) {
            return false;
        }
        FxSlot s = getSlot(slot);
        return com.exotria.createbrasswire.core.tool.ChipStatePolicy.hasCustomLabel(s.label)
                || s.mode != FxMode.PARTICLES
                || !FxEmitterSpec.DEFAULT_PARTICLE_ID.equals(s.particleId)
                || (s.defaultColorRgb & 0xFFFFFF) != FxEmitterSpec.DEFAULT_PARTICLE_RGB
                || Math.abs(s.defaultRateHz - FxEmitterSpec.DEFAULT_RATE_HZ) > 1e-6;
    }

    @Override
    public com.exotria.createbrasswire.content.tool.SavedChipData createSavedChipData(int slot) {
        if (!isSlotOccupied(slot) || !isSlotStateful(slot)) {
            return null;
        }
        FxSlot s = getSlot(slot);
        CompoundTag tag = new CompoundTag();
        tag.putString("Mode", s.mode.serializedName());
        tag.putString("ParticleId", s.particleId);
        tag.putBoolean("AllowUnrestricted", s.allowUnrestrictedParticle);
        tag.putInt("DefColor", s.defaultColorRgb);
        tag.putDouble("DefRate", s.defaultRateHz);
        tag.putDouble("DefSize", s.defaultSize);
        tag.putDouble("DefSpread", s.defaultSpread);
        tag.putDouble("DefWidth", s.defaultWidth);
        tag.putDouble("DefLife", s.defaultLifetimeSec);
        tag.putDouble("DefIntensity", s.defaultIntensity);
        tag.putString("Label", s.label);
        return com.exotria.createbrasswire.content.tool.SavedChipData.of("block:fx_emitter", s.label, tag);
    }

    @Override
    public void applySavedChipData(int slot, com.exotria.createbrasswire.content.tool.SavedChipData data) {
        if (data == null || data.isEmpty() || !isSlotOccupied(slot)) {
            return;
        }
        CompoundTag tag = data.configTagCopy();
        if (!tag.contains("Mode")) {
            return;
        }
        configureSlot(
                slot,
                FxMode.byName(tag.getString("Mode")),
                tag.getString("ParticleId"),
                tag.getBoolean("AllowUnrestricted"),
                tag.contains("DefColor") ? tag.getInt("DefColor") : FxEmitterSpec.DEFAULT_PARTICLE_RGB,
                tag.contains("DefRate") ? tag.getDouble("DefRate") : FxEmitterSpec.DEFAULT_RATE_HZ,
                tag.contains("DefSize") ? tag.getDouble("DefSize") : FxEmitterSpec.DEFAULT_SIZE,
                tag.contains("DefSpread") ? tag.getDouble("DefSpread") : FxEmitterSpec.DEFAULT_SPREAD,
                tag.contains("DefWidth") ? tag.getDouble("DefWidth") : FxEmitterSpec.DEFAULT_WIDTH,
                tag.contains("DefLife") ? tag.getDouble("DefLife") : FxEmitterSpec.DEFAULT_LIFETIME_SEC,
                tag.contains("DefIntensity") ? tag.getDouble("DefIntensity") : FxEmitterSpec.DEFAULT_ARC_INTENSITY,
                tag.getString("Label")
        );
    }

    @Override
    public String getInspectTitle() {
        return slots[ChipGridGeometry.firstOccupiedSlot(getOccupiedMask())].getInspectTitle();
    }

    private static PortSpec findInputIn(List<PortSpec> ports, String id) {
        for (PortSpec p : ports) {
            if (p.direction() == PortDirection.INPUT && p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    // ---- Create Clipboard ----

    @Override
    public String getClipboardKey() {
        return "create_brasswire_fx_emitter";
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        FxSlot s = slots[resolveAimedSlot(null)];
        if (!s.isOccupied()) {
            return false;
        }
        tag.putString("Mode", s.mode.serializedName());
        tag.putString("ParticleId", s.particleId);
        tag.putInt("DefColor", s.defaultColorRgb);
        tag.putDouble("DefRate", s.defaultRateHz);
        tag.putDouble("DefSize", s.defaultSize);
        tag.putDouble("DefSpread", s.defaultSpread);
        tag.putDouble("DefWidth", s.defaultWidth);
        tag.putDouble("DefLife", s.defaultLifetimeSec);
        tag.putDouble("DefIntensity", s.defaultIntensity);
        tag.putString("Label", s.label);
        return true;
    }

    @Override
    public boolean readFromClipboard(
            HolderLookup.Provider registries,
            CompoundTag tag,
            Player player,
            Direction side,
            boolean simulate
    ) {
        if (!tag.contains("Mode")) {
            return false;
        }
        int targetSlot = resolveAimedSlot(player);
        if (!isSlotOccupied(targetSlot)) {
            return false;
        }
        if (simulate) {
            return true;
        }
        boolean allowFull = (player != null && (player.isCreative() || player.hasPermissions(2)))
                || (BrasswireConfig.SERVER_SPEC.isLoaded() && BrasswireConfig.SERVER.fxAllowAllParticlesInSurvival.get());
        configureSlot(
                targetSlot,
                FxMode.byName(tag.getString("Mode")),
                tag.getString("ParticleId"),
                allowFull,
                tag.contains("DefColor") ? tag.getInt("DefColor") : FxEmitterSpec.DEFAULT_PARTICLE_RGB,
                tag.contains("DefRate") ? tag.getDouble("DefRate") : FxEmitterSpec.DEFAULT_RATE_HZ,
                tag.contains("DefSize") ? tag.getDouble("DefSize") : FxEmitterSpec.DEFAULT_SIZE,
                tag.contains("DefSpread") ? tag.getDouble("DefSpread") : FxEmitterSpec.DEFAULT_SPREAD,
                tag.contains("DefWidth") ? tag.getDouble("DefWidth") : FxEmitterSpec.DEFAULT_WIDTH,
                tag.contains("DefLife") ? tag.getDouble("DefLife") : FxEmitterSpec.DEFAULT_LIFETIME_SEC,
                tag.contains("DefIntensity") ? tag.getDouble("DefIntensity") : FxEmitterSpec.DEFAULT_ARC_INTENSITY,
                tag.getString("Label")
        );
        return true;
    }

    // ---- NBT Persistence ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (int i = 0; i < ChipGridGeometry.MAX_SLOTS; i++) {
            if (slots[i].isOccupied()) {
                list.add(slots[i].saveToTag());
            }
        }
        tag.put("Slots", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (FxSlot s : slots) {
            s.clear();
        }
        if (tag.contains("Slots", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag st = list.getCompound(i);
                int idx = st.getInt("Slot");
                if (idx >= 0 && idx < ChipGridGeometry.MAX_SLOTS) {
                    slots[idx].loadFromTag(st);
                }
            }
        }
        if (getOccupiedMask() == 0) {
            slots[4].reset();
        }
    }
}

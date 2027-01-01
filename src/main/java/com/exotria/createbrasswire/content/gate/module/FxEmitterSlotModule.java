package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.content.fx.IFxEmitterHost;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.core.value.WireValueCodecs;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 3x3 panel module implementing the Consolidated FX Emitter ({@code Particles}, {@code Trail},
 * and {@code Tesla Arc}) shared across {@code WireGateBlockEntity} panels and moving contraptions.
 */
public final class FxEmitterSlotModule implements ChipSlotModule {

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

    // Live evaluated snapshot synced to clients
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

    public FxMode getMode() { return mode; }
    public String getParticleId() { return particleId; }
    public int getDefaultColorRgb() { return defaultColorRgb; }
    public double getDefaultRateHz() { return defaultRateHz; }
    public double getDefaultSize() { return defaultSize; }
    public double getDefaultSpread() { return defaultSpread; }
    public double getDefaultWidth() { return defaultWidth; }
    public double getDefaultLifetimeSec() { return defaultLifetimeSec; }
    public double getDefaultIntensity() { return defaultIntensity; }

    public IFxEmitterHost.SlotView toSlotView(String label) {
        return new IFxEmitterHost.SlotView() {
            @Override public boolean isOccupied() { return true; }
            @Override public String getLabel() { return label == null ? "" : label; }
            @Override public FxMode getMode() { return mode; }
            @Override public String getParticleId() { return particleId; }
            @Override public int getDefaultColorRgb() { return defaultColorRgb; }
            @Override public double getDefaultRateHz() { return defaultRateHz; }
            @Override public double getDefaultSize() { return defaultSize; }
            @Override public double getDefaultSpread() { return defaultSpread; }
            @Override public double getDefaultWidth() { return defaultWidth; }
            @Override public double getDefaultLifetimeSec() { return defaultLifetimeSec; }
            @Override public double getDefaultIntensity() { return defaultIntensity; }
            @Override public boolean isActive() { return active; }
            @Override public String getLiveParticleId() { return liveParticleId; }
            @Override public int getLiveColorRgb() { return liveColorRgb; }
            @Override public double getLiveRateHz() { return liveRateHz; }
            @Override public double getLiveSize() { return liveSize; }
            @Override public double getLiveSpread() { return liveSpread; }
            @Override public double getLiveWidth() { return liveWidth; }
            @Override public double getLiveLifetimeSec() { return liveLifetimeSec; }
            @Override public double getLiveIntensity() { return liveIntensity; }
            @Override public boolean hasCustomPos() { return hasCustomPos; }
            @Override public Vec3d getLivePos() { return livePos; }
            @Override public Vec3d getLiveVelocity() { return liveVelocity; }
            @Override public boolean hasCustomStart() { return hasCustomStart; }
            @Override public Vec3d getLiveStartPos() { return liveStartPos; }
            @Override public boolean hasCustomEnd() { return hasCustomEnd; }
            @Override public Vec3d getLiveEndPos() { return liveEndPos; }
            @Override public TargetRef getLiveTarget() { return liveTarget; }
        };
    }

    private void resetRuntimeState() {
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

    public void configure(
            ChipModuleHost host,
            int slotIndex,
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
        FxMode resolvedMode = newMode == null ? FxMode.PARTICLES : newMode;
        boolean modeChanged = resolvedMode != this.mode;
        this.mode = resolvedMode;
        this.allowUnrestrictedParticle = allowFullRegistry;
        this.particleId = FxEmitterSpec.resolveAllowedParticleId(newParticleId, allowFullRegistry);
        this.defaultColorRgb = ModuleConfigPolicy.sanitizeRgb24(newColorRgb);
        this.defaultRateHz = FxEmitterSpec.clampRateHz(newRateHz);
        this.defaultSize = FxEmitterSpec.clampSize(newSize);
        this.defaultSpread = FxEmitterSpec.clampSpread(newSpread);
        this.defaultWidth = FxEmitterSpec.clampWidth(newWidth);
        this.defaultLifetimeSec = FxEmitterSpec.clampLifetimeSec(newLifetimeSec);
        this.defaultIntensity = FxEmitterSpec.clampArcIntensity(newIntensity);
        host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(newLabel));

        if (modeChanged) {
            host.replaceConstantsAndPrunePorts(slotIndex, null, FxEmitterSpec.portsForMode(this.mode), true);
        }
        this.liveParticleId = this.particleId;
        this.liveColorRgb = this.defaultColorRgb;
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.FX_EMITTER;
    }

    @Override
    public String catalogEntryId() {
        return "block:fx_emitter";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
    }

    @Override
    public Item dropItem() {
        return ModItems.FX_EMITTER.get();
    }

    @Override
    public List<PortSpec> getPorts() {
        return FxEmitterSpec.portsForMode(mode);
    }

    @Override
    public SlotVisual toVisual() {
        return active
                ? SlotVisual.tinted(mode.spriteKey(), liveColorRgb)
                : SlotVisual.of(mode.spriteKey());
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.isFxEmitterStateful(
                label, mode, particleId, defaultColorRgb, defaultRateHz, boundTarget.isValid());
    }

    @Override
    public void onServerLoad(ChipModuleHost host, int slotIndex) {
        resetRuntimeState();
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext ctx) {
        boolean nextActive = ctx.isConnected("Active") && ctx.getInput("Active").asBoolean();
        int nextColor = ctx.isConnected("Color")
                ? FxEmitterSpec.decodeColor(ctx.getInput("Color"), defaultColorRgb)
                : defaultColorRgb;
        TargetRef nextTarget = ctx.isConnected("Target") ? ctx.getInput("Target").asTarget() : boundTarget;

        boolean allowFull = allowUnrestrictedParticle || host.allowAllParticlesInSurvival();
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
            host.syncClientsImmediate();
        } else if (detailChanged) {
            host.markPersistenceDirty();
            host.syncVisualsThrottled();
        }
        return false;
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (target == null || !target.isValid()) {
            return false;
        }
        boundTarget = target;
        liveTarget = target;
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
        return true;
    }

    @Override
    public void saveModuleNbt(CompoundTag t, boolean clientSync) {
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
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag t) {
        mode = FxMode.byName(t.getString("Mode"));
        allowUnrestrictedParticle = t.getBoolean("Unrestricted") || t.getBoolean("AllowUnrestricted");
        particleId = FxEmitterSpec.sanitizeParticleId(t.getString("ParticleId"));
        defaultColorRgb = t.contains("DefColor") ? ModuleConfigPolicy.sanitizeRgb24(t.getInt("DefColor")) : FxEmitterSpec.DEFAULT_PARTICLE_RGB;
        defaultRateHz = t.contains("DefRate") ? FxEmitterSpec.clampRateHz(t.getDouble("DefRate")) : FxEmitterSpec.DEFAULT_RATE_HZ;
        defaultSize = t.contains("DefSize") ? FxEmitterSpec.clampSize(t.getDouble("DefSize")) : FxEmitterSpec.DEFAULT_SIZE;
        defaultSpread = t.contains("DefSpread") ? FxEmitterSpec.clampSpread(t.getDouble("DefSpread")) : FxEmitterSpec.DEFAULT_SPREAD;
        defaultWidth = t.contains("DefWidth") ? FxEmitterSpec.clampWidth(t.getDouble("DefWidth")) : FxEmitterSpec.DEFAULT_WIDTH;
        defaultLifetimeSec = t.contains("DefLife") ? FxEmitterSpec.clampLifetimeSec(t.getDouble("DefLife")) : FxEmitterSpec.DEFAULT_LIFETIME_SEC;
        defaultIntensity = t.contains("DefIntensity") ? FxEmitterSpec.clampArcIntensity(t.getDouble("DefIntensity")) : FxEmitterSpec.DEFAULT_ARC_INTENSITY;
        boundTarget = t.contains("BoundTarget", Tag.TAG_COMPOUND)
                ? WireValueCodecs.fromTag(t.getCompound("BoundTarget")).asTarget()
                : TargetRef.EMPTY;

        active = t.getBoolean("Active");
        liveParticleId = t.contains("LiveParticle") ? FxEmitterSpec.sanitizeParticleId(t.getString("LiveParticle")) : particleId;
        liveColorRgb = t.contains("LiveColor") ? ModuleConfigPolicy.sanitizeRgb24(t.getInt("LiveColor")) : defaultColorRgb;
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
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("Active");
        tag.remove("LiveParticle");
        tag.remove("LiveColor");
        tag.remove("LiveRate");
        tag.remove("LiveSize");
        tag.remove("LiveSpread");
        tag.remove("LiveWidth");
        tag.remove("LiveLife");
        tag.remove("LiveIntensity");
        tag.remove("HasPos");
        tag.remove("LivePos");
        tag.remove("LiveVel");
        tag.remove("HasStart");
        tag.remove("LiveStart");
        tag.remove("HasEnd");
        tag.remove("LiveEnd");
        tag.remove("LiveTarget");
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        boolean allowFull = (sender != null && (sender.isCreative() || sender.hasPermissions(2)))
                || host.allowAllParticlesInSurvival();
        configure(
                host,
                slotIndex,
                config.contains("Mode") ? FxMode.byName(config.getString("Mode")) : mode,
                config.contains("ParticleId") ? config.getString("ParticleId") : particleId,
                allowFull,
                config.contains("DefColor") ? config.getInt("DefColor") : defaultColorRgb,
                config.contains("DefRate") ? config.getDouble("DefRate") : defaultRateHz,
                config.contains("DefSize") ? config.getDouble("DefSize") : defaultSize,
                config.contains("DefSpread") ? config.getDouble("DefSpread") : defaultSpread,
                config.contains("DefWidth") ? config.getDouble("DefWidth") : defaultWidth,
                config.contains("DefLife") ? config.getDouble("DefLife") : defaultLifetimeSec,
                config.contains("DefIntensity") ? config.getDouble("DefIntensity") : defaultIntensity,
                config.contains("Label") ? config.getString("Label") : host.getSlotLabel(slotIndex)
        );
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putString("Mode", mode.serializedName());
        tag.putString("ParticleId", particleId);
        tag.putInt("DefColor", defaultColorRgb);
        tag.putDouble("DefRate", defaultRateHz);
        tag.putDouble("DefSize", defaultSize);
        tag.putDouble("DefSpread", defaultSpread);
        tag.putDouble("DefWidth", defaultWidth);
        tag.putDouble("DefLife", defaultLifetimeSec);
        tag.putDouble("DefIntensity", defaultIntensity);
        tag.putString("Label", label);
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
        if (!tag.contains("Mode")) {
            return false;
        }
        if (simulate) {
            return true;
        }
        boolean allowFull = (player != null && (player.isCreative() || player.hasPermissions(2)))
                || host.allowAllParticlesInSurvival();
        configure(
                host,
                slotIndex,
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

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = "FX Emitter (" + mode.displayName() + ")";
        return label.isEmpty() ? slotPrefix + base : slotPrefix + label + " (" + base + ")";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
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
}

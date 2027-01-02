package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.spline.SplineTrackData;
import com.exotria.createbrasswire.core.spline.SplineTrackMath;
import com.exotria.createbrasswire.core.spline.SplineTrackMath.SampleResult;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import com.exotria.createbrasswire.world.PosUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 polymorphic 3x3 module for the {@code Brass Spline / Waypoint Track Chip}
 * ({@code chip:spline_track}).
 *
 * <p>Records {@code 2–16} container-relative 3D waypoints via the Toolgun {@code Linker} or the
 * compact {@link com.exotria.createbrasswire.client.screen.SplineTrackScreen} editor, evaluates a
 * constant-speed arc-length Catmull-Rom spline at {@code T (0..1)}, and projects {@code Pos} &amp;
 * {@code Tangent} through {@link SableHelper} so tracks move seamlessly on Sable airships and
 * Create Schematics ({@code 0} idle tick cost when {@code T} is static).
 */
public final class SplineTrackSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 1;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("T", 0.0),
            PortSpec.numberInput("ShowRibbon", 0.0),
            PortSpec.numberInput("Tension", -1.0).asAdvanced(),
            PortSpec.numberInput("ClosedLoop", -1.0).asAdvanced(),

            PortSpec.vectorOutput("Pos"),
            PortSpec.vectorOutput("LocalOffset"),
            PortSpec.vectorOutput("Tangent"),
            PortSpec.numberOutput("Pitch"),
            PortSpec.numberOutput("Yaw"),
            PortSpec.numberOutput("TotalLength")
    );

    private SplineTrackData data = SplineTrackData.createDefault();
    private double lastT = 0.0;
    private double lastTensionOverride = -1.0;
    private int lastClosedOverride = -1; // -1=none, 0=open, 1=closed
    private boolean wireShowRibbon = false;
    private Vec3d lastLocalOffset = Vec3d.ZERO;
    private double lastTotalLength = 0.0;

    public SplineTrackData getData() {
        return data;
    }

    public double getLastT() {
        return lastT;
    }

    public double getEffectiveTension() {
        return lastTensionOverride >= 0.0 ? lastTensionOverride : data.tension();
    }

    public boolean isEffectiveClosedLoop() {
        return lastClosedOverride >= 0 ? lastClosedOverride == 1 : data.closedLoop();
    }

    public boolean isRibbonVisible() {
        return (data.showRibbonDefault() || wireShowRibbon) && data.waypoints().size() >= 2;
    }

    public Vec3d getLastLocalOffset() {
        return lastLocalOffset;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.SPLINE_TRACK;
    }

    @Override
    public String catalogEntryId() {
        return "chip:spline_track";
    }

    @Override
    public ChipTier chipTier() {
        return ChipTier.TIER_2;
    }

    @Override
    public Item dropItem() {
        return ModItems.WIRE_GATE.get();
    }

    @Override
    public boolean hasDedicatedBlockItem() {
        return false;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public SlotVisual toVisual() {
        return isRibbonVisible()
                ? new SlotVisual(true, "spline_track_active", 0xFFFFFF, SlotVisual.ShapeStyle.CHIP, true)
                : SlotVisual.of("spline_track_idle");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label)
                || !data.isDefault()
                || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean onToolgunLink(ChipModuleHost host, int slotIndex, TargetRef target, Player player) {
        if (host.isContraptionHost() || !(host.hostLevel() instanceof ServerLevel sl)) {
            return false;
        }
        if (target == null || target.kind() == TargetRef.Kind.NONE) {
            return false;
        }
        String levelDim = sl.dimension().location().toString();
        if (!target.dimensionId().isEmpty() && !levelDim.equals(target.dimensionId())) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_too_far"), true);
            return false;
        }

        Vec3 targetLocal;
        if (target.kind() == TargetRef.Kind.BLOCK && target.blockPos() != null) {
            BlockPos bp = PosUtil.toBlock(target.blockPos());
            Vec3 bpCenter = Vec3.atCenterOf(bp);
            targetLocal = SableHelper.projectBetweenFrames(sl, bp, bpCenter, host.hostPos());
        } else if (target.kind() == TargetRef.Kind.ENTITY && target.uuid() != null) {
            var ent = sl.getEntity(target.uuid());
            if (ent == null) {
                return false;
            }
            targetLocal = SableHelper.projectGlobalToLocal(sl, host.hostPos(), ent.position());
        } else {
            return false;
        }

        Vec3 hostCenter = Vec3.atCenterOf(host.hostPos());
        Vec3d rel = new Vec3d(
                roundQuarter(targetLocal.x - hostCenter.x),
                roundQuarter(targetLocal.y - hostCenter.y),
                roundQuarter(targetLocal.z - hostCenter.z)
        );
        if (Math.abs(rel.x()) > SplineTrackData.MAX_OFFSET_MAGNITUDE
                || Math.abs(rel.y()) > SplineTrackData.MAX_OFFSET_MAGNITUDE
                || Math.abs(rel.z()) > SplineTrackData.MAX_OFFSET_MAGNITUDE) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.bridge_too_far"), true);
            return false;
        }

        if (!data.usingDefaultDemo() && data.waypoints().size() >= SplineTrackData.MAX_WAYPOINTS) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.spline_full",
                    SplineTrackData.MAX_WAYPOINTS), true);
            return false;
        }

        data = data.appendWaypoint(rel);
        host.markPersistenceDirty();
        host.registerAndScheduleSlot(slotIndex);
        host.syncClientsImmediate();
        sl.playSound(null, host.hostPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.45f, 1.35f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.spline_waypoint_added",
                data.waypoints().size(),
                String.format(Locale.ROOT, "%.1f, %.1f, %.1f", rel.x(), rel.y(), rel.z())
        ), true);
        return true;
    }

    private static double roundQuarter(double v) {
        return Math.rint(v * 4.0) / 4.0;
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        double t = context.getInput("T").asNumber();
        boolean showRibbon = context.getInput("ShowRibbon").asBoolean();
        double tensionRaw = context.getInput("Tension").asNumber();
        double closedRaw = context.getInput("ClosedLoop").asNumber();

        double tOverride = (Double.isFinite(tensionRaw) && tensionRaw >= 0.0)
                ? SplineTrackData.sanitizeTension(tensionRaw)
                : -1.0;
        Boolean closedOverride = (Double.isFinite(closedRaw) && closedRaw >= 0.0)
                ? (closedRaw > 0.5)
                : null;
        int nextClosedCode = closedOverride == null ? -1 : (closedOverride ? 1 : 0);

        boolean visualChanged = (wireShowRibbon != showRibbon)
                || Math.abs(lastT - t) > 0.005
                || Math.abs(lastTensionOverride - tOverride) > 0.005
                || lastClosedOverride != nextClosedCode;

        lastT = Double.isFinite(t) ? t : 0.0;
        wireShowRibbon = showRibbon;
        lastTensionOverride = tOverride;
        lastClosedOverride = nextClosedCode;

        SampleResult sample = SplineTrackMath.evaluate(data, lastT, tOverride, closedOverride);
        lastLocalOffset = sample.localOffset();
        lastTotalLength = sample.totalLength();

        Vec3d worldPos = projectLocalOffsetToWorld(host, sample.localOffset());
        Vec3d worldTangent = projectLocalTangentToWorld(host, sample.tangent());
        double worldYaw = SplineTrackMath.computeYawDeg(worldTangent);
        double worldPitch = SplineTrackMath.computePitchDeg(worldTangent);

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Pos", WireValue.ofVector(worldPos));
        changed |= host.setSlotOutput(slotIndex, "LocalOffset", WireValue.ofVector(sample.localOffset()));
        changed |= host.setSlotOutput(slotIndex, "Tangent", WireValue.ofVector(worldTangent));
        changed |= host.setSlotOutput(slotIndex, "Pitch", WireValue.ofNumber(worldPitch));
        changed |= host.setSlotOutput(slotIndex, "Yaw", WireValue.ofNumber(worldYaw));
        changed |= host.setSlotOutput(slotIndex, "TotalLength", WireValue.ofNumber(sample.totalLength()));

        if (visualChanged) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    private static Vec3d projectLocalOffsetToWorld(ChipModuleHost host, Vec3d localOffset) {
        BlockPos pos = host.hostPos();
        Vec3 localPoint = new Vec3(
                pos.getX() + 0.5 + localOffset.x(),
                pos.getY() + 0.5 + localOffset.y(),
                pos.getZ() + 0.5 + localOffset.z()
        );
        Level lvl = host.hostLevel();
        if (lvl != null && !host.isContraptionHost()) {
            Vec3 global = SableHelper.projectToGlobal(lvl, localPoint);
            return new Vec3d(global.x, global.y, global.z);
        }
        return new Vec3d(localPoint.x, localPoint.y, localPoint.z);
    }

    private static Vec3d projectLocalTangentToWorld(ChipModuleHost host, Vec3d localTangent) {
        Level lvl = host.hostLevel();
        if (lvl != null && !host.isContraptionHost()) {
            Vec3 rot = SableHelper.localDirToGlobal(lvl, host.hostPos(),
                    new Vec3(localTangent.x(), localTangent.y(), localTangent.z()));
            return SplineTrackMath.normalizeOrDefault(new Vec3d(rot.x, rot.y, rot.z));
        }
        return localTangent;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("SplVer", SCHEMA_VERSION);
        writeData(tag, data);
        tag.putDouble("LastT", lastT);
        tag.putDouble("LastTensOv", lastTensionOverride);
        tag.putInt("LastLoopOv", lastClosedOverride);
        tag.putBoolean("WireRibbon", wireShowRibbon);
        tag.putDouble("LastLen", lastTotalLength);
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        data = readData(tag);
        lastT = Double.isFinite(tag.getDouble("LastT")) ? tag.getDouble("LastT") : 0.0;
        lastTensionOverride = tag.contains("LastTensOv") ? tag.getDouble("LastTensOv") : -1.0;
        lastClosedOverride = tag.contains("LastLoopOv") ? tag.getInt("LastLoopOv") : -1;
        wireShowRibbon = tag.getBoolean("WireRibbon");
        lastTotalLength = Math.max(0.0, tag.getDouble("LastLen"));
        SampleResult res = SplineTrackMath.evaluate(
                data, lastT, lastTensionOverride,
                lastClosedOverride < 0 ? null : (lastClosedOverride == 1));
        lastLocalOffset = res.localOffset();
    }

    @Override
    public boolean applyClientConfig(
            ChipModuleHost host,
            int slotIndex,
            CompoundTag config,
            @Nullable ServerPlayer sender
    ) {
        if (config.contains("Label", Tag.TAG_STRING)) {
            host.setSlotLabelInternal(slotIndex, ModuleConfigPolicy.sanitizeLabel(config.getString("Label")));
        }
        if (config.contains("WpX", Tag.TAG_LIST)) {
            data = readData(config);
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        host.registerAndScheduleSlot(slotIndex);
        return true;
    }

    @Override
    public boolean writeClipboard(CompoundTag tag, String label, Map<String, WireValue> constants) {
        tag.putString("BrasswireKind", "spline_track");
        writeData(tag, data);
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
        if (!"spline_track".equals(tag.getString("BrasswireKind"))) {
            return false;
        }
        if (!simulate) {
            data = readData(tag);
            host.markPersistenceDirty();
            host.syncClientsImmediate();
            host.registerAndScheduleSlot(slotIndex);
        }
        return true;
    }

    public static void writeData(CompoundTag tag, SplineTrackData src) {
        SplineTrackData safe = src == null ? SplineTrackData.createDefault() : src;
        ListTag xs = new ListTag();
        ListTag ys = new ListTag();
        ListTag zs = new ListTag();
        for (Vec3d wp : safe.waypoints()) {
            xs.add(DoubleTag.valueOf(wp.x()));
            ys.add(DoubleTag.valueOf(wp.y()));
            zs.add(DoubleTag.valueOf(wp.z()));
        }
        tag.put("WpX", xs);
        tag.put("WpY", ys);
        tag.put("WpZ", zs);
        tag.putDouble("Tension", safe.tension());
        tag.putBoolean("Closed", safe.closedLoop());
        tag.putBoolean("ShowRibbon", safe.showRibbonDefault());
        tag.putInt("Style", safe.ribbonStyle().id());
        tag.putInt("Color", safe.ribbonColorRgb());
        tag.putFloat("Width", safe.ribbonWidth());
        tag.putBoolean("Demo", safe.usingDefaultDemo());
    }

    public static SplineTrackData readData(CompoundTag tag) {
        if (!tag.contains("WpX", Tag.TAG_LIST)) {
            return SplineTrackData.createDefault();
        }
        ListTag xs = tag.getList("WpX", Tag.TAG_DOUBLE);
        ListTag ys = tag.getList("WpY", Tag.TAG_DOUBLE);
        ListTag zs = tag.getList("WpZ", Tag.TAG_DOUBLE);
        int n = Math.min(SplineTrackData.MAX_WAYPOINTS, Math.min(xs.size(), Math.min(ys.size(), zs.size())));
        List<Vec3d> wps = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            wps.add(new Vec3d(xs.getDouble(i), ys.getDouble(i), zs.getDouble(i)));
        }
        double tension = tag.contains("Tension") ? tag.getDouble("Tension") : SplineTrackData.DEFAULT_TENSION;
        boolean closed = tag.getBoolean("Closed");
        boolean showRibbon = tag.getBoolean("ShowRibbon");
        SplineTrackData.RibbonStyle style = SplineTrackData.RibbonStyle.byId(tag.getInt("Style"));
        int color = tag.contains("Color") ? tag.getInt("Color") : SplineTrackData.DEFAULT_COLOR_RGB;
        float width = tag.contains("Width") ? tag.getFloat("Width") : SplineTrackData.DEFAULT_RIBBON_WIDTH;
        boolean demo = tag.getBoolean("Demo");
        return new SplineTrackData(wps, tension, closed, showRibbon, style, color, width, demo);
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = (label == null || label.isBlank()) ? "Spline Track" : label;
        return slotPrefix + base;
    }

    @Override
    public String extraStatusBadge(ChipModuleHost host) {
        return "[" + data.waypoints().size() + " pts" + (isRibbonVisible() ? " · Ribbon" : "") + "]";
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Spline Track" : label;
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[" + data.waypoints().size() + " pts]").withStyle(ChatFormatting.AQUA)));
        lines.add(Component.literal(String.format(Locale.ROOT,
                "T=%.2f · Len=%.1f blk · %s",
                lastT, lastTotalLength,
                isEffectiveClosedLoop() ? "Closed" : "Open")).withStyle(ChatFormatting.GRAY));
    }
}

package com.exotria.createbrasswire.content.gate.module;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.curve.CurveLutData;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.tool.ChipStatePolicy;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.ModuleConfigPolicy;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tier 2 polymorphic 3x3 module for the {@code Brass Curve / LUT Chip} ({@code chip:curve_lut}).
 *
 * <p>Event-driven ({@code 0} idle CPU cost): evaluates a draggable 2–8 control-point transfer curve
 * whenever {@code In} changes, rendering its live curve + operating point on the 3x3 faceplate via
 * {@link com.exotria.createbrasswire.client.render.MiniReadoutRenderer} with zero chunk remeshes.
 */
public final class CurveLutSlotModule implements ChipSlotModule {

    private static final int SCHEMA_VERSION = 1;

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("In", 0.0),
            PortSpec.numberInput("Reset", 0.0).asAdvanced(),
            PortSpec.numberOutput("Out"),
            PortSpec.numberOutput("NormIn").asAdvanced(),
            PortSpec.numberOutput("NormOut").asAdvanced()
    );

    private CurveLutData curve = CurveLutData.createDefault();
    private double lastNormIn = 0.0;
    private double lastNormOut = 0.0;
    private double lastOut = 0.0;

    public CurveLutData getCurve() {
        return curve;
    }

    public double getLastNormIn() {
        return lastNormIn;
    }

    public double getLastNormOut() {
        return lastNormOut;
    }

    public double getLastOut() {
        return lastOut;
    }

    @Override
    public ChipSlotKind kind() {
        return ChipSlotKind.CURVE_LUT;
    }

    @Override
    public String catalogEntryId() {
        return "chip:curve_lut";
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
        return SlotVisual.of("curve_lut_bg");
    }

    @Override
    public boolean isStateful(String label, Map<String, WireValue> constants) {
        return ChipStatePolicy.hasCustomLabel(label)
                || !curve.isDefault()
                || (constants != null && !constants.isEmpty());
    }

    @Override
    public boolean evaluate(ChipModuleHost host, int slotIndex, WireEvaluationContext context) {
        boolean reset = context.getInput("Reset").asBoolean();
        double normIn;
        double normOut;
        double out;
        if (reset) {
            normIn = 0.0;
            normOut = curve.evaluateNormalized(0.0);
            out = curve.evaluate(curve.inMin());
        } else {
            double rawIn = context.getInput("In").asNumber();
            normIn = curve.normalizeInput(rawIn);
            normOut = curve.evaluateNormalized(normIn);
            out = curve.evaluate(rawIn);
        }

        boolean dotMoved = Math.abs(normIn - lastNormIn) > 0.015 || Math.abs(normOut - lastNormOut) > 0.015;
        lastNormIn = normIn;
        lastNormOut = normOut;
        lastOut = out;

        boolean changed = false;
        changed |= host.setSlotOutput(slotIndex, "Out", WireValue.ofNumber(out));
        changed |= host.setSlotOutput(slotIndex, "NormIn", WireValue.ofNumber(normIn));
        changed |= host.setSlotOutput(slotIndex, "NormOut", WireValue.ofNumber(normOut));
        if (dotMoved) {
            host.syncVisualsThrottled();
        }
        return changed;
    }

    @Override
    public void saveModuleNbt(CompoundTag tag, boolean clientSync) {
        tag.putInt("CurveVer", SCHEMA_VERSION);
        writeCurve(tag, curve);
        tag.putFloat("LiveX", (float) lastNormIn);
        tag.putFloat("LiveY", (float) lastNormOut);
        if (!clientSync) {
            tag.putDouble("LastOut", lastOut);
        }
    }

    @Override
    public void loadModuleNbt(ChipModuleHost host, int slotIndex, CompoundTag tag) {
        curve = readCurve(tag);
        lastNormIn = CurveLutData.clamp01(tag.getFloat("LiveX"));
        lastNormOut = CurveLutData.clamp01(tag.getFloat("LiveY"));
        lastOut = tag.contains("LastOut") ? WireValue.sanitize(tag.getDouble("LastOut")) : curve.evaluate(curve.inMin());
    }

    @Override
    public void stripTransientSavedChipKeys(CompoundTag tag) {
        tag.remove("LiveX");
        tag.remove("LiveY");
        tag.remove("LastOut");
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
        if (config.contains("PtsX", Tag.TAG_LIST) && config.contains("PtsY", Tag.TAG_LIST)) {
            curve = readCurve(config);
        }
        host.markPersistenceDirty();
        host.syncClientsImmediate();
        host.registerAndScheduleSlot(slotIndex);
        return true;
    }

    public static void writeCurve(CompoundTag tag, CurveLutData data) {
        CurveLutData safe = data == null ? CurveLutData.createDefault() : data;
        tag.putInt("Interp", safe.interpolation().id());
        tag.putDouble("InMin", safe.inMin());
        tag.putDouble("InMax", safe.inMax());
        tag.putDouble("OutMin", safe.outMin());
        tag.putDouble("OutMax", safe.outMax());
        ListTag xs = new ListTag();
        ListTag ys = new ListTag();
        for (CurveLutData.Point p : safe.points()) {
            xs.add(DoubleTag.valueOf(p.x()));
            ys.add(DoubleTag.valueOf(p.y()));
        }
        tag.put("PtsX", xs);
        tag.put("PtsY", ys);
    }

    public static CurveLutData readCurve(CompoundTag tag) {
        if (tag == null || !tag.contains("PtsX", Tag.TAG_LIST) || !tag.contains("PtsY", Tag.TAG_LIST)) {
            return CurveLutData.createDefault();
        }
        ListTag xs = tag.getList("PtsX", Tag.TAG_DOUBLE);
        ListTag ys = tag.getList("PtsY", Tag.TAG_DOUBLE);
        int count = Math.min(CurveLutData.MAX_POINTS, Math.min(xs.size(), ys.size()));
        List<CurveLutData.Point> pts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            pts.add(new CurveLutData.Point(xs.getDouble(i), ys.getDouble(i)));
        }
        CurveLutData.Interpolation interp = CurveLutData.Interpolation.byId(tag.getInt("Interp"));
        double inMin = tag.contains("InMin") ? tag.getDouble("InMin") : 0.0;
        double inMax = tag.contains("InMax") ? tag.getDouble("InMax") : 1.0;
        double outMin = tag.contains("OutMin") ? tag.getDouble("OutMin") : 0.0;
        double outMax = tag.contains("OutMax") ? tag.getDouble("OutMax") : 1.0;
        return new CurveLutData(pts, interp, inMin, inMax, outMin, outMax);
    }

    @Override
    public String formatInspectTitle(String slotPrefix, String label) {
        String base = (label == null || label.isBlank()) ? "Brass Curve / LUT" : label;
        return slotPrefix + base;
    }

    @Override
    public void appendJade(ChipModuleHost host, int slotIndex, String slotTag, String label, List<Component> lines) {
        String name = (label == null || label.isBlank()) ? "Curve / LUT" : label;
        String summary = String.format(Locale.ROOT, "[%s · %d pts · Out=%.2f]",
                curve.interpolation().label(), curve.points().size(), lastOut);
        lines.add(Component.literal(slotTag + name + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(summary).withStyle(ChatFormatting.AQUA)));
    }
}

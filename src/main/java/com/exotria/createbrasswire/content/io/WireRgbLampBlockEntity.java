package com.exotria.createbrasswire.content.io;

import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.SlotVisual;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.PortType;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Full-block wireable RGB Lamp / Navigation Beacon.
 *
 * <p>Inputs:
 * <ul>
 *   <li>{@code Active} ({@link PortType#ANY}): truthy enables the lamp (if unwired while {@code Light}
 *       is wired, any {@code Light > 0} lights the lamp automatically).</li>
 *   <li>{@code Color} ({@link PortType#ANY}): {@code Vector3 (0-255)}, 24-bit hex {@code Number},
 *       or {@code "#RRGGBB"}/named {@code String} via {@link WireColor#decodeRgb}.</li>
 *   <li>{@code Light} ({@link PortType#NUMBER}): target block light level {@code 0..15}. BlockState
 *       light updates are rate-limited to {@code <= 2 Hz} (10 ticks) to protect chunk lighting TPS.</li>
 * </ul>
 */
public class WireRgbLampBlockEntity extends AbstractWireBlockEntity {

    public static final int DEFAULT_LAMP_RGB = 0xF59E0B; // Warm brass-amber navigation beacon
    public static final int UNLIT_GLASS_RGB = 0x2A3038;
    public static final int LIGHT_UPDATE_MIN_INTERVAL_TICKS = 10; // <= 2 Hz light updates

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.anyInput("Active"),
            PortSpec.input("Color", PortType.ANY, WireValue.ofNumber(DEFAULT_LAMP_RGB)),
            PortSpec.numberInput("Light", 15.0)
    );

    private boolean lit = false;
    private int tintRgb = DEFAULT_LAMP_RGB;
    private int targetLightLevel = 0;
    private long lastLightUpdateTick = Long.MIN_VALUE;

    public WireRgbLampBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRE_RGB_LAMP.get(), pos, state);
    }

    public boolean isLit() {
        return lit;
    }

    public int getTintRgb() {
        return lit ? tintRgb : UNLIT_GLASS_RGB;
    }

    public int getRawTintRgb() {
        return tintRgb;
    }

    public int getTargetLightLevel() {
        return targetLightLevel;
    }

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    /**
     * Pure-Java helper deciding the clamped {@code 0..15} target light level from wired inputs.
     */
    public static int resolveTargetLightLevel(
            boolean activeConnected,
            boolean activeTruthy,
            boolean lightConnected,
            double rawLight
    ) {
        return WireColor.resolveLampLightLevel(activeConnected, activeTruthy, lightConnected, rawLight);
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean activeConn = context.isConnected("Active");
        boolean lightConn = context.isConnected("Light");
        boolean activeVal = activeConn && context.getInput("Active").asBoolean();
        double rawLight = lightConn ? context.getInput("Light").asNumber() : 15.0;

        int nextLight = resolveTargetLightLevel(activeConn, activeVal, lightConn, rawLight);
        boolean nextLit = nextLight > 0 || (activeConn && activeVal);
        int nextColor = context.isConnected("Color")
                ? WireColor.decodeRgb(context.getInput("Color"), DEFAULT_LAMP_RGB)
                : DEFAULT_LAMP_RGB;

        boolean visualChanged = (lit != nextLit) || (tintRgb != nextColor);
        boolean lightTargetChanged = (targetLightLevel != nextLight);
        lit = nextLit;
        tintRgb = nextColor;
        targetLightLevel = nextLight;

        if (lightTargetChanged) {
            tryApplyLightLevel(context.currentTick());
        }
        if (visualChanged) {
            setChanged();
            syncVisualThrottled();
        }
        return false; // sink block has no outputs
    }

    private void tryApplyLightLevel(long now) {
        if (level == null || level.isClientSide) {
            return;
        }
        BlockState state = getBlockState();
        if (!state.hasProperty(WireRgbLampBlock.LIGHT_LEVEL)) {
            return;
        }
        int current = state.getValue(WireRgbLampBlock.LIGHT_LEVEL);
        if (current == targetLightLevel) {
            return;
        }
        if (lastLightUpdateTick == Long.MIN_VALUE || now - lastLightUpdateTick >= LIGHT_UPDATE_MIN_INTERVAL_TICKS) {
            lastLightUpdateTick = now;
            level.setBlock(worldPosition, state.setValue(WireRgbLampBlock.LIGHT_LEVEL, targetLightLevel), Block.UPDATE_CLIENTS);
        } else {
            // Wake once cooldown expires so the final light level is never dropped
            requestActiveTick();
        }
    }

    @Override
    public boolean onScheduledActiveTick() {
        if (level == null || level.isClientSide) {
            return false;
        }
        BlockState state = getBlockState();
        if (!state.hasProperty(WireRgbLampBlock.LIGHT_LEVEL)) {
            return false;
        }
        int current = state.getValue(WireRgbLampBlock.LIGHT_LEVEL);
        if (current == targetLightLevel) {
            return false;
        }
        long now = level.getGameTime();
        if (lastLightUpdateTick == Long.MIN_VALUE || now - lastLightUpdateTick >= LIGHT_UPDATE_MIN_INTERVAL_TICKS) {
            lastLightUpdateTick = now;
            level.setBlock(worldPosition, state.setValue(WireRgbLampBlock.LIGHT_LEVEL, targetLightLevel), Block.UPDATE_CLIENTS);
            return false;
        }
        return true; // keep waiting until the 10-tick window completes
    }

    @Override
    public Vec3d computeSmartEdgeAnchor(int slot, Vec3d destRelToBlock, List<Vec3d> existingAnchors) {
        // Snap wire anchor to the outer face of the full 16x16x16 cube facing destRelToBlock
        if (destRelToBlock == null) {
            return new Vec3d(0.5, 0.5, 0.0);
        }
        double dx = destRelToBlock.x() - 0.5;
        double dy = destRelToBlock.y() - 0.5;
        double dz = destRelToBlock.z() - 0.5;
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ax >= ay && ax >= az) {
            return new Vec3d(dx >= 0 ? 1.0 : 0.0, 0.5, 0.5);
        }
        if (ay >= ax && ay >= az) {
            return new Vec3d(0.5, dy >= 0 ? 1.0 : 0.0, 0.5);
        }
        return new Vec3d(0.5, 0.5, dz >= 0 ? 1.0 : 0.0);
    }

    @Override
    public SlotVisual getSlotVisual(int slot) {
        return SlotVisual.tinted("ind_on", getTintRgb());
    }

    @Override
    public String getInspectTitle() {
        String base = customLabel.isEmpty() ? "RGB Lamp" : customLabel;
        return base + " [" + (lit ? WireColor.formatHex(tintRgb) + " L" + targetLightLevel : "OFF") + "]";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Lit", lit);
        tag.putInt("TintRgb", tintRgb);
        tag.putInt("TargetLight", targetLightLevel);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        lit = tag.getBoolean("Lit");
        tintRgb = tag.contains("TintRgb") ? (tag.getInt("TintRgb") & 0xFFFFFF) : DEFAULT_LAMP_RGB;
        targetLightLevel = Math.max(0, Math.min(15, tag.getInt("TargetLight")));
    }
}

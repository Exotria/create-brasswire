package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

import java.util.function.Consumer;

/**
 * Flywheel 1.0 GPU-instanced Live Physical Error Needle for {@code pid_controller} slots on
 * {@link WireGateBlockEntity}.
 *
 * <p>Allocates zero GPU instances on gate blocks that contain no PID chips, smoothly damps needle
 * deflection ({@code -55°..+55°}), and tints Emerald when locked on target, Brass Amber while
 * tracking error, and Alert Crimson when saturated/pegged.
 */
public final class PidNeedleVisual extends AbstractBlockEntityVisual<WireGateBlockEntity> implements SimpleDynamicVisual {

    public static final float MAX_SWEEP_DEGREES = 55.0f;

    private static final double[] CELL_CENTER = {3.0 / 16.0, 8.0 / 16.0, 13.0 / 16.0};

    private final TransformedInstance[] needles = new TransformedInstance[ChipGridGeometry.MAX_SLOTS];
    private final float[] displayedNeedle = new float[ChipGridGeometry.MAX_SLOTS];
    private final int[] lastRgb = new int[ChipGridGeometry.MAX_SLOTS];
    private final PoseStack scratchPose = new PoseStack();

    public PidNeedleVisual(VisualizationContext ctx, WireGateBlockEntity blockEntity, float partialTick) {
        super(ctx, blockEntity, partialTick);
        for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
            lastRgb[s] = -1;
            if (blockEntity.getSlot(s).isPidGate()) {
                displayedNeedle[s] = (float) blockEntity.getSlot(s).getPidNeedleNormalized();
            }
        }
        syncAndTransformAll(true);
    }

    @Override
    public void beginFrame(DynamicVisual.Context ctx) {
        if (doDistanceLimitThisFrame(ctx)) {
            return;
        }
        syncAndTransformAll(false);
    }

    @Override
    public void update(float partialTick) {
        syncAndTransformAll(true);
    }

    @Override
    public void updateLight(float partialTick) {
        int packedLight = LightTexture.FULL_BRIGHT;
        for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
            TransformedInstance inst = needles[s];
            if (inst != null) {
                inst.light(packedLight).setChanged();
            }
        }
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        for (TransformedInstance inst : needles) {
            if (inst != null) {
                consumer.accept(inst);
            }
        }
    }

    @Override
    protected void _delete() {
        for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
            if (needles[s] != null) {
                needles[s].delete();
                needles[s] = null;
            }
        }
    }

    private void syncAndTransformAll(boolean forceUpdate) {
        BlockState state = blockEntity.getBlockState();
        int vx = getVisualPosition().getX();
        int vy = getVisualPosition().getY();
        int vz = getVisualPosition().getZ();

        for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
            WireGateBlockEntity.ChipSlot cs = blockEntity.getSlot(s);
            if (!cs.isPidGate()) {
                if (needles[s] != null) {
                    needles[s].delete();
                    needles[s] = null;
                    lastRgb[s] = -1;
                }
                continue;
            }

            boolean created = false;
            TransformedInstance inst = needles[s];
            if (inst == null) {
                inst = instancerProvider()
                        .instancer(InstanceTypes.TRANSFORMED, Models.partial(BrasswirePartialModels.PID_ERROR_NEEDLE))
                        .createInstance();
                inst.light(LightTexture.FULL_BRIGHT);
                needles[s] = inst;
                displayedNeedle[s] = (float) cs.getPidNeedleNormalized();
                created = true;
            }

            float target = (float) cs.getPidNeedleNormalized();
            float prev = displayedNeedle[s];
            float next = prev + (target - prev) * 0.25f;
            if (Math.abs(target - next) < 0.002f) {
                next = target;
            }
            displayedNeedle[s] = next;

            int rgb = needleColorRgb(next, cs.isPidSaturated());
            if (!created && !forceUpdate && Math.abs(next - prev) < 1e-4f && rgb == lastRgb[s]) {
                continue;
            }

            scratchPose.pushPose();
            scratchPose.setIdentity();
            scratchPose.translate(vx, vy, vz);
            applySlotNeedleTransform(scratchPose, state, s, next);
            inst.setTransform(scratchPose);
            scratchPose.popPose();

            inst.colorRgb(rgb);
            inst.setChanged();
            lastRgb[s] = rgb;
        }
    }

    /**
     * Returns the diegetic status tint for a PID needle:
     * Emerald when locked on target, Brass Amber while tracking, Alert Crimson when saturated.
     */
    public static int needleColorRgb(float needleNormalized, boolean saturated) {
        if (saturated) {
            return 0xEF4444;
        }
        if (Math.abs(needleNormalized) < 0.05f) {
            return 0x34D399;
        }
        return 0xFBBF24;
    }

    /**
     * Aligns {@code poseStack} from block-local {@code [0..1]^3} space onto the exact exposed
     * surface of 3x3 chip {@code slot}, pivoted near the lower arc of the 4x4 px chip face and
     * deflected by {@code needleNormalized * ±55°}.
     *
     * <p>Shared identically by both {@link PidNeedleVisual} (Flywheel) and {@link WireGateNeedleRenderer} (BER fallback).
     */
    public static void applySlotNeedleTransform(PoseStack poseStack, BlockState state, int slot, float needleNormalized) {
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return;
        }
        int clamped = ChipGridGeometry.clampSlot(slot);
        int col = clamped % ChipGridGeometry.GRID_SIZE;
        int row = clamped / ChipGridGeometry.GRID_SIZE;
        double u = CELL_CENTER[col];
        double v = CELL_CENTER[row];

        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        Direction facing = state.getValue(AbstractWireBlock.FACING);

        // Place origin right on the exposed face (0.04 px proud of 2/16 chip body to prevent Z-fighting)
        switch (face) {
            case FLOOR -> {
                poseStack.translate(u, 2.04 / 16.0, v);
                float yRot = switch (facing) {
                    case EAST -> -90.0f;
                    case SOUTH -> 180.0f;
                    case WEST -> 90.0f;
                    default -> 0.0f; // NORTH
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
            }
            case CEILING -> {
                poseStack.translate(u, 13.96 / 16.0, v);
                poseStack.mulPose(Axis.XP.rotationDegrees(180.0f));
                float yRot = switch (facing) {
                    case EAST -> -90.0f;
                    case SOUTH -> 180.0f;
                    case WEST -> 90.0f;
                    default -> 0.0f;
                };
                poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
            }
            case WALL -> {
                switch (facing) {
                    case SOUTH -> {
                        poseStack.translate(u, v, 2.04 / 16.0);
                        poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                    }
                    case NORTH -> {
                        poseStack.translate(u, v, 13.96 / 16.0);
                        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f));
                        poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                    }
                    case EAST -> {
                        poseStack.translate(2.04 / 16.0, v, u);
                        poseStack.mulPose(Axis.YP.rotationDegrees(90.0f));
                        poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                    }
                    case WEST -> {
                        poseStack.translate(13.96 / 16.0, v, u);
                        poseStack.mulPose(Axis.YP.rotationDegrees(-90.0f));
                        poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                    }
                    default -> {
                        poseStack.translate(u, v, 2.04 / 16.0);
                        poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
                    }
                }
            }
        }

        // Shift pivot 0.55 px toward the lower rim of the 4x4 px chip so the needle sweeps across the dial arc
        poseStack.translate(0.0, 0.0, 0.55 / 16.0);
        float clampedNeedle = Math.max(-1.0f, Math.min(1.0f, needleNormalized));
        // Positive error swings clockwise/right (-Y rotation in canonical face-up space where -Z is 12 o'clock)
        poseStack.mulPose(Axis.YP.rotationDegrees(-clampedNeedle * MAX_SWEEP_DEGREES));
    }
}

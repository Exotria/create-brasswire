package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.create.HarmonicDynamoBlock;
import com.exotria.createbrasswire.content.create.HarmonicDynamoBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityVisual;
import com.simibubi.create.content.kinetics.base.RotatingInstance;
import com.simibubi.create.foundation.render.AllInstanceTypes;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/**
 * Flywheel 1.0 GPU-instanced visual for the Harmonic Dynamo:
 * <ul>
 *     <li>Spinning copper electromagnet rotor + rear input shaft ({@link RotatingInstance})</li>
 *     <li>Damped front analog field needle ({@link TransformedInstance}) sweeping {@code -55°..+55°}</li>
 * </ul>
 */
public final class HarmonicDynamoVisual extends KineticBlockEntityVisual<HarmonicDynamoBlockEntity>
        implements SimpleDynamicVisual {

    public static final float MAX_NEEDLE_SWEEP_DEG = 55.0f;

    private final RotatingInstance rotor;
    private final TransformedInstance needle;
    private final PoseStack scratchPose = new PoseStack();

    private float displayedNeedle;
    private int lastNeedleRgb = -1;

    public HarmonicDynamoVisual(VisualizationContext ctx, HarmonicDynamoBlockEntity be, float partialTick) {
        super(ctx, be, partialTick);
        Direction facing = be.getBlockState().getValue(HarmonicDynamoBlock.HORIZONTAL_FACING);
        Direction.Axis axis = facing.getAxis();

        rotor = instancerProvider()
                .instancer(AllInstanceTypes.ROTATING, Models.partial(BrasswirePartialModels.HARMONIC_DYNAMO_ROTOR))
                .createInstance();
        rotor.setup(be, axis)
                .setPosition(getVisualPosition())
                .rotateToFace(Direction.NORTH, facing)
                .setChanged();

        needle = instancerProvider()
                .instancer(InstanceTypes.TRANSFORMED, Models.partial(BrasswirePartialModels.HARMONIC_DYNAMO_NEEDLE))
                .createInstance();
        needle.light(LightTexture.FULL_BRIGHT);

        displayedNeedle = be.getNeedleNormalized();
        updateNeedleTransform(true);
    }

    @Override
    public void beginFrame(DynamicVisual.Context ctx) {
        if (doDistanceLimitThisFrame(ctx)) {
            return;
        }
        updateNeedleTransform(false);
    }

    @Override
    public void update(float partialTick) {
        rotor.setup(blockEntity, rotationAxis()).setChanged();
        updateNeedleTransform(true);
    }

    @Override
    public void updateLight(float partialTick) {
        relight(rotor);
        needle.light(LightTexture.FULL_BRIGHT).setChanged();
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        consumer.accept(rotor);
        consumer.accept(needle);
    }

    @Override
    protected void _delete() {
        rotor.delete();
        needle.delete();
    }

    private void updateNeedleTransform(boolean force) {
        float target = blockEntity.getNeedleNormalized();
        float prev = displayedNeedle;
        float next = prev + (target - prev) * 0.22f;
        if (Math.abs(target - next) < 0.002f) {
            next = target;
        }
        displayedNeedle = next;

        BlockState state = blockEntity.getBlockState();
        int rgb = needleColorRgb(state, blockEntity.isPureFieldSynced(), blockEntity.getSyncedFieldStrength());
        if (!force && Math.abs(next - prev) < 1e-4f && rgb == lastNeedleRgb) {
            return;
        }

        scratchPose.pushPose();
        scratchPose.setIdentity();
        scratchPose.translate(getVisualPosition().getX(), getVisualPosition().getY(), getVisualPosition().getZ());
        applyNeedleTransform(scratchPose, state, next);
        needle.setTransform(scratchPose);
        scratchPose.popPose();

        needle.colorRgb(rgb);
        needle.setChanged();
        lastNeedleRgb = rgb;
    }

    public static int needleColorRgb(BlockState state, boolean pureField, float strength) {
        if (pureField) {
            return 0x34D399; // Emerald Pure Field lock
        }
        if (state.hasProperty(HarmonicDynamoBlock.FIELD_STATE)) {
            HarmonicDynamoBlock.FieldVisualState vis = state.getValue(HarmonicDynamoBlock.FIELD_STATE);
            return switch (vis) {
                case OFF -> 0x64748B;    // Slate idle
                case PURE -> 0x34D399;   // Emerald
                case NOISY -> 0xEF4444;  // Crimson oversaturated/noisy
                case ACTIVE -> 0xFBBF24; // Brass amber tracking
            };
        }
        return strength > 0.01f ? 0xFBBF24 : 0x64748B;
    }

    /**
     * Positions the needle pivot on the front analog dial face of the Harmonic Dynamo (canonical
     * facing = NORTH / {@code -Z}) and deflects around the face normal by {@code ±55°}.
     */
    public static void applyNeedleTransform(PoseStack poseStack, BlockState state, float needleNormalized) {
        Direction facing = state.hasProperty(HarmonicDynamoBlock.HORIZONTAL_FACING)
                ? state.getValue(HarmonicDynamoBlock.HORIZONTAL_FACING)
                : Direction.NORTH;

        poseStack.translate(0.5, 0.5, 0.5);
        float yRot = switch (facing) {
            case EAST -> -90.0f;
            case SOUTH -> 180.0f;
            case WEST -> 90.0f;
            default -> 0.0f; // NORTH
        };
        poseStack.mulPose(Axis.YP.rotationDegrees(yRot));
        // Shift from block center to front gauge dial pivot (canonical North face at z = 0.72 px)
        poseStack.translate(0.0, 2.5 / 16.0, -7.28 / 16.0);
        float clamped = Math.max(-1.0f, Math.min(1.0f, needleNormalized));
        // Positive Z rotation swings +Y needle tip toward -X (clockwise/right when viewing North front face)
        poseStack.mulPose(Axis.ZP.rotationDegrees(clamped * MAX_NEEDLE_SWEEP_DEG));
    }
}

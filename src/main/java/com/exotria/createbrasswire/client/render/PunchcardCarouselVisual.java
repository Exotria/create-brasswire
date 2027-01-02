package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.content.punchcard.BrassPunchcardCarouselBlockEntity;
import com.exotria.createbrasswire.core.punchcard.PunchcardCarouselLogic;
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
import net.minecraft.client.renderer.LevelRenderer;

import java.util.function.Consumer;

/**
 * Flywheel 1.0 GPU-instanced rotating brass drum visual for the 16-slot
 * {@link BrassPunchcardCarouselBlockEntity}, interpolating smoothly along the shortest arc.
 */
public final class PunchcardCarouselVisual extends AbstractBlockEntityVisual<BrassPunchcardCarouselBlockEntity>
        implements SimpleDynamicVisual {

    private static final double MAX_DEG_PER_FRAME = 9.0;

    private final TransformedInstance drum;
    private final PoseStack scratchPose = new PoseStack();
    private double displayedAngleDeg;
    private double lastAppliedAngleDeg = Double.NaN;

    public PunchcardCarouselVisual(
            VisualizationContext ctx,
            BrassPunchcardCarouselBlockEntity blockEntity,
            float partialTick
    ) {
        super(ctx, blockEntity, partialTick);
        drum = instancerProvider()
                .instancer(InstanceTypes.TRANSFORMED, Models.partial(BrasswirePartialModels.PUNCHCARD_CAROUSEL_DRUM))
                .createInstance();
        displayedAngleDeg = PunchcardCarouselLogic.drumTargetAngleDeg(blockEntity.getActiveIndex());
        applyTransform(true);
    }

    @Override
    public void beginFrame(DynamicVisual.Context ctx) {
        if (doDistanceLimitThisFrame(ctx)) {
            return;
        }
        applyTransform(false);
    }

    @Override
    public void update(float partialTick) {
        applyTransform(true);
    }

    @Override
    public void updateLight(float partialTick) {
        int light = LevelRenderer.getLightColor(level, pos);
        drum.light(light).setChanged();
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        consumer.accept(drum);
    }

    @Override
    protected void _delete() {
        drum.delete();
    }

    private void applyTransform(boolean force) {
        double targetDeg = PunchcardCarouselLogic.drumTargetAngleDeg(blockEntity.getActiveIndex());
        displayedAngleDeg = PunchcardCarouselLogic.stepDrumAngleDeg(displayedAngleDeg, targetDeg, MAX_DEG_PER_FRAME);
        if (!force && !Double.isNaN(lastAppliedAngleDeg) && Math.abs(displayedAngleDeg - lastAppliedAngleDeg) < 0.01) {
            return;
        }
        lastAppliedAngleDeg = displayedAngleDeg;

        scratchPose.pushPose();
        scratchPose.setIdentity();
        scratchPose.translate(getVisualPosition().getX() + 0.5, getVisualPosition().getY(), getVisualPosition().getZ() + 0.5);
        scratchPose.mulPose(Axis.YP.rotationDegrees((float) -displayedAngleDeg));
        scratchPose.translate(-0.5, 0.0, -0.5);
        drum.setTransform(scratchPose);
        scratchPose.popPose();
        drum.setChanged();
    }
}

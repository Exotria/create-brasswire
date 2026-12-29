package com.exotria.createbrasswire.compat.create.contraption;

import com.exotria.createbrasswire.client.render.ContraptionWireRenderer;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * Create {@link MovementBehaviour} registered for all Create: Brasswire blocks so wired logic
 * circuits, buttons, sensors, and wireless Redstone Links keep evaluating while mounted on moving
 * Create contraptions (bearings, trains, elevators, minecarts, gantries) and render their local
 * wires in contraption space.
 */
public final class BrasswireMovementBehaviour implements MovementBehaviour {

    public static final BrasswireMovementBehaviour INSTANCE = new BrasswireMovementBehaviour();

    private BrasswireMovementBehaviour() {}

    @Override
    public boolean mustTickWhileDisabled() {
        return true;
    }

    @Override
    public void startMoving(MovementContext context) {
        if (context == null || context.world == null || context.world.isClientSide || context.contraption == null) {
            return;
        }
        ContraptionWireGraphHost.get(context.contraption).attachActor(context);
    }

    @Override
    public void tick(MovementContext context) {
        if (context == null || context.world == null || context.world.isClientSide || context.contraption == null) {
            return;
        }
        ContraptionWireGraphHost.get(context.contraption).onActorTick(context);
    }

    @Override
    public void writeExtraData(MovementContext context) {
        if (context == null || context.world == null || context.world.isClientSide || context.contraption == null) {
            return;
        }
        ContraptionWireGraphHost host = ContraptionWireGraphHost.getIfPresent(context.contraption);
        if (host != null) {
            host.flushActor(context);
        }
    }

    @Override
    public void stopMoving(MovementContext context) {
        if (context == null || context.world == null || context.world.isClientSide || context.contraption == null) {
            return;
        }
        ContraptionWireGraphHost host = ContraptionWireGraphHost.getIfPresent(context.contraption);
        if (host != null) {
            host.detachActor(context);
        }
    }

    @Override
    public void renderInContraption(
            MovementContext context,
            VirtualRenderWorld renderWorld,
            ContraptionMatrices matrices,
            MultiBufferSource buffer
    ) {
        if (context != null && context.world != null && context.world.isClientSide) {
            ContraptionWireRenderer.renderActorWires(context, matrices, buffer);
        }
    }
}

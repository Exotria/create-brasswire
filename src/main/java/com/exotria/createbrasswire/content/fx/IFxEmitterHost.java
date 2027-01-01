package com.exotria.createbrasswire.content.fx;

import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * Common host interface implemented by both unified {@code WireGateBlockEntity} panels and legacy
 * standalone {@code FxEmitterBlockEntity} blocks so client FX renderers and {@code FxEmitterScreen}
 * work identically on either host.
 */
public interface IFxEmitterHost {

    boolean hasAnyFxEmitter();

    @Nullable
    SlotView getFxSlotView(int slot);

    BlockPos getBlockPos();

    BlockState getBlockState();

    /** Read-only snapshot of a single FX Emitter chip slot. */
    interface SlotView {
        boolean isOccupied();

        String getLabel();

        FxMode getMode();

        String getParticleId();

        int getDefaultColorRgb();

        double getDefaultRateHz();

        double getDefaultSize();

        double getDefaultSpread();

        double getDefaultWidth();

        double getDefaultLifetimeSec();

        double getDefaultIntensity();

        boolean isActive();

        String getLiveParticleId();

        int getLiveColorRgb();

        double getLiveRateHz();

        double getLiveSize();

        double getLiveSpread();

        double getLiveWidth();

        double getLiveLifetimeSec();

        double getLiveIntensity();

        boolean hasCustomPos();

        Vec3d getLivePos();

        Vec3d getLiveVelocity();

        boolean hasCustomStart();

        Vec3d getLiveStartPos();

        boolean hasCustomEnd();

        Vec3d getLiveEndPos();

        TargetRef getLiveTarget();
    }
}

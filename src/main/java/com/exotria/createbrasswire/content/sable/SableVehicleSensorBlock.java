package com.exotria.createbrasswire.content.sable;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 3x3 micro-chip Vehicle & Sublevel Telemetry Sensor block.
 *
 * <p>Outputs world-projected {@code Position}, {@code Velocity}, {@code Speed}, {@code Pitch},
 * {@code Yaw}, {@code Roll}, {@code Heading}, {@code AngVel}, and {@code InSubLevel} on Create
 * Aeronautics / Sable sublevels as well as moving Create contraptions.
 */
public class SableVehicleSensorBlock extends AbstractWireBlock {

    public SableVehicleSensorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SableVehicleSensorBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide || type != ModBlockEntities.SABLE_VEHICLE_SENSOR.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof SableVehicleSensorBlockEntity sensor) {
                sensor.serverTick();
            }
        };
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.isClientSide) {
            int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
            ClientScreenOpener.openVehicleSensor(pos, slot);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

package com.exotria.createbrasswire.content.seat;

import com.exotria.createbrasswire.core.seat.SeatPoseSpec;
import com.exotria.createbrasswire.core.seat.SeatPoseSpec.BrasswireSeatStyle;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.registry.ModEntities;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Custom invisible seat entity extending Create's {@link SeatEntity} so Create occupancy checks
 * work seamlessly while NeoForge's zero-mixin {@link #shouldRiderSit()} and custom offsets give
 * each Brasswire stylish seat its signature posture (low tub sit, standing containment pod, etc.).
 */
public class BrasswireSeatEntity extends SeatEntity {

    private static final EntityDataAccessor<Integer> DATA_STYLE_ID =
            SynchedEntityData.defineId(BrasswireSeatEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_SEAT_YAW =
            SynchedEntityData.defineId(BrasswireSeatEntity.class, EntityDataSerializers.FLOAT);

    public BrasswireSeatEntity(EntityType<? extends BrasswireSeatEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public BrasswireSeatEntity(Level level, BlockPos primaryPos, BrasswireSeatStyle style, float seatYawDeg) {
        super(ModEntities.BRASSWIRE_SEAT.get(), level);
        this.noPhysics = true;
        this.entityData.set(DATA_STYLE_ID, style.ordinal());
        this.entityData.set(DATA_SEAT_YAW, seatYawDeg);
        setPos(primaryPos.getX() + 0.5, primaryPos.getY(), primaryPos.getZ() + 0.5);
        setYRot(seatYawDeg);
    }

    public BrasswireSeatStyle getSeatStyle() {
        return BrasswireSeatStyle.byOrdinal(this.entityData.get(DATA_STYLE_ID));
    }

    public float getSeatYaw() {
        return this.entityData.get(DATA_SEAT_YAW);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_STYLE_ID, BrasswireSeatStyle.AVIATOR_CAPTAIN_CHAIR.ordinal());
        builder.define(DATA_SEAT_YAW, 0.0f);
    }

    @Override
    public boolean shouldRiderSit() {
        return !getSeatStyle().standingPose();
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction moveFunction) {
        if (!hasPassenger(passenger)) {
            return;
        }
        BrasswireSeatStyle style = getSeatStyle();
        Vec3d offset = style.computeRiderOffset(getSeatYaw());
        double rx = getX() + offset.x();
        double rz = getZ() + offset.z();
        if (style.standingPose()) {
            // Place rider feet cleanly on the pod deck without subtracting the sitting attachment offset.
            moveFunction.accept(passenger, rx, getY() + offset.y(), rz);
        } else {
            double baseY = getPassengerRidingPosition(passenger).y - passenger.getVehicleAttachmentPoint(this).y;
            double ry = baseY + offset.y() + SeatEntity.getCustomEntitySeatOffset(passenger);
            moveFunction.accept(passenger, rx, ry, rz);
        }
    }

    @Override
    public void tick() {
        if (level().isClientSide) {
            return;
        }
        BlockPos pos = blockPosition();
        BlockState state = level().getBlockState(pos);
        boolean validBlock = state.getBlock() instanceof AbstractBrasswireSeatBlock;
        if (isVehicle() && validBlock) {
            return;
        }
        if (validBlock && state.getBlock() instanceof AbstractBrasswireSeatBlock seatBlock) {
            seatBlock.onOccupancyChanged(level(), seatBlock.resolvePrimaryPos(state, pos), false);
        }
        discard();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide) {
            BlockPos pos = blockPosition();
            BlockState state = level().getBlockState(pos);
            if (state.getBlock() instanceof AbstractBrasswireSeatBlock seatBlock) {
                seatBlock.onOccupancyChanged(level(), seatBlock.resolvePrimaryPos(state, pos), false);
            }
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        BrasswireSeatStyle style = getSeatStyle();
        float yaw = getSeatYaw();
        double[] sideChoices = {style.dismountSide(), -style.dismountSide(), 0.0};
        for (double side : sideChoices) {
            Vec3d rel = SeatPoseSpec.rotateHorizontal(side, style.dismountY(), style.dismountForward(), yaw);
            Vec3 candidate = new Vec3(getX() + rel.x(), getY() + rel.y(), getZ() + rel.z());
            if (DismountHelper.canDismountTo(level(), passenger, passenger.getLocalBoundsForPose(Pose.STANDING).move(candidate))) {
                return candidate;
            }
        }
        return super.getDismountLocationForPassenger(passenger);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("SeatStyle")) {
            this.entityData.set(DATA_STYLE_ID, BrasswireSeatStyle.byId(tag.getString("SeatStyle")).ordinal());
        }
        if (tag.contains("SeatYaw")) {
            this.entityData.set(DATA_SEAT_YAW, tag.getFloat("SeatYaw"));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SeatStyle", getSeatStyle().id());
        tag.putFloat("SeatYaw", getSeatYaw());
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        super.writeSpawnData(buffer);
        buffer.writeVarInt(this.entityData.get(DATA_STYLE_ID));
        buffer.writeFloat(this.entityData.get(DATA_SEAT_YAW));
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        super.readSpawnData(buffer);
        this.entityData.set(DATA_STYLE_ID, buffer.readVarInt());
        this.entityData.set(DATA_SEAT_YAW, buffer.readFloat());
    }
}

package com.exotria.createbrasswire.content.drone;

import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.FlightStepResult;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.NoseAttachment;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.TouchButtonState;
import com.exotria.createbrasswire.core.drone.ClockworkDroneLogic.WhiskerReadings;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.registry.ModEntities;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5C physical, collision-respecting {@code Programmable Clockwork Drone} entity
 * ({@code clockwork_drone}).
 *
 * <p>Executes honest PD rotorcraft flight toward wired {@code TargetPos} / {@code FacePos}
 * streamed from its bound {@link BrassDroneDockBlockEntity} (or wireless mainframe), samples
 * real short-range ultrasonic obstacle whiskers ({@code FrontDist}, {@code LeftDist},
 * {@code RightDist}, {@code UpDist}), supports a swappable mounted {@code WireScreen} /
 * {@code WireTouchscreen} nose faceplate with interactive midair clicks, feather-glides safely
 * on 0% charge, and drops as an intact fire-resistant {@link ClockworkDroneItem} if damaged.
 */
public class ClockworkDroneEntity extends Entity {

    private static final EntityDataAccessor<String> DATA_DISPLAY_TEXT =
            SynchedEntityData.defineId(ClockworkDroneEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_NOSE_ATTACHMENT =
            SynchedEntityData.defineId(ClockworkDroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_CHARGE =
            SynchedEntityData.defineId(ClockworkDroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TOUCH_STATE =
            SynchedEntityData.defineId(ClockworkDroneEntity.class, EntityDataSerializers.INT);

    private @Nullable BlockPos homeDockPos = null;
    private String droneKey = "drone_1";
    private Vec3d commandedTarget = null;
    private Vec3d commandedFace = null;
    private long lastCommandTick = -100L;
    private WhiskerReadings lastWhiskers = WhiskerReadings.CLEAR;
    private boolean recallingHome = false;

    public ClockworkDroneEntity(EntityType<? extends ClockworkDroneEntity> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
    }

    public static ClockworkDroneEntity spawnFromDock(
            ServerLevel sl,
            BlockPos dockPos,
            String droneKey,
            NoseAttachment nose,
            String displayText,
            int charge
    ) {
        ClockworkDroneEntity drone = new ClockworkDroneEntity(ModEntities.CLOCKWORK_DRONE.get(), sl);
        drone.setPos(dockPos.getX() + 0.5, dockPos.getY() + 1.15, dockPos.getZ() + 0.5);
        drone.homeDockPos = dockPos.immutable();
        drone.droneKey = (droneKey == null || droneKey.isBlank()) ? "drone_1" : droneKey;
        drone.setNoseAttachment(nose == null ? NoseAttachment.NONE : nose);
        drone.setDisplayText(displayText == null ? "" : displayText);
        drone.setCharge(charge);
        drone.commandedTarget = new Vec3d(dockPos.getX() + 0.5, dockPos.getY() + 2.2, dockPos.getZ() + 0.5);
        drone.lastCommandTick = sl.getGameTime();
        sl.addFreshEntity(drone);
        return drone;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_DISPLAY_TEXT, "");
        builder.define(DATA_NOSE_ATTACHMENT, NoseAttachment.NONE.id());
        builder.define(DATA_CHARGE, ClockworkDroneLogic.MAX_CHARGE);
        builder.define(DATA_TOUCH_STATE, TouchButtonState.FOLLOW.id());
    }

    public String getDisplayText() { return entityData.get(DATA_DISPLAY_TEXT); }
    public void setDisplayText(String text) { entityData.set(DATA_DISPLAY_TEXT, text == null ? "" : text); }

    public NoseAttachment getNoseAttachment() { return NoseAttachment.fromId(entityData.get(DATA_NOSE_ATTACHMENT)); }
    public void setNoseAttachment(NoseAttachment att) {
        entityData.set(DATA_NOSE_ATTACHMENT, att == null ? NoseAttachment.NONE.id() : att.id());
    }

    public int getCharge() { return entityData.get(DATA_CHARGE); }
    public void setCharge(int charge) {
        entityData.set(DATA_CHARGE, Math.max(0, Math.min(ClockworkDroneLogic.MAX_CHARGE, charge)));
    }

    public TouchButtonState getTouchState() { return TouchButtonState.fromId(entityData.get(DATA_TOUCH_STATE)); }
    public void setTouchState(TouchButtonState st) {
        entityData.set(DATA_TOUCH_STATE, st == null ? TouchButtonState.FOLLOW.id() : st.id());
    }

    public WhiskerReadings getLastWhiskers() { return lastWhiskers; }
    public @Nullable BlockPos getHomeDockPos() { return homeDockPos; }
    public void setHomeDockPos(@Nullable BlockPos pos) { this.homeDockPos = pos == null ? null : pos.immutable(); }
    public String getDroneKey() { return droneKey; }
    public void setDroneKey(String key) { this.droneKey = (key == null || key.isBlank()) ? "drone_1" : key; }

    public void applyFlightCommand(Vec3d targetPos, Vec3d facePos, String displayText, long gameTime) {
        this.commandedTarget = targetPos;
        this.commandedFace = facePos;
        if (displayText != null && !displayText.isEmpty()) {
            setDisplayText(displayText);
        }
        this.lastCommandTick = gameTime;
    }

    public void commandRecallHome() {
        this.recallingHome = true;
        setTouchState(TouchButtonState.RECALL);
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        // Shift+Right-Click folds drone into intact item preserving full state
        if (player.isShiftKeyDown()) {
            ItemStack folded = toFoldedItemStack();
            if (!player.getInventory().add(folded)) {
                player.drop(folded, false);
            }
            level().playSound(null, blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.NEUTRAL, 0.7f, 1.3f);
            discard();
            return InteractionResult.CONSUME;
        }
        // Mount a WireScreen or WireTouchscreen onto the nose socket
        if (held.is(ModBlocks.WIRE_TOUCHSCREEN.asItem()) || held.is(ModBlocks.WIRE_SCREEN.asItem())) {
            setNoseAttachment(NoseAttachment.TOUCHSCREEN);
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }
            player.displayClientMessage(Component.literal("Mounted WireTouchscreen faceplate onto Clockwork Drone!"), true);
            level().playSound(null, blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.45f, 1.5f);
            return InteractionResult.CONSUME;
        }
        // Interactive midair Touchscreen click cycles [FOLLOW -> HOLD -> RECALL]
        TouchButtonState next = getTouchState().next();
        setTouchState(next);
        if (next == TouchButtonState.RECALL) {
            recallingHome = true;
        } else {
            recallingHome = false;
            if (next == TouchButtonState.HOLD) {
                commandedTarget = new Vec3d(getX(), getY(), getZ());
            }
        }
        player.displayClientMessage(Component.literal("[Drone " + droneKey + "] Screen Button -> [" + next.label() + "]"), true);
        level().playSound(null, blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.NEUTRAL, 0.5f, 1.35f);
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return false;
        if (amount >= 4.0f) {
            // Never destroy blueprint/data — drop intact fire-resistant folded drone item!
            ItemStack folded = toFoldedItemStack();
            Containers.dropItemStack(level(), getX(), getY() + 0.3, getZ(), folded);
            level().playSound(null, blockPosition(), SoundEvents.COPPER_BREAK, SoundSource.NEUTRAL, 0.8f, 0.9f);
            discard();
            return true;
        }
        return false;
    }

    public ItemStack toFoldedItemStack() {
        ItemStack stack = new ItemStack(ModItems.CLOCKWORK_DRONE.get());
        stack.set(ModDataComponents.RESONANT_CHARGE.get(), getCharge());
        return stack;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) {
            return;
        }
        long now = sl.getGameTime();
        boolean cadence4Hz = (now + getId()) % 5L == 0L;

        // Sample real ultrasonic obstacle whiskers at 4 Hz
        if (cadence4Hz) {
            lastWhiskers = sampleWhiskers(sl);
        }

        Vec3d myPos = new Vec3d(getX(), getY(), getZ());
        Vec3d myVel = new Vec3d(getDeltaMovement().x, getDeltaMovement().y, getDeltaMovement().z);

        Vec3d activeTarget = commandedTarget;
        if (recallingHome && homeDockPos != null) {
            Vec3d dockTop = new Vec3d(homeDockPos.getX() + 0.5, homeDockPos.getY() + 1.15, homeDockPos.getZ() + 0.5);
            activeTarget = dockTop;
            if (ClockworkDroneLogic.isWithinDockSnap(myPos, dockTop)) {
                if (sl.isLoaded(homeDockPos) && sl.getBlockEntity(homeDockPos) instanceof BrassDroneDockBlockEntity dock) {
                    dock.acceptReturningDrone(this);
                }
                discard();
                return;
            }
        }

        boolean hasSignal = recallingHome || (now - lastCommandTick) <= 60L;
        FlightStepResult step = ClockworkDroneLogic.computeFlightStep(
                myPos, myVel, activeTarget, commandedFace, getCharge(), hasSignal, cadence4Hz);

        setCharge(step.nextCharge());
        setDeltaMovement(step.nextVelocity().x(), step.nextVelocity().y(), step.nextVelocity().z());
        if (!step.featherGliding()) {
            setYRot(step.targetYawDeg());
        }
        move(MoverType.SELF, getDeltaMovement());
        this.fallDistance = 0.0f;
    }

    private WhiskerReadings sampleWhiskers(ServerLevel sl) {
        Vec3 eye = new Vec3(getX(), getY() + 0.28, getZ());
        double rad = Math.toRadians(getYRot());
        Vec3 fwd = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad)).normalize();
        Vec3 right = new Vec3(-fwd.z, 0.0, fwd.x);
        Vec3 left = right.scale(-1.0);
        Vec3 up = new Vec3(0.0, 1.0, 0.0);
        return new WhiskerReadings(
                rayDist(sl, eye, fwd),
                rayDist(sl, eye, left),
                rayDist(sl, eye, right),
                rayDist(sl, eye, up)
        );
    }

    private double rayDist(ServerLevel sl, Vec3 start, Vec3 dir) {
        Vec3 end = start.add(dir.scale(ClockworkDroneLogic.WHISKER_MAX_RANGE));
        BlockHitResult hit = sl.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.MISS) {
            return ClockworkDroneLogic.WHISKER_MAX_RANGE;
        }
        return start.distanceTo(hit.getLocation());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("DockX")) {
            homeDockPos = new BlockPos(tag.getInt("DockX"), tag.getInt("DockY"), tag.getInt("DockZ"));
        }
        droneKey = tag.contains("DroneKey") ? tag.getString("DroneKey") : "drone_1";
        setDisplayText(tag.getString("DisplayText"));
        setNoseAttachment(NoseAttachment.fromId(tag.getInt("Nose")));
        setCharge(tag.contains("Charge") ? tag.getInt("Charge") : ClockworkDroneLogic.MAX_CHARGE);
        setTouchState(TouchButtonState.fromId(tag.getInt("Touch")));
        recallingHome = tag.getBoolean("Recalling");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (homeDockPos != null) {
            tag.putInt("DockX", homeDockPos.getX());
            tag.putInt("DockY", homeDockPos.getY());
            tag.putInt("DockZ", homeDockPos.getZ());
        }
        tag.putString("DroneKey", droneKey);
        tag.putString("DisplayText", getDisplayText());
        tag.putInt("Nose", getNoseAttachment().id());
        tag.putInt("Charge", getCharge());
        tag.putInt("Touch", getTouchState().id());
        tag.putBoolean("Recalling", recallingHome);
    }
}

package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.sensor.ContactSensorLogic;
import com.exotria.createbrasswire.core.sensor.WiredRailLogic;
import com.exotria.createbrasswire.core.sensor.WiredRailLogic.CartTelemetry;
import com.exotria.createbrasswire.core.sensor.WiredRailLogic.RailLatchState;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.minecart.capability.CapabilityMinecartController;
import com.simibubi.create.content.contraptions.minecart.capability.MinecartController;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Block entity for the bidirectional {@link WiredBrassRailBlock}.
 *
 * <p>Reads cart & passenger telemetry (with {@code HoldTicks} visitor latch) and drives
 * magnetic {@code Hold}, signed {@code Throttle}, electronic {@code Turn} switching,
 * directional {@code Eject}, station {@code Board}, and Create {@code Uncouple}.
 */
public class WiredBrassRailBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Hold", 0.0),
            PortSpec.numberInput("Throttle", 0.0),
            PortSpec.numberInput("Turn", 0.0),
            PortSpec.numberInput("Eject", 0.0),
            PortSpec.numberInput("Board", 0.0),
            PortSpec.numberInput("HoldTicks", ContactSensorLogic.DEFAULT_HOLD_TICKS),
            PortSpec.numberInput("EjectSide", 0.0).asAdvanced(),
            PortSpec.numberInput("Uncouple", 0.0).asAdvanced(),
            PortSpec.numberInput("ClearLatch", 0.0).asAdvanced(),

            PortSpec.numberOutput("CartPresent"),
            PortSpec.targetOutput("Cart"),
            PortSpec.stringOutput("CartType"),
            PortSpec.numberOutput("Speed"),
            PortSpec.numberOutput("HasPassenger"),
            PortSpec.targetOutput("Passenger"),
            PortSpec.stringOutput("PassengerName"),
            PortSpec.stringOutput("PassengerType"),
            PortSpec.numberOutput("IsPlayer"),
            PortSpec.numberOutput("IsHostile"),
            PortSpec.vectorOutput("Velocity").asAdvanced(),
            PortSpec.numberOutput("FillRatio").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();
    private final RailLatchState latch = new RailLatchState();

    // Wired actuation state
    private boolean holdInput = false;
    private double throttleInput = 0.0;
    private int turnCommand = 0;
    private boolean ejectInput = false;
    private int ejectSide = 0;
    private boolean prevBoardInput = false;
    private boolean pendingBoardPulse = false;
    private boolean prevUncoupleInput = false;
    private boolean pendingUncouplePulse = false;
    private boolean prevClearLatch = false;
    private int holdTicks = ContactSensorLogic.DEFAULT_HOLD_TICKS;
    private boolean chunkUnloaded = false;

    public WiredBrassRailBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRED_BRASS_RAIL.get(), pos, state);
    }

    public boolean isTurnWired() {
        return inputConnections.containsKey("Turn") || constantOverrides.containsKey("Turn");
    }

    public RailShape resolveSwitchedRailShape(Direction forwardFacing) {
        String name = WiredRailLogic.resolveSwitchedShapeName(forwardFacing.getSerializedName(), turnCommand);
        try {
            return RailShape.valueOf(name);
        } catch (IllegalArgumentException ex) {
            return forwardFacing.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        }
    }

    /** Called strictly on {@code onMinecartPass} and active-cart ticks (0 idle TPS when empty). */
    public void handleMinecartPass(ServerLevel sl, BlockState state, AbstractMinecart cart) {
        String dim = sl.dimension().location().toString();
        Direction forward = state.getValue(WiredBrassRailBlock.FACING);

        // 1. Sample cart + passenger telemetry BEFORE actuation
        boolean hasContraption = false;
        Entity passenger = null;
        for (Entity p : cart.getPassengers()) {
            if (p instanceof AbstractContraptionEntity) {
                hasContraption = true;
            } else if (passenger == null) {
                passenger = p;
            }
        }
        String cartType = hasContraption
                ? "create:contraption"
                : BuiltInRegistries.ENTITY_TYPE.getKey(cart.getType()).toString();
        Vec3 vel = cart.getDeltaMovement();
        double speedBps = vel.length() * 20.0;
        double fillRatio = computeFillRatio(cart);

        TargetRef cartRef = TargetRef.ofEntity(cart.getUUID(), dim, cart.getName().getString());
        TargetRef passRef = passenger != null
                ? TargetRef.ofEntity(passenger.getUUID(), dim, passenger.getName().getString())
                : TargetRef.EMPTY;
        String passName = passenger != null ? passenger.getName().getString() : "";
        String passType = passenger != null
                ? BuiltInRegistries.ENTITY_TYPE.getKey(passenger.getType()).toString()
                : "";

        latch.recordCart(new CartTelemetry(
                cartRef, cartType, speedBps, new Vec3d(vel.x, vel.y, vel.z), fillRatio,
                passenger != null, passRef, passName, passType,
                passenger instanceof Player, passenger instanceof Enemy
        ), holdTicks);

        // 2. Actuate only when wired
        if (holdInput) {
            cart.setDeltaMovement(Vec3.ZERO);
            cart.setPos(worldPosition.getX() + 0.5, worldPosition.getY() + 0.0625, worldPosition.getZ() + 0.5);
            cart.hurtMarked = true;
        } else if (Math.abs(throttleInput) > WiredRailLogic.THROTTLE_DEADZONE) {
            Vec3d launch = WiredRailLogic.computeLaunchVelocity(forward.getStepX(), forward.getStepZ(), throttleInput);
            cart.setDeltaMovement(launch.x(), vel.y, launch.z());
            cart.hurtMarked = true;
        }

        if (ejectInput && passenger != null) {
            Vec3d off = WiredRailLogic.computeEjectOffset(forward.getStepX(), forward.getStepZ(), ejectSide);
            double tx = worldPosition.getX() + 0.5 + off.x();
            double ty = worldPosition.getY() + off.y();
            double tz = worldPosition.getZ() + 0.5 + off.z();
            BlockPos destBlock = BlockPos.containing(tx, ty, tz);
            passenger.stopRiding();
            if (!sl.getBlockState(destBlock).isSuffocating(sl, destBlock)) {
                passenger.teleportTo(tx, ty, tz);
            }
            sl.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.3f, 1.5f);
        }

        if (pendingBoardPulse) {
            pendingBoardPulse = false;
            if (!hasContraption && cart.getPassengers().isEmpty()) {
                AABB boardBox = new AABB(worldPosition).inflate(1.6, 1.0, 1.6);
                List<LivingEntity> nearby = sl.getEntitiesOfClass(LivingEntity.class, boardBox,
                        e -> e.isAlive() && !e.isPassenger() && !e.isSpectator()
                                && !(e instanceof Player p && p.isShiftKeyDown()));
                if (!nearby.isEmpty()) {
                    nearby.get(0).startRiding(cart);
                }
            }
        }

        if (pendingUncouplePulse) {
            pendingUncouplePulse = false;
            try {
                MinecartController ctrl = CapabilityMinecartController.getIfPresent(sl, cart.getUUID());
                if (ctrl != null) {
                    ctrl.decouple();
                    sl.playSound(null, worldPosition, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.45f, 1.25f);
                }
            } catch (Throwable ignored) {
                // Soft-compat guard
            }
        }

        pushOutputs(sl);
    }

    private static double computeFillRatio(AbstractMinecart cart) {
        if (!(cart instanceof Container container) || container.getContainerSize() <= 0) {
            return 0.0;
        }
        int slots = container.getContainerSize();
        double sum = 0.0;
        for (int i = 0; i < slots; i++) {
            ItemStack st = container.getItem(i);
            if (!st.isEmpty()) {
                sum += (double) st.getCount() / Math.max(1, st.getMaxStackSize());
            }
        }
        return Math.max(0.0, Math.min(1.0, sum / slots));
    }

    public boolean tickVacant(int deltaTicks) {
        boolean expired = latch.tickVacant(deltaTicks);
        if (level instanceof ServerLevel sl && expired) {
            pushOutputs(sl);
        }
        return latch.isOutputActive();
    }

    private void pushOutputs(ServerLevel sl) {
        if (writeOutputsFromLatch()) {
            setChanged();
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(addr);
        }
    }

    private boolean writeOutputsFromLatch() {
        boolean changed = false;
        changed |= setOut("CartPresent", WireValue.ofBoolean(latch.isOutputActive()));
        changed |= setOut("Cart", WireValue.ofTarget(latch.cart()));
        changed |= setOut("CartType", WireValue.ofString(latch.cartType()));
        changed |= setOut("Speed", WireValue.ofNumber(latch.speed()));
        changed |= setOut("HasPassenger", WireValue.ofBoolean(latch.hasPassenger()));
        changed |= setOut("Passenger", WireValue.ofTarget(latch.passenger()));
        changed |= setOut("PassengerName", WireValue.ofString(latch.passengerName()));
        changed |= setOut("PassengerType", WireValue.ofString(latch.passengerType()));
        changed |= setOut("IsPlayer", WireValue.ofBoolean(latch.isPlayer()));
        changed |= setOut("IsHostile", WireValue.ofBoolean(latch.isHostile()));
        changed |= setOut("Velocity", WireValue.ofVector(latch.velocity().x(), latch.velocity().y(), latch.velocity().z()));
        changed |= setOut("FillRatio", WireValue.ofNumber(latch.fillRatio()));
        return changed;
    }

    private boolean setOut(String portId, WireValue value) {
        WireValue prev = outputs.get(portId);
        if (Objects.equals(prev, value)) {
            return false;
        }
        outputs.put(portId, value);
        return true;
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
                LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
                LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                LevelWireGraphHost.get(sl).engine().unloadNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl && !chunkUnloaded) {
                LevelWireGraphHost.get(sl).engine().unregisterNode(NodeAddr.of(PosUtil.toGrid(worldPosition), 0));
            }
        }
        super.setRemoved();
    }

    @Override
    public void transform(BlockEntity be, StructureTransform transform) {
        if (transform == null) return;
        boolean changed = OffsetTransformUtil.transformConnectionMap(
                inputConnections,
                offset -> PosUtil.toGrid(transform.applyWithoutOffset(PosUtil.toBlock(offset))),
                vec -> {
                    Vec3 r = transform.applyWithoutOffsetUncentered(new Vec3(vec.x(), vec.y(), vec.z()));
                    return new Vec3d(r.x, r.y, r.z);
                }
        );
        if (changed) {
            setChanged();
            syncClient();
        }
    }

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() { return PORTS; }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) return v;
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) { return cachedInputs.get(inputPortId); }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) cachedInputs.remove(inputPortId);
        else cachedInputs.put(inputPortId, value);
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) { return constantOverrides.get(inputPortId); }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        if (level instanceof ServerLevel sl) {
            NodeAddr addr = NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(addr, this);
            LevelWireGraphHost.get(sl).engine().scheduleDirty(addr);
        }
        setChanged();
        syncClient();
    }

    @Override
    public boolean removeConnection(int slot, String inputPortId) {
        WireConnection rem = inputConnections.remove(inputPortId);
        cachedInputs.remove(inputPortId);
        if (rem != null) {
            setChanged();
            syncClient();
            return true;
        }
        return false;
    }

    @Override
    public void removeConnectionInternal(int slot, String inputPortId) {
        if (inputConnections.remove(inputPortId) != null) {
            cachedInputs.remove(inputPortId);
            setChanged();
            syncClient();
        }
    }

    @Override
    public boolean evaluate(WireEvaluationContext context) {
        boolean nextHold = context.getInput("Hold").asBoolean();
        throttleInput = WiredRailLogic.clampThrottle(context.getInput("Throttle").asNumber());
        int nextTurn = WiredRailLogic.parseTurnCommand(context.getInput("Turn").asNumber());
        ejectInput = context.getInput("Eject").asBoolean();
        ejectSide = WiredRailLogic.parseEjectSide(context.getInput("EjectSide").asNumber());
        holdTicks = ContactSensorLogic.clampHoldTicks(context.getInput("HoldTicks").asNumber());

        boolean boardHigh = context.getInput("Board").asBoolean();
        if (boardHigh && !prevBoardInput) {
            pendingBoardPulse = true;
        }
        prevBoardInput = boardHigh;

        boolean uncoupleHigh = context.getInput("Uncouple").asBoolean();
        if (uncoupleHigh && !prevUncoupleInput) {
            pendingUncouplePulse = true;
        }
        prevUncoupleInput = uncoupleHigh;

        boolean clearHigh = context.getInput("ClearLatch").asBoolean();
        if (clearHigh && !prevClearLatch) {
            latch.clearLatch();
        }
        prevClearLatch = clearHigh;

        boolean holdChanged = nextHold != holdInput;
        boolean turnChanged = nextTurn != turnCommand;
        holdInput = nextHold;
        turnCommand = nextTurn;

        if (level instanceof ServerLevel sl) {
            BlockState cur = getBlockState();
            BlockState updated = cur;
            if (holdChanged && cur.hasProperty(WiredBrassRailBlock.HOLDING)) {
                updated = updated.setValue(WiredBrassRailBlock.HOLDING, holdInput);
            }
            if ((turnChanged || isTurnWired()) && cur.hasProperty(WiredBrassRailBlock.SHAPE)) {
                RailShape targetShape = resolveSwitchedRailShape(cur.getValue(WiredBrassRailBlock.FACING));
                if (updated.getValue(WiredBrassRailBlock.SHAPE) != targetShape) {
                    updated = updated.setValue(WiredBrassRailBlock.SHAPE, targetShape);
                }
            }
            if (updated != cur) {
                sl.setBlock(worldPosition, updated, Block.UPDATE_ALL);
            }
            // If a cart is currently sitting parked on the rail and Hold dropped or Board/Uncouple/Eject fired, actuate immediately!
            if (holdChanged || ejectInput || pendingBoardPulse || pendingUncouplePulse) {
                AABB box = new AABB(worldPosition);
                List<AbstractMinecart> parked = sl.getEntitiesOfClass(AbstractMinecart.class, box,
                        c -> c.isAlive() && !c.isRemoved());
                if (!parked.isEmpty()) {
                    handleMinecartPass(sl, updated, parked.get(0));
                }
            }
        }
        return writeOutputsFromLatch();
    }

    @Override
    public String getInspectTitle(int slot) { return "Wired Brass Rail"; }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (holdInput) return "[HOLD]";
        return latch.isOutputActive() ? "[Cart]" : "[Redstone-Silent]";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Hold", holdInput);
        tag.putDouble("Throttle", throttleInput);
        tag.putInt("Turn", turnCommand);
        tag.putInt("HoldTicks", holdTicks);
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        if (!constantOverrides.isEmpty()) {
            tag.put("Constants", AbstractWireBlockEntity.writeValueMapTag(constantOverrides));
        }
        if (!cachedInputs.isEmpty()) {
            tag.put("CachedInputs", AbstractWireBlockEntity.writeValueMapTag(cachedInputs));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        holdInput = tag.getBoolean("Hold");
        throttleInput = WiredRailLogic.clampThrottle(tag.getDouble("Throttle"));
        turnCommand = WiredRailLogic.parseTurnCommand(tag.getInt("Turn"));
        holdTicks = tag.contains("HoldTicks")
                ? ContactSensorLogic.clampHoldTicks(tag.getInt("HoldTicks"))
                : ContactSensorLogic.DEFAULT_HOLD_TICKS;
        inputConnections.clear();
        constantOverrides.clear();
        cachedInputs.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
        AbstractWireBlockEntity.readValueMapTag(tag, "Constants", constantOverrides);
        AbstractWireBlockEntity.readValueMapTag(tag, "CachedInputs", cachedInputs);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (!inputConnections.isEmpty()) {
            tag.put("Connections", AbstractWireBlockEntity.writeConnectionsTag(inputConnections));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        inputConnections.clear();
        AbstractWireBlockEntity.readConnectionsTag(tag, "Connections", inputConnections);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider registries) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal("    Wired Brass Rail ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(holdInput ? "[MAG-HOLD]" : "(Redstone-Silent)")
                        .withStyle(holdInput ? ChatFormatting.YELLOW : ChatFormatting.DARK_GRAY)));
        if (latch.isOutputActive()) {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Cart: %s (%.1f m/s)", latch.cartType(), latch.speed()))
                    .withStyle(ChatFormatting.AQUA));
            if (latch.hasPassenger()) {
                tooltip.add(Component.literal("    Passenger: " + latch.passengerName())
                        .withStyle(ChatFormatting.GREEN));
            }
        } else {
            tooltip.add(Component.literal(String.format(Locale.ROOT,
                            "    Idle | Throttle: %.0f%% | Turn: %s",
                            throttleInput * 100.0, turnCommand < 0 ? "LEFT" : (turnCommand > 0 ? "RIGHT" : "STR")))
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }
}

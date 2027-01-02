package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.BlockKind;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.BlockProbe;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GlueKind;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GluePlan;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GridBox;
import com.exotria.createbrasswire.core.physics.ShipyardGlueLogic.GridPos;
import com.exotria.createbrasswire.core.port.NodeAddr;
import com.exotria.createbrasswire.core.port.OffsetTransformUtil;
import com.exotria.createbrasswire.core.port.PortDirection;
import com.exotria.createbrasswire.core.port.PortSpec;
import com.exotria.createbrasswire.core.port.WireConnection;
import com.exotria.createbrasswire.core.port.WireEvaluationContext;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pressurized fluid-tank {@code Wired Shipyard Glue Nozzle & Physics Assembler} block entity.
 *
 * <p>Holds {@code 2,000 mB} of raw {@code #c:slime} (Super Glue) or {@code #c:honey} (Honey Glue),
 * sprays Create {@link SuperGlueEntity} spans in either {@code Recursive Midair} (fenced inside a
 * Drydock Bounding Box) or {@code Box} mode with a comedic parabolic honey/slime squirt particle arc,
 * and degrades cleanly to {@code COMPAT_OFFLINE} for Aeronautics physics assembly when absent.
 */
public class WiredShipyardNozzleBlockEntity extends BlockEntity
        implements IWireNode, TransformableBlockEntity, IHaveGoggleInformation {

    private static final TagKey<Fluid> TAG_C_HONEY =
            TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "honey"));
    private static final TagKey<Fluid> TAG_C_SLIME =
            TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "slime"));
    private static final TagKey<Block> TAG_NON_STICK_PAD =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "non_stick_pad"));
    private static final TagKey<Block> TAG_UNMOVABLE =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "unmovable"));
    private static final TagKey<Block> TAG_RECURSIVE_DENY =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "recursive_glue_deny"));
    private static final TagKey<Block> TAG_C_RELOCATION_NOT_SUPPORTED =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "relocation_not_supported"));

    private static final List<PortSpec> PORTS = List.of(
            PortSpec.numberInput("Trigger", 0.0),
            PortSpec.numberInput("Mode", 0.0), // 0 = Recursive Midair, 1 = Box
            PortSpec.vectorInput("SeedPos"),
            PortSpec.vectorInput("CornerA"),
            PortSpec.vectorInput("CornerB"),
            PortSpec.numberInput("ClearGlue", 0.0).asAdvanced(),
            PortSpec.numberInput("ClipAtBounds", 0.0).asAdvanced(),
            PortSpec.numberInput("Assemble", 0.0).asAdvanced(),

            PortSpec.numberOutput("GluedBlocks"),
            PortSpec.numberOutput("FluidAmount"),
            PortSpec.numberOutput("FluidRatio"),
            PortSpec.numberOutput("Fault"),
            PortSpec.stringOutput("FaultReason"),
            PortSpec.stringOutput("GlueType").asAdvanced(),
            PortSpec.numberOutput("Cooldown").asAdvanced(),
            PortSpec.targetOutput("AssembledSubLevel").asAdvanced()
    );

    private final Map<String, WireConnection> inputConnections = new LinkedHashMap<>();
    private final Map<String, WireValue> cachedInputs = new LinkedHashMap<>();
    private final Map<String, WireValue> constantOverrides = new LinkedHashMap<>();
    private final Map<String, WireValue> outputs = new LinkedHashMap<>();

    private final FluidTank fluidTank = new FluidTank(ShipyardGlueLogic.DEFAULT_TANK_CAPACITY_MB, this::isValidGlueFluid) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            refreshFluidTelemetry();
        }
    };

    private boolean lastTriggerHigh = false;
    private boolean lastClearHigh = false;
    private boolean lastAssembleHigh = false;
    private int cooldownTicks = 0;

    private int gluedBlocks = 0;
    private boolean fault = false;
    private String faultReason = "";
    private TargetRef assembledSubLevel = TargetRef.EMPTY;
    private boolean wireRegistered = false;
    private boolean chunkUnloaded = false;

    public WiredShipyardNozzleBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRED_SHIPYARD_NOZZLE.get(), pos, state);
    }

    public IFluidHandler getFluidHandler() {
        return fluidTank;
    }

    private boolean isValidGlueFluid(FluidStack stack) {
        return !stack.isEmpty() && classifyFluidStack(stack) != GlueKind.NONE;
    }

    private GlueKind classifyFluidStack(FluidStack stack) {
        if (stack.isEmpty()) {
            return GlueKind.NONE;
        }
        Fluid fluid = stack.getFluid();
        boolean isHoney = fluid.defaultFluidState().is(TAG_C_HONEY);
        boolean isSlime = fluid.defaultFluidState().is(TAG_C_SLIME);
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        return ShipyardGlueLogic.classifyFluid(id != null ? id.toString() : "", isHoney, isSlime);
    }

    private void refreshFluidTelemetry() {
        if (level instanceof ServerLevel sl) {
            updateFluidOutputs(sl);
        }
    }

    public void tickServer() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (!wireRegistered) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            updateFluidOutputs(sl);
        }
        if (cooldownTicks > 0) {
            cooldownTicks--;
            if (cooldownTicks == 0 || (cooldownTicks % 10) == 0) {
                if (putOut("Cooldown", WireValue.ofNumber(cooldownTicks))) {
                    LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
                }
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level == null) {
            return;
        }
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            com.exotria.createbrasswire.client.render.ClientWireRegistry.register(level, worldPosition);
        } else if (level instanceof ServerLevel sl) {
            wireRegistered = true;
            LevelWireGraphHost.get(sl).engine().registerNodeWithGrace(nodeAddr(), this);
            updateFluidOutputs(sl);
        }
    }

    @Override
    public void onChunkUnloaded() {
        chunkUnloaded = true;
        if (level != null) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                com.exotria.createbrasswire.client.render.ClientWireRegistry.unregister(level, worldPosition);
            } else if (level instanceof ServerLevel sl) {
                wireRegistered = false;
                LevelWireGraphHost.get(sl).engine().unloadNode(nodeAddr());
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
                wireRegistered = false;
                LevelWireGraphHost.get(sl).engine().unregisterNode(nodeAddr());
            }
        }
        super.setRemoved();
    }

    private void syncClient() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private NodeAddr nodeAddr() {
        return NodeAddr.of(PosUtil.toGrid(worldPosition), 0);
    }

    // ---- IWireNode ----

    @Override
    public List<PortSpec> getPorts() {
        return PORTS;
    }

    @Override
    public WireValue getOutputValue(String outputPortId) {
        WireValue v = outputs.get(outputPortId);
        if (v != null) {
            return v;
        }
        PortSpec spec = findPort(outputPortId, PortDirection.OUTPUT);
        return spec != null ? spec.defaultValue() : WireValue.ZERO;
    }

    @Override
    public Map<String, WireConnection> getInputConnections() {
        return Collections.unmodifiableMap(inputConnections);
    }

    @Override
    public WireValue getCachedInputValue(String inputPortId) {
        return cachedInputs.get(inputPortId);
    }

    @Override
    public void setCachedInputValue(String inputPortId, WireValue value) {
        if (value == null) {
            cachedInputs.remove(inputPortId);
        } else {
            cachedInputs.put(inputPortId, value);
        }
    }

    @Override
    public WireValue getConstantOverride(String inputPortId) {
        return constantOverrides.get(inputPortId);
    }

    @Override
    public void setConnection(int slot, String inputPortId, WireConnection connection) {
        if (connection == null) {
            inputConnections.remove(inputPortId);
            cachedInputs.remove(inputPortId);
        } else {
            inputConnections.put(inputPortId, connection);
        }
        if (level instanceof ServerLevel sl) {
            NodeAddr addr = nodeAddr();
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
    public boolean evaluate(WireEvaluationContext ctx) {
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        boolean trigHigh = ctx.getInput("Trigger").asBoolean();
        boolean clearHigh = ctx.getInput("ClearGlue").asBoolean();
        boolean assembleHigh = ctx.getInput("Assemble").asBoolean();

        boolean risingTrig = trigHigh && !lastTriggerHigh;
        boolean risingClear = clearHigh && !lastClearHigh;
        boolean risingAssemble = assembleHigh && !lastAssembleHigh;
        lastTriggerHigh = trigHigh;
        lastClearHigh = clearHigh;
        lastAssembleHigh = assembleHigh;

        boolean changed = false;
        if (risingClear) {
            executeClearGlue(sl, ctx);
            changed = true;
        } else if (risingTrig) {
            executeGluePulse(sl, ctx);
            changed = true;
        } else if (risingAssemble) {
            executeAssemblePulse(sl, ctx);
            changed = true;
        }

        if (updateAllOutputs()) {
            changed = true;
        }
        return changed;
    }

    @Override
    public String getInspectTitle(int slot) {
        return "Wired Shipyard Glue Nozzle";
    }

    @Override
    public String getExtraStatusBadge(int slot) {
        if (fault && !faultReason.isEmpty()) {
            return "[FAULT:" + faultReason + "]";
        }
        return String.format(Locale.ROOT, "[%d mB]", fluidTank.getFluidAmount());
    }

    private BlockPos resolveSeedPos(WireEvaluationContext ctx) {
        Vec3d v = ctx.getInput("SeedPos").asVector();
        if (v.lengthSquared() < 1e-6) {
            Direction facing = getBlockState().getValue(WiredShipyardNozzleBlock.FACING);
            return worldPosition.relative(facing, 4);
        }
        return BlockPos.containing(v.x(), v.y(), v.z());
    }

    private GridBox resolveBounds(BlockPos seedPos, WireEvaluationContext ctx) {
        Vec3d a = ctx.getInput("CornerA").asVector();
        Vec3d b = ctx.getInput("CornerB").asVector();
        if (a.lengthSquared() < 1e-6 && b.lengthSquared() < 1e-6) {
            return new GridBox(
                    seedPos.getX() - 4, seedPos.getY() - 4, seedPos.getZ() - 4,
                    seedPos.getX() + 4, seedPos.getY() + 4, seedPos.getZ() + 4
            );
        }
        BlockPos pa = BlockPos.containing(a.x(), a.y(), a.z());
        BlockPos pb = BlockPos.containing(b.x(), b.y(), b.z());
        return GridBox.ofCorners(
                new GridPos(pa.getX(), pa.getY(), pa.getZ()),
                new GridPos(pb.getX(), pb.getY(), pb.getZ())
        );
    }

    private void executeClearGlue(ServerLevel sl, WireEvaluationContext ctx) {
        if (!BrasswireConfig.SERVER.enableWiredShipyardAssembler.get()) {
            recordFault("DISABLED");
            return;
        }
        BlockPos seed = resolveSeedPos(ctx);
        GridBox box = resolveBounds(seed, ctx);
        if (box.maxSpan() > BrasswireConfig.SERVER.maxShipyardSpan.get()) {
            recordFault("EXCEEDS_SPAN_LIMIT");
            return;
        }
        AABB aabb = new AABB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
        List<SuperGlueEntity> existing = SuperGlueEntity.collectCropped(sl, aabb);
        for (SuperGlueEntity entity : existing) {
            entity.discard();
        }
        gluedBlocks = 0;
        fault = false;
        faultReason = "";
        sl.playSound(null, worldPosition, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.7f, 1.3f);
        setChanged();
    }

    private void executeGluePulse(ServerLevel sl, WireEvaluationContext ctx) {
        if (!BrasswireConfig.SERVER.enableWiredShipyardAssembler.get()) {
            recordFault("DISABLED");
            return;
        }
        if (cooldownTicks > 0) {
            recordFault("COOLDOWN");
            return;
        }

        FluidStack tankStack = fluidTank.getFluid();
        GlueKind glueKind = classifyFluidStack(tankStack);
        if (glueKind == GlueKind.NONE || tankStack.isEmpty()) {
            recordFault("NO_GLUE_FLUID");
            return;
        }

        BlockPos seed = resolveSeedPos(ctx);
        double distSq = worldPosition.distSqr(seed);
        if (distSq > ShipyardGlueLogic.DEFAULT_MAX_TARGET_RANGE * ShipyardGlueLogic.DEFAULT_MAX_TARGET_RANGE) {
            recordFault("RANGE_EXCEEDED");
            return;
        }

        GridBox bounds = resolveBounds(seed, ctx);
        int maxSpan = BrasswireConfig.SERVER.maxShipyardSpan.get();
        int maxBlocks = BrasswireConfig.SERVER.maxRecursiveGlueBlocks.get();
        int mbPerBlock = BrasswireConfig.SERVER.glueMbPerBlock.get();
        boolean enableRecursive = BrasswireConfig.SERVER.enableRecursiveGlue.get();
        boolean boxMode = Math.round(ctx.getInput("Mode").asNumber()) >= 1;
        boolean clipAtBounds = ctx.getInput("ClipAtBounds").asBoolean();

        AABB scanAabb = new AABB(
                bounds.minX() - 1, bounds.minY() - 1, bounds.minZ() - 1,
                bounds.maxX() + 2, bounds.maxY() + 2, bounds.maxZ() + 2
        );
        List<SuperGlueEntity> existingGlue = SuperGlueEntity.collectCropped(sl, scanAabb);
        AtomicBoolean hitUnloaded = new AtomicBoolean(false);

        BlockProbe worldProbe = new BlockProbe() {
            @Override
            public BlockKind classify(GridPos p) {
                BlockPos bp = new BlockPos(p.x(), p.y(), p.z());
                if (!sl.isLoaded(bp)) {
                    hitUnloaded.set(true);
                    return BlockKind.UNMOVABLE;
                }
                BlockState bs = sl.getBlockState(bp);
                if (bs.isAir() || (!bs.getFluidState().isEmpty() && bs.canBeReplaced())) {
                    return BlockKind.AIR_OR_FLUID;
                }
                if (bp.equals(worldPosition) || bs.is(TAG_NON_STICK_PAD)) {
                    return BlockKind.NON_STICK_PAD;
                }
                if (bs.is(TAG_UNMOVABLE) || bs.is(TAG_RECURSIVE_DENY) || bs.is(TAG_C_RELOCATION_NOT_SUPPORTED)) {
                    return BlockKind.UNMOVABLE;
                }
                return BlockKind.SOLID;
            }

            @Override
            public boolean isAlreadyGlued(GridPos p) {
                BlockPos bp = new BlockPos(p.x(), p.y(), p.z());
                for (SuperGlueEntity g : existingGlue) {
                    if (g.contains(bp)) {
                        return true;
                    }
                }
                return false;
            }
        };

        GluePlan plan = boxMode
                ? ShipyardGlueLogic.planBoxGlue(bounds, maxSpan, maxBlocks, mbPerBlock, tankStack.getAmount(), worldProbe)
                : ShipyardGlueLogic.planRecursiveGlue(
                        new GridPos(seed.getX(), seed.getY(), seed.getZ()),
                        bounds,
                        enableRecursive,
                        clipAtBounds,
                        maxSpan,
                        maxBlocks,
                        mbPerBlock,
                        tankStack.getAmount(),
                        worldProbe
                );

        if (!plan.ok()) {
            recordFault(hitUnloaded.get() ? "UNLOADED_CHUNK" : plan.faultReason());
            return;
        }

        if (plan.fluidCostMb() > 0) {
            FluidStack drained = fluidTank.drain(plan.fluidCostMb(), IFluidHandler.FluidAction.EXECUTE);
            if (drained.getAmount() < plan.fluidCostMb()) {
                recordFault("LOW_GLUE_FLUID");
                return;
            }
        }

        if (boxMode) {
            BlockPos minP = new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ());
            BlockPos maxP = new BlockPos(bounds.maxX(), bounds.maxY(), bounds.maxZ());
            SuperGlueEntity glue = new SuperGlueEntity(sl, SuperGlueEntity.span(minP, maxP));
            sl.addFreshEntity(glue);
            glue.playPlaceSound();
            glue.spawnParticles();
        } else {
            stampConnectedRuns(sl, plan.blocks());
        }

        spawnComedicSquirtVisual(sl, seed, glueKind);

        gluedBlocks = plan.blocks().size();
        fault = false;
        faultReason = "";
        cooldownTicks = BrasswireConfig.SERVER.shipyardAssembleCooldownTicks.get();
        setChanged();
    }

    private static void stampConnectedRuns(ServerLevel sl, List<GridPos> blocks) {
        if (blocks.isEmpty()) {
            return;
        }
        Set<GridPos> remaining = new HashSet<>(blocks);
        List<GridPos> sorted = blocks.stream()
                .sorted(Comparator.comparingInt(GridPos::y)
                        .thenComparingInt(GridPos::z)
                        .thenComparingInt(GridPos::x))
                .toList();

        SuperGlueEntity last = null;
        for (GridPos p : sorted) {
            if (!remaining.remove(p)) {
                continue;
            }
            int endX = p.x();
            while (remaining.remove(new GridPos(endX + 1, p.y(), p.z()))) {
                endX++;
            }
            BlockPos a = new BlockPos(p.x(), p.y(), p.z());
            BlockPos b = new BlockPos(endX, p.y(), p.z());
            SuperGlueEntity glue = new SuperGlueEntity(sl, SuperGlueEntity.span(a, b));
            sl.addFreshEntity(glue);
            last = glue;
        }
        if (last != null) {
            last.playPlaceSound();
            last.spawnParticles();
        }
    }

    private void spawnComedicSquirtVisual(ServerLevel sl, BlockPos targetPos, GlueKind kind) {
        Direction facing = getBlockState().getValue(WiredShipyardNozzleBlock.FACING);
        Vec3d tip = new Vec3d(
                worldPosition.getX() + 0.5 + facing.getStepX() * 0.55,
                worldPosition.getY() + 0.5 + facing.getStepY() * 0.55,
                worldPosition.getZ() + 0.5 + facing.getStepZ() * 0.55
        );
        Vec3d dest = new Vec3d(targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5);
        List<Vec3d> arc = ShipyardGlueLogic.computeSquirtArc(tip, dest, 12);

        if (kind == GlueKind.HONEY_GLUE) {
            sl.playSound(null, worldPosition, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.BLOCKS, 0.9f, 0.72f);
            sl.playSound(null, targetPos, SoundEvents.SLIME_SQUISH, SoundSource.BLOCKS, 0.85f, 0.80f);
            for (Vec3d pt : arc) {
                sl.sendParticles(ParticleTypes.FALLING_HONEY, pt.x(), pt.y(), pt.z(), 3, 0.08, 0.08, 0.08, 0.02);
            }
            sl.sendParticles(ParticleTypes.LANDING_HONEY, dest.x(), dest.y() + 0.2, dest.z(), 18, 0.65, 0.45, 0.65, 0.04);
        } else {
            sl.playSound(null, worldPosition, SoundEvents.SLIME_SQUISH, SoundSource.BLOCKS, 0.85f, 0.90f);
            sl.playSound(null, targetPos, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.8f, 1.05f);
            for (Vec3d pt : arc) {
                sl.sendParticles(ParticleTypes.ITEM_SLIME, pt.x(), pt.y(), pt.z(), 2, 0.07, 0.07, 0.07, 0.02);
            }
            sl.sendParticles(ParticleTypes.ITEM_SLIME, dest.x(), dest.y() + 0.2, dest.z(), 14, 0.55, 0.40, 0.55, 0.05);
        }
    }

    private void executeAssemblePulse(ServerLevel sl, WireEvaluationContext ctx) {
        if (!BrasswireConfig.SERVER.enableWiredShipyardAssembler.get()) {
            recordFault("DISABLED");
            return;
        }
        if (cooldownTicks > 0) {
            recordFault("COOLDOWN");
            return;
        }
        boolean hasAero = ModList.get().isLoaded("aeronautics") || ModList.get().isLoaded("simulated");
        if (!hasAero) {
            assembledSubLevel = TargetRef.EMPTY;
            recordFault("COMPAT_OFFLINE");
            return;
        }
        BlockPos seed = resolveSeedPos(ctx);
        int nearby = com.exotria.createbrasswire.compat.sable.SableHelper.countNearbySublevels(sl, seed, 64.0);
        if (nearby >= BrasswireConfig.SERVER.maxNearbySublevels.get()) {
            recordFault("SUBLEVEL_CAP");
            return;
        }
        assembledSubLevel = TargetRef.EMPTY;
        recordFault("COMPAT_OFFLINE");
    }

    private void recordFault(String reason) {
        fault = true;
        faultReason = reason;
        setChanged();
    }

    private void updateFluidOutputs(ServerLevel sl) {
        if (updateAllOutputs()) {
            LevelWireGraphHost.get(sl).engine().notifyOutputsChanged(nodeAddr());
        }
    }

    private boolean updateAllOutputs() {
        FluidStack fs = fluidTank.getFluid();
        double ratio = fluidTank.getCapacity() > 0 ? (double) fs.getAmount() / (double) fluidTank.getCapacity() : 0.0;
        GlueKind kind = classifyFluidStack(fs);

        boolean changed = false;
        changed |= putOut("GluedBlocks", WireValue.ofNumber(gluedBlocks));
        changed |= putOut("FluidAmount", WireValue.ofNumber(fs.getAmount()));
        changed |= putOut("FluidRatio", WireValue.ofNumber(ratio));
        changed |= putOut("Fault", WireValue.ofNumber(fault ? 1.0 : 0.0));
        changed |= putOut("FaultReason", WireValue.ofString(faultReason));
        changed |= putOut("GlueType", WireValue.ofString(kind.id));
        changed |= putOut("Cooldown", WireValue.ofNumber(cooldownTicks));
        changed |= putOut("AssembledSubLevel", WireValue.ofTarget(assembledSubLevel));
        return changed;
    }

    private boolean putOut(String name, WireValue next) {
        WireValue prev = outputs.put(name, next);
        return !Objects.equals(prev, next);
    }

    @Override
    public void transform(BlockEntity blockEntity, StructureTransform transform) {
        if (transform == null) {
            return;
        }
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

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        FluidStack fs = fluidTank.getFluid();
        GlueKind kind = classifyFluidStack(fs);
        tooltip.add(Component.literal("    Wired Shipyard Glue Nozzle").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT,
                "    Tank: %d / %d mB (%s)", fs.getAmount(), fluidTank.getCapacity(), kind.id))
                .withStyle(ChatFormatting.AQUA));
        if (fault && !faultReason.isEmpty()) {
            tooltip.add(Component.literal("    Fault: " + faultReason).withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(Component.literal("    Last Glued: " + gluedBlocks + " blocks")
                    .withStyle(ChatFormatting.GREEN));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag tankTag = new CompoundTag();
        fluidTank.writeToNBT(registries, tankTag);
        tag.put("FluidTank", tankTag);
        tag.putInt("GluedBlocks", gluedBlocks);
        tag.putBoolean("Fault", fault);
        tag.putString("FaultReason", faultReason);
        tag.putInt("CooldownTicks", cooldownTicks);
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
        if (tag.contains("FluidTank", Tag.TAG_COMPOUND)) {
            fluidTank.readFromNBT(registries, tag.getCompound("FluidTank"));
        }
        gluedBlocks = tag.getInt("GluedBlocks");
        fault = tag.getBoolean("Fault");
        faultReason = tag.getString("FaultReason");
        cooldownTicks = tag.getInt("CooldownTicks");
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
}

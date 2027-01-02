package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;

/**
 * 3x3 compact surface circuit block hosting up to 9 independent chips of any mix of
 * {@link ChipSlotKind#GATE}, {@link ChipSlotKind#CONSTANT}, {@link ChipSlotKind#BUTTON},
 * {@link ChipSlotKind#INDICATOR}, {@link ChipSlotKind#LABEL_PLATE}, and
 * {@link ChipSlotKind#REDSTONE_BRIDGE} on a single block face.
 *
 * <p>Only 12 BlockStates exist (FACE x FACING); per-slot occupancy and per-function/per-state
 * textures are rendered via NeoForge {@code ModelData} + {@code ChipGridBakedModel}.
 */
public class WireGateBlock extends AbstractWireBlock {

    public WireGateBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireGateBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!(level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe)) {
            return InteractionResult.PASS;
        }
        int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
        if (!boardBe.isSlotOccupied(slot)) {
            return InteractionResult.PASS;
        }
        ChipSlotKind kind = boardBe.getSlot(slot).getKind();
        switch (kind) {
            case GATE -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openGatePicker(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case CONSTANT -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openConstantValue(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case BUTTON -> {
                boolean openConfig = player.isShiftKeyDown();
                if (openConfig && boardBe.getSlot(slot).getModule() instanceof com.exotria.createbrasswire.content.gate.module.ButtonSlotModule btn) {
                    var mods = btn.getHardwareModifiers();
                    boolean closingOpenGuard = mods.safetyGuard() && btn.isGuardOpen();
                    boolean togglingKey = mods.keyedLock()
                            && com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt.isHoldingMatchingKey(player, mods);
                    if (closingOpenGuard || togglingKey) {
                        openConfig = false;
                    }
                }
                if (openConfig) {
                    if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                        ClientScreenOpener.openButtonConfig(pos, slot);
                    }
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
                return boardBe.activateSlotModule(slot, player);
            }
            case MICRO_SLIDER, MICRO_LEVER, MICRO_ROTARY, TERMINAL_POST -> {
                return boardBe.activateSlotModule(slot, player);
            }
            case KEYPAD -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openKeypad(pos, slot, player.isShiftKeyDown());
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case INDICATOR, MINI_DIGITS, MICRO_DIAL, MICRO_BARGRAPH, MICRO_SCOPE -> {
                return InteractionResult.PASS;
            }
            case ANNUNCIATOR_LAMP, ANNUNCIATOR_CHIME -> {
                return boardBe.activateSlotModule(slot, player);
            }
            case LABEL_PLATE -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openLabelPlateConfig(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case REDSTONE_BRIDGE -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openRedstoneBridge(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case FX_EMITTER -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openFxEmitter(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case SABLE_VEHICLE_SENSOR -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openVehicleSensor(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case POD_CONTROLLER -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openPodController(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case PACKAGER_ROUTER, SCHEMATICANNON_CONTROLLER, FILTER_COUPLER -> {
                return boardBe.activateSlotModule(slot, player);
            }
            case MANIFEST_CHIP -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openManifestChip(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case BLOCK_READER, GPS_COMPASS, WIRELESS_TRANSCEIVER, BREACH_DETECTOR, ZONE_CENSUS -> {
                return boardBe.activateSlotModule(slot, player);
            }
            case CAM_SEQUENCER -> {
                if (player.getMainHandItem().getItem() instanceof com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem) {
                    return boardBe.activateSlotModule(slot, player);
                }
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openCamSequencer(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case CURVE_LUT -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openCurveLut(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case SPLINE_TRACK -> {
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openSplineTrack(pos, slot);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case BLACK_BOX_LOGGER -> {
                if (!level.isClientSide
                        && player instanceof net.minecraft.server.level.ServerPlayer sp
                        && boardBe.getSlot(slot).getModule() instanceof com.exotria.createbrasswire.content.gate.module.BlackBoxLoggerSlotModule logger) {
                    int n = com.exotria.createbrasswire.core.log.BlackBoxLogic.MAX_AUTO_WATCH_CHANNELS;
                    java.util.List<String> labels = new java.util.ArrayList<>(n);
                    byte[] sevs = new byte[n];
                    for (int i = 0; i < n; i++) {
                        labels.add(logger.getWatchLabel(i));
                        sevs[i] = logger.getWatchSeverity(i);
                    }
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                            sp,
                            new com.exotria.createbrasswire.network.BlackBoxOpenPayload(
                                    pos,
                                    slot,
                                    boardBe.getSlot(slot).getLabel(),
                                    logger.getCapacity(),
                                    logger.isAutoWatchEnabled(),
                                    labels,
                                    sevs,
                                    logger.getBuffer()
                            )
                    );
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            case MEMORY_BANK -> {
                if (!level.isClientSide
                        && player instanceof net.minecraft.server.level.ServerPlayer sp
                        && boardBe.getSlot(slot).getModule() instanceof com.exotria.createbrasswire.content.gate.module.MemoryBankSlotModule mem) {
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                            sp,
                            new com.exotria.createbrasswire.network.MemoryBankOpenPayload(
                                    pos,
                                    slot,
                                    boardBe.getSlot(slot).getLabel(),
                                    mem.getCapacity(),
                                    mem.isReadOnly(),
                                    mem.formatTableText()
                            )
                    );
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult onToolgunConfigure(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!(level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe)) {
            return InteractionResult.PASS;
        }
        int slot = resolveHitSlot(state, level, pos, hitResult.getLocation());
        if (!boardBe.isSlotOccupied(slot)) {
            return InteractionResult.PASS;
        }
        if (boardBe.isAnalogControlSlot(slot)) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                ClientScreenOpener.openAnalogControlConfig(pos, slot);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        ChipSlotKind kind = boardBe.getSlot(slot).getKind();
        if (kind == ChipSlotKind.BUTTON) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                ClientScreenOpener.openButtonConfig(pos, slot);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (kind == ChipSlotKind.KEYPAD) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                ClientScreenOpener.openKeypad(pos, slot, true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (kind == ChipSlotKind.TERMINAL_POST) {
            return InteractionResult.PASS;
        }
        return onNodeActivated(state, level, pos, player, hitResult);
    }

    // ---- Redstone hooks (active only when the 3x3 board contains at least one REDSTONE_BRIDGE slot) ----

    @Override
    protected void neighborChanged(
            BlockState state,
            Level level,
            BlockPos pos,
            Block neighborBlock,
            BlockPos neighborPos,
            boolean movedByPiston
    ) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide
                && level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe
                && boardBe.hasAnyRedstoneBridge()) {
            boardBe.pollRedstoneInput();
        }
    }

    @Override
    protected void onRemove(
            BlockState state,
            Level level,
            BlockPos pos,
            BlockState newState,
            boolean movedByPiston
    ) {
        boolean removingBlock = !state.is(newState.getBlock()) && !level.isClientSide;
        boolean hadBridge = false;
        if (removingBlock && level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe) {
            hadBridge = boardBe.hasAnyRedstoneBridge();
            boardBe.dropExtraSlotContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (hadBridge) {
            level.updateNeighborsAt(pos, this);
            for (Direction dir : Direction.values()) {
                level.updateNeighborsAt(pos.relative(dir), this);
            }
        }
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction direction) {
        if (level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe) {
            if (!boardBe.hasAnyRedstoneBridge()) {
                return false;
            }
            if (direction == null) {
                return true;
            }
            return boardBe.canConnectRedstoneOnSide(state, direction);
        }
        return false;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe && boardBe.hasAnyRedstoneBridge()) {
            return boardBe.getEmittedSignal(state, direction);
        }
        return 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (level.getBlockEntity(pos) instanceof WireGateBlockEntity boardBe && boardBe.hasAnyRedstoneBridge()) {
            return boardBe.getEmittedDirectSignal(state, direction);
        }
        return 0;
    }
}

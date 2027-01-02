package com.exotria.createbrasswire.content.base;

import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Custom {@link BlockItem} for all 3x3 surface-mounted Brasswire chips.
 *
 * <p>Handles two placement flows seamlessly:
 * <ol>
 *     <li>Clicking an existing compatible chip block OR clicking the supporting surface behind an empty
 *         cell of an existing compatible chip block inserts a new chip directly into the aimed empty 3x3 cell.</li>
 *     <li>Clicking an empty surface places a fresh block and initializes ONLY the exact 3x3 cell the player aimed at.</li>
 * </ol>
 */
public class ChipBlockItem extends BlockItem {

    @Nullable
    private final ChipSlotKind circuitKind;

    public ChipBlockItem(Block block, Properties properties) {
        this(block, properties, null);
    }

    public ChipBlockItem(Block block, Properties properties, @Nullable ChipSlotKind circuitKind) {
        super(block, properties);
        this.circuitKind = circuitKind;
    }

    @Nullable
    public ChipSlotKind getCircuitKind() {
        return circuitKind;
    }

    @Override
    public String getDescriptionId() {
        if (circuitKind != null) {
            return switch (circuitKind) {
                case GATE -> "block.create_brasswire.wire_gate";
                case CONSTANT -> "block.create_brasswire.constant_value";
                case BUTTON -> "block.create_brasswire.wire_button";
                case INDICATOR -> "block.create_brasswire.wire_indicator";
                case LABEL_PLATE -> "item.create_brasswire.chip_label_plate";
                case REDSTONE_BRIDGE -> "block.create_brasswire.redstone_bridge";
                case FX_EMITTER -> "block.create_brasswire.fx_emitter";
                case SABLE_VEHICLE_SENSOR -> "block.create_brasswire.sable_vehicle_sensor";
                case BLACK_BOX_LOGGER -> "item.create_brasswire.black_box_logger";
                case MICRO_SLIDER -> "item.create_brasswire.micro_slider";
                case MICRO_LEVER -> "item.create_brasswire.micro_lever";
                case MICRO_ROTARY -> "item.create_brasswire.micro_rotary";
                case TERMINAL_POST -> "item.create_brasswire.terminal_post";
                case KEYPAD -> "item.create_brasswire.keypad";
                case MINI_DIGITS -> "item.create_brasswire.mini_digits";
                case MICRO_DIAL -> "item.create_brasswire.micro_dial";
                case MICRO_BARGRAPH -> "item.create_brasswire.micro_bargraph";
                case MICRO_SCOPE -> "item.create_brasswire.micro_scope";
                case ANNUNCIATOR_LAMP -> "item.create_brasswire.annunciator_lamp";
                case ANNUNCIATOR_CHIME -> "item.create_brasswire.annunciator_chime";
                case POD_CONTROLLER -> "item.create_brasswire.pod_controller";
                case PACKAGER_ROUTER -> "item.create_brasswire.packager_router";
                case SCHEMATICANNON_CONTROLLER -> "item.create_brasswire.schematicannon_controller";
                case MANIFEST_CHIP -> "item.create_brasswire.manifest_chip";
                case BLOCK_READER -> "item.create_brasswire.block_reader";
                case CAM_SEQUENCER -> "item.create_brasswire.cam_sequencer";
                case CURVE_LUT -> "item.create_brasswire.curve_lut";
                case FILTER_COUPLER -> "item.create_brasswire.filter_coupler";
                case SPLINE_TRACK -> "item.create_brasswire.spline_track";
                case CHRONOMETER -> "item.create_brasswire.chronometer";
                case WEATHER_SENSOR -> "item.create_brasswire.weather_sensor";
                case ACCELEROMETER -> "item.create_brasswire.accelerometer";
                case TARGET_INSPECT -> "item.create_brasswire.target_inspect";
                case RESONANCE_TAG -> "item.create_brasswire.resonance_tag";
                case TAG_SENSOR -> "item.create_brasswire.tag_sensor";
                case GPS_COMPASS -> "item.create_brasswire.gps_compass";
                case WIRELESS_TRANSCEIVER -> "item.create_brasswire.wireless_transceiver";
                case BREACH_DETECTOR -> "item.create_brasswire.breach_detector";
                case ZONE_CENSUS -> "item.create_brasswire.zone_census";
                case SUBLEVEL_PROXIMITY -> "item.create_brasswire.sublevel_proximity";
                case ULTRASONIC_RANGEFINDER -> "item.create_brasswire.ultrasonic_rangefinder";
                case APPLY_FORCE -> "item.create_brasswire.apply_force";
                case APPLY_ANG_FORCE -> "item.create_brasswire.apply_ang_force";
                case KEEP_UPRIGHT -> "item.create_brasswire.keep_upright";
                case SABLE_DIRECTORY -> "item.create_brasswire.sable_directory";
                case MEMORY_BANK -> "item.create_brasswire.memory_bank";
                case BATCH_READER -> "item.create_brasswire.batch_reader";
                case ACTION_BROADCASTER -> "item.create_brasswire.action_broadcaster";
                case BRASS_IC -> "item.create_brasswire.brass_ic";
            };
        }
        return super.getDescriptionId();
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        com.exotria.createbrasswire.content.tool.SavedChipData saved =
                stack.get(com.exotria.createbrasswire.registry.ModDataComponents.SAVED_CHIP_CONFIG.get());
        if (saved != null && !saved.isEmpty()) {
            String summary = !saved.label().isEmpty()
                    ? saved.label()
                    : com.exotria.createbrasswire.core.tool.ChipCatalog.getOrDefault(saved.entryId()).displayName();
            tooltipComponents.add(Component.translatable("tooltip.create_brasswire.chip_saved_config", summary)
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
            if (saved.configTag().contains("LogCount")) {
                int logCount = saved.configTag().getInt("LogCount");
                if (logCount > 0) {
                    boolean hasCrit = saved.configTag().getBoolean("HasCrit");
                    tooltipComponents.add(Component.translatable(
                                    "tooltip.create_brasswire.black_box_saved_logs", logCount)
                            .withStyle(hasCrit ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.AQUA));
                }
            }
        }
        BrasswireItemDocs.appendItemTooltip(this, tooltipComponents);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockPos clickedPos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        ItemStack stack = context.getItemInHand();

        // Case 1: Clicked directly onto an existing compatible chip block
        if (tryAddChipIntoExisting(level, clickedPos, null, context.getClickLocation(), stack, player)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // Case 2: Clicked onto a supporting block face whose adjacent blockspace already holds a compatible chip block
        BlockPos adjacentPos = clickedPos.relative(clickedFace);
        if (tryAddChipIntoExisting(level, adjacentPos, clickedFace, context.getClickLocation(), stack, player)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // Case 3: Place brand-new block and initialize only the clicked 3x3 cell
        return super.useOn(context);
    }

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        boolean placed = super.placeBlock(context, state);
        if (placed && !context.getLevel().isClientSide) {
            BlockPos pos = context.getClickedPos();
            if (context.getLevel().getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
                int slot = ChipGridGeometry.getEmptyPlacementSlot(
                        state.getValue(AbstractWireBlock.FACE),
                        state.getValue(AbstractWireBlock.FACING),
                        0,
                        pos,
                        context.getClickLocation()
                );
                if (slot < 0) {
                    slot = 4;
                }
                if (be instanceof WireGateBlockEntity gateBe && circuitKind != null) {
                    gateBe.initSingleSlot(slot, circuitKind);
                } else {
                    be.initInitialSlot(slot, context.getItemInHand());
                }
                com.exotria.createbrasswire.content.tool.SavedChipData saved =
                        context.getItemInHand().get(com.exotria.createbrasswire.registry.ModDataComponents.SAVED_CHIP_CONFIG.get());
                if (saved != null && !saved.isEmpty()) {
                    be.applySavedChipData(slot, saved);
                }
            }
        }
        return placed;
    }

    private boolean tryAddChipIntoExisting(
            Level level,
            BlockPos targetPos,
            @Nullable Direction requiredClickedFace,
            net.minecraft.world.phys.Vec3 clickLocation,
            ItemStack stack,
            @Nullable Player player
    ) {
        if (player != null && player.isShiftKeyDown()) {
            return false;
        }
        BlockState existingState = level.getBlockState(targetPos);
        if (!isCompatibleBlock(existingState)) {
            return false;
        }
        if (requiredClickedFace != null && !ChipGridGeometry.matchesClickedSurface(existingState, requiredClickedFace)) {
            return false;
        }
        if (!(level.getBlockEntity(targetPos) instanceof AbstractWireBlockEntity be)) {
            return false;
        }
        int emptySlot = ChipGridGeometry.getEmptyPlacementSlot(
                existingState.getValue(AbstractWireBlock.FACE),
                existingState.getValue(AbstractWireBlock.FACING),
                be.getOccupiedMask(),
                targetPos,
                clickLocation
        );
        if (emptySlot < 0) {
            return false;
        }
        if (!level.isClientSide) {
            boolean added;
            if (be instanceof WireGateBlockEntity gateBe && circuitKind != null) {
                added = gateBe.addChipSlot(emptySlot, circuitKind);
            } else {
                added = be.addChipSlot(emptySlot, stack);
            }
            if (!added) {
                return false;
            }
            com.exotria.createbrasswire.content.tool.SavedChipData saved =
                    stack.get(com.exotria.createbrasswire.registry.ModDataComponents.SAVED_CHIP_CONFIG.get());
            if (saved != null && !saved.isEmpty()) {
                be.applySavedChipData(emptySlot, saved);
            }
            if (player == null || !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            level.playSound(null, targetPos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.85f, 1.15f);
        }
        return true;
    }

    private boolean isCompatibleBlock(BlockState existingState) {
        if (circuitKind != null) {
            return existingState.getBlock() instanceof WireGateBlock;
        }
        return existingState.is(this.getBlock());
    }
}

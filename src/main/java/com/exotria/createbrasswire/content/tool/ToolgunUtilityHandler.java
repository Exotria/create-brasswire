package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.api.BrasswireCapabilities;
import com.exotria.createbrasswire.api.IToolgunLinkable;
import com.exotria.createbrasswire.api.IWireNode;
import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.io.ConstantValueBlockEntity;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.core.tool.MassInspectionMath;
import com.exotria.createbrasswire.core.tool.ToolgunRulerMath;
import com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.network.MassInspectorOverlayPayload;
import com.exotria.createbrasswire.network.OpenLabelEditorPayload;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.exotria.createbrasswire.registry.ModDataComponents;
import com.exotria.createbrasswire.world.PosUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Server-authoritative dispatcher for all 5 sub-tools inside {@code ToolgunMode.UTILITY}:
 * <ol>
 *     <li><b>Circuit Duplicator ({@link ToolgunUtilitySubMode#DUPLICATOR}):</b> Copy &amp; paste entire
 *         3x3 {@link WireGateBlock} faces with internal jumpers, consuming required Tier 1/2/3 Blank Chips
 *         atomically from the Toolgun magazine first, then main inventory.</li>
 *     <li><b>Label Tool ({@link ToolgunUtilitySubMode#LABEL_TOOL}):</b> Stamp a fresh 3x3 Label Plate
 *         (1 Tier 1 Blank Chip) onto an empty cell/surface, or open {@code LabelPlateScreen} /
 *         {@code QuickLabelScreen} on any occupied Brasswire chip.</li>
 *     <li><b>Measuring Stick / Ruler ({@link ToolgunUtilitySubMode#RULER}):</b> Pin Points A &amp; B for
 *         exact distance, {@code (dX, dY, dZ)} delta, and Pitch/Yaw; {@code Shift + Left-click} a
 *         Constant Value chip to paste all three readouts directly.</li>
 *     <li><b>Mass Center / Total Mass Inspector ({@link ToolgunUtilitySubMode#MASS_INSPECTOR}):</b>
 *         Inspect Sable sublevels (or main-world blocks) for Center of Mass, total mass, and principal
 *         inertia, projecting a timed 3D X-ray RGB CoM crosshair onto the player's HUD.</li>
 *     <li><b>Entity / Seat / Sublevel Linker ({@link ToolgunUtilitySubMode#LINKER}):</b> Capture an
 *         entity, Create Seat, Sable sublevel, or block as a {@link TargetRef} and bind it onto any
 *         {@link IToolgunLinkable} Brasswire block (Constant Value, FX Emitter, Pod Controller, etc.).</li>
 * </ol>
 */
public final class ToolgunUtilityHandler {

    private ToolgunUtilityHandler() {}

    public static InteractionResult handleUseOn(ItemStack tool, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        ToolgunUtilitySubMode sub = WiringToolItem.getSettings(tool).utilitySubMode();
        if (sub == ToolgunUtilitySubMode.TRACE) {
            BlockPos pos = context.getClickedPos();
            if (level.isClientSide && net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
                IWireNode cap = BrasswireCapabilities.resolveAnySide(level, pos, context.getClickedFace());
                if (cap != null) {
                    int slot = cap.resolveHitSlot(level.getBlockState(pos), level, pos, context.getClickLocation());
                    if (cap.isSlotOccupied(slot)) {
                        com.exotria.createbrasswire.client.ClientScreenOpener.openTraceFlowchart(pos, slot);
                    }
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            // Always suppress native foreign GUIs cleanly in Utility mode
            return InteractionResult.SUCCESS;
        }
        InteractionResult res = switch (sub) {
            case TRACE, TIDY, CONCEAL -> InteractionResult.CONSUME;
            case COPY_PASTE -> handlePasteChipConfig(tool, context);
            case DUPLICATOR -> handleDuplicatorPaste(tool, context);
            case LABEL_TOOL -> handleLabelToolUseOn(tool, context);
            case RULER -> handleRulerPinPoint(tool, context);
            case MASS_INSPECTOR -> handleMassInspect(context);
            case LINKER -> handleLinkerUseOn(tool, context);
        };
        syncPlayerInventory(player);
        return res;
    }

    public static void handleCopyChipConfig(ServerPlayer player, BlockPos pos, int slot) {
        ItemStack tool = WiringToolItem.findHeldTool(player);
        if (tool.isEmpty() || !player.level().isLoaded(pos)) {
            return;
        }
        double reach = WiringToolItem.getEffectiveReach(tool);
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > (reach + 1.5) * (reach + 1.5)) {
            return;
        }
        if (!(player.level().getBlockEntity(pos) instanceof AbstractWireBlockEntity be) || !be.isSlotOccupied(slot)) {
            return;
        }
        SavedChipData copied = be.createCopyableChipData(slot);
        if (copied != null) {
            tool.set(ModDataComponents.COPIED_CHIP_CONFIG.get(), copied);
            player.level().playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
                    SoundSource.PLAYERS, 0.55f, 1.3f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.config_copied", be.getInspectTitle(slot)), true);
            syncPlayerInventory(player);
        }
    }

    private static InteractionResult handlePasteChipConfig(ItemStack tool, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be)) {
            return InteractionResult.CONSUME;
        }
        int slot = AbstractWireBlock.resolveHitSlot(level.getBlockState(pos), level, pos, context.getClickLocation());
        if (!be.isSlotOccupied(slot)) {
            return InteractionResult.CONSUME;
        }
        SavedChipData copied = tool.get(ModDataComponents.COPIED_CHIP_CONFIG.get());
        if (copied == null || copied.isEmpty()) {
            if (player != null) {
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.config_none_copied"), true);
            }
        } else if (be.applyCopiedChipData(slot, copied)) {
            level.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.65f, 1.35f);
            if (player != null) {
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.config_pasted", be.getInspectTitle(slot)), true);
            }
        } else {
            level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.4f, 0.7f);
            if (player != null) {
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.config_incompatible"), true);
            }
        }
        return InteractionResult.CONSUME;
    }

    /** Plain Right-click in air clears active transient utility states (Ruler / Linked Target). */
    public static boolean handleUseInAir(Level level, Player player, ItemStack tool) {
        ToolgunUtilitySubMode sub = WiringToolItem.getSettings(tool).utilitySubMode();
        if (sub == ToolgunUtilitySubMode.RULER && tool.has(ModDataComponents.RULER_STATE.get())) {
            if (!level.isClientSide) {
                tool.remove(ModDataComponents.RULER_STATE.get());
                level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                        SoundSource.PLAYERS, 0.35f, 0.85f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.ruler_cleared"), true);
                syncPlayerInventory(player);
            }
            return true;
        }
        if (sub == ToolgunUtilitySubMode.LINKER && tool.has(ModDataComponents.LINKED_TARGET.get())) {
            if (!level.isClientSide) {
                tool.remove(ModDataComponents.LINKED_TARGET.get());
                level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                        SoundSource.PLAYERS, 0.35f, 0.85f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.linker_cleared"), true);
                syncPlayerInventory(player);
            }
            return true;
        }
        return false;
    }

    // =========================================================================
    // 1. CIRCUIT DUPLICATOR
    // =========================================================================

    public static void handleCopyBoard(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        ItemStack tool = WiringToolItem.findHeldTool(player);
        if (tool.isEmpty() || !level.isLoaded(pos) || !withinReach(level, player, pos)) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof WireGateBlockEntity gateBe)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.duplicator_not_board"), true);
            return;
        }
        CircuitBlueprintData blueprint = gateBe.exportBoardBlueprint();
        if (blueprint.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.duplicator_empty_board"), true);
            return;
        }
        tool.set(ModDataComponents.COPIED_CIRCUIT_BOARD.get(), blueprint);
        level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
                SoundSource.PLAYERS, 0.6f, 1.25f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.duplicator_copied",
                blueprint.slotCount(),
                blueprint.formatCostCompact(),
                blueprint.jumperCount()), true);
        syncPlayerInventory(player);
    }

    private static InteractionResult handleDuplicatorPaste(ItemStack tool, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.CONSUME;
        }
        CircuitBlueprintData blueprint = tool.get(ModDataComponents.COPIED_CIRCUIT_BOARD.get());
        if (blueprint == null || blueprint.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.duplicator_none_copied"), true);
            return InteractionResult.CONSUME;
        }

        BlockPlaceContext placeCtx = new BlockPlaceContext(context);
        BlockPos placePos = placeCtx.getClickedPos();
        if (!level.mayInteract(player, placePos) || !level.getBlockState(placePos).canBeReplaced(placeCtx)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.placer_no_space"), true);
            return InteractionResult.CONSUME;
        }

        BlockState placeState = ModBlocks.WIRE_GATE.get().getStateForPlacement(placeCtx);
        if (placeState == null) {
            return InteractionResult.CONSUME;
        }

        // Verify all required Tier 1 / 2 / 3 Blank Chips upfront (atomic transaction)
        if (!player.getAbilities().instabuild) {
            for (ChipTier tier : ChipTier.values()) {
                int needed = blueprint.countFor(tier);
                if (needed > 0 && ToolgunMagazine.getTotalAvailableCount(player, tool, tier) < needed) {
                    level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                            SoundSource.PLAYERS, 0.45f, 0.65f);
                    player.displayClientMessage(Component.translatable(
                            "message.create_brasswire.duplicator_missing_chips",
                            needed,
                            Component.translatable(tier.itemTranslationKey())), true);
                    return InteractionResult.CONSUME;
                }
            }
        }

        // Consume chips atomically, tracking consumed counts for safe rollback if setBlock is vetoed
        int[] consumed = new int[ChipTier.values().length];
        if (!player.getAbilities().instabuild) {
            for (ChipTier tier : ChipTier.values()) {
                int needed = blueprint.countFor(tier);
                for (int i = 0; i < needed; i++) {
                    if (!ToolgunMagazine.consumeBlankChip(player, tool, tier)) {
                        refundConsumedChips(player, tool, consumed);
                        return InteractionResult.CONSUME;
                    }
                    consumed[tier.ordinal()]++;
                }
            }
        }

        if (!level.setBlock(placePos, placeState, Block.UPDATE_ALL_IMMEDIATE)) {
            refundConsumedChips(player, tool, consumed);
            return InteractionResult.CONSUME;
        }

        if (level.getBlockEntity(placePos) instanceof WireGateBlockEntity gateBe) {
            gateBe.importBoardBlueprint(blueprint.boardTagCopy());
        }

        level.playSound(null, placePos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.9f, 1.15f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.duplicator_pasted",
                blueprint.slotCount(),
                blueprint.jumperCount()), true);
        return InteractionResult.CONSUME;
    }

    private static void refundConsumedChips(Player player, ItemStack tool, int[] consumed) {
        if (player.getAbilities().instabuild) {
            return;
        }
        for (ChipTier tier : ChipTier.values()) {
            int count = consumed[tier.ordinal()];
            for (int i = 0; i < count; i++) {
                ToolgunMagazine.reclaimBlankChip(player, tool, tier);
            }
        }
    }

    // =========================================================================
    // 2. LABEL TOOL
    // =========================================================================

    private static InteractionResult handleLabelToolUseOn(ItemStack tool, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResult.CONSUME;
        }

        BlockPos clickedPos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        Vec3 clickLoc = context.getClickLocation();

        // A. Clicking an existing Brasswire block -> edit occupied chip label OR stamp a new Label Plate in an empty cell
        if (level.getBlockEntity(clickedPos) instanceof AbstractWireBlockEntity be) {
            BlockState state = level.getBlockState(clickedPos);
            int hitSlot = AbstractWireBlock.resolveHitSlot(state, level, clickedPos, clickLoc);
            if (be.isSlotOccupied(hitSlot)) {
                boolean isPlate = (be instanceof WireGateBlockEntity gbe)
                        && gbe.getSlot(hitSlot).getKind() == ChipSlotKind.LABEL_PLATE;
                PacketDistributor.sendToPlayer(sp, new OpenLabelEditorPayload(
                        clickedPos, hitSlot, isPlate, be.getSlotCustomLabel(hitSlot), be.getInspectTitle(hitSlot)));
                return InteractionResult.CONSUME;
            }
            if (be instanceof WireGateBlockEntity gateBe && level.mayInteract(player, clickedPos)) {
                int emptySlot = ChipGridGeometry.getEmptyPlacementSlot(
                        state.getValue(AbstractWireBlock.FACE),
                        state.getValue(AbstractWireBlock.FACING),
                        gateBe.getOccupiedMask(),
                        clickedPos,
                        clickLoc
                );
                if (emptySlot >= 0) {
                    return stampLabelPlateIntoExisting(level, sp, tool, gateBe, clickedPos, emptySlot);
                }
            }
            return InteractionResult.CONSUME;
        }

        // B. Adjacent WireGateBlock sitting on the clicked face -> stamp into empty 3x3 cell
        BlockPos adjacentPos = clickedPos.relative(clickedFace);
        if (level.isLoaded(adjacentPos) && level.mayInteract(player, adjacentPos)) {
            BlockState adjState = level.getBlockState(adjacentPos);
            if (adjState.getBlock() instanceof WireGateBlock
                    && ChipGridGeometry.matchesClickedSurface(adjState, clickedFace)
                    && level.getBlockEntity(adjacentPos) instanceof WireGateBlockEntity adjGateBe) {
                int emptySlot = ChipGridGeometry.getEmptyPlacementSlot(
                        adjState.getValue(AbstractWireBlock.FACE),
                        adjState.getValue(AbstractWireBlock.FACING),
                        adjGateBe.getOccupiedMask(),
                        adjacentPos,
                        clickLoc
                );
                if (emptySlot >= 0) {
                    return stampLabelPlateIntoExisting(level, sp, tool, adjGateBe, adjacentPos, emptySlot);
                }
            }
        }

        // C. Fresh surface -> place a WireGateBlock with a Label Plate (1 Tier 1 Blank Chip) and open LabelPlateScreen
        BlockPlaceContext placeCtx = new BlockPlaceContext(context);
        BlockPos placePos = placeCtx.getClickedPos();
        if (!level.mayInteract(player, placePos) || !level.getBlockState(placePos).canBeReplaced(placeCtx)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.placer_no_space"), true);
            return InteractionResult.CONSUME;
        }
        BlockState placeState = ModBlocks.WIRE_GATE.get().getStateForPlacement(placeCtx);
        if (placeState == null) {
            return InteractionResult.CONSUME;
        }
        if (!ToolgunMagazine.consumeBlankChip(player, tool, ChipTier.TIER_1)) {
            level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.45f, 0.65f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.placer_no_substrate",
                    Component.translatable(ChipTier.TIER_1.itemTranslationKey())), true);
            return InteractionResult.CONSUME;
        }
        if (!level.setBlock(placePos, placeState, Block.UPDATE_ALL_IMMEDIATE)) {
            if (!player.getAbilities().instabuild) {
                ToolgunMagazine.reclaimBlankChip(player, tool, ChipTier.TIER_1);
            }
            return InteractionResult.CONSUME;
        }
        int placedSlot = 4;
        if (level.getBlockEntity(placePos) instanceof WireGateBlockEntity gateBe) {
            int computed = ChipGridGeometry.getEmptyPlacementSlot(
                    placeState.getValue(AbstractWireBlock.FACE),
                    placeState.getValue(AbstractWireBlock.FACING),
                    0,
                    placePos,
                    clickLoc
            );
            placedSlot = computed >= 0 ? computed : 4;
            gateBe.initSingleSlot(placedSlot, ChipSlotKind.LABEL_PLATE);
        }
        level.playSound(null, placePos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.8f, 1.25f);
        PacketDistributor.sendToPlayer(sp, new OpenLabelEditorPayload(placePos, placedSlot, true, "", "Label Plate"));
        return InteractionResult.CONSUME;
    }

    private static InteractionResult stampLabelPlateIntoExisting(
            Level level,
            ServerPlayer player,
            ItemStack tool,
            WireGateBlockEntity gateBe,
            BlockPos pos,
            int slot
    ) {
        if (!ToolgunMagazine.consumeBlankChip(player, tool, ChipTier.TIER_1)) {
            level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.45f, 0.65f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.placer_no_substrate",
                    Component.translatable(ChipTier.TIER_1.itemTranslationKey())), true);
            return InteractionResult.CONSUME;
        }
        if (!gateBe.addChipSlot(slot, ChipSlotKind.LABEL_PLATE)) {
            if (!player.getAbilities().instabuild) {
                ToolgunMagazine.reclaimBlankChip(player, tool, ChipTier.TIER_1);
            }
            return InteractionResult.CONSUME;
        }
        level.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.8f, 1.25f);
        PacketDistributor.sendToPlayer(player, new OpenLabelEditorPayload(pos, slot, true, "", "Label Plate"));
        return InteractionResult.CONSUME;
    }

    public static void handleSetQuickLabel(ServerPlayer player, BlockPos pos, int slot, String label) {
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos) || !withinReach(level, player, pos)) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) || !be.isSlotOccupied(slot)) {
            return;
        }
        be.setSlotCustomLabel(slot, label);
        level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
                SoundSource.BLOCKS, 0.45f, 1.35f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.quick_label_saved",
                label == null || label.isBlank() ? "<cleared>" : label.trim()), true);
    }

    // =========================================================================
    // 3. MEASURING STICK / RULER
    // =========================================================================

    private static InteractionResult handleRulerPinPoint(ItemStack tool, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.CONSUME;
        }
        Vec3 worldHit = SableHelper.projectToGlobal(level, context.getClickLocation());
        Vec3d pt = new Vec3d(worldHit.x, worldHit.y, worldHit.z);
        String dimId = level.dimension().location().toString();

        RulerMeasureData cur = tool.get(ModDataComponents.RULER_STATE.get());
        if (cur == null || !cur.hasPointA() || cur.hasPointB() || !dimId.equals(cur.dimensionId())) {
            tool.set(ModDataComponents.RULER_STATE.get(), RulerMeasureData.ofPointA(pt, dimId));
            level.playSound(null, context.getClickedPos(), SoundEvents.NOTE_BLOCK_PLING.value(),
                    SoundSource.PLAYERS, 0.45f, 1.2f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.ruler_point_a",
                    String.format(Locale.ROOT, "%.2f", pt.x()),
                    String.format(Locale.ROOT, "%.2f", pt.y()),
                    String.format(Locale.ROOT, "%.2f", pt.z())), true);
        } else {
            RulerMeasureData next = cur.withPointB(pt);
            tool.set(ModDataComponents.RULER_STATE.get(), next);
            ToolgunRulerMath.Measurement m = next.computeMeasurement();
            level.playSound(null, context.getClickedPos(), SoundEvents.NOTE_BLOCK_PLING.value(),
                    SoundSource.PLAYERS, 0.55f, 1.6f);
            String summary = ToolgunRulerMath.formatCompact(m);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.ruler_measured", summary), true);
            player.sendSystemMessage(Component.translatable(
                    "message.create_brasswire.ruler_measured_chat", summary).withStyle(ChatFormatting.AQUA));
        }
        return InteractionResult.CONSUME;
    }

    public static void handleApplyRulerToConstant(ServerPlayer player, BlockPos pos, int slot) {
        ServerLevel level = player.serverLevel();
        ItemStack tool = WiringToolItem.findHeldTool(player);
        if (tool.isEmpty() || !level.isLoaded(pos) || !withinReach(level, player, pos)) {
            return;
        }
        RulerMeasureData ruler = tool.get(ModDataComponents.RULER_STATE.get());
        if (ruler == null || !ruler.hasCompleteMeasurement()) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.ruler_incomplete"), true);
            return;
        }
        ToolgunRulerMath.Measurement m = ruler.computeMeasurement();
        boolean applied = false;
        if (level.getBlockEntity(pos) instanceof WireGateBlockEntity gateBe) {
            applied = gateBe.applyRulerToConstantSlot(slot, m);
        } else if (level.getBlockEntity(pos) instanceof ConstantValueBlockEntity constBe) {
            constBe.applyRulerMeasurement(m);
            applied = true;
        }
        if (applied) {
            level.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.65f, 1.4f);
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.ruler_pasted", ToolgunRulerMath.formatCompact(m)), true);
        } else {
            player.displayClientMessage(Component.translatable("message.create_brasswire.ruler_target_constant"), true);
        }
    }

    // =========================================================================
    // 4. MASS CENTER / TOTAL MASS INSPECTOR
    // =========================================================================

    private static InteractionResult handleMassInspect(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResult.CONSUME;
        }

        BlockPos pos = context.getClickedPos();
        SubLevelAccess access = SableHelper.getContaining(level, pos);

        if (access != null && access.boundingBox() != null) {
            BoundingBox3dc bb = access.boundingBox();
            int minX = (int) Math.floor(bb.minX());
            int minY = (int) Math.floor(bb.minY());
            int minZ = (int) Math.floor(bb.minZ());
            int maxX = (int) Math.ceil(bb.maxX()) - 1;
            int maxY = (int) Math.ceil(bb.maxY()) - 1;
            int maxZ = (int) Math.ceil(bb.maxZ()) - 1;

            long dx = Math.max(1L, (long) maxX - minX + 1L);
            long dy = Math.max(1L, (long) maxY - minY + 1L);
            long dz = Math.max(1L, (long) maxZ - minZ + 1L);
            long boxVolume = dx * dy * dz;

            MassInspectionMath.MassEstimate est;
            Vec3d boundsSize = new Vec3d(Math.max(1.0, bb.width()), Math.max(1.0, bb.height()), Math.max(1.0, bb.length()));

            if (boxVolume > 0 && boxVolume <= MassInspectionMath.MAX_SAMPLED_BLOCKS) {
                List<MassInspectionMath.BlockSample> samples = new ArrayList<>((int) Math.min(boxVolume, 512));
                BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            cursor.set(x, y, z);
                            if (!level.isLoaded(cursor)) continue;
                            BlockState bs = level.getBlockState(cursor);
                            if (bs.isAir()) continue;
                            double massKg = MassInspectionMath.estimateBlockMassKg(bs.getDestroySpeed(level, cursor));
                            samples.add(new MassInspectionMath.BlockSample(
                                    new Vec3d(x + 0.5, y + 0.5, z + 0.5), massKg));
                        }
                    }
                }
                est = samples.isEmpty()
                        ? MassInspectionMath.fromBoundsFallback(
                                new Vec3d((bb.minX() + bb.maxX()) * 0.5, (bb.minY() + bb.maxY()) * 0.5, (bb.minZ() + bb.maxZ()) * 0.5),
                                boundsSize, 850.0)
                        : MassInspectionMath.fromSamples(samples, boundsSize);
            } else {
                var c = bb.center();
                est = MassInspectionMath.fromBoundsFallback(new Vec3d(c.x, c.y, c.z), boundsSize, 850.0);
            }

            Vec3 localCom = new Vec3(est.centerOfMassLocal().x(), est.centerOfMassLocal().y(), est.centerOfMassLocal().z());
            Vec3 worldCom = SableHelper.projectToGlobal(level, localCom);
            Vec3 wMin = SableHelper.projectToGlobal(level, new Vec3(bb.minX(), bb.minY(), bb.minZ()));
            Vec3 wMax = SableHelper.projectToGlobal(level, new Vec3(bb.maxX(), bb.maxY(), bb.maxZ()));
            Vec3d minCorner = new Vec3d(Math.min(wMin.x, wMax.x), Math.min(wMin.y, wMax.y), Math.min(wMin.z, wMax.z));
            Vec3d maxCorner = new Vec3d(Math.max(wMin.x, wMax.x), Math.max(wMin.y, wMax.y), Math.max(wMin.z, wMax.z));

            String subName = (access.getName() != null && !access.getName().isBlank())
                    ? access.getName()
                    : "Sublevel " + access.getUniqueId().toString().substring(0, 6);

            PacketDistributor.sendToPlayer(sp, new MassInspectorOverlayPayload(
                    new Vec3d(worldCom.x, worldCom.y, worldCom.z),
                    minCorner,
                    maxCorner,
                    subName,
                    est.blockCount(),
                    est.totalMassKg(),
                    true
            ));
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55f, 1.25f);
            String summary = est.formatSummary();
            player.displayClientMessage(Component.translatable(
                    "message.create_brasswire.mass_inspected", subName, summary), true);
            player.sendSystemMessage(Component.translatable(
                    "message.create_brasswire.mass_inspected_chat", subName, summary).withStyle(ChatFormatting.GOLD));
            return InteractionResult.CONSUME;
        }

        // Main-world fallback: measure clicked block and display 3D RGB crosshair cleanly
        BlockState state = level.getBlockState(pos);
        double massKg = MassInspectionMath.estimateBlockMassKg(state.getDestroySpeed(level, pos));
        Vec3 center = Vec3.atCenterOf(pos);
        String name = state.getBlock().getName().getString();
        PacketDistributor.sendToPlayer(sp, new MassInspectorOverlayPayload(
                new Vec3d(center.x, center.y, center.z),
                new Vec3d(pos.getX(), pos.getY(), pos.getZ()),
                new Vec3d(pos.getX() + 1.0, pos.getY() + 1.0, pos.getZ() + 1.0),
                name,
                1,
                massKg,
                false
        ));
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.4f, 0.95f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.mass_world_block",
                name,
                String.format(Locale.ROOT, "%.2ft", massKg / 1000.0)), true);
        return InteractionResult.CONSUME;
    }

    // =========================================================================
    // 5. ENTITY / SEAT / SUBLEVEL LINKER
    // =========================================================================

    private static InteractionResult handleLinkerUseOn(ItemStack tool, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.CONSUME;
        }
        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);

        // A. Clicking an IToolgunLinkable Brasswire block -> bind the stored TargetRef into it!
        if (level.getBlockEntity(pos) instanceof IToolgunLinkable linkable) {
            int slot = (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity)
                    ? AbstractWireBlock.resolveHitSlot(state, level, pos, context.getClickLocation())
                    : 0;
            LinkedTargetData stored = tool.get(ModDataComponents.LINKED_TARGET.get());
            if (stored == null || !stored.isValid()) {
                player.displayClientMessage(Component.translatable("message.create_brasswire.linker_none_selected"), true);
                return InteractionResult.CONSUME;
            }
            if (linkable.onToolgunLink(level, pos, slot, stored.target(), player)) {
                level.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.7f, 1.35f);
                String targetName = (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity wbe)
                        ? wbe.getInspectTitle(slot)
                        : state.getBlock().getName().getString();
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.linker_bound",
                        stored.target().formatCompact(),
                        targetName), true);
                return InteractionResult.CONSUME;
            }
        }

        // B. Otherwise capture target: Create Seat -> Sable Sublevel -> World Block
        String dimId = level.dimension().location().toString();
        TargetRef captured;
        if (state.getBlock() instanceof SeatBlock) {
            BlockPos anchorPos = com.exotria.createbrasswire.content.seat.PodSeatManager.resolvePrimarySeatPos(level, pos);
            String seatLabel = "Seat (" + anchorPos.getX() + "," + anchorPos.getY() + "," + anchorPos.getZ() + ")";
            captured = TargetRef.ofBlock(PosUtil.toGrid(anchorPos), dimId, seatLabel);
        } else {
            SubLevelAccess sub = SableHelper.getContaining(level, pos);
            if (sub != null) {
                String subName = (sub.getName() != null && !sub.getName().isBlank())
                        ? sub.getName()
                        : "Sublevel " + sub.getUniqueId().toString().substring(0, 6);
                captured = TargetRef.ofSublevel(sub.getUniqueId(), dimId, subName);
            } else {
                String blockName = state.getBlock().getName().getString();
                captured = TargetRef.ofBlock(PosUtil.toGrid(pos), dimId, blockName);
            }
        }

        tool.set(ModDataComponents.LINKED_TARGET.get(), LinkedTargetData.of(captured));
        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.5f, 1.45f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.linker_captured", captured.formatCompact()), true);
        return InteractionResult.CONSUME;
    }

    public static void handleLinkEntity(ServerPlayer player, int entityId) {
        ServerLevel level = player.serverLevel();
        ItemStack tool = WiringToolItem.findHeldTool(player);
        if (tool.isEmpty()) {
            return;
        }
        Entity entity = level.getEntity(entityId);
        if (entity == null || !entity.isAlive()) {
            return;
        }
        double maxReach = WiringToolItem.getEffectiveReach(tool);
        if (SableHelper.distanceSquared(level, player.getEyePosition(), entity.position()) > (maxReach + 2.0) * (maxReach + 2.0)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.too_far"), true);
            return;
        }
        captureEntityTarget(level, player, tool, entity);
    }

    /** Server-authoritative install/remove for the Tier 3 Precision Lens upgrade. */
    public static void handleTogglePrecisionLens(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        ItemStack tool = WiringToolItem.findHeldTool(player);
        if (tool.isEmpty()) {
            return;
        }
        boolean installed = WiringToolItem.hasPrecisionLens(tool);
        if (installed) {
            tool.remove(ModDataComponents.PRECISION_LENS_INSTALLED.get());
            WiringToolSettings cur = WiringToolItem.getSettings(tool);
            if (cur.screenView().requiresPrecisionLens()) {
                tool.set(ModDataComponents.TOOL_SETTINGS.get(), cur.withScreenPrefs(
                        cur.screenView().resolveAvailable(false),
                        cur.magazineBarGraph(),
                        cur.xrayConcealedWires(),
                        cur.telemetryDisplayStyle()));
            }
            if (!player.getAbilities().instabuild) {
                ItemStack refunded = new ItemStack(com.exotria.createbrasswire.registry.ModItems.PRECISION_LENS.get());
                if (!player.getInventory().add(refunded)) {
                    player.drop(refunded, false);
                }
            }
            level.playSound(null, player.blockPosition(), SoundEvents.COPPER_BREAK, SoundSource.PLAYERS, 0.55f, 1.3f);
            player.displayClientMessage(Component.translatable("message.create_brasswire.lens_removed"), true);
            syncPlayerInventory(player);
            return;
        }

        boolean consumed = player.getAbilities().instabuild;
        if (!consumed) {
            var lensItem = com.exotria.createbrasswire.registry.ModItems.PRECISION_LENS.get();
            for (int i = 0; i < player.getInventory().items.size(); i++) {
                ItemStack inv = player.getInventory().items.get(i);
                if (!inv.isEmpty() && inv.is(lensItem)) {
                    inv.shrink(1);
                    if (inv.isEmpty()) {
                        player.getInventory().items.set(i, ItemStack.EMPTY);
                    }
                    consumed = true;
                    break;
                }
            }
            if (!consumed) {
                ItemStack off = player.getOffhandItem();
                if (!off.isEmpty() && off.is(lensItem)) {
                    off.shrink(1);
                    consumed = true;
                }
            }
        }
        if (!consumed) {
            level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.45f, 0.65f);
            player.displayClientMessage(Component.translatable("message.create_brasswire.lens_missing"), true);
            return;
        }

        tool.set(ModDataComponents.PRECISION_LENS_INSTALLED.get(), Boolean.TRUE);
        level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.7f, 1.45f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.lens_installed"), true);
        syncPlayerInventory(player);
    }

    public static void captureEntityTarget(Level level, Player player, ItemStack tool, Entity entity) {
        if (level.isClientSide || entity == null) {
            return;
        }
        String dimId = level.dimension().location().toString();
        String label = entity.getDisplayName().getString();
        TargetRef ref = TargetRef.ofEntity(entity.getUUID(), dimId, label);
        tool.set(ModDataComponents.LINKED_TARGET.get(), LinkedTargetData.of(ref));
        level.playSound(null, entity.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(),
                SoundSource.PLAYERS, 0.5f, 1.55f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.linker_captured", ref.formatCompact()), true);
        syncPlayerInventory(player);
    }

    private static boolean withinReach(ServerLevel level, ServerPlayer player, BlockPos pos) {
        ItemStack tool = WiringToolItem.findHeldTool(player);
        double maxReach = WiringToolItem.getEffectiveReach(tool);
        if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(pos))
                > (maxReach + 2.0) * (maxReach + 2.0)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.too_far"), true);
            return false;
        }
        return true;
    }

    private static void syncPlayerInventory(Player player) {
        if (player instanceof ServerPlayer sp) {
            sp.inventoryMenu.broadcastChanges();
        }
    }
}

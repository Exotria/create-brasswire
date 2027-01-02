package com.exotria.createbrasswire.content.tool;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.AbstractWireBlockEntity;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.gate.WireGateBlock;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.content.screen.WireScreenBlockEntity;
import com.exotria.createbrasswire.core.tool.ChipCatalog;
import com.exotria.createbrasswire.core.tool.ChipCatalogEntry;
import com.exotria.createbrasswire.core.tool.ChipTier;
import com.exotria.createbrasswire.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Server-authoritative handler for the Brass Toolgun's {@code Chip Placer} mode:
 * <ul>
 *     <li><b>Plain Right-click:</b> Flashes and places the active {@link ChipCatalogEntry} onto an
 *         existing compatible 3x3 face or a fresh block, drawing 1 Blank Chip of the required
 *         {@link ChipTier} from the Toolgun's internal magazine first, then player inventory.</li>
 *     <li><b>{@code Shift + Left-click}:</b> Smart Reclaim vs. Preserve — stateless/default chips
 *         auto-reclaim straight back into Blank Chips in the Toolgun magazine; configured/stateful
 *         chips drop with their {@link SavedChipData} intact.</li>
 * </ul>
 */
public final class ChipPlacerHandler {

    private ChipPlacerHandler() {}

    public static InteractionResult handlePlace(ItemStack tool, UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            // Suppress foreign block GUIs and let server authorize placement & magazine consumption
            return InteractionResult.SUCCESS;
        }

        WiringToolSettings settings = WiringToolItem.getSettings(tool);
        ChipCatalogEntry entry = ChipCatalog.getOrDefault(settings.selectedChipId());
        if (entry.creativeOnly() && !player.getAbilities().instabuild && !player.hasPermissions(2)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.creative_only_chip"), true);
            return InteractionResult.CONSUME;
        }
        Block targetBlock = resolveTargetBlock(entry);
        if (targetBlock == null) {
            return InteractionResult.CONSUME;
        }

        BlockPos clickedPos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        Vec3 clickLoc = context.getClickLocation();

        // 1. Try inserting into the clicked 3x3 block directly
        if (tryFlashIntoExisting(level, player, tool, entry, targetBlock, clickedPos, null, clickLoc)) {
            syncPlayerInventory(player);
            return InteractionResult.CONSUME;
        }

        // 2. Try inserting into an existing compatible 3x3 block sitting on the clicked face
        BlockPos adjacentPos = clickedPos.relative(clickedFace);
        if (tryFlashIntoExisting(level, player, tool, entry, targetBlock, adjacentPos, clickedFace, clickLoc)) {
            syncPlayerInventory(player);
            return InteractionResult.CONSUME;
        }

        // 3. Place a fresh 3x3 block on the clicked surface and flash the aimed cell
        BlockPlaceContext placeCtx = new BlockPlaceContext(context);
        BlockPos placePos = placeCtx.getClickedPos();
        if (!level.mayInteract(player, placePos) || !level.getBlockState(placePos).canBeReplaced(placeCtx)) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.placer_no_space"), true);
            return InteractionResult.CONSUME;
        }

        BlockState placeState = targetBlock.getStateForPlacement(placeCtx);
        if (placeState == null) {
            // getStateForPlacement already displayed chunk-node limit feedback if exceeded
            return InteractionResult.CONSUME;
        }

        if (!ToolgunMagazine.consumeBlankChip(player, tool, entry.tier())) {
            notifyOutOfSubstrate(level, player, entry.tier());
            return InteractionResult.CONSUME;
        }

        if (!level.setBlock(placePos, placeState, Block.UPDATE_ALL_IMMEDIATE)) {
            // Refund if world placement was vetoed
            if (!player.getAbilities().instabuild) {
                ToolgunMagazine.reclaimBlankChip(player, tool, entry.tier());
            }
            return InteractionResult.CONSUME;
        }

        if (level.getBlockEntity(placePos) instanceof AbstractWireBlockEntity be) {
            int slot = ChipGridGeometry.getEmptyPlacementSlot(
                    placeState.getValue(AbstractWireBlock.FACE),
                    placeState.getValue(AbstractWireBlock.FACING),
                    0,
                    placePos,
                    clickLoc
            );
            if (slot < 0) {
                slot = 4;
            }
            flashInitialSlot(be, slot, entry, targetBlock);
        }

        level.playSound(null, placePos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.85f, 1.15f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.placer_placed",
                entry.displayName(),
                entry.tier().shortBadge()), true);
        syncPlayerInventory(player);
        return InteractionResult.CONSUME;
    }

    private static boolean tryFlashIntoExisting(
            Level level,
            Player player,
            ItemStack tool,
            ChipCatalogEntry entry,
            Block targetBlock,
            BlockPos targetPos,
            @Nullable Direction requiredClickedFace,
            Vec3 clickLoc
    ) {
        if (!level.isLoaded(targetPos) || !level.mayInteract(player, targetPos)) {
            return false;
        }
        BlockState existingState = level.getBlockState(targetPos);
        if (!isCompatibleExistingBlock(existingState, entry, targetBlock)) {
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
                clickLoc
        );
        if (emptySlot < 0) {
            return false;
        }
        if (!ToolgunMagazine.consumeBlankChip(player, tool, entry.tier())) {
            notifyOutOfSubstrate(level, player, entry.tier());
            return true; // Handled (don't fall through to fresh-block error)
        }
        boolean added = flashAddSlot(be, emptySlot, entry, targetBlock);
        if (!added) {
            if (!player.getAbilities().instabuild) {
                ToolgunMagazine.reclaimBlankChip(player, tool, entry.tier());
            }
            return false;
        }
        level.playSound(null, targetPos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.85f, 1.15f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.placer_placed",
                entry.displayName(),
                entry.tier().shortBadge()), true);
        return true;
    }

    private static boolean isCompatibleExistingBlock(BlockState state, ChipCatalogEntry entry, Block targetBlock) {
        if (entry.isWireGateBoardChip()) {
            return state.getBlock() instanceof WireGateBlock;
        }
        return state.is(targetBlock);
    }

    private static void flashInitialSlot(AbstractWireBlockEntity be, int slot, ChipCatalogEntry entry, Block targetBlock) {
        if (be instanceof WireGateBlockEntity gateBe && entry.isWireGateBoardChip()) {
            if (entry.isGateOp()) {
                gateBe.initSingleSlotWithGate(slot, entry.gateId());
            } else {
                gateBe.initSingleSlot(slot, ChipSlotKind.byName(entry.slotKindId()));
            }
        } else {
            be.initInitialSlot(slot, new ItemStack(targetBlock.asItem()));
        }
    }

    private static boolean flashAddSlot(AbstractWireBlockEntity be, int slot, ChipCatalogEntry entry, Block targetBlock) {
        if (be instanceof WireGateBlockEntity gateBe && entry.isWireGateBoardChip()) {
            if (entry.isGateOp()) {
                return gateBe.addGateSlot(slot, entry.gateId());
            }
            return gateBe.addChipSlot(slot, ChipSlotKind.byName(entry.slotKindId()));
        }
        return be.addChipSlot(slot, new ItemStack(targetBlock.asItem()));
    }

    /**
     * Server-authoritative Smart Reclaim vs. Preserve invoked by {@code Shift + Left-click}
     * in {@code Chip Placer} mode.
     */
    public static void handleSmartReclaim(ServerPlayer player, BlockPos pos, int slot) {
        ServerLevel level = player.serverLevel();
        ItemStack tool = WiringToolItem.findHeldTool(player);
        if (tool.isEmpty() || !level.isLoaded(pos) || !level.mayInteract(player, pos)) {
            return;
        }
        double maxReach = WiringToolItem.getEffectiveReach(tool);
        if (SableHelper.distanceSquared(level, player.getEyePosition(), Vec3.atCenterOf(pos)) > maxReach * maxReach) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.too_far"), true);
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be)) {
            return;
        }
        // Full-face Wire Screens are not 3x3 blank-chip substrates
        if (be instanceof WireScreenBlockEntity) {
            return;
        }
        if (!be.isSlotOccupied(slot)) {
            return;
        }

        boolean stateful = be.isSlotStateful(slot);
        ChipTier tier = be.getSlotChipTier(slot);
        String title = be.getInspectTitle(slot);
        ItemStack preservedDrop = stateful ? be.createPreservedDropForSlot(slot) : ItemStack.EMPTY;

        // Remove single chip if multi-slot; break whole block if last remaining chip
        if (be.getOccupiedCount() > 1) {
            be.removeChipSlot(slot);
        } else {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }

        if (stateful && !preservedDrop.isEmpty()) {
            if (!player.getAbilities().instabuild) {
                if (!player.getInventory().add(preservedDrop)) {
                    if (!ToolgunMagazine.stashOverflow(tool, preservedDrop)) {
                        player.drop(preservedDrop, false);
                    }
                }
            }
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.7f, 1.1f);
            player.displayClientMessage(Component.translatable("message.create_brasswire.placer_preserved", title), true);
        } else {
            if (!player.getAbilities().instabuild) {
                ToolgunMagazine.ReclaimDestination dest = ToolgunMagazine.reclaimBlankChip(player, tool, tier);
                String msgKey = dest == ToolgunMagazine.ReclaimDestination.MAGAZINE
                        ? "message.create_brasswire.placer_reclaimed"
                        : "message.create_brasswire.placer_reclaimed_inv";
                player.displayClientMessage(Component.translatable(
                        msgKey, Component.translatable(tier.itemTranslationKey())), true);
            } else {
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.placer_reclaimed",
                        Component.translatable(tier.itemTranslationKey())), true);
            }
            level.playSound(null, pos, SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 0.7f, 1.35f);
        }
        syncPlayerInventory(player);
    }

    @Nullable
    public static Block resolveTargetBlock(ChipCatalogEntry entry) {
        if (entry == null) {
            return ModBlocks.WIRE_GATE.get();
        }
        return switch (entry.targetBlockId()) {
            case "wire_gate" -> ModBlocks.WIRE_GATE.get();
            case "redstone_bridge" -> ModBlocks.REDSTONE_BRIDGE.get();
            case "fx_emitter" -> ModBlocks.FX_EMITTER.get();
            case "wire_display_target" -> ModBlocks.WIRE_DISPLAY_TARGET.get();
            case "wire_display_source" -> ModBlocks.WIRE_DISPLAY_SOURCE.get();
            case "wire_redstone_link" -> ModBlocks.WIRE_REDSTONE_LINK.get();
            case "wire_logistics_bridge" -> ModBlocks.WIRE_LOGISTICS_BRIDGE.get();
            case "sable_vehicle_sensor" -> ModBlocks.SABLE_VEHICLE_SENSOR.get();
            default -> null;
        };
    }

    private static void notifyOutOfSubstrate(Level level, Player player, ChipTier tier) {
        level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                SoundSource.PLAYERS, 0.45f, 0.65f);
        player.displayClientMessage(Component.translatable(
                "message.create_brasswire.placer_no_substrate",
                Component.translatable(tier.itemTranslationKey())), true);
    }

    private static void syncPlayerInventory(Player player) {
        if (player instanceof ServerPlayer sp) {
            sp.inventoryMenu.broadcastChanges();
        }
    }
}

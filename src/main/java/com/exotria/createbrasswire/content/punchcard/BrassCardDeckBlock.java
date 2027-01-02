package com.exotria.createbrasswire.content.punchcard;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.punchcard.PunchcardData;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;

/**
 * Consolidated bidirectional Brass Card Deck (single-slot Punchcard Reader / Writer).
 *
 * <p>Right-click with a punchcard to insert, Shift+Right-click with empty hand to extract, or
 * plain Right-click to open the Card Deck stamping &amp; inspection GUI. Zero idle tick cost
 * unless holding a drifting {@code CORRUPTED} card or an auto-running {@code MACRO} card.
 */
public class BrassCardDeckBlock extends Block implements EntityBlock {

    public enum CardDeckVisualState implements StringRepresentable {
        EMPTY("empty"),
        BLANK("blank"),
        PUNCHED("punched"),
        CORRUPTED("corrupted"),
        MACRO("macro");

        private final String serializedName;

        CardDeckVisualState(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }

        public static CardDeckVisualState fromCard(ItemStack stack) {
            if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BrassPunchcardItem)) {
                return EMPTY;
            }
            PunchcardData data = BrassPunchcardItem.getCardData(stack);
            return switch (data.kind()) {
                case BLANK -> BLANK;
                case PUNCHED -> PUNCHED;
                case CORRUPTED -> CORRUPTED;
                case MACRO -> MACRO;
            };
        }
    }

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<CardDeckVisualState> CARD_STATE =
            EnumProperty.create("card_state", CardDeckVisualState.class);

    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 11, 15);

    public BrassCardDeckBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(CARD_STATE, CardDeckVisualState.EMPTY));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CARD_STATE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult
    ) {
        if (stack.getItem() instanceof WiringToolItem || stack.getItem() instanceof WrenchItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (stack.getItem() instanceof BrassPunchcardItem
                && level.getBlockEntity(pos) instanceof BrassCardDeckBlockEntity deck
                && deck.getCardStack().isEmpty()) {
            if (deck.tryInsertCard(stack, player)) {
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.getBlockEntity(pos) instanceof BrassCardDeckBlockEntity deck) {
            if (player.isShiftKeyDown() && !deck.getCardStack().isEmpty()) {
                if (deck.tryExtractCard(player)) {
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
            }
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                ClientScreenOpener.openCardDeck(pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return super.useWithoutItem(state, level, pos, player, hitResult);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BrassCardDeckBlockEntity deck) {
            ItemStack held = deck.getCardStack();
            if (!held.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, held.copy());
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrassCardDeckBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide || type != ModBlockEntities.BRASS_CARD_DECK.get()) {
            return null;
        }
        return (lvl, p, st, be) -> {
            if (be instanceof BrassCardDeckBlockEntity deck) {
                deck.serverTick();
            }
        };
    }
}

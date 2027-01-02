package com.exotria.createbrasswire.content.acoustic;

import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5A {@code Multi-Purpose Brass Speaker / Klaxon} ({@code wire_speaker}).
 *
 * <p>Plays arbitrary {@code SoundId} or industrial alarm presets, broadcasts silent Infrasound
 * ({@code < 20 Hz}) &amp; Ultrasound ({@code > 20 kHz}), supports 180° Active Noise Cancellation,
 * selective mob repelling, short-cone {@code #create_brasswire:brittle} shattering, Subterranean
 * Telegraph, and Ultrasonic Bath cleaning when right-clicked with stamped Punchcards or dyed wool!
 */
public class WireSpeakerBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public WireSpeakerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getNearestLookingDirection().getOpposite())
                .setValue(ACTIVE, false);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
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
        if (level.getBlockEntity(pos) instanceof WireSpeakerBlockEntity speaker && speaker.isUltrasonicBathReady()) {
            // Ultrasonic Bath: wipe stamped Brass Punchcards back to blank OR bleach dyed wool to white!
            if (stack.getItem() instanceof BrassPunchcardItem && stack.has(DataComponents.CUSTOM_DATA)) {
                if (!level.isClientSide) {
                    stack.remove(DataComponents.CUSTOM_DATA);
                    level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.8f, 1.6f);
                    player.displayClientMessage(Component.translatable("message.create_brasswire.ultrasonic_cleaned_card"), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (stack.is(com.exotria.createbrasswire.registry.ModItems.FOULED_CHIP.get())) {
                if (!level.isClientSide) {
                    ItemStack clean = new ItemStack(com.exotria.createbrasswire.registry.ModItems.BLANK_ELECTRON_CHIP.get(), stack.getCount());
                    player.setItemInHand(hand, clean);
                    level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.8f, 1.7f);
                    player.displayClientMessage(Component.translatable("message.create_brasswire.ultrasonic_cleaned_chip"), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (stack.is(ItemTags.WOOL) && !stack.is(Items.WHITE_WOOL)) {
                if (!level.isClientSide) {
                    ItemStack white = new ItemStack(Items.WHITE_WOOL, stack.getCount());
                    player.setItemInHand(hand, white);
                    level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.8f, 1.5f);
                    player.displayClientMessage(Component.translatable("message.create_brasswire.ultrasonic_bleached"), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireSpeakerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.WIRE_SPEAKER.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof WireSpeakerBlockEntity spk) {
                spk.tickServer();
            }
        };
    }
}

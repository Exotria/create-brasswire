package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import com.exotria.createbrasswire.core.physics.PhaseBlockLogic;

/**
 * Chunk-baked wireable {@code Phase / Fading Block} ({@code phase_block}).
 *
 * <p>Toggles solid collision live via its {@code Solid (0/1)} wire input, accepts arbitrary {@code Color}
 * tinting, mimics any static non-BE block model via right-click (Shift+Right-click empty hand clears mimic),
 * and exposes rate-limited {@code Light (0..15)} ({@code <= 2 Hz}).
 */
public class PhaseBlock extends Block implements EntityBlock {

    public static final BooleanProperty SOLID = BooleanProperty.create("solid");
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    private static final VoxelShape FADED_OUTLINE = Block.box(2.0, 2.0, 2.0, 14.0, 14.0, 14.0);

    public PhaseBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(SOLID, true)
                .setValue(LIGHT, 0));
    }

    public static int lightLevelForState(BlockState state) {
        return state.hasProperty(LIGHT) ? state.getValue(LIGHT) : 0;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SOLID, LIGHT);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SOLID) ? Shapes.block() : Shapes.empty();
    }

    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SOLID) ? Shapes.block() : Shapes.empty();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SOLID) ? Shapes.block() : FADED_OUTLINE;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(SOLID);
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(SOLID) ? 0.85f : 1.0f;
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
        if (adjacentState.is(this) && adjacentState.getValue(SOLID) == state.getValue(SOLID) && !state.getValue(SOLID)) {
            return true;
        }
        return super.skipRendering(state, adjacentState, direction);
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
        if (stack.getItem() instanceof BlockItem blockItem) {
            Block targetBlock = blockItem.getBlock();
            BlockState mimic = targetBlock.defaultBlockState();
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(targetBlock);
            if (!PhaseBlockLogic.isAllowedMimicId(id != null ? id.toString() : "")
                    || mimic.getRenderShape() != RenderShape.MODEL
                    || mimic.hasBlockEntity()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof PhaseBlockEntity be) {
                be.setMimicState(mimic);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.65f, 1.35f);
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.phase_mimic_set", targetBlock.getName()),
                        true
                );
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (player.isShiftKeyDown() && level.getBlockEntity(pos) instanceof PhaseBlockEntity be && be.hasMimicState()) {
            if (!level.isClientSide) {
                be.setMimicState(null);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.55f, 1.4f);
                player.displayClientMessage(
                        Component.translatable("message.create_brasswire.phase_mimic_cleared"),
                        true
                );
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PhaseBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide || type != ModBlockEntities.PHASE_BLOCK.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof PhaseBlockEntity phase) {
                phase.tickServer();
            }
        };
    }
}

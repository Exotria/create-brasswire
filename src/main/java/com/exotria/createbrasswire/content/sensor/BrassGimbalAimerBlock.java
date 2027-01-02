package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModItems;
import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 1-block articulated pantograph & 2-axis ball-gimbal payload mount ({@code brass_gimbal_aimer}).
 *
 * <p>Right-click a compatible directional payload (such as {@code Ranger + Laser 2.0}) directly
 * into the head socket; Wrench or Shift+Right-click pops it back off cleanly. Exposes aiming pins
 * plus the socketed payload's ports right on its static baseplate, and reports both items to
 * Create Schematics via {@link SpecialBlockItemRequirement}.
 */
public class BrassGimbalAimerBlock extends Block implements EntityBlock, SpecialBlockItemRequirement {

    /** Open mounting-face direction (away from the supporting block surface). */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    private static final VoxelShape SHAPE_UP = Block.box(2, 0, 2, 14, 10, 14);
    private static final VoxelShape SHAPE_DOWN = Block.box(2, 6, 2, 14, 16, 14);
    private static final VoxelShape SHAPE_NORTH = Block.box(2, 2, 6, 14, 14, 16);
    private static final VoxelShape SHAPE_SOUTH = Block.box(2, 2, 0, 14, 14, 10);
    private static final VoxelShape SHAPE_WEST = Block.box(6, 2, 2, 16, 14, 14);
    private static final VoxelShape SHAPE_EAST = Block.box(0, 2, 2, 10, 14, 14);

    public BrassGimbalAimerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case DOWN -> SHAPE_DOWN;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            case EAST -> SHAPE_EAST;
            default -> SHAPE_UP;
        };
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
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
        if (stack.getItem() instanceof WiringToolItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!(level.getBlockEntity(pos) instanceof BrassGimbalAimerBlockEntity be)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // Wrench pops socketed payload cleanly
        if (stack.getItem() instanceof WrenchItem) {
            if (!be.hasPayload()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide) {
                ItemStack popped = be.ejectPayload();
                if (!popped.isEmpty() && !player.getInventory().add(popped)) {
                    player.drop(popped, false);
                }
                level.playSound(null, pos, SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 0.55f, 1.3f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.gimbal_payload_removed"), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Socket a compatible directional payload (Brass Ranger in P4)
        if (BrassGimbalAimerBlockEntity.isCompatiblePayload(stack)) {
            if (!level.isClientSide) {
                ItemStack prev = be.socketPayload(stack.copyWithCount(1));
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                if (!prev.isEmpty() && !player.getInventory().add(prev)) {
                    player.drop(prev, false);
                }
                level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.35f, 1.55f);
                player.displayClientMessage(Component.translatable(
                        "message.create_brasswire.gimbal_payload_socketed", be.getPayloadDisplayName()), true);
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
        if (player.isShiftKeyDown()
                && level.getBlockEntity(pos) instanceof BrassGimbalAimerBlockEntity be
                && be.hasPayload()) {
            if (!level.isClientSide) {
                ItemStack popped = be.ejectPayload();
                if (!popped.isEmpty() && !player.getInventory().add(popped)) {
                    player.drop(popped, false);
                }
                level.playSound(null, pos, SoundEvents.COPPER_BREAK, SoundSource.BLOCKS, 0.55f, 1.3f);
                player.displayClientMessage(Component.translatable("message.create_brasswire.gimbal_payload_removed"), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())
                && !level.isClientSide
                && level.getBlockEntity(pos) instanceof BrassGimbalAimerBlockEntity be
                && be.hasPayload()) {
            ItemStack dropped = be.ejectPayload();
            if (!dropped.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, dropped);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, @Nullable BlockEntity be) {
        List<ItemStack> req = new ArrayList<>();
        req.add(new ItemStack(ModItems.BRASS_GIMBAL_AIMER.get()));
        if (be instanceof BrassGimbalAimerBlockEntity gimbal && gimbal.hasPayload()) {
            ItemStack payload = gimbal.createPayloadItemStack();
            if (!payload.isEmpty()) {
                req.add(payload);
            }
        }
        return new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, req);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return ModBlockEntities.BRASS_GIMBAL_AIMER.get().create(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide) {
            return null;
        }
        return type == ModBlockEntities.BRASS_GIMBAL_AIMER.get()
                ? (lvl, p, st, be) -> ((BrassGimbalAimerBlockEntity) be).serverTick()
                : null;
    }
}

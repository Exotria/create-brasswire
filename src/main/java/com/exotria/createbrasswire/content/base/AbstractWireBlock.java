package com.exotria.createbrasswire.content.base;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Base wall/floor/ceiling mountable block for all Create: Brasswire logic and I/O nodes.
 */
public abstract class AbstractWireBlock extends Block implements EntityBlock {

    public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape FLOOR_SHAPE = Block.box(2, 0, 2, 14, 4, 14);
    private static final VoxelShape CEILING_SHAPE = Block.box(2, 12, 2, 14, 16, 14);
    private static final VoxelShape NORTH_SHAPE = Block.box(2, 2, 12, 14, 14, 16);
    private static final VoxelShape SOUTH_SHAPE = Block.box(2, 2, 0, 14, 14, 4);
    private static final VoxelShape EAST_SHAPE = Block.box(0, 2, 2, 4, 14, 14);
    private static final VoxelShape WEST_SHAPE = Block.box(12, 2, 2, 16, 14, 14);

    protected AbstractWireBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACE, AttachFace.FLOOR)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (!level.isClientSide && BrasswireConfig.SERVER_SPEC.isLoaded()) {
            int maxPerChunk = BrasswireConfig.SERVER.maxWireNodesPerChunk.get();
            if (maxPerChunk > 0 && countWireNodesInChunk(level, pos) >= maxPerChunk) {
                Player player = ctx.getPlayer();
                if (player != null) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.chunk_node_limit", maxPerChunk),
                            true
                    );
                }
                return null;
            }
        }

        Direction clickedFace = ctx.getClickedFace();
        AttachFace attachFace;
        Direction facing;
        if (clickedFace == Direction.UP) {
            attachFace = AttachFace.FLOOR;
            facing = ctx.getHorizontalDirection().getOpposite();
        } else if (clickedFace == Direction.DOWN) {
            attachFace = AttachFace.CEILING;
            facing = ctx.getHorizontalDirection().getOpposite();
        } else {
            attachFace = AttachFace.WALL;
            facing = clickedFace;
        }
        return this.defaultBlockState().setValue(FACE, attachFace).setValue(FACING, facing);
    }

    private static int countWireNodesInChunk(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return 0;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        int count = 0;
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be instanceof AbstractWireBlockEntity) {
                count++;
            }
        }
        return count;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACE)) {
            case FLOOR -> FLOOR_SHAPE;
            case CEILING -> CEILING_SHAPE;
            case WALL -> switch (state.getValue(FACING)) {
                case SOUTH -> SOUTH_SHAPE;
                case EAST -> EAST_SHAPE;
                case WEST -> WEST_SHAPE;
                default -> NORTH_SHAPE;
            };
        };
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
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
        if (player.getMainHandItem().getItem() instanceof WiringToolItem) {
            return InteractionResult.PASS;
        }
        return onNodeActivated(state, level, pos, player, hitResult);
    }

    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        return InteractionResult.PASS;
    }
}

package com.exotria.createbrasswire.content.seat;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.seat.SeatPoseSpec.BrasswireSeatStyle;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.FakePlayer;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Shared base for all four Create: Brasswire custom stylish seats.
 *
 * <p>Extends Create's {@link SeatBlock} for native contraption &amp; seat-tag integration, while
 * deliberately bypassing {@code super.useItemOn} so right-clicking with a dye never turns a
 * custom seat into a Create wool seat.
 */
public abstract class AbstractBrasswireSeatBlock extends SeatBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    protected AbstractBrasswireSeatBlock(Properties properties) {
        super(properties, DyeColor.BROWN);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(WATERLOGGED, false));
    }

    public abstract BrasswireSeatStyle getSeatStyle();

    /** Resolves the anchor block coordinate that owns the seat entity for multi-block seats. */
    public BlockPos resolvePrimaryPos(BlockState state, BlockPos pos) {
        return pos;
    }

    /** Hook invoked when a rider mounts or dismounts the seat (e.g. pod ribcage clamping). */
    public void onOccupancyChanged(Level level, BlockPos primaryPos, boolean occupied) {}

    /** Subclass hook for special item interactions (e.g. filling/emptying the bathtub). */
    @Nullable
    protected ItemInteractionResult handleSpecialItemUse(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult
    ) {
        return null;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context)
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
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
        ItemInteractionResult special = handleSpecialItemUse(stack, state, level, pos, player, hand, hitResult);
        if (special != null) {
            return special;
        }
        if (player.isShiftKeyDown() || player instanceof FakePlayer) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        BlockPos primaryPos = resolvePrimaryPos(state, pos);
        BlockState primaryState = level.getBlockState(primaryPos);
        if (!(primaryState.getBlock() instanceof AbstractBrasswireSeatBlock)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        List<SeatEntity> seats = level.getEntitiesOfClass(SeatEntity.class, new AABB(primaryPos));
        if (!seats.isEmpty()) {
            SeatEntity existing = seats.get(0);
            List<Entity> passengers = existing.getPassengers();
            if (!passengers.isEmpty() && passengers.get(0) instanceof Player) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!level.isClientSide) {
                existing.ejectPassengers();
                player.startRiding(existing);
                onOccupancyChanged(level, primaryPos, true);
            }
            return ItemInteractionResult.SUCCESS;
        }

        if (!level.isClientSide) {
            float yaw = primaryState.getValue(FACING).toYRot();
            Entity rider = SeatBlock.getLeashed(level, player).or(player);
            BrasswireSeatEntity seat = new BrasswireSeatEntity(level, primaryPos, getSeatStyle(), yaw);
            level.addFreshEntity(seat);
            rider.startRiding(seat, true);
            onOccupancyChanged(level, primaryPos, true);
        }
        return ItemInteractionResult.SUCCESS;
    }

    /**
     * Rotates a local block box defined for {@link Direction#NORTH} (front facing {@code -Z})
     * into the given horizontal {@code facing}.
     */
    protected static VoxelShape rotatedBox(
            double x0, double y0, double z0,
            double x1, double y1, double z1,
            Direction facing
    ) {
        return switch (facing) {
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }
}

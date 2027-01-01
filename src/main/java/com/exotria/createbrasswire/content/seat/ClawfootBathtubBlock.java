package com.exotria.createbrasswire.content.seat;

import com.exotria.createbrasswire.core.seat.SeatPoseSpec;
import com.exotria.createbrasswire.core.seat.SeatPoseSpec.BrasswireSeatStyle;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * 1x2 horizontal Cast-Iron &amp; Brass Clawfoot Bathtub seat. Supports filling/emptying with water
 * buckets and gentle steam wisps when filled above a heated Blaze Burner, Campfire, Magma, or Fire.
 */
public class ClawfootBathtubBlock extends AbstractBrasswireSeatBlock {

    public enum TubPart implements StringRepresentable {
        BACK("back"),
        FRONT("front");

        private final String name;

        TubPart(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final EnumProperty<TubPart> PART = EnumProperty.create("part", TubPart.class);
    public static final BooleanProperty FILLED = BooleanProperty.create("filled");

    public ClawfootBathtubBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(PART, TubPart.BACK)
                .setValue(FILLED, false));
    }

    @Override
    public BrasswireSeatStyle getSeatStyle() {
        return BrasswireSeatStyle.CLAWFOOT_BATHTUB;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PART, FILLED);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        BlockPos frontPos = context.getClickedPos().relative(facing);
        Level level = context.getLevel();
        if (!level.getWorldBorder().isWithinBounds(frontPos) || !level.getBlockState(frontPos).canBeReplaced(context)) {
            return null;
        }
        return super.getStateForPlacement(context)
                .setValue(FACING, facing)
                .setValue(PART, TubPart.BACK)
                .setValue(FILLED, false);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && state.getValue(PART) == TubPart.BACK) {
            BlockPos frontPos = pos.relative(state.getValue(FACING));
            level.setBlock(frontPos, state.setValue(PART, TubPart.FRONT), Block.UPDATE_ALL);
        }
    }

    @Override
    public BlockPos resolvePrimaryPos(BlockState state, BlockPos pos) {
        if (state.getValue(PART) == TubPart.FRONT) {
            return pos.relative(state.getValue(FACING).getOpposite());
        }
        return pos;
    }

    private BlockPos getPartnerPos(BlockState state, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        return state.getValue(PART) == TubPart.BACK ? pos.relative(facing) : pos.relative(facing.getOpposite());
    }

    @Override
    public BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        Direction partnerDir = state.getValue(PART) == TubPart.BACK
                ? state.getValue(FACING)
                : state.getValue(FACING).getOpposite();
        if (direction == partnerDir && (!neighborState.is(this) || neighborState.getValue(PART) == state.getValue(PART))) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos partnerPos = getPartnerPos(state, pos);
            BlockState partnerState = level.getBlockState(partnerPos);
            if (partnerState.is(this) && partnerState.getValue(PART) != state.getValue(PART)) {
                level.setBlock(partnerPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                if (!player.isCreative() && state.getValue(PART) == TubPart.FRONT) {
                    Block.dropResources(partnerState, level, partnerPos, null, player, player.getMainHandItem());
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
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
        boolean filled = state.getValue(FILLED);
        if (!filled && stack.is(Items.WATER_BUCKET)) {
            if (!level.isClientSide) {
                setFilledBothHalves(level, state, pos, true);
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8f, 1.0f);
                if (!player.isCreative()) {
                    player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.BUCKET)));
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (filled && stack.is(Items.BUCKET)) {
            if (!level.isClientSide) {
                setFilledBothHalves(level, state, pos, false);
                level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.8f, 1.0f);
                if (!player.isCreative()) {
                    player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.WATER_BUCKET)));
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return null;
    }

    private void setFilledBothHalves(Level level, BlockState state, BlockPos pos, boolean filled) {
        BlockPos backPos = resolvePrimaryPos(state, pos);
        BlockState backState = level.getBlockState(backPos);
        if (backState.is(this)) {
            level.setBlock(backPos, backState.setValue(FILLED, filled), Block.UPDATE_ALL);
            BlockPos frontPos = backPos.relative(backState.getValue(FACING));
            BlockState frontState = level.getBlockState(frontPos);
            if (frontState.is(this)) {
                level.setBlock(frontPos, frontState.setValue(FILLED, filled), Block.UPDATE_ALL);
            }
        }
    }

    private static boolean isHeatSourceBelow(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        if (below.getBlock() instanceof BlazeBurnerBlock) {
            return BlazeBurnerBlock.getHeatLevelOf(below) != BlazeBurnerBlock.HeatLevel.NONE;
        }
        if (below.getBlock() instanceof CampfireBlock) {
            return below.getValue(CampfireBlock.LIT);
        }
        return below.is(Blocks.MAGMA_BLOCK) || below.is(BlockTags.FIRE);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(FILLED)) {
            return;
        }
        BlockPos backPos = resolvePrimaryPos(state, pos);
        BlockPos frontPos = backPos.relative(level.getBlockState(backPos).getValue(FACING));
        boolean heated = isHeatSourceBelow(level, backPos) || isHeatSourceBelow(level, frontPos);
        if (!SeatPoseSpec.shouldEmitBathtubSteam(true, heated)) {
            return;
        }
        if (random.nextInt(3) == 0) {
            double px = pos.getX() + 0.25 + random.nextDouble() * 0.5;
            double py = pos.getY() + 0.68;
            double pz = pos.getZ() + 0.25 + random.nextDouble() * 0.5;
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, px, py, pz, 0.0, 0.025, 0.0);
        }
        if (random.nextInt(6) == 0) {
            double px = pos.getX() + 0.3 + random.nextDouble() * 0.4;
            double py = pos.getY() + 0.67;
            double pz = pos.getZ() + 0.3 + random.nextDouble() * 0.4;
            level.addParticle(ParticleTypes.BUBBLE_POP, px, py, pz, 0.0, 0.02, 0.0);
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        if (state.getValue(PART) == TubPart.BACK) {
            return rotatedBox(1, 0, 0, 15, 13.5, 15, facing);
        }
        return rotatedBox(1, 0, 1, 15, 13.5, 16, facing);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        if (state.getValue(PART) == TubPart.BACK) {
            return rotatedBox(1, 0, 0, 15, 6, 15, facing);
        }
        return rotatedBox(1, 0, 1, 15, 6, 16, facing);
    }
}

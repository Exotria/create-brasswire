package com.exotria.createbrasswire.content.cockpit;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Shared base for full-block direct-drag cockpit analog controls (Brass Throttle Lever and
 * Brass Panel Slider). Uses a 5-step quantized {@link #STEP} blockstate property so the handle
 * visibly moves along its housing with zero BER overhead.
 */
public abstract class AbstractFullAnalogControlBlock extends AbstractWireBlock {

    public static final IntegerProperty STEP = IntegerProperty.create("step", 0, 4);

    private static final VoxelShape FLOOR_SHAPE = Block.box(0, 0, 0, 16, 10, 16);
    private static final VoxelShape CEILING_SHAPE = Block.box(0, 6, 0, 16, 16, 16);
    private static final VoxelShape WALL_NORTH_SHAPE = Block.box(0, 0, 6, 16, 16, 16);
    private static final VoxelShape WALL_SOUTH_SHAPE = Block.box(0, 0, 0, 16, 16, 10);
    private static final VoxelShape WALL_WEST_SHAPE = Block.box(6, 0, 0, 16, 16, 16);
    private static final VoxelShape WALL_EAST_SHAPE = Block.box(0, 0, 0, 10, 16, 16);

    protected AbstractFullAnalogControlBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState().setValue(STEP, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(STEP);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        AttachFace face = state.getValue(FACE);
        if (face == AttachFace.FLOOR) return FLOOR_SHAPE;
        if (face == AttachFace.CEILING) return CEILING_SHAPE;
        Direction facing = state.getValue(FACING);
        return switch (facing) {
            case NORTH -> WALL_NORTH_SHAPE;
            case SOUTH -> WALL_SOUTH_SHAPE;
            case WEST -> WALL_WEST_SHAPE;
            default -> WALL_EAST_SHAPE;
        };
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity blockEntity) {
        return new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, this.asItem());
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.getBlockEntity(pos) instanceof AbstractFullAnalogControlBlockEntity controlBe) {
            return controlBe.onActivate(player);
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult onToolgunConfigure(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            ClientScreenOpener.openAnalogControlConfig(pos, 0);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

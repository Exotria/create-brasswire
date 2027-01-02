package com.exotria.createbrasswire.content.physics;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.neoforged.neoforge.fluids.FluidUtil;
import org.jetbrains.annotations.Nullable;

/**
 * 6-way survival thruster block shared by {@code Survival Linear Thruster} ({@code brass_linear_thruster})
 * and {@code Survival Vector Thruster} ({@code brass_vector_thruster}, ±40° gimbal cone).
 *
 * <p>Accepts piped Create fluids or right-click bucket fills (Lava, Biofuel/Fuel/Honey, or Water
 * for submarine hydro-jets). Streamlined with proportional fuel burn and no overheat mechanic.
 */
public class BrassThrusterBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty THRUSTING = BooleanProperty.create("thrusting");

    private final boolean vectorCapable;

    public BrassThrusterBlock(Properties properties, boolean vectorCapable) {
        super(properties);
        this.vectorCapable = vectorCapable;
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.SOUTH)
                .setValue(THRUSTING, false));
    }

    public boolean isVectorCapable() {
        return vectorCapable;
    }

    public static int lightLevelForState(BlockState state) {
        return state.hasProperty(THRUSTING) && state.getValue(THRUSTING) ? 11 : 0;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, THRUSTING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction dir = context.getPlayer() != null && context.getPlayer().isShiftKeyDown()
                ? context.getNearestLookingDirection()
                : context.getNearestLookingDirection().getOpposite();
        return defaultBlockState().setValue(FACING, dir).setValue(THRUSTING, false);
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
        if (FluidUtil.interactWithFluidHandler(player, hand, level, pos, hitResult.getDirection())) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return vectorCapable
                ? ModBlockEntities.BRASS_VECTOR_THRUSTER.get().create(pos, state)
                : ModBlockEntities.BRASS_LINEAR_THRUSTER.get().create(pos, state);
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
        BlockEntityType<?> expected = vectorCapable
                ? ModBlockEntities.BRASS_VECTOR_THRUSTER.get()
                : ModBlockEntities.BRASS_LINEAR_THRUSTER.get();
        return type == expected
                ? (lvl, p, st, be) -> ((BrassThrusterBlockEntity) be).serverTick()
                : null;
    }
}

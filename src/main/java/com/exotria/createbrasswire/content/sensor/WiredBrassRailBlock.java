package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Redstone-silent bidirectional {@code Wired Brass Rail} ({@code getSignal == 0, getDirectSignal == 0}).
 *
 * <p>Acts as a zero-idle-TPS passive cart & passenger telemetry sensor when inputs are unwired,
 * and supports wired magnetic station {@code Hold}, signed {@code Throttle} launch, electronic
 * {@code Turn} switch routing, directional {@code Eject}, station {@code Board / Scoop}, and
 * Create {@code Minecart Coupling} {@code [Adv] Uncouple}.
 */
public class WiredBrassRailBlock extends BaseRailBlock implements EntityBlock {

    public static final MapCodec<WiredBrassRailBlock> CODEC = simpleCodec(WiredBrassRailBlock::new);
    public static final EnumProperty<RailShape> SHAPE = BlockStateProperties.RAIL_SHAPE;
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty HOLDING = BooleanProperty.create("holding");

    private static final AABB CART_BOX = new AABB(0.0, 0.0, 0.0, 1.0, 0.85, 1.0);
    private static final int CHECK_STEP_TICKS = 4;

    public WiredBrassRailBlock(Properties properties) {
        super(false, properties);
        registerDefaultState(stateDefinition.any()
                .setValue(SHAPE, RailShape.NORTH_SOUTH)
                .setValue(FACING, Direction.NORTH)
                .setValue(HOLDING, false)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends BaseRailBlock> codec() {
        return CODEC;
    }

    @Override
    public Property<RailShape> getShapeProperty() {
        return SHAPE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHAPE, FACING, HOLDING, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState base = super.getStateForPlacement(context);
        if (base == null) {
            base = defaultBlockState();
        }
        Direction facing = context.getHorizontalDirection();
        RailShape initialShape = (facing.getAxis() == Direction.Axis.X) ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
        return base.setValue(FACING, facing).setValue(SHAPE, initialShape).setValue(HOLDING, false);
    }

    // ---- Strictly Redstone-Silent ----

    @Override
    protected boolean isSignalSource(BlockState state) { return false; }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return 0; }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return 0; }

    // ---- Electronic Turn Switch & Event-Driven Minecart Pass ----

    @Override
    public RailShape getRailDirection(BlockState state, BlockGetter level, BlockPos pos, @Nullable AbstractMinecart cart) {
        if (level.getBlockEntity(pos) instanceof WiredBrassRailBlockEntity be && be.isTurnWired()) {
            return be.resolveSwitchedRailShape(state.getValue(FACING));
        }
        return state.getValue(SHAPE);
    }

    @Override
    public void onMinecartPass(BlockState state, Level level, BlockPos pos, AbstractMinecart cart) {
        if (level.isClientSide || !(level instanceof ServerLevel sl)) {
            return;
        }
        if (sl.getBlockEntity(pos) instanceof WiredBrassRailBlockEntity be) {
            be.handleMinecartPass(sl, state, cart);
            if (!sl.getBlockTicks().hasScheduledTick(pos, this)) {
                sl.scheduleTick(pos, this, CHECK_STEP_TICKS);
            }
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof WiredBrassRailBlockEntity be)) {
            return;
        }
        List<AbstractMinecart> carts = level.getEntitiesOfClass(AbstractMinecart.class, CART_BOX.move(pos),
                c -> c.isAlive() && !c.isRemoved());
        if (!carts.isEmpty()) {
            be.handleMinecartPass(level, state, carts.get(0));
            level.scheduleTick(pos, this, CHECK_STEP_TICKS);
        } else if (be.tickVacant(CHECK_STEP_TICKS)) {
            level.scheduleTick(pos, this, CHECK_STEP_TICKS);
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction newFacing = rotation.rotate(state.getValue(FACING));
        RailShape rotatedShape = switch (rotation) {
            case CLOCKWISE_180 -> switch (state.getValue(SHAPE)) {
                case ASCENDING_EAST -> RailShape.ASCENDING_WEST;
                case ASCENDING_WEST -> RailShape.ASCENDING_EAST;
                case ASCENDING_NORTH -> RailShape.ASCENDING_SOUTH;
                case ASCENDING_SOUTH -> RailShape.ASCENDING_NORTH;
                case SOUTH_EAST -> RailShape.NORTH_WEST;
                case SOUTH_WEST -> RailShape.NORTH_EAST;
                case NORTH_WEST -> RailShape.SOUTH_EAST;
                case NORTH_EAST -> RailShape.SOUTH_WEST;
                default -> state.getValue(SHAPE);
            };
            case COUNTERCLOCKWISE_90 -> switch (state.getValue(SHAPE)) {
                case NORTH_SOUTH -> RailShape.EAST_WEST;
                case EAST_WEST -> RailShape.NORTH_SOUTH;
                case ASCENDING_EAST -> RailShape.ASCENDING_NORTH;
                case ASCENDING_WEST -> RailShape.ASCENDING_SOUTH;
                case ASCENDING_NORTH -> RailShape.ASCENDING_WEST;
                case ASCENDING_SOUTH -> RailShape.ASCENDING_EAST;
                case SOUTH_EAST -> RailShape.NORTH_EAST;
                case SOUTH_WEST -> RailShape.SOUTH_EAST;
                case NORTH_WEST -> RailShape.SOUTH_WEST;
                case NORTH_EAST -> RailShape.NORTH_WEST;
            };
            case CLOCKWISE_90 -> switch (state.getValue(SHAPE)) {
                case NORTH_SOUTH -> RailShape.EAST_WEST;
                case EAST_WEST -> RailShape.NORTH_SOUTH;
                case ASCENDING_EAST -> RailShape.ASCENDING_SOUTH;
                case ASCENDING_WEST -> RailShape.ASCENDING_NORTH;
                case ASCENDING_NORTH -> RailShape.ASCENDING_EAST;
                case ASCENDING_SOUTH -> RailShape.ASCENDING_WEST;
                case SOUTH_EAST -> RailShape.SOUTH_WEST;
                case SOUTH_WEST -> RailShape.NORTH_WEST;
                case NORTH_WEST -> RailShape.NORTH_EAST;
                case NORTH_EAST -> RailShape.SOUTH_EAST;
            };
            default -> state.getValue(SHAPE);
        };
        return state.setValue(FACING, newFacing).setValue(SHAPE, rotatedShape);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return ModBlockEntities.WIRED_BRASS_RAIL.get().create(pos, state);
    }
}

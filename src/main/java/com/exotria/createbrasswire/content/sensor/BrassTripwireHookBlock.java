package com.exotria.createbrasswire.content.sensor;

import com.exotria.createbrasswire.core.sensor.ContactSensorLogic;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.exotria.createbrasswire.registry.ModBlocks;
import com.exotria.createbrasswire.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Redstone-silent {@code Brass Tripwire Hook} ({@code getSignal == 0, getDirectSignal == 0}).
 *
 * <p>Pairs across up to {@value ContactSensorLogic#MAX_TRIPWIRE_SPAN} blocks of {@link SpunBrassWireBlock}.
 * Right-clicking a hook while holding {@code Spun Brass Wire} auto-strings the entire unobstructed
 * span to a facing partner hook in one click!
 */
public class BrassTripwireHookBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty ATTACHED = BlockStateProperties.ATTACHED;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    private static final VoxelShape NORTH_SHAPE = Block.box(5.0, 0.0, 10.0, 11.0, 10.0, 16.0);
    private static final VoxelShape SOUTH_SHAPE = Block.box(5.0, 0.0, 0.0, 11.0, 10.0, 6.0);
    private static final VoxelShape WEST_SHAPE = Block.box(10.0, 0.0, 5.0, 16.0, 10.0, 11.0);
    private static final VoxelShape EAST_SHAPE = Block.box(0.0, 0.0, 5.0, 6.0, 10.0, 11.0);
    private static final int LATCH_STEP_TICKS = 4;

    public BrassTripwireHookBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(ATTACHED, false)
                .setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ATTACHED, POWERED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case EAST -> EAST_SHAPE;
            case WEST -> WEST_SHAPE;
            case SOUTH -> SOUTH_SHAPE;
            default -> NORTH_SHAPE;
        };
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction dir = state.getValue(FACING);
        BlockPos support = pos.relative(dir.getOpposite());
        return dir.getAxis().isHorizontal() && level.getBlockState(support).isFaceSturdy(level, support, dir);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(ATTACHED, false).setValue(POWERED, false);
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        for (Direction dir : context.getNearestLookingDirections()) {
            if (dir.getAxis().isHorizontal()) {
                Direction opp = dir.getOpposite();
                state = state.setValue(FACING, opp);
                if (state.canSurvive(level, pos)) {
                    return state;
                }
            }
        }
        return null;
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        if (direction.getOpposite() == state.getValue(FACING) && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    // ---- Strictly Redstone-Silent ----

    @Override
    protected boolean isSignalSource(BlockState state) { return false; }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return 0; }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return 0; }

    // ---- 1-Click Auto-Stringing QoL ----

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
        if (!stack.is(ModItems.SPUN_BRASS_WIRE.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        ServerLevel sl = (ServerLevel) level;
        Direction dir = state.getValue(FACING);
        int partnerDist = -1;
        int neededWire = 0;

        for (int i = 1; i <= ContactSensorLogic.MAX_TRIPWIRE_SPAN + 1; i++) {
            BlockPos p = pos.relative(dir, i);
            BlockState s = sl.getBlockState(p);
            if (s.is(this) && s.getValue(FACING) == dir.getOpposite()) {
                partnerDist = i - 1;
                break;
            }
            if (s.is(ModBlocks.SPUN_BRASS_WIRE.get())) {
                continue;
            }
            if (s.canBeReplaced()) {
                neededWire++;
            } else {
                break;
            }
        }

        if (partnerDist <= 0) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.tripwire_no_partner",
                    ContactSensorLogic.MAX_TRIPWIRE_SPAN), true);
            return ItemInteractionResult.CONSUME;
        }
        if (!player.getAbilities().instabuild && stack.getCount() < neededWire) {
            player.displayClientMessage(Component.translatable("message.create_brasswire.tripwire_need_wire",
                    neededWire), true);
            return ItemInteractionResult.CONSUME;
        }

        BlockState wireState = ModBlocks.SPUN_BRASS_WIRE.get().defaultBlockState()
                .setValue(SpunBrassWireBlock.AXIS, dir.getAxis())
                .setValue(SpunBrassWireBlock.ATTACHED, true);
        for (int i = 1; i <= partnerDist; i++) {
            BlockPos p = pos.relative(dir, i);
            if (!sl.getBlockState(p).is(ModBlocks.SPUN_BRASS_WIRE.get())) {
                sl.setBlock(p, wireState, Block.UPDATE_ALL);
            }
        }
        if (!player.getAbilities().instabuild && neededWire > 0) {
            stack.shrink(neededWire);
        }
        recalculateLine(sl, pos, state);
        sl.playSound(null, pos, SoundEvents.TRIPWIRE_ATTACH, SoundSource.BLOCKS, 0.6f, 1.2f);
        player.displayClientMessage(Component.translatable("message.create_brasswire.tripwire_strung",
                partnerDist), true);
        return ItemInteractionResult.CONSUME;
    }

    /** Recomputes attachment & tamper integrity along this hook's span and updates both endpoints. */
    public static void recalculateLine(ServerLevel level, BlockPos hookPos, BlockState hookState) {
        if (!hookState.is(ModBlocks.BRASS_TRIPWIRE_HOOK.get())) {
            return;
        }
        Direction dir = hookState.getValue(FACING);
        int span = 0;
        BlockPos partnerPos = null;
        BlockState partnerState = null;

        for (int i = 1; i <= ContactSensorLogic.MAX_TRIPWIRE_SPAN + 1; i++) {
            BlockPos p = hookPos.relative(dir, i);
            BlockState s = level.getBlockState(p);
            if (s.is(ModBlocks.BRASS_TRIPWIRE_HOOK.get()) && s.getValue(FACING) == dir.getOpposite()) {
                partnerPos = p;
                partnerState = s;
                span = i - 1;
                break;
            }
            if (!s.is(ModBlocks.SPUN_BRASS_WIRE.get())) {
                break;
            }
        }

        boolean intact = partnerPos != null && span > 0;
        if (hookState.getValue(ATTACHED) != intact) {
            level.setBlock(hookPos, hookState.setValue(ATTACHED, intact), Block.UPDATE_CLIENTS);
        }
        if (level.getBlockEntity(hookPos) instanceof BrassTripwireHookBlockEntity be) {
            be.setIntact(level, intact);
        }
        if (partnerPos != null && partnerState != null) {
            if (partnerState.getValue(ATTACHED) != intact) {
                level.setBlock(partnerPos, partnerState.setValue(ATTACHED, intact), Block.UPDATE_CLIENTS);
            }
            if (level.getBlockEntity(partnerPos) instanceof BrassTripwireHookBlockEntity pbe) {
                pbe.setIntact(level, intact);
            }
            for (int i = 1; i <= span; i++) {
                BlockPos wp = hookPos.relative(dir, i);
                BlockState ws = level.getBlockState(wp);
                if (ws.is(ModBlocks.SPUN_BRASS_WIRE.get())
                        && (ws.getValue(SpunBrassWireBlock.ATTACHED) != intact
                        || ws.getValue(SpunBrassWireBlock.AXIS) != dir.getAxis())) {
                    level.setBlock(wp, ws
                            .setValue(SpunBrassWireBlock.ATTACHED, intact)
                            .setValue(SpunBrassWireBlock.AXIS, dir.getAxis()), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(this) && level instanceof ServerLevel sl) {
            recalculateLine(sl, pos, state);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) {
            Direction dir = state.getValue(FACING);
            for (int i = 1; i <= ContactSensorLogic.MAX_TRIPWIRE_SPAN + 1; i++) {
                BlockPos p = pos.relative(dir, i);
                BlockState s = sl.getBlockState(p);
                if (s.is(this) && s.getValue(FACING) == dir.getOpposite()) {
                    if (s.getValue(ATTACHED)) {
                        sl.setBlock(p, s.setValue(ATTACHED, false), Block.UPDATE_CLIENTS);
                    }
                    if (sl.getBlockEntity(p) instanceof BrassTripwireHookBlockEntity pbe) {
                        pbe.setIntact(sl, false);
                    }
                    break;
                }
                if (!s.is(ModBlocks.SPUN_BRASS_WIRE.get())) {
                    break;
                }
                if (s.getValue(SpunBrassWireBlock.ATTACHED)) {
                    sl.setBlock(p, s.setValue(SpunBrassWireBlock.ATTACHED, false), Block.UPDATE_CLIENTS);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof BrassTripwireHookBlockEntity be)) {
            return;
        }
        if (be.tickVacant(LATCH_STEP_TICKS)) {
            level.scheduleTick(pos, this, LATCH_STEP_TICKS);
        } else if (state.getValue(POWERED)) {
            level.setBlock(pos, state.setValue(POWERED, false), Block.UPDATE_CLIENTS);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return ModBlockEntities.BRASS_TRIPWIRE_HOOK.get().create(pos, state);
    }
}

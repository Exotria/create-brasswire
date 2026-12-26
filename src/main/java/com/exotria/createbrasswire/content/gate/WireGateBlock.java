package com.exotria.createbrasswire.content.gate;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;

/**
 * Multi-slot compact surface Wire Gate block holding up to 4 independent logic chips
 * in a 2x2 grid on a single block face (floor, ceiling, or wall).
 *
 * <p>Chips in the same blockspace can wire both to each other and to external nodes.
 */
public class WireGateBlock extends AbstractWireBlock {

    public static final int MAX_SLOTS = 4;

    public static final BooleanProperty SLOT_0 = BooleanProperty.create("slot_0");
    public static final BooleanProperty SLOT_1 = BooleanProperty.create("slot_1");
    public static final BooleanProperty SLOT_2 = BooleanProperty.create("slot_2");
    public static final BooleanProperty SLOT_3 = BooleanProperty.create("slot_3");

    public static final BooleanProperty[] SLOT_PROPERTIES = {SLOT_0, SLOT_1, SLOT_2, SLOT_3};

    // Cached VoxelShapes per [surfaceIdx 0..5][slot 0..3]
    private static final VoxelShape[][] SLOT_SHAPES = new VoxelShape[6][MAX_SLOTS];

    static {
        for (int s = 0; s < MAX_SLOTS; s++) {
            SLOT_SHAPES[0][s] = makeSlotShape(AttachFace.FLOOR, Direction.NORTH, s);
            SLOT_SHAPES[1][s] = makeSlotShape(AttachFace.CEILING, Direction.NORTH, s);
            SLOT_SHAPES[2][s] = makeSlotShape(AttachFace.WALL, Direction.NORTH, s);
            SLOT_SHAPES[3][s] = makeSlotShape(AttachFace.WALL, Direction.SOUTH, s);
            SLOT_SHAPES[4][s] = makeSlotShape(AttachFace.WALL, Direction.WEST, s);
            SLOT_SHAPES[5][s] = makeSlotShape(AttachFace.WALL, Direction.EAST, s);
        }
    }

    public WireGateBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACE, AttachFace.FLOOR)
                .setValue(FACING, Direction.NORTH)
                .setValue(SLOT_0, true)
                .setValue(SLOT_1, false)
                .setValue(SLOT_2, false)
                .setValue(SLOT_3, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SLOT_0, SLOT_1, SLOT_2, SLOT_3);
    }

    public static boolean isSlotOccupied(BlockState state, int slot) {
        if (slot < 0 || slot >= MAX_SLOTS || !(state.getBlock() instanceof WireGateBlock)) {
            return false;
        }
        return state.getValue(SLOT_PROPERTIES[slot]);
    }

    public static int getOccupiedCount(BlockState state) {
        int count = 0;
        for (int s = 0; s < MAX_SLOTS; s++) {
            if (isSlotOccupied(state, s)) {
                count++;
            }
        }
        return count;
    }

    public static boolean hasEmptySlot(BlockState state) {
        return getOccupiedCount(state) < MAX_SLOTS;
    }

    private static int surfaceIndex(AttachFace face, Direction facing) {
        return switch (face) {
            case FLOOR -> 0;
            case CEILING -> 1;
            case WALL -> switch (facing) {
                case SOUTH -> 3;
                case WEST -> 4;
                case EAST -> 5;
                default -> 2; // NORTH
            };
        };
    }

    private static VoxelShape makeSlotShape(AttachFace face, Direction facing, int slot) {
        int col = slot & 1;
        int row = (slot >> 1) & 1;
        double u1 = col == 0 ? 1.0 : 9.0;
        double u2 = col == 0 ? 7.0 : 15.0;
        double v1 = row == 0 ? 1.0 : 9.0;
        double v2 = row == 0 ? 7.0 : 15.0;
        return switch (face) {
            case FLOOR -> Block.box(u1, 0.0, v1, u2, 2.0, v2);
            case CEILING -> Block.box(u1, 14.0, v1, u2, 16.0, v2);
            case WALL -> switch (facing) {
                case SOUTH -> Block.box(u1, v1, 0.0, u2, v2, 2.0);
                case WEST -> Block.box(14.0, v1, u1, 16.0, v2, u2);
                case EAST -> Block.box(0.0, v1, u1, 2.0, v2, u2);
                default -> Block.box(u1, v1, 14.0, u2, v2, 16.0); // NORTH
            };
        };
    }

    /**
     * Local [0..1]^3 center of the wire pin on top of the chip at {@code slot}.
     */
    public static Vec3 getSlotAnchorLocal(BlockState state, int slot) {
        int clamped = Math.max(0, Math.min(MAX_SLOTS - 1, slot));
        double u = (clamped & 1) == 0 ? 0.25 : 0.75;
        double v = ((clamped >> 1) & 1) == 0 ? 0.25 : 0.75;
        AttachFace face = state.getValue(FACE);
        Direction facing = state.getValue(FACING);
        return switch (face) {
            case FLOOR -> new Vec3(u, 2.25 / 16.0, v);
            case CEILING -> new Vec3(u, 13.75 / 16.0, v);
            case WALL -> switch (facing) {
                case SOUTH -> new Vec3(u, v, 2.25 / 16.0);
                case WEST -> new Vec3(13.75 / 16.0, v, u);
                case EAST -> new Vec3(2.25 / 16.0, v, u);
                default -> new Vec3(u, v, 13.75 / 16.0); // NORTH
            };
        };
    }

    private static double[] toSurfaceUV(AttachFace face, Direction facing, BlockPos pos, Vec3 hitLocation) {
        double lx = Math.max(0.0, Math.min(1.0, hitLocation.x - pos.getX()));
        double ly = Math.max(0.0, Math.min(1.0, hitLocation.y - pos.getY()));
        double lz = Math.max(0.0, Math.min(1.0, hitLocation.z - pos.getZ()));
        return switch (face) {
            case FLOOR, CEILING -> new double[]{lx, lz};
            case WALL -> (facing == Direction.EAST || facing == Direction.WEST)
                    ? new double[]{lz, ly}
                    : new double[]{lx, ly};
        };
    }

    /**
     * Resolves which occupied chip slot (0..3) the player's crosshair ray hit.
     */
    public static int getHitSlot(BlockState state, BlockPos pos, Vec3 hitLocation) {
        if (!(state.getBlock() instanceof WireGateBlock)) {
            return 0;
        }
        double[] uv = toSurfaceUV(state.getValue(FACE), state.getValue(FACING), pos, hitLocation);
        double u = uv[0];
        double v = uv[1];
        int direct = ((v >= 0.5 ? 1 : 0) << 1) | (u >= 0.5 ? 1 : 0);
        if (isSlotOccupied(state, direct)) {
            return direct;
        }
        int bestSlot = 0;
        double bestDistSqr = Double.MAX_VALUE;
        for (int s = 0; s < MAX_SLOTS; s++) {
            if (!isSlotOccupied(state, s)) {
                continue;
            }
            double cu = (s & 1) == 0 ? 0.25 : 0.75;
            double cv = ((s >> 1) & 1) == 0 ? 0.25 : 0.75;
            double d = (u - cu) * (u - cu) + (v - cv) * (v - cv);
            if (d < bestDistSqr) {
                bestDistSqr = d;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    /**
     * Resolves which empty chip slot (0..3) should receive a newly placed Wire Gate chip, or {@code -1} if full.
     */
    public static int getEmptyPlacementSlot(
            @Nullable BlockState existing,
            AttachFace face,
            Direction facing,
            BlockPos pos,
            Vec3 clickLocation
    ) {
        double[] uv = toSurfaceUV(face, facing, pos, clickLocation);
        double u = uv[0];
        double v = uv[1];
        int direct = ((v >= 0.5 ? 1 : 0) << 1) | (u >= 0.5 ? 1 : 0);
        if (existing == null || !isSlotOccupied(existing, direct)) {
            return direct;
        }
        int bestSlot = -1;
        double bestDistSqr = Double.MAX_VALUE;
        for (int s = 0; s < MAX_SLOTS; s++) {
            if (isSlotOccupied(existing, s)) {
                continue;
            }
            double cu = (s & 1) == 0 ? 0.25 : 0.75;
            double cv = ((s >> 1) & 1) == 0 ? 0.25 : 0.75;
            double d = (u - cu) * (u - cu) + (v - cv) * (v - cv);
            if (d < bestDistSqr) {
                bestDistSqr = d;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        if (!ctx.isSecondaryUseActive() && ctx.getItemInHand().is(this.asItem()) && hasEmptySlot(state)) {
            Direction clickedFace = ctx.getClickedFace();
            AttachFace targetFace;
            Direction targetFacing;
            if (clickedFace == Direction.UP) {
                targetFace = AttachFace.FLOOR;
                targetFacing = state.getValue(FACING);
            } else if (clickedFace == Direction.DOWN) {
                targetFace = AttachFace.CEILING;
                targetFacing = state.getValue(FACING);
            } else {
                targetFace = AttachFace.WALL;
                targetFacing = clickedFace;
            }
            if (state.getValue(FACE) == targetFace
                    && (targetFace != AttachFace.WALL || state.getValue(FACING) == targetFacing)) {
                return true;
            }
        }
        return super.canBeReplaced(state, ctx);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState existing = level.getBlockState(pos);
        if (existing.is(this)) {
            int slot = getEmptyPlacementSlot(
                    existing,
                    existing.getValue(FACE),
                    existing.getValue(FACING),
                    pos,
                    ctx.getClickLocation()
            );
            if (slot < 0) {
                return null;
            }
            return existing.setValue(SLOT_PROPERTIES[slot], true);
        }

        BlockState base = super.getStateForPlacement(ctx);
        if (base == null) {
            return null;
        }
        int slot = getEmptyPlacementSlot(
                null,
                base.getValue(FACE),
                base.getValue(FACING),
                pos,
                ctx.getClickLocation()
        );
        return base
                .setValue(SLOT_0, slot == 0)
                .setValue(SLOT_1, slot == 1)
                .setValue(SLOT_2, slot == 2)
                .setValue(SLOT_3, slot == 3);
    }

    @Override
    public void setPlacedBy(
            Level level,
            BlockPos pos,
            BlockState state,
            @Nullable LivingEntity placer,
            ItemStack stack
    ) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WireGateBlockEntity gateBe) {
            gateBe.syncOccupiedSlotsFromState(state);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int sIdx = surfaceIndex(state.getValue(FACE), state.getValue(FACING));
        VoxelShape combined = Shapes.empty();
        for (int s = 0; s < MAX_SLOTS; s++) {
            if (state.getValue(SLOT_PROPERTIES[s])) {
                combined = Shapes.or(combined, SLOT_SHAPES[sIdx][s]);
            }
        }
        return combined.isEmpty() ? SLOT_SHAPES[sIdx][0] : combined;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireGateBlockEntity(pos, state);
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
        // Allow clicking directly onto an existing WireGateBlock while holding another Wire Gate item
        // to add a new chip into an unoccupied quadrant of the same blockspace.
        if (stack.is(this.asItem()) && !player.isShiftKeyDown() && hasEmptySlot(state)) {
            int emptySlot = getEmptyPlacementSlot(
                    state,
                    state.getValue(FACE),
                    state.getValue(FACING),
                    pos,
                    hitResult.getLocation()
            );
            if (emptySlot >= 0) {
                if (!level.isClientSide) {
                    BlockState updated = state.setValue(SLOT_PROPERTIES[emptySlot], true);
                    level.setBlock(pos, updated, Block.UPDATE_ALL);
                    if (level.getBlockEntity(pos) instanceof WireGateBlockEntity gateBe) {
                        gateBe.syncOccupiedSlotsFromState(updated);
                    }
                    if (!player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                    level.playSound(null, pos, SoundEvents.COPPER_PLACE, SoundSource.BLOCKS, 0.9f, 1.15f);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        int slot = getHitSlot(state, pos, hitResult.getLocation());
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            ClientScreenOpener.openGatePicker(pos, slot);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

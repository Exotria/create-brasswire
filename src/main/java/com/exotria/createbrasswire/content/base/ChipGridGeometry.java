package com.exotria.createbrasswire.content.base;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shared 3x3 compact surface micro-chip grid geometry (9 slots per block face, each 4x2x4 px).
 *
 * <p>Pixel layout along both surface axes {@code (u, v)}:
 * <ul>
 *     <li>Column / Row 0: {@code [1..5]} px (center {@code 3/16 = 0.1875})</li>
 *     <li>Column / Row 1: {@code [6..10]} px (center {@code 8/16 = 0.5000})</li>
 *     <li>Column / Row 2: {@code [11..15]} px (center {@code 13/16 = 0.8125})</li>
 * </ul>
 */
public final class ChipGridGeometry {

    public static final int GRID_SIZE = 3;
    public static final int MAX_SLOTS = GRID_SIZE * GRID_SIZE; // 9
    public static final int ALL_SLOTS_MASK = (1 << MAX_SLOTS) - 1; // 0x1FF

    private static final float[] CELL_MIN_PX = {1.0f, 6.0f, 11.0f};
    private static final float[] CELL_MAX_PX = {5.0f, 10.0f, 15.0f};
    private static final double[] CELL_CENTER = {3.0 / 16.0, 8.0 / 16.0, 13.0 / 16.0};

    // Cached VoxelShapes per [surfaceIdx 0..5][slot 0..8]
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

    private ChipGridGeometry() {}

    public static int clampSlot(int slot) {
        return Math.max(0, Math.min(MAX_SLOTS - 1, slot));
    }

    public static boolean isSlotSet(int mask, int slot) {
        return slot >= 0 && slot < MAX_SLOTS && (mask & (1 << slot)) != 0;
    }

    public static int countOccupied(int mask) {
        return Integer.bitCount(mask & ALL_SLOTS_MASK);
    }

    public static int firstOccupiedSlot(int mask) {
        for (int s = 0; s < MAX_SLOTS; s++) {
            if (isSlotSet(mask, s)) {
                return s;
            }
        }
        return 0;
    }

    public static int surfaceIndex(AttachFace face, Direction facing) {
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

    /**
     * Returns {@code {x1, y1, z1, x2, y2, z2}} in [0..1] block coordinates for the given surface & slot.
     */
    public static float[] getSlotBoxUnit(AttachFace face, Direction facing, int slot) {
        int clamped = clampSlot(slot);
        int col = clamped % GRID_SIZE;
        int row = clamped / GRID_SIZE;
        float u1 = CELL_MIN_PX[col] / 16.0f;
        float u2 = CELL_MAX_PX[col] / 16.0f;
        float v1 = CELL_MIN_PX[row] / 16.0f;
        float v2 = CELL_MAX_PX[row] / 16.0f;
        float h = 2.0f / 16.0f;
        float hi = 14.0f / 16.0f;

        return switch (face) {
            case FLOOR -> new float[]{u1, 0.0f, v1, u2, h, v2};
            case CEILING -> new float[]{u1, hi, v1, u2, 1.0f, v2};
            case WALL -> switch (facing) {
                case SOUTH -> new float[]{u1, v1, 0.0f, u2, v2, h};
                case WEST -> new float[]{hi, v1, u1, 1.0f, v2, u2};
                case EAST -> new float[]{0.0f, v1, u1, h, v2, u2};
                default -> new float[]{u1, v1, hi, u2, v2, 1.0f}; // NORTH
            };
        };
    }

    private static VoxelShape makeSlotShape(AttachFace face, Direction facing, int slot) {
        float[] b = getSlotBoxUnit(face, facing, slot);
        return Block.box(
                b[0] * 16.0, b[1] * 16.0, b[2] * 16.0,
                b[3] * 16.0, b[4] * 16.0, b[5] * 16.0
        );
    }

    public static VoxelShape getCombinedShape(BlockState state, int occupiedMask) {
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        Direction facing = state.getValue(AbstractWireBlock.FACING);
        int sIdx = surfaceIndex(face, facing);
        int masked = occupiedMask & ALL_SLOTS_MASK;
        if (masked == 0) {
            return SLOT_SHAPES[sIdx][4]; // center chip fallback
        }
        VoxelShape combined = Shapes.empty();
        for (int s = 0; s < MAX_SLOTS; s++) {
            if ((masked & (1 << s)) != 0) {
                combined = Shapes.or(combined, SLOT_SHAPES[sIdx][s]);
            }
        }
        return combined;
    }

    /**
     * Exact local [0..1]^3 wire terminal pin position on the exposed face of chip {@code slot}.
     */
    public static Vec3 getSlotAnchorLocal(BlockState state, int slot) {
        int clamped = clampSlot(slot);
        int col = clamped % GRID_SIZE;
        int row = clamped / GRID_SIZE;
        double u = CELL_CENTER[col];
        double v = CELL_CENTER[row];
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        Direction facing = state.getValue(AbstractWireBlock.FACING);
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

    /**
     * Converts a world-space hit position into surface coordinates {@code (u, v) in [0, 1]^2}.
     */
    public static double[] toSurfaceUV(AttachFace face, Direction facing, BlockPos pos, Vec3 hitLocation) {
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

    public static int uvToCell(double u, double v) {
        int col = u < (1.0 / 3.0) ? 0 : (u < (2.0 / 3.0) ? 1 : 2);
        int row = v < (1.0 / 3.0) ? 0 : (v < (2.0 / 3.0) ? 1 : 2);
        return row * GRID_SIZE + col;
    }

    /**
     * Resolves which occupied slot (0..8) the player's raycast hit.
     */
    public static int getHitSlot(AttachFace face, Direction facing, int occupiedMask, BlockPos pos, Vec3 hitLocation) {
        double[] uv = toSurfaceUV(face, facing, pos, hitLocation);
        double u = uv[0];
        double v = uv[1];
        int direct = uvToCell(u, v);
        if (isSlotSet(occupiedMask, direct)) {
            return direct;
        }
        int bestSlot = firstOccupiedSlot(occupiedMask);
        double bestDistSqr = Double.MAX_VALUE;
        for (int s = 0; s < MAX_SLOTS; s++) {
            if (!isSlotSet(occupiedMask, s)) {
                continue;
            }
            double cu = CELL_CENTER[s % GRID_SIZE];
            double cv = CELL_CENTER[s / GRID_SIZE];
            double d = (u - cu) * (u - cu) + (v - cv) * (v - cv);
            if (d < bestDistSqr) {
                bestDistSqr = d;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    /**
     * Resolves which empty slot (0..8) should receive a newly placed chip, or {@code -1} if all 9 slots are full.
     */
    public static int getEmptyPlacementSlot(AttachFace face, Direction facing, int occupiedMask, BlockPos pos, Vec3 clickLocation) {
        if ((occupiedMask & ALL_SLOTS_MASK) == ALL_SLOTS_MASK) {
            return -1;
        }
        double[] uv = toSurfaceUV(face, facing, pos, clickLocation);
        double u = uv[0];
        double v = uv[1];
        int direct = uvToCell(u, v);
        if (!isSlotSet(occupiedMask, direct)) {
            return direct;
        }
        int bestSlot = -1;
        double bestDistSqr = Double.MAX_VALUE;
        for (int s = 0; s < MAX_SLOTS; s++) {
            if (isSlotSet(occupiedMask, s)) {
                continue;
            }
            double cu = CELL_CENTER[s % GRID_SIZE];
            double cv = CELL_CENTER[s / GRID_SIZE];
            double d = (u - cu) * (u - cu) + (v - cv) * (v - cv);
            if (d < bestDistSqr) {
                bestDistSqr = d;
                bestSlot = s;
            }
        }
        return bestSlot;
    }

    /**
     * Checks whether a click onto {@code clickedFace} matches the surface orientation of an existing chip block.
     */
    public static boolean matchesClickedSurface(BlockState state, Direction clickedFace) {
        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        if (clickedFace == Direction.UP) {
            return face == AttachFace.FLOOR;
        }
        if (clickedFace == Direction.DOWN) {
            return face == AttachFace.CEILING;
        }
        return face == AttachFace.WALL && state.getValue(AbstractWireBlock.FACING) == clickedFace;
    }
}

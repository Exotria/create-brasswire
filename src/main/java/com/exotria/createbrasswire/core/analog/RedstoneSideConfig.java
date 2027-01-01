package com.exotria.createbrasswire.core.analog;

/**
 * Pure-Java side-selection and multi-bridge signal aggregation math for the Analog Redstone Bridge.
 *
 * <p>Sides are stored relative to the 3x3 circuit board's mounted surface ({@link RelativeSide}) so
 * configurations stay intuitive on walls, floors, and ceilings and automatically rotate cleanly
 * across Create Schematics and Sable contraptions.
 */
public final class RedstoneSideConfig {

    public static final int MASK_NONE = 0;
    public static final int MASK_BACK = 1 << 0;
    public static final int MASK_FRONT = 1 << 1;
    public static final int MASK_TOP = 1 << 2;
    public static final int MASK_BOTTOM = 1 << 3;
    public static final int MASK_LEFT = 1 << 4;
    public static final int MASK_RIGHT = 1 << 5;
    public static final int MASK_ALL = 0x3F;

    /** Default input mask for Split (Read + Write) mode: reads the supporting block behind the chip. */
    public static final int DEFAULT_SPLIT_INPUT_MASK = MASK_BACK;
    /** Default output mask for Split (Read + Write) mode: emits outward from the chip face. */
    public static final int DEFAULT_SPLIT_OUTPUT_MASK = MASK_FRONT;

    private RedstoneSideConfig() {}

    /**
     * Board-relative face directions (bit index 0..5).
     */
    public enum RelativeSide {
        BACK(0, "Back", "back"),
        FRONT(1, "Front", "front"),
        TOP(2, "Top", "top"),
        BOTTOM(3, "Bot", "bottom"),
        LEFT(4, "Left", "left"),
        RIGHT(5, "Right", "right");

        private final int bitIndex;
        private final String shortLabel;
        private final String serializedName;

        RelativeSide(int bitIndex, String shortLabel, String serializedName) {
            this.bitIndex = bitIndex;
            this.shortLabel = shortLabel;
            this.serializedName = serializedName;
        }

        public int bit() {
            return 1 << bitIndex;
        }

        public String shortLabel() {
            return shortLabel;
        }

        public String serializedName() {
            return serializedName;
        }
    }

    /**
     * Platform-agnostic equivalent of Minecraft's 6 world {@code Direction}s.
     */
    public enum WorldSide {
        DOWN("D"),
        UP("U"),
        NORTH("N"),
        SOUTH("S"),
        WEST("W"),
        EAST("E");

        private final String compassLetter;

        WorldSide(String compassLetter) {
            this.compassLetter = compassLetter;
        }

        public String compassLetter() {
            return compassLetter;
        }

        public WorldSide opposite() {
            return switch (this) {
                case DOWN -> UP;
                case UP -> DOWN;
                case NORTH -> SOUTH;
                case SOUTH -> NORTH;
                case WEST -> EAST;
                case EAST -> WEST;
            };
        }

        /** Clockwise rotation around +Y (matching Minecraft's {@code Direction#getClockWise}). */
        public WorldSide clockwiseY() {
            return switch (this) {
                case NORTH -> EAST;
                case EAST -> SOUTH;
                case SOUTH -> WEST;
                case WEST -> NORTH;
                default -> this;
            };
        }

        /** Counter-clockwise rotation around +Y (matching Minecraft's {@code Direction#getCounterClockWise}). */
        public WorldSide counterClockwiseY() {
            return switch (this) {
                case NORTH -> WEST;
                case WEST -> SOUTH;
                case SOUTH -> EAST;
                case EAST -> NORTH;
                default -> this;
            };
        }
    }

    /**
     * Platform-agnostic equivalent of Minecraft's {@code AttachFace}.
     */
    public enum SurfaceMount {
        FLOOR,
        CEILING,
        WALL
    }

    public static int sanitizeMask(int mask) {
        return mask & MASK_ALL;
    }

    public static boolean hasSide(int mask, RelativeSide side) {
        return side != null && (mask & side.bit()) != 0;
    }

    public static int toggleSide(int mask, RelativeSide side) {
        if (side == null) {
            return sanitizeMask(mask);
        }
        return sanitizeMask(mask ^ side.bit());
    }

    /**
     * Maps a board-relative side to its world cardinal direction for any {@code (mount, horizontalFacing)}.
     * Guaranteed 1-to-1 bijection across all 12 valid orientations.
     */
    public static WorldSide resolveWorldSide(SurfaceMount mount, WorldSide horizontalFacing, RelativeSide side) {
        WorldSide facing = normalizeHorizontal(horizontalFacing);
        return switch (mount == null ? SurfaceMount.WALL : mount) {
            case WALL -> switch (side) {
                case BACK -> facing.opposite();
                case FRONT -> facing;
                case TOP -> WorldSide.UP;
                case BOTTOM -> WorldSide.DOWN;
                case LEFT -> facing.clockwiseY();
                case RIGHT -> facing.counterClockwiseY();
            };
            case FLOOR -> switch (side) {
                case BACK -> WorldSide.DOWN;
                case FRONT -> WorldSide.UP;
                case TOP -> facing.opposite();
                case BOTTOM -> facing;
                case LEFT -> facing.clockwiseY();
                case RIGHT -> facing.counterClockwiseY();
            };
            case CEILING -> switch (side) {
                case BACK -> WorldSide.UP;
                case FRONT -> WorldSide.DOWN;
                case TOP -> facing.opposite();
                case BOTTOM -> facing;
                case LEFT -> facing.clockwiseY();
                case RIGHT -> facing.counterClockwiseY();
            };
        };
    }

    /**
     * Inverse of {@link #resolveWorldSide(SurfaceMount, WorldSide, RelativeSide)}.
     */
    public static RelativeSide resolveRelativeSide(SurfaceMount mount, WorldSide horizontalFacing, WorldSide worldSide) {
        if (worldSide == null) {
            return RelativeSide.FRONT;
        }
        for (RelativeSide rel : RelativeSide.values()) {
            if (resolveWorldSide(mount, horizontalFacing, rel) == worldSide) {
                return rel;
            }
        }
        return RelativeSide.FRONT;
    }

    /**
     * Returns whether a bridge configured with {@code inputMask} should read Redstone from {@code side}.
     */
    public static boolean allowsInputOn(boolean isWriteOnly, int inputMask, RelativeSide side) {
        return !isWriteOnly && hasSide(inputMask, side);
    }

    /**
     * Returns whether a bridge configured with {@code outputMask} should emit Redstone toward {@code side}.
     */
    public static boolean allowsOutputOn(boolean isReadOnly, int outputMask, RelativeSide side) {
        return !isReadOnly && hasSide(outputMask, side);
    }

    /**
     * Returns whether Redstone dust on {@code side} should visually connect to this bridge.
     */
    public static boolean canConnectOn(boolean isReadOnly, boolean isWriteOnly, int inputMask, int outputMask, RelativeSide side) {
        return allowsInputOn(isWriteOnly, inputMask, side) || allowsOutputOn(isReadOnly, outputMask, side);
    }

    /**
     * Strongest-signal-wins combiner for multiple Analog Redstone Bridges sharing a 3x3 chip block.
     */
    public static int combineStrongestSignal(int currentBest, int candidate) {
        int clampedA = clampStrength(currentBest);
        int clampedB = clampStrength(candidate);
        return Math.max(clampedA, clampedB);
    }

    /**
     * Strongest-signal-wins combiner across an arbitrary list of bridge slot outputs on one face.
     */
    public static int combineStrongestSignals(int... strengths) {
        int best = 0;
        if (strengths != null) {
            for (int s : strengths) {
                best = combineStrongestSignal(best, s);
            }
        }
        return best;
    }

    public static int clampStrength(int strength) {
        return Math.max(0, Math.min(15, strength));
    }

    /**
     * Formats a concise human-readable summary of enabled sides (e.g., {@code "All"}, {@code "None"}, or {@code "Back, Left"}).
     */
    public static String formatMaskSummary(int mask) {
        int clean = sanitizeMask(mask);
        if (clean == MASK_NONE) {
            return "None";
        }
        if (clean == MASK_ALL) {
            return "All";
        }
        StringBuilder sb = new StringBuilder();
        for (RelativeSide side : RelativeSide.values()) {
            if (hasSide(clean, side)) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(side.shortLabel());
            }
        }
        return sb.toString();
    }

    private static WorldSide normalizeHorizontal(WorldSide facing) {
        if (facing == WorldSide.NORTH || facing == WorldSide.SOUTH
                || facing == WorldSide.WEST || facing == WorldSide.EAST) {
            return facing;
        }
        return WorldSide.NORTH;
    }
}

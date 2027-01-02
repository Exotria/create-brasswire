package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.HitResult;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFace;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.MountFacing;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PanelStyle;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PlacementDepth;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Interactive Bento {@code 12 × 12} touchscreen panel block supporting both opaque Brass CRT
 * and tintable Transparent HUD Glass styles at three mounting depths ({@code Back}, {@code Middle},
 * {@code Front}) for airship windshields and cockpit consoles.
 *
 * <p>Uses zero idle {@code BlockEntityTicker}: momentary touch pulses wake up on demand via
 * {@code LevelWireGraphHost#requestActiveTick(BlockPos)} and sleep at {@code 0} CPU when idle.
 */
public class WireTouchscreenBlock extends AbstractWireBlock {

    public enum StyleProp implements StringRepresentable {
        CRT("crt", PanelStyle.BRASS_CRT),
        GLASS("glass", PanelStyle.HUD_GLASS);

        private final String name;
        private final PanelStyle model;

        StyleProp(String name, PanelStyle model) {
            this.name = name;
            this.model = model;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        public PanelStyle toModel() {
            return model;
        }

        public static StyleProp fromModel(PanelStyle style) {
            return style == PanelStyle.HUD_GLASS ? GLASS : CRT;
        }
    }

    public enum DepthProp implements StringRepresentable {
        BACK("back", PlacementDepth.BACK),
        MIDDLE("middle", PlacementDepth.MIDDLE),
        FRONT("front", PlacementDepth.FRONT);

        private final String name;
        private final PlacementDepth model;

        DepthProp(String name, PlacementDepth model) {
            this.name = name;
            this.model = model;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        public PlacementDepth toModel() {
            return model;
        }

        public static DepthProp fromModel(PlacementDepth depth) {
            if (depth == PlacementDepth.MIDDLE) return MIDDLE;
            if (depth == PlacementDepth.FRONT) return FRONT;
            return BACK;
        }
    }

    public static final EnumProperty<StyleProp> STYLE = EnumProperty.create("style", StyleProp.class);
    public static final EnumProperty<DepthProp> DEPTH = EnumProperty.create("depth", DepthProp.class);

    // Exact 2px slab shapes for all 3 faces x 4 facings x 3 depths
    private static final VoxelShape FLOOR_BACK = Block.box(0, 0, 0, 16, 2, 16);
    private static final VoxelShape FLOOR_MID = Block.box(0, 7, 0, 16, 9, 16);
    private static final VoxelShape FLOOR_FRONT = Block.box(0, 14, 0, 16, 16, 16);

    private static final VoxelShape CEIL_BACK = Block.box(0, 14, 0, 16, 16, 16);
    private static final VoxelShape CEIL_MID = Block.box(0, 7, 0, 16, 9, 16);
    private static final VoxelShape CEIL_FRONT = Block.box(0, 0, 0, 16, 2, 16);

    private static final VoxelShape NORTH_BACK = Block.box(0, 0, 14, 16, 16, 16);
    private static final VoxelShape NORTH_MID = Block.box(0, 0, 7, 16, 16, 9);
    private static final VoxelShape NORTH_FRONT = Block.box(0, 0, 0, 16, 16, 2);

    private static final VoxelShape SOUTH_BACK = Block.box(0, 0, 0, 16, 16, 2);
    private static final VoxelShape SOUTH_MID = Block.box(0, 0, 7, 16, 16, 9);
    private static final VoxelShape SOUTH_FRONT = Block.box(0, 0, 14, 16, 16, 16);

    private static final VoxelShape WEST_BACK = Block.box(14, 0, 0, 16, 16, 16);
    private static final VoxelShape WEST_MID = Block.box(7, 0, 0, 9, 16, 16);
    private static final VoxelShape WEST_FRONT = Block.box(0, 0, 0, 2, 16, 16);

    private static final VoxelShape EAST_BACK = Block.box(0, 0, 0, 2, 16, 16);
    private static final VoxelShape EAST_MID = Block.box(7, 0, 0, 9, 16, 16);
    private static final VoxelShape EAST_FRONT = Block.box(14, 0, 0, 16, 16, 16);

    public WireTouchscreenBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(STYLE, StyleProp.CRT)
                .setValue(DEPTH, DepthProp.BACK));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(STYLE, DEPTH);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        AttachFace face = state.getValue(FACE);
        DepthProp depth = state.getValue(DEPTH);
        if (face == AttachFace.FLOOR) {
            return switch (depth) {
                case MIDDLE -> FLOOR_MID;
                case FRONT -> FLOOR_FRONT;
                case BACK -> FLOOR_BACK;
            };
        }
        if (face == AttachFace.CEILING) {
            return switch (depth) {
                case MIDDLE -> CEIL_MID;
                case FRONT -> CEIL_FRONT;
                case BACK -> CEIL_BACK;
            };
        }
        Direction facing = state.getValue(FACING);
        return switch (facing) {
            case NORTH -> switch (depth) {
                case MIDDLE -> NORTH_MID;
                case FRONT -> NORTH_FRONT;
                case BACK -> NORTH_BACK;
            };
            case SOUTH -> switch (depth) {
                case MIDDLE -> SOUTH_MID;
                case FRONT -> SOUTH_FRONT;
                case BACK -> SOUTH_BACK;
            };
            case WEST -> switch (depth) {
                case MIDDLE -> WEST_MID;
                case FRONT -> WEST_FRONT;
                case BACK -> WEST_BACK;
            };
            default -> switch (depth) {
                case MIDDLE -> EAST_MID;
                case FRONT -> EAST_FRONT;
                case BACK -> EAST_BACK;
            };
        };
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WireTouchscreenBlockEntity(pos, state);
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
        if (!(level.getBlockEntity(pos) instanceof WireTouchscreenBlockEntity touchBe)) {
            return InteractionResult.PASS;
        }
        WireTouchscreenBlockEntity master = touchBe.resolveSpanMaster();
        BlockPos masterPos = master.getBlockPos();
        if (player.isShiftKeyDown()) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                ClientScreenOpener.openTouchscreenConfig(masterPos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        Vec3 hit = hitResult.getLocation();
        double lx = hit.x - pos.getX();
        double ly = hit.y - pos.getY();
        double lz = hit.z - pos.getZ();
        double[] uv = com.exotria.createbrasswire.core.screen.ScreenSpanLayout.projectSpannedHitToCanvasUv(
                toMountFace(state.getValue(FACE)),
                toMountFacing(state.getValue(FACING)),
                touchBe.getSpanTileCol(),
                touchBe.getSpanTileRow(),
                master.getSpanWidth(),
                master.getSpanHeight(),
                master.getDocument().scaleMode(),
                lx, ly, lz
        );
        if (uv != null) {
            HitResult hr = BentoCanvasLayout.hitTest(master.getDocument().page(master.getActivePage()), uv[0], uv[1]);
            if (hr != null && (hr.widget().kind() == WidgetKind.FOCUS_BUTTON || hr.widget().kind() == WidgetKind.CAMERA_LINK)) {
                // Player-local focus mode: zero wire fires and no other player is affected
                if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                    ClientScreenOpener.openTouchscreenFocus(masterPos);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }

        if (!level.isClientSide) {
            master.handleSpannedSurfaceClick(touchBe.getSpanTileCol(), touchBe.getSpanTileRow(), lx, ly, lz, player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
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
            BlockPos targetPos = pos;
            if (level.getBlockEntity(pos) instanceof WireTouchscreenBlockEntity touchBe) {
                targetPos = touchBe.resolveSpanMaster().getBlockPos();
            }
            ClientScreenOpener.openTouchscreenConfig(targetPos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!state.is(newState.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel sl) {
            ScreenSpanManager.recomputeNeighbors(sl, pos, state);
        }
    }

    public static MountFace toMountFace(AttachFace face) {
        if (face == AttachFace.FLOOR) return MountFace.FLOOR;
        if (face == AttachFace.CEILING) return MountFace.CEILING;
        return MountFace.WALL;
    }

    public static MountFacing toMountFacing(Direction facing) {
        if (facing == null) return MountFacing.NORTH;
        return switch (facing) {
            case SOUTH -> MountFacing.SOUTH;
            case WEST -> MountFacing.WEST;
            case EAST -> MountFacing.EAST;
            default -> MountFacing.NORTH;
        };
    }
}

package com.exotria.createbrasswire.content.cockpit;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.analog.ControlHardwareModifiersNbt;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.core.analog.ControlHardwareModifiers;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Full-block configurable cockpit pushbutton with physical plunger travel, independent {@code Lamp}
 * illumination, RGB tinting, and optional Safety Guard / Spring-Return / Keyed Lock modifiers.
 */
public class CockpitButtonBlock extends AbstractWireBlock {

    public static final BooleanProperty PRESSED = BooleanProperty.create("pressed");
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public static final BooleanProperty GUARDED = BooleanProperty.create("guarded");

    private static final VoxelShape FLOOR_SHAPE = Block.box(0, 0, 0, 16, 8, 16);
    private static final VoxelShape CEILING_SHAPE = Block.box(0, 8, 0, 16, 16, 16);
    private static final VoxelShape WALL_NORTH_SHAPE = Block.box(0, 0, 8, 16, 16, 16);
    private static final VoxelShape WALL_SOUTH_SHAPE = Block.box(0, 0, 0, 16, 16, 8);
    private static final VoxelShape WALL_WEST_SHAPE = Block.box(8, 0, 0, 16, 16, 16);
    private static final VoxelShape WALL_EAST_SHAPE = Block.box(0, 0, 0, 8, 16, 16);

    public CockpitButtonBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(PRESSED, false)
                .setValue(LIT, false)
                .setValue(GUARDED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PRESSED, LIT, GUARDED);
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CockpitButtonBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!(level.getBlockEntity(pos) instanceof CockpitButtonBlockEntity btnBe)) {
            return InteractionResult.PASS;
        }
        boolean openConfig = player.isShiftKeyDown();
        if (openConfig) {
            ControlHardwareModifiers mods = btnBe.getHardwareModifiers();
            boolean closingOpenGuard = mods.safetyGuard() && btnBe.isGuardOpen();
            boolean togglingKey = mods.keyedLock() && ControlHardwareModifiersNbt.isHoldingMatchingKey(player, mods);
            if (closingOpenGuard || togglingKey) {
                openConfig = false;
            }
        }
        if (openConfig) {
            if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
                ClientScreenOpener.openCockpitButtonConfig(pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return btnBe.onActivate(player);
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
            ClientScreenOpener.openCockpitButtonConfig(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

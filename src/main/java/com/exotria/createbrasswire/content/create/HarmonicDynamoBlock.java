package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.kinetic.HarmonicDynamoLogic;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Vintage spinning-coil electromagnet block driven by Create rotational power (SU/RPM) that
 * supplies a local magnetic field bus and charges Resonant Capacitors in its Pure Field state.
 *
 * <p>Front face ({@link #HORIZONTAL_FACING}) displays the analog field needle, Pure Field lamp,
 * and glowing coils; rear face ({@link #HORIZONTAL_FACING}{@code .getOpposite()}) accepts a
 * single Create shaft input.
 */
public class HarmonicDynamoBlock extends HorizontalKineticBlock implements IBE<HarmonicDynamoBlockEntity> {

    public enum FieldVisualState implements StringRepresentable {
        OFF("off"),
        ACTIVE("active"),
        PURE("pure"),
        NOISY("noisy");

        private final String serializedName;

        FieldVisualState(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }

        public static FieldVisualState fromTier(HarmonicDynamoLogic.VisualTier tier) {
            if (tier == null) {
                return OFF;
            }
            return switch (tier) {
                case OFF -> OFF;
                case ACTIVE -> ACTIVE;
                case PURE -> PURE;
                case NOISY -> NOISY;
            };
        }
    }

    public static final EnumProperty<FieldVisualState> FIELD_STATE =
            EnumProperty.create("field_state", FieldVisualState.class);

    public HarmonicDynamoBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FIELD_STATE, FieldVisualState.OFF));
    }

    public static int lightLevelForState(BlockState state) {
        if (!state.hasProperty(FIELD_STATE)) {
            return 0;
        }
        return switch (state.getValue(FIELD_STATE)) {
            case OFF -> 0;
            case ACTIVE -> 5;
            case NOISY -> 8;
            case PURE -> 10;
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FIELD_STATE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction preferred = getPreferredHorizontalFacing(context);
        boolean sneaking = context.getPlayer() != null && context.getPlayer().isShiftKeyDown();
        Direction facing = (!sneaking && preferred != null)
                ? preferred.getOpposite()
                : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(HORIZONTAL_FACING, facing);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(HORIZONTAL_FACING).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(HORIZONTAL_FACING).getOpposite();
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
        if (stack.getItem() instanceof ResonantCapacitorItem
                && level.getBlockEntity(pos) instanceof HarmonicDynamoBlockEntity dynamo) {
            if (dynamo.tryInsertCapacitor(stack, player)) {
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hitResult);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.getBlockEntity(pos) instanceof HarmonicDynamoBlockEntity dynamo) {
            if (dynamo.tryExtractCapacitor(player)) {
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return super.useWithoutItem(state, level, pos, player, hitResult);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof HarmonicDynamoBlockEntity dynamo) {
            ItemStack held = dynamo.getCapacitorStack();
            if (!held.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, held.copy());
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public Class<HarmonicDynamoBlockEntity> getBlockEntityClass() {
        return HarmonicDynamoBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends HarmonicDynamoBlockEntity> getBlockEntityType() {
        return ModBlockEntities.HARMONIC_DYNAMO.get();
    }
}

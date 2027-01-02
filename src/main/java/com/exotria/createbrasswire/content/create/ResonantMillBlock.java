package com.exotria.createbrasswire.content.create;

import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Create-driven Resonant Millstone that exposes {@code OreFreq} for incoming Raw Resonant Ore
 * chunks and rewards matching shaft RPM to {@code Clamp(OreFreq * 2 + 16, 32, 128)} with
 * 3× Resonant Dust and a 25% chance at an intact Resonant Crystal Cluster.
 */
public class ResonantMillBlock extends KineticBlock implements IBE<ResonantMillBlockEntity>, ICogWheel {

    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    public static final BooleanProperty MATCHED = BooleanProperty.create("matched");

    public ResonantMillBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false).setValue(MATCHED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ACTIVE, MATCHED);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return Direction.Axis.Y;
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == Direction.DOWN;
    }

    @Override
    public void updateEntityAfterFallOn(BlockGetter level, Entity entity) {
        super.updateEntityAfterFallOn(level, entity);
        if (entity.level().isClientSide || !(entity instanceof ItemEntity itemEntity) || !itemEntity.isAlive()) {
            return;
        }
        ItemStack stack = itemEntity.getItem();
        if (!(stack.getItem() instanceof RawResonantOreItem)) {
            return;
        }
        BlockPos pos = entity.blockPosition();
        ResonantMillBlockEntity mill = level.getBlockEntity(pos) instanceof ResonantMillBlockEntity found
                ? found
                : (level.getBlockEntity(pos.below()) instanceof ResonantMillBlockEntity belowFound ? belowFound : null);
        if (mill == null) {
            return;
        }
        ItemStack remaining = mill.insertOreFromWorld(stack);
        if (remaining.isEmpty()) {
            itemEntity.discard();
        } else {
            itemEntity.setItem(remaining);
        }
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
        if (stack.getItem() instanceof RawResonantOreItem
                && level.getBlockEntity(pos) instanceof ResonantMillBlockEntity mill) {
            if (mill.tryInsertOre(stack, player)) {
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
        if (level.getBlockEntity(pos) instanceof ResonantMillBlockEntity mill) {
            if (mill.tryExtractOutputs(player)) {
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return super.useWithoutItem(state, level, pos, player, hitResult);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ResonantMillBlockEntity mill) {
            mill.dropContents();
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public Class<ResonantMillBlockEntity> getBlockEntityClass() {
        return ResonantMillBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ResonantMillBlockEntity> getBlockEntityType() {
        return ModBlockEntities.RESONANT_MILL.get();
    }
}

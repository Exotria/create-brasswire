package com.exotria.createbrasswire.content.base;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Base wall/floor/ceiling 3x3 compact chip-grid block for all Create: Brasswire logic and I/O nodes.
 */
public abstract class AbstractWireBlock extends Block implements EntityBlock, SpecialBlockItemRequirement {

    public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    protected AbstractWireBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACE, AttachFace.FLOOR)
                .setValue(FACING, Direction.NORTH));
    }

    /**
     * Create Schematicannon synergy: aggregates all occupied 3x3 slots into stackable
     * Tier 1 / Tier 2 / Tier 3 Blank Chip substrate requirements so circuits print cleanly
     * without forcing players to pre-craft dozens of niche gate items.
     */
    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity blockEntity) {
        if (blockEntity instanceof AbstractWireBlockEntity wireBe) {
            EnumMap<com.exotria.createbrasswire.core.tool.ChipTier, Integer> counts =
                    new EnumMap<>(com.exotria.createbrasswire.core.tool.ChipTier.class);
            int maxSlots = Math.min(ChipGridGeometry.MAX_SLOTS, wireBe.getSlotCount());
            for (int s = 0; s < maxSlots; s++) {
                if (wireBe.isSlotOccupied(s)) {
                    com.exotria.createbrasswire.core.tool.ChipTier tier = wireBe.getSlotChipTier(s);
                    counts.merge(tier, 1, Integer::sum);
                }
            }
            if (!counts.isEmpty()) {
                List<ItemStack> stacks = new ArrayList<>(counts.size());
                for (Map.Entry<com.exotria.createbrasswire.core.tool.ChipTier, Integer> entry : counts.entrySet()) {
                    stacks.add(new ItemStack(
                            com.exotria.createbrasswire.content.tool.ToolgunMagazine.blankChipItem(entry.getKey()),
                            entry.getValue()
                    ));
                }
                return new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, stacks);
            }
        }
        return new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, this.asItem());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (!level.isClientSide && BrasswireConfig.SERVER_SPEC.isLoaded()) {
            int maxPerChunk = BrasswireConfig.SERVER.maxWireNodesPerChunk.get();
            if (maxPerChunk > 0 && countWireNodesInChunk(level, pos) >= maxPerChunk) {
                Player player = ctx.getPlayer();
                if (player != null) {
                    player.displayClientMessage(
                            Component.translatable("message.create_brasswire.chunk_node_limit", maxPerChunk),
                            true
                    );
                }
                return null;
            }
        }

        Direction clickedFace = ctx.getClickedFace();
        AttachFace attachFace;
        Direction facing;
        if (clickedFace == Direction.UP) {
            attachFace = AttachFace.FLOOR;
            facing = ctx.getHorizontalDirection().getOpposite();
        } else if (clickedFace == Direction.DOWN) {
            attachFace = AttachFace.CEILING;
            facing = ctx.getHorizontalDirection().getOpposite();
        } else {
            attachFace = AttachFace.WALL;
            facing = clickedFace;
        }
        return this.defaultBlockState().setValue(FACE, attachFace).setValue(FACING, facing);
    }

    private static int countWireNodesInChunk(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return 0;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        int count = 0;
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be instanceof AbstractWireBlockEntity wireBe) {
                count += Math.max(1, wireBe.getOccupiedCount());
            }
        }
        return count;
    }

    /**
     * Resolves which occupied 3x3 chip slot (0..8) a world hit point corresponds to.
     */
    public static int resolveHitSlot(BlockState state, BlockGetter level, BlockPos pos, Vec3 hitLocation) {
        if (!(state.getBlock() instanceof AbstractWireBlock)) {
            return 0;
        }
        int mask = 1;
        if (level != null && level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
            mask = be.getOccupiedMask();
        }
        return ChipGridGeometry.getHitSlot(
                state.getValue(FACE),
                state.getValue(FACING),
                mask,
                pos,
                hitLocation
        );
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = (1 << 4);
        if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
            mask = be.getOccupiedMask();
        }
        return ChipGridGeometry.getCombinedShape(state, mask);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /**
     * When breaking a block that holds multiple chips on its 3x3 surface, removes ONLY the single
     * chip the player is aiming at so the remaining wired chips stay intact.
     */
    @Override
    public boolean onDestroyedByPlayer(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            boolean willHarvest,
            FluidState fluid
    ) {
        if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be && be.getOccupiedCount() > 1) {
            HitResult hit = player.pick(Math.max(5.0, player.blockInteractionRange() + 1.0), 0.0f, false);
            Vec3 hitLoc = hit instanceof BlockHitResult bhr && bhr.getBlockPos().equals(pos)
                    ? bhr.getLocation()
                    : Vec3.atCenterOf(pos);
            int slot = resolveHitSlot(state, level, pos, hitLoc);
            if (!level.isClientSide) {
                ItemStack drop = be.removeChipSlot(slot);
                if (!drop.isEmpty() && willHarvest && !player.getAbilities().instabuild) {
                    Block.popResource(level, pos, drop);
                }
            }
            return false; // Keep block alive for the remaining chips!
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        BlockEntity be = builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (be instanceof AbstractWireBlockEntity wireBe) {
            List<ItemStack> drops = wireBe.collectAllSlotDrops();
            if (!drops.isEmpty()) {
                return drops;
            }
        }
        List<ItemStack> fallback = new ArrayList<>(1);
        fallback.add(new ItemStack(this.asItem()));
        return fallback;
    }

    @Override
    public ItemStack getCloneItemStack(
            BlockState state,
            HitResult target,
            LevelReader level,
            BlockPos pos,
            Player player
    ) {
        if (level.getBlockEntity(pos) instanceof AbstractWireBlockEntity be) {
            Vec3 hitLoc = target != null ? target.getLocation() : Vec3.atCenterOf(pos);
            int slot = resolveHitSlot(state, level, pos, hitLoc);
            ItemStack picked = be.getCloneItemForSlot(slot);
            if (!picked.isEmpty()) {
                return picked;
            }
        }
        return new ItemStack(this.asItem());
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
        if (player.getMainHandItem().getItem() instanceof WiringToolItem) {
            return InteractionResult.PASS;
        }
        return onNodeActivated(state, level, pos, player, hitResult);
    }

    protected InteractionResult onNodeActivated(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        return InteractionResult.PASS;
    }

    /**
     * Invoked when the player plain Right-clicks this block with the Brass Toolgun in
     * {@link com.exotria.createbrasswire.core.tool.ToolgunMode#CONFIGURE} mode.
     * Defaults to {@link #onNodeActivated}, while interactive nodes like buttons override this
     * to open their configuration UI directly without triggering a press.
     */
    public InteractionResult onToolgunConfigure(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        return onNodeActivated(state, level, pos, player, hitResult);
    }
}

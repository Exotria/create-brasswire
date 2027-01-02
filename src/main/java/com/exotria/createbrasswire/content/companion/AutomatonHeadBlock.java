package com.exotria.createbrasswire.content.companion;

import com.exotria.createbrasswire.content.punchcard.BrassPunchcardItem;
import com.exotria.createbrasswire.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Priority 5B {@code Salvaged Automaton Head} ({@code automaton_head}) and craftable
 * {@code Replica Automaton Head} ({@code replica_automaton_head}).
 *
 * <p>Interactions:
 * <ul>
 *   <li>Bare-hand Right-Click: starts/cycles Self-Test Bounties or displays live companion status.</li>
 *   <li>Shift + Right-Click (bare hand): cycles companion mode ({@code NORMAL -> BOUNTY -> SENTINEL -> ARCHIVE}).</li>
 *   <li>Right-Click with Brass Punchcard: stamps this head's {@code HeadID} + latest decoded Makers bearing
 *       onto a blank card, or syncs a Replica Head's {@code HeadID} from an already-stamped HeadID card.</li>
 * </ul>
 */
public class AutomatonHeadBlock extends Block implements EntityBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LIT = BooleanProperty.create("lit");

    private final boolean replica;

    public AutomatonHeadBlock(Properties properties, boolean replica) {
        super(properties);
        this.replica = replica;
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, false));
    }

    public boolean isReplica() {
        return replica;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(LIT, false);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        if (stack.getItem() instanceof BrassPunchcardItem
                && level.getBlockEntity(pos) instanceof AutomatonHeadBlockEntity be) {
            if (!level.isClientSide) {
                be.handlePunchcardInteraction(player, stack);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        if (level.getBlockEntity(pos) instanceof AutomatonHeadBlockEntity be) {
            if (!level.isClientSide) {
                be.handleBareHandInteraction(player);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AutomatonHeadBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.AUTOMATON_HEAD.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof AutomatonHeadBlockEntity head) {
                head.serverTick();
            }
        };
    }
}

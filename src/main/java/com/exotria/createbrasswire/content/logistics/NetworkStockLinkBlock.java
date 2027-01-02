package com.exotria.createbrasswire.content.logistics;

import com.exotria.createbrasswire.client.ClientScreenOpener;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.exotria.createbrasswire.core.logistics.NetworkStockLinkLogic;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Compact surface-mounted read-only storage bridge ("Anti-Level Emitter").
 *
 * <p>Attaches directly to a Create Stock Link / Logistically Linked block, any NeoForge
 * {@code ItemHandler} container (including Create Item Vaults), or any optional storage backend
 * (AE2, RS2). Accepts a dynamic {@code Query (ItemFilter / String)} wire input and outputs
 * {@code InStock}, {@code Craftable}, and {@code Crafting} from a shared 1-snapshot/sec cache.
 */
public class NetworkStockLinkBlock extends AbstractWireBlock {

    public enum LinkStateProperty implements StringRepresentable {
        UNLINKED("unlinked"),
        ONLINE("online"),
        IN_STOCK("in_stock"),
        CRAFTING("crafting");

        private final String serializedName;

        LinkStateProperty(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }

        public static LinkStateProperty fromLogic(NetworkStockLinkLogic.LinkVisualState state) {
            if (state == null) {
                return UNLINKED;
            }
            return switch (state) {
                case UNLINKED -> UNLINKED;
                case ONLINE -> ONLINE;
                case IN_STOCK -> IN_STOCK;
                case CRAFTING -> CRAFTING;
            };
        }
    }

    public static final EnumProperty<LinkStateProperty> LINK_STATE =
            EnumProperty.create("link_state", LinkStateProperty.class);

    private static final VoxelShape FLOOR_SHAPE = Block.box(2, 0, 2, 14, 5, 14);
    private static final VoxelShape CEILING_SHAPE = Block.box(2, 11, 2, 14, 16, 14);
    private static final VoxelShape WALL_NORTH_SHAPE = Block.box(2, 2, 11, 14, 14, 16);
    private static final VoxelShape WALL_SOUTH_SHAPE = Block.box(2, 2, 0, 14, 14, 5);
    private static final VoxelShape WALL_WEST_SHAPE = Block.box(11, 2, 2, 16, 14, 14);
    private static final VoxelShape WALL_EAST_SHAPE = Block.box(0, 2, 2, 5, 14, 14);

    public NetworkStockLinkBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LINK_STATE, LinkStateProperty.UNLINKED));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LINK_STATE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        AttachFace face = state.getValue(FACE);
        if (face == AttachFace.FLOOR) {
            return FLOOR_SHAPE;
        }
        if (face == AttachFace.CEILING) {
            return CEILING_SHAPE;
        }
        return switch (state.getValue(FACING)) {
            case NORTH -> WALL_NORTH_SHAPE;
            case SOUTH -> WALL_SOUTH_SHAPE;
            case WEST -> WALL_WEST_SHAPE;
            default -> WALL_EAST_SHAPE;
        };
    }

    /**
     * Returns the direction pointing from this block into the backing storage/network block it is
     * mounted against.
     */
    public static Direction getAttachedDirection(BlockState state) {
        AttachFace face = state.getValue(FACE);
        if (face == AttachFace.FLOOR) {
            return Direction.DOWN;
        }
        if (face == AttachFace.CEILING) {
            return Direction.UP;
        }
        return state.getValue(FACING).getOpposite();
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity blockEntity) {
        return new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, this.asItem());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NetworkStockLinkBlockEntity(pos, state);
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
        if (!stack.isEmpty() && !player.isShiftKeyDown()
                && level.getBlockEntity(pos) instanceof NetworkStockLinkBlockEntity linkBe) {
            if (!level.isClientSide) {
                String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                linkBe.setFallbackFilter(MatchSpec.ofItem(itemId));
                player.displayClientMessage(
                        Component.translatable(
                                "message.create_brasswire.stock_link_filter_set",
                                stack.getHoverName().getString()
                        ),
                        true
                );
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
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
        if (level.isClientSide && FMLEnvironment.dist == Dist.CLIENT) {
            ClientScreenOpener.openNetworkStockLink(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void neighborChanged(
            BlockState state,
            Level level,
            BlockPos pos,
            Block neighborBlock,
            BlockPos neighborPos,
            boolean movedByPiston
    ) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide && neighborPos.equals(pos.relative(getAttachedDirection(state)))
                && level.getBlockEntity(pos) instanceof NetworkStockLinkBlockEntity linkBe) {
            linkBe.pollBackingStorage(true);
        }
    }
}

package com.exotria.createbrasswire.compat.create.contraption;

import com.exotria.createbrasswire.content.base.ChipSlotKind;
import com.exotria.createbrasswire.content.io.WireButtonBlock;
import com.exotria.createbrasswire.content.tool.WiringToolItem;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Create {@link MovingInteractionBehaviour} allowing players to press or toggle Brasswire Button
 * chips directly on moving contraptions (trains, bearings, elevators, minecarts).
 */
public final class BrasswireMovingInteractionBehaviour extends MovingInteractionBehaviour {

    public static final BrasswireMovingInteractionBehaviour INSTANCE = new BrasswireMovingInteractionBehaviour();

    private BrasswireMovingInteractionBehaviour() {}

    @Override
    public boolean handlePlayerInteraction(
            Player player,
            InteractionHand activeHand,
            BlockPos localPos,
            AbstractContraptionEntity contraptionEntity
    ) {
        if (player == null || contraptionEntity == null || localPos == null) {
            return false;
        }
        if (player.getItemInHand(activeHand).getItem() instanceof WiringToolItem) {
            return false;
        }
        Contraption contraption = contraptionEntity.getContraption();
        if (contraption == null) {
            return false;
        }
        StructureTemplate.StructureBlockInfo info = contraption.getBlocks().get(localPos);
        if (info == null || !hasButtonSlot(info)) {
            return false;
        }
        if (player.level().isClientSide) {
            return true;
        }

        ContraptionWireGraphHost host = ContraptionWireGraphHost.get(contraption);
        String feedback = host.interactButtonAt(localPos, -1, player.isShiftKeyDown());
        if (feedback == null) {
            return false;
        }

        CompoundTag updatedNbt = host.getActorNbt(localPos);
        if (updatedNbt != null) {
            setContraptionBlockData(
                    contraptionEntity,
                    localPos,
                    new StructureTemplate.StructureBlockInfo(localPos, info.state(), updatedNbt)
            );
        }
        player.displayClientMessage(Component.literal(feedback), true);
        player.level().playSound(
                null,
                player.blockPosition(),
                SoundEvents.LEVER_CLICK,
                SoundSource.BLOCKS,
                0.4f,
                feedback.endsWith("ON") ? 1.15f : 0.85f
        );
        return true;
    }

    private static boolean hasButtonSlot(StructureTemplate.StructureBlockInfo info) {
        if (info.state().getBlock() instanceof WireButtonBlock) {
            return true;
        }
        CompoundTag nbt = info.nbt();
        if (nbt == null || !nbt.contains("Slots", Tag.TAG_LIST)) {
            return false;
        }
        ListTag list = nbt.getList("Slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag st = list.getCompound(i);
            if (ChipSlotKind.byName(st.getString("Kind")) == ChipSlotKind.BUTTON) {
                return true;
            }
        }
        return false;
    }
}

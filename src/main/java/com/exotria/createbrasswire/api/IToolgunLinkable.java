package com.exotria.createbrasswire.api;

import com.exotria.createbrasswire.core.value.TargetRef;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Public API implemented by Brasswire (or addon) block entities that can receive an entity,
 * Create/Brasswire Seat, Sable sublevel, or block target directly from the Brass Toolgun's
 * {@code Linker} utility sub-tool.
 */
public interface IToolgunLinkable {

    /**
     * Binds {@code target} to this block entity (and optional 3x3 {@code slot}).
     *
     * @return {@code true} if the target was accepted and bound; {@code false} if this slot does
     *         not accept target bindings.
     */
    boolean onToolgunLink(Level level, BlockPos pos, int slot, TargetRef target, Player player);
}

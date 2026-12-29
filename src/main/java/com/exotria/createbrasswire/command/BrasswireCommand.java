package com.exotria.createbrasswire.command;

import com.exotria.createbrasswire.compat.WireCompatLoader;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.core.graph.WireGraphEngine;
import com.exotria.createbrasswire.world.LevelWireGraphHost;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/**
 * Server diagnostics and administration command ({@code /brasswire}) for inspecting wire graph
 * performance, throttled scopes, deferred screen sync load, and optional compat status.
 */
public final class BrasswireCommand {

    private BrasswireCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("brasswire")
                .then(Commands.literal("stats")
                        .executes(ctx -> showStats(ctx.getSource())))
                .then(Commands.literal("compat")
                        .executes(ctx -> showCompat(ctx.getSource())))
                .then(Commands.literal("sweep")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> runSweep(ctx.getSource())))
        );
    }

    private static int showStats(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        LevelWireGraphHost host = LevelWireGraphHost.get(level);
        WireGraphEngine engine = host.engine();

        int receivers = engine.getRegisteredReceiverCount();
        int edges = engine.getTotalEdgeCount();
        int lastEvals = engine.getLastTickEvaluations();
        int throttled = engine.getActiveThrottledScopeCount();
        int pendingScreens = host.getPendingScreenSyncCount();

        int globalCap = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.globalTickEvalBudget.get() : 4096;
        int chunkCap = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.perChunkTickEvalBudget.get() : 128;
        int screenTicks = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.screenMinSyncIntervalTicks.get() : 4;

        source.sendSuccess(() -> Component.literal("=== Create: Brasswire Stats (" + level.dimension().location() + ") ===")
                .withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal(
                "Wired Receivers: " + receivers + " | Active Edges: " + edges + " | Last-Tick Evals: " + lastEvals + "/" + globalCap
        ).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal(
                "Throttled Scopes: " + throttled + " (Chunk Cap: " + chunkCap + ") | Pending Screen Syncs: " + pendingScreens
                        + " (Min Sync: " + screenTicks + "t)"
        ).withStyle(throttled > 0 ? ChatFormatting.YELLOW : ChatFormatting.GREEN), false);
        return 1;
    }

    private static int showCompat(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("=== Create: Brasswire Optional Integrations ===")
                .withStyle(ChatFormatting.GOLD), false);
        for (Map.Entry<String, Boolean> entry : WireCompatLoader.getCompatStatusSnapshot().entrySet()) {
            boolean loaded = entry.getValue();
            source.sendSuccess(() -> Component.literal(" - " + entry.getKey() + ": ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(loaded ? "ACTIVE" : "Not Installed")
                            .withStyle(loaded ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)), false);
        }
        return 1;
    }

    private static int runSweep(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        int removed = LevelWireGraphHost.get(level).engine().sweepStaleEntries(Integer.MAX_VALUE);
        source.sendSuccess(() -> Component.literal("Brasswire cache sweep removed " + removed + " stale subscriber edge(s).")
                .withStyle(ChatFormatting.GREEN), true);
        return removed;
    }
}

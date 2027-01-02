package com.exotria.createbrasswire.content.data;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.AutomatonBountySpec;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.ParsedList;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * {@code /reload}-safe datapack registry loading Automaton Self-Test Bounties from
 * {@code data/brasswire/bounties/*.json} (honoring {@code "replace": false} additive merging).
 */
public final class AutomatonBountyRegistry extends SimpleJsonResourceReloadListener {

    public static final String DIRECTORY = "bounties";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static volatile Map<String, AutomatonBountySpec> bounties = Map.of();

    public AutomatonBountyRegistry() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(
            Map<ResourceLocation, JsonElement> objects,
            ResourceManager resourceManager,
            ProfilerFiller profiler
    ) {
        List<Map.Entry<ResourceLocation, JsonElement>> sorted = new ArrayList<>(objects.entrySet());
        sorted.sort(Comparator.comparing(e -> e.getKey().toString()));
        List<ParsedList<AutomatonBountySpec>> parsed = new ArrayList<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : sorted) {
            ResourceLocation id = entry.getKey();
            if (!"brasswire".equals(id.getNamespace()) && !CreateBrasswire.MOD_ID.equals(id.getNamespace())) {
                continue;
            }
            List<String> errors = new ArrayList<>();
            parsed.add(BrasswireDataSpecs.parseBountyJson(entry.getValue().toString(), errors));
            for (String err : errors) {
                CreateBrasswire.LOGGER.warn("Automaton bounty {} warning: {}", id, err);
            }
        }
        bounties = BrasswireDataSpecs.mergeById(Map.of(), parsed, AutomatonBountySpec::id);
        CreateBrasswire.LOGGER.info("Loaded {} Automaton Self-Test Bounty rule(s).", bounties.size());
    }

    public static Map<String, AutomatonBountySpec> getAll() {
        return bounties;
    }

    public static AutomatonBountySpec get(String id) {
        return bounties.get(id);
    }
}

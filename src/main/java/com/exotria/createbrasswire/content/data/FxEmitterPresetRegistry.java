package com.exotria.createbrasswire.content.data;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs;
import com.exotria.createbrasswire.core.data.BrasswireDataSpecs.FxEmitterPresetSpec;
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
 * {@code /reload}-safe datapack registry loading FX Emitter presets & survival allowlists from
 * {@code data/brasswire/fx_presets/*.json} (honoring {@code "replace": false} additive merging).
 */
public final class FxEmitterPresetRegistry extends SimpleJsonResourceReloadListener {

    public static final String DIRECTORY = "fx_presets";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static volatile Map<String, FxEmitterPresetSpec> presets = Map.of();

    public FxEmitterPresetRegistry() {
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
        List<ParsedList<FxEmitterPresetSpec>> parsed = new ArrayList<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : sorted) {
            ResourceLocation id = entry.getKey();
            if (!"brasswire".equals(id.getNamespace()) && !CreateBrasswire.MOD_ID.equals(id.getNamespace())) {
                continue;
            }
            List<String> errors = new ArrayList<>();
            parsed.add(BrasswireDataSpecs.parseFxPresetJson(entry.getValue().toString(), errors));
            for (String err : errors) {
                CreateBrasswire.LOGGER.warn("FX preset {} warning: {}", id, err);
            }
        }
        presets = BrasswireDataSpecs.mergeById(Map.of(), parsed, FxEmitterPresetSpec::id);
        CreateBrasswire.LOGGER.info("Loaded {} FX Emitter preset(s).", presets.size());
    }

    public static Map<String, FxEmitterPresetSpec> getAll() {
        return presets;
    }

    public static FxEmitterPresetSpec get(String id) {
        return presets.get(id);
    }
}

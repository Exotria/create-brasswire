package com.exotria.createbrasswire.content.foreign;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.BlockAnchorOverride;
import com.exotria.createbrasswire.core.port.AnchorOverrideSpec.LookupTable;
import com.exotria.createbrasswire.core.port.SmartSurfaceAnchor;
import com.exotria.createbrasswire.core.value.Vec3d;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /reload}-safe datapack registry loading {@code data/<ns>/anchors/*.json} overrides for
 * Smart Mode wire attachment, syncing immutable snapshots to clients on login and reload.
 *
 * <p>Keeps separate {@code serverTable} and {@code clientTable} volatile snapshots so integrated
 * singleplayer server and client threads never race during reload.
 */
public final class AnchorOverrideRegistry extends SimpleJsonResourceReloadListener {

    public static final String DIRECTORY = "anchors";
    public static final String DATA_NAMESPACE = "brasswire";

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static volatile List<BlockAnchorOverride> serverList = List.of();
    private static volatile LookupTable serverTable = LookupTable.EMPTY;
    private static volatile LookupTable clientTable = LookupTable.EMPTY;
    private static volatile boolean hasClientSync = false;

    public AnchorOverrideRegistry() {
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

        List<BlockAnchorOverride> loaded = new ArrayList<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : sorted) {
            ResourceLocation id = entry.getKey();
            JsonElement json = entry.getValue();
            boolean ownedNs = DATA_NAMESPACE.equals(id.getNamespace())
                    || CreateBrasswire.MOD_ID.equals(id.getNamespace());
            if (!ownedNs && !looksLikeBrasswireAnchorDoc(json)) {
                continue;
            }
            List<String> errors = new ArrayList<>();
            List<BlockAnchorOverride> parsed = AnchorOverrideSpec.parseJsonString(json.toString(), errors);
            if (!errors.isEmpty()) {
                for (String err : errors) {
                    CreateBrasswire.LOGGER.warn("Anchor override {} warning: {}", id, err);
                }
            }
            for (BlockAnchorOverride spec : parsed) {
                if (loaded.size() >= AnchorOverrideSpec.MAX_SPECS) {
                    CreateBrasswire.LOGGER.warn("Reached MAX_SPECS ({}) while loading anchor overrides; skipping remaining entries in {}",
                            AnchorOverrideSpec.MAX_SPECS, id);
                    break;
                }
                loaded.add(spec);
            }
        }

        List<BlockAnchorOverride> frozen = List.copyOf(loaded);
        serverList = frozen;
        serverTable = LookupTable.fromList(frozen);
        CreateBrasswire.LOGGER.info("Loaded {} Smart Mode anchor override rule(s).", frozen.size());
    }

    private static boolean looksLikeBrasswireAnchorDoc(JsonElement json) {
        if (json == null || !json.isJsonObject()) {
            return false;
        }
        JsonObject obj = json.getAsJsonObject();
        if (obj.has("brasswire_anchor_version")) {
            return true;
        }
        return obj.has("block") && obj.has("anchors");
    }

    public static List<BlockAnchorOverride> getServerSpecs() {
        return serverList;
    }

    public static void applyClientSync(List<BlockAnchorOverride> specs) {
        clientTable = LookupTable.fromList(specs);
        hasClientSync = true;
    }

    public static void clearClientSync() {
        clientTable = LookupTable.EMPTY;
        hasClientSync = false;
    }

    public static LookupTable activeTable(@Nullable Level level) {
        if (level != null && level.isClientSide) {
            return hasClientSync ? clientTable : serverTable;
        }
        return serverTable;
    }

    @Nullable
    public static SmartSurfaceAnchor.SurfaceHit resolveForBlock(
            Level level,
            BlockPos pos,
            Vec3d targetRelToBlock,
            List<Vec3d> existingAnchors
    ) {
        LookupTable table = activeTable(level);
        if (table.byBlock().isEmpty() || level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!table.byBlock().containsKey(blockId)) {
            return null;
        }
        return table.resolveAnchor(blockId, extractProperties(state), targetRelToBlock, existingAnchors);
    }

    @Nullable
    public static Vec3d inferNormalForBlock(Level level, BlockPos pos, @Nullable Vec3d localAnchor) {
        if (localAnchor == null) {
            return null;
        }
        LookupTable table = activeTable(level);
        if (table.byBlock().isEmpty() || level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!table.byBlock().containsKey(blockId)) {
            return null;
        }
        return table.inferNormal(blockId, extractProperties(state), localAnchor);
    }

    private static Map<String, String> extractProperties(BlockState state) {
        if (state.getProperties().isEmpty()) {
            return Map.of();
        }
        Map<String, String> props = new LinkedHashMap<>();
        for (Property<?> prop : state.getProperties()) {
            Object val = state.getValue(prop);
            String str = (val instanceof StringRepresentable sr)
                    ? sr.getSerializedName()
                    : String.valueOf(val);
            props.put(prop.getName().toLowerCase(Locale.ROOT), str.toLowerCase(Locale.ROOT));
        }
        return props;
    }
}

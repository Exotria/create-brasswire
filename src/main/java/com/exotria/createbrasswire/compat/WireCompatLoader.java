package com.exotria.createbrasswire.compat;

import com.exotria.createbrasswire.CreateBrasswire;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Conditional optional-addon compatibility loader & status tracker.
 *
 * <p>Safely probes installed addons via {@link ModList#isLoaded(String)} and only instantiates
 * compat modules whose target mod is present.
 */
public final class WireCompatLoader {

    private static final Map<String, String> KNOWN_SOFT_COMPAT = new LinkedHashMap<>();
    private static final Map<String, WireCompatModule> ACTIVE_MODULES = new LinkedHashMap<>();

    static {
        KNOWN_SOFT_COMPAT.put("sable", "Create Aeronautics / Sable Sublevels");
        KNOWN_SOFT_COMPAT.put("jade", "Jade In-World Tooltips");
        KNOWN_SOFT_COMPAT.put("jei", "JEI Ingredient Info Pages");
        KNOWN_SOFT_COMPAT.put("emi", "EMI Ingredient Info Pages");
        KNOWN_SOFT_COMPAT.put("create_radar", "Create: Radars 5.0+");
        KNOWN_SOFT_COMPAT.put("gadgetsngizmos", "Create Aeronautics: Gadgets & Gizmos 2.0+");
        KNOWN_SOFT_COMPAT.put("ae2", "Applied Energistics 2 Storage Network");
        KNOWN_SOFT_COMPAT.put("refinedstorage", "Refined Storage 2 Network");
    }

    private WireCompatLoader() {}

    public static void init(IEventBus modBus) {
        for (Map.Entry<String, String> entry : KNOWN_SOFT_COMPAT.entrySet()) {
            if (ModList.get().isLoaded(entry.getKey())) {
                CreateBrasswire.LOGGER.info("[Brasswire] Detected optional integration: {} ({})",
                        entry.getValue(), entry.getKey());
            }
        }
        // Optional SPI modules can be registered cleanly via registerIfLoaded(...)
    }

    public static void registerIfLoaded(String modId, Supplier<WireCompatModule> factory, IEventBus modBus) {
        if (!ModList.get().isLoaded(modId)) {
            return;
        }
        try {
            WireCompatModule module = factory.get();
            module.registerCommon(modBus);
            if (FMLEnvironment.dist == Dist.CLIENT) {
                module.registerClient(modBus);
            }
            ACTIVE_MODULES.put(modId, module);
            CreateBrasswire.LOGGER.info("[Brasswire] Loaded optional compat module: {}", module.displayName());
        } catch (Throwable t) {
            CreateBrasswire.LOGGER.warn("[Brasswire] Skipping optional compat module '{}' due to load error: {}",
                    modId, t.getMessage());
        }
    }

    public static Map<String, Boolean> getCompatStatusSnapshot() {
        Map<String, Boolean> status = new LinkedHashMap<>();
        ModList modList = ModList.get();
        for (Map.Entry<String, String> entry : KNOWN_SOFT_COMPAT.entrySet()) {
            status.put(entry.getValue() + " (" + entry.getKey() + ")", modList.isLoaded(entry.getKey()));
        }
        return Collections.unmodifiableMap(status);
    }

    public static Map<String, WireCompatModule> getActiveModules() {
        return Collections.unmodifiableMap(ACTIVE_MODULES);
    }
}

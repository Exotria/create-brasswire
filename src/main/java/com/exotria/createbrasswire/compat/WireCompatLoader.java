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
        if (com.exotria.createbrasswire.core.compat.CompatQuarantine.isDisabledOrQuarantined(modId)) {
            CreateBrasswire.LOGGER.info("[Brasswire] Optional compat module '{}' skipped (disabled or quarantined).", modId);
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
            if (com.exotria.createbrasswire.core.compat.CompatQuarantine.quarantine(modId, "Module initialization fault", t)) {
                CreateBrasswire.LOGGER.error(
                        "[Brasswire] Quarantined optional compat module '{}' after load error ({}: {}). Existing wires will stay safely dormant.",
                        modId, t.getClass().getSimpleName(), t.getMessage());
            }
        }
    }

    public static Map<String, Boolean> getCompatStatusSnapshot() {
        Map<String, Boolean> status = new LinkedHashMap<>();
        ModList modList = ModList.get();
        for (Map.Entry<String, String> entry : KNOWN_SOFT_COMPAT.entrySet()) {
            boolean healthy = modList.isLoaded(entry.getKey())
                    && !com.exotria.createbrasswire.core.compat.CompatQuarantine.isDisabledOrQuarantined(entry.getKey());
            status.put(entry.getValue() + " (" + entry.getKey() + ")", healthy);
        }
        return Collections.unmodifiableMap(status);
    }

    public record CompatReportRow(
            String modId,
            String displayName,
            com.exotria.createbrasswire.core.compat.CompatQuarantine.ModuleHealth health,
            String detail
    ) {}

    public static java.util.List<CompatReportRow> getCompatHealthReport() {
        java.util.List<CompatReportRow> rows = new java.util.ArrayList<>();
        ModList modList = ModList.get();
        var quarantined = com.exotria.createbrasswire.core.compat.CompatQuarantine.quarantinedSnapshot();
        for (Map.Entry<String, String> entry : KNOWN_SOFT_COMPAT.entrySet()) {
            String modId = entry.getKey();
            String label = entry.getValue();
            if (quarantined.containsKey(modId)) {
                var q = quarantined.get(modId);
                rows.add(new CompatReportRow(modId, label,
                        com.exotria.createbrasswire.core.compat.CompatQuarantine.ModuleHealth.QUARANTINED,
                        q.reason() + " (" + q.exceptionSummary() + ")"));
            } else if (com.exotria.createbrasswire.core.compat.CompatQuarantine.isConfigDisabled(modId)) {
                rows.add(new CompatReportRow(modId, label,
                        com.exotria.createbrasswire.core.compat.CompatQuarantine.ModuleHealth.CONFIG_DISABLED,
                        "Disabled via server config"));
            } else if (modList.isLoaded(modId)) {
                rows.add(new CompatReportRow(modId, label,
                        com.exotria.createbrasswire.core.compat.CompatQuarantine.ModuleHealth.ACTIVE,
                        "Active"));
            } else {
                rows.add(new CompatReportRow(modId, label,
                        com.exotria.createbrasswire.core.compat.CompatQuarantine.ModuleHealth.NOT_INSTALLED,
                        "Not installed"));
            }
        }
        return Collections.unmodifiableList(rows);
    }

    public static Map<String, WireCompatModule> getActiveModules() {
        return Collections.unmodifiableMap(ACTIVE_MODULES);
    }
}

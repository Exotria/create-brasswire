package com.exotria.createbrasswire.core.compat;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Pure-Java fault-tolerant cross-mod compatibility circuit breaker &amp; quarantine registry.
 *
 * <p>Guards optional third-party integrations against {@link LinkageError} and runtime API
 * mismatches: on first fault, records one clear human-readable reason and quarantines only that
 * mod's bridge (zero 20 Hz log spam, zero pack crashes). Also enforces the server-config
 * {@code disabledCompatModules} kill-switch list and tracks non-nagging per-session player join
 * notices (at most once per player UUID per session, never re-firing on dimension hops).
 */
public final class CompatQuarantine {

    public enum ModuleHealth {
        ACTIVE,
        NOT_INSTALLED,
        CONFIG_DISABLED,
        QUARANTINED
    }

    public record QuarantineEntry(
            String modId,
            String reason,
            String exceptionSummary,
            long faultEpochMillis
    ) {}

    private static final Map<String, QuarantineEntry> QUARANTINED = new ConcurrentHashMap<>();
    private static final Set<String> CONFIG_DISABLED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> NOTIFIED_PLAYERS_THIS_SESSION = ConcurrentHashMap.newKeySet();

    private CompatQuarantine() {}

    public static String normalizeModId(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    /** Replaces the active server-config {@code disabledCompatModules} kill-switch set. */
    public static void setConfigDisabledModules(Collection<? extends String> modIds) {
        CONFIG_DISABLED.clear();
        if (modIds == null) return;
        for (String id : modIds) {
            String norm = normalizeModId(id);
            if (!norm.isEmpty()) {
                CONFIG_DISABLED.add(norm);
            }
        }
    }

    public static boolean isConfigDisabled(String modId) {
        String norm = normalizeModId(modId);
        return !norm.isEmpty() && CONFIG_DISABLED.contains(norm);
    }

    public static boolean isQuarantined(String modId) {
        String norm = normalizeModId(modId);
        return !norm.isEmpty() && QUARANTINED.containsKey(norm);
    }

    public static boolean isDisabledOrQuarantined(String modId) {
        String norm = normalizeModId(modId);
        return !norm.isEmpty() && (CONFIG_DISABLED.contains(norm) || QUARANTINED.containsKey(norm));
    }

    /**
     * Records a fault and quarantines {@code modId}. Returns {@code true} only on the FIRST fault
     * for that mod so callers log at most one error instead of spamming at 20 Hz.
     */
    public static boolean quarantine(String modId, String reason, Throwable cause) {
        String norm = normalizeModId(modId);
        if (norm.isEmpty()) return false;
        String summary = (cause == null)
                ? "Unknown fault"
                : cause.getClass().getSimpleName() + (cause.getMessage() != null ? ": " + cause.getMessage() : "");
        QuarantineEntry entry = new QuarantineEntry(
                norm,
                (reason == null || reason.isBlank()) ? "Runtime API mismatch" : reason,
                summary,
                System.currentTimeMillis()
        );
        return QUARANTINED.putIfAbsent(norm, entry) == null;
    }

    /**
     * Executes an optional compat action inside the per-module circuit breaker. If the mod is
     * already disabled or quarantined, skips immediately at zero cost.
     */
    public static boolean guardCall(String modId, String context, Runnable op) {
        if (isDisabledOrQuarantined(modId) || op == null) {
            return false;
        }
        try {
            op.run();
            return true;
        } catch (LinkageError | RuntimeException t) {
            quarantine(modId, context, t);
            return false;
        }
    }

    /**
     * Executes an optional compat read inside the per-module circuit breaker, returning
     * {@code fallback} (never crashing) if the module is disabled, quarantined, or throws.
     */
    public static <T> T guardSupply(String modId, String context, Supplier<T> op, T fallback) {
        if (isDisabledOrQuarantined(modId) || op == null) {
            return fallback;
        }
        try {
            T val = op.get();
            return val != null ? val : fallback;
        } catch (LinkageError | RuntimeException t) {
            quarantine(modId, context, t);
            return fallback;
        }
    }

    public static Map<String, QuarantineEntry> quarantinedSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(QUARANTINED));
    }

    public static Set<String> configDisabledSnapshot() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(CONFIG_DISABLED));
    }

    /**
     * Non-nagging join notice gate: returns {@code true} at most once per player UUID per session
     * when at least one installed optional integration is quarantined.
     */
    public static boolean shouldNotifyPlayerOnJoin(UUID playerId) {
        if (playerId == null || QUARANTINED.isEmpty()) {
            return false;
        }
        return NOTIFIED_PLAYERS_THIS_SESSION.add(playerId);
    }

    /** Concise 1-line chat summary shown once on initial login when integrations are quarantined. */
    public static String formatJoinNotice() {
        if (QUARANTINED.isEmpty()) {
            return "";
        }
        String mods = String.join(", ", QUARANTINED.keySet());
        return "[Brasswire] " + QUARANTINED.size() + " optional integration(s) quarantined (" + mods
                + ") — wires kept safely dormant. Run /brasswire compat for details.";
    }

    /** Clears quarantine and session notice state (used by unit tests & server shutdown). */
    public static void resetAll() {
        QUARANTINED.clear();
        CONFIG_DISABLED.clear();
        NOTIFIED_PLAYERS_THIS_SESSION.clear();
    }
}

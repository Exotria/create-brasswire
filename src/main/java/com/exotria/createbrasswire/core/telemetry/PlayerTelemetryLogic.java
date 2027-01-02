package com.exotria.createbrasswire.core.telemetry;

import com.exotria.createbrasswire.core.value.LogBuffer;
import com.exotria.createbrasswire.core.value.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java logic for Priority 5A {@code Player Telemetry Link} ({@code Personal Transceiver} +
 * opt-in {@code Brass Transponder}).
 *
 * <p>Provides O(1) snapshot evaluation at 4 Hz (every 5 ticks), inventory/potion/vital watchdogs,
 * rate-limited wireless downlink triggers ({@code Chime}/{@code Toast}), and a bounded 60-second
 * (240-sample) Black-Box flight/vitals ring buffer.
 */
public final class PlayerTelemetryLogic {

    public static final int POLL_INTERVAL_TICKS = 5; // 4 Hz
    public static final int MIN_DOWNLINK_COOLDOWN_TICKS = 20; // max 1 Hz chime/toast
    public static final int BLACKBOX_MAX_SAMPLES = 240; // 60s @ 4 Hz
    public static final double DEFAULT_LOW_HEALTH_THRESHOLD = 6.0;
    public static final double LOW_FOOD_THRESHOLD = 6.0;
    public static final double LOW_AIR_THRESHOLD = 0.25;

    private PlayerTelemetryLogic() {}

    public record PlayerSnapshot(
            boolean online,
            boolean transponderActive,
            String name,
            Vec3d pos,
            Vec3d lookDir,
            String dimension,
            String biome,
            double health,
            double maxHealth,
            double food,
            double airRatio,
            int watchedItemCount,
            boolean watchedEffectActive,
            long gameTick
    ) {
        public static final PlayerSnapshot OFFLINE = new PlayerSnapshot(
                false, false, "", Vec3d.ZERO, Vec3d.ZERO, "", "", 0.0, 20.0, 0.0, 1.0, 0, false, 0L);

        public boolean isLinked() {
            return online && transponderActive;
        }
    }

    public record WatchdogResult(
            boolean linked,
            boolean lowHealth,
            boolean lowFood,
            boolean lowAir,
            int watchedItemCount,
            boolean watchedEffectActive,
            String statusSummary
    ) {
        public static final WatchdogResult UNLINKED = new WatchdogResult(
                false, false, false, false, 0, false, "NO LINK");
    }

    public static WatchdogResult evaluateWatchdogs(PlayerSnapshot snap, double lowHealthThreshold) {
        if (snap == null || !snap.isLinked()) {
            return WatchdogResult.UNLINKED;
        }
        double hpThresh = (Double.isFinite(lowHealthThreshold) && lowHealthThreshold > 0.0)
                ? lowHealthThreshold : DEFAULT_LOW_HEALTH_THRESHOLD;
        boolean lowHp = snap.health() <= hpThresh;
        boolean lowFood = snap.food() <= LOW_FOOD_THRESHOLD;
        boolean lowAir = snap.airRatio() <= LOW_AIR_THRESHOLD;

        StringBuilder sb = new StringBuilder();
        if (lowHp) sb.append("LOW_HP ");
        if (lowFood) sb.append("LOW_FOOD ");
        if (lowAir) sb.append("LOW_AIR ");
        if (snap.watchedEffectActive()) sb.append("EFFECT ");
        String summary = sb.isEmpty() ? "NOMINAL" : sb.toString().trim();

        return new WatchdogResult(
                true,
                lowHp,
                lowFood,
                lowAir,
                Math.max(0, snap.watchedItemCount()),
                snap.watchedEffectActive(),
                summary
        );
    }

    public static String normalizeResourceId(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            return "";
        }
        if (!s.contains(":")) {
            return "minecraft:" + s;
        }
        return s;
    }

    public static boolean shouldFireChime(boolean prevHigh, boolean nextHigh, long gameTick, long lastChimeTick) {
        return !prevHigh && nextHigh && (gameTick - lastChimeTick) >= MIN_DOWNLINK_COOLDOWN_TICKS;
    }

    public static boolean shouldFireToast(
            String prevText,
            String nextText,
            boolean prevTrig,
            boolean nextTrig,
            long gameTick,
            long lastToastTick
    ) {
        if (nextText == null || nextText.isBlank()) {
            return false;
        }
        if ((gameTick - lastToastTick) < MIN_DOWNLINK_COOLDOWN_TICKS) {
            return false;
        }
        boolean textChanged = !nextText.equals(prevText);
        boolean risingTrig = !prevTrig && nextTrig;
        return textChanged || risingTrig;
    }

    public record BlackBoxSample(
            long tick,
            Vec3d pos,
            double health,
            String dimension,
            String status
    ) {
        public String formatLine() {
            return String.format(Locale.ROOT,
                    "t=%d (%.0f,%.0f,%.0f) HP:%.1f [%s] %s",
                    tick, pos.x(), pos.y(), pos.z(), health, shortDim(dimension), status);
        }

        private static String shortDim(String dim) {
            if (dim == null || dim.isEmpty()) return "?";
            int idx = dim.indexOf(':');
            return idx >= 0 ? dim.substring(idx + 1) : dim;
        }
    }

    /** Bounded 60-second (240-sample) ring buffer backing the transceiver's built-in Black-Box Logger. */
    public static final class BlackBoxBuffer {
        private final Deque<BlackBoxSample> samples = new ArrayDeque<>();
        private final int maxSamples;

        public BlackBoxBuffer() {
            this(BLACKBOX_MAX_SAMPLES);
        }

        public BlackBoxBuffer(int maxSamples) {
            this.maxSamples = Math.max(8, maxSamples);
        }

        public void record(BlackBoxSample sample) {
            if (sample == null) return;
            while (samples.size() >= maxSamples) {
                samples.removeFirst();
            }
            samples.addLast(sample);
        }

        public int size() {
            return samples.size();
        }

        public List<BlackBoxSample> snapshot() {
            return new ArrayList<>(samples);
        }

        public LogBuffer toLogBuffer(int tailLines) {
            int limit = Math.max(1, Math.min(tailLines, maxSamples));
            List<BlackBoxSample> all = snapshot();
            int start = Math.max(0, all.size() - limit);
            LogBuffer buf = LogBuffer.EMPTY;
            for (int i = start; i < all.size(); i++) {
                BlackBoxSample s = all.get(i);
                int sev = "NOMINAL".equals(s.status()) ? 0 : 1;
                buf = buf.append(s.tick(), sev, s.formatLine());
            }
            return buf;
        }

        public void clear() {
            samples.clear();
        }
    }
}

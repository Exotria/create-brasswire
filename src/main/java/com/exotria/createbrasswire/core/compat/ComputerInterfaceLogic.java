package com.exotria.createbrasswire.core.compat;

import com.exotria.createbrasswire.core.value.Vec3d;
import com.exotria.createbrasswire.core.value.WireValue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java shared core for the Unified {@code Computer Interface} block
 * ({@code computer_interface}) and its 16-color {@code Bundled Bus} channel codec.
 *
 * <p>Designed as a single dependency-free brain that thin soft-compat shims for
 * <b>CC: Tweaked</b>, <b>OpenComputers: Rebooted</b>, <b>OC2</b>, and <b>Project Red</b>
 * ({@code IBundledTile} / {@code IBundledEmitter}) can bind to without duplicating
 * sanitization, rate-limiting, alias resolution, or bundled color-bit logic.
 */
public final class ComputerInterfaceLogic {

    /** Number of typed Brasswire input channels ({@code In_1..In_8}). */
    public static final int CHANNEL_COUNT = 8;
    /** Number of 16-color bundled cable channels (Project Red / standard dye indices 0..15). */
    public static final int BUNDLED_CHANNELS = 16;
    /** Maximum external script writes allowed per server tick before rate-limiting kicks in. */
    public static final int MAX_WRITES_PER_TICK = 32;
    /** Maximum length of a script-supplied string value. */
    public static final int MAX_STRING_LEN = 256;
    /** Maximum queued input-change events retained for peripheral polling/dispatch. */
    public static final int MAX_EVENT_QUEUE = 64;
    /** Maximum vector coordinate magnitude accepted from untrusted scripts. */
    public static final double MAX_VEC_COMPONENT = 1_000_000.0;

    /** Standard Minecraft / Project Red 16-color bundled cable names (index 0..15). */
    public static final List<String> BUNDLED_COLOR_NAMES = List.of(
            "white", "orange", "magenta", "light_blue",
            "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue",
            "brown", "green", "red", "black"
    );

    /** Immutable snapshot of a Brasswire input change event queued for attached computer peripherals. */
    public record InputChangeEvent(
            long gameTick,
            String portId,
            String alias,
            WireValue newValue
    ) {}

    private final WireValue[] inputs = new WireValue[CHANNEL_COUNT];
    private final WireValue[] outputs = new WireValue[CHANNEL_COUNT];
    private final String[] inputAliases = new String[CHANNEL_COUNT];
    private final String[] outputAliases = new String[CHANNEL_COUNT];
    private final Deque<InputChangeEvent> eventQueue = new ArrayDeque<>();

    private int bundledInputMask = 0;
    private int bundledOutputMask = 0;
    private long lastWriteTick = Long.MIN_VALUE;
    private int writesThisTick = 0;
    private long lastPeripheralAccessTick = Long.MIN_VALUE;

    public ComputerInterfaceLogic() {
        for (int i = 0; i < CHANNEL_COUNT; i++) {
            inputs[i] = WireValue.ZERO;
            outputs[i] = WireValue.ZERO;
            inputAliases[i] = "";
            outputAliases[i] = "";
        }
    }

    /** Returns the canonical input port ID ({@code In_1..In_8}) for 0-based channel index. */
    public static String inputPortId(int index) {
        return "In_" + (index + 1);
    }

    /** Returns the canonical output port ID ({@code Out_1..Out_8}) for 0-based channel index. */
    public static String outputPortId(int index) {
        return "Out_" + (index + 1);
    }

    /** Clamps a 16-bit bundled bus integer into {@code [0, 65535]}. */
    public static int clampBundledMask(double raw) {
        if (!Double.isFinite(raw)) return 0;
        long rounded = Math.round(raw);
        if (rounded <= 0) return 0;
        if (rounded >= 0xFFFF) return 0xFFFF;
        return (int) rounded;
    }

    /** Encodes a 16-element boolean array into a 16-bit Project Red color bitmask. */
    public static int encodeBundledColorMask(boolean[] channels) {
        if (channels == null) return 0;
        int mask = 0;
        int len = Math.min(BUNDLED_CHANNELS, channels.length);
        for (int i = 0; i < len; i++) {
            if (channels[i]) mask |= (1 << i);
        }
        return mask;
    }

    /** Tests whether bundled color index {@code 0..15} is active in {@code mask}. */
    public static boolean isBundledChannelHigh(int mask, int colorIndex) {
        if (colorIndex < 0 || colorIndex >= BUNDLED_CHANNELS) return false;
        return ((mask >> colorIndex) & 1) != 0;
    }

    /** Sets or clears a single bundled color channel bit in {@code mask}. */
    public static int setBundledChannel(int mask, int colorIndex, boolean high) {
        int clean = mask & 0xFFFF;
        if (colorIndex < 0 || colorIndex >= BUNDLED_CHANNELS) return clean;
        return high ? (clean | (1 << colorIndex)) : (clean & ~(1 << colorIndex));
    }

    /** Resolves a dye color name (e.g. {@code "red"}, {@code "light_blue"}) to {@code 0..15}, or {@code -1}. */
    public static int bundledColorIndex(String colorName) {
        if (colorName == null || colorName.isBlank()) return -1;
        String norm = colorName.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        return BUNDLED_COLOR_NAMES.indexOf(norm);
    }

    /**
     * Sanitizes any script/peripheral-supplied Java value (Boolean, Number, String, Vec3d, WireValue)
     * into a safe, bounded {@link WireValue} — rejecting {@code NaN}/{@code Infinity} and capping
     * string lengths & vector magnitudes.
     */
    public static WireValue sanitizeScriptValue(Object raw) {
        if (raw == null) return WireValue.ZERO;
        if (raw instanceof WireValue wv) {
            return switch (wv.type()) {
                case NUMBER -> {
                    double n = wv.asNumber();
                    yield Double.isFinite(n) ? WireValue.ofNumber(n) : WireValue.ZERO;
                }
                case STRING -> WireValue.ofString(trimString(wv.asString()));
                case VECTOR -> WireValue.ofVector(clampVec(wv.asVector()));
                default -> wv;
            };
        }
        if (raw instanceof Boolean b) {
            return WireValue.ofBoolean(b);
        }
        if (raw instanceof Number n) {
            double d = n.doubleValue();
            return Double.isFinite(d) ? WireValue.ofNumber(d) : WireValue.ZERO;
        }
        if (raw instanceof Vec3d v) {
            return WireValue.ofVector(clampVec(v));
        }
        return WireValue.ofString(trimString(String.valueOf(raw)));
    }

    private static String trimString(String s) {
        if (s == null) return "";
        String clean = s.replace('\r', ' ').replace('\n', ' ');
        return clean.length() > MAX_STRING_LEN ? clean.substring(0, MAX_STRING_LEN) : clean;
    }

    private static Vec3d clampVec(Vec3d v) {
        if (v == null) return Vec3d.ZERO;
        double x = clampComp(v.x());
        double y = clampComp(v.y());
        double z = clampComp(v.z());
        return new Vec3d(x, y, z);
    }

    private static double clampComp(double c) {
        if (!Double.isFinite(c)) return 0.0;
        return Math.max(-MAX_VEC_COMPONENT, Math.min(MAX_VEC_COMPONENT, c));
    }

    /** Records an updated Brasswire input value and pushes a bounded change event if it changed. */
    public boolean updateWireInput(int channelIndex, WireValue value, long gameTick) {
        if (channelIndex < 0 || channelIndex >= CHANNEL_COUNT) return false;
        WireValue safe = sanitizeScriptValue(value);
        if (safe.equals(inputs[channelIndex])) return false;
        inputs[channelIndex] = safe;
        pushEvent(new InputChangeEvent(gameTick, inputPortId(channelIndex), inputAliases[channelIndex], safe));
        return true;
    }

    /** Records an updated Brasswire {@code BusIn} 16-bit mask and pushes an event if it changed. */
    public boolean updateWireBundledInput(int mask, long gameTick) {
        int clamped = mask & 0xFFFF;
        if (clamped == bundledInputMask) return false;
        bundledInputMask = clamped;
        pushEvent(new InputChangeEvent(gameTick, "BusIn", "", WireValue.ofNumber(clamped)));
        return true;
    }

    private void pushEvent(InputChangeEvent event) {
        if (eventQueue.size() >= MAX_EVENT_QUEUE) {
            eventQueue.removeFirst();
        }
        eventQueue.addLast(event);
    }

    /** Drains all queued input-change events in FIFO order. */
    public List<InputChangeEvent> drainEvents() {
        if (eventQueue.isEmpty()) return List.of();
        List<InputChangeEvent> out = new ArrayList<>(eventQueue);
        eventQueue.clear();
        return out;
    }

    /** Resolves an input channel index {@code 0..7} by canonical port ID, 1-based number, or alias. */
    public int resolveInputChannel(String portRef) {
        return resolveChannel(portRef, "in_", inputAliases);
    }

    /** Resolves an output channel index {@code 0..7} by canonical port ID, 1-based number, or alias. */
    public int resolveOutputChannel(String portRef) {
        return resolveChannel(portRef, "out_", outputAliases);
    }

    private static int resolveChannel(String portRef, String prefix, String[] aliases) {
        if (portRef == null || portRef.isBlank()) return -1;
        String trimmed = portRef.trim();
        for (int i = 0; i < CHANNEL_COUNT; i++) {
            if (!aliases[i].isEmpty() && aliases[i].equalsIgnoreCase(trimmed)) {
                return i;
            }
        }
        String low = trimmed.toLowerCase(Locale.ROOT);
        if (low.startsWith(prefix)) {
            low = low.substring(prefix.length());
        }
        try {
            int oneBased = Integer.parseInt(low);
            if (oneBased >= 1 && oneBased <= CHANNEL_COUNT) {
                return oneBased - 1;
            }
        } catch (NumberFormatException ignored) {
            // Not numeric.
        }
        return -1;
    }

    public void setInputAlias(int channelIndex, String alias) {
        if (channelIndex >= 0 && channelIndex < CHANNEL_COUNT) {
            inputAliases[channelIndex] = sanitizeAlias(alias);
        }
    }

    public void setOutputAlias(int channelIndex, String alias) {
        if (channelIndex >= 0 && channelIndex < CHANNEL_COUNT) {
            outputAliases[channelIndex] = sanitizeAlias(alias);
        }
    }

    public String getInputAlias(int channelIndex) {
        return (channelIndex >= 0 && channelIndex < CHANNEL_COUNT) ? inputAliases[channelIndex] : "";
    }

    public String getOutputAlias(int channelIndex) {
        return (channelIndex >= 0 && channelIndex < CHANNEL_COUNT) ? outputAliases[channelIndex] : "";
    }

    private static String sanitizeAlias(String alias) {
        if (alias == null) return "";
        String clean = alias.trim().replaceAll("[^A-Za-z0-9_\\-]", "");
        return clean.length() > 32 ? clean.substring(0, 32) : clean;
    }

    /** Reads an input channel value by canonical name, 1-based index string, or user alias. */
    public WireValue readInput(String portRef, long gameTick) {
        lastPeripheralAccessTick = gameTick;
        if ("BusIn".equalsIgnoreCase(portRef)) {
            return WireValue.ofNumber(bundledInputMask);
        }
        int idx = resolveInputChannel(portRef);
        return idx >= 0 ? inputs[idx] : WireValue.ZERO;
    }

    public WireValue getOutput(int channelIndex) {
        return (channelIndex >= 0 && channelIndex < CHANNEL_COUNT) ? outputs[channelIndex] : WireValue.ZERO;
    }

    public WireValue getInput(int channelIndex) {
        return (channelIndex >= 0 && channelIndex < CHANNEL_COUNT) ? inputs[channelIndex] : WireValue.ZERO;
    }

    /**
     * Writes an output channel from an external script/peripheral with rate-limiting and sanitization.
     *
     * @return {@code true} if accepted and the stored value changed.
     */
    public boolean writeOutput(String portRef, Object rawValue, long gameTick) {
        lastPeripheralAccessTick = gameTick;
        if (!consumeWriteBudget(gameTick)) {
            return false;
        }
        if ("BusOut".equalsIgnoreCase(portRef)) {
            WireValue v = sanitizeScriptValue(rawValue);
            return writeBundledOutput(clampBundledMask(v.asNumber()), gameTick);
        }
        int idx = resolveOutputChannel(portRef);
        if (idx < 0) return false;
        WireValue sanitized = sanitizeScriptValue(rawValue);
        if (sanitized.equals(outputs[idx])) return false;
        outputs[idx] = sanitized;
        return true;
    }

    /** Writes a 16-bit bundled bus output mask from an external peripheral or Project Red bridge. */
    public boolean writeBundledOutput(int mask, long gameTick) {
        lastPeripheralAccessTick = gameTick;
        if (!consumeWriteBudget(gameTick)) {
            return false;
        }
        int clamped = mask & 0xFFFF;
        if (clamped == bundledOutputMask) return false;
        bundledOutputMask = clamped;
        return true;
    }

    /** Direct persistence restore without touching rate limits. */
    public void restoreOutput(int channelIndex, WireValue value) {
        if (channelIndex >= 0 && channelIndex < CHANNEL_COUNT) {
            outputs[channelIndex] = sanitizeScriptValue(value);
        }
    }

    /** Direct persistence restore for the bundled bus mask. */
    public void restoreBundledOutputMask(int mask) {
        bundledOutputMask = mask & 0xFFFF;
    }

    private boolean consumeWriteBudget(long gameTick) {
        if (gameTick != lastWriteTick) {
            lastWriteTick = gameTick;
            writesThisTick = 0;
        }
        if (writesThisTick >= MAX_WRITES_PER_TICK) {
            return false;
        }
        writesThisTick++;
        return true;
    }

    public int bundledInputMask() {
        return bundledInputMask;
    }

    public int bundledOutputMask() {
        return bundledOutputMask;
    }

    /** Returns {@code true} if a computer peripheral accessed this block within the last 100 ticks (5s). */
    public boolean isOnline(long currentTick) {
        return lastPeripheralAccessTick != Long.MIN_VALUE
                && (currentTick - lastPeripheralAccessTick) <= 100L;
    }

    /** Returns a read-only map of all canonical port IDs and their current values for peripheral discovery. */
    public Map<String, WireValue> snapshotAllInputs() {
        Map<String, WireValue> map = new LinkedHashMap<>();
        for (int i = 0; i < CHANNEL_COUNT; i++) {
            map.put(inputPortId(i), inputs[i]);
        }
        map.put("BusIn", WireValue.ofNumber(bundledInputMask));
        return Collections.unmodifiableMap(map);
    }

    public int queuedEventCount() {
        return eventQueue.size();
    }
}

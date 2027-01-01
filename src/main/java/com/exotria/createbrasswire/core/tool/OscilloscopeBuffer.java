package com.exotria.createbrasswire.core.tool;

/**
 * Fixed-capacity pure-Java ring buffer driving the Brass Toolgun's Pocket Oscilloscope waveform
 * view (unlocked with the Tier 3 Precision Lens).
 *
 * <p>Stores the latest {@link #CAPACITY} numeric signal samples with zero per-tick allocations
 * and computes normalized {@code [0..1]} plot coordinates with auto-ranging bounds.
 */
public final class OscilloscopeBuffer {

    public static final int CAPACITY = 36;

    private final double[] ring = new double[CAPACITY];
    private int writeIndex = 0;
    private int count = 0;

    public void push(double rawValue) {
        double clean = Double.isFinite(rawValue) ? rawValue : 0.0;
        ring[writeIndex] = clean;
        writeIndex = (writeIndex + 1) % CAPACITY;
        if (count < CAPACITY) {
            count++;
        }
    }

    public void clear() {
        writeIndex = 0;
        count = 0;
        for (int i = 0; i < CAPACITY; i++) {
            ring[i] = 0.0;
        }
    }

    public int size() {
        return count;
    }

    public boolean isEmpty() {
        return count == 0;
    }

    public double latest() {
        if (count == 0) {
            return 0.0;
        }
        int idx = Math.floorMod(writeIndex - 1, CAPACITY);
        return ring[idx];
    }

    /** Returns the {@code i}-th oldest sample ({@code 0 <= i < size()}). */
    public double getSample(int i) {
        if (i < 0 || i >= count) {
            return 0.0;
        }
        int start = Math.floorMod(writeIndex - count, CAPACITY);
        return ring[(start + i) % CAPACITY];
    }

    public double min() {
        if (count == 0) {
            return 0.0;
        }
        double m = Double.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            double v = getSample(i);
            if (v < m) m = v;
        }
        return Double.isFinite(m) ? m : 0.0;
    }

    public double max() {
        if (count == 0) {
            return 0.0;
        }
        double m = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            double v = getSample(i);
            if (v > m) m = v;
        }
        return Double.isFinite(m) ? m : 0.0;
    }

    /**
     * Fills {@code outNormalized} with {@code [0.0..1.0]} Y positions for the {@link #size()}
     * samples in chronological order (oldest first). Flat signals center cleanly at {@code 0.5f}.
     */
    public int copyNormalized(float[] outNormalized) {
        if (outNormalized == null || count == 0) {
            return 0;
        }
        int n = Math.min(count, outNormalized.length);
        double lo = min();
        double hi = max();
        double span = hi - lo;
        for (int i = 0; i < n; i++) {
            double v = getSample(count - n + i);
            if (span < 1.0e-6) {
                outNormalized[i] = 0.5f;
            } else {
                float norm = (float) ((v - lo) / span);
                outNormalized[i] = Math.max(0.0f, Math.min(1.0f, norm));
            }
        }
        return n;
    }
}

package com.exotria.createbrasswire.core.phonograph;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Immutable packet-safe 4-channel continuous analog curve recording stored in
 * {@code DataComponents} on a {@code Resurfaced Vinyl Disc}.
 *
 * <p>Records up to {@value #MAX_DURATION_SECONDS} seconds at {@value #SAMPLE_RATE_HZ} Hz (1 frame
 * every 2 game ticks) and compacts frames via 16-bit per-channel quantization plus linear-keyframe
 * simplification capped at {@value #MAX_KEYFRAMES} keyframes ({@code <= 1,980} bytes payload,
 * strictly under 2 KB). Playback interpolates smoothly between surrounding keyframes at full
 * 20 TPS with zero array streaming over wires.
 */
public final class VinylRecordData {

    public static final int SCHEMA_VERSION = 1;
    public static final int CHANNELS = 4;
    public static final int SAMPLE_RATE_HZ = 10;
    public static final int TICKS_PER_FRAME = 2;
    public static final int MAX_DURATION_SECONDS = 60;
    public static final int MAX_FRAMES = MAX_DURATION_SECONDS * SAMPLE_RATE_HZ; // 600 frames
    public static final int MAX_KEYFRAMES = 180; // 180 * 10 bytes = 1,800 bytes (< 2 KB hard cap)
    public static final int MAX_TITLE_LENGTH = 36;
    public static final int DEFAULT_LABEL_COLOR_RGB = 0xE2A642;

    /** Compact packed keyframe: 2-byte frame index + 4 × 2-byte unsigned 16-bit channel samples = 10 bytes. */
    public static final int BYTES_PER_KEYFRAME = 10;

    public static final VinylRecordData BLANK = new VinylRecordData(
            "",
            DEFAULT_LABEL_COLOR_RGB,
            "",
            0,
            new float[]{0f, 0f, 0f, 0f},
            new float[]{1f, 1f, 1f, 1f},
            new byte[0]
    );

    private final String title;
    private final int labelColorRgb;
    private final String sourceDiscId;
    private final int totalFrames;
    private final float[] chMin;
    private final float[] chMax;
    private final byte[] packedKeyframes;

    public VinylRecordData(
            String title,
            int labelColorRgb,
            String sourceDiscId,
            int totalFrames,
            float[] chMin,
            float[] chMax,
            byte[] packedKeyframes
    ) {
        this.title = sanitizeTitle(title);
        this.labelColorRgb = labelColorRgb & 0xFFFFFF;
        this.sourceDiscId = sourceDiscId == null ? "" : (sourceDiscId.length() > 64 ? sourceDiscId.substring(0, 64) : sourceDiscId);
        this.totalFrames = Math.max(0, Math.min(MAX_FRAMES, totalFrames));
        this.chMin = new float[CHANNELS];
        this.chMax = new float[CHANNELS];
        for (int c = 0; c < CHANNELS; c++) {
            float lo = (chMin != null && c < chMin.length && Float.isFinite(chMin[c])) ? chMin[c] : 0f;
            float hi = (chMax != null && c < chMax.length && Float.isFinite(chMax[c])) ? chMax[c] : 1f;
            if (hi < lo) {
                float tmp = lo;
                lo = hi;
                hi = tmp;
            }
            this.chMin[c] = lo;
            this.chMax[c] = hi;
        }
        int maxBytes = MAX_KEYFRAMES * BYTES_PER_KEYFRAME;
        if (packedKeyframes == null || packedKeyframes.length < BYTES_PER_KEYFRAME) {
            this.packedKeyframes = new byte[0];
        } else {
            int aligned = Math.min(maxBytes, (packedKeyframes.length / BYTES_PER_KEYFRAME) * BYTES_PER_KEYFRAME);
            this.packedKeyframes = Arrays.copyOf(packedKeyframes, aligned);
        }
    }

    public static String sanitizeTitle(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.length() > MAX_TITLE_LENGTH ? trimmed.substring(0, MAX_TITLE_LENGTH) : trimmed;
    }

    public String title() { return title; }
    public int labelColorRgb() { return labelColorRgb; }
    public String sourceDiscId() { return sourceDiscId; }
    public int totalFrames() { return totalFrames; }
    public double durationSeconds() { return totalFrames / (double) SAMPLE_RATE_HZ; }
    public int durationTicks() { return totalFrames * TICKS_PER_FRAME; }
    public int keyframeCount() { return packedKeyframes.length / BYTES_PER_KEYFRAME; }
    public int payloadBytes() { return packedKeyframes.length; }
    public boolean isBlank() { return totalFrames <= 0 || keyframeCount() == 0; }

    public float channelMin(int ch) { return (ch >= 0 && ch < CHANNELS) ? chMin[ch] : 0f; }
    public float channelMax(int ch) { return (ch >= 0 && ch < CHANNELS) ? chMax[ch] : 1f; }
    public byte[] copyPackedKeyframes() { return Arrays.copyOf(packedKeyframes, packedKeyframes.length); }

    public VinylRecordData withLabelMeta(String nextTitle, int nextColorRgb, String nextSourceId) {
        return new VinylRecordData(nextTitle, nextColorRgb, nextSourceId, totalFrames, chMin, chMax, packedKeyframes);
    }

    /**
     * Compacts a raw {@code 10 Hz} 4-channel recording into a packet-safe {@link VinylRecordData}
     * strictly under {@code 2 KB} using iterative Douglas-Peucker linear simplification.
     */
    public static VinylRecordData encodeFromRawFrames(
            String title,
            int labelColorRgb,
            String sourceDiscId,
            List<double[]> rawFrames
    ) {
        if (rawFrames == null || rawFrames.isEmpty()) {
            return new VinylRecordData(title, labelColorRgb, sourceDiscId, 0,
                    new float[]{0, 0, 0, 0}, new float[]{1, 1, 1, 1}, new byte[0]);
        }

        int n = Math.min(MAX_FRAMES, rawFrames.size());
        float[] lo = new float[CHANNELS];
        float[] hi = new float[CHANNELS];
        Arrays.fill(lo, Float.POSITIVE_INFINITY);
        Arrays.fill(hi, Float.NEGATIVE_INFINITY);

        double[][] clean = new double[n][CHANNELS];
        for (int i = 0; i < n; i++) {
            double[] src = rawFrames.get(i);
            for (int c = 0; c < CHANNELS; c++) {
                double v = (src != null && c < src.length && Double.isFinite(src[c])) ? src[c] : 0.0;
                clean[i][c] = v;
                float fv = (float) v;
                if (fv < lo[c]) lo[c] = fv;
                if (fv > hi[c]) hi[c] = fv;
            }
        }
        for (int c = 0; c < CHANNELS; c++) {
            if (!Float.isFinite(lo[c]) || !Float.isFinite(hi[c])) {
                lo[c] = 0f;
                hi[c] = 1f;
            }
        }

        // Quantize to normalized [0..65535]
        int[][] q = new int[n][CHANNELS];
        for (int i = 0; i < n; i++) {
            for (int c = 0; c < CHANNELS; c++) {
                float span = hi[c] - lo[c];
                if (span < 1e-6f) {
                    q[i][c] = 0;
                } else {
                    double norm = Math.max(0.0, Math.min(1.0, (clean[i][c] - lo[c]) / span));
                    q[i][c] = (int) Math.round(norm * 65535.0);
                }
            }
        }

        // Select keyframes using Douglas-Peucker; widen tolerance if needed to stay <= MAX_KEYFRAMES
        List<Integer> kept = selectKeyframes(q, n, MAX_KEYFRAMES);
        ByteBuffer buf = ByteBuffer.allocate(kept.size() * BYTES_PER_KEYFRAME).order(ByteOrder.LITTLE_ENDIAN);
        for (int frameIdx : kept) {
            buf.putShort((short) (frameIdx & 0xFFFF));
            for (int c = 0; c < CHANNELS; c++) {
                buf.putShort((short) (q[frameIdx][c] & 0xFFFF));
            }
        }

        return new VinylRecordData(title, labelColorRgb, sourceDiscId, n, lo, hi, buf.array());
    }

    private static List<Integer> selectKeyframes(int[][] q, int n, int maxKeyframes) {
        if (n <= 2) {
            List<Integer> trivial = new ArrayList<>();
            for (int i = 0; i < n; i++) trivial.add(i);
            return trivial;
        }
        double tol = 180.0; // ~0.27% of full-scale range
        for (int attempt = 0; attempt < 8; attempt++) {
            boolean[] mark = new boolean[n];
            mark[0] = true;
            mark[n - 1] = true;
            markDouglasPeucker(q, 0, n - 1, tol, mark);
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (mark[i]) idx.add(i);
            }
            if (idx.size() <= maxKeyframes) {
                return idx;
            }
            tol *= 2.0;
        }
        // Guaranteed hard cap fallback: evenly decimated indices including endpoints
        List<Integer> uniform = new ArrayList<>(maxKeyframes);
        for (int k = 0; k < maxKeyframes; k++) {
            int idx = (int) Math.round(k * (n - 1.0) / (maxKeyframes - 1.0));
            if (uniform.isEmpty() || uniform.get(uniform.size() - 1) != idx) {
                uniform.add(idx);
            }
        }
        return uniform;
    }

    private static void markDouglasPeucker(int[][] q, int start, int end, double tol, boolean[] mark) {
        if (end - start <= 1) {
            return;
        }
        int bestIdx = -1;
        double bestErr = tol;
        double span = end - start;
        for (int i = start + 1; i < end; i++) {
            double u = (i - start) / span;
            double maxChErr = 0.0;
            for (int c = 0; c < CHANNELS; c++) {
                double interp = q[start][c] + (q[end][c] - q[start][c]) * u;
                double err = Math.abs(q[i][c] - interp);
                if (err > maxChErr) {
                    maxChErr = err;
                }
            }
            if (maxChErr > bestErr) {
                bestErr = maxChErr;
                bestIdx = i;
            }
        }
        if (bestIdx > start) {
            mark[bestIdx] = true;
            markDouglasPeucker(q, start, bestIdx, tol, mark);
            markDouglasPeucker(q, bestIdx, end, tol, mark);
        }
    }

    /**
     * Smoothly evaluates all 4 analog channels at normalized playback progress {@code progress01}
     * ({@code 0.0..1.0}) via binary search + linear interpolation between stored keyframes.
     */
    public double[] sampleAtProgress(double progress01) {
        double[] out = new double[CHANNELS];
        int kfCount = keyframeCount();
        if (kfCount == 0 || totalFrames <= 0) {
            return out;
        }
        double clamped = Double.isFinite(progress01) ? Math.max(0.0, Math.min(1.0, progress01)) : 0.0;
        double targetFrame = clamped * Math.max(0, totalFrames - 1);

        if (kfCount == 1) {
            readKeyframeValues(0, out);
            return out;
        }

        int lo = 0;
        int hi = kfCount - 1;
        int firstFrame = readFrameIndex(0);
        int lastFrame = readFrameIndex(hi);
        if (targetFrame <= firstFrame) {
            readKeyframeValues(0, out);
            return out;
        }
        if (targetFrame >= lastFrame) {
            readKeyframeValues(hi, out);
            return out;
        }

        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (readFrameIndex(mid) <= targetFrame) {
                lo = mid;
            } else {
                hi = mid;
            }
        }

        int f0 = readFrameIndex(lo);
        int f1 = readFrameIndex(hi);
        double u = (f1 > f0) ? (targetFrame - f0) / (f1 - f0) : 0.0;
        double[] a = new double[CHANNELS];
        double[] b = new double[CHANNELS];
        readKeyframeValues(lo, a);
        readKeyframeValues(hi, b);
        for (int c = 0; c < CHANNELS; c++) {
            out[c] = a[c] + (b[c] - a[c]) * u;
        }
        return out;
    }

    private int readFrameIndex(int kfIndex) {
        int off = kfIndex * BYTES_PER_KEYFRAME;
        return (packedKeyframes[off] & 0xFF) | ((packedKeyframes[off + 1] & 0xFF) << 8);
    }

    private void readKeyframeValues(int kfIndex, double[] dest) {
        int off = kfIndex * BYTES_PER_KEYFRAME + 2;
        for (int c = 0; c < CHANNELS; c++) {
            int qVal = (packedKeyframes[off + c * 2] & 0xFF)
                    | ((packedKeyframes[off + c * 2 + 1] & 0xFF) << 8);
            double norm = qVal / 65535.0;
            dest[c] = chMin[c] + norm * (chMax[c] - chMin[c]);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof VinylRecordData that)) return false;
        return labelColorRgb == that.labelColorRgb
                && totalFrames == that.totalFrames
                && Objects.equals(title, that.title)
                && Objects.equals(sourceDiscId, that.sourceDiscId)
                && Arrays.equals(chMin, that.chMin)
                && Arrays.equals(chMax, that.chMax)
                && Arrays.equals(packedKeyframes, that.packedKeyframes);
    }

    @Override
    public int hashCode() {
        int r = Objects.hash(title, labelColorRgb, sourceDiscId, totalFrames);
        r = 31 * r + Arrays.hashCode(chMin);
        r = 31 * r + Arrays.hashCode(chMax);
        r = 31 * r + Arrays.hashCode(packedKeyframes);
        return r;
    }
}

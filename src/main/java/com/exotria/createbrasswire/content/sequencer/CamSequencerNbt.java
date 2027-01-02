package com.exotria.createbrasswire.content.sequencer;

import com.exotria.createbrasswire.core.sequencer.CamSequencerData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamSpan;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamTrack;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.sequencer.CamSequencerEngine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * Versioned NBT serialization bridge for {@link CamSequencerData} and
 * {@link CamSequencerEngine.RuntimeState}.
 *
 * <p>Keeps server-only transient playback accumulators separate from client sync summaries so live
 * ticking never floods chunk packets while the GUI editor and in-world sweeping playhead stay
 * strictly accurate.
 */
public final class CamSequencerNbt {

    public static final String KEY_VER = "CamVer";
    public static final String KEY_TRACK_COUNT = "Tracks";
    public static final String KEY_STEP_COUNT = "Steps";
    public static final String KEY_INTERVAL = "Interval";
    public static final String KEY_MODE = "Mode";
    public static final String KEY_SCRUB = "Scrub";
    public static final String KEY_TRACK_LIST = "TrackList";

    private static final String KEY_RUNTIME = "CamRt";
    private static final String KEY_ACTIVE_STEP = "ActStep";
    private static final String KEY_RUNNING = "Running";
    private static final String KEY_MANUAL_PLAY = "ManPlay";

    private CamSequencerNbt() {}

    public static void writeConfigToTag(CompoundTag tag, CamSequencerData data) {
        CamSequencerData safe = data == null ? CamSequencerData.emptyDefault() : data;
        tag.putInt(KEY_VER, safe.schemaVersion());
        tag.putInt(KEY_TRACK_COUNT, safe.trackCount());
        tag.putInt(KEY_STEP_COUNT, safe.stepCount());
        tag.putInt(KEY_INTERVAL, safe.intervalTicks());
        tag.putString(KEY_MODE, safe.playbackMode().serializedName());
        tag.putString(KEY_SCRUB, safe.scrubMode().serializedName());

        ListTag trackList = new ListTag();
        for (int i = 0; i < CamSequencerData.MAX_TRACKS; i++) {
            CamTrack t = safe.track(i);
            CompoundTag tt = new CompoundTag();
            if (!t.name().isEmpty()) {
                tt.putString("N", t.name());
            }
            if (t.interpolation() != TrackInterpolation.STEP) {
                tt.putString("I", t.interpolation().serializedName());
            }
            if (!t.spans().isEmpty()) {
                ListTag spanList = new ListTag();
                for (CamSpan sp : t.spans()) {
                    CompoundTag st = new CompoundTag();
                    st.putInt("S", sp.startStep());
                    st.putInt("E", sp.endStep());
                    if (Math.abs(sp.value() - 1.0) > 1e-9) {
                        st.putDouble("V", sp.value());
                    }
                    spanList.add(st);
                }
                tt.put("Sp", spanList);
            }
            trackList.add(tt);
        }
        tag.put(KEY_TRACK_LIST, trackList);
    }

    public static CamSequencerData readConfigFromTag(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return CamSequencerData.emptyDefault();
        }
        int ver = tag.contains(KEY_VER) ? tag.getInt(KEY_VER) : CamSequencerData.SCHEMA_VERSION;
        int trackCount = tag.contains(KEY_TRACK_COUNT) ? tag.getInt(KEY_TRACK_COUNT) : CamSequencerData.SIMPLE_TRACKS;
        int stepCount = tag.contains(KEY_STEP_COUNT) ? tag.getInt(KEY_STEP_COUNT) : CamSequencerData.SIMPLE_STEPS;
        int interval = tag.contains(KEY_INTERVAL) ? tag.getInt(KEY_INTERVAL) : CamSequencerData.DEFAULT_INTERVAL_TICKS;
        PlaybackMode mode = PlaybackMode.byName(tag.getString(KEY_MODE));
        ScrubMode scrub = ScrubMode.byName(tag.getString(KEY_SCRUB));

        List<CamTrack> tracks = new ArrayList<>(CamSequencerData.MAX_TRACKS);
        if (tag.contains(KEY_TRACK_LIST, Tag.TAG_LIST)) {
            ListTag trackList = tag.getList(KEY_TRACK_LIST, Tag.TAG_COMPOUND);
            int limit = Math.min(trackList.size(), CamSequencerData.MAX_TRACKS);
            for (int i = 0; i < limit; i++) {
                CompoundTag tt = trackList.getCompound(i);
                String name = tt.getString("N");
                TrackInterpolation interp = TrackInterpolation.byName(tt.getString("I"));
                List<CamSpan> spans = new ArrayList<>();
                if (tt.contains("Sp", Tag.TAG_LIST)) {
                    ListTag spanList = tt.getList("Sp", Tag.TAG_COMPOUND);
                    int spLimit = Math.min(spanList.size(), CamSequencerData.MAX_STEPS);
                    for (int j = 0; j < spLimit; j++) {
                        CompoundTag st = spanList.getCompound(j);
                        int start = st.getInt("S");
                        int end = st.contains("E") ? st.getInt("E") : start;
                        double val = st.contains("V") ? st.getDouble("V") : 1.0;
                        spans.add(new CamSpan(start, end, val));
                    }
                }
                tracks.add(new CamTrack(name, interp, spans));
            }
        }
        return new CamSequencerData(ver, trackCount, stepCount, interval, mode, scrub, tracks);
    }

    /** Persists full server runtime playback state (never sent in clientSync packets). */
    public static void writeServerRuntimeToTag(CompoundTag tag, CamSequencerEngine.RuntimeState state) {
        CompoundTag rt = new CompoundTag();
        rt.putDouble("Phase", state.phase());
        rt.putInt("Step", state.activeStep());
        rt.putBoolean("Init", state.initialized());
        rt.putBoolean("Adv", state.wasAdvancing());
        rt.putBoolean("PrevPlay", state.prevPlay());
        rt.putBoolean("OneShot", state.oneShotActive());
        rt.putBoolean("ManPlay", state.manualPlaying());
        rt.putBoolean("Run", state.running());
        rt.putBoolean("Fin", state.finishedPulse());
        tag.put(KEY_RUNTIME, rt);
    }

    /** Sends compact playhead summary to clients for the 3x3 faceplate sweep & GUI cursor. */
    public static void writeClientPlayheadSummary(CompoundTag tag, CamSequencerEngine.RuntimeState state) {
        tag.putInt(KEY_ACTIVE_STEP, state.activeStep());
        tag.putBoolean(KEY_RUNNING, state.running());
        tag.putBoolean(KEY_MANUAL_PLAY, state.manualPlaying());
    }

    public static void readRuntimeFromTag(CompoundTag tag, CamSequencerEngine.RuntimeState state) {
        if (tag == null) {
            return;
        }
        if (tag.contains(KEY_RUNTIME, Tag.TAG_COMPOUND)) {
            CompoundTag rt = tag.getCompound(KEY_RUNTIME);
            state.setPhase(rt.getDouble("Phase"));
            state.setActiveStep(rt.getInt("Step"));
            state.setInitialized(rt.getBoolean("Init"));
            state.setWasAdvancing(rt.getBoolean("Adv"));
            state.setPrevPlay(rt.getBoolean("PrevPlay"));
            state.setOneShotActive(rt.getBoolean("OneShot"));
            state.setManualPlaying(rt.getBoolean("ManPlay"));
            state.setRunning(rt.getBoolean("Run"));
            state.setFinishedPulse(rt.getBoolean("Fin"));
            // Reset lastTick on load so first tick after chunk reload computes dt = 0 (zero jump)
            state.setLastTick(Long.MIN_VALUE);
        } else {
            if (tag.contains(KEY_ACTIVE_STEP)) {
                state.setActiveStep(tag.getInt(KEY_ACTIVE_STEP));
            }
            state.setRunning(tag.getBoolean(KEY_RUNNING));
            state.setManualPlaying(tag.getBoolean(KEY_MANUAL_PLAY));
        }
    }

    public static void stripTransientKeys(CompoundTag tag) {
        tag.remove(KEY_RUNTIME);
        tag.remove(KEY_ACTIVE_STEP);
        tag.remove(KEY_RUNNING);
        tag.remove(KEY_MANUAL_PLAY);
    }
}

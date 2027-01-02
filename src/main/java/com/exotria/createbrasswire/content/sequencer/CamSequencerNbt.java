package com.exotria.createbrasswire.content.sequencer;

import com.exotria.createbrasswire.core.sequencer.CamSequencerData;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamSpan;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.CamTrack;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.PlaybackMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.ScrubMode;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackInterpolation;
import com.exotria.createbrasswire.core.sequencer.CamSequencerData.TrackKind;
import com.exotria.createbrasswire.core.sequencer.CamSequencerEngine;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * Versioned NBT serialization bridge for {@link CamSequencerData} and
 * {@link CamSequencerEngine.RuntimeState} (backwards-compatible across v1 and v2 Slice D schemas).
 */
public final class CamSequencerNbt {

    public static final String KEY_VER = "CamVer";
    public static final String KEY_TRACK_COUNT = "Tracks";
    public static final String KEY_STEP_COUNT = "Steps";
    public static final String KEY_INTERVAL = "Interval";
    public static final String KEY_MODE = "Mode";
    public static final String KEY_SCRUB = "Scrub";
    public static final String KEY_SUS_START = "SusS";
    public static final String KEY_SUS_END = "SusE";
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
        if (safe.hasSustainRegion()) {
            tag.putInt(KEY_SUS_START, safe.sustainStartStep());
            tag.putInt(KEY_SUS_END, safe.sustainEndStep());
        } else {
            tag.remove(KEY_SUS_START);
            tag.remove(KEY_SUS_END);
        }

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
            if (t.kind() != TrackKind.NUMBER) {
                tt.putString("K", t.kind().serializedName());
            }
            if (!t.spans().isEmpty()) {
                ListTag spanList = new ListTag();
                for (CamSpan sp : t.spans()) {
                    CompoundTag st = new CompoundTag();
                    st.putInt("S", sp.startStep());
                    st.putInt("E", sp.endStep());
                    if (sp.isPassThrough()) {
                        st.putInt("P", sp.passInput());
                    } else {
                        if (Math.abs(sp.value() - 1.0) > 1e-9) {
                            st.putDouble("V", sp.value());
                        }
                        if (!sp.textValue().isEmpty()) {
                            st.putString("T", sp.textValue());
                        }
                        Vec3d vec = sp.vecValue();
                        if (vec.x() != 0.0 || vec.y() != 0.0 || vec.z() != 0.0) {
                            st.putDouble("VX", vec.x());
                            st.putDouble("VY", vec.y());
                            st.putDouble("VZ", vec.z());
                        }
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
        int susStart = tag.contains(KEY_SUS_START) ? tag.getInt(KEY_SUS_START) : -1;
        int susEnd = tag.contains(KEY_SUS_END) ? tag.getInt(KEY_SUS_END) : -1;

        List<CamTrack> tracks = new ArrayList<>(CamSequencerData.MAX_TRACKS);
        if (tag.contains(KEY_TRACK_LIST, Tag.TAG_LIST)) {
            ListTag trackList = tag.getList(KEY_TRACK_LIST, Tag.TAG_COMPOUND);
            int limit = Math.min(trackList.size(), CamSequencerData.MAX_TRACKS);
            for (int i = 0; i < limit; i++) {
                CompoundTag tt = trackList.getCompound(i);
                String name = tt.getString("N");
                TrackInterpolation interp = TrackInterpolation.byName(tt.getString("I"));
                TrackKind kind = TrackKind.byName(tt.getString("K"));
                List<CamSpan> spans = new ArrayList<>();
                if (tt.contains("Sp", Tag.TAG_LIST)) {
                    ListTag spanList = tt.getList("Sp", Tag.TAG_COMPOUND);
                    int spLimit = Math.min(spanList.size(), CamSequencerData.MAX_STEPS);
                    for (int j = 0; j < spLimit; j++) {
                        CompoundTag st = spanList.getCompound(j);
                        int start = st.getInt("S");
                        int end = st.contains("E") ? st.getInt("E") : start;
                        int pass = st.contains("P") ? st.getInt("P") : -1;
                        double val = st.contains("V") ? st.getDouble("V") : 1.0;
                        String text = st.getString("T");
                        Vec3d vec = (st.contains("VX") || st.contains("VY") || st.contains("VZ"))
                                ? new Vec3d(st.getDouble("VX"), st.getDouble("VY"), st.getDouble("VZ"))
                                : Vec3d.ZERO;
                        spans.add(new CamSpan(start, end, val, text, vec, pass));
                    }
                }
                tracks.add(new CamTrack(name, interp, kind, spans));
            }
        }
        return new CamSequencerData(ver, trackCount, stepCount, interval, mode, scrub, susStart, susEnd, tracks);
    }

    /** Persists full server runtime playback state (never sent in clientSync packets). */
    public static void writeServerRuntimeToTag(CompoundTag tag, CamSequencerEngine.RuntimeState state) {
        CompoundTag rt = new CompoundTag();
        rt.putDouble("Phase", state.phase());
        rt.putInt("Step", state.activeStep());
        rt.putInt("PrevStep", state.prevEvaluatedStep());
        rt.putBoolean("Init", state.initialized());
        rt.putBoolean("Adv", state.wasAdvancing());
        rt.putBoolean("PrevPlay", state.prevPlay());
        rt.putBoolean("OneShot", state.oneShotActive());
        rt.putBoolean("SusOut", state.sustainOutroActive());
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
            state.setPrevEvaluatedStep(rt.contains("PrevStep") ? rt.getInt("PrevStep") : -1);
            state.setInitialized(rt.getBoolean("Init"));
            state.setWasAdvancing(rt.getBoolean("Adv"));
            state.setPrevPlay(rt.getBoolean("PrevPlay"));
            state.setOneShotActive(rt.getBoolean("OneShot"));
            state.setSustainOutroActive(rt.getBoolean("SusOut"));
            state.setManualPlaying(rt.getBoolean("ManPlay"));
            state.setRunning(rt.getBoolean("Run"));
            state.setFinishedPulse(rt.getBoolean("Fin"));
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

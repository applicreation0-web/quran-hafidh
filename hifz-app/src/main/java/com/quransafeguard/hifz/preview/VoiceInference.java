package com.quransafeguard.hifz.preview;

import android.app.Activity;
import org.json.JSONObject;

/** Recognition transport only. Capture and take ownership remain with the native recorder. */
interface VoiceInference {
    interface Callbacks {
        void ready();
        /** An idle channel was retired after an interrupted corrective capture. Main thread only. */
        default void retired() {}
        void started(int generation);
        void event(int generation, String json);
        void frameDone(int generation);
        default void paused(int generation) {}
        default void resumed(int generation) {}
        default void renewalDue(int generation) {}
        void finished(int generation, String json);
        default void finishedWithoutEvaluation(int generation) { failed("EVALUATION_UNAVAILABLE"); }
        void failed(String code);
    }

    void initialize();
    default void setCorrectiveCapture() {}
    void start(int generation, JSONObject passage);
    default void pause(int generation) { throw new UnsupportedOperationException(); }
    void frame(int generation, byte[] pcm);
    void resume(int generation);
    void end(int generation);
    void close();

    static VoiceInference open(Activity activity, Callbacks callbacks) {
        try {
            String bridge = BuildConfig.TAJWEEDFORMER_CARRYOVER ? "CarryoverInference"
                : BuildConfig.TAJWEEDFORMER_ENABLED ? "TajweedCaptureBridge" : "HeekmaInference";
            return (VoiceInference) Class.forName("com.quransafeguard.hifz.preview." + bridge)
                .getDeclaredConstructor(Activity.class, Callbacks.class)
                .newInstance(activity, callbacks);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Selected voice runtime unavailable", e);
        }
    }
}

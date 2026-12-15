package com.quransafeguard.hifz.preview;

import android.app.Activity;
import org.json.JSONObject;

/** Recognition transport only. Capture and take ownership remain with the native recorder. */
interface VoiceInference {
    interface Callbacks {
        void ready();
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
    void start(int generation, JSONObject passage);
    default void pause(int generation) { throw new UnsupportedOperationException(); }
    void frame(int generation, byte[] pcm);
    void resume(int generation);
    void end(int generation);
    void close();

    static VoiceInference open(Activity activity, Callbacks callbacks) {
        try {
            return (VoiceInference) Class.forName(BuildConfig.TAJWEEDFORMER_ENABLED
                ? "com.quransafeguard.hifz.preview.TajweedCaptureBridge"
                : "com.quransafeguard.hifz.preview.HeekmaInference")
                .getDeclaredConstructor(Activity.class, Callbacks.class)
                .newInstance(activity, callbacks);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Selected voice runtime unavailable", e);
        }
    }
}

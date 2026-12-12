package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.embedding.engine.dart.DartExecutor;
import io.flutter.plugin.common.MethodChannel;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Headless Android adapter for the pinned official Dart recognition engine. */
final class HeekmaInference implements VoiceInference {
    static final String MODEL_ASSET = "alheekma/model.onnx";
    private static final String MODEL_HASH =
        "31755836528da336a6192121cd7bc82cb41752dddb65566fd000b89c8686da6b";
    private static final long MODEL_SIZE = 72_705_392L;
    private static final Object MODEL_INSTALL = new Object();
    private static final java.util.concurrent.atomic.AtomicReference<HeekmaInference> MIC_OWNER = new java.util.concurrent.atomic.AtomicReference<>();

    private final Activity activity;
    private final Callbacks callbacks;
    private final Handler main = new Handler(Looper.getMainLooper());
    private FlutterEngine engine;
    private MethodChannel channel;
    private boolean closed, dartReady;
    private int liveGeneration;
    private boolean nativeCapture, startAcknowledged;
    private final java.util.List<String> earlyEvents = new java.util.ArrayList<>();
    private File model;

    public HeekmaInference(Activity activity, Callbacks callbacks) {
        this.activity = activity;
        this.callbacks = callbacks;
    }

    @Override public void initialize() {
        new Thread(() -> {
            try {
                File installed = installModel();
                main.post(() -> openEngine(installed));
            } catch (Exception e) {
                main.post(() -> { if (!closed) callbacks.failed("HEEKMA_MODEL"); });
            }
        }, "haafidh-voice-model").start();
    }

    private File installModel() throws Exception {
        synchronized (MODEL_INSTALL) {
            File dir = new File(activity.getNoBackupFilesDir(), "alheekma");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Model directory");
            File target = new File(dir, MODEL_HASH + ".onnx");
            if (target.isFile() && target.length() == MODEL_SIZE && modelMatches(target)) return target;
            File temp = new File(dir, "model.tmp");
            try {
                try (InputStream input = activity.getAssets().open(MODEL_ASSET);
                     FileOutputStream output = new FileOutputStream(temp)) {
                    byte[] buffer = new byte[128 * 1024];
                    int length;
                    while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
                    output.getFD().sync();
                }
                if (temp.length() != MODEL_SIZE || !modelMatches(temp) || !temp.renameTo(target))
                    throw new IllegalStateException("Bad model digest");
            } finally {
                if (temp.exists()) temp.delete();
            }
            return target;
        }
    }

    private static boolean modelMatches(File file) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new DigestInputStream(new java.io.FileInputStream(file), sha)) {
            byte[] buffer = new byte[128 * 1024];
            while (input.read(buffer) != -1) {}
        }
        byte[] expected = new byte[32];
        for (int i = 0; i < expected.length; i++)
            expected[i] = (byte) Integer.parseInt(MODEL_HASH.substring(i * 2, i * 2 + 2), 16);
        return MessageDigest.isEqual(expected, sha.digest());
    }

    private void openEngine(File installed) {
        if (closed) return;
        try {
            model = installed;
            engine = new FlutterEngine(activity.getApplicationContext());
            // The official record plugin needs the Activity for permission and lifecycle.
            androidx.lifecycle.LifecycleOwner owner = new androidx.lifecycle.LifecycleOwner() {
                private final androidx.lifecycle.LifecycleRegistry lifecycle = new androidx.lifecycle.LifecycleRegistry(this);
                @Override public androidx.lifecycle.Lifecycle getLifecycle() { return lifecycle; }
            };
            ((androidx.lifecycle.LifecycleRegistry)owner.getLifecycle()).setCurrentState(androidx.lifecycle.Lifecycle.State.CREATED);
            engine.getActivityControlSurface().attachToActivity(new io.flutter.embedding.android.ExclusiveAppComponent<Activity>() {
                @Override public Activity getAppComponent() { return activity; }
                @Override public void detachFromFlutterEngine() { }
            }, owner.getLifecycle());
            channel = new MethodChannel(engine.getDartExecutor().getBinaryMessenger(), "haafidh/alheekma/v1");
            channel.setMethodCallHandler((call, result) -> {
                if ("ready".equals(call.method) && !dartReady && !closed) {
                    dartReady = true;
                    result.success(null);
                    callbacks.ready();
                } else if ("events".equals(call.method) && nativeCapture && !closed) {
                    try {
                        if(startAcknowledged)deliver(liveGeneration, new JSONArray((String) call.arguments));
                        else earlyEvents.add((String)call.arguments);
                        result.success(null);
                    }
                    catch (Exception invalid) { result.error("events", null, null); callbacks.failed("HEEKMA_PROTOCOL"); }
                } else {
                    result.notImplemented();
                }
            });
            engine.getDartExecutor().executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault());
        } catch (RuntimeException | LinkageError failure) {
            callbacks.failed("HEEKMA_ENGINE");
        }
    }

    private void invoke(String method, Map<String,Object> args, java.util.function.Consumer<Object> success) {
        channel.invokeMethod(method, args, new MethodChannel.Result() {
            @Override public void success(Object value) {
                if (closed) return;
                try { success.accept(value); }
                catch (RuntimeException e) { callbacks.failed("HEEKMA_PROTOCOL"); }
            }
            @Override public void error(String code, String message, Object details) {
                if (!closed) callbacks.failed("HEEKMA_" + method.toUpperCase(java.util.Locale.ROOT));
            }
            @Override public void notImplemented() { error("", "", null); }
        });
    }

    @Override public void start(int generation, JSONObject passage) {
        startSession(generation, passage, true);
    }

    // Only instrumentation uses this deterministic fixture entrance.
    void startFixture(int generation, JSONObject passage) {
        startSession(generation, passage, false);
    }

    private void startSession(int generation, JSONObject passage, boolean nativeMic) {
        if(closed)return;
        if(nativeMic&&!MIC_OWNER.compareAndSet(null,this)){
            HeekmaInference outgoing=MIC_OWNER.get();
            if(outgoing==null||outgoing.closed){
                // A cancelled Activity still owns the official recorder until
                // Dart acknowledges shutdown. Keep waiting through recreation.
                main.postDelayed(()->startSession(generation,passage,true),50L);
            }else callbacks.failed("MIC_BUSY");
            return;
        }
        nativeCapture = nativeMic;
        startAcknowledged=false;earlyEvents.clear();
        liveGeneration = generation;
        Map<String,Object> args = new HashMap<>();
        args.put("generation", generation);
        args.put("passage", passage.toString());
        args.put("model", model.getAbsolutePath());
        invoke(nativeMic ? "start" : "startFixture", args, value -> {
            startAcknowledged=true;callbacks.started(generation);
            try {for(String events:earlyEvents)deliver(generation,new JSONArray(events));}
            catch(org.json.JSONException invalid){throw new IllegalArgumentException("Native events",invalid);}
            finally{earlyEvents.clear();}
        });
    }

    private void deliver(int generation, JSONArray events) {
        if (events == null || events.length() > 20000) throw new IllegalArgumentException("Voice event batch");
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) throw new IllegalArgumentException("Voice event");
            if (event.has("generation") && event.optInt("generation", -1) != generation) continue;
            callbacks.event(generation, event.toString());
        }
    }

    @Override public void pause(int generation) {
        invoke("pause", Collections.emptyMap(), value -> callbacks.paused(generation));
    }

    @Override public void frame(int generation, byte[] pcm) {
        if (nativeCapture) throw new IllegalStateException("Official session owns the microphone");
        invoke("frame", Collections.singletonMap("pcm", pcm), value -> {
            try { deliver(generation, new JSONArray((String) value)); }
            catch (org.json.JSONException e) { throw new IllegalArgumentException("Voice frame", e); }
            callbacks.frameDone(generation);
        });
    }

    @Override public void resume(int generation) {
        invoke("resume", Collections.emptyMap(), value -> callbacks.resumed(generation));
    }

    @Override public void end(int generation) {
        invoke("end", Collections.emptyMap(), value -> {
            try {
                JSONObject result = new JSONObject((String) value);
                deliver(generation, result.getJSONArray("events"));
                MIC_OWNER.compareAndSet(this,null);
                callbacks.finished(generation, result.getJSONArray("reports").toString());
            } catch (org.json.JSONException e) { throw new IllegalArgumentException("Voice result", e); }
        });
    }

    @Override public void close() {
        closed = true;
        FlutterEngine old = engine;
        MethodChannel transport = channel;
        engine = null;
        channel = null;
        if (old == null) {MIC_OWNER.compareAndSet(this,null);return;}
        if (transport == null || !dartReady) {
            old.getActivityControlSurface().detachFromActivity();
            old.destroy();
            MIC_OWNER.compareAndSet(this,null);
            return;
        }
        transport.setMethodCallHandler(null);
        boolean[] destroyed = {false};
        Runnable destroy = () -> { if (!destroyed[0]) { destroyed[0] = true; old.getActivityControlSurface().detachFromActivity(); old.destroy(); MIC_OWNER.compareAndSet(this,null); } };
        main.postDelayed(destroy, 95000);
        transport.invokeMethod("close", Collections.emptyMap(), new MethodChannel.Result() {
            private void finish() {
                main.removeCallbacks(destroy);
                main.post(destroy);
            }
            @Override public void success(Object value) { finish(); }
            @Override public void error(String code, String message, Object details) { finish(); }
            @Override public void notImplemented() { finish(); }
        });
    }
}

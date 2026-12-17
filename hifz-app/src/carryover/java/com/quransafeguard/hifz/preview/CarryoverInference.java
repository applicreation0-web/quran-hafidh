package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import io.flutter.embedding.android.ExclusiveAppComponent;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.embedding.engine.dart.DartExecutor;
import io.flutter.plugin.common.MethodChannel;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Passes the existing Android recorder's PCM to the official Flutter SDK. */
final class CarryoverInference implements VoiceInference {
    private static CarryoverInference owner;
    private static Long lastRenewalNotice;

    private final Activity activity;
    private final Callbacks callbacks;
    private FlutterEngine engine;
    private MethodChannel channel;
    private Integer generation;
    private boolean closed;
    private boolean dartReady;

    CarryoverInference(Activity activity, Callbacks callbacks) {
        this.activity = activity;
        this.callbacks = callbacks;
    }

    @Override public void initialize() {
        if (owner != null) {
            callbacks.failed("MIC_BUSY");
            return;
        }
        final String key;
        try {
            key = quranLabKey();
        } catch (IOException unavailable) {
            callbacks.failed("V4_ACTIVATION_MISSING");
            return;
        }
        owner = this;
        try {
            engine = new FlutterEngine(activity.getApplicationContext());
            LifecycleOwner owner = new LifecycleOwner() {
                private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
                @Override public LifecycleRegistry getLifecycle() { return lifecycle; }
            };
            ((LifecycleRegistry) owner.getLifecycle()).setCurrentState(Lifecycle.State.CREATED);
            engine.getActivityControlSurface().attachToActivity(new ExclusiveAppComponent<Activity>() {
                @Override public Activity getAppComponent() { return activity; }
                @Override public void detachFromFlutterEngine() { }
            }, owner.getLifecycle());
            channel = new MethodChannel(engine.getDartExecutor().getBinaryMessenger(), "haafidh/tajweedformer/v1");
            channel.setMethodCallHandler((call, result) -> {
                if (!closed && "captureFailed".equals(call.method)) {
                    if (call.arguments instanceof Integer && current((Integer) call.arguments))
                        callbacks.failed("V4_TRANSPORT");
                    result.success(null);
                    return;
                }
                if (closed || dartReady || !"ready".equals(call.method)) {
                    result.notImplemented();
                    return;
                }
                dartReady = true;
                result.success(null);
                invoke("initialize", Collections.singletonMap("key", key), value -> callbacks.ready());
            });
            engine.getDartExecutor().executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault());
        } catch (RuntimeException | LinkageError failure) {
            callbacks.failed("V4_TRANSPORT");
        }
    }

    /** The historical unsigned staging APK receives this asset offline before signing. */
    private String quranLabKey() throws IOException {
        if (!BuildConfig.QURANLAB_OFFLINE_INJECTION) return BuildConfig.QURANLAB_KEY;
        try (InputStream input = activity.getAssets().open("quranlab/activation.key");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[256];
            int length;
            while ((length = input.read(buffer)) != -1) {
                if (bytes.size() + length > 1024) throw new IOException("Invalid activation material");
                bytes.write(buffer, 0, length);
            }
            String key = new String(bytes.toByteArray(), StandardCharsets.US_ASCII).trim();
            if (!key.matches("qlk_v1_[A-Za-z0-9_-]+")) throw new IOException("Invalid activation material");
            return key;
        }
    }

    @Override public void start(int id, JSONObject passage) {
        if (closed || generation != null) return;
        generation = id;
        invoke("start", request(id, "passage", passage.toString()), value -> {
            if (!current(id)) return;
            callbacks.started(id);
            if (value instanceof Number) {
                long refresh = ((Number) value).longValue();
                if (lastRenewalNotice == null || lastRenewalNotice != refresh) {
                    lastRenewalNotice = refresh;
                    callbacks.renewalDue(id);
                }
            }
        });
    }

    @Override public void frame(int id, byte[] pcm) {
        if (!current(id)) return;
        invoke("frame", request(id, "pcm", pcm), value -> {
            if (!current(id)) return;
            if (value instanceof String) callbacks.event(id, (String) value);
            callbacks.frameDone(id);
        });
    }

    @Override public void resume(int id) {
        if (current(id)) callbacks.resumed(id);
    }

    @Override public void end(int id) {
        if (!current(id)) return;
        invoke("end", Collections.singletonMap("generation", id), value -> {
            if (!current(id)) return;
            if (!(value instanceof String)) {
                callbacks.failed("V4_TRANSPORT");
                return;
            }
            try {
                JSONObject result = new JSONObject((String) value);
                if (result.getInt("generation") != id) throw new JSONException("Capture generation");
                callbacks.event(id, result.getJSONObject("finalObservation").toString());
                result.remove("finalObservation");
                callbacks.event(id, result.toString());
                generation = null;
                callbacks.finished(id, new JSONArray().put(result).toString());
            } catch (JSONException invalid) {
                callbacks.failed("V4_TRANSPORT");
            }
        });
    }

    private static Map<String, Object> request(int generation, String name, Object value) {
        Map<String, Object> args = new HashMap<>();
        args.put("generation", generation);
        args.put(name, value);
        return args;
    }

    private boolean current(int id) {
        return !closed && generation != null && generation == id;
    }

    private void invoke(String method, Map<String, Object> args, Consumer<Object> success) {
        channel.invokeMethod(method, args, new MethodChannel.Result() {
            @Override public void success(Object value) {
                if (!closed) success.accept(value);
            }
            @Override public void error(String code, String message, Object details) {
                if (!closed) callbacks.failed(code != null && code.matches("V4_[A-Za-z0-9_]{1,60}")
                    ? code : "V4_TRANSPORT");
            }
            @Override public void notImplemented() { error(null, null, null); }
        });
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        generation = null;
        final FlutterEngine closing = engine;
        engine = null;
        if (closing == null) {
            if (owner == this) owner = null;
            return;
        }
        if (channel == null || !dartReady) {
            destroy(closing);
            return;
        }
        channel.setMethodCallHandler(null);
        final Handler main = new Handler(Looper.getMainLooper());
        final Runnable cleanup = () -> destroy(closing);
        main.postDelayed(cleanup, 95_000);
        channel.invokeMethod("close", null, new MethodChannel.Result() {
            private void finish() {
                main.removeCallbacks(cleanup);
                main.post(cleanup);
            }
            @Override public void success(Object value) { finish(); }
            @Override public void error(String code, String message, Object details) { finish(); }
            @Override public void notImplemented() { finish(); }
        });
    }

    private void destroy(FlutterEngine engine) {
        if (owner != this) return;
        try {
            engine.getActivityControlSurface().detachFromActivity();
            engine.destroy();
        } finally {
            owner = null;
        }
    }
}

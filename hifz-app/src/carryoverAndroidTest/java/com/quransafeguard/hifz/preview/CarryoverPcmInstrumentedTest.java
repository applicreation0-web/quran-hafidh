package com.quransafeguard.hifz.preview;

import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real public recitation through the app transport and official SDK on Android. */
public final class CarryoverPcmInstrumentedTest {
    @Test public void continuousFatihaReachesOrderedDrain() throws Exception {
        byte[] pcm = fixture("folio-1.pcm");
        JSONArray verses = new JSONArray(new String(fixture("folio-1.json"), StandardCharsets.UTF_8));
        JSONObject passage = new JSONObject().put("v4ReferenceVerses", verses);
        int expectedWords = 0;
        for (int i = 0; i < verses.length(); i++) expectedWords += verses.getJSONObject(i).getInt("words");
        assertEquals(29, expectedWords);

        LinkedBlockingQueue<String> acks = new LinkedBlockingQueue<>();
        AtomicReference<VoiceInference> engine = new AtomicReference<>();
        AtomicReference<JSONObject> observation = new AtomicReference<>();
        AtomicReference<JSONObject> batch = new AtomicReference<>();
        try (ActivityScenario<SettingsActivity> activity = ActivityScenario.launch(SettingsActivity.class)) {
            try {
                activity.onActivity(a -> {
                    engine.set(VoiceInference.open(a, new VoiceInference.Callbacks() {
                        @Override public void ready() { acks.add("ready"); }
                        @Override public void started(int generation) { acks.add("start:" + generation); }
                        @Override public void frameDone(int generation) { acks.add("frame:" + generation); }
                        @Override public void event(int generation, String json) {
                            try {
                                JSONObject event = new JSONObject(json);
                                if ("v4_observed".equals(event.getString("type"))) observation.set(event);
                                if ("v4_carryover_final".equals(event.getString("type"))) batch.set(event);
                            } catch (Exception invalid) {
                                acks.add("invalid-event");
                            }
                        }
                        @Override public void finished(int generation, String data) { acks.add("drain:" + generation); }
                        @Override public void finishedWithoutEvaluation(int generation) { acks.add("unexpected-rating"); }
                        @Override public void failed(String code) { acks.add(code); }
                    }));
                    engine.get().initialize();
                });
                await(acks, "ready");
                activity.onActivity(a -> engine.get().start(1, passage));
                await(acks, "start:1");
                for (int offset = 0; offset < pcm.length; offset += 2560) {
                    byte[] frame = Arrays.copyOfRange(pcm, offset, Math.min(offset + 2560, pcm.length));
                    activity.onActivity(a -> engine.get().frame(1, frame));
                    await(acks, "frame:1");
                }
                long end = SystemClock.elapsedRealtime();
                activity.onActivity(a -> engine.get().end(1));
                await(acks, "drain:1");
                long elapsed = SystemClock.elapsedRealtime() - end;
                assertNotNull(batch.get());
                assertNotNull(observation.get());
                assertEquals(1, batch.get().getInt("generation"));
                JSONArray visible = observation.get().getJSONArray("words");
                JSONArray diagnostics = batch.get().getJSONArray("diagnostics");
                int lastWord = verses.getJSONObject(6).getInt("words");
                boolean lastObserved = false;
                for (int i = 0; i < visible.length(); i++) {
                    JSONObject word = visible.getJSONObject(i);
                    if (word.getInt("ayah") == 7 && word.getInt("word") == lastWord) lastObserved = true;
                }
                Bundle result = new Bundle();
                result.putInt("haafidh_carryover_fatiha_words", visible.length());
                result.putInt("haafidh_carryover_fatiha_expected", expectedWords);
                result.putInt("haafidh_carryover_fatiha_native_events", diagnostics.length());
                result.putInt("haafidh_carryover_last_word", lastObserved ? 1 : 0);
                result.putLong("haafidh_carryover_drain_ms", elapsed);
                InstrumentationRegistry.getInstrumentation().sendStatus(0, result);
                assertTrue("No native diagnostic event in the drained Fatiha take", diagnostics.length() > 0);
                // Compare coordinates for the public fixture. A native skipped verdict
                // is evidence to retain, not a successful recognition or a confirmed fault.
                for (int ayah = 1; ayah <= verses.length(); ayah++) {
                    int words = verses.getJSONObject(ayah - 1).getInt("words");
                    for (int index = 1; index <= words; index++) {
                        boolean projected = false;
                        for (int i = 0; i < visible.length(); i++) {
                            JSONObject word = visible.getJSONObject(i);
                            if (word.getInt("ayah") == ayah && word.getInt("word") == index) projected = true;
                        }
                        boolean recognized = false;
                        boolean skipped = false;
                        for (int i = 0; i < diagnostics.length(); i++) {
                            JSONObject event = diagnostics.getJSONObject(i);
                            JSONObject word = event.getJSONObject("location");
                            assertEquals(1, word.getInt("surah"));
                            if (word.getInt("ayah") != ayah || word.getInt("word") != index) continue;
                            switch (event.getString("verdict")) {
                                case "correct": case "tajweedWarning": recognized = true; break;
                                case "skipped": skipped = true; break;
                                default: fail("Unexpected native verdict");
                            }
                        }
                        String verdict = recognized ? "recognized" : skipped ? "skipped" : "missing";
                        if (!projected || !recognized) {
                            Bundle gap = new Bundle();
                            gap.putString("haafidh_carryover_coordinate", "1:" + ayah + ":" + index +
                                " native=" + verdict + " projected=" + projected);
                            InstrumentationRegistry.getInstrumentation().sendStatus(0, gap);
                        }
                        assertEquals("Mismatch at " + ayah + ":" + index, recognized, projected);
                    }
                }
                assertTrue("Last word absent before the end acknowledgement", lastObserved);
            } finally {
                if (engine.get() != null) activity.onActivity(a -> engine.get().close());
            }
        }
    }

    private static void await(LinkedBlockingQueue<String> acks, String expected) throws InterruptedException {
        assertEquals("Missing or unexpected Android transport response", expected, acks.poll(120, TimeUnit.SECONDS));
    }

    private static byte[] fixture(String filename) throws Exception {
        try (InputStream input = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(filename);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int length;
            while ((length = input.read(buffer)) != -1) bytes.write(buffer, 0, length);
            return bytes.toByteArray();
        }
    }
}

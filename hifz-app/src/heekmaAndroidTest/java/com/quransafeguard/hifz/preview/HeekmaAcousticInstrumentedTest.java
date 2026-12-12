package com.quransafeguard.hifz.preview;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HeekmaAcousticInstrumentedTest {
    private static final int GENERATION = 1;
    private static final int FRAME_BYTES = 2560;

    @Test public void verifiedHussaryAndSilenceUseOfficialAndroidEngine() throws Exception {
        runCorpus();
    }

    private void runCorpus() throws Exception {
        try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(StudyReaderActivity.class)) {
            Capture capture = new Capture();
            scenario.onActivity(activity -> {
                capture.runtime = new HeekmaInference(activity, capture);
                capture.runtime.initialize();
            });
            try {
                capture.await();
                JSONArray results = new JSONArray();
                results.put(run(scenario, capture, "silence", 83, 84, new byte[96000]));
                results.put(run(scenario, capture, "multipage-2-83-84", 83, 84,
                    join(pcm("002083.pcm"), pcm("002084.pcm"), new byte[96000])));
                results.put(run(scenario, capture, "controlled-skip-2-111", 110, 112,
                    join(pcm("002110.pcm"), pcm("002112.pcm"), new byte[96000])));
                scenario.onActivity(activity -> {
                    File out = new File(activity.getExternalFilesDir(null), "heekma-corpus.json");
                    try (FileOutputStream to = new FileOutputStream(out)) {
                        to.write(results.toString(2).getBytes(StandardCharsets.UTF_8));
                    } catch (Exception e) { throw new AssertionError(e); }
                });
                assertEquals(0, results.getJSONObject(0).getInt("visibleWords"));
                assertEquals(0, results.getJSONObject(0).getInt("reports"));
                JSONObject multipage = results.getJSONObject(1);
                JSONObject skipped = results.getJSONObject(2);
                assertEquals("All correct words across the two folios must be recognised", 44,
                    multipage.getInt("visibleWords"));
                assertEquals("No false report for the correct multipage reference", 0,
                    multipage.getInt("reports"));
                assertTrue("Previously missing 2:83 word 3 must be present",
                    multipage.getJSONArray("coordinates").toString().contains("\"83:3\""));
                assertEquals("All recited words surrounding the skip must be recognised", 34,
                    skipped.getInt("visibleWords"));
                assertEquals("Skipped ayah must remain masked", 0, skipped.getInt("visibleInSkippedAyah"));
                assertEquals("Skipped ayah must remain masked during capture",0,skipped.getInt("liveSkippedWords"));
                assertEquals("The omitted ayah must be one report", 1, skipped.getInt("reports"));
                JSONObject signal=skipped.getJSONArray("checker").getJSONObject(0);
                assertEquals("skipped_passage",signal.getString("errorClass"));
                assertEquals(111,signal.getJSONObject("location").getInt("ayah"));
                assertEquals(1,signal.getJSONObject("location").getInt("word"));
            } finally {
                scenario.onActivity(activity -> capture.runtime.close());
            }
        }
    }

    private JSONObject run(ActivityScenario<StudyReaderActivity> scenario, Capture capture,
            String name, int first, int last, byte[] audio) throws Exception {
        capture.events = new JSONArray();
        capture.reports = new JSONArray();
        capture.next();
        JSONObject passage = new JSONObject().put("surah", 2).put("fromAyah", first).put("toAyah", last);
        long start = android.os.SystemClock.elapsedRealtime();
        scenario.onActivity(activity -> capture.runtime.start(GENERATION, passage));
        capture.await();
        long initializationMs = android.os.SystemClock.elapsedRealtime() - start;
        start = android.os.SystemClock.elapsedRealtime();
        for (int i = 0; i < audio.length; i += FRAME_BYTES) {
            byte[] part = Arrays.copyOfRange(audio, i, Math.min(i + FRAME_BYTES, audio.length));
            capture.next();
            scenario.onActivity(activity -> capture.runtime.frame(GENERATION, part));
            capture.await();
        }
        int liveEvents=capture.events.length();
        capture.next();
        scenario.onActivity(activity -> capture.runtime.end(GENERATION));
        capture.await();
        Set<String> words = new HashSet<>();
        int skipped = 0, liveWords = 0, liveSkippedWords = 0;
        for (int i = 0; i < capture.events.length(); i++) {
            if(i==liveEvents){
                liveWords=words.size();
                for(String word:words)if(word.startsWith("111:"))liveSkippedWords++;
            }
            JSONObject event = capture.events.getJSONObject(i);
            JSONArray removed = event.optJSONArray("withdrawn");
            if (removed != null) for (int n = 0; n < removed.length(); n++)
                words.remove(key(removed.getJSONObject(n)));
            JSONArray observed = event.optJSONArray("observed");
            if (observed != null) for (int n = 0; n < observed.length(); n++)
                words.add(key(observed.getJSONObject(n).getJSONObject("word")));
        }
        if(liveEvents==capture.events.length()){
            liveWords=words.size();
            for(String word:words)if(word.startsWith("111:"))liveSkippedWords++;
        }
        for (String word : words) if (word.startsWith("111:")) skipped++;
        return new JSONObject().put("case", name).put("visibleWords", words.size())
            .put("initializationMs", initializationMs).put("audioMs", audio.length / 32)
            .put("processingMs", android.os.SystemClock.elapsedRealtime() - start)
            .put("reports", capture.reports.length()).put("visibleInSkippedAyah", skipped)
            .put("liveEvents",liveEvents).put("liveVisibleWords",liveWords).put("liveSkippedWords",liveSkippedWords)
            .put("coordinates", new JSONArray(words)).put("events", capture.events)
            .put("checker", capture.reports);
    }

    private static String key(JSONObject word) throws Exception {
        return word.getInt("ayah") + ":" + word.getInt("word");
    }

    private static byte[] pcm(String file) throws Exception {
        try (InputStream src = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(file);
             ByteArrayOutputStream dest = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int size;
            while ((size = src.read(buffer)) != -1) dest.write(buffer, 0, size);
            return dest.toByteArray();
        }
    }

    private static byte[] join(byte[]... chunks) throws Exception {
        ByteArrayOutputStream dest = new ByteArrayOutputStream();
        for (byte[] chunk : chunks) dest.write(chunk);
        return dest.toByteArray();
    }

    private static final class Capture implements VoiceInference.Callbacks {
        volatile CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> failure = new AtomicReference<>();
        HeekmaInference runtime;
        JSONArray events = new JSONArray(), reports = new JSONArray();
        void next() { latch = new CountDownLatch(1); }
        void await() throws Exception {
            assertTrue("Android voice callback timed out", latch.await(120, TimeUnit.SECONDS));
            assertNull("Android voice failure", failure.get());
        }
        @Override public void ready() { latch.countDown(); }
        @Override public void started(int generation) { latch.countDown(); }
        @Override public void frameDone(int generation) { latch.countDown(); }
        @Override public void event(int generation, String json) {
            try { events.put(new JSONObject(json)); }
            catch (Exception e) { failed("EVENT"); }
        }
        @Override public void finished(int generation, String json) {
            try { reports = new JSONArray(json); }
            catch (Exception e) { failed("FINAL"); }
            latch.countDown();
        }
        @Override public void failed(String code) { failure.set(code); latch.countDown(); }
    }
}

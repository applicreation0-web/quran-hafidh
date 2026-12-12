package com.quransafeguard.hifz.preview;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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
                byte[] a94=pcm("002094.pcm"),a95=pcm("002095.pcm"),a96=pcm("002096.pcm"),a97=pcm("002097.pcm");
                results.put(run(scenario,capture,"page-15-three-resumes",94,97,
                    join(a94,a95,a96,a97,new byte[96000]),
                    a94.length,a94.length+a95.length,a94.length+a95.length+a96.length));
                byte[] a83=pcm("002083.pcm"),a84=pcm("002084.pcm");
                results.put(run(scenario,capture,"natural-verse-repeat",83,84,join(a83,a83,a84,new byte[96000])));
                // Same verified Hussary fixtures: intentionally omit two complete
                // consecutive verses in the user's page-15 passage.
                results.put(run(scenario,capture,"page-15-two-verse-skip",94,97,
                    join(a94,a97,new byte[96000])));
                scenario.onActivity(activity -> {
                    File out = new File(activity.getExternalFilesDir(null), "heekma-corpus.json");
                    try (FileOutputStream to = new FileOutputStream(out)) {
                        to.write(results.toString(2).getBytes(StandardCharsets.UTF_8));
                    } catch (Exception e) { throw new AssertionError(e); }
                });
                assertEquals(0, results.getJSONObject(0).getInt("visibleWords"));
                assertEquals(0, results.getJSONObject(0).getInt("reports"));
                assertEquals(0, results.getJSONObject(0).getInt("nativeCompletedWords"));
                JSONObject multipage = results.getJSONObject(1);
                JSONObject skipped = results.getJSONObject(2);
                assertTrue("Official completions must be exported independently from Haafidh masking",
                    multipage.getInt("nativeCompletedWords")>=multipage.getInt("liveVisibleWords"));
                assertTrue("Official final reconciliation must be exported",multipage.getBoolean("nativeFinalAvailable"));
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
                assertEquals("A bounded native omission must be visible in the counter before Stop",
                    1, skipped.getInt("liveUncertainSkipReports"));
                assertEquals("Correct multipage reading must not acquire a provisional omission",
                    0, multipage.getInt("liveUncertainSkipReports"));
                assertEquals(0, results.getJSONObject(0).getInt("liveUncertainSkipReports"));
                JSONObject signal=skipped.getJSONArray("checker").getJSONObject(0);
                assertEquals("skipped_passage",signal.getString("errorClass"));
                assertEquals(111,signal.getJSONObject("location").getInt("ayah"));
                assertEquals(1,signal.getJSONObject("location").getInt("word"));
                JSONObject resumed=results.getJSONObject(3);
                assertEquals("Every restart returned its Dart ACK",3,resumed.getJSONArray("resumeAcksMs").length());
                assertTrue("Continuation before Stop after the last ACK",
                    resumed.getInt("liveVisibleWords")>resumed.getJSONArray("visibleBeforeResume").getInt(2));
                assertTrue("Page 15 must not lose already observed words",
                    resumed.getInt("visibleWords")>=resumed.getInt("liveVisibleWords"));
                JSONObject repeated=results.getJSONObject(4);
                assertTrue("Continuation before Stop after repeated verse",repeated.getInt("liveVisibleWords")>29);
                assertTrue("Native-confirmed final word 2:84:15 must survive the Haafidh projection",
                    repeated.getJSONArray("coordinates").toString().contains("\"84:15\""));
                for(int i=0;i<repeated.getJSONArray("checker").length();i++)
                    assertNotEquals("Natural repetition is not an addition","added_word",
                        repeated.getJSONArray("checker").getJSONObject(i).getString("errorClass"));
                JSONObject group=results.getJSONObject(5);
                assertNoVerse(group.getJSONArray("liveCoordinates"),95,96);
                assertNoVerse(group.getJSONArray("coordinates"),95,96);
                assertTrue("The two recited sides must be observed",
                    containsVerse(group.getJSONArray("coordinates"),94)
                    &&containsVerse(group.getJSONArray("coordinates"),97));
                boolean reportedGroup=false;
                for(int i=0;i<group.getJSONArray("checker").length();i++){
                    JSONObject signalGroup=group.getJSONArray("checker").getJSONObject(i);
                    if("skipped_passage".equals(signalGroup.optString("errorClass"))
                        &&signalGroup.getJSONObject("location").getInt("ayah")==95)
                        reportedGroup=true;
                }
                assertTrue("Contiguous two-verse omission must remain reviewable",reportedGroup);
                assertEquals("The two omitted verses must produce one provisional live signal",
                    1,group.getInt("liveUncertainSkipReports"));
            } finally {
                scenario.onActivity(activity -> capture.runtime.close());
            }
        }
    }

    private JSONObject run(ActivityScenario<StudyReaderActivity> scenario, Capture capture,
            String name, int first, int last, byte[] audio, int... cuts) throws Exception {
        capture.events = new JSONArray();
        capture.reports = new JSONArray();
        capture.next();
        JSONObject passage = new JSONObject().put("surah", 2).put("fromAyah", first).put("toAyah", last);
        long start = android.os.SystemClock.elapsedRealtime();
        scenario.onActivity(activity -> capture.runtime.start(GENERATION, passage));
        capture.await();
        long initializationMs = android.os.SystemClock.elapsedRealtime() - start;
        start = android.os.SystemClock.elapsedRealtime();
        List<Long> frameAckMs=new ArrayList<>();
        JSONArray resumeAcks=new JSONArray(),beforeResume=new JSONArray();
        int cut=0;
        for (int i=0;i<audio.length;){
            if(cut<cuts.length&&i==cuts[cut]){
                beforeResume.put(observedWords(capture.events).size());
                capture.next();
                long resumeAt=android.os.SystemClock.elapsedRealtime();
                scenario.onActivity(activity -> capture.runtime.resume(GENERATION));
                capture.await();
                resumeAcks.put(android.os.SystemClock.elapsedRealtime()-resumeAt);
                cut++;
            }
            int next=Math.min(i+FRAME_BYTES,audio.length);
            if(cut<cuts.length)next=Math.min(next,cuts[cut]);
            byte[] part=Arrays.copyOfRange(audio,i,next);
            capture.next();
            long dispatch=android.os.SystemClock.elapsedRealtime();
            scenario.onActivity(activity -> capture.runtime.frame(GENERATION,part));
            capture.await();
            frameAckMs.add(android.os.SystemClock.elapsedRealtime()-dispatch);
            i=next;
        }
        Collections.sort(frameAckMs);
        int liveEvents=capture.events.length();
        capture.next();
        scenario.onActivity(activity -> capture.runtime.end(GENERATION));
        capture.await();
        Set<String> words = new HashSet<>(), nativeCompleted=new HashSet<>();
        boolean nativeFinal=false;
        int skipped = 0, liveWords = 0, liveSkippedWords = 0, liveUncertainSkipReports=0;
        for (int i = 0; i < capture.events.length(); i++) {
            if(i==liveEvents){
                liveWords=words.size();
                for(String word:words)if(word.startsWith("111:"))liveSkippedWords++;
            }
            JSONObject event = capture.events.getJSONObject(i);
            if(i<liveEvents && "checker".equals(event.optString("type"))
                && "uncertain".equals(event.optString("state"))
                && "skipped_passage".equals(event.optString("errorClass")))
                liveUncertainSkipReports++;
            if("native_words".equals(event.optString("type"))){
                JSONArray signals=event.getJSONArray("words");
                for(int n=0;n<signals.length();n++){
                    JSONObject signal=signals.getJSONObject(n);
                    if("completed".equals(signal.optString("event")))nativeCompleted.add(key(signal.getJSONObject("location")));
                }
            }
            if("native_final".equals(event.optString("type")))nativeFinal=event.optBoolean("available");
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
            .put("frameAckP50Ms",percentile(frameAckMs,0.50))
            .put("frameAckP95Ms",percentile(frameAckMs,0.95))
            .put("frameAckMaxMs",percentile(frameAckMs,1.0))
            .put("resumeAcksMs",resumeAcks).put("visibleBeforeResume",beforeResume)
            .put("reports", capture.reports.length()).put("visibleInSkippedAyah", skipped)
            .put("liveEvents",liveEvents).put("liveVisibleWords",liveWords).put("liveSkippedWords",liveSkippedWords)
            .put("nativeCompletedWords",nativeCompleted.size()).put("nativeFinalAvailable",nativeFinal)
            .put("nativeCompletedCoordinates",new JSONArray(nativeCompleted))
            .put("liveCoordinates",new JSONArray(observedWords(capture.events,liveEvents)))
            .put("liveUncertainSkipReports",liveUncertainSkipReports)
            .put("coordinates", new JSONArray(words)).put("events", capture.events)
            .put("checker", capture.reports);
    }

    private static boolean containsVerse(JSONArray coordinates,int ayah) throws Exception {
        for(int i=0;i<coordinates.length();i++)
            if(coordinates.getString(i).startsWith(ayah+":"))return true;
        return false;
    }

    private static void assertNoVerse(JSONArray coordinates,int... ayahs) throws Exception {
        for(int ayah:ayahs)assertFalse("Omitted ayah "+ayah+" must stay masked",
            containsVerse(coordinates,ayah));
    }

    private static Set<String> observedWords(JSONArray events) throws Exception {
        return observedWords(events,events.length());
    }

    private static Set<String> observedWords(JSONArray events,int limit) throws Exception {
        Set<String> words=new HashSet<>();
        for(int i=0;i<limit;i++){
            JSONArray removed=events.getJSONObject(i).optJSONArray("withdrawn");
            if(removed!=null)for(int n=0;n<removed.length();n++)
                words.remove(key(removed.getJSONObject(n)));
            JSONArray observed=events.getJSONObject(i).optJSONArray("observed");
            if(observed!=null)for(int n=0;n<observed.length();n++)
                words.add(key(observed.getJSONObject(n).getJSONObject("word")));
        }
        return words;
    }

    private static long percentile(List<Long> values,double fraction){
        return values.get(Math.max(0,(int)Math.ceil(values.size()*fraction)-1));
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
        @Override public void resumed(int generation) {
            if(generation!=GENERATION)failure.set("RESUME_GENERATION");
            latch.countDown();
        }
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

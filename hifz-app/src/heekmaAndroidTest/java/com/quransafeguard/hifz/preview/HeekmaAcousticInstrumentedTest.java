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

    // Unlike the fixture test, this exercises the production record plugin
    // and native RecitationSession with the emulator's microphone.
    @Test public void officialMicrophoneSessionStartsPausesResumesAndStops() throws Exception {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .getUiAutomation().grantRuntimePermission(
                InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName(),
                android.Manifest.permission.RECORD_AUDIO);
        try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(StudyReaderActivity.class)) {
            Capture capture = new Capture();
            scenario.onActivity(activity -> {
                capture.runtime=new HeekmaInference(activity,capture);
                capture.runtime.initialize();
            });
            try {
                capture.await();
                JSONObject passage=new JSONObject().put("surah",2).put("fromAyah",83).put("toAyah",84);
                capture.next();scenario.onActivity(activity -> capture.runtime.start(GENERATION,passage));capture.await();
                for(int cycle=0;cycle<3;cycle++){
                    Thread.sleep(700);
                    capture.next();scenario.onActivity(activity -> capture.runtime.pause(GENERATION));capture.await();
                    capture.next();scenario.onActivity(activity -> capture.runtime.resume(GENERATION));capture.await();
                }
                capture.next();scenario.onActivity(activity -> capture.runtime.end(GENERATION));capture.await();
                assertTrue("Silence must not produce a memory report",capture.reports.length()==0);
            } finally { scenario.onActivity(activity -> capture.runtime.close()); }
        }
    }

    /** Real checksum-verified human audio through the official engine's PCM fixture
     * path. A skipped ayah is a controlled edit, not an actual learner mistake.
     * This is not a microphone, physical BOOX or complete UI reception. */
    @Test public void twoCompleteBaqarahPagesAcousticAudit() throws Exception {
        android.content.Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        GeometryRepository geo=GeometryRepository.get(app);
        JSONArray results=new JSONArray();
        try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(StudyReaderActivity.class)){
            Capture capture=new Capture();
            scenario.onActivity(activity->{capture.runtime=new HeekmaInference(activity,capture);capture.runtime.initialize();});
            try{
                capture.await();
                for(int page:new int[]{14,15}){
                    List<com.quransafeguard.hifz.core.VerseRef> verses=ActiveVoicePassage.completeVerses(geo,geo.lineIdsOnPage(page));
                    assertFalse(verses.isEmpty());
                    ActiveVoicePassage passage=ActiveVoicePassage.createPageAt(geo,WordGeometryRepository.shared(app),verses,0,page);
                    int first=verses.get(0).getAyah(),last=verses.get(verses.size()-1).getAyah();
                    int skip=verses.get(verses.size()/2).getAyah();
                    for(boolean omitted:new boolean[]{false,true}){
                        ByteArrayOutputStream audio=new ByteArrayOutputStream();
                        int omittedWords=0;
                        for(com.quransafeguard.hifz.core.VerseRef v:verses){
                            assertEquals(2,v.getSurah());
                            if(omitted&&v.getAyah()==skip){
                                for(RecitationJournal.Word w:passage.scope.words())if(w.ayah==skip)omittedWords++;
                            }else audio.write(pcm(String.format(java.util.Locale.ROOT,"002%03d.pcm",v.getAyah())));
                        }
                        audio.write(new byte[96000]);
                        JSONObject result=runWithRequest(scenario,capture,"page-"+page+(omitted?"-edited-ayah-skip":"-original"),first,last,passage.request,audio.toByteArray());
                        result.put("page",page).put("firstAyah",first).put("lastAyah",last)
                            .put("expectedPageWords",passage.scope.words().size())
                            .put("expectedRecitedWords",passage.scope.words().size()-omittedWords)
                            .put("editedOmittedAyah",omitted?skip:JSONObject.NULL)
                            .put("editedOmittedWords",omittedWords);
                        JSONArray events=result.getJSONArray("events");
                        NativeRecitation take=new NativeRecitation(passage.scope,"audit-page-"+page,"audit-"+omitted,"READING");
                        VoiceObservationWindow coverage=new VoiceObservationWindow(passage.scope);
                        JSONArray checker=new JSONArray();
                        Set<RecitationJournal.Word> nativeVerdicts=new HashSet<>(),nativeAligned=new HashSet<>();
                        for(int i=0;i<events.length();i++){
                            JSONObject e=events.getJSONObject(i);take.accept(e);coverage.accept(e);
                            if("checker".equals(e.optString("type")))checker.put(e);
                            if("native_final".equals(e.optString("type"))&&e.has("words")){
                                JSONArray batch=e.getJSONArray("words");
                                for(int j=0;j<batch.length();j++){
                                    JSONObject verdict=batch.getJSONObject(j),loc=verdict.getJSONObject("location");
                                    RecitationJournal.Word w=passage.scope.resolve(loc.getInt("surah"),loc.getInt("ayah"),loc.getInt("word"));
                                    assertNotNull("Native coordinates must resolve in QCF",w);
                                    nativeVerdicts.add(w);
                                    if(verdict.optBoolean("covered"))nativeAligned.add(w);
                                }
                            }
                        }
                        TilawaEvidenceAdapter adapter=new TilawaEvidenceAdapter("audit-page-"+page,"audit-"+omitted,"READING",
                            java.time.Instant.EPOCH,passage.scope.words(),Collections.emptyList());
                        List<RecitationJournal.Event> lexical=new ArrayList<>();
                        for(RecitationJournal.Event e:adapter.finalReports(result.getJSONArray("checker"),checker)){
                            RecitationJournal.Event accepted=adapter.reviewableForTake(e,coverage);
                            if(accepted!=null)lexical.add(accepted);
                        }
                        List<RecitationJournal.Event> rows=take.pageReports(page,take.finalReports(lexical,adapter.confirmedOmissionBounds(lexical,coverage)));
                        JSONArray essential=new JSONArray(),advanced=new JSONArray(),neutral=new JSONArray();
                        for(RecitationJournal.Event e:rows){
                            JSONObject d=VoiceCorrectionLevel.diagnosticFor(e);
                            if(d==null)continue;
                            JSONObject row=new JSONObject().put("category",e.category.name()).put("ayah",e.word.ayah).put("word",e.word.index).put("native",d);
                            if(VoiceCorrectionLevel.ESSENTIAL.includes(e))essential.put(row);
                            if(VoiceCorrectionLevel.FULL.includes(e))advanced.put(row);
                        }
                        Set<RecitationJournal.Word> reviewable=new HashSet<>();
                        for(RecitationJournal.Event e:rows)if(VoiceCorrectionLevel.ESSENTIAL.includes(e))reviewable.add(e.word);
                        for(RecitationJournal.Event e:take.pageVerifications(page,rows,true)){
                            neutral.put(new JSONObject().put("ayah",e.word.ayah).put("word",e.word.index));
                            reviewable.add(e.word);
                        }
                        Set<RecitationJournal.Word> unexplained=new HashSet<>(passage.scope.wordsOnPage(page));
                        unexplained.removeAll(take.visible());unexplained.removeAll(reviewable);
                        result.put("pageNativeVerdicts",nativeVerdicts.size())
                            .put("pageNativeAlignmentCovered",nativeAligned.size())
                            .put("pageUnexplainedHoles",unexplained.size())
                            .put("pageExactNativeDisplayParity",nativeVerdicts.equals(take.visible()));
                        result.put("pageEssential",essential).put("pageAdvanced",advanced).put("pageVerification",neutral)
                            .put("pageCovered",take.visible().size()).put("pageComplete",take.reviewComplete());
                        results.put(result);
                        // Preserve each completed experiment even if a later one fails.
                        scenario.onActivity(activity->{
                            try(FileOutputStream out=new FileOutputStream(new File(activity.getExternalFilesDir(null),"heekma-two-pages.json"))){
                                out.write(results.toString(2).getBytes(StandardCharsets.UTF_8));
                            }catch(Exception e){throw new AssertionError(e);}
                        });
                        assertEquals("Native verdict projection",nativeVerdicts,take.visible());
                        assertTrue("No unexplained masked word",unexplained.isEmpty());
                    }
                }
            }finally{scenario.onActivity(activity->capture.runtime.close());}
        }
        assertEquals(4,results.length());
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
                scenario.onActivity(activity -> {
                    File out = new File(activity.getExternalFilesDir(null), "heekma-corpus.json");
                    try (FileOutputStream to = new FileOutputStream(out)) {
                        to.write(results.toString(2).getBytes(StandardCharsets.UTF_8));
                    } catch (Exception e) { throw new AssertionError(e); }
                });
                assertEquals(0, results.getJSONObject(0).getInt("visibleWords"));
                assertEquals(0, results.getJSONObject(0).getInt("reports"));
                assertEquals(0, results.getJSONObject(0).getInt("nativeCompletedWords"));
                assertEquals("Silence cannot produce an Essential correction",0,
                    results.getJSONObject(0).getJSONArray("dashboardEssential").length());
                JSONObject multipage = results.getJSONObject(1);
                JSONObject skipped = results.getJSONObject(2);
                assertTrue("Official completions must be exported independently from Haafidh masking",
                    multipage.getInt("nativeCompletedWords")>=multipage.getInt("liveVisibleWords"));
                assertTrue("Official final reconciliation must be exported",multipage.getBoolean("nativeFinalAvailable"));
                assertEquals("All correct words across the two folios must be recognised", 44,
                    multipage.getInt("visibleWords"));
                assertEquals("No false report for the correct multipage reference", 0,
                    multipage.getInt("reports"));
                assertEquals("Verified Hussary sample: no false Essential correction. Inspect corpus JSON on failure.",
                    0,multipage.getJSONArray("dashboardEssential").length());
                assertTrue("Previously missing 2:83 word 3 must be present",
                    multipage.getJSONArray("coordinates").toString().contains("\"83:3\""));
                assertEquals("Real dashboard projection: all correct words",44,
                    multipage.getJSONArray("dashboardVisibleCoordinates").length());
                JSONArray visible=skipped.getJSONArray("dashboardVisibleCoordinates");
                assertEquals("Real dashboard projection: exactly the recited words surrounding the skip",34,visible.length());
                for(int i=0;i<visible.length();i++)assertFalse("The actual dashboard must not reveal the skipped verse",
                    visible.getString(i).startsWith("111:"));
                assertEquals("All recited words surrounding the skip must be recognised", 34,
                    skipped.getInt("visibleWords"));
                assertEquals("Skipped ayah must remain masked", 0, skipped.getInt("visibleInSkippedAyah"));
                assertEquals("Skipped ayah must remain masked during capture",0,skipped.getInt("liveSkippedWords"));
                assertEquals("The omitted ayah must be one report", 1, skipped.getInt("reports"));
                JSONObject signal=skipped.getJSONArray("checker").getJSONObject(0);
                assertEquals("skipped_passage",signal.getString("errorClass"));
                assertEquals(111,signal.getJSONObject("location").getInt("ayah"));
                assertEquals(1,signal.getJSONObject("location").getInt("word"));
                // The native checker labels this skip uncertain. Do not invent a
                // critical fault or display spurious phonemes from the skipped passage.
                assertEquals("No false Essential phonetic alerts around the controlled skip",
                    0,skipped.getJSONArray("dashboardEssential").length());
                JSONObject resumed=results.getJSONObject(3);
                assertEquals("Correct recitation after three resumes",0,resumed.getJSONArray("dashboardEssential").length());
                assertEquals("Real dashboard projection: all recited words after resume",69,
                    resumed.getJSONArray("dashboardVisibleCoordinates").length());
                assertEquals("Every restart returned its Dart ACK",3,resumed.getJSONArray("resumeAcksMs").length());
                assertTrue("Continuation before Stop after the last ACK",
                    resumed.getInt("liveVisibleWords")>resumed.getJSONArray("visibleBeforeResume").getInt(2));
                assertTrue("Page 15 must not lose already observed words",
                    resumed.getInt("visibleWords")>=resumed.getInt("liveVisibleWords"));
                JSONObject repeated=results.getJSONObject(4);
                assertEquals("Voluntary repetition cannot create Essential false alerts",0,
                    repeated.getJSONArray("dashboardEssential").length());
                assertEquals("Real dashboard projection: all recited words after repeat",44,
                    repeated.getJSONArray("dashboardVisibleCoordinates").length());
                assertTrue("Continuation before Stop after repeated verse",repeated.getInt("liveVisibleWords")>29);
                for(int i=0;i<repeated.getJSONArray("checker").length();i++)
                    assertNotEquals("Natural repetition is not an addition","added_word",
                        repeated.getJSONArray("checker").getJSONObject(i).getString("errorClass"));
            } finally {
                scenario.onActivity(activity -> capture.runtime.close());
            }
        }
    }

    private JSONObject run(ActivityScenario<StudyReaderActivity> scenario, Capture capture,
            String name, int first, int last, byte[] audio, int... cuts) throws Exception {
        return runWithRequest(scenario,capture,name,first,last,
            new JSONObject().put("surah",2).put("fromAyah",first).put("toAyah",last),audio,cuts);
    }

    private JSONObject runWithRequest(ActivityScenario<StudyReaderActivity> scenario,Capture capture,
            String name,int first,int last,JSONObject passage,byte[] audio,int... cuts)throws Exception{
        capture.events = new JSONArray();
        capture.reports = new JSONArray();
        capture.next();
        long start = android.os.SystemClock.elapsedRealtime();
        scenario.onActivity(activity -> capture.runtime.startFixture(GENERATION, passage));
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
        int skipped = 0, liveWords = 0, liveSkippedWords = 0;
        for (int i = 0; i < capture.events.length(); i++) {
            if(i==liveEvents){
                liveWords=words.size();
                for(String word:words)if(word.startsWith("111:"))liveSkippedWords++;
            }
            JSONObject event = capture.events.getJSONObject(i);
            if("native_words".equals(event.optString("type"))){
                JSONArray signals=event.getJSONArray("words");
                for(int n=0;n<signals.length();n++){
                    JSONObject signal=signals.getJSONObject(n);
                    if("completed".equals(signal.optString("event")))nativeCompleted.add(key(signal.getJSONObject("location")));
                }
            }
            if("native_final".equals(event.optString("type"))&&event.has("available"))nativeFinal=event.optBoolean("available");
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
            .put("coordinates", new JSONArray(words)).put("events", capture.events)
            .put("checker", capture.reports)
            .put("dashboardVisibleCoordinates",dashboardVisible(first,last,capture.events))
            .put("dashboardEssential",dashboardReports(first,last,capture.events,capture.reports,VoiceCorrectionLevel.ESSENTIAL))
            .put("dashboardIntegral",dashboardReports(first,last,capture.events,capture.reports,VoiceCorrectionLevel.FULL));
    }

    // Exercise the existing native callback projection and the exact dashboard
    // filter with real PCM results. No second decoder or confidence estimator.
    private static JSONArray dashboardVisible(int first,int last,JSONArray events)throws Exception{
        android.content.Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        List<com.quransafeguard.hifz.core.VerseRef> verses=new ArrayList<>();
        for(int ayah=first;ayah<=last;ayah++)
            verses.add(new com.quransafeguard.hifz.core.VerseRef(2,ayah));
        ActiveVoicePassage passage=ActiveVoicePassage.createAt(GeometryRepository.get(app),
            WordGeometryRepository.shared(app),verses,0);
        NativeRecitation take=new NativeRecitation(passage.scope,"pcm-audit","pcm-take","READING");
        for(int i=0;i<events.length();i++)take.accept(events.getJSONObject(i));
        JSONArray result=new JSONArray();
        for(RecitationJournal.Word word:take.visible())result.put(word.ayah+":"+word.index);
        return result;
    }

    private static JSONArray dashboardReports(int first,int last,JSONArray events,
            JSONArray reports,VoiceCorrectionLevel level)throws Exception{
        android.content.Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        List<com.quransafeguard.hifz.core.VerseRef> verses=new ArrayList<>();
        for(int ayah=first;ayah<=last;ayah++)
            verses.add(new com.quransafeguard.hifz.core.VerseRef(2,ayah));
        ActiveVoicePassage passage=ActiveVoicePassage.createAt(GeometryRepository.get(app),
            WordGeometryRepository.shared(app),verses,0);
        NativeRecitation nativeTake=new NativeRecitation(passage.scope,"pcm-audit","pcm-take","READING");
        VoiceObservationWindow coverage=new VoiceObservationWindow(passage.scope);
        JSONArray checker=new JSONArray();
        for(int i=0;i<events.length();i++){
            JSONObject e=events.getJSONObject(i);
            nativeTake.accept(e);coverage.accept(e);
            if("checker".equals(e.optString("type")))checker.put(e);
        }
        TilawaEvidenceAdapter adapter=new TilawaEvidenceAdapter("pcm-audit","pcm-take","READING",
            java.time.Instant.EPOCH,passage.scope.words(),Collections.emptyList());
        List<RecitationJournal.Event> lexical=new ArrayList<>();
        for(RecitationJournal.Event e:adapter.finalReports(reports,checker)){
            RecitationJournal.Event accepted=adapter.reviewableForTake(e,coverage);
            if(accepted!=null)lexical.add(accepted);
        }
        JSONArray result=new JSONArray();
        for(RecitationJournal.Event e:nativeTake.finalReports(lexical,adapter.confirmedOmissionBounds(lexical,coverage))){
            if(!level.includes(e))continue;
            result.put(new JSONObject().put("category",e.category.name())
                .put("surah",e.word.surah).put("ayah",e.word.ayah).put("word",e.word.index)
                .put("verdict",e.verdict.name()).put("diagnostics",
                    e.nativeDiagnostics==null?new JSONArray():new JSONArray(e.nativeDiagnostics)));
        }
        return result;
    }

    private static Set<String> observedWords(JSONArray events) throws Exception {
        Set<String> words=new HashSet<>();
        for(int i=0;i<events.length();i++){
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
        @Override public void paused(int generation) {
            if(generation!=GENERATION)failure.set("PAUSE_GENERATION");
            latch.countDown();
        }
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

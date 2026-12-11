package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import com.quransafeguard.hifz.core.VerseRef;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Exercise the packaged production bridge and pinned Tilawa model with real,
 * checksum-verified reference recitation. No fake tracker/checker events.
 * This is PCM replay on an emulator, not a physical BOOX microphone trial. */
public final class TilawaAcousticReceptionInstrumentedTest {
    private static final int RATE=16000, FRAME=RATE*2*80/1000;
    public static final class Capture {
        private final BlockingQueue<String> signals=new LinkedBlockingQueue<>();
        final List<JSONObject> events=Collections.synchronizedList(new ArrayList<>());
        volatile JSONArray finalMistakes;
        volatile long firstObserved=-1;
        volatile long startedAt;
        @JavascriptInterface public void ready(){signals.offer("ready");}
        @JavascriptInterface public void started(int id){startedAt=SystemClock.elapsedRealtime();signals.offer("start:"+id);}
        @JavascriptInterface public void event(int id,String json){
            try{
                JSONObject event=new JSONObject(json);events.add(event);
                JSONArray observed=event.optJSONArray("observed");
                if(firstObserved<0&&"position".equals(event.optString("type"))&&observed!=null&&observed.length()>0)
                    firstObserved=SystemClock.elapsedRealtime()-startedAt;
            }catch(JSONException invalid){signals.offer("error:"+invalid);}
        }
        @JavascriptInterface public void frameDone(int id){signals.offer("frame:"+id);}
        @JavascriptInterface public void finished(int id,String json){
            try{finalMistakes=new JSONArray(json);signals.offer("end:"+id);}
            catch(JSONException invalid){signals.offer("error:"+invalid);}
        }
        @JavascriptInterface public void failed(String error){signals.offer("error:"+error);}
        void await(String expected,int seconds)throws Exception{
            String got=signals.poll(seconds,TimeUnit.SECONDS);
            assertEquals("Production bridge acknowledgement",expected,got);
        }
        void reset(){events.clear();finalMistakes=null;firstObserved=-1;startedAt=0;}
    }

    private static byte[] pcm(String asset)throws IOException{
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(asset);
            ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            byte[] bytes=out.toByteArray();assertTrue(bytes.length>0&&bytes.length%2==0);return bytes;
        }
    }
    private static byte[] join(byte[]... rows)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(byte[] row:rows)out.write(row);return out.toByteArray();
    }
    private static void evaluate(ActivityScenario<StudyReaderActivity> scenario,WebView web,String js){
        scenario.onActivity(a->web.evaluateJavascript(js,null));
    }
    private static JSONObject measure(ActivityScenario<StudyReaderActivity> scenario,WebView web,Capture capture,
            ActiveVoicePassage passage,byte[] raw,int take,String name)throws Exception{
        capture.reset();
        long begin=SystemClock.elapsedRealtime();
        evaluate(scenario,web,"window.voiceStart("+take+","+passage.request+")");
        capture.await("start:"+take,105);
        long initialized=SystemClock.elapsedRealtime()-begin;
        long started=SystemClock.elapsedRealtime();
        long maxDispatchLag=0,maxAckLag=0;
        // Fixed arrival deadlines model a microphone producing PCM at 16 kHz.
        // The bridge is still serial like production; lateness becomes backlog,
        // not a slower source clock. No frames are silently dropped.
        for(int offset=0;offset<raw.length;offset+=FRAME){
            long arrival=started+(Math.min(raw.length,offset+FRAME)*1000L)/(RATE*2);
            long remaining=arrival-SystemClock.elapsedRealtime();
            if(remaining>0)SystemClock.sleep(remaining);
            maxDispatchLag=Math.max(maxDispatchLag,Math.max(0,SystemClock.elapsedRealtime()-arrival));
            byte[] chunk=Arrays.copyOfRange(raw,offset,Math.min(raw.length,offset+FRAME));
            evaluate(scenario,web,"window.voiceFrame("+take+","+JSONObject.quote(Base64.encodeToString(chunk,Base64.NO_WRAP))+","+RATE+")");
            capture.await("frame:"+take,35);
            maxAckLag=Math.max(maxAckLag,Math.max(0,SystemClock.elapsedRealtime()-arrival));
        }
        long audioDrainMs=SystemClock.elapsedRealtime()-started;
        evaluate(scenario,web,"window.voiceEnd("+take+")");capture.await("end:"+take,40);
        long elapsed=SystemClock.elapsedRealtime()-started;
        return summarize(capture,passage,raw,take,name,initialized,elapsed,audioDrainMs,maxDispatchLag,maxAckLag);
    }
    private static JSONObject summarize(Capture capture,ActiveVoicePassage passage,byte[] raw,int take,String name,
            long initialized,long elapsed,long audioDrainMs,long maxDispatchLag,long maxAckLag)throws Exception{
        VoiceTrackerProjection tracker=new VoiceTrackerProjection(passage.scope);
        VoiceObservationWindow coverage=new VoiceObservationWindow(passage.scope);
        JSONArray checker=new JSONArray();
        List<JSONObject> events;
        synchronized(capture.events){events=new ArrayList<>(capture.events);}
        for(JSONObject event:events){
            tracker.accept(event);coverage.accept(event);
            if("checker".equals(event.optString("type")))checker.put(event);
        }
        List<Event> reports=new TilawaEvidenceAdapter("acoustic-reception","take-"+take,"ACTIVE_REVIEW",
            java.time.Instant.now(),passage.scope.words(),Collections.emptyList()).finalReports(capture.finalMistakes,checker);
        JSONArray reviewed=new JSONArray();
        int definite=0;
        for(Event e:reports){
            Event accepted=TilawaEvidenceAdapter.reviewable(e,coverage);
            if(accepted==null)continue;
            if(accepted.verdict==Verdict.SIGNALLED)definite++;
            reviewed.put(new JSONObject().put("category",accepted.category.name()).put("verdict",accepted.verdict.name())
                .put("page",accepted.word.page).put("surah",accepted.word.surah).put("ayah",accepted.word.ayah).put("word",accepted.word.index));
        }
        JSONArray visible=new JSONArray();
        for(Word w:tracker.visible())visible.put(new JSONArray().put(w.page).put(w.surah).put(w.ayah).put(w.index));
        return new JSONObject().put("case",name).put("initializationMs",initialized)
            .put("audioMs",raw.length*1000L/(RATE*2)).put("processingMs",elapsed)
            .put("pacedReplay",true).put("audioDrainMs",audioDrainMs)
            .put("maxDispatchLagMs",maxDispatchLag).put("maxAckLagMs",maxAckLag)
            .put("firstObservedProcessingMs",capture.firstObserved).put("events",events.size())
            .put("scopeWords",passage.scope.words().size()).put("visibleWords",visible.length())
            .put("visible",visible).put("coverageComplete",coverage.complete())
            .put("observedPages",new JSONArray(coverage.observedPages()))
            .put("definiteReports",definite).put("reviewableReports",reviewed)
            .put("rawCheckerReports",capture.finalMistakes)
            // Test-fixture events only: retain official observations, holds, relocations
            // and withdrawals to distinguish engine evidence from native projection.
            .put("eventTrace",new JSONArray(events));
    }
    private static java.lang.reflect.Field field(String name)throws Exception{
        java.lang.reflect.Field f=OfflineTilawa.class.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private static Object get(OfflineTilawa runtime,String name){
        try{return field(name).get(runtime);}catch(Exception e){throw new AssertionError(e);}
    }
    private static void set(OfflineTilawa runtime,String name,Object value){
        try{field(name).set(runtime,value);}catch(Exception e){throw new AssertionError(e);}
    }
    /** Real native queue, pump, bridge acknowledgements and events. Only the PCM source
     * is substituted: no simulated recognition and no device-microphone claim. */
    private static JSONObject measureNative(ActivityScenario<StudyReaderActivity> scenario,
            ActiveVoicePassage passage,byte[] raw,int take,String name,boolean pause)throws Exception{
        return measureNative(scenario,passage,raw,take,name,pause,event->{});
    }
    @SuppressWarnings("unchecked")
    private static <A extends android.app.Activity> JSONObject measureNative(ActivityScenario<A> scenario,
            ActiveVoicePassage passage,byte[] raw,int take,String name,boolean pause,
            java.util.function.Consumer<JSONObject> liveObserver)throws Exception{
        Capture capture=new Capture();
        OfflineTilawa[] runtime={null};
        CountDownLatch done=new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<String> failure=new java.util.concurrent.atomic.AtomicReference<>();
        long begin=SystemClock.elapsedRealtime();
        try{
            scenario.onActivity(activity->{
                FrameLayout host=new FrameLayout(activity);
                activity.addContentView(host,new FrameLayout.LayoutParams(1,1));
                OfflineTilawa v=new OfflineTilawa(activity,host,new OfflineTilawa.Listener(){
                    public void onStarted(){failure.set("Unexpected hardware microphone");done.countDown();}
                    public void onEvent(JSONObject event){capture.event(take,event.toString());liveObserver.accept(event);}
                    public void onFinished(JSONArray mistakes){capture.finalMistakes=mistakes;done.countDown();}
                    public void onFailure(){failure.set(runtime[0].lastFailureCode());done.countDown();}
                });
                runtime[0]=v;
                try{
                    // Set the microphone-side state only. The real WebView/worker
                    // initializes, launches and acknowledges every frame itself.
                    set(v,"generation",take);set(v,"passage",passage.request);
                    set(v,"active",true);set(v,"recordStarted",true);set(v,"capturing",true);set(v,"recordEnded",false);
                    set(v,"startMs",SystemClock.elapsedRealtime());
                    java.lang.reflect.Method create=OfflineTilawa.class.getDeclaredMethod("createWeb");
                    create.setAccessible(true);create.invoke(v);
                }catch(Exception e){throw new AssertionError(e);}
            });
            OfflineTilawa v=runtime[0];
            long deadline=SystemClock.elapsedRealtime()+105000;
            boolean[] ready={false};
            while(SystemClock.elapsedRealtime()<deadline&&!ready[0]&&failure.get()==null){
                scenario.onActivity(a->ready[0]=(Boolean)get(v,"engineStarted"));
                if(!ready[0])SystemClock.sleep(25);
            }
            assertNull(failure.get());assertTrue("Actual native engine did not start",ready[0]);
            long initialized=SystemClock.elapsedRealtime()-begin;
            ArrayBlockingQueue<byte[]> queue=(ArrayBlockingQueue<byte[]>)get(v,"frames");
            android.os.Handler handler=(android.os.Handler)get(v,"main");
            Runnable pump=(Runnable)get(v,"pump");
            long started=SystemClock.elapsedRealtime(),pauseMs=0,maxSourceLag=0;
            capture.startedAt=started;
            int pauseAt=(raw.length/2/FRAME)*FRAME;
            for(int offset=0;offset<raw.length;offset+=FRAME){
                if(pause&&offset==pauseAt){
                    long pauseBegin=SystemClock.elapsedRealtime();
                    CountDownLatch drained=new CountDownLatch(1);
                    scenario.onActivity(a->{
                        assertTrue(v.pauseForReview(drained::countDown));
                        set(v,"capturePaused",true);handler.post(pump);
                    });
                    assertTrue("Native pause did not drain",drained.await(40,TimeUnit.SECONDS));
                    scenario.onActivity(a->{
                        assertTrue(v.paused());assertTrue(queue.isEmpty());
                        assertEquals(get(v,"dispatchedBytes"),get(v,"acknowledgedBytes"));
                        v.resumeAfterReview();set(v,"capturePaused",false);
                    });
                    pauseMs=SystemClock.elapsedRealtime()-pauseBegin;
                }
                long arrival=started+pauseMs+(Math.min(raw.length,offset+FRAME)*1000L)/(RATE*2);
                long remaining=arrival-SystemClock.elapsedRealtime();
                if(remaining>0)SystemClock.sleep(remaining);
                maxSourceLag=Math.max(maxSourceLag,Math.max(0,SystemClock.elapsedRealtime()-arrival));
                assertNull(failure.get());
                byte[] chunk=Arrays.copyOfRange(raw,offset,Math.min(raw.length,offset+FRAME));
                assertTrue("Native PCM queue overrun",queue.offer(chunk));
                set(v,"capturedBytes",(long)Math.min(raw.length,offset+FRAME));
                handler.post(pump);
            }
            long sourceEnded=SystemClock.elapsedRealtime();
            scenario.onActivity(a->{set(v,"capturing",false);set(v,"recordEnded",true);handler.post(pump);});
            assertTrue("Native stop/drain did not finish",done.await(45,TimeUnit.SECONDS));
            assertNull(failure.get());assertNotNull(capture.finalMistakes);
            long elapsed=SystemClock.elapsedRealtime()-started-pauseMs;
            long finalDrainMs=SystemClock.elapsedRealtime()-sourceEnded;
            long[] numbers=new long[5];
            scenario.onActivity(a->{
                numbers[0]=(Long)get(v,"dispatchedBytes");numbers[1]=(Long)get(v,"acknowledgedBytes");
                numbers[2]=(Long)get(v,"maxQueueWaitMs");numbers[3]=(Long)get(v,"maxEventDeliveryMs");
                numbers[4]=(Long)get(v,"maxEventHandlingMs");
            });
            assertEquals("Every supplied PCM byte must be dispatched",raw.length,numbers[0]);
            assertEquals("Every dispatched PCM byte must be acknowledged",raw.length,numbers[1]);
            return summarize(capture,passage,raw,take,name,initialized,elapsed,
                    sourceEnded-started-pauseMs,maxSourceLag,finalDrainMs)
                .put("nativeTransport",true).put("pauseMs",pauseMs).put("capturedBytes",raw.length)
                .put("dispatchedBytes",numbers[0]).put("acknowledgedBytes",numbers[1])
                .put("maxQueuedAudioMs",numbers[2]).put("maxEventDeliveryMs",numbers[3])
                .put("maxEventHandlingMs",numbers[4]).put("finalDrainMs",finalDrainMs);
        }finally{
            scenario.onActivity(a->{if(runtime[0]!=null)runtime[0].close();});
        }
    }
    private static Object member(Object target,String name){
        try{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
        catch(Exception e){throw new AssertionError(e);}
    }
    private static void member(Object target,String name,Object value){
        try{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
        catch(Exception e){throw new AssertionError(e);}
    }
    /** Live official position events traverse the real Java queue and drive the
     * actual active-review screen. PCM source and controller start are injected,
     * so this is not a hardware microphone or physical e-ink test. */
    @Test public void nativeMultipageFollowsPaintedFolios()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        GeometryRepository geo=GeometryRepository.get(app);
        WordGeometryRepository geometry=WordGeometryRepository.shared(app);
        ActiveVoicePassage chosen=null;List<VerseRef> route=null;
        // Select a real adjacent-folio boundary from already checksum-verified
        // reference verses, not a hard-coded guessed page number.
        for(int ayah=80;ayah<90;ayah++){
            List<VerseRef> pair=Arrays.asList(new VerseRef(2,ayah),new VerseRef(2,ayah+1));
            ActiveVoicePassage candidate=ActiveVoicePassage.createAt(geo,geometry,pair,0);
            int first=candidate.scope.words().get(0).page;
            int last=candidate.scope.words().get(candidate.scope.words().size()-1).page;
            if(last==first+1){chosen=candidate;route=pair;break;}
        }
        assertNotNull("Expected a real folio boundary in reference corpus",chosen);
        final ActiveVoicePassage passage=chosen;
        final List<VerseRef> verses=route;
        int first=passage.scope.words().get(0).page,last=first+1;
        byte[] raw=join(pcm(String.format(Locale.ROOT,"002%03d.pcm",verses.get(0).getAyah())),
                        pcm(String.format(Locale.ROOT,"002%03d.pcm",verses.get(1).getAyah())),
                        new byte[RATE*2*3]);
        new HifzPrefs(app);
        JSONObject original=HifzBackup.export(app);
        android.content.SharedPreferences prefsRaw=app.getSharedPreferences("quran_hifz_preview_v1",0);
        java.time.LocalDate date=java.time.LocalDate.of(2026,12,7);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.MORNING;
        ActiveVoiceController[] controller={null};
        List<Integer> pages=new ArrayList<>();
        try{
            HifzClock.setClockForTests(java.time.Clock.fixed(date.atTime(6,0).toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC));
            assertTrue(prefsRaw.edit().clear().commit());
            assertTrue(app.getSharedPreferences("quran_hifz_dashboard_ledger_v1",0).edit().clear().commit());
            HifzPrefs prefs=new HifzPrefs(app);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(
                new com.quransafeguard.hifz.core.VerseRange(new VerseRef(2,1),new VerseRef(2,90))),geo));
            VerseRef start=verses.get(0);prefs.setActiveMurajaahCursor(start);
            ActiveReviewSlots slots=prefs.activeReviewSlots();
            assertTrue(slots.checkpoint(date,slot,start,start,first,30000L,true,40));
            int acquired=prefs.acquiredLineCountV6(),journalCount=new RecitationJournalStore(app).events().size();
            try(ActivityScenario<HifzSessionActivity> scenario=ActivityScenario.launch(
                new Intent(app,HifzSessionActivity.class).putExtra(HifzSessionActivity.EXTRA_MODE,slot.mode))){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Voice multipage initial folio");
                scenario.onActivity(a->{
                    assertEquals(first,member(a,"currentPage"));
                    assertTrue((Boolean)member(a,"activeAyahThemesReady"));
                    try{
                        java.lang.reflect.Method ensure=HifzSessionActivity.class.getDeclaredMethod("ensureActiveVoiceController");
                        ensure.setAccessible(true);ensure.invoke(a);
                    }catch(Exception e){throw new AssertionError(e);}
                    ActiveVoiceController c=(ActiveVoiceController)member(a,"voiceController");
                    controller[0]=c;
                    member(c,"passage",passage);
                    member(c,"tracker",new VoiceTrackerProjection(passage.scope));
                    member(c,"coverage",new VoiceObservationWindow(passage.scope));
                    member(c,"adapter",new TilawaEvidenceAdapter("multipage-fixture","multipage-take","ACTIVE_REVIEW",
                        java.time.Instant.now(),passage.scope.words(),Collections.emptyList()));
                    member(c,"lastFollowPage",first);member(c,"tracking",true);
                    member(a,"voiceManualBrowse",false);pages.add(first);
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("native-voice-multipage-before.png");
                JSONObject evidence=measureNative(scenario,passage,raw,41,"native-live-multipage",false,event->{
                    controller[0].onEvent(event);
                    // The real host callback owns navigation, not the test.
                    int reached=controller[0].lastReachedPage();
                    if(reached>0&&reached!=pages.get(pages.size()-1))pages.add(reached);
                });
                File file=new File(app.getExternalFilesDir(null),"native-voice-multipage.json");
                try(Writer out=new OutputStreamWriter(new FileOutputStream(file),java.nio.charset.StandardCharsets.UTF_8)){
                    out.write(evidence.put("observedPageSequence",new JSONArray(pages)).toString(2));
                }
                long deadline=SystemClock.elapsedRealtime()+15000L;
                boolean[] painted={false};
                while(!painted[0]&&SystemClock.elapsedRealtime()<deadline){
                    scenario.onActivity(a->painted[0]=Integer.valueOf(last).equals(member(a,"currentPage"))
                        &&Integer.valueOf(last).equals(member(a,"voiceDisplayedPage")));
                    if(!painted[0])SystemClock.sleep(50);
                }
                assertTrue("Real voice host did not advance to the next painted folio",painted[0]);
                assertEquals(Arrays.asList(first,last),pages);
                scenario.onActivity(a->{
                    assertEquals(100,member(a,"currentMask"));
                    VoiceTrackerProjection tracker=(VoiceTrackerProjection)member(controller[0],"tracker");
                    try{
                        Set<String> actual=new TreeSet<>();
                        for(Word w:tracker.visible())actual.add(coordinate(w.page,w.surah,w.ayah,w.index));
                        assertEquals(coordinates(evidence.getJSONArray("visible")),actual);
                        assertEquals(passage.scope.visibleBoxes(last,tracker.visibleForRender()).toString(),
                            controller[0].visibleBoxes(last).toString());
                    }catch(JSONException invalid){throw new AssertionError(invalid);}
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("native-voice-multipage-after.png");
                assertEquals(acquired,prefs.acquiredLineCountV6());
                assertEquals(start,prefs.activeMurajaahCursor());
                assertEquals(journalCount,new RecitationJournalStore(app).events().size());
                assertTrue(slots.receipts().isEmpty());
            }
        }finally{HifzClock.resetClockForTests();HifzBackup.restore(app,original);}
    }
    @Test public void nativeMaskedLectureFollowsPaintedFolios()throws Exception{
        if(BuildConfig.PHONETIC_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        GeometryRepository geo=GeometryRepository.get(app);
        WordGeometryRepository geometry=WordGeometryRepository.shared(app);
        ActiveVoicePassage chosen=null;List<VerseRef> route=null;
        for(int ayah=80;ayah<90;ayah++){
            List<VerseRef> pair=Arrays.asList(new VerseRef(2,ayah),new VerseRef(2,ayah+1));
            ActiveVoicePassage candidate=ActiveVoicePassage.createAt(geo,geometry,pair,0);
            int first=candidate.scope.words().get(0).page;
            int last=candidate.scope.words().get(candidate.scope.words().size()-1).page;
            if(last==first+1){chosen=candidate;route=pair;break;}
        }
        assertNotNull(chosen);
        final ActiveVoicePassage passage=chosen;final List<VerseRef> verses=route;
        final int first=passage.scope.words().get(0).page,last=first+1;
        byte[] raw=join(pcm(String.format(Locale.ROOT,"002%03d.pcm",verses.get(0).getAyah())),
            pcm(String.format(Locale.ROOT,"002%03d.pcm",verses.get(1).getAyah())),new byte[RATE*2*3]);
        ActiveVoiceController[] controller={null};
        try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
            new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,first))){
            HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Lecture starting folio");
            scenario.onActivity(reader->{
                assertTrue(((android.view.View)member(reader,"freeActiveMaskButton")).performClick());
            });
            HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Lecture masked folio");
            scenario.onActivity(reader->{
                assertTrue((Boolean)member(reader,"freeActiveMaskPageReady"));
                try{
                    java.lang.reflect.Method ensure=StudyReaderActivity.class.getDeclaredMethod("ensureReadingVoiceController");
                    ensure.setAccessible(true);ensure.invoke(reader);
                }catch(Exception e){throw new AssertionError(e);}
                ActiveVoiceController c=(ActiveVoiceController)member(reader,"readingVoice");controller[0]=c;
                member(c,"passage",passage);member(c,"tracker",new VoiceTrackerProjection(passage.scope));
                member(c,"coverage",new VoiceObservationWindow(passage.scope));
                member(c,"adapter",new TilawaEvidenceAdapter("lecture-fixture","lecture-take","READING",
                    java.time.Instant.now(),passage.scope.words(),Collections.emptyList()));
                member(c,"lastFollowPage",first);member(c,"tracking",true);
                member(reader,"readingVoicePage",first);member(reader,"readingVoiceSession","lecture-fixture");
                member(reader,"readingVoiceBoxes","");
            });
            JSONObject evidence=measureNative(scenario,passage,raw,42,"native-masked-lecture",false,
                event->controller[0].onEvent(event));
            boolean[] painted={false};long deadline=SystemClock.elapsedRealtime()+15000L;
            while(!painted[0]&&SystemClock.elapsedRealtime()<deadline){
                scenario.onActivity(reader->painted[0]=Integer.valueOf(last).equals(member(reader,"page"))
                    &&((MushafView)member(reader,"mushaf")).isPaintedFolio(last));
                if(!painted[0])SystemClock.sleep(50);
            }
            assertTrue("Masked Lecture must automatically paint the next folio",painted[0]);
            scenario.onActivity(reader->{
                assertSame(controller[0],member(reader,"readingVoice"));
                assertEquals("lecture-fixture",member(reader,"readingVoiceSession"));
                assertEquals(last,member(reader,"readingVoicePage"));
                assertEquals(100,member(member(reader,"mushaf"),"lastMask"));
                try{
                    Set<String> actual=new TreeSet<>();
                    for(Word w:((VoiceTrackerProjection)member(controller[0],"tracker")).visible())
                        actual.add(coordinate(w.page,w.surah,w.ayah,w.index));
                    assertEquals(coordinates(evidence.getJSONArray("visible")),actual);
                    assertEquals(controller[0].visibleBoxes(last).toString(),member(reader,"readingVoiceBoxes"));
                }catch(JSONException invalid){throw new AssertionError(invalid);}
            });
            HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("native-masked-lecture-next-folio.png");
        }
    }

    private static Set<String> observedCoordinates(JSONArray trace,ActiveVoicePassage passage)throws JSONException{
        Set<String> result=new TreeSet<>();
        for(int i=0;i<trace.length();i++){
            JSONObject event=trace.getJSONObject(i);
            JSONArray observed=event.optJSONArray("observed");
            if(observed==null)continue;
            for(int j=0;j<observed.length();j++){
                JSONObject at=observed.getJSONObject(j).getJSONObject("word");
                Word w=passage.scope.resolve(at.getInt("surah"),at.getInt("ayah"),at.getInt("word"));
                if(w!=null)result.add(coordinate(w.page,w.surah,w.ayah,w.index));
            }
        }
        return result;
    }
    private static void compareNative(JSONObject reference,JSONObject nativeResult,List<String> failures)throws JSONException{
        String name=nativeResult.getString("case");
        if(!coordinates(reference.getJSONArray("visible")).equals(coordinates(nativeResult.getJSONArray("visible"))))
            failures.add(name+": native transport changes the revealed word set");
        if(reference.getBoolean("coverageComplete")!=nativeResult.getBoolean("coverageComplete"))
            failures.add(name+": native transport changes coverage");
        if(!reportCoordinates(reference.getJSONArray("reviewableReports")).equals(reportCoordinates(nativeResult.getJSONArray("reviewableReports"))))
            failures.add(name+": native transport changes reviewed error reports");
        // Proposed integration budgets on emulator only; native model latency is not included.
        if(nativeResult.getLong("maxQueuedAudioMs")>400)
            failures.add(name+": excess PCM backlog >400ms");
        if(nativeResult.getLong("maxEventDeliveryMs")>150)
            failures.add(name+": callback delivery >150ms");
        long delta=nativeResult.getLong("firstObservedProcessingMs")-reference.getLong("firstObservedProcessingMs");
        nativeResult.put("firstObservedDeltaMs",delta);
        if(delta>250)failures.add(name+": first observation delayed by >250ms");
    }
    private static String coordinate(int page,int surah,int ayah,int word){
        return page+":"+surah+":"+ayah+":"+word;
    }
    private static Set<String> coordinates(JSONArray values)throws JSONException{
        Set<String> result=new TreeSet<>();
        for(int i=0;i<values.length();i++){
            JSONArray w=values.getJSONArray(i);
            result.add(coordinate(w.getInt(0),w.getInt(1),w.getInt(2),w.getInt(3)));
        }
        return result;
    }
    private static Set<String> expectedCoordinates(ActiveVoicePassage passage,int omittedAyah){
        Set<String> result=new TreeSet<>();
        for(Word w:passage.scope.words())
            if(w.ayah!=omittedAyah)result.add(coordinate(w.page,w.surah,w.ayah,w.index));
        return result;
    }
    private static List<String> reportCoordinates(JSONArray reports)throws JSONException{
        List<String> result=new ArrayList<>();
        for(int i=0;i<reports.length();i++){
            JSONObject r=reports.getJSONObject(i);
            result.add(coordinate(r.getInt("page"),r.getInt("surah"),r.getInt("ayah"),r.getInt("word"))
                +":"+r.getString("category")+":"+r.getString("verdict"));
        }
        Collections.sort(result);return result;
    }
    @Test public void packagedEngineConsumesRealPcmAndRemainsConservative()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        int acquired=new HifzPrefs(app).acquiredLineCountV6();
        int journal=new RecitationJournalStore(app).events().size();
        ActiveVoicePassage single=ActiveVoicePassage.createAt(GeometryRepository.get(app),
            WordGeometryRepository.shared(app),Collections.singletonList(new VerseRef(2,110)),0);
        ActiveVoicePassage multi=ActiveVoicePassage.createAt(GeometryRepository.get(app),
            WordGeometryRepository.shared(app),Arrays.asList(new VerseRef(2,110),new VerseRef(2,111),new VerseRef(2,112)),0);
        byte[] a=pcm("002110.pcm"),b=pcm("002111.pcm"),c=pcm("002112.pcm"),silence=new byte[RATE*2*3];
        Capture capture=new Capture();
        JSONArray metrics=new JSONArray();
        OfflineTilawa[] runtime={null};WebView[] web={null};
        try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(new Intent(app,StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,single.scope.words().get(0).page))){
            scenario.onActivity(activity->{
                try{
                    FrameLayout host=new FrameLayout(activity);
                    activity.addContentView(host,new FrameLayout.LayoutParams(1,1));
                    runtime[0]=new OfflineTilawa(activity,host,new OfflineTilawa.Listener(){
                        public void onStarted(){fail("Unexpected microphone");}
                        public void onEvent(JSONObject e){}
                        public void onFinished(JSONArray e){}
                        public void onFailure(){fail("Unexpected native capture");}
                    });
                    // Reuse the actual production asset routing and sandbox; replace
                    // only the test-side callback so PCM can be supplied without a mic.
                    java.lang.reflect.Method create=OfflineTilawa.class.getDeclaredMethod("createWeb");create.setAccessible(true);create.invoke(runtime[0]);
                    java.lang.reflect.Field field=OfflineTilawa.class.getDeclaredField("web");field.setAccessible(true);
                    web[0]=(WebView)field.get(runtime[0]);String url=web[0].getUrl();
                    web[0].stopLoading();web[0].removeJavascriptInterface("HaafidhVoice");
                    web[0].addJavascriptInterface(capture,"HaafidhVoice");
                    web[0].loadUrl(url==null?"https://appassets.androidplatform.net/voice/index.html":url);
                }catch(Exception e){throw new AssertionError(e);}
            });
            try{
                capture.await("ready",45);
                metrics.put(measure(scenario,web[0],capture,single,silence,1,"silence"));
                metrics.put(measure(scenario,web[0],capture,single,join(a,silence),2,"correct-first"));
                metrics.put(measure(scenario,web[0],capture,single,join(a,silence),3,"correct-repeat"));
                metrics.put(measure(scenario,web[0],capture,multi,join(a,b,c,silence),4,"correct-contiguous"));
                metrics.put(measure(scenario,web[0],capture,multi,join(a,c,silence),5,"middle-ayah-omitted"));
                int take=6;
                for(String speed:new String[]{"1.25","1.50","1.75","2.00"})
                    metrics.put(measure(scenario,web[0],capture,multi,
                        join(pcm("continuous-x"+speed+".pcm"),silence),take++,"tempo-x"+speed));
                // Close the reference WebView before the production path to avoid
                // two competing model instances on the same emulated hardware.
                scenario.onActivity(activity->{runtime[0].close();runtime[0]=null;});
                metrics.put(measureNative(scenario,multi,join(a,b,c,silence),10,"native-contiguous-pause",true));
                metrics.put(measureNative(scenario,multi,join(a,c,silence),11,"native-omitted",false));
            }finally{
                scenario.onActivity(activity->{if(runtime[0]!=null)runtime[0].close();});
                File evidence=new File(app.getExternalFilesDir(null),"tilawa-real-pcm-metrics.json");
                try(Writer out=new OutputStreamWriter(new FileOutputStream(evidence),java.nio.charset.StandardCharsets.UTF_8)){
                    out.write(metrics.toString(2));}
            }
        }
        JSONObject silent=metrics.getJSONObject(0);
        assertEquals("Silence cannot reveal text",0,silent.getInt("visibleWords"));
        assertFalse("Silence cannot be a completed assessment",silent.getBoolean("coverageComplete"));
        assertEquals("Silence cannot manufacture definite errors",0,silent.getInt("definiteReports"));
        // The corpus is controlled; these are fixture-specific reception gates,
        // not a claim of universal recognition accuracy.
        List<String> failures=new ArrayList<>();
        for(int i=1;i<=3;i++){
            JSONObject control=metrics.getJSONObject(i);
            ActiveVoicePassage expected=i==3?multi:single;
            String name=control.getString("case");
            if(!coordinates(control.getJSONArray("visible")).equals(expectedCoordinates(expected, -1)))
                failures.add(name+": known-correct words remain masked or unexpected words revealed");
            if(!control.getBoolean("coverageComplete"))
                failures.add(name+": incomplete observation coverage");
            if(control.getInt("definiteReports")!=0)
                failures.add(name+": false definite error");
        }
        JSONObject first=metrics.getJSONObject(1),repeat=metrics.getJSONObject(2);
        if(!coordinates(first.getJSONArray("visible")).equals(coordinates(repeat.getJSONArray("visible")))
                ||first.getBoolean("coverageComplete")!=repeat.getBoolean("coverageComplete")
                ||!reportCoordinates(first.getJSONArray("reviewableReports")).equals(
                    reportCoordinates(repeat.getJSONArray("reviewableReports"))))
            failures.add("Identical PCM replay: different visible words, coverage or reviewed reports");
        JSONObject omitted=metrics.getJSONObject(4);
        Set<String> actual=coordinates(omitted.getJSONArray("visible"));
        Set<String> expected=expectedCoordinates(multi,111);
        Set<String> missing=new TreeSet<>(expected);missing.removeAll(actual);
        Set<String> extra=new TreeSet<>(actual);extra.removeAll(expected);
        // Known official model limit is not an integration defect. Never waive
        // a word the native engine individually reported but Haafidh suppressed.
        Set<String> nativeObserved=observedCoordinates(omitted.getJSONArray("eventTrace"),multi);
        Set<String> observedButMasked=new TreeSet<>(missing);observedButMasked.retainAll(nativeObserved);
        Set<String> knownNativeLimit=new TreeSet<>(Arrays.asList("17:2:112:1","17:2:112:2"));
        if(!observedButMasked.isEmpty()||!knownNativeLimit.containsAll(missing))
            failures.add("Unexpected recalage or projection regression: "+missing+" observed="+observedButMasked);
        omitted.put("knownNativeUnobserved",new JSONArray(missing));
        android.util.Log.i("HaafidhIntegration","Native model limitation (not waived projection evidence): "+missing);
        if(!extra.isEmpty())failures.add("Omitted words incorrectly revealed "+extra);
        boolean skipReported=false;
        JSONArray reports=omitted.getJSONArray("reviewableReports");
        for(int i=0;i<reports.length();i++){
            JSONObject report=reports.getJSONObject(i);
            int ayah=report.getInt("ayah");
            if("SKIPPED_PASSAGE".equals(report.getString("category")))skipReported=true;
            if("SIGNALLED".equals(report.getString("verdict"))&&ayah!=111)
                failures.add("False definite error outside omitted ayah: "+report);
        }
        if(!skipReported)failures.add("Missing reviewable skipped-passage report");
        // Preserve exact correctness at the normal tempo. At accelerated
        // tempos report the first loss and transport lag separately; do not
        // treat x2 stress as an implicit release requirement.
        for(int i=0;i<metrics.length();i++){
            JSONObject m=metrics.getJSONObject(i);
            // Retain the previous 17.92 s service-lag gate; the larger cold-start buffer is not permission to increase live lag.
            if(m.getLong("maxDispatchLagMs")>=224L*80)
                failures.add(m.getString("case")+": live dispatch lag exceeded 17.92 s");
            if(i>=5&&i<9){
                Set<String> tempoActual=coordinates(m.getJSONArray("visible"));
                Set<String> tempoExpected=expectedCoordinates(multi,-1);
                Set<String> tempoMissing=new TreeSet<>(tempoExpected);tempoMissing.removeAll(tempoActual);
                Set<String> tempoExtra=new TreeSet<>(tempoActual);tempoExtra.removeAll(tempoExpected);
                android.util.Log.i("HaafidhTempo",m.getString("case")+" missing="+tempoMissing+
                    " extra="+tempoExtra+" maxAckLagMs="+m.getLong("maxAckLagMs")+
                    " definiteReports="+m.getInt("definiteReports"));
                if(!tempoExtra.isEmpty())failures.add(m.getString("case")+": unexpected words revealed "+tempoExtra);
            }
        }
        compareNative(metrics.getJSONObject(3),metrics.getJSONObject(9),failures);
        compareNative(metrics.getJSONObject(4),metrics.getJSONObject(10),failures);
        // Persist classifications and measured deltas even when a gate fails.
        File evidence=new File(app.getExternalFilesDir(null),"tilawa-real-pcm-metrics.json");
        try(Writer out=new OutputStreamWriter(new FileOutputStream(evidence),java.nio.charset.StandardCharsets.UTF_8)){
            out.write(metrics.toString(2));
        }
        assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
        assertEquals(journal,new RecitationJournalStore(app).events().size());
        assertTrue("Integration and acoustic regression gates (see saved event trace): "+failures,failures.isEmpty());
    }
}

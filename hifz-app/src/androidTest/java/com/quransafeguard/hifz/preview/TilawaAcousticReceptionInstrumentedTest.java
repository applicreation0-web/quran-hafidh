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
        if(!missing.isEmpty())failures.add("Recalage after omission: correct words masked "+missing);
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
            if(i>=5){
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
        assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
        assertEquals(journal,new RecitationJournalStore(app).events().size());
        assertTrue("Acoustic reception gates (see saved event trace): "+failures,failures.isEmpty());
    }
}

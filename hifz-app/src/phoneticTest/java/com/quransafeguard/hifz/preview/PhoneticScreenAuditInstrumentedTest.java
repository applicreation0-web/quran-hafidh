package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.media.MediaPlayer;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Button;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import com.quransafeguard.hifz.core.VerseRef;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

/** Public, synthetic progress and playback only; real Zipformer on the annotated public recording. */
public final class PhoneticScreenAuditInstrumentedTest {
    @Test public void actualPhoneticResultUsesAllThreeAppLocalesAndNeverCreatesLearningCredit() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        int originalLanguage=HaafidhActivity.languageIndex(app);
        HaafidhActivity.DisplayProfile originalProfile=HaafidhActivity.displayProfile(app);
        String id=UUID.randomUUID().toString();
        VoiceTakeStore store=new VoiceTakeStore(app);
        int journalCount=new RecitationJournalStore(app).events().size();
        int acquired=new HifzPrefs(app).acquiredLineCountV6();
        try {
            JSONArray rows=new JSONArray();
            WordGeometryRepository geometry=WordGeometryRepository.shared(app);
            for(WordGeometryRepository.WordBox box:geometry.wordsForPage(17))
                if(box.surah==2&&box.ayah==110)rows.put(new JSONArray().put(2).put(110).put(box.word));
            PhoneticTakeReference reference=PhoneticTakeReference.decode(new JSONObject()
                .put("version",1).put("page",17).put("words",rows));
            assertTrue(reference.matchesGeometry(geometry));
            store.reserveFinalization(id);
            try(VoicePcmSegments writer=store.begin(id,"audit-public-phonetic-ui");
                DataInputStream in=new DataInputStream(InstrumentationRegistry.getInstrumentation()
                    .getContext().getAssets().open("002110-substitution.wav"))){
                byte[] header=new byte[44];in.readFully(header);
                byte[] buffer=new byte[64000];int n;
                while((n=in.read(buffer))!=-1){
                    if(n%2!=0){int extra=in.read();if(extra<0)throw new IOException("unaligned PCM");buffer[n++]=(byte)extra;}
                    writer.append(Arrays.copyOf(buffer,n));
                }
            }finally{store.ended(id);}
            store.finalized(id,Collections.emptyList(),true,true,reference.pages);
            store.savePhoneticReference(id,reference);
            store.releaseFinalization(id);
            HaafidhActivity.DisplayProfile[] profiles={HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.DisplayProfile.BOOX,HaafidhActivity.DisplayProfile.TABLET};
            String[] tags={"fr","en","wo"};
            for(int k=0;k<3;k++){
                final String tag=tags[k];
                assertTrue(HaafidhActivity.setLanguage(app,k));
                assertTrue(HaafidhActivity.setDisplayProfile(app,profiles[k]));
                try(ActivityScenario<PhoneticReviewActivity> scenario=ActivityScenario.launch(
                    new Intent(app,PhoneticReviewActivity.class).putExtra("take",id))){
                    boolean result=false;
                    for(int attempt=0;attempt<400;attempt++){
                        final java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
                        scenario.onActivity(a->{
                            assertEquals(tag,a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                            AlertDialog screen=(AlertDialog)field(a,"screen");
                            assertNotNull(screen);
                            TextView msg=screen.findViewById(android.R.id.message);
                            if(msg==null)return;
                            String shown=msg.getText().toString();
                            String expected=a.getString(R.string.voice_word_reference,17,2,110,16);
                            if(shown.contains(a.getString(R.string.phonetic_review_unavailable)))
                                fail("Real phonetic review unavailable for "+tag);
                            if(shown.contains(expected)&&shown.contains("ت")&&shown.contains("ي")){
                                assertTrue(shown.contains(a.getString(R.string.phonetic_review_limit)));
                                Rect visible=new Rect();
                                assertTrue(msg.getGlobalVisibleRect(visible)&&visible.width()>0&&visible.height()>0);
                                assertTrue(screen.getButton(AlertDialog.BUTTON_NEGATIVE).isShown());
                                ready.set(true);
                            }
                        });
                        if(ready.get()){result=true;break;}
                        android.os.SystemClock.sleep(250);
                    }
                    assertTrue("Localized actual acoustic result never appeared: "+tag,result);
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-phonetic-"+tag+".png");
                }
                assertEquals(journalCount,new RecitationJournalStore(app).events().size());
                assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
            }
        }finally{
            store.ended(id);store.releaseFinalization(id);store.delete(id);
            HaafidhActivity.setLanguage(app,originalLanguage);HaafidhActivity.setDisplayProfile(app,originalProfile);
        }
    }

    @Test public void phoneticHumanDecisionsSurviveJsonAndDoNotDoubleCount()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        new HifzPrefs(app);
        JSONObject original=HifzBackup.export(app);
        int originalLanguage=HaafidhActivity.languageIndex(app);
        HaafidhActivity.DisplayProfile originalProfile=HaafidhActivity.displayProfile(app);
        VoiceTakeStore store=new VoiceTakeStore(app);
        String id=UUID.randomUUID().toString(),session="phonetic-decision-"+id;
        RecitationJournalStore journal=new RecitationJournalStore(app);
        RecitationJournal.Word word=new RecitationJournal.Word(17,2,110,16);
        String report=RecitationJournalStore.phoneticId(id,word);
        int acquired=new HifzPrefs(app).acquiredLineCountV6();
        try{
            assertTrue(app.getSharedPreferences("quran_hifz_preview_v1",0).edit().remove(RecitationJournalStore.KEY).commit());
            assertTrue(HaafidhActivity.setLanguage(app,0));
            assertTrue(HaafidhActivity.setDisplayProfile(app,HaafidhActivity.DisplayProfile.BOOX));
            JSONArray words=new JSONArray();
            WordGeometryRepository geometry=WordGeometryRepository.shared(app);
            for(WordGeometryRepository.WordBox w:geometry.wordsForPage(17))
                if(w.surah==2&&w.ayah==110)words.put(new JSONArray().put(2).put(110).put(w.word));
            PhoneticTakeReference ref=PhoneticTakeReference.decode(new JSONObject()
                .put("version",1).put("page",17).put("words",words));
            assertTrue(ref.matchesGeometry(geometry));
            store.reserveFinalization(id);
            try(VoicePcmSegments writer=store.begin(id,session);
                DataInputStream in=new DataInputStream(InstrumentationRegistry.getInstrumentation()
                    .getContext().getAssets().open("002110-substitution.wav"))){
                byte[] header=new byte[44];in.readFully(header);
                byte[] buffer=new byte[64000];int n;
                while((n=in.read(buffer))!=-1){
                    if(n%2!=0){int extra=in.read();if(extra<0)throw new IOException("unaligned PCM");buffer[n++]=(byte)extra;}
                    writer.append(Arrays.copyOf(buffer,n));
                }
            }finally{store.ended(id);}
            store.finalized(id,Collections.emptyList(),true,true,ref.pages);
            store.savePhoneticReference(id,ref);store.releaseFinalization(id);
            try(ActivityScenario<PhoneticReviewActivity> scenario=ActivityScenario.launch(
                new Intent(app,PhoneticReviewActivity.class).putExtra("take",id))){
                boolean ready=false;
                for(int attempt=0;attempt<500;attempt++){
                    java.util.concurrent.atomic.AtomicBoolean visible=new java.util.concurrent.atomic.AtomicBoolean();
                    scenario.onActivity(a->{
                        AlertDialog screen=(AlertDialog)field(a,"screen");
                        visible.set(screen.getButton(AlertDialog.BUTTON_POSITIVE).isShown());
                    });
                    if(visible.get()){ready=true;break;}
                    android.os.SystemClock.sleep(250);
                }
                assertTrue("Qualified signal never appeared",ready);
                assertTrue("No automatic journal entry",journal.events().isEmpty());
                int iteration=0;
                for(int decision:new int[]{3,2,2}){
                    scenario.onActivity(a->assertTrue(((AlertDialog)field(a,"screen")).getButton(AlertDialog.BUTTON_POSITIVE).performClick()));
                    scenario.onActivity(a->{
                        AlertDialog list=(AlertDialog)field(a,"signalDialog");
                        String reference=a.getString(R.string.voice_word_reference,17,2,110,16);
                        int target=-1;
                        for(int i=0;i<list.getListView().getCount();i++)
                            if(list.getListView().getAdapter().getItem(i).toString().contains(reference)){target=i;break;}
                        assertTrue("Exact acoustic target missing",target>=0);
                        assertTrue(list.getListView().performItemClick(null,target,list.getListView().getItemIdAtPosition(target)));
                    });
                    if(decision==3)HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-phonetic-decision-options.png");
                    scenario.onActivity(a->{
                        AlertDialog exam=(AlertDialog)field(a,"examDialog");
                        assertTrue(exam.getListView().performItemClick(null,decision,exam.getListView().getItemIdAtPosition(decision)));
                    });
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                    int beforeDecision=journal.events().size();
                    assertEquals("Opening confirmation must not write evidence",iteration==0?0:iteration==1?2:3,beforeDecision);
                    scenario.onActivity(a->{
                        AlertDialog confirmation=(AlertDialog)field(a,"decisionDialog");
                        assertNotNull(confirmation);assertTrue(confirmation.isShowing());
                        assertTrue(confirmation.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
                        assertFalse("Successful save must close confirmation",confirmation.isShowing());
                    });
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                    RecitationJournal.Snapshot projected=journal.snapshot(java.time.Instant.now());
                    assertEquals(decision==3?RecitationJournal.Verdict.REJECTED:RecitationJournal.Verdict.RETAINED,
                        projected.verdicts.get(report));
                    assertEquals(decision==3?null:Integer.valueOf(1),projected.categories.get(RecitationJournal.Category.WRONG_WORD));
                    assertEquals(decision==3?2:3,journal.events().size());
                    iteration++;
                }
            }
            JSONObject backup=HifzBackup.export(app);
            String saved=RecitationJournalStore.encode(journal.events());
            assertTrue(app.getSharedPreferences("quran_hifz_preview_v1",0).edit().remove(RecitationJournalStore.KEY).commit());
            HifzBackup.restore(app,backup);
            assertEquals(saved,RecitationJournalStore.encode(new RecitationJournalStore(app).events()));
            assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
            try(ActivityScenario<FragilityHistoryActivity> scenario=ActivityScenario.launch(new Intent(app,FragilityHistoryActivity.class))){
                scenario.onActivity(a->{
                    FragilityHistory history=FragilityHistory.build(journal.snapshot(java.time.Instant.now()),
                        java.time.Instant.now(),14,java.time.ZoneId.systemDefault());
                    assertEquals(1,history.events);
                    assertEquals(1,history.retained.size());
                    assertEquals(RecitationJournal.Origin.PHONETIC,history.retained.get(0).origin);
                });
                boolean rendered=false;
                for(int attempt=0;attempt<100;attempt++){
                    java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
                    scenario.onActivity(a->ready.set(a.previewsRendered(1)));
                    if(ready.get()){rendered=true;break;}
                    android.os.SystemClock.sleep(100);
                }
                assertTrue("Retained word page must actually be rendered",rendered);
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                android.os.SystemClock.sleep(150);
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-phonetic-retained-fragility.png");
            }
        }finally{
            store.ended(id);store.releaseFinalization(id);store.delete(id);
            HifzBackup.restore(app,original);
            HaafidhActivity.setLanguage(app,originalLanguage);HaafidhActivity.setDisplayProfile(app,originalProfile);
        }
    }

    /** Test the real UI launch boundary with an already finalized public fixture.
     * This isolates the post-capture path: it is not a simulated Tilawa accuracy test.
     */
    @Test public void automaticPhoneticLaunchRequiresExactClosedFullPage()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        VoiceTakeStore store=new VoiceTakeStore(app);
        String full=UUID.randomUUID().toString(),partial=UUID.randomUUID().toString();
        int acquired=new HifzPrefs(app).acquiredLineCountV6();
        int journal=new RecitationJournalStore(app).events().size();
        WordGeometryRepository geometry=WordGeometryRepository.shared(app);
        JSONArray all=new JSONArray(),prefix=new JSONArray();
        for(WordGeometryRepository.WordBox w:geometry.wordsForPage(1)){
            assertEquals(1,w.surah);
            all.put(new JSONArray().put(w.surah).put(w.ayah).put(w.word));
            if(w.ayah==1)prefix.put(new JSONArray().put(w.surah).put(w.ayah).put(w.word));
        }
        assertTrue(all.length()>prefix.length()&&prefix.length()>0);
        PhoneticTakeReference whole=PhoneticTakeReference.decode(new JSONObject()
            .put("version",1).put("page",1).put("words",all));
        PhoneticTakeReference shortRef=PhoneticTakeReference.decode(new JSONObject()
            .put("version",1).put("page",1).put("words",prefix));
        assertTrue(whole.matchesGeometry(geometry));assertTrue(shortRef.matchesGeometry(geometry));
        android.app.Instrumentation.ActivityMonitor monitor=instrument.addMonitor(
            PhoneticReviewActivity.class.getName(),null,false);
        try{
            for(String id:new String[]{full,partial}){
                store.reserveFinalization(id);
                try(VoicePcmSegments writer=store.begin(id,"qa-automatic-page");
                    DataInputStream in=new DataInputStream(instrument.getContext().getAssets().open("full-fatiha-control.wav"))){
                    byte[] header=new byte[44];in.readFully(header);
                    byte[] buffer=new byte[64000];int n;
                    while((n=in.read(buffer))!=-1){
                        if(n%2!=0){int extra=in.read();if(extra<0)throw new IOException("unaligned PCM");buffer[n++]=(byte)extra;}
                        writer.append(Arrays.copyOf(buffer,n));
                    }
                }finally{store.ended(id);}
                store.finalized(id,Collections.emptyList(),true,id.equals(full),Collections.singleton(1));
                store.savePhoneticReference(id,id.equals(full)?whole:shortRef);
                store.releaseFinalization(id);
            }
            try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                    new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,1))){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Automatic review boundary");
                for(int attempt=0;attempt<50;attempt++){
                    java.util.concurrent.atomic.AtomicBoolean focused=new java.util.concurrent.atomic.AtomicBoolean();
                    scenario.onActivity(a->focused.set(a.hasWindowFocus()));
                    if(focused.get())break;
                    android.os.SystemClock.sleep(100);
                }
                scenario.onActivity(a->{
                    assertTrue("Reader must have focus",a.hasWindowFocus());
                    VoiceReviewDialog review=new VoiceReviewDialog(a);
                    review.openAutomaticPageReview(partial,1);
                    review.openAutomaticPageReview(full,2);
                });
                instrument.waitForIdleSync();
                assertEquals("No launch for partial or wrong page",0,monitor.getHits());
                scenario.onActivity(a->new VoiceReviewDialog(a).openAutomaticPageReview(full,1));
                android.app.Activity launched=instrument.waitForMonitorWithTimeout(monitor,10000);
                assertNotNull("Full sealed page must open phonetic review",launched);
                assertEquals(full,launched.getIntent().getStringExtra("take"));
                boolean done=false;
                for(int attempt=0;attempt<500;attempt++){
                    java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
                    instrument.runOnMainSync(()->{
                        AlertDialog screen=(AlertDialog)field(launched,"screen");
                        if(screen==null)return;
                        TextView msg=screen.findViewById(android.R.id.message);
                        if(msg==null)return;
                        String shown=msg.getText().toString();
                        if(shown.contains(launched.getString(R.string.phonetic_review_unavailable)))
                            fail("Complete page analysis unavailable");
                        ready.set(shown.contains(launched.getString(R.string.phonetic_review_page_scope,1)));
                    });
                    if(ready.get()){done=true;break;}
                    android.os.SystemClock.sleep(250);
                }
                assertTrue("Automatic full-page result must appear",done);
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-phonetic-auto-fatiha.png");
                instrument.runOnMainSync(launched::finish);
            }
            assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
            assertEquals(journal,new RecitationJournalStore(app).events().size());
        }finally{
            instrument.removeMonitor(monitor);
            for(String id:new String[]{full,partial}){store.ended(id);store.releaseFinalization(id);store.delete(id);}
        }
    }

    @Test public void sharedReaderAudioSurvivesBackgroundWithoutAutomaticPlayback() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        int originalLanguage=HaafidhActivity.languageIndex(app);
        HaafidhActivity.DisplayProfile originalProfile=HaafidhActivity.displayProfile(app);
        File folder=new File(app.getFilesDir(),"audio/husary-muallim");
        assertFalse("Never overwrite existing audio data in this synthetic test",folder.exists());
        int page=17;
        int acquired=new HifzPrefs(app).acquiredLineCountV6();
        int journalCount=new RecitationJournalStore(app).events().size();
        try {
            assertTrue(folder.mkdirs());
            for(String name:new String[]{".verified-6236-v1","source.json","sha256.txt","001001.mp3","114006.mp3"})
                Files.write(new File(folder,name).toPath(),new byte[]{1});
            GeometryRepository geo=GeometryRepository.get(app);
            List<VerseRef> route=geo.versesOnLines(geo.lineIdsOnPage(page));
            assertFalse(route.isEmpty());
            VerseRef first=route.get(0);
            String name=String.format(Locale.ROOT,"%03d%03d.mp3",first.getSurah(),first.getAyah());
            // Deliberate silence: this tests the local MediaPlayer, not Quran acoustic accuracy.
            int sampleRate=8000,bytes=sampleRate*2*20;
            ByteBuffer wave=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN);
            wave.put("RIFF".getBytes("US-ASCII")).putInt(36+bytes).put("WAVEfmt ".getBytes("US-ASCII"))
                .putInt(16).putShort((short)1).putShort((short)1).putInt(sampleRate)
                .putInt(sampleRate*2).putShort((short)2).putShort((short)16)
                .put("data".getBytes("US-ASCII")).putInt(bytes);
            Files.write(new File(folder,name).toPath(),wave.array());
            HaafidhActivity.DisplayProfile[] profiles={HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.DisplayProfile.BOOX,HaafidhActivity.DisplayProfile.TABLET};
            for(int k=0;k<profiles.length;k++){
                assertTrue(HaafidhActivity.setLanguage(app,k));assertTrue(HaafidhActivity.setDisplayProfile(app,profiles[k]));
                try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                    new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
                    // Wait for actual native reader setup and geometry, not a screenshot mock.
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Audit reader audio");
                    scenario.onActivity(a->{
                        a.onPageSwipe(0);
                        View audio=findControl((View)field(a,"readerActions"),a.getString(R.string.free_mem_audio));
                        assertNotNull(audio);assertTrue(audio.performClick());
                        assertNotNull(field(a,"readingAudio"));
                        View host=(View)field(a,"readingAudioHost");
                        assertTrue(host.isShown());
                        Button play=(Button)field(field(a,"readingAudio"),"playPause");
                        assertNotNull(play);assertTrue(play.performClick());
                    });
                    awaitPlaying(scenario);
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-reading-audio-"+profiles[k].name()+".png");
                    scenario.moveToState(Lifecycle.State.CREATED);
                    final int[] pos={-1};
                    scenario.moveToState(Lifecycle.State.RESUMED);
                    scenario.onActivity(a->{
                        Object playerHost=field(a,"readingAudio");
                        MediaPlayer player=(MediaPlayer)field(playerHost,"player");
                        assertNotNull(player);
                        assertFalse("No automatic background playback",player.isPlaying());
                        assertEquals(0,field(playerHost,"index"));
                        assertEquals(page,field(a,"page"));
                        pos[0]=player.getCurrentPosition();
                    });
                    android.os.SystemClock.sleep(400);
                    scenario.onActivity(a->{
                        Object playerHost=field(a,"readingAudio");
                        MediaPlayer player=(MediaPlayer)field(playerHost,"player");
                        assertFalse(player.isPlaying());
                        assertTrue(Math.abs(player.getCurrentPosition()-pos[0])<100);
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-reading-paused-"+profiles[k].name()+".png");
                    scenario.onActivity(a->assertTrue(((Button)field(field(a,"readingAudio"),"playPause")).performClick()));
                    awaitPlaying(scenario);
                    scenario.onActivity(a->{
                        MediaPlayer player=(MediaPlayer)field(field(a,"readingAudio"),"player");
                        assertTrue(player.getCurrentPosition()>=pos[0]-100);
                        assertNull("No automatic microphone",field(a,"readingVoice"));
                    });
                }
                assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
                assertEquals(journalCount,new RecitationJournalStore(app).events().size());
            }
        }finally{
            File[] files=folder.listFiles();if(files!=null)for(File f:files)f.delete();
            folder.delete();HaafidhActivity.setLanguage(app,originalLanguage);HaafidhActivity.setDisplayProfile(app,originalProfile);
        }
    }

    /** Isolated sample fixture only: never represented as a verified full corpus.
     * Original provider MP3s were checked against the historical checksum in CI.
     */
    @Test public void sabqiItqanAndVoiceReferenceUseOriginalLocalReader()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        new HifzPrefs(app);
        JSONObject original=HifzBackup.export(app);
        int originalLanguage=HaafidhActivity.languageIndex(app);
        HaafidhActivity.DisplayProfile originalProfile=HaafidhActivity.displayProfile(app);
        File folder=new File(app.getFilesDir(),"audio/husary-muallim");
        assertFalse("Do not overwrite any historical audio",folder.exists());
        java.time.LocalDate monday=java.time.LocalDate.of(2026,12,7);
        try{
            assertTrue(folder.mkdirs());
            android.content.res.AssetManager assets=InstrumentationRegistry.getInstrumentation().getContext().getAssets();
            for(String name:assets.list("original-reader")){
                try(InputStream in=assets.open("original-reader/"+name);
                    OutputStream out=new FileOutputStream(new File(folder,name))){
                    byte[] buffer=new byte[65536];int n;
                    while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                }
            }
            // Gate marker is synthetic ONLY in this sandbox; the samples are real.
            for(String name:new String[]{".verified-6236-v1","source.json","sha256.txt"})
                Files.write(new File(folder,name).toPath(),new byte[]{1});
            Map<String,String> originalBytes=audioFileDigests(folder);
            assertTrue(originalBytes.containsKey("001001.mp3"));
            assertTrue(originalBytes.containsKey("114006.mp3"));
            assertTrue(originalBytes.containsKey("002110.mp3"));
            // A portable JSON restore must not touch an existing installed pack.
            HifzBackup.restore(app,original);
            assertEquals("Restore must leave every audio file byte-identical",originalBytes,audioFileDigests(folder));
            assertTrue(new HifzAudioPack(app).installed());
            GeometryRepository geo=GeometryRepository.get(app);
            for(String mode:new String[]{HifzSessionActivity.SABQI,HifzSessionActivity.ITQAN}){
                HifzClock.setClockForTests(java.time.Clock.fixed(monday.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(),java.time.ZoneOffset.UTC));
                assertTrue(app.getSharedPreferences("quran_hifz_preview_v1",0).edit().clear().commit());
                assertTrue(app.getSharedPreferences("quran_hifz_dashboard_ledger_v1",0).edit().clear().commit());
                assertTrue(HaafidhActivity.setLanguage(app,0));
                assertTrue(HaafidhActivity.setDisplayProfile(app,HaafidhActivity.DisplayProfile.BOOX));
                HifzPrefs prefs=new HifzPrefs(app,true);
                if(HifzSessionActivity.SABQI.equals(mode)){
                    assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("2:84-2:88"),
                        Collections.emptyList(),Collections.emptyList(),false,false,3,geo));
                    assertTrue(prefs.setConfiguredSabqiReps(10));
                    prefs.setSabqiLineCursor(prefs.universalLearningRoute(geo).at(0).first);
                    assertEquals(monday,prefs.openSabqiLesson(geo,monday));
                }else{
                    List<com.quransafeguard.hifz.core.VerseRange> ranges=UniversalLearningRoute.parse("1:1-1:1");
                    assertTrue(prefs.configureNewProfile(Collections.emptyList(),ranges,ranges,true,false,0,geo));
                }
                int acquired=prefs.acquiredLineCountV6(), sabqi=prefs.sabqiRep(), itqan=prefs.itqanRep();
                try(ActivityScenario<HifzSessionActivity> scenario=ActivityScenario.launch(
                    new Intent(app,HifzSessionActivity.class).putExtra(HifzSessionActivity.EXTRA_MODE,mode)
                        .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE,monday.toString()))){
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Historical audio "+mode);
                    final int[] mask={0};
                    scenario.onActivity(a->{
                        mask[0]=(Integer)field(a,"currentMask");
                        Button button=(Button)field(a,"generalAudioButton");
                        assertNotNull(button);assertTrue(button.isShown());assertTrue(button.performClick());
                        Object reader=field(a,"audioPlayer");assertNotNull(reader);
                        List<?> queue=(List<?>)field(reader,"queue");assertFalse(queue.isEmpty());
                        VerseRef first=(VerseRef)queue.get(0);
                        assertTrue(new HifzAudioPack(app).hasVerse(first));
                        assertTrue(((Button)field(reader,"playPause")).performClick());
                    });
                    boolean started=false;
                    for(int i=0;i<100;i++){
                        java.util.concurrent.atomic.AtomicBoolean playing=new java.util.concurrent.atomic.AtomicBoolean();
                        scenario.onActivity(a->{
                            MediaPlayer p=(MediaPlayer)field(field(a,"audioPlayer"),"player");
                            playing.set(p!=null&&!((Boolean)field(field(a,"audioPlayer"),"preparing"))&&p.isPlaying());
                        });
                        if(playing.get()){started=true;break;}
                        android.os.SystemClock.sleep(50);
                    }
                    assertTrue("Real original MP3 did not play in "+mode,started);
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-original-"+mode+".png");
                    scenario.onActivity(a->{
                        Object reader=field(a,"audioPlayer");
                        assertTrue(((Button)field(reader,"playPause")).performClick());
                        assertFalse(((MediaPlayer)field(reader,"player")).isPlaying());
                        assertEquals(mask[0],field(a,"currentMask"));
                        ((HifzAudioDialog)reader).close();
                    });
                    assertEquals(sabqi,prefs.sabqiRep());
                    assertEquals(itqan,prefs.itqanRep());
                    assertEquals(acquired,prefs.acquiredLineCountV6());
                }
            }
            // A genuine reference selected from the vocal report must be
            // playable with pause/resume/repeat via the same original local pack.
            try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,17))){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Original reference");
                final VoiceReviewDialog[] review={null};
                scenario.onActivity(a->{
                    review[0]=new VoiceReviewDialog(a);
                    RecitationJournal.Event event=RecitationJournal.Event.voice("sample-ref","sample-session",
                        "ACTIVE_REVIEW",java.time.Instant.now(),new RecitationJournal.Word(17,2,110,1),
                        RecitationJournal.Category.WRONG_WORD,true,false);
                    try{
                        java.lang.reflect.Method method=VoiceReviewDialog.class.getDeclaredMethod("playVerse",RecitationJournal.Event.class);
                        method.setAccessible(true);method.invoke(review[0],event);
                    }catch(ReflectiveOperationException e){throw new AssertionError(e);}
                });
                boolean ready=false;
                for(int i=0;i<100;i++){
                    java.util.concurrent.atomic.AtomicBoolean playing=new java.util.concurrent.atomic.AtomicBoolean();
                    scenario.onActivity(a->playing.set((Boolean)field(review[0],"playbackReady")));
                    if(playing.get()){ready=true;break;}
                    android.os.SystemClock.sleep(50);
                }
                assertTrue("Original reference never became ready",ready);
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("audit-original-voice-reference.png");
                scenario.onActivity(a->{
                    AlertDialog dialog=(AlertDialog)field(review[0],"playbackDialog");
                    MediaPlayer player=(MediaPlayer)field(review[0],"player");
                    assertNotNull(dialog);assertTrue(player.isPlaying());
                    assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
                    assertFalse(player.isPlaying());
                    assertTrue(dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick());
                    assertTrue(player.isPlaying());
                    review[0].closeAudio();
                    assertNull(field(review[0],"player"));
                });
            }
            HifzClock.resetClockForTests();
            HifzBackup.restore(app,original);
            assertEquals("No audio rewrite, deletion or duplicate in the historical pack",
                originalBytes,audioFileDigests(folder));
            assertTrue(new HifzAudioPack(app).hasVerse(new VerseRef(2,110)));
            File audioRoot=folder.getParentFile();
            File[] siblings=audioRoot.listFiles();
            assertNotNull(siblings);
            for(File sibling:siblings)assertFalse("Unexpected duplicate/import directory",
                sibling.getName().equals("husary-muallim.previous")||
                sibling.getName().startsWith("husary-muallim.importing-"));
        }finally{
            HifzClock.resetClockForTests();
            File[] contents=folder.listFiles();if(contents!=null)for(File f:contents)f.delete();
            folder.delete();
            HifzBackup.restore(app,original);
            HaafidhActivity.setLanguage(app,originalLanguage);HaafidhActivity.setDisplayProfile(app,originalProfile);
        }
    }

    private static Map<String,String> audioFileDigests(File folder)throws Exception{
        File[] files=folder.listFiles();
        assertNotNull(files);
        Map<String,String> result=new TreeMap<>();
        for(File f:files){
            assertTrue("Unexpected non-file in pack: "+f.getName(),f.isFile());
            java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(f)){
                byte[] buffer=new byte[65536];int n;
                while((n=in.read(buffer))!=-1)sha.update(buffer,0,n);
            }
            StringBuilder hex=new StringBuilder();
            for(byte value:sha.digest())hex.append(String.format(Locale.ROOT,"%02x",value&255));
            result.put(f.getName(),hex.toString());
        }
        return result;
    }

    private static void awaitPlaying(ActivityScenario<StudyReaderActivity> scenario){
        for(int i=0;i<60;i++){
            java.util.concurrent.atomic.AtomicBoolean playing=new java.util.concurrent.atomic.AtomicBoolean();
            scenario.onActivity(a->{
                Object host=field(a,"readingAudio");
                if(host==null)return;
                MediaPlayer p=(MediaPlayer)field(host,"player");
                playing.set(p!=null&&!((Boolean)field(host,"preparing"))&&p.isPlaying());
            });
            if(playing.get())return;
            android.os.SystemClock.sleep(100);
        }
        fail("Local audio did not start");
    }
    /** Native transport boundary stress. The PCM fixture is public audio;
     * checker events and frame acknowledgement are injected deliberately.
     * This is not a measurement of Tilawa acoustic accuracy or BOOX sleep. */
    @Test public void delayedCheckerDrainAndRepeatedLifecyclePausePreserveEvidence()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        VoiceTakeStore store=new VoiceTakeStore(app);
        RecitationJournalStore journal=new RecitationJournalStore(app);
        int originalCount=journal.events().size(),acquired=new HifzPrefs(app).acquiredLineCountV6();
        String id=UUID.randomUUID().toString(),session="public-drain-stress-"+id;
        ActiveVoicePassage passage=ActiveVoicePassage.createAt(GeometryRepository.get(app),
            WordGeometryRepository.shared(app),Arrays.asList(new VerseRef(2,110),new VerseRef(2,111)),0);
        RecitationJournal.Word first=passage.scope.words().get(0);
        RecitationJournal.Word second=passage.scope.words().get(1);
        assertEquals(first.page,second.page);
        store.reserveFinalization(id);
        try{
            try(VoicePcmSegments writer=store.begin(id,session);
                DataInputStream in=new DataInputStream(InstrumentationRegistry.getInstrumentation()
                    .getContext().getAssets().open("002110-substitution.wav"))){
                byte[] header=new byte[44],pcm=new byte[64000];
                in.readFully(header);in.readFully(pcm);writer.append(pcm);writer.checkpoint();
            }finally{store.ended(id);}
            try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,first.page))){
                scenario.onActivity(a->{
                    android.widget.FrameLayout host=new android.widget.FrameLayout(a);
                    ActiveVoiceController controller=new ActiveVoiceController(a,host,new ActiveVoiceController.Host(){
                        public void recordingChanged(boolean recording){}
                        public void displayChanged(int nextPage){}
                        public void reportAvailable(List<RecitationJournal.Event> reports){fail("Unexpected finalization");}
                        public void failure(){fail("Unexpected transport failure");}
                    });
                    OfflineTilawa runtime=(OfflineTilawa)field(controller,"runtime");
                    try{
                        setField(controller,"takeId",id);
                        setField(controller,"passage",passage);
                        setField(controller,"tracker",new VoiceTrackerProjection(passage.scope));
                        setField(controller,"coverage",new VoiceObservationWindow(passage.scope));
                        setField(controller,"adapter",new TilawaEvidenceAdapter(session,id,"ACTIVE_REVIEW",
                            java.time.Instant.now(),passage.scope.words(),Collections.emptyList()));
                        setField(controller,"tracking",true);
                        android.webkit.WebView web=new android.webkit.WebView(a);
                        host.addView(web);
                        setField(runtime,"web",web);
                        setField(runtime,"takeId",id);
                        setField(runtime,"active",true);
                        setField(runtime,"capturing",true);
                        setField(runtime,"recordEnded",false);
                        setField(runtime,"recordStarted",true);
                        setField(runtime,"inFlight",true);
                        java.util.concurrent.atomic.AtomicInteger manual=new java.util.concurrent.atomic.AtomicInteger();
                        java.util.concurrent.atomic.AtomicInteger lifecycle=new java.util.concurrent.atomic.AtomicInteger();
                        assertTrue(controller.pauseForReview(manual::incrementAndGet));
                        setField(runtime,"capturePaused",true);
                        pumpForTest(runtime);
                        assertTrue(runtime.paused());assertFalse(controller.paused());
                        assertTrue(controller.interimReports().isEmpty());
                        controller.resumeAfterReview();
                        assertTrue("Early resume must not release the pause",runtime.paused());
                        assertEquals(0,manual.get());

                        // Simulate the late genuine-format checker callback while
                        // the final frame is still outstanding. It must not be
                        // visible before the bridge acknowledgement.
                        JSONObject anchor=new JSONObject().put("surah",first.surah).put("ayah",first.ayah).put("word",first.index);
                        controller.onEvent(new JSONObject().put("type","position").put("state","locked")
                            .put("observed",new JSONArray().put(new JSONObject().put("word",anchor)
                                .put("span",new JSONObject().put("start",anchor).put("end",anchor)))));
                        JSONObject location=new JSONObject().put("surah",second.surah).put("ayah",second.ayah).put("word",second.index);
                        controller.onEvent(new JSONObject().put("type","checker").put("id","late-one")
                            .put("state","uncertain").put("errorClass","omitted_word").put("location",location));
                        assertTrue(controller.interimReports().isEmpty());
                        // A background transition supersedes the manual callback;
                        // repeat transitions must not discard the paused take.
                        assertTrue(controller.suspendForLifecycle(lifecycle::incrementAndGet));
                        assertTrue(controller.suspendForLifecycle(lifecycle::incrementAndGet));
                        assertFalse(controller.resumeLifecycle());
                        assertEquals(0,lifecycle.get());
                        setField(runtime,"inFlight",false);
                        pumpForTest(runtime);
                        assertEquals(0,manual.get());assertEquals(1,lifecycle.get());
                        assertTrue(controller.paused());assertTrue(controller.suspendedForLifecycle());
                        assertTrue(((VoiceTrackerProjection)field(controller,"tracker")).visible().isEmpty());
                        List<RecitationJournal.Event> reports=controller.interimReports();
                        assertEquals(1,reports.size());
                        assertEquals(second,reports.get(0).word);
                        assertEquals(RecitationJournal.Verdict.UNCERTAIN,reports.get(0).verdict);
                        assertEquals(originalCount,journal.events().size());
                        assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
                        assertTrue(controller.resumeLifecycle());
                        assertFalse(controller.paused());
                        assertFalse(runtime.paused());
                        assertTrue(controller.interimReports().isEmpty());
                    }catch(Exception invalid){throw new AssertionError(invalid);}
                    finally{controller.close();}
                });
            }
            VoicePauseCheckpoint checkpoint=store.pauseCheckpoint(id);
            assertNotNull("Drained checkpoint not durable",checkpoint);
            assertEquals(first,checkpoint.last);
            assertTrue(checkpoint.matchesGeometry(WordGeometryRepository.shared(app)));
            assertEquals(1,store.playable(id).length);
            assertFalse(store.forSession(session).get(0).evaluated);
            assertEquals(originalCount,journal.events().size());
            assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
            android.util.Log.i("HaafidhPublicQA","PASS injected late checker / drain / repeated lifecycle pause / durable PCM / no credit");
        }finally{store.ended(id);store.releaseFinalization(id);store.delete(id);}
    }

    private static void setField(Object target,String name,Object value){
        try{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void pumpForTest(OfflineTilawa runtime){
        try{java.lang.reflect.Method method=OfflineTilawa.class.getDeclaredMethod("pump");
            method.setAccessible(true);method.invoke(runtime);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }

    private static Object field(Object target,String name){
        try{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static View findControl(View v,String label){
        if(label.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){
            View found=findControl(g.getChildAt(i),label);if(found!=null)return found;
        }}
        return null;
    }
}

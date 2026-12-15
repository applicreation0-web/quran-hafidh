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

/** Reused independent audio and transport scenarios; no phonetic engine required. */
public final class TilawaLearnerAudioAndPauseInstrumentedTest {
    @Test public void sessionOnlyCorrectionShowsTheMushafAndNeverCreatesFutureAid()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        // Initialize a legitimate progression before taking the round-trip backup.
        new HifzPrefs(app);
        JSONObject original=HifzBackup.export(app);
        android.content.SharedPreferences reading=app.getSharedPreferences("hifz_study",0);
        boolean hadPage=reading.contains("page");int oldPage=reading.getInt("page",1);
        int originalCredit=new HifzPrefs(app).acquiredLineCountV6();
        RecitationJournalStore store=new RecitationJournalStore(app);
        WordGeometryRepository.WordBox box=WordGeometryRepository.shared(app).wordsForPage(17).get(0);
        RecitationJournal.Word word=new RecitationJournal.Word(17,box.surah,box.ayah,box.word);
        RecitationJournal.Event event=RecitationJournal.Event.voice(UUID.randomUUID().toString(),
            "active|2026-12-09|MORNING","ACTIVE_REVIEW",java.time.Instant.now(),word,
            RecitationJournal.Category.WRONG_WORD,false,false).sessionOnlyVoice();
        try{
            assertTrue(store.append(Collections.singletonList(event)));
            assertFalse(FragilityHistory.pending(store.snapshot(java.time.Instant.now())).stream().anyMatch(e->e.id.equals(event.id)));
            Intent intent=new Intent(app,StudyReaderActivity.class)
                .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,word.page)
                .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE,word.surah+":"+word.ayah)
                .putExtra(StudyReaderActivity.EXTRA_VOICE_WORD,word.page+":"+word.surah+":"+word.ayah+":"+word.index)
                .putExtra(StudyReaderActivity.EXTRA_TILAWA_CORRECTION,event.id);
            try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(intent)){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Tilawa correction");
                scenario.onActivity(a->{
                    assertEquals(word,field(a,"voiceInspectionWord"));
                    assertTrue((Boolean)field(a,"correctionRendered"));
                    assertNotNull(field(a,"tilawaCorrection"));
                    assertNull(field(a,"readingMic"));
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("tilawa-session-correction.png");
                scenario.onActivity(a->{
                    View button=findControl((View)field(a,"readerActions"),a.getString(R.string.voice_retain));
                    assertNotNull(button);assertTrue(button.performClick());
                    AlertDialog dialog=(AlertDialog)field(a,"tilawaCorrectionDialog");
                    assertNotNull(dialog);assertTrue(dialog.isShowing());
                    assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
                });
            }
            RecitationJournal.Snapshot after=store.snapshot(java.time.Instant.now());
            assertEquals(RecitationJournal.Verdict.RETAINED,after.verdicts.get(event.id));
            assertFalse(FragilityHistory.pending(after).stream().anyMatch(e->e.id.equals(event.id)));
            assertEquals(originalCredit,new HifzPrefs(app).acquiredLineCountV6());
            assertEquals(hadPage,reading.contains("page"));assertEquals(oldPage,reading.getInt("page",1));
            assertTrue(FragilityHistory.build(after,java.time.Instant.now(),14,java.time.ZoneOffset.UTC)
                .retained.stream().anyMatch(e->e.id.equals(event.id)));
            assertTrue(RecitationJournalStore.decode(RecitationJournalStore.encode(store.events())).stream()
                .anyMatch(e->e.id.equals(event.id)&&e.sessionOnly));
        }finally{
            HifzBackup.restore(app,original);
            if(hadPage)reading.edit().putInt("page",oldPage).commit();else reading.edit().remove("page").commit();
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
                    assertAudioShading(scenario,first);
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
        HifzAudioPack embedded=new HifzAudioPack(app);
        assertTrue("The distributed debug APK must contain Hussary",embedded.embeddedInstalled());
        assertEquals(152,embedded.installedFileCount());
        for(int s=1;s<=2;s++)for(int a=1;a<=(s==1?7:145);a++)
            assertTrue("Missing embedded verse "+s+":"+a,embedded.hasVerse(new VerseRef(s,a)));
        assertFalse(embedded.hasVerse(new VerseRef(2,146)));
        MediaPlayer embeddedPlayer=new MediaPlayer();
        try{
            embedded.setDataSource(embeddedPlayer,new VerseRef(2,110));
            embeddedPlayer.prepare();
            assertTrue(embeddedPlayer.getDuration()>0);
            embeddedPlayer.start();
            assertTrue(embeddedPlayer.isPlaying());
        }finally{embeddedPlayer.release();}
        assertFalse("Embedded playback must not create a duplicate imported pack",folder.exists());
        java.time.LocalDate monday=java.time.LocalDate.of(2026,12,7);
        try{
            File archive=new File(app.getCacheDir(),"historical-preview-audio.zip");
            try{
                try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("historical-preview-audio.zip");
                    OutputStream out=new FileOutputStream(archive)){
                    byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                }
                HifzAudioPack imported=new HifzAudioPack(app);
                HifzAudioPack.ImportResult result=imported.importZip(android.net.Uri.fromFile(archive));
                assertTrue(app.getString(result.message),result.ok);
                assertEquals(152,result.files);
                assertEquals(152,imported.installedFileCount());
                assertTrue(imported.hasVerse(new VerseRef(2,145)));
                assertFalse(imported.hasVerse(new VerseRef(2,146)));
                assertFalse(imported.hasVerse(new VerseRef(114,6)));
                assertFalse(new File(folder,".verified-6236-v1").exists());
                assertTrue(new File(folder,".verified-152-voice-lab-v1").exists());
            }finally{archive.delete();}
            Map<String,String> originalBytes=audioFileDigests(folder);
            assertTrue(originalBytes.containsKey("001001.mp3"));
            assertTrue(originalBytes.containsKey("002145.mp3"));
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
        if(BuildConfig.AL_HEEKMA_ENABLED){
            // Pure B owns microphone/PCM in the native worker, not the legacy WebView.
            // Exercise actual native start, pause, two lifecycle interruptions and resume.
            maskedReadingWithoutPrivateCuesStartsRealVoiceController();
            return;
        }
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
                    .getContext().getAssets().open("002110.wav"))){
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
                        setField(runtime,"engineStarted",true);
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
                        java.util.concurrent.atomic.AtomicInteger deferredResume=new java.util.concurrent.atomic.AtomicInteger();
                        assertTrue(controller.requestLifecycleResume(deferredResume::incrementAndGet));
                        assertEquals(0,deferredResume.get());
                        // A second screen-off transition must invalidate that queued tap.
                        assertTrue(controller.suspendForLifecycle(lifecycle::incrementAndGet));
                        assertEquals(0,lifecycle.get());
                        setField(runtime,"inFlight",false);
                        pumpForTest(runtime);
                        assertEquals(0,manual.get());assertEquals(1,lifecycle.get());
                        assertEquals("Background transition cancels queued resume",0,deferredResume.get());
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
                        // Simulate the official capture-start callback and check actual
                        // Android window flags; not a physical BOOX power-button test.
                        int keep=android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                        assertEquals(0,a.getWindow().getAttributes().flags&keep);
                        controller.onStarted();
                        assertEquals(keep,a.getWindow().getAttributes().flags&keep);
                        assertFalse(runtime.paused());
                        assertTrue(controller.interimReports().isEmpty());
                    }catch(Exception invalid){throw new AssertionError(invalid);}
                    finally{controller.close();assertEquals(0,a.getWindow().getAttributes().flags&android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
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

    /** Reproduce the user's page 4: masked ordinary Lecture with no private
     * Ayah Themes pack. Exercise the real microphone button and production startup,
     * not a controller assembled by the test. Emulator microphone is not BOOX. */
    @Test public void maskedReadingWithoutPrivateCuesStartsRealVoiceController()throws Exception{
        Context app=ApplicationProvider.getApplicationContext();
        InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
            app.getPackageName(),android.Manifest.permission.RECORD_AUDIO);
        int folio=4;
        try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,folio))){
            HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Lecture page 4");
            scenario.onActivity(a->{
                // Explicitly simulate an optional private pack not installed, even
                // on a future build that contains it.
                setField(a,"ayahThemesCues",null);
                assertFalse((Boolean)field(a,"freeActiveMask"));
                if(!(Boolean)field(a,"controlsVisible"))a.onSurfaceTap();
                assertTrue(((View)field(a,"freeActiveMaskButton")).isShown());
                assertTrue(((View)field(a,"freeActiveMaskButton")).performClick());
            });
            HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Masked Lecture page 4 without cues");
            scenario.onActivity(a->{
                assertEquals(folio,field(a,"page"));
                assertTrue((Boolean)field(a,"freeActiveMask"));
                assertTrue((Boolean)field(a,"freeActiveMaskPageReady"));
                assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                assertNull(field(a,"ayahThemesCues"));
                assertNull(field(a,"readingVoice"));
                if(!(Boolean)field(a,"controlsVisible"))a.onSurfaceTap();
                if(!BuildConfig.PHONETIC_ENABLED)assertReadingBar(a,"freeActiveMaskButton","readingMic","readingAudioButton");
                assertTrue(((View)field(a,"readingMic")).isShown());
                assertTrue(((View)field(a,"readingMic")).performClick());
                ActiveVoiceController c=(ActiveVoiceController)field(a,"readingVoice");
                assertNotNull("Actual masked Lecture button must construct the voice controller",c);
                assertEquals("",c.failureCode());
                OfflineTilawa v=(OfflineTilawa)field(c,"runtime");
                assertTrue("Actual startup must request capture",v.captureRequested());
                assertNotNull(field(c,"passage"));
                assertEquals(folio,field(a,"readingVoicePage"));
                assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                if(!BuildConfig.PHONETIC_ENABLED){
                    ActiveVoicePassage route=(ActiveVoicePassage)field(c,"passage");
                    assertTrue(route.scope.words().get(route.scope.words().size()-1).page>folio);
                    android.widget.Button count=(android.widget.Button)field(a,"readingReport");
                    assertEquals(View.VISIBLE,count.getVisibility());
                    assertEquals("0",count.getText().toString());
                    assertTrue("Zero count remains accessible during the exercise",count.isEnabled());
                    assertEquals(View.VISIBLE,((View)field(a,"readingStop")).getVisibility());
                }
            });
            boolean[] ready={false};
            long deadline=android.os.SystemClock.elapsedRealtime()+105000L;
            while(!ready[0]&&android.os.SystemClock.elapsedRealtime()<deadline){
                scenario.onActivity(a->{
                    ActiveVoiceController c=(ActiveVoiceController)field(a,"readingVoice");
                    assertEquals("Unexpected actual capture startup error","",c.failureCode());
                    OfflineTilawa v=(OfflineTilawa)field(c,"runtime");
                    ready[0]=c.tracking()&&(Boolean)field(v,"engineStarted")&&v.microphoneAcknowledged();
                });
                if(!ready[0])android.os.SystemClock.sleep(100);
            }
            assertTrue("Emulator microphone and official worker did not both start",ready[0]);
            scenario.onActivity(a->{
                if(!BuildConfig.PHONETIC_ENABLED){
                    assertReadingBar(a,"readingMic","readingStop","readingReport");
                    assertEquals("0",((Button)field(a,"readingReport")).getText().toString());
                }
            });
            HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("masked-reading-page4-voice-started.png");
            if(BuildConfig.AL_HEEKMA_ENABLED){
                final String[] take={null};
                final int beforeCredit=new HifzPrefs(app).acquiredLineCountV6();
                scenario.onActivity(a->{
                    ActiveVoiceController controller=(ActiveVoiceController)field(a,"readingVoice");
                    take[0]=(String)field(controller,"takeId");
                    assertNotNull(take[0]);
                    assertTrue(((View)field(a,"readingMic")).performClick());
                });
                awaitNativeCaptureState(scenario,take[0],true,false);
                for(int interruption=0;interruption<2;interruption++){
                    scenario.moveToState(Lifecycle.State.CREATED);
                    scenario.moveToState(Lifecycle.State.RESUMED);
                    awaitNativeCaptureState(scenario,take[0],true,true);
                    scenario.onActivity(a->{
                        ActiveVoiceController controller=(ActiveVoiceController)field(a,"readingVoice");
                        assertTrue(controller.suspendedForLifecycle());
                        assertTrue(((View)field(a,"readingMic")).performClick());
                    });
                    awaitNativeCaptureState(scenario,take[0],false,false);
                    if(interruption==0){
                        scenario.moveToState(Lifecycle.State.CREATED);
                        scenario.moveToState(Lifecycle.State.RESUMED);
                        awaitNativeCaptureState(scenario,take[0],true,true);
                        scenario.onActivity(a->assertTrue(((View)field(a,"readingMic")).performClick()));
                        awaitNativeCaptureState(scenario,take[0],false,false);
                    }
                }
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("hikma-native-resumed.png");
                scenario.onActivity(a->assertTrue(((View)field(a,"readingStop")).performClick()));
                boolean[] stopped={false};
                for(int attempt=0;attempt<300&&!stopped[0];attempt++){
                    scenario.onActivity(a->{
                        ActiveVoiceController controller=(ActiveVoiceController)field(a,"readingVoice");
                        stopped[0]=controller==null||!controller.busy();
                    });
                    if(!stopped[0])android.os.SystemClock.sleep(200);
                }
                assertTrue("Real native stop must complete",stopped[0]);
                assertEquals(beforeCredit,new HifzPrefs(app).acquiredLineCountV6());
            }
            scenario.onActivity(a->{
                ActiveVoiceController c=(ActiveVoiceController)field(a,"readingVoice");
                if(c!=null&&c.busy())c.cancel();
                if(!BuildConfig.PHONETIC_ENABLED){
                    Button count=(Button)field(a,"readingReport");
                    assertTrue("Stop must not remove report",count.isShown());
                    assertEquals("0",count.getText().toString());
                    a.onSurfaceTap();
                    assertTrue("Accidental tap must not hide report",count.isShown());
                    a.onPageSwipe(1);
                    assertEquals("reading|"+HifzClock.today()+"|"+folio,field(a,"readingVoiceSession"));
                    assertTrue("Manual navigation must keep report",count.isShown());
                }
            });
            if(!BuildConfig.PHONETIC_ENABLED){
                scenario.recreate();
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Reader after exercise recreation");
                scenario.onActivity(a->{
                    assertEquals("reading|"+HifzClock.today()+"|"+folio,field(a,"readingVoiceSession"));
                    assertTrue("Recreated reader must retain report",((View)field(a,"readingReport")).isShown());
                });
            }
        }
    }

    private static void awaitNativeCaptureState(ActivityScenario<StudyReaderActivity> scenario,String take,boolean paused,boolean lifecycle){
        boolean[] ready={false};
        for(int attempt=0;attempt<300&&!ready[0];attempt++){
            scenario.onActivity(a->{
                ActiveVoiceController controller=(ActiveVoiceController)field(a,"readingVoice");
                assertNotNull("Native controller survives interruption",controller);
                assertEquals("Same native take",take,field(controller,"takeId"));
                assertEquals("No native transport failure","",controller.failureCode());
                OfflineTilawa runtime=(OfflineTilawa)field(controller,"runtime");
                ready[0]=paused?controller.paused()&&!runtime.microphoneAcknowledged()
                    &&(!lifecycle||controller.suspendedForLifecycle())
                    :runtime.microphoneAcknowledged()&&!controller.paused()&&!controller.suspendedForLifecycle();
            });
            if(!ready[0])android.os.SystemClock.sleep(200);
        }
        assertTrue("Native capture state: paused="+paused+", lifecycle="+lifecycle,ready[0]);
    }

    @Test public void correctionLevelsKeepCounterRailMaskAndJournalConsistent()throws Exception{
        if(!BuildConfig.AL_HEEKMA_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        applyContextualAuditProfile(app);
        VoiceCorrectionLevel oldLevel=VoiceCorrectionLevel.read(app);
        int oldLanguage=HaafidhActivity.languageIndex(app);
        android.content.SharedPreferences raw=app.getSharedPreferences("quran_hifz_preview_v1",0);
        new HifzPrefs(app);
        int acquired=new HifzPrefs(app).acquiredLineCountV6();
        String previous=raw.getString(RecitationJournalStore.KEY,null);
        int page=14;
        String session="reading|"+HifzClock.today()+"|"+page;
        List<WordGeometryRepository.WordBox> words=WordGeometryRepository.shared(app).wordsForPage(page);
        List<RecitationJournal.Event> events=new ArrayList<>();
        String[] rules={"Shadda","Madd","Ghunnah","Qalqalah","Ikhfaa","Unknown"};
        try{
            assertTrue(raw.edit().remove(RecitationJournalStore.KEY).commit());
            // Two lexical incidents (one uncertain), two explicit major phonetic
            // diagnostics, named Tajweed and one unclassified native report.
            for(int n=0;n<10;n++){
                WordGeometryRepository.WordBox word=words.get(n);
                RecitationJournal.Word at=new RecitationJournal.Word(page,word.surah,word.ayah,word.word);
                RecitationJournal.Category category=n<2?RecitationJournal.Category.OMITTED_WORD:
                    n==2?RecitationJournal.Category.NATIVE_PRONUNCIATION:
                    n==3?RecitationJournal.Category.NATIVE_VOWEL:RecitationJournal.Category.NATIVE_TAJWEED;
                RecitationJournal.Event e=RecitationJournal.Event.voice("filter-"+n,session,"READING",
                    java.time.Instant.now(),at,category,n==1,false).sessionOnlyVoice();
                // Real wire shape: final location, native verdict, official decoded units.
                // The uncertain omission remains unqualified; the confirmed one carries
                // the constituent deletion that NativeRecitation groups from verified bounds.
                if(n!=1){
                    String kind=n<3?"normal":n==3?"tashkeel":"tajweed";
                    JSONObject d=dashboardDiagnostic(at,kind,n!=0).put("operation",n==0?"delete":"replace");
                    if(n>=4)d.put("refRules",new JSONArray().put(new JSONObject().put("nameEn",rules[n-4])));
                    if(n==2)dashboardUnits(d,"ي","َ",false,"ت","َ",false);
                    if(n==3)dashboardUnits(d,"ب","َ",false,"ب","ِ",false);
                    if(n==4)dashboardUnits(d,"ن","َ",true,"ن","َ",false);
                    if(n>=5)dashboardUnits(d,"ن","َ",true,"ن","َ",false);
                    if(n==0){
                        // Confirmed bounded deletion from the final engine, even
                        // if the direct tracker had a different deleted unit.
                        d.put("liveVerdict",new JSONObject().put("event","completed")
                            .put("location",d.getJSONObject("location")).put("covered",false)
                            .put("kind","tajweed").put("operation","delete"));
                    }else if(n==3){
                        // Final reconciliation recovers a word not completed live.
                        d.getJSONObject("nativeVerdict").put("kind","tashkeel");
                    }else{
                        JSONObject live=dashboardLive(d);
                        if(n==2)live.put("predictedSymbol","ثَ");
                        d.put("liveVerdict",live);
                    }
                    e=e.withVoiceEngine(RecitationJournal.HEEKMA_ENGINE).sessionOnlyVoice()
                        .withNativeDiagnostics(new JSONArray().put(d).toString(),0);
                }
                events.add(e);
            }
            RecitationJournalStore journal=new RecitationJournalStore(app);
            assertTrue(journal.append(events));
            String stored=raw.getString(RecitationJournalStore.KEY,null);
            int[] counts={3,3,3};
            for(VoiceCorrectionLevel level:VoiceCorrectionLevel.values()){
                assertTrue(level.save(app));
                assertEquals(level,VoiceCorrectionLevel.read(app));
                assertTrue(HaafidhActivity.setLanguage(app,level.ordinal()));
                int count=counts[level.ordinal()];
                try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                    new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Level reader");
                    scenario.onActivity(a->assertTrue(((View)field(a,"freeActiveMaskButton")).performClick()));
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Level masked reader");
                    scenario.onActivity(a->{
                        assertEquals(count,VoiceQuickReview.pending(a,events).size());
                        List<RecitationJournal.Event> visible=VoiceQuickReview.pending(a,events);
                        assertEquals(Arrays.asList("filter-0","filter-2","filter-3"),
                            visible.stream().map(e->e.id).collect(java.util.stream.Collectors.toList()));
                        for(RecitationJournal.Event e:visible)
                            assertFalse(VoiceQuickReview.displayUncertain(a,e,e.verdict));
                        assertEquals(count,VoiceQuickReview.combined(a,events,Collections.emptyList()).size());
                        assertTrue("No live report in any native dashboard mode",
                            VoiceQuickReview.combined(a,Collections.emptyList(),events).isEmpty());
                        assertEquals(Integer.toString(count),((Button)field(a,"readingReport")).getText().toString());
                        a.onVoiceMarkerTap(events.get(0).id);
                        VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                        assertNotNull(review);assertTrue(review.open());
                        assertEquals(count,((List<?>)field(review,"rows")).size());
                        assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                    });
                    String query="(function(){var rail=Array.from(document.querySelectorAll('#voice-anomaly-margin button[data-voice-ids]'));"
                        +"var marks=Array.from(document.querySelectorAll('#voice-anomaly-highlights g[data-voice-ids]'));"
                        +"var hits=Array.from(document.querySelectorAll('#voice-word-hit-targets rect[data-voice-ids]'));"
                        +"var ids=function(nodes){return nodes.flatMap(function(n){return n.getAttribute('data-voice-ids').split(' ');}).sort().join(',');};"
                        +"var expected='filter-0,filter-2,filter-3';"
                        +"var text=rail.map(function(n){return n.textContent;}).join(' ');"
                        +"return ids(rail)===expected&&ids(marks)===expected&&ids(hits)===expected"
                        +"&&text.includes('−')&&text.includes('⇄')&&text.includes('◌َ')"
                        +"&&Array.from(marks).filter(function(n){return n.getAttribute('data-voice-style')==='omission';}).length===1"
                        +"&&!/[?]/.test(text);})()";
                    java.util.concurrent.atomic.AtomicReference<String> result=new java.util.concurrent.atomic.AtomicReference<>();
                    for(int attempt=0;attempt<50;attempt++){
                        java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
                        scenario.onActivity(a->{
                            VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                            MushafView view=(MushafView)field(review,"pageView");
                            if(view==null){latch.countDown();return;}
                            view.evaluateJavascript(query,value->{result.set(value);latch.countDown();});
                        });
                        assertTrue(latch.await(10,java.util.concurrent.TimeUnit.SECONDS));
                        if("true".equals(result.get()))break;
                        android.os.SystemClock.sleep(150);
                    }
                    assertEquals("Counter, rail, highlights and hit targets use the same three diagnostic IDs","true",result.get());
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("three-diagnostics-"+level.ordinal()+".png");
                    scenario.onActivity(a->{
                        try{assertPedagogyCoverage(a,events.get(2).word);}
                        catch(Exception invalid){throw new AssertionError(invalid);}
                    });
                    for(int index:new int[]{0,2,3}){
                        scenario.onActivity(a->{
                            VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                            review.onVoiceMarkerTap(events.get(index).id);
                            assertEquals(events.get(index).id,((RecitationJournal.Event)field(review,"selected")).id);
                            android.widget.TextView guide=(android.widget.TextView)field(review,"correctionExplanation");
                            assertEquals(View.VISIBLE,guide.getVisibility());
                            assertEquals(View.TEXT_DIRECTION_LTR,guide.getTextDirection());
                            assertEquals(ConsonantPedagogy.explain(a,events.get(index)),guide.getText().toString());
                            assertFalse(guide.getText().toString().trim().isEmpty());
                        });
                        android.os.SystemClock.sleep(300);
                        HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("three-diagnostics-guide-"+level.ordinal()+"-"+index+".png");
                    }
                }
                assertEquals("Filtering must not modify journal",stored,raw.getString(RecitationJournalStore.KEY,null));
                assertEquals("Filtering must not credit Hifz",acquired,new HifzPrefs(app).acquiredLineCountV6());
            }
        }finally{
            assertTrue(oldLevel.save(app));
            assertTrue(HaafidhActivity.setLanguage(app,oldLanguage));
            if(previous==null)raw.edit().remove(RecitationJournalStore.KEY).commit();
            else raw.edit().putString(RecitationJournalStore.KEY,previous).commit();
        }
    }

    private static void assertPedagogyCoverage(Context context,RecitationJournal.Word word)throws Exception{
        String letters=ConsonantPedagogy.LETTERS;
        String[] guides=context.getResources().getStringArray(R.array.voice_consonant_guides);
        assertEquals(28,letters.length());assertEquals(28,guides.length);
        for(String guide:guides)assertFalse(guide.trim().isEmpty());
        assertEquals(ConsonantPedagogy.index("ء"),ConsonantPedagogy.index("أ"));
        assertEquals(-1,ConsonantPedagogy.index("ا"));
        assertEquals(-1,ConsonantPedagogy.index("ـ"));
        int pairCount=0;
        for(int i=0;i<letters.length();i++)for(int j=0;j<letters.length();j++){
            if(i==j)continue;
            String x=letters.substring(i,i+1),y=letters.substring(j,j+1);
            JSONObject d=dashboardUnits(dashboardDiagnostic(word,"normal",true).put("operation","replace"),
                x,"ِ",false,y,"ِ",false);
            d.put("liveVerdict",dashboardLive(d));
            RecitationJournal.Event e=RecitationJournal.Event.voice("ped-"+i+"-"+j,"fixture","READING",
                java.time.Instant.EPOCH,word,RecitationJournal.Category.NATIVE_PRONUNCIATION,false,false)
                .withVoiceEngine(RecitationJournal.HEEKMA_ENGINE).sessionOnlyVoice()
                .withNativeDiagnostics(new JSONArray().put(d).toString(),0);
            String explanation=ConsonantPedagogy.explain(context,e);
            assertTrue("Missing expected/detected guide for "+x+"/"+y,explanation.contains(guides[i])&&explanation.contains(guides[j]));
            pairCount++;
        }
        assertEquals(756,pairCount);
        for(String x:new String[]{"َ","ِ","ُ"})for(String y:new String[]{"َ","ِ","ُ"}){
            if(x.equals(y))continue;
            JSONObject d=dashboardUnits(dashboardDiagnostic(word,"tashkeel",true).put("operation","replace"),
                "ب",x,false,"ب",y,false);
            d.put("liveVerdict",dashboardLive(d));
            RecitationJournal.Event e=RecitationJournal.Event.voice("vowel-"+x+y,"fixture","READING",
                java.time.Instant.EPOCH,word,RecitationJournal.Category.NATIVE_VOWEL,false,false)
                .withVoiceEngine(RecitationJournal.HEEKMA_ENGINE).sessionOnlyVoice()
                .withNativeDiagnostics(new JSONArray().put(d).toString(),0);
            assertFalse(ConsonantPedagogy.explain(context,e).isEmpty());
        }
    }

    private static JSONObject dashboardDiagnostic(RecitationJournal.Word word,String kind,boolean covered)throws Exception{
        JSONObject loc=new JSONObject().put("surah",word.surah).put("ayah",word.ayah).put("word",word.index);
        return new JSONObject().put("kind",kind).put("phase","final").put("covered",covered)
            .put("location",loc).put("nativeVerdict",new JSONObject().put("location",loc)
                .put("correct",false).put("covered",covered))
            .put("referenceEvidence",new JSONObject().put("word","ب").put("expectedUnitInWord",true));
    }
    private static JSONObject dashboardUnits(JSONObject d,String a,String av,boolean as,String b,String bv,boolean bs)throws Exception{
        return d.put("expectedSymbol",a+(as?"ّ":"")+av).put("predictedSymbol",b+(bs?"ّ":"")+bv)
            .put("expectedUnit",new JSONObject().put("letter",a).put("haraka",av).put("shadda",as).put("harakaOnly",false))
            .put("detectedUnit",new JSONObject().put("letter",b).put("haraka",bv).put("shadda",bs).put("harakaOnly",false));
    }

    private static JSONObject dashboardLive(JSONObject d)throws Exception{
        return new JSONObject().put("event","completed").put("covered",true)
            .put("location",d.getJSONObject("location")).put("kind",d.getString("kind"))
            .put("operation",d.getString("operation")).put("expectedSymbol",d.getString("expectedSymbol"))
            .put("predictedSymbol",d.getString("predictedSymbol"));
    }
    private static void applyContextualAuditProfile(Context app){
        String requested=InstrumentationRegistry.getArguments().getString("haafidhAuditProfile");
        if(requested!=null&&!requested.isEmpty())
            assertTrue(HaafidhActivity.setDisplayProfile(app,HaafidhActivity.DisplayProfile.valueOf(requested)));
    }

    @Test public void contextualCorrectionDensityAndFiveFoliosPreserveLiveReader()throws Exception{
        if(!BuildConfig.AL_HEEKMA_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        applyContextualAuditProfile(app);
        android.content.SharedPreferences raw=app.getSharedPreferences("quran_hifz_preview_v1",0);
        String previous=raw.getString(RecitationJournalStore.KEY,null);
        RecitationJournalStore journal=new RecitationJournalStore(app);
        int acquired=new HifzPrefs(app).acquiredLineCountV6();
        int first=14;
        String session="reading|"+HifzClock.today()+"|"+first;
        try{
            for(int count:new int[]{10,18,54,30}){
                assertTrue(raw.edit().remove(RecitationJournalStore.KEY).commit());
                java.util.ArrayList<RecitationJournal.Event> reports=new java.util.ArrayList<>();
                for(int k=0;k<count;k++){
                    int folio=count==30?first+k/6:first;
                    int index=count==30?k%6:k;
                    WordGeometryRepository.WordBox w=WordGeometryRepository.shared(app).wordsForPage(folio).get(index);
                    reports.add(RecitationJournal.Event.voice("density-"+count+"-"+k,session,"READING",
                        java.time.Instant.now().minusSeconds(10).plusMillis(k),
                        new RecitationJournal.Word(folio,w.surah,w.ayah,w.word),
                        RecitationJournal.Category.OMITTED_WORD,false,false).sessionOnlyVoice());
                }
                assertTrue(journal.append(reports));
                String unchanged=raw.getString(RecitationJournalStore.KEY,null);
                try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                    new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,first))){
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Density reader");
                    scenario.onActivity(a->assertTrue(((View)field(a,"freeActiveMaskButton")).performClick()));
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Density masked reader");
                    scenario.onActivity(a->{
                        assertEquals(Integer.toString(count),((Button)field(a,"readingReport")).getText().toString());
                        a.onVoiceMarkerTap(reports.get(0).id);
                    });
                    java.util.Set<String> visited=new java.util.HashSet<>();
                    for(int k=0;k<count;k++){
                        boolean[] ready={false};
                        for(int wait=0;wait<120&&!ready[0];wait++){
                            scenario.onActivity(a->{
                                VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                                if(review==null||!review.open())return;
                                RecitationJournal.Event selected=(RecitationJournal.Event)field(review,"selected");
                                MushafView view=(MushafView)field(review,"pageView");
                                if(selected!=null&&view!=null&&view.isPaintedFolio(selected.word.page)
                                        &&Integer.valueOf(selected.word.page).equals(field(review,"painted"))
                                        &&((View)field(review,"ack")).isEnabled()){
                                    ready[0]=true;
                                }
                            });
                            if(!ready[0])android.os.SystemClock.sleep(100);
                        }
                        assertTrue("Selected diagnostic must have its exact painted folio",ready[0]);
                        final boolean advance=k+1<count;
                        scenario.onActivity(a->{
                            VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                            RecitationJournal.Event selected=(RecitationJournal.Event)field(review,"selected");
                            assertTrue("No repeated or skipped diagnostic",visited.add(selected.id));
                            assertEquals(first,field(a,"page"));
                            assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                            assertEquals(100,field(field(review,"pageView"),"lastMask"));
                            assertFalse(((View)field(a,"readingAudioButton")).isShown());
                            if(advance)assertTrue(((Button)field(review,"nextButton")).performClick());
                        });
                    }
                    assertEquals(count,visited.size());
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("contextual-density-"+count+".png");
                    scenario.onActivity(a->{
                        VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                        review.close();
                        assertEquals(first,field(a,"page"));
                        assertTrue(((View)field(a,"mushaf")).isShown());
                        assertTrue(((View)field(a,"readingAudioButton")).isShown());
                        assertNull(field(review,"projectedPage"));
                        assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                    });
                }
                assertEquals(unchanged,raw.getString(RecitationJournalStore.KEY,null));
                assertEquals(acquired,new HifzPrefs(app).acquiredLineCountV6());
            }
        }finally{
            if(previous==null)raw.edit().remove(RecitationJournalStore.KEY).commit();
            else raw.edit().putString(RecitationJournalStore.KEY,previous).commit();
        }
    }

    /** Reproduce the final callback that previously emptied voiceWordBoxes.
     * Real reader/host/controller and canonical geometry; synthetic native events,
     * not an acoustic accuracy assertion. No microphone or private data required. */
    @Test public void finalNativeCoverageSurvivesStopAndCorrectionWithoutRevealingOmissions()throws Exception{
        if(!BuildConfig.AL_HEEKMA_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        applyContextualAuditProfile(app);
        VoiceCorrectionLevel previousLevel=VoiceCorrectionLevel.read(app);
        android.content.SharedPreferences raw=app.getSharedPreferences("quran_hifz_preview_v1",0);
        String previous=raw.getString(RecitationJournalStore.KEY,null);
        int credit=new HifzPrefs(app).acquiredLineCountV6();
        String take=UUID.randomUUID().toString(),session="native-final-retention|"+take;
        ActiveVoicePassage passage=ActiveVoicePassage.createAt(GeometryRepository.get(app),
            WordGeometryRepository.shared(app),Arrays.asList(new VerseRef(2,25),new VerseRef(2,26)),0);
        List<RecitationJournal.Word> words=passage.scope.words();
        RecitationJournal.Word first=words.get(0),omitted=words.get(1),third=words.get(2);
        int page=first.page;
        assertEquals(page,omitted.page);assertEquals(page,third.page);
        VoiceTakeStore store=new VoiceTakeStore(app);
        try{
            assertTrue(VoiceCorrectionLevel.ESSENTIAL.save(app));
            assertTrue(raw.edit().remove(RecitationJournalStore.KEY).commit());
            store.reserveFinalization(take);store.beginNative(take,session);store.ended(take);
            try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Final retention reader");
                scenario.onActivity(a->assertTrue(((View)field(a,"freeActiveMaskButton")).performClick()));
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Final retention masked reader");
                scenario.onActivity(a->{
                    try{
                        java.lang.reflect.Method ensure=StudyReaderActivity.class.getDeclaredMethod("ensureReadingVoiceController");
                        ensure.setAccessible(true);ensure.invoke(a);
                        ActiveVoiceController controller=(ActiveVoiceController)field(a,"readingVoice");
                        setField(a,"readingVoicePage",page);setField(a,"readingVoiceSession",session);
                        setField(a,"readingVoiceBoxes","");
                        setField(controller,"takeId",take);setField(controller,"passage",passage);
                        setField(controller,"tracker",new VoiceTrackerProjection(passage.scope));
                        setField(controller,"coverage",new VoiceObservationWindow(passage.scope));
                        setField(controller,"adapter",new TilawaEvidenceAdapter(session,take,"READING",
                            java.time.Instant.now(),words,Collections.emptyList()));
                        setField(controller,"nativeRecitation",new NativeRecitation(passage.scope,session,take,"READING"));
                        setField(controller,"tracking",true);
                        JSONObject one=coverageFixture(first,true,"correct");
                        JSONObject skip=coverageFixture(omitted,false,"normal");
                        JSONObject three=coverageFixture(third,true,"tashkeel").put("operation","replace")
                            .put("expectedSymbol","بَ").put("predictedSymbol","بِ");
                        JSONArray statuses=new JSONArray().put(one).put(skip).put(three);
                        controller.onEvent(new JSONObject().put("type","native_words").put("generation",0).put("words",statuses));
                        String expected=passage.scope.visibleBoxes(page,new HashSet<>(Arrays.asList(first,third))).toString();
                        assertEquals(expected,controller.visibleBoxes(page).toString());
                        assertEquals(expected,field(a,"readingVoiceBoxes"));
                        controller.onEvent(new JSONObject().put("type","native_final").put("generation",0).put("available",true));
                        controller.onEvent(new JSONObject().put("type","native_final").put("generation",0).put("words",statuses));
                        controller.onEvent(new JSONObject().put("type","native_diagnostic").put("generation",0)
                            .put("diagnostic",dashboardUnits(dashboardDiagnostic(third,"tashkeel",true)
                                .put("operation","replace"),"ب","َ",false,"ب","ِ",false)));
                        controller.onEvent(new JSONObject().put("type","native_diagnostic").put("generation",0)
                            .put("diagnostic",dashboardDiagnostic(first,"normal",true).put("operation","replace")));
                        controller.onFinished(new JSONArray());
                        assertFalse("Microphone stops",controller.tracking());
                        assertEquals("Final native coverage remains available",expected,controller.visibleBoxes(page).toString());
                        assertEquals("Host must not erase the read words at stop",expected,field(a,"readingVoiceBoxes"));
                        assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                        List<RecitationJournal.Event> reports=new RecitationJournalStore(app).events();
                        assertEquals("Both native signals remain stored",2,reports.size());
                        List<RecitationJournal.Event> actionable=VoiceQuickReview.pending(a,reports);
                        assertEquals("Only the identifiable vowel is actionable",1,actionable.size());
                        assertEquals(third,actionable.get(0).word);
                        a.onVoiceMarkerTap(actionable.get(0).id);
                        VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                        assertNotNull(review);assertTrue(review.open());
                        assertSame(field(a,"mushaf"),field(review,"pageView"));
                        assertEquals(expected,field(a,"readingVoiceBoxes"));
                        review.close();
                        assertEquals(expected,controller.visibleBoxes(page).toString());
                        assertEquals(expected,field(a,"readingVoiceBoxes"));
                        controller.cancel();
                        assertEquals(0,controller.visibleBoxes(page).length());
                    }catch(Exception invalid){throw new AssertionError(invalid);}
                });
            }
            assertEquals("No memorization credit from voice",credit,new HifzPrefs(app).acquiredLineCountV6());
        }finally{
            store.ended(take);store.releaseFinalization(take);store.delete(take);
            assertTrue(previousLevel.save(app));
            if(previous==null)raw.edit().remove(RecitationJournalStore.KEY).commit();
            else raw.edit().putString(RecitationJournalStore.KEY,previous).commit();
        }
    }

    private static JSONObject coverageFixture(RecitationJournal.Word word,boolean covered,String kind)throws Exception{
        return new JSONObject().put("kind",kind).put("event","completed").put("covered",covered)
            .put("correct","correct".equals(kind)).put("location",new JSONObject().put("surah",word.surah).put("ayah",word.ayah).put("word",word.index));
    }

    /** Render actual grouped markers, including an extreme mixed line, in the real reader. */
    @Test public void mixedFaultCountsPreserveTypesAndStayOutsideMushaf()throws Exception{
        if(!BuildConfig.AL_HEEKMA_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        applyContextualAuditProfile(app);
        for(int page:new int[]{14,15}){
            try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Mixed rail reader");
                scenario.onActivity(a->assertTrue(((View)field(a,"freeActiveMaskButton")).performClick()));
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Mixed rail masked reader");
                String prep="window.__mixedRailFixture=[];window.__mixedMask=document.querySelector('.masklayer').outerHTML;"
                    +"var cases=[['−','−','◌َ'],['مد','غ','غ'],['⇄','⇄','⇄','◌َ','◌ّ'],['◌ِ','◌ِ','◌ُ'],['−','+','⇄','◌َ','◌ّ','مد','غ','ق','خ','ج','↻','·']];"
                    +"var lines=pageGeo.lines.slice(0,5);lines.forEach(function(l,k){var b=pageWordBoxes.find(function(p){var cy=(p[1]+p[3])/2;return cy>=Number(l.top)&&cy<=Number(l.bottom);});"
                    +"if(!b)return;cases[k].forEach(function(symbol,i){__mixedRailFixture.push({id:'mixed-'+k+'-'+i,b:b,word:true,phonetic:true,omission:false,uncertain:false,selected:k===0&&i===0,symbol:symbol});});});";
                String query="(function(){var r=Array.from(document.querySelectorAll('#voice-anomaly-margin button')),q=document.querySelector('#mushaf svg').getBoundingClientRect(),f=document.getElementById('box').getBoundingClientRect();"
                    +"if(r.length!==5||window.__mixedRailFixture.length!==26)return 'group count';"
                    +"var labels=r.map(function(b){return b.textContent;});"
                    +"var expected=['2− 1◌َ','1مد 2غ','3⇄ 1◌َ 1◌ّ','2◌ِ 1◌ُ','1− 1+ 1⇄ 1◌َ 1◌ّ 1مد 1غ 1ق 1خ 1ج 1↻ 1·'];"
                    +"if(!expected.every(function(e,i){return labels[i]===e;}))return JSON.stringify(labels);"
                    +"if(!r.every(function(b){var a=b.getBoundingClientRect();return a.width>0&&a.height>0&&a.left>=f.left&&a.right<=f.right&&(a.right<=q.left||a.left>=q.right)&&['sidemarks','centermark','pagebadge','rubmark'].every(function(id){var d=document.getElementById(id);if(!d||!d.classList.contains('show'))return true;var t=d.getBoundingClientRect();return a.right<=t.left||a.left>=t.right||a.bottom<=t.top||a.top>=t.bottom;});}))return 'overlap';"
                    +"if(r.slice(0,4).some(function(b){return b.scrollWidth>b.clientWidth;}))return 'ordinary groups clipped';"
                    +"if(r.some(function(b,i){var a=b.getBoundingClientRect();return r.slice(i+1).some(function(c){var t=c.getBoundingClientRect();return a.left<t.right&&a.right>t.left&&a.top<t.bottom&&a.bottom>t.top;});}))return 'rail markers overlap';"
                    +"if(r.some(function(b){return Array.from(b.querySelectorAll('span')).some(function(g){var a=b.getBoundingClientRect(),t=g.getBoundingClientRect();return t.top<a.top-1||t.bottom>a.bottom+1;});}))return 'diacritic vertically clipped';"
                    +"if(!r.every(function(b){return b.scrollWidth<=b.clientWidth||(b.dataset.overflow==='true'&&getComputedStyle(b).overflowX==='auto');}))return 'clipped';"
                    +"if(r[4].scrollWidth>r[4].clientWidth){r[4].scrollLeft=r[4].scrollWidth;if(r[4].scrollLeft<=0)return 'not scrollable';r[4].scrollLeft=0;}"
                    +"return document.querySelector('.masklayer').outerHTML===window.__mixedMask?'OK':'mask changed';})()";
                java.util.concurrent.CountDownLatch installed=new java.util.concurrent.CountDownLatch(1);
                scenario.onActivity(a->{
                    MushafView v=(MushafView)field(a,"mushaf");
                    String script=VoiceQuickReview.heekmaMarkerScript(new JSONArray(),page,v.voiceMarkerGeneration(),true,"Voice")
                        .replace("})([],","})(window.__mixedRailFixture,");
                    v.evaluateJavascript(prep+script,ignored->installed.countDown());
                    assertEquals(100,field(v,"lastMask"));
                });
                assertTrue(installed.await(10,java.util.concurrent.TimeUnit.SECONDS));
                java.util.concurrent.atomic.AtomicReference<String> result=new java.util.concurrent.atomic.AtomicReference<>();
                for(int attempt=0;attempt<30;attempt++){
                    java.util.concurrent.CountDownLatch ready=new java.util.concurrent.CountDownLatch(1);
                    scenario.onActivity(a->((MushafView)field(a,"mushaf")).evaluateJavascript(query,value->{result.set(value);ready.countDown();}));
                    assertTrue(ready.await(10,java.util.concurrent.TimeUnit.SECONDS));
                    if("\"OK\"".equals(result.get()))break;
                    android.os.SystemClock.sleep(150);
                }
                assertEquals("Type-specific counts, accessible overflow, no overlap, unchanged mask","\"OK\"",result.get());
                // Capture after the same stable DOM check, not during the initial page repaint.
                // Reinstall the synthetic fixture if the reader's ordinary refresh cleared it.
                boolean captured=false;
                for(int attempt=0;attempt<5&&!captured;attempt++){
                    java.util.concurrent.CountDownLatch reapplied=new java.util.concurrent.CountDownLatch(1);
                    scenario.onActivity(a->{
                        MushafView v=(MushafView)field(a,"mushaf");
                        String script=VoiceQuickReview.heekmaMarkerScript(new JSONArray(),page,v.voiceMarkerGeneration(),true,"Voice")
                            .replace("})([],","})(window.__mixedRailFixture,");
                        v.evaluateJavascript(prep+script,ignored->reapplied.countDown());
                    });
                    assertTrue(reapplied.await(10,java.util.concurrent.TimeUnit.SECONDS));
                    android.os.SystemClock.sleep(250);
                    java.util.concurrent.CountDownLatch before=new java.util.concurrent.CountDownLatch(1);
                    scenario.onActivity(a->((MushafView)field(a,"mushaf")).evaluateJavascript(query,value->{result.set(value);before.countDown();}));
                    assertTrue(before.await(10,java.util.concurrent.TimeUnit.SECONDS));
                    if(!"\"OK\"".equals(result.get()))continue;
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("mixed-rail-page-"+page+".png");
                    java.util.concurrent.CountDownLatch after=new java.util.concurrent.CountDownLatch(1);
                    scenario.onActivity(a->((MushafView)field(a,"mushaf")).evaluateJavascript(query,value->{result.set(value);after.countDown();}));
                    assertTrue(after.await(10,java.util.concurrent.TimeUnit.SECONDS));
                    captured="\"OK\"".equals(result.get());
                }
                assertTrue("Screenshot must bracket an intact visible rail",captured);
            }
        }
    }

    /** Exercises the actual Hikma drawing path with synthetic diagnostic types, not acoustic scoring. */
    @Test public void patternedHighlightsKeepGlyphsMaskAndDiagnosticIdentity()throws Exception{
        if(!BuildConfig.AL_HEEKMA_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        applyContextualAuditProfile(app);
        int page=14;
        List<WordGeometryRepository.WordBox> geometry=WordGeometryRepository.shared(app).wordsForPage(page);
        List<RecitationJournal.Event> rows=new ArrayList<>();
        RecitationJournal.Category[] kinds={RecitationJournal.Category.OMITTED_WORD,
            RecitationJournal.Category.NATIVE_VOWEL,RecitationJournal.Category.WRONG_WORD,
            RecitationJournal.Category.OMITTED_WORD,RecitationJournal.Category.NATIVE_TAJWEED,
            RecitationJournal.Category.ADDED_WORD,RecitationJournal.Category.WRONG_WORD,
            RecitationJournal.Category.NATIVE_TAJWEED};
        int[] words={5,6,7,8,8,9,10,10};
        for(int i=0;i<kinds.length;i++){
            WordGeometryRepository.WordBox b=geometry.get(words[i]);
            RecitationJournal.Event event=RecitationJournal.Event.voice("pattern-"+i,"patterns","READING",
                java.time.Instant.now(),new RecitationJournal.Word(page,b.surah,b.ayah,b.word),kinds[i],i==2,false)
                .withVoiceEngine(RecitationJournal.HEEKMA_ENGINE).sessionOnlyVoice();
            if(i==1||i==4||i==5||i==7)event=event.withNativeDiagnostics(
                new JSONArray().put(new JSONObject().put("covered",true).put("kind",i==1?"tashkeel":(i==4||i==7)?"tajweed":"normal")).toString(),0);
            rows.add(event);
        }
        int credit=new HifzPrefs(app).acquiredLineCountV6();
        String before=app.getSharedPreferences("quran_hifz_preview_v1",0).getString(RecitationJournalStore.KEY,null);
        try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
            new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
            HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Pattern reader");
            scenario.onActivity(a->assertTrue(((View)field(a,"freeActiveMaskButton")).performClick()));
            HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Pattern masked reader");
            java.util.concurrent.atomic.AtomicReference<String> result=new java.util.concurrent.atomic.AtomicReference<>();
            scenario.onActivity(a->{
                MushafView v=(MushafView)field(a,"mushaf");
                assertEquals(100,field(v,"lastMask"));
                // Explicitly reveal the vowel word only; all other hidden words must remain paper.
                v.evaluateJavascript("HifzReader.setVoiceWordBoxes(["+geometry.get(6).boxJson()+"]);window.__beforePatternMask=document.querySelector('.masklayer').outerHTML",ignored->{});
                VoiceQuickReview.markers(v,page,rows,"pattern-1",true,Collections.emptyMap());
            });
            // A page load can settle a second layout pass on large/slow E-Ink profiles.
            // Keep the complete assertions, record each failing predicate instead of a generic false.
            final String query="(function(){var g=document.getElementById('voice-anomaly-highlights');if(!g)return 'overlay missing';"
                    +"var styles=Array.from(g.querySelectorAll('g[data-voice-style]')).map(function(x){return x.dataset.voiceStyle;}).sort().join(',');"
                    +"var checks=[styles==='memory,omission,omission,phonetic,uncertain'"
                    +",g.querySelectorAll('pattern').length===2"
                    +",document.body.hasAttribute('data-voice-clean')"
                    +",document.body.dataset.voiceRail==='left'"
                    +",document.querySelectorAll('#voice-anomaly-margin button[data-mixed=true]').length>0"
                    +",document.querySelectorAll('#voice-anomaly-margin button[data-selected=true]').length===1"
                    +",Array.from(document.querySelectorAll('#voice-anomaly-margin button[data-mixed=true]')).every(function(b){var c=getComputedStyle(b);return b.style.borderLeftWidth==='1px'&&c.borderLeftStyle==='solid'&&parseFloat(c.borderLeftWidth)*window.devicePixelRatio>=0.99;})"
                    +",document.querySelectorAll('#voice-anomaly-margin button').length>0"
                    +",Array.from(document.querySelectorAll('#voice-anomaly-margin button')).every(function(b){var q=document.querySelector('#mushaf svg').getBoundingClientRect(),r=b.getBoundingClientRect();return r.width>0&&r.height>0&&r.right<=q.left&&['sidemarks','centermark','pagebadge','rubmark'].every(function(id){var e=document.getElementById(id);if(!e||!e.classList.contains('show'))return true;var t=e.getBoundingClientRect();return r.right<=t.left||r.left>=t.right||r.bottom<=t.top||r.top>=t.bottom;});})"
                    +",Array.from(document.querySelectorAll('.ayahPolygon.selected:not(.audio)')).every(function(p){return Number(getComputedStyle(p).fillOpacity)===0;})"
                    +",g.querySelectorAll('g[data-voice-selected=true][data-voice-style=phonetic]').length===1"
                    +",Array.from(g.querySelectorAll('g[data-voice-style=omission] rect')).length>=2"
                    +",Array.from(g.querySelectorAll('g[data-voice-style=omission] rect')).every(function(x){return x.getAttribute('fill')==='var(--sheet)'&&x.getAttribute('stroke')==='none'&&getComputedStyle(x).fillOpacity==='1';})"
                    +",Array.from(g.querySelectorAll('g[data-voice-style]:not([data-voice-style=omission]) rect')).every(function(x){return x.getAttribute('height')==='10'&&x.getAttribute('stroke')==='none'&&Number(getComputedStyle(x).fillOpacity)<=1;})"
                    +",Array.from(g.querySelectorAll('g[data-voice-style=memory] rect')).every(function(x){return Number(x.getAttribute('fill-opacity'))<=0.18;})"
                    +",g.querySelectorAll('g[data-voice-style=memory] rect').length===1"
                    +",g.querySelectorAll('g[data-voice-style=phonetic][data-voice-visible=true]').length===1"
                    +",Array.from(g.querySelectorAll('g[data-voice-style]:not([data-voice-style=omission])[data-voice-visible=false]')).length>=1"
                    +",Array.from(g.querySelectorAll('g[data-voice-style]:not([data-voice-style=omission])[data-voice-visible=false]')).every(function(x){return getComputedStyle(x).visibility==='hidden';})"
                    +",Array.from(g.querySelectorAll('g[data-voice-style=phonetic][data-voice-visible=true]')).every(function(x){return getComputedStyle(x).visibility==='visible';})"
                    +",document.querySelectorAll('#voice-word-hit-targets > rect').length===5"
                    +",document.querySelector('.masklayer').outerHTML===window.__beforePatternMask];return checks.every(Boolean)?'OK':JSON.stringify({styles:styles,dpr:window.devicePixelRatio,borders:Array.from(document.querySelectorAll('#voice-anomaly-margin button[data-mixed=true]')).map(function(b){var c=getComputedStyle(b);return [b.style.borderLeftWidth,c.borderLeftWidth,c.borderLeftStyle];}),failed:checks.map(function(c,i){return c?-1:i;}).filter(function(i){return i>=0;})});})()";
            for(int attempt=0;attempt<20;attempt++){
                java.util.concurrent.CountDownLatch ready=new java.util.concurrent.CountDownLatch(1);
                scenario.onActivity(a->((MushafView)field(a,"mushaf")).evaluateJavascript(query,v0->{result.set(v0);ready.countDown();}));
                assertTrue(ready.await(10,java.util.concurrent.TimeUnit.SECONDS));
                if("\"OK\"".equals(result.get()))break;
                android.os.SystemClock.sleep(150);
            }
            HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("patterned-masked-diagnostics.png");
            assertEquals("Paper omissions, memory priority, uniform bands, no insertion highlight, intact mask and exterior rail","\"OK\"",result.get());
            java.util.concurrent.CountDownLatch clearLatch=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.atomic.AtomicReference<String> cleared=new java.util.concurrent.atomic.AtomicReference<>();
            scenario.onActivity(a->{
                MushafView v=(MushafView)field(a,"mushaf");
                VoiceQuickReview.markers(v,page,Collections.emptyList(),null,true,Collections.emptyMap());
                v.evaluateJavascript("(function(){return !document.getElementById('voice-anomaly-highlights')"
                    +"&&!document.getElementById('haafidh-voice-hatch')&&!document.getElementById('haafidh-voice-dots')"
                    +"&&!document.getElementById('heekma-audio-exclusion')"
                    +"&&document.querySelector('.masklayer').outerHTML===window.__beforePatternMask;})()",
                    v0->{cleared.set(v0);clearLatch.countDown();});
                assertEquals(100,field(v,"lastMask"));
            });
            assertTrue(clearLatch.await(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals("true",cleared.get());

            // Isolated native category fixtures on separate physical QCF lines, so a mixed
            // counter cannot hide the actual category symbol. Not an acoustic precision test.
            JSONArray symbols=new JSONArray();
            String[] rules={"Madd","Ghunnah","Qalqalah","Ikhfaa","Shadda"};
            String[] expected={"مد","غ","ق","خ","◌ّ"};
            for(int i=0;i<rules.length;i++){
                JSONObject diagnostic=new JSONObject().put("kind","tajweed").put("refRules",
                    new JSONArray().put(new JSONObject().put("nameEn",rules[i])));
                String symbol=NativeDiagnosticPedagogy.marker(diagnostic);
                assertEquals(expected[i],symbol);symbols.put(symbol);
            }
            for(String operation:new String[]{"delete","insert","replace"}){
                symbols.put(NativeDiagnosticPedagogy.marker(new JSONObject().put("kind","normal").put("operation",operation)));
            }
            symbols.put(NativeDiagnosticPedagogy.marker(new JSONObject().put("kind","tashkeel")));
            symbols.put(NativeDiagnosticPedagogy.marker(new JSONObject().put("kind","normal").put("isWordRepeat",true)));
            final java.util.concurrent.CountDownLatch symbolLatch=new java.util.concurrent.CountDownLatch(1);
            final java.util.concurrent.atomic.AtomicReference<String> symbolResult=new java.util.concurrent.atomic.AtomicReference<>();
            scenario.onActivity(a->{
                MushafView v=(MushafView)field(a,"mushaf");
                String prep="window.__isolatedSymbols="+symbols+";window.__fixtureRows=[];"
                    +"pageGeo.lines.forEach(function(l){if(__fixtureRows.length>=__isolatedSymbols.length)return;"
                    +"var b=pageWordBoxes.find(function(p){var cy=(p[1]+p[3])/2;return cy>=Number(l.top)&&cy<=Number(l.bottom);});"
                    +"if(!b)return;var i=__fixtureRows.length;__fixtureRows.push({id:'isolated-'+i,b:b,word:true,phonetic:i<5||i===8,omission:i===5,uncertain:false,selected:i===0,symbol:__isolatedSymbols[i]});});";
                String script=VoiceQuickReview.heekmaMarkerScript(new JSONArray(),page,v.voiceMarkerGeneration(),true,"Voice")
                    .replace("})([],","})(window.__fixtureRows,");
                v.evaluateJavascript(prep+script,ignored->{});
                v.evaluateJavascript("(function(){var labels=Array.from(document.querySelectorAll('#voice-anomaly-margin button')).map(function(b){return b.textContent;});return __fixtureRows.length===__isolatedSymbols.length&&labels.length===__isolatedSymbols.length&&__isolatedSymbols.every(function(s){return labels.includes(s);});})()",
                    value->{symbolResult.set(value);symbolLatch.countDown();});
            });
            assertTrue(symbolLatch.await(10,java.util.concurrent.TimeUnit.SECONDS));
            HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("isolated-native-category-rail.png");
            assertEquals("Every native category has an actual visible rail symbol on its own line","true",symbolResult.get());
            // Use the same locale context as the real correction activity; reject language fallback.
            String[] madd={"Madd : prolongation du son","Madd: sound prolongation","Madd : guddal baad bi"};
            String[] ghunnah={"Ghunnah : nasalisation","Ghunnah: nasalisation","Ghunnah : baad bu jaar ci bakkan"};
            String[] labels={"fr","en","wo"};
            for(int language=0;language<labels.length;language++){
                Context local=HaafidhActivity.localizedContext(app,language);
                assertEquals(labels[language],local.getResources().getConfiguration().getLocales().get(0).getLanguage());
                assertEquals(madd[language],local.getString(R.string.voice_ped_madd));
                assertEquals(ghunnah[language],local.getString(R.string.voice_ped_ghunnah));
                assertFalse(local.getString(R.string.voice_ped_lengths,4,2).isEmpty());
                assertFalse(local.getString(R.string.voice_hikma_expected).isEmpty());
                assertFalse(local.getString(R.string.voice_hikma_detected).isEmpty());
            }
        }
        assertEquals(credit,new HifzPrefs(app).acquiredLineCountV6());
        assertEquals(before,app.getSharedPreferences("quran_hifz_preview_v1",0).getString(RecitationJournalStore.KEY,null));
    }

    /** Persistent reports exercise the same correction screen as a learner. Synthetic native
     * diagnostic fixtures demonstrate UI, not detection accuracy. Capture only while the actual
     * correction panel is open, and assert the rail both before and after the screenshot. */
    @Test public void visibleNativeCategoryRailAndLocalizedCorrection()throws Exception{
        if(!BuildConfig.AL_HEEKMA_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        applyContextualAuditProfile(app);
        int page=14;
        int oldLanguage=HaafidhActivity.languageIndex(app);
        VoiceCorrectionLevel oldLevel=VoiceCorrectionLevel.read(app);
        assertTrue(VoiceCorrectionLevel.FULL.save(app));
        android.content.SharedPreferences raw=app.getSharedPreferences("quran_hifz_preview_v1",0);
        String previous=raw.getString(RecitationJournalStore.KEY,null);
        GeometryRepository geometry=GeometryRepository.get(app);
        List<WordGeometryRepository.WordBox> words=WordGeometryRepository.shared(app).wordsForPage(page);
        List<WordGeometryRepository.WordBox> separated=new ArrayList<>();
        for(GeometryRepository.LineMeta line:geometry.linesForExactIds(geometry.lineIdsOnPage(page))){
            for(WordGeometryRepository.WordBox b:words){
                double cy=(b.y0+b.y1)/2;
                if(cy>=line.top&&cy<=line.bottom){separated.add(b);break;}
            }
        }
        String[] rules={"Madd","Ghunnah","Qalqalah","Ikhfaa","Shadda"};
        String[] expected={"مد","غ","ق","خ","◌ّ","−","+","⇄","◌َ","↻","◌ِ","◌ُ","◌ْ","◌?"};
        assertTrue(separated.size()>=expected.length);
        // These are intentionally incomplete raw fixtures, not confirmed acoustic faults.
        String[] rawLabels=Arrays.stream(expected).map(symbol->symbol.endsWith("?")?symbol:symbol+"?").toArray(String[]::new);
        String[] languages={"fr","en","wo"};
        String[] madd={"Madd : prolongation du son","Madd: sound prolongation","Madd : guddal baad bi"};
        String session="reading|"+HifzClock.today()+"|"+page;
        try{
            for(int language=0;language<3;language++){
                final int locale=language;
                assertTrue(HaafidhActivity.setLanguage(app,language));
                assertTrue(raw.edit().remove(RecitationJournalStore.KEY).commit());
                List<RecitationJournal.Event> events=new ArrayList<>();
                for(int i=0;i<expected.length;i++){
                    WordGeometryRepository.WordBox b=separated.get(i);
                    JSONObject diagnostic=new JSONObject().put("covered",true);
                    RecitationJournal.Category category;
                    if(i<5){
                        category=RecitationJournal.Category.NATIVE_TAJWEED;
                        diagnostic.put("kind","tajweed").put("refRules",new JSONArray().put(new JSONObject().put("nameEn",rules[i])));
                        if(i==0)diagnostic.put("expectedLen",4).put("predictedLen",2);
                        if(i==1)diagnostic.put("expectedSymbol","نّ").put("predictedSymbol","ن")
                            .put("expectedUnit",new JSONObject().put("letter","ن").put("shadda",true))
                            .put("detectedUnit",new JSONObject().put("letter","ن"));
                    }else if(i==8||i>=10){
                        category=RecitationJournal.Category.NATIVE_VOWEL;diagnostic.put("kind","tashkeel");
                        diagnostic.put("operation","replace")
                            .put("expectedUnit",new JSONObject().put("letter","ب").put("haraka",i==8?"َ":i==10?"ِ":i==11?"ُ":i==12?"ْ":""))
                            .put("detectedUnit",new JSONObject().put("letter","ب").put("haraka","ِ"));
                    }else{
                        category=RecitationJournal.Category.NATIVE_PRONUNCIATION;
                        diagnostic.put("kind","normal").put("operation",i==5?"delete":i==6?"insert":"replace");
                        if(i==9)diagnostic.put("isWordRepeat",true);
                        if(i==7)diagnostic.put("expectedUnit",new JSONObject().put("letter","ي").put("haraka","َ"))
                            .put("detectedUnit",new JSONObject().put("letter","ت").put("haraka","َ"));
                    }
                    assertEquals(expected[i],NativeDiagnosticPedagogy.marker(diagnostic));
                    events.add(RecitationJournal.Event.voice("visible-category-"+i,session,"READING",
                        java.time.Instant.now().minusSeconds(10).plusMillis(i),
                        new RecitationJournal.Word(page,b.surah,b.ayah,b.word),category,false,false)
                        .withVoiceEngine(RecitationJournal.HEEKMA_ENGINE).sessionOnlyVoice()
                        .withNativeDiagnostics(new JSONArray().put(diagnostic).toString(),0));
                }
                assertTrue(new RecitationJournalStore(app).append(events));
                try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                    new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Actual category reader");
                    scenario.onActivity(a->assertTrue(((View)field(a,"freeActiveMaskButton")).performClick()));
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Actual masked category reader");
                    scenario.onActivity(a->{
                        assertEquals(Integer.toString(events.size()),((Button)field(a,"readingReport")).getText().toString());
                        a.onVoiceMarkerTap(events.get(0).id);
                    });
                    String query="(function(){var r=document.querySelectorAll('#voice-anomaly-margin button');"
                        +"var labels=Array.from(r).map(function(b){return b.textContent;});"
                        +"return labels.length==="+expected.length+"&&"+new JSONArray(Arrays.asList(rawLabels))+".every(function(s){return labels.includes(s);})"
                        +"&&Array.from(r).every(function(b){var t=b.getBoundingClientRect();return t.width>0&&t.height>0&&getComputedStyle(b).visibility==='visible'&&b.scrollWidth<=b.clientWidth;})"
                        +"&&Array.from(r).filter(function(b){return /◌[َُِّْ]/.test(b.textContent);}).every(function(b){var g=b.querySelector('span');if(!g)return false;var a=b.getBoundingClientRect(),t=g.getBoundingClientRect();return parseFloat(getComputedStyle(g).fontSize)>=15&&t.height<=a.height&&t.top>=a.top-1&&t.bottom<=a.bottom+1;})"
                        +"&&Array.from(r).every(function(b,i){var a=b.getBoundingClientRect();return Array.from(r).slice(i+1).every(function(c){var t=c.getBoundingClientRect();return a.right<=t.left||a.left>=t.right||a.bottom<=t.top||a.top>=t.bottom;});});})()";
                    for(int pass=0;pass<2;pass++){
                        java.util.concurrent.atomic.AtomicReference<String> result=new java.util.concurrent.atomic.AtomicReference<>();
                        for(int attempt=0;attempt<60;attempt++){
                            java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
                            scenario.onActivity(a->{
                                VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                                if(review==null||!review.open()||!Integer.valueOf(page).equals(field(review,"painted"))){latch.countDown();return;}
                                assertTrue(((android.widget.TextView)field(review,"nativeDetail")).getText().toString().contains(madd[locale]));
                                ((MushafView)field(review,"pageView")).evaluateJavascript(query,v->{result.set(v);latch.countDown();});
                            });
                            assertTrue(latch.await(10,java.util.concurrent.TimeUnit.SECONDS));
                            if("true".equals(result.get()))break;
                            android.os.SystemClock.sleep(200);
                        }
                        assertEquals("Persistent category rail visible before/after screenshot","true",result.get());
                        if(pass==0){
                            android.os.SystemClock.sleep(1000);
                            HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("actual-correction-symbols-"+languages[language]+".png");
                        }
                    }
                    // Explicitly select each requested diagnostic through the real WebView rail.
                    // These are synthetic presentation fixtures, never acoustic qualification.
                    int[] cases={0,1,8,7};
                    int[] labels={R.string.voice_ped_madd,R.string.voice_ped_ghunnah,
                        R.string.voice_hikma_vowel_replace,R.string.voice_hikma_sound_replace};
                    String[] files={"madd","ghunnah","vowel","consonant"};
                    String[] expectedUnits={"","نّ","بَ","يَ"};
                    String[] detectedUnits={"","ن","بِ","تَ"};
                    for(int k=0;k<cases.length;k++){
                        final int index=k, eventIndex=cases[k];
                        if(k!=0){
                            java.util.concurrent.CountDownLatch clicked=new java.util.concurrent.CountDownLatch(1);
                            java.util.concurrent.atomic.AtomicReference<String> clickResult=new java.util.concurrent.atomic.AtomicReference<>();
                            String click="(function(){var b=Array.from(document.querySelectorAll('#voice-anomaly-margin button')).find(function(x){return x.textContent==="+JSONObject.quote(rawLabels[eventIndex])+";});if(!b)return false;b.click();return true;})()";
                            scenario.onActivity(a->{
                                VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                                ((MushafView)field(review,"pageView")).evaluateJavascript(click,v->{clickResult.set(v);clicked.countDown();});
                            });
                            assertTrue(clicked.await(10,java.util.concurrent.TimeUnit.SECONDS));
                            assertEquals("Actual rail selection","true",clickResult.get());
                        }
                        boolean[] selectedReady={false};
                        for(int attempt=0;attempt<80&&!selectedReady[0];attempt++){
                            scenario.onActivity(a->{
                                VoiceQuickReview review=(VoiceQuickReview)field(a,"readingQuickReview");
                                RecitationJournal.Event selected=(RecitationJournal.Event)field(review,"selected");
                                if(selected==null||!selected.id.equals(events.get(eventIndex).id)||!Integer.valueOf(page).equals(field(review,"painted")))return;
                                TextView detail=(TextView)field(review,"nativeDetail");
                                assertTrue(detail.isShown());
                                assertTrue(detail.getText().toString().contains(a.getString(labels[index])));
                                assertTrue("Raw diagnostic must be labelled uncertain",detail.getText().toString().contains(a.getString(R.string.voice_uncertain)));
                                if(index!=0){
                                    TextView expectedView=(TextView)field(review,"expectedUnit"), detectedView=(TextView)field(review,"detectedUnit");
                                    assertTrue(expectedView.isShown());assertTrue(detectedView.isShown());
                                    assertEquals(expectedUnits[index],expectedView.getText().toString());
                                    assertEquals(detectedUnits[index],detectedView.getText().toString());
                                }
                                selectedReady[0]=true;
                            });
                            if(!selectedReady[0])android.os.SystemClock.sleep(150);
                        }
                        assertTrue("Selected diagnostic "+files[k],selectedReady[0]);
                        android.os.SystemClock.sleep(500);
                        HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("actual-correction-"+files[k]+"-"+languages[language]+".png");
                    }
                }
            }
        }finally{
            assertTrue(oldLevel.save(app));
            HaafidhActivity.setLanguage(app,oldLanguage);
            if(previous==null)raw.edit().remove(RecitationJournalStore.KEY).commit();
            else raw.edit().putString(RecitationJournalStore.KEY,previous).commit();
        }
    }

    @Test public void directMaskedReaderCounterAndCorrectionPreserveOriginalMask()throws Exception{
        if(BuildConfig.PHONETIC_ENABLED)return;
        Context app=ApplicationProvider.getApplicationContext();
        applyContextualAuditProfile(app);
        InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
            app.getPackageName(),android.Manifest.permission.RECORD_AUDIO);
        int folio=14;String session="reading|"+HifzClock.today()+"|"+folio;
        RecitationJournalStore journal=new RecitationJournalStore(app);
        android.content.SharedPreferences raw=app.getSharedPreferences("quran_hifz_preview_v1",0);
        String previous=raw.getString(RecitationJournalStore.KEY,null);
        VoiceCorrectionLevel oldLevel=VoiceCorrectionLevel.read(app);
        assertTrue(VoiceCorrectionLevel.FULL.save(app));
        try{
            assertTrue(raw.edit().remove(RecitationJournalStore.KEY).commit());
            List<WordGeometryRepository.WordBox> boxes=WordGeometryRepository.shared(app).wordsForPage(folio);
            WordGeometryRepository.WordBox b=boxes.get(5),c=BuildConfig.AL_HEEKMA_ENABLED?b:boxes.get(15);
            java.time.Instant now=java.time.Instant.now().minusSeconds(1);
            RecitationJournal.Event one=RecitationJournal.Event.voice("direct-review-ui-1",session,"READING",now,
                new RecitationJournal.Word(folio,b.surah,b.ayah,b.word),RecitationJournal.Category.OMITTED_WORD,false,false).sessionOnlyVoice();
            if(BuildConfig.AL_HEEKMA_ENABLED){
                JSONObject deletion=dashboardDiagnostic(one.word,"normal",false).put("operation","delete");
                deletion.put("liveVerdict",new JSONObject().put("event","completed").put("covered",false)
                    .put("location",deletion.getJSONObject("location")).put("kind","normal").put("operation","delete"));
                one=one.withVoiceEngine(RecitationJournal.HEEKMA_ENGINE).withNativeDiagnostics(new JSONArray().put(deletion).toString(),0);
            }
            final RecitationJournal.Event confirmed=one;
            RecitationJournal.Event two=RecitationJournal.Event.voice("direct-review-ui-2",session,"READING",now,
                new RecitationJournal.Word(folio,c.surah,c.ayah,c.word),RecitationJournal.Category.WRONG_WORD,true,false).sessionOnlyVoice();
            assertTrue(journal.append(Arrays.asList(one,two)));
            try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,folio))){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Reader before correction");
                scenario.onActivity(reader->assertTrue(((View)field(reader,"freeActiveMaskButton")).performClick()));
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Original masked page");
                scenario.onActivity(reader->{
                    Button count=(Button)field(reader,"readingReport");
                    assertEquals(BuildConfig.AL_HEEKMA_ENABLED?"2":"1! / 1?",count.getText().toString());
                    if(BuildConfig.AL_HEEKMA_ENABLED)reader.onVoiceMarkerTap(confirmed.id);
                    else assertTrue(count.performClick());
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    assertNotNull(review);assertTrue(review.open());
                    if(Ui.windowWidthDp(reader)>=600&&Ui.windowHeightDp(reader)>=600&&HaafidhActivity.appliedDisplayProfile(reader)!=HaafidhActivity.DisplayProfile.SMARTPHONE)
                        assertTrue("Wide BOOX/tablet correction must be lateral",Boolean.TRUE.equals(field(review,"sidePanel")));
                    assertEquals(100,field(field(reader,"mushaf"),"lastMask"));
                });
                boolean[] ready={false};
                for(int i=0;i<100&&!ready[0];i++){
                    scenario.onActivity(reader->{VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        ready[0]=Integer.valueOf(folio).equals(field(review,"painted"))&&((View)field(review,"ack")).isEnabled();});
                    if(!ready[0])android.os.SystemClock.sleep(150);
                }
                assertTrue("Correction must actually paint the page",ready[0]);
                java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.atomic.AtomicReference<String> highlights=new java.util.concurrent.atomic.AtomicReference<>();
                scenario.onActivity(reader->{
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    String query=BuildConfig.AL_HEEKMA_ENABLED
                        ? "(function(){var q=document.querySelector('#mushaf svg').getBoundingClientRect();"
                            +"return document.querySelectorAll('#voice-anomaly-highlights > g[data-voice-style=omission]').length===1"
                            +"&&Array.from(document.querySelectorAll('#voice-anomaly-margin button')).every(function(b){"
                            +"var x=b.getBoundingClientRect();return x.right<=q.left||x.left>=q.right;});})()"
                        : "document.querySelectorAll('#voice-anomaly-highlights > *').length";
                    ((MushafView)field(review,"pageView")).evaluateJavascript(query,v->{highlights.set(v);latch.countDown();});
                });
                assertTrue(latch.await(10,java.util.concurrent.TimeUnit.SECONDS));assertEquals(BuildConfig.AL_HEEKMA_ENABLED?"true":"2",highlights.get());
                if(BuildConfig.AL_HEEKMA_ENABLED){
                    android.os.SystemClock.sleep(4100);
                    scenario.onActivity(reader->{
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    assertSame("Correction uses the live Mushaf",field(reader,"mushaf"),field(review,"pageView"));
                    assertEquals("Correction preserves the masked source",100,field(field(reader,"mushaf"),"lastMask"));
                    assertFalse("Final panel disables new main capture",((View)field(reader,"readingMic")).isEnabled());
                    assertFalse("Final panel has no duplicate main microphone",((View)field(reader,"readingMic")).isShown());
                    assertFalse("Only correction Hussary control is visible",((View)field(reader,"readingAudioButton")).isShown());
                    assertFalse("Mask cannot be toggled behind the correction",((View)field(reader,"freeActiveMaskButton")).isShown());
                    assertTrue("Main clipboard remains available past the auto-hide delay",((View)field(reader,"readingReport")).isShown());
                    });
                }
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("direct-masked-reader-review.png");
                if(BuildConfig.AL_HEEKMA_ENABLED){
                    int[] originalSize=new int[2];
                    scenario.onActivity(reader->{
                        VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        View page=(View)field(review,"pageView");
                        int width=page.getWidth(),height=page.getHeight();
                        assertTrue(width>0&&height>0);
                        originalSize[0]=width;originalSize[1]=height;
                        assertTrue(((View)field(reader,"readingReport")).performClick());
                        assertNotNull("Index must be inline",field(review,"inlineIndex"));
                        assertNull("No modal correction index",field(review,"index"));
                        assertEquals(width,page.getWidth());assertEquals(height,page.getHeight());
                        if(!Boolean.TRUE.equals(field(review,"inlineRail")))
                            assertFalse(((View)field(review,"listenButton")).isEnabled());
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("heekma-inline-correction-index.png");
                    scenario.onActivity(reader->{
                        VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        View page=(View)field(review,"pageView");
                        // Assert after the index has actually been laid out, before closing it.
                        assertEquals("Index must not remeasure the Mushaf",originalSize[0],page.getWidth());
                        assertEquals("Index must not remeasure the Mushaf",originalSize[1],page.getHeight());
                        View panel=(View)field(review,"inlineIndex");
                        assertNotNull(panel);
                        assertTrue("Index has a visible scrollable body",panel.isShown()&&panel.getHeight()>0);
                        assertTrue(((View)field(review,"title")).performClick());
                        assertNull(field(review,"inlineIndex"));
                        assertTrue(((View)field(review,"listenButton")).isEnabled());
                    });
                }
                scenario.onActivity(reader->{
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    Button play=(Button)field(review,"listenButton");
                    assertTrue(play.performClick());
                    HifzAudioDialog audio=(HifzAudioDialog)field(review,"audio");
                    assertNotNull(audio);
                    assertNull("No second audio toolbar",field(audio,"host"));
                    assertSame(play,field(audio,"playPause"));
                });
                boolean[] audible={false};
                for(int i=0;i<80&&!audible[0];i++){
                    scenario.onActivity(reader->{
                        VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        HifzAudioDialog audio=(HifzAudioDialog)field(review,"audio");
                        android.media.MediaPlayer player=(android.media.MediaPlayer)field(audio,"player");
                        audible[0]=player!=null&&!(Boolean)field(audio,"preparing")&&player.isPlaying();
                    });
                    if(!audible[0])android.os.SystemClock.sleep(50);
                }
                assertTrue("Single correction button must start Hussary",audible[0]);
                if(BuildConfig.AL_HEEKMA_ENABLED){
                    java.util.concurrent.CountDownLatch audioLatch=new java.util.concurrent.CountDownLatch(1);
                    java.util.concurrent.atomic.AtomicReference<String> audioLayers=new java.util.concurrent.atomic.AtomicReference<>();
                    scenario.onActivity(reader->{
                        VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        ((MushafView)field(review,"pageView")).evaluateJavascript(
                            "JSON.stringify([!!document.getElementById('heekma-audio-exclusion'),document.querySelectorAll('#heekma-audio-exclusion rect[fill=black]').length,document.querySelectorAll('.ayahPolygon.audio').length>0])",
                            v->{audioLayers.set(v);audioLatch.countDown();});
                    });
                    assertTrue(audioLatch.await(10,java.util.concurrent.TimeUnit.SECONDS));
                    JSONArray layers=new JSONArray(new JSONTokener(audioLayers.get()).nextValue().toString());
                    assertTrue(layers.getBoolean(0));assertEquals(1,layers.getInt(1));assertTrue(layers.getBoolean(2));
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("heekma-correction-audio-priority.png");
                }
                String beforeReread=raw.getString(RecitationJournalStore.KEY,null);
                final String[] attempt={null};
                scenario.onActivity(reader->{
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    Button mic=(Button)field(review,"rereadButton");
                    assertTrue(mic.isEnabled());assertTrue(mic.performClick());
                    OfflineTilawa runtime=(OfflineTilawa)field(review,"reread");
                    assertNotNull(runtime);assertTrue(runtime.captureRequested());
                    assertTrue((Boolean)field(runtime,"ephemeralCorrection"));
                    attempt[0]=(String)field(runtime,"takeId");
                    assertNull("Hussary must stop before microphone opens",field(review,"audio"));
                    assertFalse(((Button)field(review,"ack")).isEnabled());
                });
                boolean[] micReady={false};
                long deadline=android.os.SystemClock.elapsedRealtime()+105000L;
                while(!micReady[0]&&android.os.SystemClock.elapsedRealtime()<deadline){
                    scenario.onActivity(reader->{
                        VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        OfflineTilawa runtime=(OfflineTilawa)field(review,"reread");
                        assertNotNull("Correction microphone must remain active",runtime);
                        micReady[0]=runtime.microphoneAcknowledged();
                    });
                    if(!micReady[0])android.os.SystemClock.sleep(100);
                }
                assertTrue("Official correction engine and real microphone must both start",micReady[0]);
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("heekma-correction-microphone-active.png");
                scenario.onActivity(reader->{
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    assertTrue(((Button)field(review,"rereadButton")).performClick());
                });
                boolean[] drained={false};
                deadline=android.os.SystemClock.elapsedRealtime()+45000L;
                while(!drained[0]&&android.os.SystemClock.elapsedRealtime()<deadline){
                    scenario.onActivity(reader->{
                        VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        drained[0]=field(review,"reread")==null&&((Button)field(review,"ack")).isEnabled();
                    });
                    if(!drained[0])android.os.SystemClock.sleep(100);
                }
                assertTrue("Correction capture must drain and restore explicit acknowledgement",drained[0]);
                assertEquals("Reread must not alter journal",beforeReread,raw.getString(RecitationJournalStore.KEY,null));
                assertNotNull(attempt[0]);
                assertFalse("No correction recording on disk",new File(new File(app.getNoBackupFilesDir(),"haafidh-voice-v1"),attempt[0]).exists());
                scenario.onActivity(reader->{
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    Button ack=(Button)field(review,"ack");
                    assertTrue(ack.performClick());
                    assertEquals(BuildConfig.AL_HEEKMA_ENABLED?"1":"1?",((Button)field(reader,"readingReport")).getText().toString());
                    if(BuildConfig.AL_HEEKMA_ENABLED){
                        assertEquals(RecitationJournal.Verdict.ACKNOWLEDGED,journal.snapshot(java.time.Instant.now()).verdicts.get(confirmed.id));
                        assertEquals(RecitationJournal.Verdict.UNCERTAIN,journal.snapshot(java.time.Instant.now()).verdicts.get(two.id));
                        assertEquals(two.id,((RecitationJournal.Event)field(review,"selected")).id);
                    }
                });
                if(BuildConfig.AL_HEEKMA_ENABLED){
                    scenario.recreate();
                    boolean[] restored={false};
                    for(int i=0;i<100&&!restored[0];i++){
                        scenario.onActivity(reader->{
                            VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                            restored[0]=review!=null&&review.open()&&((View)field(review,"ack")).isEnabled();
                            if(restored[0]){
                                assertEquals(two.id,((RecitationJournal.Event)field(review,"selected")).id);
                                assertNull(field(review,"reread"));
                                assertNull(field(review,"audio"));
                            }
                        });
                        if(!restored[0])android.os.SystemClock.sleep(100);
                    }
                    assertTrue("The unacknowledged diagnostic must survive recreation",restored[0]);
                }
                scenario.onActivity(reader->{
                    VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                    Button ack=(Button)field(review,"ack");
                    assertTrue(ack.performClick());
                    if(BuildConfig.AL_HEEKMA_ENABLED){
                        assertTrue("Zero report stays open until explicit close",review.open());
                        assertEquals(folio,field(review,"painted"));
                        assertNull(field(review,"selected"));
                        String zero=reader.getResources().getQuantityString(R.plurals.voice_hikma_report_count,0,0);
                        assertTrue(((TextView)field(review,"title")).getText().toString().endsWith(zero));
                        for(String control:new String[]{"listenButton","rereadButton","ack","nextButton"})
                            assertFalse(((View)field(review,control)).isEnabled());
                    }else{
                        assertFalse(review.open());
                        assertEquals(View.GONE,((View)field(reader,"readingReport")).getVisibility());
                    }
                    assertEquals(100,field(field(reader,"mushaf"),"lastMask"));
                });
                if(BuildConfig.AL_HEEKMA_ENABLED){
                    RecitationJournal.Snapshot settled=journal.snapshot(java.time.Instant.now());
                    assertEquals(2,settled.reports.stream().filter(e->e.session.equals(session))
                        .filter(e->settled.verdicts.get(e.id)==RecitationJournal.Verdict.ACKNOWLEDGED).count());
                    assertTrue(settled.assistance.isEmpty());
                    assertTrue(settled.reports.stream().filter(e->e.session.equals(session))
                        .noneMatch(e->settled.confirmedAt.containsKey(e.id)));
                    String encoded=RecitationJournalStore.encode(journal.events());
                    assertEquals(encoded,RecitationJournalStore.encode(RecitationJournalStore.decode(encoded)));
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("heekma-correction-zero.png");
                    scenario.onActivity(reader->{
                        VoiceQuickReview review=(VoiceQuickReview)field(reader,"readingQuickReview");
                        review.close();
                        assertFalse(review.open());
                        assertTrue("Closing restores main audio",((View)field(reader,"readingAudioButton")).isShown());
                        assertTrue("Closing restores main mask mode",((View)field(reader,"freeActiveMaskButton")).isShown());
                        assertTrue("Closing restores main microphone",((View)field(reader,"readingMic")).isShown());
                        Button report=(Button)field(reader,"readingReport");
                        assertEquals(View.VISIBLE,report.getVisibility());
                        assertEquals("0",report.getText().toString());
                        assertEquals(100,field(field(reader,"mushaf"),"lastMask"));
                        assertTrue(report.performClick());
                        assertTrue(review.open());
                        review.onError(reader.getString(R.string.voice_error));
                        assertNull("The contextual error must not mount a replacement page",field(review,"pageError"));
                        assertSame("The reader stays in place after a correction error",field(reader,"mushaf"),field(review,"pageView"));
                        assertFalse(((View)field(review,"listenButton")).isEnabled());
                        reader.onBackPressed();
                        assertFalse(review.open());
                        assertEquals(100,field(field(reader,"mushaf"),"lastMask"));
                        assertTrue(report.performClick());
                        assertTrue(review.open());
                        review.close();
                    });
                }
                assertTrue(journal.snapshot(java.time.Instant.now()).assistance.isEmpty());
            }
        }finally{
            assertTrue(oldLevel.save(app));
            android.content.SharedPreferences.Editor e=raw.edit();
            if(previous==null)e.remove(RecitationJournalStore.KEY);else e.putString(RecitationJournalStore.KEY,previous);
            assertTrue(e.commit());
        }
    }

    private static void assertReadingBar(StudyReaderActivity activity,String... expected){
        List<Button> visible=new ArrayList<>();
        collectShownButtons((View)field(activity,"readerActions"),visible);
        assertEquals("Unexpected visible commands in Lecture",expected.length,visible.size());
        for(int i=0;i<expected.length;i++){
            assertSame("Command "+i,field(activity,expected[i]),visible.get(i));
            assertNotNull("Real compound drawable missing",visible.get(i).getCompoundDrawables()[0]);
        }
    }
    private static void collectShownButtons(View view,List<Button> out){
        if(view.getVisibility()!=View.VISIBLE)return;
        if(view instanceof Button){out.add((Button)view);return;}
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)collectShownButtons(group.getChildAt(i),out);
        }
    }

    /** Actual computed styles on the displayed QCF polygons while playback is running. */
    private static void assertAudioShading(ActivityScenario<StudyReaderActivity> scenario,VerseRef verse)throws Exception{
        java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<String> result=new java.util.concurrent.atomic.AtomicReference<>();
        String expected=JSONObject.quote(verse.toString());
        scenario.onActivity(a->((MushafView)field(a,"mushaf")).evaluateJavascript(
            "(function(){var p=Array.from(document.querySelectorAll('.ayahPolygon.audio'));"+
            "return p.length>0&&p.every(function(v){var s=getComputedStyle(v);"+
            "return v.dataset.verse==="+expected+"&&s.stroke==='none'&&Number(s.fillOpacity)>=0.10&&Number(s.fillOpacity)<=0.18;});})()",
            value->{result.set(value);latch.countDown();}));
        assertTrue(latch.await(10,java.util.concurrent.TimeUnit.SECONDS));
        assertEquals("Only the playing verse must be softly shaded without a border","true",result.get());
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

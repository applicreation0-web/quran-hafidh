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

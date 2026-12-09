package com.quransafeguard.hifz.preview;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.json.JSONObject;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public final class PhoneticBatchInstrumentedTest {
    @Test public void realOfflinePublicRecitationThroughSeparateProcess()throws Exception{
        JSONObject control=analyse("002110.wav");
        assertFalse("Correct reference produced a supported substitution",containsTargetFamily(control,false));
        JSONObject edited=analyse("002110-substitution.wav");
        assertTrue("Expected substitution not localized at 2:110 word 16",containsTargetFamily(edited,true));
    }

    @Test public void expandedDiagnosticCorpus()throws Exception{
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        org.json.JSONArray cases;
        try(InputStream in=instrument.getContext().getAssets().open("diagnostic-manifest.json")){
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)bytes.write(buffer,0,n);
            cases=new org.json.JSONArray(bytes.toString("UTF-8"));
        }
        assertEquals(22,cases.length());
        int letterExact=0,letterFalse=0,vowelExact=0,vowelFalse=0;
        for(int i=0;i<cases.length();i++){
            JSONObject row=cases.getJSONObject(i);
            int ayah=row.getInt("ayah"),word=row.getInt("word");
            int page=GeometryRepository.get(instrument.getTargetContext()).pageForVerse(new com.quransafeguard.hifz.core.VerseRef(2,ayah));
            JSONObject result=analyse(row.getString("asset"),page,new int[]{2,ayah});
            boolean letter="lettre".equals(row.getString("kind")),edited=row.getBoolean("edited");
            boolean alert=false,exact=false;
            org.json.JSONArray errors=result.getJSONArray("errors");
            for(int j=0;j<errors.length();j++){
                JSONObject e=errors.getJSONObject(j);
                String x=e.optString("expected"),y=e.optString("predicted");
                boolean family=(x.equals("تَ")&&y.equals("يَ"))||(x.equals("يَ")&&y.equals("تَ"))
                    ||(x.equals("ت")&&y.equals("ي"))||(x.equals("ي")&&y.equals("ت"));
                boolean selected=letter?"normal".equals(e.optString("type"))&&"replace".equals(e.optString("operation"))&&family:"tashkeel".equals(e.optString("type"));
                if(selected){alert=true;if(e.optInt("surah")==2&&e.optInt("ayah")==ayah&&e.optInt("word")==word)exact=true;}
            }
            if(letter){if(edited&&exact)letterExact++;if(!edited&&alert)letterFalse++;}
            else{if(edited&&exact)vowelExact++;if(!edited&&alert)vowelFalse++;}
            android.util.Log.i("HaafidhPublicQA","CASE "+row.getString("asset")+" exact="+exact+" alert="+alert+" raw="+errors);
        }
        android.util.Log.i("HaafidhPublicQA","SCORE letters="+letterExact+"/5 controls="+letterFalse+"/5 vowels="+vowelExact+"/6 controls="+vowelFalse+"/6");
        // Diagnostic comparison, not a general category authorization.
        assertEquals("Historical letter localisation regression",5,letterExact);
        assertEquals("Letter controls false alerts",0,letterFalse);
        // Keep the old host benchmark visible, not a release assertion for a disabled category.
        // Android previously measured 3/6 exact, 1/6 false alert; never call it qualified.
        boolean historicalVowelBenchmark=vowelExact>=4&&vowelFalse<=1;
        android.util.Log.i("HaafidhPublicQA","VOWEL_BENCHMARK "+(historicalVowelBenchmark?"MET_HOST_BASELINE":"BELOW_HOST_BASELINE")+"; product category DISABLED_PENDING_QUALIFICATION");
        assertFalse("Unqualified phonetic category must stay disabled",PhoneticReviewActivity.ENABLE_UNQUALIFIED_CATEGORIES);
    }

    @Test public void sealedMultipageTakeWithCanonicalOwnership()throws Exception{
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        Context app=instrument.getTargetContext();
        WordGeometryRepository geometry=WordGeometryRepository.shared(app);
        org.json.JSONArray rows=new org.json.JSONArray();
        java.util.Set<Integer> pages=new java.util.TreeSet<>();
        for(int page=16;page<=19;page++)for(WordGeometryRepository.WordBox word:geometry.wordsForPage(page)){
            if(word.surah==2&&word.ayah>=110&&word.ayah<=113){
                pages.add(page);
                rows.put(new org.json.JSONArray().put(page).put(2).put(word.ayah).put(word.word));
            }
        }
        assertTrue("Fixture must genuinely cross a canonical folio",pages.size()>1);
        int first=pages.iterator().next();
        PhoneticTakeReference reference=PhoneticTakeReference.decode(new JSONObject().put("version",2).put("page",first).put("words",rows));
        assertTrue(reference.matchesGeometry(geometry));
        assertEquals(pages,reference.pages);
        assertEquals(4,reference.verses().size());
        assertEquals(17,reference.resolve(2,110,16).page);
        VoiceTakeStore store=new VoiceTakeStore(app);
        for(String asset:new String[]{"multipage-control.wav","multipage-edited.wav"}){
            String id=java.util.UUID.randomUUID().toString();
            File assembled=null;
            try{
                store.reserveFinalization(id);
                try(VoicePcmSegments pcm=store.begin(id,"public-qa-multipage");
                    InputStream in=instrument.getContext().getAssets().open(asset)){
                    byte[] header=new byte[44];new java.io.DataInputStream(in).readFully(header);
                    byte[] b=new byte[64000];int n;
                    // Fill aligned PCM frames; the input is a canonical WAV from the fixture generator.
                    java.io.DataInputStream pcmInput=new java.io.DataInputStream(in);
                    while((n=pcmInput.read(b))!=-1){
                        if(n%2!=0){int extra=pcmInput.read();if(extra<0)throw new IOException("unaligned fixture");b[n++]=(byte)extra;}
                        pcm.append(java.util.Arrays.copyOf(b,n));
                    }
                }finally{store.ended(id);}
                store.finalized(id,java.util.Collections.emptyList(),true,true,pages);
                store.savePhoneticReference(id,reference);
                store.releaseFinalization(id);
                PhoneticTakeReference restored=store.phoneticReference(id);
                assertNotNull(restored);assertEquals(reference.words,restored.words);
                File[] segments=store.sealedPhoneticSegments(id);
                assertTrue(segments.length>1);
                assembled=com.quransafeguard.phonetic.SealedPageWav.assemble(app.getCacheDir(),segments);
                JSONObject result=analyseWav(assembled,first,new int[]{2,110,2,111,2,112,2,113});
                boolean edited=asset.contains("edited");
                android.util.Log.i("HaafidhPublicQA","MULTIPAGE "+asset+" pages="+pages+" segments="+segments.length+" elapsedMs="+result.getLong("elapsedMs")+" raw="+result.getJSONArray("errors"));
                if(edited)assertTrue("Multipage substitution not localized",containsTargetFamily(result,true));
                else assertFalse("Multipage correct control substitution",containsTargetFamily(result,false));
                java.util.SortedMap<Integer,java.util.SortedMap<Integer,String>> grouped=
                    PhoneticReviewActivity.qualifiedRows(app,restored,result.getJSONArray("errors"));
                assertEquals(pages,grouped.keySet());
                if(edited)assertTrue("Qualified signal belongs to page 17",
                    grouped.get(17).containsKey(restored.words.indexOf(restored.resolve(2,110,16))));
                // Inject an impossible reference and an unqualified category;
                // neither may create a row on a different or unevaluated folio.
                org.json.JSONArray extra=new org.json.JSONArray().put(new JSONObject()
                    .put("type","normal").put("operation","replace").put("expected","ت").put("predicted","ي")
                    .put("surah",2).put("ayah",114).put("word",1))
                    .put(new JSONObject().put("type","normal").put("operation","replace")
                    .put("expected","َ").put("predicted","ِ").put("surah",2).put("ayah",110).put("word",16));
                for(java.util.Map<Integer,String> rowsOnPage:PhoneticReviewActivity.qualifiedRows(app,restored,extra).values())
                    assertTrue("Reject out-of-scope or unqualified rows",rowsOnPage.isEmpty());
            }finally{
                store.releaseFinalization(id);store.ended(id);
                if(assembled!=null)assembled.delete();
                store.delete(id);
            }
        }
    }

    @Test public void partialTakeWithOneCompletedVerseCanBeAnalysedWithoutClaimingWholePassage()throws Exception{
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        Context app=instrument.getTargetContext();
        WordGeometryRepository geometry=WordGeometryRepository.shared(app);
        java.util.Map<Integer,java.util.List<WordGeometryRepository.WordBox>> pages=new java.util.TreeMap<>();
        java.util.List<String> keys=new java.util.ArrayList<>();
        for(int p=16;p<=19;p++){
            java.util.List<WordGeometryRepository.WordBox> words=geometry.wordsForPage(p);
            pages.put(p,words);
            for(WordGeometryRepository.WordBox w:words)if(w.surah==2&&w.ayah>=110&&w.ayah<=111)keys.add(w.key);
        }
        VoiceWordScope scope=VoiceWordScope.freeze(pages,keys);
        VoiceObservationWindow coverage=new VoiceObservationWindow(scope);
        RecitationJournal.Word first=scope.words().get(0),last=null;
        for(RecitationJournal.Word w:scope.words())if(w.ayah==110)last=w;
        assertNotNull(last);
        JSONObject start=new JSONObject().put("surah",2).put("ayah",110).put("word",first.index);
        JSONObject end=new JSONObject().put("surah",2).put("ayah",110).put("word",last.index);
        coverage.accept(new JSONObject().put("type","position").put("state","locked").put("observed",
            new org.json.JSONArray().put(new JSONObject().put("word",end).put("span",
                new JSONObject().put("start",start).put("end",end)))));
        assertFalse(coverage.complete());
        PhoneticTakeReference reference=PhoneticTakeReference.fromObservedPrefix(scope,coverage);
        assertNotNull(reference);assertTrue(reference.matchesGeometry(geometry));
        assertEquals(1,reference.verses().size());assertNull(reference.resolve(2,111,1));
        VoiceTakeStore store=new VoiceTakeStore(app);
        String id=java.util.UUID.randomUUID().toString();File assembled=null;
        try{
            store.reserveFinalization(id);
            try(VoicePcmSegments pcm=store.begin(id,"public-partial-qa");
                DataInputStream in=new DataInputStream(instrument.getContext().getAssets().open("002110-substitution.wav"))){
                byte[] header=new byte[44];in.readFully(header);byte[] buffer=new byte[64000];int n;
                while((n=in.read(buffer))!=-1){
                    if(n%2!=0){int extra=in.read();if(extra<0)throw new IOException("unaligned fixture");buffer[n++]=(byte)extra;}
                    pcm.append(java.util.Arrays.copyOf(buffer,n));
                }
            }finally{store.ended(id);}
            store.finalized(id,java.util.Collections.emptyList(),true,false,coverage.observedPages());
            store.savePhoneticReference(id,reference);store.releaseFinalization(id);
            assertNotNull(store.phoneticReference(id));
            assertFalse(store.forSession("public-partial-qa").get(0).complete);
            assembled=com.quransafeguard.phonetic.SealedPageWav.assemble(app.getCacheDir(),store.sealedPhoneticSegments(id));
            JSONObject result=analyseWav(assembled,reference.page,new int[]{2,110});
            assertTrue("Partial recording substitution must be located",containsTargetFamily(result,true));
        }finally{store.releaseFinalization(id);store.ended(id);if(assembled!=null)assembled.delete();store.delete(id);}
    }

    @Test public void newLiveCaptureRevokesBatchWithoutLateCallback()throws Exception{
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        Context app=instrument.getTargetContext();
        File wav=File.createTempFile("public-phonetic-cancel-",".wav",app.getCacheDir());
        Object review=new Object(),capture=new Object();
        java.util.concurrent.atomic.AtomicInteger callbacks=new java.util.concurrent.atomic.AtomicInteger();
        CountDownLatch revoked=new CountDownLatch(1);
        PhoneticBatchClient client=new PhoneticBatchClient(app);
        try{
            try(InputStream in=instrument.getContext().getAssets().open("multipage-control.wav");FileOutputStream out=new FileOutputStream(wav)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
            }
            instrument.runOnMainSync(()->{
                assertTrue(PhoneticCapturePriority.PROCESS.openReview(review,()->{client.cancel();revoked.countDown();}));
                client.analyse(wav,17,new int[]{2,110,2,111,2,112,2,113},new PhoneticBatchClient.Callback(){
                    public void success(JSONObject r){callbacks.incrementAndGet();}
                    public void unavailable(String code){callbacks.incrementAndGet();}
                });
                // A live start must revoke the review synchronously, before any new UI update.
                PhoneticCapturePriority.PROCESS.captureStarting(capture);
                assertFalse(PhoneticCapturePriority.PROCESS.ownsReview(review));
                assertFalse(PhoneticCapturePriority.PROCESS.openReview(new Object(),()->{}));
            });
            assertTrue(revoked.await(1,TimeUnit.SECONDS));
            Thread.sleep(1500);
            assertEquals("Cancelled worker must not publish stale results",0,callbacks.get());
            instrument.runOnMainSync(()->PhoneticCapturePriority.PROCESS.captureEnded(capture));
            // Verify that a fresh analysis is usable after the cancelled attempt.
            assertTrue(analyse("002110.wav").getBoolean("hasMatch"));
            android.util.Log.i("HaafidhPublicQA","PASS cancellation / fresh worker / no stale callback");
        }finally{
            instrument.runOnMainSync(()->{
                client.close();PhoneticCapturePriority.PROCESS.closeReview(review);
                PhoneticCapturePriority.PROCESS.captureEnded(capture);
            });
            wav.delete();
        }
    }

    @Test public void durableCheckpointAndInterruptedPcmRemainRecoverable()throws Exception{
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        Context app=instrument.getTargetContext();
        WordGeometryRepository geometry=WordGeometryRepository.shared(app);
        java.util.Map<Integer,java.util.List<WordGeometryRepository.WordBox>> pages=new java.util.TreeMap<>();
        java.util.List<String> keys=new java.util.ArrayList<>();
        for(int page=17;page<=18;page++){
            java.util.List<WordGeometryRepository.WordBox> words=geometry.wordsForPage(page);
            pages.put(page,words);
            for(WordGeometryRepository.WordBox box:words)
                if(box.surah==2&&box.ayah>=110&&box.ayah<=113)keys.add(box.key);
        }
        VoiceWordScope scope=VoiceWordScope.freeze(pages,keys);
        java.util.List<RecitationJournal.Word> revealed=new java.util.ArrayList<>();
        for(int i=0;i<scope.words().size();i+=3)revealed.add(scope.words().get(i));
        VoicePauseCheckpoint checkpoint=VoicePauseCheckpoint.capture(scope,revealed,scope.words().get(1));
        assertTrue(checkpoint.matchesGeometry(geometry));
        String id=java.util.UUID.randomUUID().toString();
        VoiceTakeStore store=new VoiceTakeStore(app);
        try{
            store.reserveFinalization(id);
            byte[] pcm=new byte[VoicePcmSegments.BYTES_PER_SECOND];
            for(int i=0;i<pcm.length;i++)pcm[i]=(byte)(i%251);
            try(VoicePcmSegments writer=store.begin(id,"public-qa-checkpoint")){
                writer.append(pcm);writer.checkpoint();
                store.savePauseCheckpoint(id,checkpoint);
                assertNull("Live take must not be offered for recovery",store.pauseCheckpoint(id));
            }finally{store.ended(id);store.releaseFinalization(id);}
            VoiceTakeStore reopened=new VoiceTakeStore(app);
            VoicePauseCheckpoint recovered=reopened.pauseCheckpoint(id);
            assertNotNull(recovered);assertEquals(revealed,recovered.revealed);
            assertEquals(scope.words().get(1),recovered.last);assertNotEquals(recovered.revealed.get(recovered.revealed.size()-1),recovered.last);assertTrue(recovered.matchesGeometry(geometry));
            java.util.List<VoiceTakeStore.Take> takes=reopened.forSession("public-qa-checkpoint");
            VoiceTakeStore.Take take=takes.stream().filter(v->v.id.equals(id)).findFirst().orElseThrow(AssertionError::new);
            assertFalse(take.evaluated);assertFalse(take.complete);
            assertNull(reopened.phoneticReference(id));
            File[] audio=reopened.playable(id);
            assertEquals(1,audio.length);
            try(java.io.DataInputStream in=new java.io.DataInputStream(new FileInputStream(audio[0]))){
                byte[] header=new byte[44],replay=new byte[pcm.length];
                in.readFully(header);in.readFully(replay);
                assertArrayEquals(pcm,replay);assertEquals(-1,in.read());
            }
            // A later fully withdrawn projection must not resurrect the older words.
            reopened.savePauseCheckpoint(id,VoicePauseCheckpoint.capture(scope,java.util.Collections.emptyList()));
            VoicePauseCheckpoint empty=new VoiceTakeStore(app).pauseCheckpoint(id);
            assertNotNull(empty);assertTrue(empty.revealed.isEmpty());assertNull(empty.last);
            android.util.Log.i("HaafidhPublicQA","PASS durable checkpoint / exact PCM / withdrawal / no evaluation");
        }finally{store.ended(id);store.releaseFinalization(id);store.delete(id);}
    }

    private static boolean containsTargetFamily(JSONObject result,boolean exact)throws Exception{
        org.json.JSONArray errors=result.getJSONArray("errors");
        for(int i=0;i<errors.length();i++){
            JSONObject e=errors.getJSONObject(i);
            if(!"normal".equals(e.optString("type"))||!"replace".equals(e.optString("operation")))continue;
            String expected=e.optString("expected"),predicted=e.optString("predicted");
            boolean family=(expected.equals("تَ")&&predicted.equals("يَ"))||(expected.equals("يَ")&&predicted.equals("تَ"))
                ||(expected.equals("ت")&&predicted.equals("ي"))||(expected.equals("ي")&&predicted.equals("ت"));
            if(family&&(!exact||(e.optInt("surah")==2&&e.optInt("ayah")==110&&e.optInt("word")==16)))return true;
        }
        return false;
    }

    private JSONObject analyse(String asset)throws Exception{return analyse(asset,17,new int[]{2,110});}
    private JSONObject analyse(String asset,int page,int[] verses)throws Exception{
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        Context app=instrument.getTargetContext();
        File wav=File.createTempFile("public-phonetic-",".wav",app.getCacheDir());
        try{
            try(InputStream in=instrument.getContext().getAssets().open(asset);FileOutputStream out=new FileOutputStream(wav)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
            }
            return analyseWav(wav,page,verses);
        }finally{assertTrue(wav.delete());}
    }
    private JSONObject analyseWav(File wav,int page,int[] verses)throws Exception{
            android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
            Context app=instrument.getTargetContext();
            CountDownLatch done=new CountDownLatch(1);
            AtomicReference<JSONObject> result=new AtomicReference<>();
            AtomicReference<String> error=new AtomicReference<>();
            AtomicReference<PhoneticBatchClient> owner=new AtomicReference<>();
            instrument.runOnMainSync(()->{
                PhoneticBatchClient c=new PhoneticBatchClient(app);owner.set(c);
                c.analyse(wav,page,verses,new PhoneticBatchClient.Callback(){
                    public void success(JSONObject r){result.set(r);done.countDown();}
                    public void unavailable(String code){error.set(code);done.countDown();}
                });
            });
            try{
                assertTrue("Worker deadline",done.await(190,TimeUnit.SECONDS));
                assertNull(error.get(),error.get());
                JSONObject actual=result.get();assertNotNull(actual);
                assertEquals(page,actual.getInt("page"));
                assertTrue("Official engine failed to recognize public reference",actual.getBoolean("hasMatch"));
                assertNotNull(actual.getJSONArray("errors"));
                assertTrue(actual.getLong("elapsedMs")>=0);
                // A result is not a learning receipt or a phonetic category qualification.
                android.util.Log.i("HaafidhPublicQA","PHONETIC_ANDROID_REAL page="+page+" elapsedMs="+actual.getLong("elapsedMs"));
                return actual;
            }finally{instrument.runOnMainSync(()->owner.get().close());}
    }
}

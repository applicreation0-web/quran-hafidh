package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Event;

/** Private audio inventory, separate from portable Hifz backups.
 * Keep the actual capture even if Android destroys the process before Checker finishes.
 */
final class VoiceTakeStore {
    private static final Object LOCK=new Object();
    private static final Set<String> LIVE=new HashSet<>();
    private static final Set<String> FINALIZING=new HashSet<>();
    private static boolean protectedTake(String id){return LIVE.contains(id)||FINALIZING.contains(id);}

    // Reserve on the UI thread before the recording worker starts; release only
    // after Checker finalization or explicit cancellation, not when PCM ends.
    void reserveFinalization(String id){synchronized(LOCK){FINALIZING.add(id);}}
    void releaseFinalization(String id){synchronized(LOCK){FINALIZING.remove(id);retryNativeAudioCleanup(id);}}
    private static final long MIN_FREE_BYTES=16L*1024*1024;
    private final File root;
    VoiceTakeStore(Context context){
        root=new File(context.getNoBackupFilesDir(),"haafidh-voice-v1");
        if(BuildConfig.AL_HEEKMA_ENABLED)synchronized(LOCK){
            File[] dirs=root.listFiles(File::isDirectory);
            if(dirs!=null)for(File dir:dirs)retryNativeAudioCleanup(dir.getName());
        }
    }

    static final class Take {
        final String id,session;
        final long started;
        final boolean evaluated,complete,finalized;
        final Set<String> reports;
        final Set<Integer> observedPages;
        Take(String id,String session,long started,boolean evaluated,boolean complete,Set<String> reports,Set<Integer> observedPages){
            this(id,session,started,evaluated,complete,reports,observedPages,evaluated||complete);
        }
        Take(String id,String session,long started,boolean evaluated,boolean complete,Set<String> reports,
             Set<Integer> observedPages,boolean finalized){
            this.id=id;this.session=session;this.started=started;this.evaluated=evaluated;this.complete=complete;
            this.finalized=finalized;
            this.reports=Collections.unmodifiableSet(new HashSet<>(reports));
            this.observedPages=Collections.unmodifiableSet(new TreeSet<>(observedPages));
        }
    }
    private File directory(String id){
        if(id==null||!id.matches("[a-f0-9-]{36}")||!UUID.fromString(id).toString().equals(id))
            throw new IllegalArgumentException("Invalid recording ID");
        return new File(root,id);
    }
    private AtomicFile metadata(File dir){return new AtomicFile(new File(dir,"take.json"));}

    VoicePcmSegments begin(String id,String session)throws Exception{
        synchronized(LOCK){
            File dir=directory(id);
            if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Audio root");
            pruneEmptyTakes();
            requireFreeSpace(root.getUsableSpace());
            if(!dir.mkdir())throw new IOException("Recording already exists");
            write(dir,new Take(id,session,System.currentTimeMillis(),false,false,Collections.emptySet(),Collections.emptySet()));
            VoicePcmSegments writer=new VoicePcmSegments(dir);
            LIVE.add(id);
            return writer;
        }
    }

    /** Native live recognition does not expose a recording file. Preserve
     * session metadata without opening a second recorder or inventing audio. */
    void beginNative(String id,String session)throws Exception{
        synchronized(LOCK){
            File dir=directory(id);
            if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Voice root");
            if(!dir.mkdir())throw new IOException("Take already exists");
            write(dir,new Take(id,session,System.currentTimeMillis(),false,false,Collections.emptySet(),Collections.emptySet()));
            if(!new File(dir,"native-session").createNewFile())throw new IOException("Native marker");
            LIVE.add(id);
        }
    }
    private static boolean hasNativeSession(File dir){return new File(dir,"native-session").isFile();}

    void ended(String id){
        synchronized(LOCK){LIVE.remove(id);retryNativeAudioCleanup(id);}
    }

    /** Only finalized checker results are marked evaluated. Failed/partial takes remain playable. */
    void finalized(String id,List<Event> reports,boolean evaluated,boolean complete,Set<Integer> observedPages)throws Exception{
        synchronized(LOCK){
            File dir=directory(id);
            Take old=read(dir);
            Set<String> ids=new HashSet<>();
            for(Event e:reports)ids.add(e.id);
            write(dir,new Take(id,old.session,old.started,evaluated,complete,ids,observedPages,true));
        }
    }

    void saveUnlocatedDiagnostics(String id,JSONArray diagnostics)throws Exception{
        if(diagnostics.length()==0)return;
        synchronized(LOCK){
            File dir=directory(id);
            AtomicFile file=new AtomicFile(new File(dir,"native-unlocated.json"));
            FileOutputStream out=file.startWrite();
            try{out.write(diagnostics.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}
            catch(Exception failed){file.failWrite(out);throw failed;}
        }
    }

    static final class UnlocatedDiagnostic {
        final String take;
        final String id;
        final JSONObject detail;

        UnlocatedDiagnostic(String take,String id,JSONObject detail){
            this.take=take;
            this.id=id;
            this.detail=detail;
        }
    }

    List<UnlocatedDiagnostic> unlocatedDiagnostics(String session){
        List<UnlocatedDiagnostic> result=new ArrayList<>();
        if(session==null)return result;
        synchronized(LOCK){
            for(Take take:forSession(session)){
                File dir=directory(take.id);
                File source=new File(dir,"native-unlocated.json");
                if(!take.evaluated||!source.isFile())continue;
                try{
                    JSONArray diagnostics=new JSONArray(new String(new AtomicFile(source).readFully(),StandardCharsets.UTF_8));
                    JSONObject decisions=readUnlocatedDecisions(dir);
                    Set<String> seen=new HashSet<>();
                    for(int i=0;i<diagnostics.length();i++){
                        JSONObject detail=diagnostics.getJSONObject(i);
                        String id=NativeRecitation.diagnosticIdentity(detail);
                        if(seen.add(id)&&!decisions.has(id))result.add(new UnlocatedDiagnostic(take.id,id,detail));
                    }
                }catch(Exception invalid){
                    android.util.Log.w("HaafidhVoice","Unlocated diagnostics unavailable",invalid);
                }
            }
        }
        return result;
    }

    private static AtomicFile unlocatedDecisions(File dir){
        return new AtomicFile(new File(dir,"native-unlocated-decisions.json"));
    }

    private static JSONObject readUnlocatedDecisions(File dir)throws Exception{
        try{
            return new JSONObject(new String(unlocatedDecisions(dir).readFully(),StandardCharsets.UTF_8));
        }catch(FileNotFoundException absent){
            return new JSONObject();
        }
    }

    void acknowledgeUnlocated(String session,UnlocatedDiagnostic signal)throws Exception{
        synchronized(LOCK){
            File dir=directory(signal.take);
            Take take=read(dir);
            if(!take.evaluated||!take.session.equals(session))
                throw new IOException("Unlocated diagnostic outside evaluated session");
            JSONObject decisions=readUnlocatedDecisions(dir);
            if(decisions.has(signal.id))return;
            decisions.put(signal.id,new JSONObject().put("verdict","ACKNOWLEDGED")
                .put("at",java.time.Instant.now().toString()));
            AtomicFile file=unlocatedDecisions(dir);
            FileOutputStream out=file.startWrite();
            try{out.write(decisions.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}
            catch(Exception failed){file.failWrite(out);throw failed;}
        }
    }

    /** Only called after the microphone has stopped and preceding frames have drained.
     * A checkpoint is separate from final verdicts, and is never a portable Hifz credit.
     */
    void savePauseCheckpoint(String id,VoicePauseCheckpoint checkpoint)throws Exception{
        synchronized(LOCK){
            File dir=directory(id);Take t=read(dir);
            if(t.evaluated||(!hasPcm(dir)&&!hasNativeSession(dir))||checkpoint==null)return; // Empty is valid: invalidate any withdrawn earlier words.
            AtomicFile file=new AtomicFile(new File(dir,"pause-checkpoint.json"));
            FileOutputStream out=file.startWrite();
            try{out.write(checkpoint.encode().toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}
            catch(Exception failed){file.failWrite(out);throw failed;}
        }
    }
    VoicePauseCheckpoint pauseCheckpoint(String id){
        synchronized(LOCK){
            if(protectedTake(id))return null;
            try{
                File dir=directory(id);Take t=read(dir);
                if(t.evaluated||(!hasPcm(dir)&&!hasNativeSession(dir)))return null;
                File source=new File(dir,"pause-checkpoint.json");
                if(!source.isFile()||source.length()>2*1024*1024)return null;
                return VoicePauseCheckpoint.decode(new JSONObject(
                    new String(new AtomicFile(source).readFully(),StandardCharsets.UTF_8)));
            }catch(Exception invalid){return null;}
        }
    }

    // Metadata is local to the take. It is optional and cannot change Tilawa's
    // verdict, Hifz preferences, acquisition engine or the portable JSON.
    void savePhoneticReference(String id,PhoneticTakeReference reference)throws Exception{
        if(reference==null)return;
        synchronized(LOCK){
            File dir=directory(id);
            Take t=read(dir);
            if(!t.evaluated||!t.observedPages.containsAll(reference.pages)||(t.complete&&!t.observedPages.equals(reference.pages)))return;
            AtomicFile file=new AtomicFile(new File(dir,"phonetic-reference.json"));
            FileOutputStream out=file.startWrite();
            try{out.write(reference.encode().toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}
            catch(Exception failed){file.failWrite(out);throw failed;}
        }
    }
    PhoneticTakeReference phoneticReference(String id){
        synchronized(LOCK){
            if(protectedTake(id))return null;
            try{
                File dir=directory(id);Take t=read(dir);
                if(!t.evaluated||t.observedPages.isEmpty()||!hasPcm(dir))return null;
                File source=new File(dir,"phonetic-reference.json");
                if(!source.isFile()||source.length()>128*1024)return null;
                PhoneticTakeReference r=PhoneticTakeReference.decode(new JSONObject(
                    new String(new AtomicFile(source).readFully(),StandardCharsets.UTF_8)));
                return t.observedPages.containsAll(r.pages)&&(!t.complete||t.observedPages.equals(r.pages))?r:null;
            }catch(Exception invalid){return null;}
        }
    }

    /** A null session explicitly requests the local recording inventory. */
    List<Take> forSession(String session){
        synchronized(LOCK){
            File[] dirs=root.listFiles(File::isDirectory);
            List<Take> out=new ArrayList<>();
            if(dirs!=null)for(File dir:dirs){
                try{
                    Take t=read(dir);
                    if((session==null||t.session.equals(session))&&!protectedTake(t.id)&&(hasPcm(dir)||hasNativeSession(dir)))out.add(t);
                }catch(Exception malformed){ /* keep original bytes; never delete silently */ }
            }
            out.sort(Comparator.comparingLong((Take t)->t.started).reversed());
            return out;
        }
    }

    /** A zero-count report is meaningful only when a native take was evaluated.
     * This uses metadata, not the existence of a playable recording. */
    boolean hasEvaluatedNativeReview(String session){
        Take latest=latestFinalizedNativeReview(session);
        return latest!=null&&latest.evaluated;
    }

    Take latestFinalizedNativeReview(String session){
        if(session==null)return null;
        synchronized(LOCK){
            for(Take t:forSession(session))
                if(t.finalized&&hasNativeSession(directory(t.id)))return t;
            return null;
        }
    }

    /** Do not resurrect an old interruption after a later recording was made.
     * Match the exact session and page; confirmation is always required by the caller. */
    int recoveryIndex(String session,int folio,List<com.quransafeguard.hifz.core.VerseRef> route,
            WordGeometryRepository geometry){
        VoicePauseCheckpoint saved=recoveryCheckpoint(session,folio,route,geometry);
        return saved==null?-1:saved.resumeIndex(route,folio);
    }
    VoicePauseCheckpoint recoveryCheckpoint(String session,int folio,List<com.quransafeguard.hifz.core.VerseRef> route,
            WordGeometryRepository geometry){
        if(session==null)return null;
        synchronized(LOCK){
            List<Take> recent=forSession(session);
            if(recent.isEmpty())return null;
            Take newest=recent.get(0);
            if(newest.finalized)return null;
            VoicePauseCheckpoint saved=pauseCheckpoint(newest.id);
            if(saved==null||!saved.matchesGeometry(geometry)||saved.resumeIndex(route,folio)<0)return null;
            return saved;
        }
    }

    static void requireFreeSpace(long usable)throws IOException{
        if(usable<MIN_FREE_BYTES)throw new IOException("Insufficient local recording storage");
    }

    boolean hasAnyRecording(){
        synchronized(LOCK){
            File[] dirs=root.listFiles(File::isDirectory);
            if(dirs!=null)for(File dir:dirs)try{
                Take t=read(dir);
                if(!protectedTake(t.id)&&hasPcm(dir))return true;
            }catch(Exception ignored){}
            return false;
        }
    }

    /** Reclaim only abandoned metadata-only takes. No actual recording,
     * including an interrupted partial WAV, is ever silently removed.
     */
    private void pruneEmptyTakes(){
        File[] dirs=root.listFiles(File::isDirectory);
        if(dirs==null)return;
        for(File dir:dirs)try{
            Take t=read(dir);
            if(protectedTake(t.id)||t.evaluated||!t.reports.isEmpty()
                    ||System.currentTimeMillis()-t.started<86400000L)continue;
            File[] children=dir.listFiles();
            if(children==null)continue;
            boolean metadataOnly=true;
            for(File child:children)if(!child.isFile()||!child.getName().equals("take.json"))
                metadataOnly=false;
            if(metadataOnly)delete(t.id);
        }catch(Exception ignored){}
    }

    /** Batch analysis must not repair or infer missing PCM boundaries. */
    File[] sealedPhoneticSegments(String id)throws IOException{
        synchronized(LOCK){
            if(protectedTake(id)||phoneticReference(id)==null)throw new IOException("Take unavailable");
            File dir=directory(id);
            File[] partial=dir.listFiles(f->f.getName().endsWith(".part"));
            File[] sealed=dir.listFiles(f->f.isFile()&&f.getName().matches("[0-9]{4}\\.wav"));
            if(partial==null||partial.length!=0||sealed==null||sealed.length==0)throw new IOException("Unsealed capture");
            return sealed;
        }
    }

    File[] playable(String id)throws IOException{
        synchronized(LOCK){
            if(protectedTake(id))throw new IOException("Capture or finalization in progress");
            File dir=directory(id);
            if(new File(dir,"audio-closed").isFile())throw new IOException("Recording closed");
            return VoicePcmSegments.recover(dir);
        }
    }

    /** At an explicit, successfully committed review closure, purge only native
     * audio bytes for that session. Keep evidence, acknowledgements and metadata.
     * The marker is written even for protected takes, so release or restart retries.
     * A mere pause, back from the report or activity recreation is not closure. */
    boolean closeNativeSessionAudio(String session){
        if(session==null)return false;
        synchronized(LOCK){
            File[] dirs=root.listFiles(File::isDirectory);
            if(dirs==null)return !root.exists();
            boolean ok=true;
            for(File dir:dirs){
                if(!hasNativeSession(dir))continue;
                try{
                    Take t=read(dir);
                    if(!session.equals(t.session))continue;
                    File marker=new File(dir,"audio-closed");
                    if(!marker.isFile()&&!marker.createNewFile()){ok=false;continue;}
                    if(!retryNativeAudioCleanup(t.id))ok=false;
                }catch(Exception invalid){ok=false;}
            }
            return ok;
        }
    }

    private boolean retryNativeAudioCleanup(String id){
        if(!BuildConfig.AL_HEEKMA_ENABLED||id==null)return true;
        try{
            File dir=directory(id);
            if(!hasNativeSession(dir)||!new File(dir,"audio-closed").isFile())return true;
            if(protectedTake(id))return true;
            boolean ok=purgeClosedNativeAudio(dir);
            if(!ok)android.util.Log.w("HaafidhVoice","Deferred native audio cleanup failed");
            return ok;
        }catch(Exception invalid){
            android.util.Log.w("HaafidhVoice","Native audio cleanup unavailable");
            return false;
        }
    }

    /** Only the explicitly inventoried PCM/WAV formats. Do not remove journals,
     * metadata, diagnostics or files belonging to the historical recorder. */
    static boolean purgeClosedNativeAudio(File dir){
        if(!new File(dir,"native-session").isFile()||!new File(dir,"audio-closed").isFile())return false;
        File[] audio=dir.listFiles(f->f.isFile()&&f.getName().matches("[0-9]{4}\\.(part|wav)"));
        if(audio==null)return false;
        boolean ok=true;
        for(File file:audio)if(!file.delete()&&file.exists())ok=false;
        return ok;
    }

    boolean delete(String id){
        synchronized(LOCK){
            if(protectedTake(id))return false;
            File dir=directory(id);
            File[] children=dir.listFiles();
            if(children==null)return false;
            for(File child:children)if(!child.isFile()||!child.delete())return false;
            return dir.delete();
        }
    }

    private static boolean hasPcm(File dir){
        File[] audio=dir.listFiles(f->f.isFile()&&f.getName().matches("[0-9]{4}\\.(part|wav)")&&f.length()>44);
        return audio!=null&&audio.length>0;
    }

    private Take read(File dir)throws Exception{
        JSONObject o=new JSONObject(new String(metadata(dir).readFully(),StandardCharsets.UTF_8));
        String id=o.getString("id");
        if(!directory(id).equals(dir))throw new IOException("Take mismatch");
        Set<String> ids=new HashSet<>();
        JSONArray a=o.getJSONArray("reports");
        for(int i=0;i<a.length();i++)ids.add(a.getString(i));
        Set<Integer> pages=new TreeSet<>();
        JSONArray observed=o.optJSONArray("observedPages");
        if(observed!=null)for(int i=0;i<observed.length();i++){
            int page=observed.getInt(i);if(page>=1&&page<=604)pages.add(page);
        }
        // Legacy takes did not record coverage. Do not invent full evaluation.
        boolean evaluated=o.getBoolean("evaluated"), complete=o.optBoolean("complete",false);
        return new Take(id,o.getString("session"),o.getLong("started"),evaluated,complete,ids,pages,
            o.optBoolean("finalized",evaluated||complete));
    }

    private void write(File dir,Take t)throws Exception{
        JSONObject o=new JSONObject().put("id",t.id).put("session",t.session).put("started",t.started)
            .put("evaluated",t.evaluated).put("complete",t.complete).put("finalized",t.finalized)
            .put("observedPages",new JSONArray(t.observedPages)).put("reports",new JSONArray(new TreeSet<>(t.reports)));
        AtomicFile file=metadata(dir);
        FileOutputStream out=file.startWrite();
        try{out.write(o.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}
        catch(Exception failed){file.failWrite(out);throw failed;}
    }
}

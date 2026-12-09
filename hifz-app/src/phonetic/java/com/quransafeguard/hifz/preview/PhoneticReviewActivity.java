package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import com.quransafeguard.phonetic.SealedPageWav;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** Explicit batch review; only an individual human decision may write evidence. No credit or live callbacks. */
public final class PhoneticReviewActivity extends HaafidhActivity {
    // This build exposes only the supported substitution family, never unqualified vowel/tajweed categories.
    static final boolean ENABLE_UNQUALIFIED_CATEGORIES=false;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private PhoneticBatchClient client;
    private volatile boolean closed;
    private File prepared;
    private AlertDialog screen;
    private AlertDialog signalDialog,examDialog,decisionDialog;
    private VoiceReviewDialog playback;
    private String takeId;
    private PhoneticTakeReference shownScope;
    private SortedMap<Integer,SortedMap<Integer,String>> shownRows;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        if(saved!=null||!BuildConfig.PHONETIC_ENABLED){finish();return;}
        if(!PhoneticCapturePriority.PROCESS.openReview(this,this::abortReview)){finish();return;}
        takeId=getIntent().getStringExtra("take");
        playback=new VoiceReviewDialog(this);
        screen=new AlertDialog.Builder(this).setTitle(R.string.phonetic_review_title)
            .setMessage(R.string.phonetic_review_running).setPositiveButton(R.string.phonetic_review_examine,null)
            .setNegativeButton(R.string.voice_cancel,(d,w)->finish())
            .setOnCancelListener(d->finish()).create();
        screen.show();
        screen.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(android.view.View.GONE);
        screen.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->chooseSignal());
        io.execute(()->{
            File temp=null;
            try{
                VoiceTakeStore takes=new VoiceTakeStore(this);
                PhoneticTakeReference scope=takes.phoneticReference(takeId);
                if(scope==null||!scope.matchesGeometry(WordGeometryRepository.shared(this)))
                    throw new IllegalStateException("reference");
                temp=SealedPageWav.assemble(getCacheDir(),takes.sealedPhoneticSegments(takeId));
                final File wav=temp;
                main.post(()->{
                    if(closed||!PhoneticCapturePriority.PROCESS.ownsReview(this)){wav.delete();return;}
                    prepared=wav;
                    List<List<Integer>> verses=scope.verses();int[] raw=new int[verses.size()*2];int i=0;
                    for(List<Integer> pair:verses){raw[i++]=pair.get(0);raw[i++]=pair.get(1);}
                    client=new PhoneticBatchClient(this);
                    client.analyse(wav,scope.page,raw,new PhoneticBatchClient.Callback(){
                        public void success(JSONObject result){if(!closed&&PhoneticCapturePriority.PROCESS.ownsReview(PhoneticReviewActivity.this))showResult(scope,result);}
                        public void unavailable(String code){if(!closed)unavailableResult();}
                    });
                });
            }catch(Exception invalid){if(temp!=null)temp.delete();main.post(()->{if(!closed)unavailableResult();});}
        });
    }
    private void unavailableResult(){releaseAudio();screen.setMessage(getString(R.string.phonetic_review_unavailable));}
    private void showResult(PhoneticTakeReference scope,JSONObject data){
        releaseAudio();
        if(!data.optBoolean("hasMatch",false)){unavailableResult();return;}
        JSONArray raw=data.optJSONArray("errors");
        if(raw==null){unavailableResult();return;}
        SortedMap<Integer,SortedMap<Integer,String>> rows=qualifiedRows(this,scope,raw);
        StringBuilder message=new StringBuilder(getString(R.string.phonetic_review_limit));
        for(Map.Entry<Integer,SortedMap<Integer,String>> page:rows.entrySet()){
            message.append("\n\n").append(getString(R.string.phonetic_review_page_scope,page.getKey()));
            if(page.getValue().isEmpty())message.append("\n").append(getString(R.string.phonetic_review_no_signal));
            else for(String row:page.getValue().values())message.append("\n").append(row);
        }
        screen.setMessage(message.toString());
        shownScope=scope;shownRows=rows;
        if(rows.values().stream().anyMatch(r->!r.isEmpty()))
            screen.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(android.view.View.VISIBLE);
    }

    /** Use only exact canonical word ownership. Never split PCM on an inferred
     * page boundary and never count an unobserved page as evaluated. */
    static SortedMap<Integer,SortedMap<Integer,String>> qualifiedRows(
            android.content.Context context,PhoneticTakeReference scope,JSONArray raw){
        SortedMap<Integer,SortedMap<Integer,String>> rows=new TreeMap<>();
        for(int page:scope.pages)rows.put(page,new TreeMap<>());
        for(int i=0;i<raw.length();i++){
            JSONObject r=raw.optJSONObject(i);if(r==null)continue;
            // Display only the specific experimentally supported substitution family.
            // No acoustic heuristic, no inference of vowels or tajwid, no auto-accept.
            if(!"normal".equals(r.optString("type"))||!"replace".equals(r.optString("operation")))continue;
            String e=r.optString("expected"),p=r.optString("predicted");
            if(!((e.equals("تَ")&&p.equals("يَ"))||(e.equals("يَ")&&p.equals("تَ"))
                 ||(e.equals("ت")&&p.equals("ي"))||(e.equals("ي")&&p.equals("ت"))))continue;
            try{
                Word word=scope.resolve(r.getInt("surah"),r.getInt("ayah"),r.getInt("word"));
                if(word!=null)rows.get(word.page).put(scope.words.indexOf(word),
                    context.getString(R.string.voice_word_reference,word.page,word.surah,word.ayah,word.index)
                    +" — "+e+" / "+p);
            }catch(Exception invalid){/* invalid or out-of-scope result */}
        }
        return rows;
    }
    private VoiceTakeStore.Take exactTake(){
        VoiceTakeStore store=new VoiceTakeStore(this);
        PhoneticTakeReference live=store.phoneticReference(takeId);
        if(closed||shownScope==null||live==null||!live.words.equals(shownScope.words)
                ||!PhoneticCapturePriority.PROCESS.ownsReview(this))return null;
        for(VoiceTakeStore.Take take:store.forSession(null))if(take.id.equals(takeId))return take;
        return null;
    }

    private void chooseSignal(){
        if(exactTake()==null||shownRows==null)return;
        List<Integer> indices=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(SortedMap<Integer,String> rows:shownRows.values())for(Map.Entry<Integer,String> row:rows.entrySet()){
            indices.add(row.getKey());labels.add(row.getValue());
        }
        signalDialog=new AlertDialog.Builder(this).setTitle(R.string.phonetic_review_examine)
            .setItems(labels.toArray(new String[0]),(d,i)->examine(indices.get(i),labels.get(i)))
            .setNegativeButton(R.string.ui_close,null).show();
    }

    private void examine(int index,String label){
        VoiceTakeStore.Take take=exactTake();
        if(take==null||index<0||index>=shownScope.words.size())return;
        Word word=shownScope.words.get(index);
        if(!shownRows.get(word.page).containsKey(index))return;
        String[] options={getString(R.string.voice_husary),getString(R.string.voice_play_recording),
            getString(R.string.voice_retain),getString(R.string.voice_reject)};
        examDialog=new AlertDialog.Builder(this).setTitle(label).setItems(options,(d,i)->{
            if(exactTake()==null)return;
            if(i==0)playback.playVerse(RecitationJournal.Event.phonetic(
                RecitationJournalStore.phoneticId(take.id,word),take.session,java.time.Instant.now(),word));
            else if(i==1)playback.playTake(take);
            else confirmDecision(word,label,options[i],i==2);
        }).setNegativeButton(R.string.ui_close,null).show();
    }

    /** Do not dismiss the confirmation until the synchronous journal commit succeeds.
     * A stale or unavailable take fails closed and leaves a visible error.
     */
    private void confirmDecision(Word word,String label,String title,boolean retain){
        final AlertDialog confirm=new AlertDialog.Builder(this).setTitle(title).setMessage(label)
            .setPositiveButton(R.string.joker_confirm,null)
            .setNegativeButton(R.string.voice_cancel,null).create();
        decisionDialog=confirm;
        confirm.show();
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                VoiceTakeStore.Take actual=exactTake();
                if(actual==null)throw new IllegalStateException("take unavailable");
                RecitationJournalStore journal=new RecitationJournalStore(this);
                if(!journal.decidePhonetic(actual.id,actual.session,actual.reports,word,retain,
                        java.time.Instant.now()))throw new IllegalStateException("decision not saved");
                confirm.dismiss();
                android.widget.Toast.makeText(this,retain?R.string.voice_retained:R.string.voice_rejected,
                    android.widget.Toast.LENGTH_SHORT).show();
            }catch(RuntimeException failure){
                // No paths, word coordinates, recordings, or user data in logs.
                android.util.Log.w("HaafidhVoice","Phonetic decision not saved");
                confirm.setMessage(label+"\n\n"+getString(R.string.voice_error));
            }
        });
    }

    private void releaseAudio(){if(client!=null){client.close();client=null;}if(prepared!=null){prepared.delete();prepared=null;}}
    private void abortReview(){
        closed=true;PhoneticCapturePriority.PROCESS.closeReview(this);
        if(playback!=null)playback.closeAudio();
        dismissEvidenceDialogs();
        releaseAudio();io.shutdownNow();
        if(!isFinishing())finish();
    }
    @Override protected void onPause(){super.onPause();abortReview();}
    private void dismissEvidenceDialogs(){
        for(AlertDialog d:new AlertDialog[]{signalDialog,examDialog,decisionDialog})if(d!=null)d.dismiss();
        signalDialog=null;examDialog=null;decisionDialog=null;
    }
    @Override protected void onDestroy(){
        closed=true;PhoneticCapturePriority.PROCESS.closeReview(this);
        releaseAudio();io.shutdownNow();
        dismissEvidenceDialogs();
        if(screen!=null){screen.dismiss();screen=null;}
        super.onDestroy();
    }
}

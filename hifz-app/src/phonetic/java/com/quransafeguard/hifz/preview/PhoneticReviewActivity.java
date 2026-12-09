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

/** Explicit experimental batch review; no Hifz credit, journal, mask or live callbacks. */
public final class PhoneticReviewActivity extends HaafidhActivity {
    // This build exposes only the supported substitution family, never unqualified vowel/tajweed categories.
    static final boolean ENABLE_UNQUALIFIED_CATEGORIES=false;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private PhoneticBatchClient client;
    private volatile boolean closed;
    private File prepared;
    private AlertDialog screen;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        if(saved!=null||!BuildConfig.PHONETIC_ENABLED){finish();return;}
        if(!PhoneticCapturePriority.PROCESS.openReview(this,this::abortReview)){finish();return;}
        final String takeId=getIntent().getStringExtra("take");
        screen=new AlertDialog.Builder(this).setTitle(R.string.phonetic_review_title)
            .setMessage(R.string.phonetic_review_running).setNegativeButton(R.string.voice_cancel,(d,w)->finish())
            .setOnCancelListener(d->finish()).create();
        screen.show();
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
    private void releaseAudio(){if(client!=null){client.close();client=null;}if(prepared!=null){prepared.delete();prepared=null;}}
    private void abortReview(){
        closed=true;PhoneticCapturePriority.PROCESS.closeReview(this);
        releaseAudio();io.shutdownNow();
        if(!isFinishing())finish();
    }
    @Override protected void onPause(){super.onPause();abortReview();}
    @Override protected void onDestroy(){
        closed=true;PhoneticCapturePriority.PROCESS.closeReview(this);
        releaseAudio();io.shutdownNow();
        if(screen!=null){screen.dismiss();screen=null;}
        super.onDestroy();
    }
}

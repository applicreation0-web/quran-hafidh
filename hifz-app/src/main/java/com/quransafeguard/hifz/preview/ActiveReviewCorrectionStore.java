package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.SharedPreferences;
import com.quransafeguard.hifz.core.VerseRef;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Isolated checkpoint for visible rereading, then complete-page masked recall.
 * Never writes Hifz credits, learning boundaries or the validated active cursor.
 */
final class ActiveReviewCorrectionStore {
    private static final String PREFS = "quran_hifz_preview_v1";
    static final String KEY_REVEALED = "activeReviewRevealedPagesV1";
    static final String KEY_STATE = "activeReviewCorrectionV2";
    static final String KEY_QUEUE = "activeReviewFragilityQueueV1";
    private final SharedPreferences prefs;
    private final String revealedKey;
    private final String stateKey;

    ActiveReviewCorrectionStore(Context context) {
        this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE));
    }
    ActiveReviewCorrectionStore(SharedPreferences prefs) {
        this(prefs, "");
    }
    ActiveReviewCorrectionStore(SharedPreferences prefs, String scope) {
        if (prefs == null) throw new IllegalArgumentException("Missing correction store");
        this.prefs = prefs;
        revealedKey = KEY_REVEALED + scope;
        stateKey = KEY_STATE + scope;
    }

    static final class State {
        final String date;
        final VerseRef start, end;
        final long activeElapsedMs, correctionElapsedMs;
        final List<Integer> pages;
        final List<Integer> deferred;
        final int originPage; // Original current page, before visible/masked replay.
        final int pageIndex;
        final String stage; // READ, RECALL, DONE
        final boolean assisted;
        State(String date, VerseRef start, VerseRef end, long elapsed,
              List<Integer> pages, int originPage, int pageIndex, String stage, boolean assisted) {
            this(date,start,end,elapsed,pages,originPage,pageIndex,stage,assisted,0L);
        }
        State(String date,VerseRef start,VerseRef end,long elapsed,List<Integer> pages,
              int originPage,int pageIndex,String stage,boolean assisted,long correctionElapsedMs) {
            this(date,start,end,elapsed,pages,originPage,pageIndex,stage,assisted,correctionElapsedMs,Collections.emptyList());
        }
        State(String date,VerseRef start,VerseRef end,long elapsed,List<Integer> pages,
              int originPage,int pageIndex,String stage,boolean assisted,long correctionElapsedMs,List<Integer> deferred) {
            this.deferred=Collections.unmodifiableList(new ArrayList<>(deferred));
            if(new LinkedHashSet<>(deferred).size()!=deferred.size()||!pages.containsAll(deferred))
                throw new IllegalArgumentException("Invalid deferred pages");
            this.date=date;this.start=start;this.end=end;activeElapsedMs=elapsed;
            this.correctionElapsedMs=correctionElapsedMs;
            this.pages=Collections.unmodifiableList(new ArrayList<>(pages));
            this.originPage=originPage;this.pageIndex=pageIndex;this.stage=stage;this.assisted=assisted;
            if(date==null||start==null||end==null||elapsed<0||correctionElapsedMs<0
                ||!date.equals(LocalDate.parse(date).toString())
                ||pages.isEmpty()||pages.size()>604||originPage<1||originPage>604
                ||pageIndex<0||pageIndex>=pages.size()
                ||(!"READ".equals(stage)&&!"RECALL".equals(stage)&&!"DONE".equals(stage))
                ||("DONE".equals(stage)&&pageIndex!=pages.size()-1)
                ||(assisted&&!"RECALL".equals(stage))
                ||new LinkedHashSet<>(pages).size()!=pages.size())
                throw new IllegalArgumentException("Invalid correction state");
            for(Integer page:pages)
                if(page==null||page<1||page>604)throw new IllegalArgumentException("Invalid page");
        }
        int page(){return pages.get(pageIndex);}
        State move(int index,String phase,boolean help){
            return new State(date,start,end,activeElapsedMs,pages,originPage,index,phase,help,correctionElapsedMs,deferred);
        }
    }

    State pending() {
        String raw=prefs.getString(stateKey,"");
        return decodeState(raw);
    }

    static State decodeState(String raw){
        if(raw==null||raw.isEmpty())return null;
        try {
            JSONObject doc=new JSONObject(raw);
            JSONArray values=doc.getJSONArray("pages");
            if(values.length()<1||values.length()>604)
                throw new IllegalArgumentException("Invalid page count");
            List<Integer> pages=new ArrayList<>();
            for(int i=0;i<values.length();i++)pages.add(strictInt(values.get(i)));
            List<Integer> deferred=new ArrayList<>();
            if(doc.has("deferred")){
                JSONArray skipped=doc.getJSONArray("deferred");
                for(int i=0;i<skipped.length();i++)deferred.add(strictInt(skipped.get(i)));
            }
            return new State(doc.getString("date"),
                GeometryRepository.parseVerse(doc.getString("start")),
                GeometryRepository.parseVerse(doc.getString("end")),
                strictLong(doc.get("activeElapsedMs")),pages,
                strictInt(doc.get("originPage")),strictInt(doc.get("pageIndex")),doc.getString("stage"),
                strictBoolean(doc.get("assisted")),
                doc.has("correctionElapsedMs")?strictLong(doc.get("correctionElapsedMs")):0L,deferred);
        }catch(Exception invalid){
            // Never silently delete a damaged checkpoint or advance the Hifz cursor.
            throw new IllegalStateException("État de reprise des pages à vérifier ; données conservées.",invalid);
        }
    }

    /** JSONObject.getInt/getLong coerce fractional numbers and numeric strings.
     * Disk checkpoints contain integral JSON numbers only: fail closed on damage,
     * retaining the original bytes instead of silently changing page/time/index. */
    // Assistance is always written as a boolean in V2. Missing/coerced values
    // must not erase a recorded reveal after a damaged backup is restored.
    private static boolean strictBoolean(Object value){
        if(!(value instanceof Boolean))
            throw new IllegalArgumentException("Non-boolean checkpoint assistance");
        return (Boolean)value;
    }

    private static long strictLong(Object value){
        if(!(value instanceof Integer)&&!(value instanceof Long))
            throw new IllegalArgumentException("Non-integral checkpoint number");
        return ((Number)value).longValue();
    }
    private static int strictInt(Object value){
        long number=strictLong(value);
        if(number<Integer.MIN_VALUE||number>Integer.MAX_VALUE)
            throw new IllegalArgumentException("Checkpoint number out of range");
        return (int)number;
    }

    boolean begin(String date,VerseRef start,VerseRef end,long elapsed,List<Integer> pages,int originPage){
        if(pending()!=null||pages==null||pages.isEmpty())return false;
        return save(new State(date,start,end,elapsed,pages,originPage,0,"READ",false));
    }
    /** Reorder ONLY the unprocessed suffix. The settled prefix and deferred
     * pages remain immutable; moving is never a completion or a new credit. */
    boolean navigate(State state,int delta){
        if(!isCurrent(state)||"DONE".equals(state.stage)||delta==0)return false;
        int count=state.pages.size()-state.pageIndex;
        if(count<2)return false;
        List<Integer> order=new ArrayList<>(state.pages);
        Collections.rotate(order.subList(state.pageIndex,order.size()),delta>0?-1:1);
        return save(new State(state.date,state.start,state.end,state.activeElapsedMs,order,
            state.originPage,state.pageIndex,"READ",false,state.correctionElapsedMs,state.deferred));
    }

    /** A new fully masked attempt starts only after stopping all aids. */
    boolean remask(State state){
        return isCurrent(state)&&!"DONE".equals(state.stage)
            &&save(state.move(state.pageIndex,"RECALL",false));
    }

    boolean pageReread(State state){
        return isCurrent(state)&&"READ".equals(state.stage)
            &&save(state.move(state.pageIndex,"RECALL",false));
    }
    boolean revealDuringControl(State state){
        return isCurrent(state)&&"RECALL".equals(state.stage)
            &&save(state.move(state.pageIndex,"RECALL",true));
    }
    boolean restartPage(State state){
        return isCurrent(state)&&"RECALL".equals(state.stage)
            &&save(state.move(state.pageIndex,"READ",false));
    }
    boolean pageRecalled(State state){
        if(!isCurrent(state)||!"RECALL".equals(state.stage)||state.assisted)return false;
        int next=state.pageIndex+1;
        return next<state.pages.size()
            ?save(state.move(next,"READ",false),state.page())
            :save(state.move(state.pageIndex,"DONE",false),state.page());
    }

    boolean deferPage(State state){
        if(!isCurrent(state)||"DONE".equals(state.stage))return false;
        List<Integer> deferred=new ArrayList<>(state.deferred);
        if(!deferred.contains(state.page()))deferred.add(state.page());
        int next=state.pageIndex+1;
        return save(new State(state.date,state.start,state.end,state.activeElapsedMs,state.pages,
            state.originPage,Math.min(next,state.pages.size()-1),next<state.pages.size()?"READ":"DONE",
            false,state.correctionElapsedMs,deferred));
    }

    private boolean isCurrent(State state){
        State saved=pending();
        return state!=null&&saved!=null&&state.date.equals(saved.date)
            &&state.start.equals(saved.start)&&state.end.equals(saved.end)
            &&state.activeElapsedMs==saved.activeElapsedMs&&state.correctionElapsedMs==saved.correctionElapsedMs&&state.pages.equals(saved.pages)
            &&state.originPage==saved.originPage&&state.pageIndex==saved.pageIndex
            &&state.stage.equals(saved.stage)&&state.assisted==saved.assisted&&state.deferred.equals(saved.deferred);
    }

    private boolean save(State state){return save(state,null);}
    private boolean save(State state,Integer recalledPage){
        try{
            JSONObject doc=new JSONObject();
            doc.put("date",state.date);doc.put("start",state.start.toString());
            doc.put("end",state.end.toString());doc.put("activeElapsedMs",state.activeElapsedMs);
            doc.put("originPage",state.originPage);
            doc.put("pageIndex",state.pageIndex);doc.put("stage",state.stage);
            doc.put("assisted",state.assisted);
            doc.put("correctionElapsedMs",state.correctionElapsedMs);
            JSONArray deferred=new JSONArray();
            for(Integer page:state.deferred)deferred.put(page);
            doc.put("deferred",deferred);
            JSONArray array=new JSONArray();
            for(Integer page:state.pages)array.put(page);
            doc.put("pages",array);
            SharedPreferences.Editor editor=prefs.edit().putString(stateKey,doc.toString());
            if(recalledPage!=null&&VoiceCorrectionLevel.nativeDashboard())NativeFragilitySchedule.stageRecall(prefs,editor,recalledPage);
            return editor.commit();
        }catch(Exception invalid){return false;}
    }

    Set<Integer> revealed(String date,VerseRef start){
        try{
            String raw=prefs.getString(revealedKey,"");
            if(raw==null||raw.isEmpty())return Collections.emptySet();
            JSONObject doc=new JSONObject(raw);
            if(!date.equals(doc.optString("date"))||!start.toString().equals(doc.optString("start")))
                return Collections.emptySet();
            return new LinkedHashSet<>(decodeQueue(doc.getJSONArray("pages").toString()));
        }catch(Exception invalid){
            throw new IllegalStateException("Revealed-page checkpoint requires review",invalid);
        }
    }
    static void validateRevealJournal(String raw, LocalDate scopedDate) throws org.json.JSONException {
        JSONObject doc = new JSONObject(raw);
        LocalDate date = LocalDate.parse(doc.getString("date"));
        if (scopedDate != null && !date.equals(scopedDate))
            throw new IllegalArgumentException("Invalid reveal date");
        GeometryRepository.parseVerse(doc.getString("start"));
        if (decodeQueue(doc.getJSONArray("pages").toString()).isEmpty())
            throw new IllegalArgumentException("Empty reveal journal");
    }

    boolean recordReveal(String date,VerseRef start,int page){
        if(date==null||start==null||page<1||page>604)return false;
        try{
            String raw=prefs.getString(revealedKey,"");
            if(raw!=null&&!raw.isEmpty()){
                JSONObject existing=new JSONObject(raw);
                if(!date.equals(existing.getString("date"))
                    ||!start.toString().equals(existing.getString("start")))return false;
            }
            Set<Integer> pages=new LinkedHashSet<>(revealed(date,start));
            pages.add(page);
            JSONObject doc=new JSONObject();
            doc.put("date",date);doc.put("start",start.toString());
            JSONArray array=new JSONArray();
            for(Integer value:pages)array.put(value);
            doc.put("pages",array);
            return prefs.edit().putString(revealedKey,doc.toString()).commit();
        }catch(Exception invalid){return false;}
    }

    /** Restore the original date even when force-stop preceded the replay's begin(). */
    String revealedSessionDate(VerseRef start,String validatedDate){
        String raw=prefs.getString(revealedKey,"");
        if(raw==null||raw.isEmpty())return null;
        try{
            JSONObject doc=new JSONObject(raw);
            String date=LocalDate.parse(doc.getString("date")).toString();
            // A receipt may have committed just before process death and cleanup.
            if(date.equals(validatedDate))return date;
            if(!start.toString().equals(doc.getString("start")))
                throw new IllegalArgumentException("Revealed-page cursor mismatch");
            if(revealed(date,start).isEmpty())throw new IllegalArgumentException("Empty reveal checkpoint");
            return date;
        }catch(Exception invalid){
            throw new IllegalStateException("Revealed-page date requires review",invalid);
        }
    }
    /** Persist a monotonic correction clock without altering the original recall proof. */
    boolean recordElapsed(State state,long elapsedMs) {
        if(!isCurrent(state)||elapsedMs<state.correctionElapsedMs||"DONE".equals(state.stage))return false;
        return save(new State(state.date,state.start,state.end,state.activeElapsedMs,state.pages,
            state.originPage,state.pageIndex,state.stage,state.assisted,elapsedMs,state.deferred));
    }

    private List<Integer> storedQueue(){return decodeQueue(prefs.getString(KEY_QUEUE,"[]"));}
    List<Integer> queuedPages() {
        List<Integer> queued=storedQueue();
        return VoiceCorrectionLevel.nativeDashboard()?FragilityQueuePolicy.merge(queued,NativeFragilitySchedule.duePages(prefs)):queued;
    }

    static List<Integer> decodeQueue(String encoded){
        try {
            JSONArray raw=new JSONArray(encoded);
            LinkedHashSet<Integer> result=new LinkedHashSet<>();
            for(int i=0;i<raw.length();i++){
                int page=strictInt(raw.get(i));
                if(page<1||page>604||!result.add(page))throw new IllegalArgumentException("Invalid fragility queue");
            }
            return new ArrayList<>(result);
        }catch(Exception e){throw new IllegalStateException("File des fragilités à vérifier ; données conservées.",e);}
    }

    List<Integer> pagesToCorrect(String date,VerseRef start) {
        return FragilityQueuePolicy.merge(queuedPages(),revealed(date,start));
    }

    /** Called with the same editor as the genuine active receipt and cursor. */
    SharedPreferences.Editor settleQueue(SharedPreferences.Editor editor,State state) {
        if(state==null)return editor;
        List<Integer> remaining=FragilityQueuePolicy.remaining(queuedPages(),state.pages,
            state.pageIndex,"DONE".equals(state.stage));
        remaining=FragilityQueuePolicy.merge(remaining,state.deferred);
        retainLegacyReasons(remaining,state);
        JSONArray values=new JSONArray();
        for(Integer page:remaining)values.put(page);
        return editor.putString(KEY_QUEUE,values.toString());
    }

    /** Save every page before closing active recall; correction has a separate receipt. */
    SharedPreferences.Editor enqueue(SharedPreferences.Editor editor,State state){
        List<Integer> pages=FragilityQueuePolicy.merge(storedQueue(),state.pages);
        retainLegacyReasons(pages,state);
        JSONArray values=new JSONArray();
        for(Integer page:pages)values.put(page);
        return editor.putString(KEY_QUEUE,values.toString());
    }

    /** Native due items are projected from their own two-session ledger, not copied
     * into the ordinary queue forever. Keep independently revealed or already queued pages. */
    private void retainLegacyReasons(List<Integer> pages,State state){
        if(!VoiceCorrectionLevel.nativeDashboard())return;
        Set<Integer> nativePages=NativeFragilitySchedule.decode(prefs.getString(NativeFragilitySchedule.KEY,"[]")).keySet();
        Set<Integer> independentlyQueued=new LinkedHashSet<>(storedQueue());
        independentlyQueued.addAll(revealed(state.date,state.start));
        pages.removeIf(page->nativePages.contains(page)&&!independentlyQueued.contains(page));
    }

    boolean finishIndependent(State state){
        if(!isCurrent(state))return false;
        return clear(settleQueue(prefs.edit(),state)).commit();
    }

    boolean clear(){
        return clear(prefs.edit()).commit();
    }

    SharedPreferences.Editor clear(SharedPreferences.Editor editor) {
        return editor.remove(stateKey).remove(revealedKey);
    }
}

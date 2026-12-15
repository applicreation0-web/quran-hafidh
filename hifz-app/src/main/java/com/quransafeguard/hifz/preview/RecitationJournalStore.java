package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.time.Instant;
import java.util.*;
import java.util.function.Predicate;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Local append-only journal. The same preferences are already covered by the Hifz backup.
 * No audio, model scores, or pedagogical credit is stored here.
 */
final class RecitationJournalStore {
    static final String KEY = "recitationJournalV1";
    private static final Object LOCK = new Object();
    private final SharedPreferences prefs;
    private final Predicate<Word> validWord;

    RecitationJournalStore(Context context) {
        this(context.getSharedPreferences("quran_hifz_preview_v1",Context.MODE_PRIVATE),
                wordValidator(context));
    }

    RecitationJournalStore(SharedPreferences prefs, Predicate<Word> validWord) {
        this.prefs=Objects.requireNonNull(prefs);
        this.validWord=Objects.requireNonNull(validWord);
    }

    static Predicate<Word> wordValidator(Context context) {
        WordGeometryRepository geometry=WordGeometryRepository.shared(context);
        return word->{
            for(WordGeometryRepository.WordBox box:geometry.wordsForPage(word.page))
                if(box.surah==word.surah&&box.ayah==word.ayah&&box.word==word.index)return true;
            return false;
        };
    }

    List<Event> events() {
        synchronized(LOCK){return decode(prefs.getString(KEY,""));}
    }

    Snapshot snapshot(Instant now) {
        return RecitationJournal.project(events(),now);
    }

    /** All or nothing. Replayed IDs must have exactly the same contents. */
    boolean append(List<Event> batch) {return appendWithNativeReviewSchedule(batch,Collections.emptyList());}

    /** The correction decision and its subsequent revision schedule commit together. */
    boolean appendWithNativeReviewSchedule(List<Event> batch,Collection<Event> confirmed) {
        synchronized(LOCK){
            List<Event> prior=events();
            Map<String,Event> ids=new LinkedHashMap<>();
            for(Event e:prior)ids.put(e.id,e);
            Set<Word> checked=new HashSet<>();
            for(Event e:batch){
                if(e.word!=null&&checked.add(e.word)&&!validWord.test(e.word))
                    throw new IllegalArgumentException("Unknown Mushaf word");
                Event previous=ids.putIfAbsent(e.id,e);
                if(previous!=null&&!previous.same(e))throw new IllegalArgumentException("Conflicting journal identity");
            }
            List<Event> next=new ArrayList<>(ids.values());
            RecitationJournal.project(next,Instant.MAX);
            SharedPreferences.Editor editor=prefs.edit().putString(KEY,encode(next));
            NativeFragilitySchedule.stageFaults(prefs,editor,confirmed);
            return editor.commit();
        }
    }

    /** Explicitly examined reports only. An uncertain item requires its own decision,
     * never an indiscriminate retain-all. No action changes the acquisition engine.
     */
    boolean retainExamined(Collection<String> reportIds,String decisionSession,String mode,Instant now) {
        synchronized(LOCK){
            Snapshot current=snapshot(now);
            List<Event> batch=new ArrayList<>();
            for(String id:new LinkedHashSet<>(reportIds)){
                Verdict v=current.verdicts.get(id);
                if(v!=Verdict.SIGNALLED||current.reports.stream().anyMatch(r->r.id.equals(id)&&r.sessionOnly))
                    throw new IllegalArgumentException("Report not eligible for bulk retention");
                batch.add(Event.decision(UUID.randomUUID().toString(),decisionSession,mode,now,id,Verdict.RETAINED));
            }
            return append(batch);
        }
    }

    /** An explicit individual human decision, never automatic inference.
     * Reuse an already retained incident or a matching pending Tilawa signal
     * from this exact take; rejection of Zipformer does not reject Tilawa.
     */
    boolean decidePhonetic(String takeId,String session,Set<String> takeReports,Word word,
            boolean retain,Instant now){
        synchronized(LOCK){
            UUID.fromString(takeId);
            String id=phoneticId(takeId,word);
            Snapshot current=snapshot(now);
            Event prior=null,matching=null;
            for(Event e:current.reports){
                if(e.id.equals(id)){prior=e;continue;}
                if(!e.session.equals(session)||!e.word.equals(word)||e.category!=Category.WRONG_WORD)continue;
                Verdict v=current.verdicts.get(e.id);
                if(retain&&v==Verdict.RETAINED)return true;
                if(retain&&takeReports.contains(e.id)&&e.origin==Origin.VOICE
                        &&(v==Verdict.UNCERTAIN||v==Verdict.SIGNALLED))matching=e;
            }
            Verdict decision=retain?Verdict.RETAINED:Verdict.REJECTED;
            if(matching!=null&&prior==null)
                return append(Collections.singletonList(Event.decision(UUID.randomUUID().toString(),
                    session,matching.mode,now,matching.id,decision)));
            if(prior!=null){
                if(prior.origin!=Origin.PHONETIC||!prior.session.equals(session)||!prior.word.equals(word))
                    throw new IllegalArgumentException("Conflicting phonetic identity");
                if(current.verdicts.get(id)==decision)return true;
            }
            List<Event> batch=new ArrayList<>();
            if(prior==null)batch.add(Event.phonetic(id,session,now,word));
            batch.add(Event.decision(UUID.randomUUID().toString(),session,"PHONETIC_REVIEW",now,id,decision));
            return append(batch);
        }
    }

    static String phoneticId(String takeId,Word word){
        return "phonetic:"+takeId+":"+word.page+":"+word.surah+":"+word.ayah+":"+word.index;
    }

    static String encode(List<Event> events) {
        try{
            JSONArray arr=new JSONArray();
            for(Event e:events){
                JSONObject o=new JSONObject().put("id",e.id).put("session",e.session)
                    .put("mode",e.mode).put("at",e.at.toString()).put("type",e.type.name());
                if(e.word!=null)o.put("word",new JSONArray().put(e.word.page).put(e.word.surah).put(e.word.ayah).put(e.word.index));
                if(e.category!=null)o.put("category",e.category.name());
                if(e.origin!=null)o.put("origin",e.origin.name());
                if(e.verdict!=null)o.put("verdict",e.verdict.name());
                if(e.report!=null)o.put("report",e.report);
                if(e.type==Type.REPORT)o.put("assisted",e.assisted);
                if(e.origin==Origin.VOICE)o.put("engine",e.engine);
                if(e.sessionOnly)o.put("sessionOnly",true);
                if(e.nativeDiagnostics!=null){
                    o.put("nativeDiagnostics",e.nativeDiagnostics);
                    o.put("nativeGeneration",e.nativeGeneration);
                }
                if(e.origin==Origin.PHONETIC)o.put("engine","Zipformer Quran v3.1");
                arr.put(o);
            }
            return new JSONObject().put("version",1).put("events",arr).toString();
        }catch(JSONException invalid){throw new IllegalArgumentException("Invalid journal",invalid);}
    }

    static List<Event> decode(String raw) {
        if(raw==null||raw.isEmpty())return Collections.emptyList();
        try{
            JSONObject root=new JSONObject(raw);
            if(!(root.get("version") instanceof Integer)||root.getInt("version")!=1)
                throw new IllegalArgumentException("Unknown journal schema");
            JSONArray arr=root.getJSONArray("events");
            List<Event> result=new ArrayList<>();
            Map<String,Event> seen=new LinkedHashMap<>();
            for(int i=0;i<arr.length();i++){
                JSONObject o=arr.getJSONObject(i);
                String id=string(o,"id"),session=string(o,"session"),mode=string(o,"mode");
                Instant at=Instant.parse(string(o,"at"));
                Type type=Type.valueOf(string(o,"type"));
                Event e;
                if(type==Type.DECISION){
                    e=Event.decision(id,session,mode,at,string(o,"report"),Verdict.valueOf(string(o,"verdict")));
                }else{
                    JSONArray w=o.getJSONArray("word");
                    if(w.length()!=4)throw new IllegalArgumentException("Invalid word tuple");
                    Word word=new Word(integer(w,0),integer(w,1),integer(w,2),integer(w,3));
                    if(type==Type.ASSISTED_EXPOSURE){
                        e=Event.exposure(id,session,at,word);
                    }else{
                        Category cat=Category.valueOf(string(o,"category"));
                        Verdict verdict=Verdict.valueOf(string(o,"verdict"));
                        Origin origin=Origin.valueOf(string(o,"origin"));
                        Object assisted=o.get("assisted");
                        if(!(assisted instanceof Boolean))throw new IllegalArgumentException("Invalid assistance flag");
                        if(origin==Origin.MANUAL){
                            if(verdict!=Verdict.RETAINED || (Boolean)assisted)throw new IllegalArgumentException("Invalid manual report");
                            e=Event.manual(id,session,mode,at,word,cat);
                        }else if(origin==Origin.PHONETIC){
                            if(!"Zipformer Quran v3.1".equals(string(o,"engine"))
                                    || !"PHONETIC_REVIEW".equals(mode)||cat!=Category.WRONG_WORD
                                    ||verdict!=Verdict.UNCERTAIN||(Boolean)assisted)
                                throw new IllegalArgumentException("Invalid phonetic report");
                            e=Event.phonetic(id,session,at,word);
                        }else{
                            if(verdict!=Verdict.SIGNALLED&&verdict!=Verdict.UNCERTAIN)
                                throw new IllegalArgumentException("Machine verdict cannot be retained directly");
                            e=Event.voice(id,session,mode,at,word,cat,verdict==Verdict.UNCERTAIN,(Boolean)assisted)
                                .withVoiceEngine(string(o,"engine"));
                        }
                    }
                }
                if(o.has("sessionOnly")){
                    Object scoped=o.get("sessionOnly");
                    if(!(scoped instanceof Boolean)||!(Boolean)scoped||e.origin!=Origin.VOICE||e.type!=Type.REPORT)
                        throw new IllegalArgumentException("Invalid session-only report");
                    e=e.sessionOnlyVoice();
                }
                if(o.has("nativeDiagnostics")){
                    Object rawDiagnostics=o.get("nativeDiagnostics");
                    String details=rawDiagnostics instanceof JSONArray
                        ?rawDiagnostics.toString():string(o,"nativeDiagnostics");
                    if(new JSONArray(details).length()==0)throw new IllegalArgumentException("Empty native diagnostic");
                    e=e.withNativeDiagnostics(details,o.getInt("nativeGeneration"));
                }
                Event prior=seen.putIfAbsent(id,e);
                if(prior!=null&&!prior.same(e))throw new IllegalArgumentException("Conflicting journal identity");
                if(prior==null)result.add(e);
            }
            RecitationJournal.project(result,Instant.MAX);
            return Collections.unmodifiableList(result);
        }catch(JSONException|RuntimeException invalid){throw new IllegalArgumentException("Unreadable recitation journal; original retained",invalid);}
    }

    private static String string(JSONObject o,String key)throws JSONException{
        Object v=o.get(key);
        if(!(v instanceof String))throw new IllegalArgumentException("Invalid text field "+key);
        return (String)v;
    }

    private static int integer(JSONArray a,int i)throws JSONException{
        Object v=a.get(i);
        if(!(v instanceof Integer))throw new IllegalArgumentException("Invalid word coordinate");
        return (Integer)v;
    }

    static void validate(String raw,Predicate<Word> validWord){
        Set<Word> checked=new HashSet<>();
        for(Event e:decode(raw))
            if(e.word!=null&&checked.add(e.word)&&!validWord.test(e.word))
                throw new IllegalArgumentException("Unknown word in recitation journal");
    }
}

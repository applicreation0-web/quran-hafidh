package com.quransafeguard.hifz.preview;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/**
 * Boundary between official Checker events and the personal journal.
 * A frozen page/word scope must be supplied by native Haafidh, not the WebView.
 * Only final confirmed/uncertain reports are imported; provisional tracker locks,
 * suspected/withdrawn/resolved events and unsupported phonetics never become errors.
 */
final class TilawaEvidenceAdapter {
    private final Map<String,Word> scope=new HashMap<>();
    private final Set<Word> assisted;
    private final String session,mode,take;
    private final Instant started;
    private final Map<String,List<Word>> heekmaBounds=new HashMap<>();

    TilawaEvidenceAdapter(String session,String mode,Instant started,Collection<Word> words,
                          Collection<Word> preVisible){
        this(session,session,mode,started,words,preVisible);
    }

    TilawaEvidenceAdapter(String session,String take,String mode,Instant started,Collection<Word> words,
                          Collection<Word> preVisible){
        this.session=Objects.requireNonNull(session);
        this.take=Objects.requireNonNull(take);
        this.mode=Objects.requireNonNull(mode);
        this.started=Objects.requireNonNull(started);
        this.assisted=new HashSet<>(preVisible);
        for(Word w:words){
            Word old=scope.putIfAbsent(key(w.surah,w.ayah,w.index),w);
            if(old!=null&&!old.equals(w))throw new IllegalArgumentException("Ambiguous Quran reference");
        }
        if(scope.isEmpty()||!scope.values().containsAll(assisted))
            throw new IllegalArgumentException("Invalid frozen passage");
    }

    /** Additional exact, actually painted hints on subsequent folios.
     * Never expand the native scope or infer a recognition result from a hint.
     */
    void noteVisible(Collection<Word> words){
        for(Word word:words)
            if(word.equals(scope.get(key(word.surah,word.ayah,word.index))))assisted.add(word);
    }

    /** A genuine final checker signal on an observed page is still worth examining
     * when its exact anchor was skipped by the tracker. Downgrade rather than
     * invent a locked observation, and never generate a report from a gap alone.
     */
    static Event reviewable(Event report,VoiceObservationWindow coverage){
        if(coverage.contains(report.word))return report;
        if(!coverage.hasEvidence()||!coverage.observedPages().contains(report.word.page))return null;
        return Event.voice(report.id,report.session,report.mode,report.at,report.word,
            report.category,true,report.assisted).withVoiceEngine(report.engine);
    }

    /** Omitted words are unobserved by design. Confirm only when the same take
     * actually covered the independently aligned bounds supplied by the plugin. */
    Event reviewableForTake(Event report,VoiceObservationWindow coverage){
        List<Word> bounds=heekmaBounds.get(report.id);
        if(bounds!=null&&coverage.contains(bounds.get(0))&&coverage.contains(bounds.get(1)))return report;
        return reviewable(report,coverage);
    }

    /** Only final, independently observed bounds may collapse constituent
     * deletions into an already established lexical omission. */
    Map<String,List<Word>> confirmedOmissionBounds(List<Event> reports,VoiceObservationWindow coverage){
        Map<String,List<Word>> verified=new HashMap<>();
        for(Event e:reports){
            if(e.verdict!=Verdict.SIGNALLED||
                (e.category!=Category.OMITTED_WORD&&e.category!=Category.SKIPPED_PASSAGE))continue;
            List<Word> bounds=heekmaBounds.get(e.id);
            if(bounds!=null&&coverage.contains(bounds.get(0))&&coverage.contains(bounds.get(1)))
                verified.put(e.id,bounds);
        }
        return verified;
    }

    private Word coordinate(JSONObject value)throws JSONException{
        if(value==null)return null;
        return scope.get(key(integer(value,"surah"),integer(value,"ayah"),integer(value,"word")));
    }

    private static String key(int s,int a,int w){return s+":"+a+":"+w;}

    private static int integer(JSONObject o,String key)throws JSONException {
        Object value=o.get(key);
        if(!(value instanceof Integer))throw new IllegalArgumentException("Invalid checker coordinate");
        return (Integer)value;
    }

    // Voice Lab 0.7.1 uses the pair (id, occurrence) as the issue identity.
    private static String issueIdentity(JSONObject event)throws JSONException {
        return event.getString("id")+":"+event.optInt("occurrence",1);
    }

    private static Category category(String name){
        switch(name){
            case "wrong_word":return Category.WRONG_WORD;
            case "omitted_word":return Category.OMITTED_WORD;
            case "added_word":return Category.ADDED_WORD;
            case "skipped_passage":return Category.SKIPPED_PASSAGE;
            default:return null;
        }
    }

    /**
     * Uses the official 2.1.0 final mistakes() and the last Checker event per id,
     * matching Voice Lab's observed final-state contract. Late uncertain or resolved
     * states override a stale confirmed entry, never the reverse.
     */
    List<Event> finalReports(JSONArray mistakes,JSONArray lastCheckerEvents)throws JSONException {
        Map<String,JSONObject> latest=new LinkedHashMap<>();
        for(int i=0;i<lastCheckerEvents.length();i++){
            JSONObject event=lastCheckerEvents.getJSONObject(i);
            if("checker".equals(event.optString("type")))
                latest.put(issueIdentity(event),event);
        }
        Map<String,JSONObject> selected=new LinkedHashMap<>();
        for(int i=0;i<mistakes.length();i++){
            JSONObject issue=mistakes.getJSONObject(i);
            String state=issue.optString("state");
            if(!"confirmed".equals(state)&&!(BuildConfig.AL_HEEKMA_ENABLED&&"uncertain".equals(state)))continue;
            String id=issueIdentity(issue);
            JSONObject last=latest.get(id);
            if(last!=null&&!"confirmed".equals(last.optString("state"))){
                if(!"uncertain".equals(last.optString("state")))selected.remove(id);
                continue;
            }
            selected.put(id,issue);
        }
        for(Map.Entry<String,JSONObject> row:latest.entrySet()){
            if("uncertain".equals(row.getValue().optString("state")))
                selected.put(row.getKey(),row.getValue());
        }
        heekmaBounds.clear();
        List<Event> result=new ArrayList<>();
        for(Map.Entry<String,JSONObject> row:selected.entrySet()){
            JSONObject issue=row.getValue();
            Category category=category(issue.optString("errorClass"));
            if(category==null)continue;
            JSONObject location=issue.optJSONObject("location");
            if(location==null)continue;
            Word word=coordinate(location);
            if(word==null)continue;
            // Stable across retransmission and independent of final report ordering.
            String engine=BuildConfig.AL_HEEKMA_ENABLED?"heekma":"tilawa";
            String id=UUID.nameUUIDFromBytes((take+"|"+engine+"|"+row.getKey()).getBytes(StandardCharsets.UTF_8)).toString();
            if(BuildConfig.AL_HEEKMA_ENABLED&&(category==Category.OMITTED_WORD||category==Category.SKIPPED_PASSAGE)){
                Word before=coordinate(issue.optJSONObject("before"));
                Word after=coordinate(issue.optJSONObject("after"));
                if(before!=null&&after!=null&&!before.equals(word)&&!after.equals(word)&&!before.equals(after))
                    heekmaBounds.put(id,Arrays.asList(before,after));
            }
            result.add(Event.voice(id,session,mode,started,word,category,
                "uncertain".equals(issue.getString("state")),assisted.contains(word))
                .withVoiceEngine(BuildConfig.AL_HEEKMA_ENABLED?HEEKMA_ENGINE:TILAWA_ENGINE));
        }
        return Collections.unmodifiableList(result);
    }
}

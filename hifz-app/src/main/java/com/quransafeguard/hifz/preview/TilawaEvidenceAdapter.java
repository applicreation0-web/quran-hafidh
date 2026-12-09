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
            report.category,true,report.assisted);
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
            if(!"confirmed".equals(issue.optString("state")))continue;
            String id=issueIdentity(issue);
            JSONObject last=latest.get(id);
            if(last!=null&&!"confirmed".equals(last.optString("state")))continue;
            selected.put(id,issue);
        }
        for(Map.Entry<String,JSONObject> row:latest.entrySet()){
            if("uncertain".equals(row.getValue().optString("state")))
                selected.put(row.getKey(),row.getValue());
        }
        List<Event> result=new ArrayList<>();
        for(Map.Entry<String,JSONObject> row:selected.entrySet()){
            JSONObject issue=row.getValue();
            Category category=category(issue.optString("errorClass"));
            if(category==null)continue;
            JSONObject location=issue.optJSONObject("location");
            if(location==null)continue;
            Word word=scope.get(key(integer(location,"surah"),integer(location,"ayah"),integer(location,"word")));
            if(word==null)continue;
            // Stable across retransmission and independent of final report ordering.
            String id=UUID.nameUUIDFromBytes((take+"|tilawa|"+row.getKey()).getBytes(StandardCharsets.UTF_8)).toString();
            result.add(Event.voice(id,session,mode,started,word,category,
                "uncertain".equals(issue.getString("state")),assisted.contains(word)));
        }
        return Collections.unmodifiableList(result);
    }
}

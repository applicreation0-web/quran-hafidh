package com.quransafeguard.hifz.preview;

import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import java.util.UUID;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Per-take projection of the official callbacks onto canonical QCF coordinates. */
final class NativeRecitation {
    private final VoiceWordScope scope;
    private final String session, take, mode;
    private final Instant started = Instant.now();
    private final Map<Word, JSONObject> live = new LinkedHashMap<>();
    private final Map<Word, JSONObject> verdicts = new LinkedHashMap<>();
    private final Map<Word, JSONArray> diagnostics = new LinkedHashMap<>();
    private final JSONArray unlocated = new JSONArray();
    private final Set<Word> visible = new LinkedHashSet<>();
    private final Set<Word> view = Collections.unmodifiableSet(visible);
    private int generation = -1;
    private boolean finalizing, matched, speechEvidence;
    private final Set<String> unlocatedIdentities = new LinkedHashSet<>();
    private long previewRevision, visibleRevision;
    private Boolean retryAccepted;

    NativeRecitation(VoiceWordScope scope, String session, String take, String mode) {
        this.scope = scope;
        this.session = session;
        this.take = take;
        this.mode = mode;
    }

    boolean accept(JSONObject event) {
        String type = event.optString("type");
        if("checker".equals(type)&&finalizing&&matched) reconcileSkipDisplay(event);
        if (!"native_words".equals(type) && !"native_final".equals(type)
                && !"native_diagnostic".equals(type)) return false;
        int incoming = event.optInt("generation", -1);
        if (incoming < 0 || generation >= 0 && generation != incoming) return true;
        generation = incoming;
        if ("native_diagnostic".equals(type)) {
            JSONObject detail = event.optJSONObject("diagnostic");
            if (matched && detail != null) {
                Word word = resolve(detail);
                if (word == null) {
                    if (unlocatedIdentities.add(diagnosticIdentity(detail))) unlocated.put(detail);
                } else {
                    JSONObject verdict = verdicts.get(word);
                    if (verdict != null) {
                        try {
                            detail.put("covered", verdict.optBoolean("covered"));
                            detail.put("nativeVerdict", verdict);
                            // Retain the already delivered native callback for dashboard comparison only.
                            detail.put("liveVerdict", live.get(word));
                        } catch (org.json.JSONException invalid) {
                            throw new IllegalArgumentException("Invalid native verdict", invalid);
                        }
                    }
                    diagnostics.computeIfAbsent(word, ignored -> new JSONArray()).put(detail);
                }
            }
            return true;
        }
        if ("native_final".equals(type) && event.has("available")) {
            finalizing = true;
            matched = event.optBoolean("available");
            speechEvidence=event.optBoolean("hasSpeechEvidence");
            if(event.has("retryAccepted"))retryAccepted=event.optBoolean("retryAccepted");
            if (!visible.isEmpty()) visibleRevision++;
            if (live.values().stream().anyMatch(NativeRecitation::isSignal)) previewRevision++;
            visible.clear();
            // Keep the existing per-take live map for final dashboard comparison.
            // No change to native coverage or the displayed Mushaf.
        }
        JSONArray words = event.optJSONArray("words");
        if (words == null || finalizing == "native_words".equals(type) || finalizing && !matched) return true;
        for (int i = 0; i < words.length(); i++) {
            JSONObject status = words.optJSONObject(i);
            if (status == null || !finalizing && !"completed".equals(status.optString("event"))) continue;
            Word word = resolve(status);
            if (word == null) continue;
            if (finalizing) verdicts.put(word, status);
            else {
                JSONObject prior = live.put(word, status);
                if (isSignal(status) || prior != null && isSignal(prior)) previewRevision++;
            }
            boolean covered=finalizing?displayCoverage(status,live.get(word)):status.optBoolean("covered");
            boolean changed = covered ? visible.add(word) : visible.remove(word);
            if (changed) visibleRevision++;
        }
        return true;
    }

    // Display only: a final incorrect verdict cannot erase an earlier
    // explicitly correct completion. The native final result may still
    // complete an isolated missed word (e.g. after a voluntary repetition).
    private static boolean displayCoverage(JSONObject end,JSONObject before){
        boolean covered=end.optBoolean("covered");
        if(before==null||!Boolean.FALSE.equals(end.opt("correct")))return covered;
        if(!covered&&Boolean.TRUE.equals(before.opt("covered"))&&
                "correct".equals(before.optString("kind")))return true;
        return covered;
    }

    // Existing checker already identifies the bounded passage. Only suppress
    // conflicting final coverage inside that passage if native live coverage
    // explicitly marked the word as an uncovered deletion. Never promote the
    // uncertain skip to a confirmed fault or alter the original callbacks.
    private void reconcileSkipDisplay(JSONObject event){
        if(!"skipped_passage".equals(event.optString("errorClass")))return;
        Word before=resolveCoordinate(event.optJSONObject("before"));
        Word after=resolveCoordinate(event.optJSONObject("after"));
        Word start=resolve(event);
        int a=before==null?-1:scope.indexOf(before),b=after==null?-1:scope.indexOf(after);
        if(a<0||b<=a+1||start==null||scope.indexOf(start)!=a+1)return;
        if(!liveCovered(before)||!liveCovered(after))return;
        for(Word word:live.keySet()){
            int i=scope.indexOf(word);
            if(i<=a||i>=b)continue;
            JSONObject l=live.get(word),v=verdicts.get(word);
            if(v!=null&&Boolean.FALSE.equals(v.opt("correct"))&&
                    Boolean.FALSE.equals(l.opt("covered"))&&"delete".equals(l.optString("operation"))&&
                    visible.remove(word))visibleRevision++;
        }
    }

    private boolean liveCovered(Word word){
        JSONObject status=live.get(word);
        return status!=null&&Boolean.TRUE.equals(status.opt("covered"));
    }

    private Word resolveCoordinate(JSONObject coord){
        return coord==null?null:scope.resolve(coord.optInt("surah",-1),coord.optInt("ayah",-1),coord.optInt("word",-1));
    }

    private Word resolve(JSONObject detail) {
        JSONObject coord = detail.optJSONObject("location");
        if (coord == null) return null;
        return scope.resolve(coord.optInt("surah", -1), coord.optInt("ayah", -1), coord.optInt("word", -1));
    }

    long previewRevision() { return previewRevision; }
    long visibleRevision() { return visibleRevision; }
    Set<Word> visible() { return view; }
    /** Review completeness follows the actual native Mushaf projection, not the
     * compatibility position stream. Unrecognized words do not become faults. */
    boolean reviewComplete(){return matched&&visible.containsAll(scope.words());}
    boolean hasLiveEvidence(){return !live.isEmpty();}
    boolean hasSpeechEvidence(){return speechEvidence;}
    boolean reachedNativeEnd(){
        return !finalizing&&liveCovered(scope.words().get(scope.words().size()-1));
    }
    /** The native bridge confirms a fully deleted bounded run before emitting SKIPPED_PASSAGE.
     * Keep each qualified exact word separately actionable in page review; do not infer missing
     * constituents or let a retry of the anchor clear a whole run. */
    List<Event> pageReports(int page,List<Event> reports){
        List<Event> result=new ArrayList<>();
        for(Event e:reports){
            if(e.category==Category.SKIPPED_PASSAGE&&e.verdict==Verdict.SIGNALLED&&e.nativeDiagnostics!=null){
                try{
                    Map<Word,JSONArray> byWord=new LinkedHashMap<>();
                    JSONArray details=new JSONArray(e.nativeDiagnostics);
                    for(int i=0;i<details.length();i++){
                        JSONObject d=details.optJSONObject(i);
                        Word w=d==null?null:resolve(d);
                        if(w!=null&&w.page==page)byWord.computeIfAbsent(w,k->new JSONArray()).put(d);
                    }
                    for(Map.Entry<Word,JSONArray> row:byWord.entrySet()){
                        Event exact=report(row.getKey(),Category.OMITTED_WORD,false,row.getValue(),":page-omission");
                        if(VoiceCorrectionLevel.diagnosticFor(exact)!=null)result.add(exact);
                    }
                    continue;
                }catch(org.json.JSONException malformed){/* preserve old report if it cannot be projected */}
            }
            if(e.word.page==page)result.add(e);
        }
        return result;
    }
    /** Page-local coverage gap, not an acoustic verdict. No manufactured phoneme. */
    List<Event> pageVerifications(int page,List<Event> reports){return pageVerifications(page,reports,true);}
    List<Event> pageVerifications(int page,List<Event> reports,boolean requestedPageEnd){
        if(!finalizing||!matched||generation<0)return Collections.emptyList();
        int lastObserved=-1;
        for(Word w:visible)if(w.page==page)lastObserved=Math.max(lastObserved,scope.indexOf(w));
        for(Word w:live.keySet())if(w.page==page&&liveCovered(w))lastObserved=Math.max(lastObserved,scope.indexOf(w));
        for(Event e:reports)if(e.word.page==page&&VoiceCorrectionLevel.diagnosticFor(e)!=null)
            lastObserved=Math.max(lastObserved,scope.indexOf(e.word));
        Set<Word> faults=new LinkedHashSet<>();
        for(Event e:reports)if(VoiceCorrectionLevel.diagnosticFor(e)!=null)faults.add(e.word);
        List<Event> result=new ArrayList<>();
        for(Word w:scope.wordsOnPage(page)){
            if(faults.contains(w)||!VoicePageReviewPolicy.eligibleVerification(scope.indexOf(w),lastObserved,requestedPageEnd))continue;
            JSONObject v=verdicts.get(w);
            boolean unresolved=!visible.contains(w);
            if(v!=null&&Boolean.FALSE.equals(v.opt("correct"))){
                String kind=v.optString("kind");
                if("normal".equals(kind)||"tashkeel".equals(kind)){
                    // A final signal that is contradicted by a covered live correct
                    // completion is not a new phonetic fault or a missing word.
                    JSONObject before=live.get(w);
                    unresolved|=before==null||!Boolean.TRUE.equals(before.opt("covered"))||!"correct".equals(before.optString("kind"));
                }
            }
            if(!unresolved)continue;
            try{
                JSONObject state=new JSONObject().put("reviewState","unverified_recognition")
                    .put("location",new JSONObject().put("surah",w.surah).put("ayah",w.ayah).put("word",w.index));
                result.add(report(w,Category.NATIVE_PRONUNCIATION,true,new JSONArray().put(state),":verification"));
            }catch(org.json.JSONException impossible){throw new IllegalStateException(impossible);}
        }
        return result;
    }
    JSONArray unlocated() { return unlocated; }
    Boolean retryAccepted() { return retryAccepted; }
    boolean hasMatch() { return matched; }

    List<Event> preview() {
        if (finalizing) return Collections.emptyList();
        List<Event> reports = new ArrayList<>();
        for (Map.Entry<Word, JSONObject> entry : live.entrySet()) {
            JSONObject status = entry.getValue();
            if (isSignal(status))
                reports.add(report(entry.getKey(), category(status.optString("kind")), false, new JSONArray().put(status)));
        }
        return reports;
    }

    List<Event> finalReports(List<Event> lexical) {
        return finalReports(lexical, Collections.emptyMap());
    }

    List<Event> finalReports(List<Event> lexical, Map<String,List<Word>> verifiedBounds) {
        if (!matched) return Collections.emptyList();
        // Lexical evidence and acoustic evidence have different meanings.
        // Keep both, without letting a lexical verdict promote unrelated phonemes.
        List<Event> reports = new ArrayList<>();
        Map<String,JSONArray> constituents = new LinkedHashMap<>();
        for (Map.Entry<Word, JSONArray> entry : diagnostics.entrySet()) {
            Word word = entry.getKey();
            JSONArray details = entry.getValue();
            Set<String> seen = new LinkedHashSet<>();
            for (int i = 0; i < details.length(); i++) {
                JSONObject detail = details.optJSONObject(i);
                if (detail == null) continue;
                String identity = diagnosticIdentity(detail);
                if (!seen.add(identity)) continue;
                Event omission = enclosingOmission(word, detail, lexical, verifiedBounds);
                if (omission != null) {
                    constituents.computeIfAbsent(omission.id, ignored -> new JSONArray()).put(detail);
                    continue;
                }
                reports.add(report(word, category(detail.optString("kind")), false,
                    new JSONArray().put(detail), ":diagnostic:" + identity));
            }
        }
        // Preserve the original lexical identity and verdict, plus all constituent
        // native evidence. It is one learning incident, not one per deleted sound.
        List<Event> result = new ArrayList<>();
        for (Event e : lexical) {
            Event scoped=e.sessionOnlyVoice();
            JSONArray details=constituents.get(e.id);
            if(details!=null)scoped=scoped.withVoiceEngine(HEEKMA_ENGINE).withNativeDiagnostics(details.toString(),generation);
            result.add(scoped);
        }
        result.addAll(reports);
        return result;
    }

    private Event enclosingOmission(Word word, JSONObject detail, List<Event> lexical,
            Map<String,List<Word>> verifiedBounds) {
        // An absent or covered native word is not evidence for this grouping.
        if (!"delete".equals(detail.optString("operation")) ||
                !detail.has("covered") || detail.optBoolean("covered", true)) return null;
        int target=scope.indexOf(word);
        if(target<0)return null;
        for(Event e:lexical){
            if(e.verdict!=Verdict.SIGNALLED)continue;
            if(e.category!=Category.OMITTED_WORD&&e.category!=Category.SKIPPED_PASSAGE)continue;
            List<Word> bounds=verifiedBounds.get(e.id);
            if(bounds==null||bounds.size()!=2)continue;
            int before=scope.indexOf(bounds.get(0)),after=scope.indexOf(bounds.get(1)),anchor=scope.indexOf(e.word);
            if(before<0||after<0||anchor!=before+1||target<=before||target>=after)continue;
            if(e.category==Category.OMITTED_WORD&&(target!=anchor||after!=anchor+1))continue;
            return e;
        }
        return null;
    }

    /** Exact semantic identity, independent of JSON key order and UI projection.
     * Different native phoneme offsets/operations/rules remain distinct.
     * No fabricated occurrence when identical raw diagnostics are retransmitted. */
    static String diagnosticIdentity(JSONObject detail) {
        StringBuilder canonical = new StringBuilder();
        Set<String> keys = new TreeSet<>();
        detail.keys().forEachRemaining(keys::add);
        keys.remove("covered");
        keys.remove("nativeVerdict");
        keys.remove("liveVerdict");
        // Presentation enrichment cannot change the identity of the original signal.
        keys.remove("expectedUnit");
        keys.remove("detectedUnit");
        keys.remove("referenceEvidence");
        for (String key : keys) {
            canonical.append(JSONObject.quote(key)).append(':');
            appendCanonical(canonical, detail.opt(key));
            canonical.append(';');
        }
        return UUID.nameUUIDFromBytes(canonical.toString().getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static void appendCanonical(StringBuilder out, Object value) {
        if (value == null || value == JSONObject.NULL) { out.append("null"); return; }
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            Set<String> keys = new TreeSet<>();
            object.keys().forEachRemaining(keys::add);
            out.append('{');
            for (String key : keys) {
                out.append(JSONObject.quote(key)).append(':');
                appendCanonical(out, object.opt(key));
                out.append(',');
            }
            out.append('}');
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            out.append('[');
            for (int i = 0; i < array.length(); i++) {
                appendCanonical(out, array.opt(i));
                out.append(',');
            }
            out.append(']');
        } else if (value instanceof String) out.append(JSONObject.quote((String) value));
        else out.append(value.toString());
    }

    private Event report(Word word, Category category, boolean uncertain, JSONArray details) {
        return report(word, category, uncertain, details, "");
    }

    private Event report(Word word, Category category, boolean uncertain, JSONArray details, String suffix) {
        return Event.voice("hikma:" + take + ":" + word.surah + ":" + word.ayah + ":" + word.index + suffix,
                session, mode, started, word, category, uncertain, false)
            .withVoiceEngine(HEEKMA_ENGINE).sessionOnlyVoice()
            .withNativeDiagnostics(details.toString(), generation);
    }

    private static boolean isSignal(JSONObject status) {
        String kind = status.optString("kind");
        return !kind.isEmpty() && !"correct".equals(kind);
    }

    private static Category category(String kind) {
        if ("tajweed".equals(kind)) return Category.NATIVE_TAJWEED;
        if ("tashkeel".equals(kind)) return Category.NATIVE_VOWEL;
        return Category.NATIVE_PRONUNCIATION;
    }
}

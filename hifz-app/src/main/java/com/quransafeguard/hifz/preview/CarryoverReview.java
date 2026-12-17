package com.quransafeguard.hifz.preview;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Projects drained Quran Tarteel evidence onto the frozen Haafidh word scope. */
final class CarryoverReview {
    final List<Event> reports = new ArrayList<>();
    final JSONArray remainingEvidence = new JSONArray();
    final Set<Word> recognized = new HashSet<>();

    CarryoverReview(VoiceWordScope scope, JSONObject batch, Set<Word> observed,
                    String session, String take, String mode, boolean pageEnd) throws JSONException {
        if (!"v4_carryover_final".equals(batch.getString("type"))) throw new JSONException("Carryover result");
        int generation = batch.getInt("generation");
        JSONArray nativeWords = batch.getJSONArray("diagnostics");
        Set<Word> explicitGaps = new HashSet<>();
        Instant now = Instant.now();
        int last = -1;
        for (int i = 0; i < nativeWords.length(); i++) {
            JSONObject nativeWord = nativeWords.getJSONObject(i);
            if (!"quran_tarteel".equals(nativeWord.getString("source"))) throw new JSONException("Carryover source");
            JSONObject loc = nativeWord.getJSONObject("location");
            Word word = scope.resolve(loc.getInt("surah"), loc.getInt("ayah"), loc.getInt("word"));
            String verdict = nativeWord.getString("verdict");
            if (word == null || "skipped".equals(verdict)) {
                if (word != null) {
                    explicitGaps.add(word);
                    last = Math.max(last, scope.indexOf(word));
                }
                remainingEvidence.put(nativeWord);
                continue;
            }
            if (!"correct".equals(verdict) && !"tajweedWarning".equals(verdict)) throw new JSONException("Native verdict");
            last = Math.max(last, scope.indexOf(word));
            if (observed.contains(word)) recognized.add(word);
            JSONArray errors = nativeWord.optJSONArray("errors");
            if (errors == null || errors.length() == 0) continue;
            for (int j = 0; j < errors.length(); j++) {
                JSONObject nativeError = errors.getJSONObject(j);
                JSONObject diagnostic = new JSONObject(nativeError.toString()).put("location", loc)
                    .put("source", "quran_tarteel").put("sourceWordId", nativeWord.getInt("sourceWordId"))
                    .put("sourceWordIndex", nativeWord.getInt("sourceWordIndex")).put("verdict", verdict)
                    .put("startTimestamp", nativeWord.get("startTimestamp")).put("endTimestamp", nativeWord.get("endTimestamp"));
                Category category = category(diagnostic);
                if (category == null) {
                    remainingEvidence.put(diagnostic);
                } else {
                    diagnostic.put("kind", nativeError.getString("category"));
                    reports.add(report(take + ":native:" + i + ":" + j, session, mode, now, word,
                        category, false, diagnostic, generation));
                }
            }
        }
        // A manual stop without any native positional evidence is unevaluated.
        // On page end all remaining gaps are actionable without creating faults.
        for (Word word : scope.words()) {
            if (recognized.contains(word)) continue;
            if (!explicitGaps.contains(word)
                && !VoicePageReviewPolicy.eligibleVerification(scope.indexOf(word), last, pageEnd)) continue;
            JSONObject neutral = new JSONObject().put("reviewState", "unverified_recognition")
                .put("nativeState", explicitGaps.contains(word) ? "skipped" : "unrecognized")
                .put("location", new JSONObject().put("surah", word.surah).put("ayah", word.ayah).put("word", word.index));
            reports.add(report(take + ":verify:" + scope.indexOf(word), session, mode, now, word,
                Category.NATIVE_PRONUNCIATION, true, neutral, generation));
        }
    }

    static Category category(JSONObject diagnostic) {
        String kind = diagnostic.optString("category");
        if ("normal".equals(kind)) return Category.NATIVE_PRONUNCIATION;
        if ("tashkeel".equals(kind)) return Category.NATIVE_VOWEL;
        if ("tajweed".equals(kind)) return Category.NATIVE_TAJWEED;
        return null;
    }

    static Word location(VoiceWordScope scope, JSONObject nativeWord) throws JSONException {
        JSONObject loc = nativeWord.getJSONObject("location");
        return scope.resolve(loc.getInt("surah"), loc.getInt("ayah"), loc.getInt("word"));
    }

    static boolean selected(JSONObject diagnostic, boolean full) {
        Category category=category(diagnostic);
        if(category==null)return false;
        if(full)return true;
        if(!"replace".equals(diagnostic.optString("operation")))return false;
        // The native normal/replace row is emitted by the consonant comparison.
        if(category==Category.NATIVE_PRONUNCIATION)return true;
        if(category!=Category.NATIVE_VOWEL)return false;
        // Native tashkeel also describes vowel changes on madd spans. An
        // Essential substitution must contain one different short vowel on
        // each side of the native phoneme pair.
        String expected=diagnostic.optString("expectedPh");
        String actual=diagnostic.optString("predictedPh");
        String expectedVowels=expected.replaceAll("[^aiu]","");
        String actualVowels=actual.replaceAll("[^aiu]","");
        return expectedVowels.length()==1&&actualVowels.length()==1
            &&!expectedVowels.equals(actualVowels)
            &&expected.replaceAll("[aiu]","").equals(actual.replaceAll("[aiu]",""));
    }

    static boolean acceptsRetry(VoiceWordScope scope, JSONObject batch, Word target, boolean full) throws JSONException {
        JSONArray nativeWords = batch.getJSONArray("diagnostics");
        Set<Integer> sourceGroups = new HashSet<>();
        for (int i = 0; i < nativeWords.length(); i++) {
            JSONObject word = nativeWords.getJSONObject(i);
            if (!target.equals(location(scope, word))) continue;
            String verdict=word.getString("verdict");
            if (!"correct".equals(verdict)&&!"tajweedWarning".equals(verdict)) return false;
            JSONArray errors=word.optJSONArray("errors");
            if("tajweedWarning".equals(verdict)&&(errors==null||errors.length()==0))return false;
            for(int j=0;errors!=null&&j<errors.length();j++)
                if(selected(errors.getJSONObject(j),full))return false;
            sourceGroups.add(word.getInt("sourceWordIndex"));
        }
        // 15:7 starts with two native groups for one written word.
        int expected = target.surah == 15 && target.ayah == 7 && target.index == 1 ? 2 : 1;
        return sourceGroups.size() == expected;
    }

    private static Event report(String id, String session, String mode, Instant now, Word word,
                                Category category, boolean neutral, JSONObject row, int generation) {
        return Event.voice(id, session, mode, now, word, category, neutral, false).sessionOnlyVoice()
            .withVoiceEngine(CARRYOVER_ENGINE).withNativeDiagnostics(new JSONArray().put(row).toString(), generation);
    }
}

package com.quransafeguard.hifz.preview;

import java.time.Instant;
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
    private boolean finalizing;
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
        if (!"native_words".equals(type) && !"native_final".equals(type)
                && !"native_diagnostic".equals(type)) return false;
        int incoming = event.optInt("generation", -1);
        if (incoming < 0 || generation >= 0 && generation != incoming) return true;
        generation = incoming;
        if ("native_diagnostic".equals(type)) {
            JSONObject detail = event.optJSONObject("diagnostic");
            if (finalizing && detail != null) {
                Word word = resolve(detail);
                if (word == null) unlocated.put(detail);
                else {
                    JSONObject verdict = verdicts.get(word);
                    if (verdict != null) {
                        try {
                            detail.put("covered", verdict.optBoolean("covered"));
                            detail.put("nativeVerdict", verdict);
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
            if(event.has("retryAccepted"))retryAccepted=event.optBoolean("retryAccepted");
            if (!visible.isEmpty()) visibleRevision++;
            if (live.values().stream().anyMatch(NativeRecitation::isSignal)) previewRevision++;
            visible.clear();
            live.clear();
        }
        JSONArray words = event.optJSONArray("words");
        if (words == null || finalizing == "native_words".equals(type)) return true;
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
            boolean changed = status.optBoolean("covered") ? visible.add(word) : visible.remove(word);
            if (changed) visibleRevision++;
        }
        return true;
    }

    private Word resolve(JSONObject detail) {
        JSONObject coord = detail.optJSONObject("location");
        if (coord == null) return null;
        return scope.resolve(coord.optInt("surah", -1), coord.optInt("ayah", -1), coord.optInt("word", -1));
    }

    long previewRevision() { return previewRevision; }
    long visibleRevision() { return visibleRevision; }
    Set<Word> visible() { return view; }
    JSONArray unlocated() { return unlocated; }
    Boolean retryAccepted() { return retryAccepted; }

    List<Event> preview() {
        List<Event> reports = new ArrayList<>();
        for (Map.Entry<Word, JSONObject> entry : live.entrySet()) {
            JSONObject status = entry.getValue();
            if (isSignal(status))
                reports.add(report(entry.getKey(), category(status.optString("kind")), true, new JSONArray().put(status)));
        }
        return reports;
    }

    List<Event> finalReports(List<Event> lexical) {
        if (!finalizing) return lexical;
        Map<Word, Event> lexicalAt = new LinkedHashMap<>();
        List<Event> reports = new ArrayList<>();
        for (Event event : lexical) {
            if (diagnostics.containsKey(event.word)) lexicalAt.putIfAbsent(event.word, event);
            else reports.add(event);
        }
        for (Map.Entry<Word, JSONArray> entry : diagnostics.entrySet()) {
            Word word = entry.getKey();
            JSONObject status = verdicts.get(word);
            Event existing = lexicalAt.get(word);
            Category category = existing == null
                ? category(status == null ? entry.getValue().optJSONObject(0).optString("kind")
                    : status.optString("kind"))
                : existing.category;
            // Acoustic diagnostics remain session-local machine signals. A
            // native delete by itself cannot establish a memorization incident.
            boolean uncertain = existing == null || existing.verdict == Verdict.UNCERTAIN;
            reports.add(report(word, category, uncertain, entry.getValue()));
        }
        return reports;
    }

    private Event report(Word word, Category category, boolean uncertain, JSONArray details) {
        return Event.voice("hikma:" + take + ":" + word.surah + ":" + word.ayah + ":" + word.index,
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

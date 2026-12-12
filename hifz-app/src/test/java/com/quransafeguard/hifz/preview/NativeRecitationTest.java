package com.quransafeguard.hifz.preview;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;
import static org.junit.Assert.*;

public class NativeRecitationTest {
    @Test public void onlyCoveredCompletionsRevealAndFinalVerdictReplacesLiveState() throws Exception {
        NativeRecitation take = take();
        JSONObject pending = status(1, "correct", true).put("event", "current");
        JSONObject pronounced = status(2, "normal", true).put("event", "completed");
        JSONObject skipped = status(3, "normal", false).put("event", "completed");
        take.accept(event("native_words").put("words", new JSONArray(Arrays.asList(pending, pronounced, skipped))));
        assertEquals(Collections.singleton(new Word(5, 2, 20, 2)), take.visible());
        assertEquals(2, take.preview().size());
        take.accept(event("native_final").put("available", true));
        take.accept(event("native_final").put("words", new JSONArray().put(status(1, "correct", true))));
        take.accept(event("native_words").put("words", new JSONArray().put(pronounced)));
        assertEquals(Collections.singleton(new Word(5, 2, 20, 1)), take.visible());
        assertTrue(take.preview().isEmpty());
    }

    @Test public void keepsMultipleDiagnosticsAndRejectsStaleGenerationWithoutGuessingLocation() throws Exception {
        NativeRecitation take = take();
        take.accept(event("native_final").put("available", true));
        take.accept(event("native_final").put("words", new JSONArray().put(status(1, "tashkeel", true))));
        take.accept(event("native_diagnostic").put("diagnostic", status(1, "tashkeel", true).put("operation", "delete")));
        take.accept(event("native_diagnostic").put("diagnostic", status(1, "tajweed", true).put("expectedLen", 2)));
        take.accept(event("native_diagnostic").put("diagnostic", status(4, "normal", true)));
        take.accept(event("native_diagnostic").put("generation", 5).put("diagnostic", status(2, "normal", true)));
        List<Event> reports = take.finalReports(Collections.emptyList());
        assertEquals(1, reports.size());
        Event report = reports.get(0);
        assertEquals(Category.NATIVE_VOWEL, report.category);
        assertEquals(Verdict.UNCERTAIN, report.verdict);
        assertTrue(report.sessionOnly);
        assertEquals(2, new JSONArray(report.nativeDiagnostics).length());
        assertEquals(1, take.unlocated().length());
        assertEquals(4, report.nativeGeneration);
    }

    @Test public void journalRoundTripKeepsNativeDetailsAndAcknowledgementLocal() {
        java.time.Instant time = java.time.Instant.parse("2026-12-12T17:00:00Z");
        Word word = new Word(5, 2, 20, 3);
        Event older = Event.voice("historical", "older", "ACTIVE_REVIEW", time, word,
            Category.OMITTED_WORD, true, false);
        Event nativeReport = Event.voice("native", "current", "ACTIVE_REVIEW", time, word,
            Category.NATIVE_VOWEL, true, false).withVoiceEngine(HEEKMA_ENGINE).sessionOnlyVoice()
            .withNativeDiagnostics("[{\"operation\":\"delete\",\"kind\":\"tashkeel\"}]", 4);
        Event acknowledgement = Event.decision("ack", "current", "ACTIVE_REVIEW", time.plusSeconds(1),
            nativeReport.id, Verdict.ACKNOWLEDGED);
        String json = RecitationJournalStore.encode(Arrays.asList(older, nativeReport, acknowledgement));
        List<Event> restored = RecitationJournalStore.decode(json);
        assertTrue(older.same(restored.get(0)));
        assertTrue(nativeReport.same(restored.get(1)));
        Snapshot projection = RecitationJournal.project(restored, time.plusSeconds(2));
        assertEquals(Verdict.ACKNOWLEDGED, projection.verdicts.get(nativeReport.id));
        assertTrue(projection.assistance.isEmpty());
    }

    private static JSONObject status(int index, String kind, boolean covered) throws Exception {
        return new JSONObject().put("kind", kind).put("covered", covered).put("location",
            new JSONObject().put("surah", 2).put("ayah", 20).put("word", index));
    }

    private static JSONObject event(String type) throws Exception {
        return new JSONObject().put("type", type).put("generation", 4);
    }

    private static NativeRecitation take() {
        List<String> keys = Arrays.asList("2:20:1", "2:20:2", "2:20:3");
        List<WordGeometryRepository.WordBox> boxes = Arrays.asList(
            new WordGeometryRepository.WordBox(keys.get(0), 10, 10, 15, 15),
            new WordGeometryRepository.WordBox(keys.get(1), 15, 10, 20, 15),
            new WordGeometryRepository.WordBox(keys.get(2), 20, 10, 25, 15));
        return new NativeRecitation(VoiceWordScope.freeze(Collections.singletonMap(5, boxes), keys),
            "session", "take", "ACTIVE_REVIEW");
    }
}

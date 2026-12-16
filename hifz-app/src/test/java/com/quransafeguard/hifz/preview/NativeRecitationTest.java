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

    @Test public void finalIncorrectAlignmentPreservesCorrectCompletionAndBoundedSkipDisplay() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_words").put("words",new JSONArray(Arrays.asList(
            status(1,"correct",true).put("event","completed"),
            status(2,"normal",false).put("event","completed").put("operation","delete"),
            status(3,"correct",true).put("event","completed")))));
        assertEquals(new java.util.HashSet<>(Arrays.asList(new Word(5,2,20,1),new Word(5,2,20,3))),take.visible());
        take.accept(event("native_final").put("available",true));
        take.accept(event("native_final").put("words",new JSONArray(Arrays.asList(
            status(1,"normal",false).put("correct",false),
            status(2,"normal",true).put("correct",false),
            status(3,"correct",true).put("correct",true)))));
        // A final covered isolated word may be genuine after repetition.
        assertEquals(3,take.visible().size());
        JSONObject skip=event("checker").put("errorClass","skipped_passage").put("state","uncertain")
            .put("before",status(1,"correct",true).getJSONObject("location"))
            .put("after",status(3,"correct",true).getJSONObject("location"))
            .put("location",status(2,"normal",false).getJSONObject("location"));
        // The controller must also receive the raw checker report.
        assertFalse(take.accept(skip));
        assertEquals(new java.util.HashSet<>(Arrays.asList(new Word(5,2,20,1),new Word(5,2,20,3))),take.visible());
        take.accept(event("native_diagnostic").put("diagnostic",status(2,"normal",true).put("operation","replace")));
        JSONObject raw=new JSONArray(take.finalReports(Collections.emptyList()).get(0).nativeDiagnostics).getJSONObject(0);
        assertTrue(raw.getBoolean("covered"));
        assertFalse(raw.getJSONObject("liveVerdict").getBoolean("covered"));
        assertFalse(VoiceCorrectionLevel.ESSENTIAL.includesDiagnostic(raw));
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
        assertEquals(2, reports.size());
        Event report = reports.get(0);
        assertEquals(Category.NATIVE_TAJWEED, reports.get(1).category);
        assertNotEquals(report.id,reports.get(1).id);
        assertEquals(Category.NATIVE_VOWEL, report.category);
        assertEquals(Verdict.SIGNALLED, report.verdict);
        assertTrue(report.sessionOnly);
        assertEquals(1, new JSONArray(report.nativeDiagnostics).length());
        assertEquals(1, new JSONArray(reports.get(1).nativeDiagnostics).length());
        assertEquals(1, take.unlocated().length());
        assertEquals(4, report.nativeGeneration);
    }

    @Test public void individualNativeAcknowledgementSurvivesJournalRestoration() throws Exception {
        NativeRecitation take = take();
        take.accept(event("native_final").put("available", true));
        take.accept(event("native_final").put("words", new JSONArray().put(status(1, "tajweed", true))));
        JSONObject first = status(1, "tajweed", true).put("operation", "replace").put("phPos", new JSONArray(Arrays.asList(3,4)));
        JSONObject second = status(1, "tajweed", true).put("operation", "replace").put("phPos", new JSONArray(Arrays.asList(5,6)));
        take.accept(event("native_diagnostic").put("diagnostic", first));
        take.accept(event("native_diagnostic").put("diagnostic", new JSONObject(first.toString())));
        take.accept(event("native_diagnostic").put("diagnostic", second));
        List<Event> reports = take.finalReports(Collections.emptyList());
        assertEquals(2, reports.size());
        assertNotEquals(reports.get(0).id, reports.get(1).id);
        assertEquals(reports.get(0).id, take.finalReports(Collections.emptyList()).get(0).id);
        java.time.Instant now = java.time.Instant.now().plusSeconds(1);
        List<Event> history = new java.util.ArrayList<>(reports);
        history.add(Event.decision("ack-first", "session", "ACTIVE_REVIEW", now, reports.get(0).id, Verdict.ACKNOWLEDGED));
        Snapshot restored = RecitationJournal.project(RecitationJournalStore.decode(RecitationJournalStore.encode(history)), now.plusSeconds(1));
        assertEquals(Verdict.ACKNOWLEDGED, restored.verdicts.get(reports.get(0).id));
        assertEquals(Verdict.SIGNALLED, restored.verdicts.get(reports.get(1).id));
        assertTrue(restored.assistance.isEmpty());
    }

    @Test public void identityIgnoresJsonKeyOrderAndDerivedCoverage() throws Exception {
        JSONObject a = new JSONObject().put("kind", "tajweed").put("expectedSymbol", "rr").put("covered", true);
        JSONObject b = new JSONObject().put("expectedSymbol", "rr").put("kind", "tajweed").put("covered", false);
        assertEquals(NativeRecitation.diagnosticIdentity(a), NativeRecitation.diagnosticIdentity(b));
        assertNotEquals(NativeRecitation.diagnosticIdentity(a), NativeRecitation.diagnosticIdentity(b.put("expectedSymbol", "r")));
    }

    @Test public void lexicalEvidenceDoesNotPromoteUnrelatedNativeDiagnostic() throws Exception {
        NativeRecitation take = take();
        take.accept(event("native_final").put("available", true));
        take.accept(event("native_diagnostic").put("diagnostic", status(1, "tajweed", true)));
        Event lexical = Event.voice("lexical", "session", "ACTIVE_REVIEW", java.time.Instant.now(),
            new Word(5, 2, 20, 1), Category.OMITTED_WORD, false, false).sessionOnlyVoice();
        List<Event> reports = take.finalReports(Collections.singletonList(lexical));
        assertEquals(2, reports.size());
        assertEquals(Category.OMITTED_WORD, reports.get(0).category);
        assertEquals(Verdict.SIGNALLED, reports.get(0).verdict);
        assertEquals(Category.NATIVE_TAJWEED, reports.get(1).category);
        assertEquals(Verdict.SIGNALLED, reports.get(1).verdict);
    }

    @Test public void provenOmissionGroupsOnlyItsUncoveredDeletedSounds() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_final").put("available",true));
        take.accept(event("native_final").put("words",new JSONArray(Arrays.asList(
            status(1,"correct",true),status(2,"normal",false),status(3,"correct",true)))));
        take.accept(event("native_diagnostic").put("diagnostic",status(2,"normal",false).put("operation","delete").put("expectedSymbol","ر")));
        take.accept(event("native_diagnostic").put("diagnostic",status(2,"tashkeel",false).put("operation","delete").put("expectedSymbol","َ")));
        take.accept(event("native_diagnostic").put("diagnostic",status(2,"normal",false).put("operation","replace")));
        take.accept(event("native_diagnostic").put("diagnostic",status(3,"normal",true).put("operation","delete")));
        Word before=new Word(5,2,20,1),omitted=new Word(5,2,20,2),after=new Word(5,2,20,3);
        Event lexical=Event.voice("omission","session","ACTIVE_REVIEW",java.time.Instant.now(),omitted,
            Category.OMITTED_WORD,false,false).withVoiceEngine(HEEKMA_ENGINE).sessionOnlyVoice();
        List<Event> reports=take.finalReports(Collections.singletonList(lexical),
            Collections.singletonMap(lexical.id,Arrays.asList(before,after)));
        assertEquals(3,reports.size());
        assertEquals(lexical.id,reports.get(0).id);
        assertEquals(Verdict.SIGNALLED,reports.get(0).verdict);
        assertEquals(2,new JSONArray(reports.get(0).nativeDiagnostics).length());
        assertEquals(Verdict.SIGNALLED,reports.get(1).verdict);
        assertEquals(after,reports.get(2).word);
        assertEquals(5,take.finalReports(Collections.singletonList(lexical)).size());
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

    @Test public void noMatchWithdrawsPreviewAndCannotBecomeZeroErrorEvaluation() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_words").put("words",new JSONArray()
            .put(status(1,"normal",true).put("event","completed"))));
        assertEquals(1,take.preview().size());
        take.accept(event("native_final").put("available",false));
        take.accept(event("native_diagnostic").put("diagnostic",status(1,"normal",true)));
        assertFalse(take.hasMatch());
        assertTrue(take.preview().isEmpty());
        assertTrue(take.visible().isEmpty());
        assertTrue(take.finalReports(Collections.emptyList()).isEmpty());
    }

    @Test public void nonlocalizedOccurrencesRemainDistinctExceptRetransmission() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_final").put("available",true));
        JSONObject first=new JSONObject().put("kind","future-kind").put("occurrence",0);
        take.accept(event("native_diagnostic").put("diagnostic",first));
        take.accept(event("native_diagnostic").put("diagnostic",new JSONObject(first.toString())));
        take.accept(event("native_diagnostic").put("diagnostic",new JSONObject(first.toString()).put("occurrence",1)));
        assertTrue(take.hasMatch());
        assertEquals(2,take.unlocated().length());
        assertTrue(take.finalReports(Collections.emptyList()).isEmpty());
    }

    @Test public void nativeAutocorrectionAfterOneOrTwoWordsLeavesNoCriticalFault() throws Exception {
        for(int restart:new int[]{1,2}){
            NativeRecitation take=take();
            take.accept(event("native_words").put("words",new JSONArray(Arrays.asList(
                status(1,"correct",true).put("event","completed"),
                status(2,"correct",true).put("event","completed"),
                status(3,"normal",false).put("event","completed").put("operation","delete")))));
            assertFalse(take.reviewComplete());
            // These are protocol fixtures: the official engine, not Haafidh,
            // must actually deliver the corrected recognition on a real take.
            JSONArray repeated=new JSONArray();
            for(int i=restart;i<=3;i++)
                repeated.put(status(i,"correct",true).put("event","completed"));
            take.accept(event("native_words").put("words",repeated));
            take.accept(event("native_final").put("available",true));
            take.accept(event("native_final").put("words",new JSONArray(Arrays.asList(
                status(1,"correct",true).put("correct",true),
                status(2,"correct",true).put("correct",true),
                status(3,"correct",true).put("correct",true)))));
            assertTrue(take.reviewComplete());
            assertEquals(3,take.visible().size());
            assertTrue(take.finalReports(Collections.emptyList()).isEmpty());
        }
    }

    @Test public void uncoveredNativeWordCannotBecomeACompletedReview() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_final").put("available",true));
        take.accept(event("native_final").put("words",new JSONArray(Arrays.asList(
            status(1,"correct",true).put("correct",true),
            status(2,"normal",false).put("correct",false),
            status(3,"correct",true).put("correct",true)))));
        assertFalse(take.reviewComplete());
        assertEquals(2,take.visible().size());
        // Uncovered is not by itself a fault: no fabricated diagnostic.
        assertTrue(take.finalReports(Collections.emptyList()).isEmpty());
    }

    @Test public void uncoveredWordProducesNeutralVerificationOnlyOnItsPage() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_final").put("available",true));
        take.accept(event("native_final").put("words",new JSONArray(Arrays.asList(
            status(1,"correct",true).put("correct",true),
            status(2,"normal",false).put("correct",false),
            status(3,"correct",true).put("correct",true)))));
        assertTrue(take.pageVerifications(6,Collections.emptyList()).isEmpty());
        List<RecitationJournal.Event> rows=take.pageVerifications(5,Collections.emptyList());
        assertEquals(1,rows.size());
        assertEquals(2,rows.get(0).word.index);
        assertTrue(VoiceCorrectionLevel.neutral(rows.get(0)));
        assertNull(VoiceCorrectionLevel.diagnosticFor(rows.get(0)));
    }

    @Test public void coveredNativeTajweedDoesNotCreateNeutralVerification() throws Exception {
        for(String name:new String[]{"Madd","Ghunnah"}){
            NativeRecitation take=take();
            take.accept(event("native_final").put("available",true));
            take.accept(event("native_final").put("words",new JSONArray(Arrays.asList(
                status(1,"correct",true).put("correct",true),
                status(2,"tajweed",true).put("correct",false),
                status(3,"correct",true).put("correct",true)))));
            take.accept(event("native_diagnostic").put("diagnostic",status(2,"tajweed",true)
                .put("phase","final").put("operation","replace")
                .put("refRules",new JSONArray().put(new JSONObject().put("nameEn",name)))));
            List<RecitationJournal.Event> reports=take.finalReports(Collections.emptyList());
            assertEquals(1,reports.size());
            assertFalse(VoiceFaultProfile.allows(VoiceFaultProfile.DEFAULT,reports.get(0)));
            assertTrue(VoiceFaultProfile.allows(VoiceFaultProfile.supportedMask(),reports.get(0)));
            assertTrue(take.pageVerifications(5,reports).isEmpty());
            assertTrue(take.reviewComplete());
        }
    }

    @Test public void nativeEndRequiresCoveredLastWordAndNoFinalization() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_words").put("words",new JSONArray().put(status(2,"correct",true).put("event","completed"))));
        assertFalse(take.reachedNativeEnd());
        take.accept(event("native_words").put("words",new JSONArray().put(status(3,"correct",true).put("event","completed"))));
        assertTrue(take.reachedNativeEnd());
        take.accept(event("native_final").put("available",true));
        assertFalse(take.reachedNativeEnd());
    }

    @Test public void partialStopDoesNotRequireUnreadTail() throws Exception {
        NativeRecitation take=take();
        take.accept(event("native_final").put("available",true));
        take.accept(event("native_final").put("words",new JSONArray(Arrays.asList(
            status(1,"correct",true).put("correct",true),
            status(2,"normal",false).put("correct",false),
            status(3,"normal",false).put("correct",false)))));
        assertTrue(take.pageVerifications(5,Collections.emptyList(),false).isEmpty());
        assertEquals(2,take.pageVerifications(5,Collections.emptyList(),true).size());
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

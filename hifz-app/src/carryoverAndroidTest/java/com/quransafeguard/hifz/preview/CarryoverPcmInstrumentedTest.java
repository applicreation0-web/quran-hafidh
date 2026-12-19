package com.quransafeguard.hifz.preview;

import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real public recitation through the app transport and official SDK on Android. */
public final class CarryoverPcmInstrumentedTest {
    @Test public void continuousFatihaReachesOrderedDrain() throws Exception {
        Bundle args = InstrumentationRegistry.getArguments();
        int folio = Integer.parseInt(args.getString("folio", "1"));
        String preset = args.getString("preset", "normal");
        int firstSurah = Integer.parseInt(args.getString("first_surah", "0"));
        int firstAyah = Integer.parseInt(args.getString("first_ayah",firstSurah==49?"1":"0"));
        int lastAyah = Integer.parseInt(args.getString("last_ayah","0"));
        boolean alafasy = "1".equals(args.getString("alafasy","0"));
        assertTrue(!alafasy || (folio==515&&firstSurah==49&&firstAyah==3&&lastAyah==3));
        int trailingMs = Integer.parseInt(args.getString("trailing_ms","0"));
        assertTrue("Only the explicitly staged anchors are allowed",
            firstSurah==0&&firstAyah==0 || folio==5&&firstSurah==2&&firstAyah==27
            || folio==515&&firstSurah==49&&(firstAyah==1||firstAyah==3||firstAyah==4));
        assertTrue(lastAyah==0 || folio==515&&firstSurah==49&&firstAyah==3&&lastAyah==3);
        assertTrue(trailingMs==0||trailingMs==1500);
        String witness="folio-"+folio+(firstSurah==0?"":"-from-"+firstSurah+"-"+firstAyah);
        if(lastAyah>0)witness+="-to-"+lastAyah;
        if(alafasy)witness+="-alafasy";
        byte[] rawPcm = fixture(witness+".pcm");
        byte[] pcm = Arrays.copyOf(rawPcm,rawPcm.length+trailingMs*32);
        JSONArray verses = new JSONArray(new String(fixture(witness+".json"), StandardCharsets.UTF_8));
        JSONObject passage = new JSONObject().put("v4ReferenceVerses", verses)
            .put("v4MatchingStrictness", preset);
        int expectedWords = 0;
        for (int i = 0; i < verses.length(); i++) expectedWords += verses.getJSONObject(i).getInt("words");
        if (folio == 1) assertEquals(29, expectedWords);
        if(folio==515&&firstSurah==49&&firstAyah==3){
            assertEquals("Only the requested verse(s) may enter the recovery witness",lastAyah==3?1:2,verses.length());
            assertEquals("Expected word scope",lastAyah==3?17:26,expectedWords);
            for(int i=0;i<verses.length();i++){
                assertEquals(49,verses.getJSONObject(i).getInt("surah"));
                assertEquals(firstAyah+i,verses.getJSONObject(i).getInt("ayah"));
            }
        }

        LinkedBlockingQueue<String> acks = new LinkedBlockingQueue<>();
        AtomicReference<VoiceInference> engine = new AtomicReference<>();
        AtomicReference<JSONObject> observation = new AtomicReference<>();
        AtomicReference<JSONObject> batch = new AtomicReference<>();
        try (ActivityScenario<SettingsActivity> activity = ActivityScenario.launch(SettingsActivity.class)) {
            try {
                activity.onActivity(a -> {
                    engine.set(VoiceInference.open(a, new VoiceInference.Callbacks() {
                        @Override public void ready() { acks.add("ready"); }
                        @Override public void started(int generation) { acks.add("start:" + generation); }
                        @Override public void frameDone(int generation) { acks.add("frame:" + generation); }
                        @Override public void event(int generation, String json) {
                            try {
                                JSONObject event = new JSONObject(json);
                                if ("v4_observed".equals(event.getString("type"))) observation.set(event);
                                if ("v4_carryover_final".equals(event.getString("type"))) batch.set(event);
                            } catch (Exception invalid) {
                                acks.add("invalid-event");
                            }
                        }
                        @Override public void finished(int generation, String data) { acks.add("drain:" + generation); }
                        @Override public void finishedWithoutEvaluation(int generation) { acks.add("unexpected-rating"); }
                        @Override public void failed(String code) { acks.add(code); }
                    }));
                    engine.get().initialize();
                });
                await(acks, "ready");
                activity.onActivity(a -> engine.get().start(1, passage));
                await(acks, "start:1");
                for (int offset = 0; offset < pcm.length; offset += 2560) {
                    byte[] frame = Arrays.copyOfRange(pcm, offset, Math.min(offset + 2560, pcm.length));
                    activity.onActivity(a -> engine.get().frame(1, frame));
                    await(acks, "frame:1");
                }
                long end = SystemClock.elapsedRealtime();
                activity.onActivity(a -> engine.get().end(1));
                await(acks, "drain:1");
                long elapsed = SystemClock.elapsedRealtime() - end;
                assertNotNull(batch.get());
                assertNotNull(observation.get());
                assertEquals(1, batch.get().getInt("generation"));
                JSONArray visible = observation.get().getJSONArray("words");
                JSONArray diagnostics = batch.get().getJSONArray("diagnostics");
                JSONObject lastVerse = verses.getJSONObject(verses.length() - 1);
                int lastSurah = lastVerse.getInt("surah");
                int terminalAyah = lastVerse.getInt("ayah");
                int lastWord = lastVerse.getInt("words");
                boolean lastObserved = false;
                for (int i = 0; i < visible.length(); i++) {
                    JSONObject word = visible.getJSONObject(i);
                    if (word.getInt("surah") == lastSurah && word.getInt("ayah") == terminalAyah
                            && word.getInt("word") == lastWord) lastObserved = true;
                }
                Bundle result = new Bundle();
                result.putInt("haafidh_carryover_words", visible.length());
                result.putInt("haafidh_carryover_expected", expectedWords);
                result.putInt("haafidh_carryover_native_events", diagnostics.length());
                result.putInt("haafidh_carryover_last_word", lastObserved ? 1 : 0);
                result.putLong("haafidh_carryover_pcm_ms", pcm.length / 32);
                result.putLong("haafidh_carryover_drain_ms", elapsed);
                int nativeSkippedCount = 0, consonants = 0, vowels = 0, other = 0;
                for (int i = 0; i < diagnostics.length(); i++) {
                    JSONObject event = diagnostics.getJSONObject(i);
                    if ("skipped".equals(event.getString("verdict"))) {
                        nativeSkippedCount++;
                        continue;
                    }
                    JSONArray errors = event.optJSONArray("errors");
                    for (int j = 0; errors != null && j < errors.length(); j++) {
                        JSONObject error = errors.getJSONObject(j);
                        String kind = error.getString("category");
                        if ("replace".equals(error.getString("operation")) && "normal".equals(kind)) consonants++;
                        else if ("replace".equals(error.getString("operation")) && "tashkeel".equals(kind)) vowels++;
                        else other++;
                    }
                }
                result.putInt("haafidh_carryover_skipped", nativeSkippedCount);
                result.putInt("haafidh_carryover_consonant_replacements", consonants);
                result.putInt("haafidh_carryover_vowel_replacements", vowels);
                result.putInt("haafidh_carryover_other_native_errors", other);
                if(folio==515||firstAyah!=0){
                    for(int i=0;i<verses.length();i++){
                        JSONObject verse=verses.getJSONObject(i);
                        int s=verse.getInt("surah"), a=verse.getInt("ayah");
                        int count=0, accepted=0;
                        for(int n=0;n<visible.length();n++){
                            JSONObject pw=visible.getJSONObject(n);
                            if(pw.getInt("surah")==s&&pw.getInt("ayah")==a)count++;
                        }
                        for(int n=0;n<diagnostics.length();n++){
                            JSONObject event=diagnostics.getJSONObject(n), location=event.getJSONObject("location");
                            if(location.getInt("surah")==s&&location.getInt("ayah")==a
                                    &&!"skipped".equals(event.getString("verdict")))accepted++;
                        }
                        result.putString("haafidh_sdk_ayah_"+s+"_"+a,
                            "expected="+verse.getInt("words")+" visible="+count+" native="+accepted);
                    }
                }
                InstrumentationRegistry.getInstrumentation().sendStatus(0, result);
                assertTrue("No native diagnostic event in the drained Fatiha take", diagnostics.length() > 0);
                // Compare coordinates for the public fixture. A native skipped verdict
                // is evidence to retain, not a successful recognition or a confirmed fault.
                for (int v = 0; v < verses.length(); v++) {
                    JSONObject verse = verses.getJSONObject(v);
                    int surah = verse.getInt("surah"), ayah = verse.getInt("ayah");
                    int words = verse.getInt("words");
                    for (int index = 1; index <= words; index++) {
                        boolean projected = false;
                        for (int i = 0; i < visible.length(); i++) {
                            JSONObject word = visible.getJSONObject(i);
                            if (word.getInt("surah") == surah && word.getInt("ayah") == ayah && word.getInt("word") == index) projected = true;
                        }
                        boolean recognized = false;
                        boolean skipped = false;
                        for (int i = 0; i < diagnostics.length(); i++) {
                            JSONObject event = diagnostics.getJSONObject(i);
                            JSONObject word = event.getJSONObject("location");
                            if (word.getInt("surah") != surah || word.getInt("ayah") != ayah
                                    || word.getInt("word") != index) continue;
                            switch (event.getString("verdict")) {
                                case "correct": case "tajweedWarning": recognized = true; break;
                                case "skipped": skipped = true; break;
                                default: fail("Unexpected native verdict");
                            }
                        }
                        String verdict = recognized ? "recognized" : skipped ? "skipped" : "missing";
                        if (!projected || !recognized) {
                            Bundle gap = new Bundle();
                            gap.putString("haafidh_carryover_coordinate", surah + ":" + ayah + ":" + index +
                                " native=" + verdict + " projected=" + projected);
                            InstrumentationRegistry.getInstrumentation().sendStatus(0, gap);
                        }
                        assertEquals("Mismatch at " + ayah + ":" + index, recognized, projected);
                    }
                }
                verifyLedger(batch.get(), visible, expectedWords, folio, firstSurah, firstAyah,lastAyah);
                if(folio==515&&firstSurah==49&&firstAyah==3)
                    assertEquals("Recovery must recognize all scoped words, not merely the terminal one",expectedWords,visible.length());
                if(folio==515)assertTrue("The isolated SDK witness reaches the terminal word",lastObserved);
                if (folio == 604) {
                    Set<Integer> recognizedSurahs = new HashSet<>();
                    for (int i = 0; i < visible.length(); i++) {
                        recognizedSurahs.add(visible.getJSONObject(i).getInt("surah"));
                    }
                    assertTrue("Missing recognized words after a surah transition",
                        recognizedSurahs.containsAll(Arrays.asList(112, 113, 114)));
                }
                if(folio == 1 && "normal".equals(preset))
                    assertTrue("Last word absent before the end acknowledgement", lastObserved);
            } finally {
                if (engine.get() != null) activity.onActivity(a -> engine.get().close());
            }
        }
    }

    /** Feeds the production PCM queue at acquisition cadence, independently of SDK ACKs. */
    @Test public void pageFiveAtAcquisitionCadence() throws Exception {
        byte[] pcm = fixture("folio-5.pcm");
        JSONArray verses = new JSONArray(new String(fixture("folio-5.json"), StandardCharsets.UTF_8));
        JSONObject passage = new JSONObject().put("v4ReferenceVerses", verses);
        LinkedBlockingQueue<String> completion = new LinkedBlockingQueue<>();
        AtomicReference<OfflineTilawa> capture = new AtomicReference<>();
        AtomicReference<JSONObject> finalBatch = new AtomicReference<>();
        AtomicReference<JSONArray> finalObservation = new AtomicReference<>();
        java.util.concurrent.atomic.AtomicLong inputEnded = new java.util.concurrent.atomic.AtomicLong();
        Set<Integer> liveAyahs = Collections.synchronizedSet(new HashSet<>());
        try (ActivityScenario<SettingsActivity> activity = ActivityScenario.launch(SettingsActivity.class)) {
            try {
                activity.onActivity(a -> {
                    var input = new java.io.ByteArrayInputStream(pcm);
                    long[] inputStarted = {-1};
                    capture.set(new OfflineTilawa(a, new android.widget.FrameLayout(a), new OfflineTilawa.Listener() {
                        @Override public void onStarted() {}
                        @Override public void onEvent(JSONObject event) {
                            if (!"v4_observed".equals(event.optString("type"))) return;
                            JSONArray words = event.optJSONArray("words");
                            finalObservation.set(words);
                            for (int i = 0; words != null && i < words.length() && inputEnded.get() == 0; i++)
                                liveAyahs.add(words.optJSONObject(i).optInt("ayah"));
                        }
                        @Override public void onFinished(JSONArray results) {
                            finalBatch.set(results.optJSONObject(0));
                            completion.add("finished");
                        }
                        @Override public void onFailure() {
                            completion.add(capture.get().lastFailureCode());
                        }
                    }, true, frame -> {
                        if (inputStarted[0] < 0) inputStarted[0] = SystemClock.elapsedRealtime();
                        int count = input.read(frame, 0, frame.length);
                        if (count < 0) {
                            inputEnded.set(SystemClock.elapsedRealtime());
                            return 0;
                        }
                        long due = inputStarted[0] + (pcm.length - input.available()) / 32;
                        long delay = due - SystemClock.elapsedRealtime();
                        if (delay > 0) SystemClock.sleep(delay);
                        return count;
                    }));
                    capture.get().start(passage, "code76-public-folio5", java.util.UUID.randomUUID().toString());
                });
                assertEquals("Missing or unexpected Android transport response", "finished",
                    completion.poll(120 + pcm.length / 32000, TimeUnit.SECONDS));
                assertTrue("Fixture reached EOF", inputEnded.get() > 0);
                assertNotNull(finalBatch.get());
                JSONArray visible = finalObservation.get();
                assertNotNull(visible);
                JSONObject last = verses.getJSONObject(verses.length() - 1);
                boolean lastObserved = false;
                for (int i = 0; i < visible.length(); i++) {
                    JSONObject word = visible.getJSONObject(i);
                    lastObserved |= word.getInt("surah") == last.getInt("surah")
                        && word.getInt("ayah") == last.getInt("ayah") && word.getInt("word") == last.getInt("words");
                }
                int expectedWords = 0;
                for (int i = 0; i < verses.length(); i++) expectedWords += verses.getJSONObject(i).getInt("words");
                int finalWordNativeEvents = 0;
                int finalWordNativeSkips = 0;
                int finalWordNativeCorrect = 0, finalWordNativeWarnings = 0;
                JSONArray diagnostics = finalBatch.get().getJSONArray("diagnostics");
                for (int i = 0; i < diagnostics.length(); i++) {
                    JSONObject event = diagnostics.getJSONObject(i);
                    JSONObject word = event.getJSONObject("location");
                    if (word.getInt("surah") != last.getInt("surah")
                            || word.getInt("ayah") != last.getInt("ayah")
                            || word.getInt("word") != last.getInt("words")) continue;
                    finalWordNativeEvents++;
                    String verdict = event.getString("verdict");
                    if ("skipped".equals(verdict)) finalWordNativeSkips++;
                    if ("correct".equals(verdict)) finalWordNativeCorrect++;
                    if ("tajweedWarning".equals(verdict)) finalWordNativeWarnings++;
                }
                long drainMs = SystemClock.elapsedRealtime() - inputEnded.get();
                Bundle result = new Bundle();
                result.putLong("haafidh_carryover_pcm_ms", pcm.length / 32);
                result.putLong("haafidh_carryover_drain_ms", drainMs);
                result.putInt("haafidh_carryover_words", visible.length());
                result.putInt("haafidh_carryover_expected", expectedWords);
                result.putInt("haafidh_carryover_live_ayah_27", liveAyahs.contains(27) ? 1 : 0);
                result.putInt("haafidh_carryover_last_word_native_events", finalWordNativeEvents);
                result.putInt("haafidh_carryover_last_word_native_skips", finalWordNativeSkips);
                result.putInt("haafidh_carryover_last_word_native_correct", finalWordNativeCorrect);
                result.putInt("haafidh_carryover_last_word_native_warnings", finalWordNativeWarnings);
                result.putInt("haafidh_carryover_last_word", lastObserved ? 1 : 0);
                InstrumentationRegistry.getInstrumentation().sendStatus(0, result);
                verifyLedger(finalBatch.get(), visible, expectedWords, 5, 0, 0, 0);
                assertTrue("No live projection in 2:27", liveAyahs.contains(27));
                assertTrue("Folio 5 last word absent from final observation", lastObserved);
                assertTrue("Folio 5 last word requires a non-skip native verdict",
                    finalWordNativeCorrect + finalWordNativeWarnings > 0);
                assertTrue("EOF to final SDK result exceeds five seconds", drainMs <= 5000);
            } finally {
                if (capture.get() != null) activity.onActivity(a -> capture.get().close());
            }
        }
    }

    private static void verifyLedger(JSONObject batch, JSONArray visible, int expectedWords, int folio,
            int firstSurah,int firstAyah,int lastAyah) throws Exception {
        List<WordGeometryRepository.WordBox> boxes = WordGeometryRepository.shared(
            InstrumentationRegistry.getInstrumentation().getTargetContext()).wordsForPage(folio);
        List<String> keys = new ArrayList<>();
        for (WordGeometryRepository.WordBox box : boxes)
            if(firstSurah==0 || box.surah==firstSurah && box.ayah>=firstAyah && (lastAyah==0 || box.ayah<=lastAyah)) keys.add(box.key);
        VoiceWordScope scope = VoiceWordScope.freeze(Collections.singletonMap(folio, boxes), keys);
        assertEquals(expectedWords, scope.words().size());
        Set<RecitationJournal.Word> observed = new HashSet<>();
        for (int i = 0; i < visible.length(); i++) {
            JSONObject location = visible.getJSONObject(i);
            RecitationJournal.Word word = scope.resolve(location.getInt("surah"), location.getInt("ayah"),
                location.getInt("word"));
            assertNotNull(word);
            assertTrue(observed.add(word));
        }
        // Both readers use this projection from the same real drain.
        for (String mode : new String[]{"MASKED_READING", "ACTIVE_REVIEW"}) {
            CarryoverReview review = new CarryoverReview(scope, batch, observed,
                "instrumentation", mode, mode, true);
            assertEquals(observed, review.recognized);
            Set<RecitationJournal.Word> neutral = new HashSet<>();
            for (RecitationJournal.Event event : review.reports) {
                assertTrue(scope.indexOf(event.word) >= 0);
                assertEquals(RecitationJournal.CARRYOVER_ENGINE, event.engine);
                if (VoiceCorrectionLevel.neutral(event)) neutral.add(event.word);
                else assertNotNull(VoiceCorrectionLevel.diagnosticFor(event));
            }
            assertEquals(expectedWords - observed.size(), neutral.size());
            assertTrue(Collections.disjoint(neutral, observed));
            List<RecitationJournal.Event> restored = RecitationJournalStore.decode(
                RecitationJournalStore.encode(review.reports));
            assertEquals(review.reports.size(), restored.size());
            for(int i=0;i<restored.size();i++)assertTrue(restored.get(i).same(review.reports.get(i)));
        }
        Bundle result = new Bundle();
        result.putInt("haafidh_carryover_neutral_words", expectedWords - observed.size());
        InstrumentationRegistry.getInstrumentation().sendStatus(0, result);
    }

    private static void await(LinkedBlockingQueue<String> acks, String expected) throws InterruptedException {
        assertEquals("Missing or unexpected Android transport response", expected, acks.poll(120, TimeUnit.SECONDS));
    }

    private static byte[] fixture(String filename) throws Exception {
        try (InputStream input = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(filename);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int length;
            while ((length = input.read(buffer)) != -1) bytes.write(buffer, 0, length);
            return bytes.toByteArray();
        }
    }
}

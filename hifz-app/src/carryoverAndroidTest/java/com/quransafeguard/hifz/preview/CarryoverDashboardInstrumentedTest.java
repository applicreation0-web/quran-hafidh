package com.quransafeguard.hifz.preview;

import android.widget.Button;
import androidx.test.core.app.ActivityScenario;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import static com.quransafeguard.hifz.preview.RecitationJournal.*;
import static org.junit.Assert.*;

/** Exercises presentation and journal decisions with fixed inputs, without audio or inference. */
public final class CarryoverDashboardInstrumentedTest {
    @Test public void opensAndClearsTheSameFinalReportsInBothModes() throws Exception {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            for (String mode : new String[]{"MASKED_READING", "ACTIVE_REVIEW"}) {
                String session = UUID.randomUUID().toString();
                List<Event> reports = List.of(
                    report(session, mode, new Word(2, 2, 1, 1), "normal", Category.NATIVE_PRONUNCIATION),
                    report(session, mode, new Word(2, 2, 2, 1), "tashkeel", Category.NATIVE_VOWEL),
                    report(session, mode, new Word(2, 2, 2, 2), null, Category.NATIVE_PRONUNCIATION));
                scenario.onActivity(activity -> {
                    assertTrue(VoiceCorrectionLevel.ESSENTIAL.save(activity));
                    RecitationJournalStore journal = new RecitationJournalStore(activity);
                    assertTrue(journal.append(reports));
                    List<Event> pending = VoiceQuickReview.pending(activity, reports);
                    assertEquals(3, pending.size());
                    assertEquals(2, VoiceCorrectionLevel.displayed(activity, pending).size());
                    assertTrue(VoiceCorrectionLevel.skipped(pending.get(2)));
                    Button counter = new Button(activity);
                    VoiceQuickReview.counter(counter, pending, false);
                    assertEquals("2 · 1□", counter.getText().toString());

                    VoiceQuickReview review = new VoiceQuickReview(activity, () -> {});
                    review.setActivePageReview(true);
                    assertTrue(review.show(reports, 2, null, List.of(), session));
                    assertTrue(review.open());
                    review.close();
                    assertTrue(VoiceQuickReview.heekmaMarkerScript(new JSONArray(),2,1,true,"Bilan")
                        .endsWith(",false,true);"));

                    List<Event> decisions = new ArrayList<>();
                    for (Event event : pending) {
                        decisions.add(Event.decision(UUID.randomUUID().toString(), session, mode,
                            Instant.now(), event.id, Verdict.AUTOCORRECTED));
                    }
                    assertTrue(journal.append(decisions));
                    pending = VoiceQuickReview.pending(activity, reports);
                    assertTrue(pending.isEmpty());
                    VoiceQuickReview.counter(counter, pending, true);
                    assertEquals("0", counter.getText().toString());
                });
            }
        }
    }

    private static Event report(String session, String mode, Word word, String kind, Category category)
            throws JSONException {
        JSONObject data = new JSONObject().put("location", new JSONObject()
            .put("surah", word.surah).put("ayah", word.ayah).put("word", word.index));
        if (kind == null) {
            data.put("reviewState", "unverified_recognition").put("nativeState", "skipped");
        } else {
            data.put("source", "quran_tarteel").put("kind", kind).put("category", kind)
                .put("operation", "replace");
        }
        return Event.voice(UUID.randomUUID().toString(), session, mode, Instant.now(), word,
            category, kind == null, false).sessionOnlyVoice().withVoiceEngine(CARRYOVER_ENGINE)
            .withNativeDiagnostics(new JSONArray().put(data).toString(), 1);
    }
}

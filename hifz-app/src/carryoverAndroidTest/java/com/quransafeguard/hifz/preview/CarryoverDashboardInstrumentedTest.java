package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.widget.Button;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import android.media.MediaPlayer;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import com.quransafeguard.hifz.core.VerseRef;
import com.quransafeguard.hifz.core.VerseRange;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import androidx.test.core.app.ActivityScenario;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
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
                    assertEquals("2 · □", counter.getText().toString());

                    VoiceQuickReview review = new VoiceQuickReview(activity, () -> {});
                    review.setActivePageReview(true);
                    assertTrue(review.show(reports, 2, null, List.of(), session));
                    assertTrue(review.open());
                    review.close();
                    assertTrue(VoiceQuickReview.heekmaMarkerScript(new JSONArray(),2,1,true,"Bilan")
                        .endsWith(",false,true,\"\");"));

                    List<Event> decisions = new ArrayList<>();
                    for (Event event : pending) {
                        decisions.add(Event.decision(UUID.randomUUID().toString(), session, mode,
                            Instant.now(), event.id, Verdict.AUTOCORRECTED));
                    }
                    assertTrue(journal.append(decisions));
                    pending = VoiceQuickReview.pending(activity, reports);
                    assertTrue(pending.isEmpty());
                    VoiceQuickReview.counter(counter, pending, true, false);
                    assertEquals("", counter.getText().toString());
                    VoiceQuickReview.counter(counter, pending, true, true);
                    assertEquals("0", counter.getText().toString());
                });
            }
        }
    }

    @Test public void androidMicrophoneReceivesHostMonitorTones() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        File root = app.getExternalFilesDir(null);
        assertNotNull(root);
        File ready = new File(root, "ci-audio-probe-ready");
        Files.deleteIfExists(ready.toPath());
        int rate = 16000;
        int mono = android.media.AudioFormat.CHANNEL_IN_MONO;
        int format = android.media.AudioFormat.ENCODING_PCM_16BIT;
        int minimum = android.media.AudioRecord.getMinBufferSize(rate, mono, format);
        assertTrue("Android can allocate the microphone buffer", minimum > 0);
        short[] frame = new short[1600]; // 100 ms
        var record = new android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC,
            rate, mono, format, Math.max(minimum, frame.length * 4));
        int low = 0, high = 0, highAfterLow = 0, peak = 0;
        try {
            assertEquals(android.media.AudioRecord.STATE_INITIALIZED, record.getState());
            record.startRecording();
            assertEquals(android.media.AudioRecord.RECORDSTATE_RECORDING, record.getRecordingState());
            assertTrue(ready.createNewFile());
            for (int i = 0; i < 85; i++) {
                int count = record.read(frame, 0, frame.length, android.media.AudioRecord.READ_BLOCKING);
                assertTrue("Microphone returns PCM", count > 0);
                if (count != frame.length) continue;
                for (short sample : frame) peak = Math.max(peak, Math.abs((int) sample));
                double a = toneAmplitude(frame, 437, rate);
                double b = toneAmplitude(frame, 739, rate);
                if (a > 200 && a > 4 * b) low++;
                if (b > 200 && b > 4 * a) {
                    high++;
                    if (low >= 5) highAfterLow++;
                }
            }
        } finally {
            record.release();
            Files.deleteIfExists(ready.toPath());
        }
        var report = new android.os.Bundle();
        report.putInt("haafidh_mic_probe_peak", peak);
        report.putInt("haafidh_mic_probe_437_frames", low);
        report.putInt("haafidh_mic_probe_739_frames", high);
        report.putInt("haafidh_mic_probe_ordered_frames", highAfterLow);
        InstrumentationRegistry.getInstrumentation().sendStatus(0, report);
        assertTrue("AudioRecord hears 437 Hz followed by 739 Hz from the host monitor",
            low >= 5 && highAfterLow >= 5);
    }

    private static double toneAmplitude(short[] pcm, int frequency, int sampleRate) {
        double real = 0, imaginary = 0;
        for (int i = 0; i < pcm.length; i++) {
            double phase = (2 * Math.PI * frequency * i) / sampleRate;
            real += pcm[i] * Math.cos(phase);
            imaginary += pcm[i] * Math.sin(phase);
        }
        return 2 * Math.hypot(real, imaginary) / pcm.length;
    }

    /** The host feeds Android AudioRecord, not VoiceInference or the journal. */
    @Test public void virtualMicrophoneProducesAndPreservesARealPageReview() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
            .grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        File root = app.getExternalFilesDir(null);
        assertNotNull(root);
        File ready = new File(root, "e2e-mic-ready");
        File ended = new File(root, "e2e-mic-ended");
        Files.deleteIfExists(ready.toPath());
        Files.deleteIfExists(ended.toPath());
        var target = new AtomicReference<Event>();
        boolean gap = !"false".equals(InstrumentationRegistry.getArguments().getString("expectGap"));
        boolean direct = "true".equals(InstrumentationRegistry.getArguments().getString("directUiPcm"));
        final byte[] pcm;
        if (direct) {
            String name = gap ? "folio-1-omit-1-3.pcm" : "folio-1.pcm";
            try (InputStream input = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name)) {
                pcm = input.readAllBytes();
            }
            assertTrue("The checksum-staged public recitation is present", pcm.length > 32_000);
        } else pcm = null;
        var fed = new java.util.concurrent.atomic.AtomicInteger();
        var livePeak = new java.util.concurrent.atomic.AtomicInteger();
        try (ActivityScenario<StudyReaderActivity> screen = ActivityScenario.launch(
                new Intent(app, StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1))) {
            awaitPage(screen);
            screen.onActivity(activity -> {
                assertEquals(1, field(activity, "page"));
                if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                assertTrue(((Button) field(activity, "freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity -> {
                if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                if (direct) {
                    // Internal build only: inject reference samples at the recorder's existing test seam.
                    // Keep the Activity's real controller, inference, coordinate mapping and review.
                    call(activity, "ensureReadingVoiceController", new Class<?>[0]);
                    var controller = (ActiveVoiceController) field(activity, "readingVoice");
                    var old = (OfflineTilawa) field(controller, "runtime");
                    var host = (android.widget.FrameLayout) field(old, "host");
                    long[] started = {-1};
                    var takeStore = new VoiceTakeStore(activity);
                    var currentTake = new AtomicReference<String>();
                    var listener = new OfflineTilawa.Listener() {
                        private void endTake() {
                            String take = currentTake.getAndSet(null);
                            if (take != null) takeStore.ended(take);
                        }
                        @Override public void onStarted() { controller.onStarted(); }
                        @Override public void onEvent(JSONObject event) { controller.onEvent(event); }
                        @Override public void onFinished(JSONArray reports) { endTake(); controller.onFinished(reports); }
                        @Override public void onFinishedWithoutEvaluation() {
                            endTake(); controller.onFinishedWithoutEvaluation();
                        }
                        @Override public void onFailure() { endTake(); controller.onFailure(); }
                    };
                    setField(controller, "runtime", new OfflineTilawa(activity, host, listener, true, frame -> {
                        if (started[0] < 0) {
                            // The debug PCM seam skips AudioRecord's successful-open callback.
                            // Restore just that lifecycle notification before posting the first PCM.
                            // Word observations and final verdicts still come only from the SDK.
                            var readyForPcm = new CountDownLatch(1);
                            // The test seam also uses ephemeral mode. Open the normal
                            // metadata-only take for this public fixture (no learner PCM or fake results).
                            String take = (String) field(controller, "takeId");
                            String session = (String) field(controller, "captureSession");
                            try {
                                takeStore.beginNative(take, session);
                                currentTake.set(take);
                            } catch (Exception failed) {
                                throw new IllegalStateException("Public fixture take metadata", failed);
                            }
                            activity.runOnUiThread(() -> {
                                listener.onStarted();
                                readyForPcm.countDown();
                            });
                            try {
                                if (!readyForPcm.await(5, TimeUnit.SECONDS))
                                    throw new IllegalStateException("PCM capture UI did not start");
                            } catch (InterruptedException stopped) {
                                Thread.currentThread().interrupt();
                                throw new IllegalStateException("PCM capture startup was interrupted", stopped);
                            }
                            started[0] = android.os.SystemClock.elapsedRealtime();
                        }
                        int at = fed.get(), count = Math.min(frame.length, pcm.length - at);
                        if (count == 0) return 0;
                        System.arraycopy(pcm, at, frame, 0, count);
                        long delay = started[0] + (at + count) / 32
                            - android.os.SystemClock.elapsedRealtime();
                        if (delay > 0) android.os.SystemClock.sleep(delay);
                        fed.set(at + count);
                        return count;
                    }));
                }
                assertTrue(((Button) field(activity, "readingMic")).performClick());
            });
            if (direct) {
                long deadline = android.os.SystemClock.elapsedRealtime() + 130_000;
                var busy = new java.util.concurrent.atomic.AtomicBoolean(true);
                while (fed.get() < pcm.length && busy.get()
                        && android.os.SystemClock.elapsedRealtime() < deadline) {
                    screen.onActivity(activity -> {
                        var controller = (ActiveVoiceController) field(activity, "readingVoice");
                        busy.set(controller != null && controller.busy());
                        if (controller != null && controller.tracking())
                            livePeak.accumulateAndGet(controller.nativeVisibleWords().size(), Math::max);
                    });
                    android.os.SystemClock.sleep(250);
                }
            } else {
                var microphoneReady = new java.util.concurrent.atomic.AtomicBoolean();
                for (int attempt = 0; attempt < 180 && !microphoneReady.get(); attempt++) {
                    screen.onActivity(activity -> {
                        var controller = (ActiveVoiceController) field(activity, "readingVoice");
                        var recorder = controller == null ? null : (OfflineTilawa) field(controller, "runtime");
                        microphoneReady.set(recorder != null && recorder.microphoneAcknowledged());
                    });
                    if (!microphoneReady.get()) android.os.SystemClock.sleep(300);
                }
                assertTrue("Android microphone opens before starting the recitation", microphoneReady.get());
                assertTrue(ready.createNewFile());
                long deadline = android.os.SystemClock.elapsedRealtime() + 130_000;
                while (!ended.isFile() && android.os.SystemClock.elapsedRealtime() < deadline)
                    android.os.SystemClock.sleep(250);
                assertTrue("Host streamed the verified reference audio through the virtual microphone", ended.isFile());
                screen.onActivity(activity -> {
                    ActiveVoiceController controller = (ActiveVoiceController) field(activity, "readingVoice");
                    if (controller.busy()) {
                        if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                        assertTrue(((Button) field(activity, "readingStop")).performClick());
                    }
                });
            }
            try {
                awaitReviewState(screen, "readingQuickReview", "Automatic real final-page review",
                    review -> review.open() && !(Boolean) field(review, "activePageUnassessed"));
            } finally {
                screen.onActivity(activity -> {
                    var controller = (ActiveVoiceController) field(activity, "readingVoice");
                    var review = (VoiceQuickReview) field(activity, "readingQuickReview");
                    var recorder = controller == null ? null : (OfflineTilawa) field(controller, "runtime");
                    var report = new android.os.Bundle();
                    report.putInt("haafidh_e2e_finalize_failure",
                        controller != null && "FINALIZE".equals(controller.failureCode()) ? 1 : 0);
                    report.putInt("haafidh_e2e_live_peak", livePeak.get());
                    report.putInt("haafidh_e2e_pcm_fed", fed.get());
                    var passage = controller == null ? null : (ActiveVoicePassage) field(controller, "passage");
                    report.putInt("haafidh_e2e_scope_words", passage == null ? 0 : passage.scope.words().size());
                    report.putInt("haafidh_e2e_page", (Integer) field(activity, "page"));
                    report.putInt("haafidh_e2e_unassessed", (Boolean) field(activity, "readingPageUnassessed") ? 1 : 0);
                    report.putInt("haafidh_e2e_report_open", review != null && review.open() ? 1 : 0);
                    report.putInt("haafidh_e2e_controller", controller == null ? 0 : 1);
                    report.putInt("haafidh_e2e_busy", controller != null && controller.busy() ? 1 : 0);
                    report.putInt("haafidh_e2e_matched", controller != null && controller.nativeMatched() ? 1 : 0);
                    report.putInt("haafidh_e2e_tail", controller != null && field(controller, "passage") != null
                        && controller.nativePageTailObserved() ? 1 : 0);
                    report.putInt("haafidh_e2e_visible", controller == null ? 0 : controller.nativeVisibleWords().size());
                    report.putLong("haafidh_e2e_captured", recorder == null ? -1 : (Long) field(recorder, "capturedBytes"));
                    report.putLong("haafidh_e2e_acked", recorder == null ? -1 : (Long) field(recorder, "acknowledgedBytes"));
                    InstrumentationRegistry.getInstrumentation().sendStatus(0, report);
                });
            }
            if (direct) {
                assertTrue("Real word observations reach the reader during recitation", livePeak.get() > 0);
                assertTrue("At least four fifths of the verified reference was fed before page end",
                    fed.get() >= pcm.length * 4 / 5);
            }
            if (!gap) return; // Complete reference control: do not require a deliberate omission.
            screen.onActivity(activity -> {
                String session = (String) field(activity, "readingVoiceSession");
                @SuppressWarnings("unchecked")
                List<Event> reports = (List<Event>) call(activity, "readingReports",
                    new Class<?>[]{String.class}, session);
                assertNotNull(session);
                for (Event report : VoiceQuickReview.pending(activity, reports))
                    if (report.word.page == 1 && report.word.surah == 1 && report.word.ayah == 3
                        && VoiceCorrectionLevel.neutral(report)) { target.set(report); break; }
                assertNotNull("A real skipped word from the omitted ayah is pending as neutral", target.get());
            });
            String id = JSONObject.quote(target.get().id);
            assertRendered(screen, "readingQuickReview",
                "Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-style=neutral]'))"
                    + ".some(e=>e.dataset.voiceIds.split(' ').includes(" + id + "))");
            screen.onActivity(activity -> {
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                review.close();
            });
            screen.recreate();
            awaitPage(screen);
            screen.onActivity(activity -> {
                assertEquals("Restart preserves the evaluated folio", 1, field(activity, "page"));
                call(activity,"openReadingQuickReview",new Class<?>[]{String.class},(Object)null);
            });
            awaitReviewState(screen,"readingQuickReview","The actual report can reopen after restart",
                VoiceQuickReview::open);
            assertRendered(screen, "readingQuickReview",
                "Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-style=neutral]'))"
                    + ".some(e=>e.dataset.voiceIds.split(' ').includes(" + id + "))");
            screen.onActivity(activity->{
                String session=(String)field(activity,"readingVoiceSession");
                @SuppressWarnings("unchecked")
                List<Event> reports=(List<Event>)call(activity,"readingReports",new Class<?>[]{String.class},session);
                // The exact fixture regression checks the unconditional neutral-only behavior.
                // This audio fixture can also legitimately contain a real confirmed error.
                boolean hasFault=VoiceQuickReview.pending(activity,reports).stream().anyMatch(e->!VoiceCorrectionLevel.neutral(e));
                assertEquals(!hasFault,allowTurn(activity,1));
            });
        } finally {
            Files.deleteIfExists(ready.toPath());
            Files.deleteIfExists(ended.toPath());
        }
    }

    /** Short folio: real masked reading, corrective audio and native retry on the existing recorder. */
    @Test public void realMaskedReadingWithShortPageAndNativeReread() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
            .grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        byte[] reading = audioFixture("folio-1-omit-1-3.pcm");
        var retries = new HashMap<Integer, byte[]>();
        for (int ayah = 1; ayah <= 7; ayah++)
            retries.put(ayah, audioFixture(String.format(java.util.Locale.ROOT, "functional/001%03d.pcm", ayah)));
        stagePlaybackFixture(app);
        try (InputStream source = InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("functional/001003.mp3")) {
            Files.copy(source, new File(app.getFilesDir(), "audio/husary-muallim/001003.mp3").toPath());
        }
        var fed = new java.util.concurrent.atomic.AtomicInteger();
        var tail = new java.util.concurrent.atomic.AtomicBoolean();
        var firstReviewDraw = new java.util.concurrent.atomic.AtomicLong();
        var warmInference = new AtomicReference<Object>();
        var reportTargets = new ArrayList<Event>();
        try (ActivityScenario<StudyReaderActivity> screen = ActivityScenario.launch(
                new Intent(app, StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1))) {
            awaitPage(screen);
            screen.onActivity(activity -> {
                if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                assertTrue(((Button) field(activity, "freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity -> {
                assertEquals(1, field(activity, "page"));
                assertTrue((Boolean) call(activity, "nativeReadingPageReview", new Class<?>[0]));
                if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                call(activity, "ensureReadingVoiceController", new Class<?>[0]);
                var controller = (ActiveVoiceController) field(activity, "readingVoice");
                watchFirstFinalDraw(activity, "readingQuickReview", 1, firstReviewDraw);
                connectActiveWitness(activity, controller, reading, fed);
                assertTrue(((Button) field(activity, "readingMic")).performClick());
            });
            long captureDeadline = android.os.SystemClock.elapsedRealtime() + reading.length / 32 + 75_000;
            var capturing = new java.util.concurrent.atomic.AtomicBoolean(true);
            while (capturing.get() && fed.get() < reading.length
                    && android.os.SystemClock.elapsedRealtime() < captureDeadline) {
                screen.onActivity(activity -> {
                    var controller = (ActiveVoiceController) field(activity, "readingVoice");
                    capturing.set(controller != null && controller.busy());
                });
                android.os.SystemClock.sleep(250);
            }
            awaitReviewState(screen, "readingQuickReview", "Automatic assessed short-folio review",
                review -> review.open() && (Integer) field(review, "painted") == 1
                    && !(Boolean) field(review, "activePageUnassessed"));
            reportLatency(screen,"readingVoice","masked",firstReviewDraw);
            screen.onActivity(activity -> {
                var controller = (ActiveVoiceController) field(activity, "readingVoice");
                var recorder = (OfflineTilawa) field(controller, "runtime");
                warmInference.set(field(recorder, "inference"));
                assertNotNull(warmInference.get());
                tail.set(controller.nativePageTailObserved());
                assertTrue("The last word of the short folio is observed", tail.get());
                assertTrue("The short page is actually recited", fed.get() >= reading.length * 4 / 5);
                var review = (VoiceQuickReview) field(activity, "readingQuickReview");
                @SuppressWarnings("unchecked")
                List<Event> rows = (List<Event>) field(review, "rows");
                Event first = null;
                for (Event row : rows)
                    if (row.word.page == 1 && row.word.surah == 1 && row.word.ayah == 3
                            && VoiceCorrectionLevel.neutral(row)) { first = row; break; }
                assertNotNull("The intentionally omitted passage yields a pending neutral word", first);
                reportTargets.add(first);
                for (Event row : rows)
                    if (row.word.page == 1 && row.word.surah == 1 && reportTargets.stream().noneMatch(r ->
                            r.word.ayah == row.word.ayah && r.word.index == row.word.index)) reportTargets.add(row);
                assertTrue("The short control has a bounded set of corrections", reportTargets.size() <= 7);
                assertEquals("Only a confirmed error holds this evaluated folio",
                    rows.stream().allMatch(VoiceCorrectionLevel::neutral),allowTurn(activity,1));
                call(review, "select", new Class<?>[]{Event.class}, first);
                assertTrue(((Button) field(review, "listenButton")).performClick());
            });
            awaitReviewState(screen, "readingQuickReview", "Actual local Husary on the omitted short verse", review -> {
                Object audio = field(review, "audio");
                MediaPlayer player = audio == null ? null : (MediaPlayer) field(audio, "player");
                return player != null && !((Boolean) field(audio, "preparing")) && player.isPlaying();
            });
            int cleared = 0;
            for (Event target : reportTargets) {
                byte[] retry = retries.get(target.word.ayah);
                assertNotNull(retry);
                var retryFed = new java.util.concurrent.atomic.AtomicInteger();
                screen.onActivity(activity -> {
                    assertFalse("Listening alone never clears the target",
                        VoiceQuickReview.pending(activity, List.of(target)).isEmpty());
                    var review = (VoiceQuickReview) field(activity, "readingQuickReview");
                    call(review, "select", new Class<?>[]{Event.class}, target);
                    assertTrue(((Button) field(review, "rereadButton")).performClick());
                    var recorder = (OfflineTilawa) field(review, "reread");
                    assertNotNull("The actual button opens native corrective capture", recorder);
                    assertNull(field(review, "audio"));
                    assertFalse((Boolean) field(recorder, "recordStarted"));
                    OfflineTilawa.Listener receiver = (OfflineTilawa.Listener) field(recorder, "listener");
                    setField(recorder, "debugPcm", pacedFixture(activity, retry, retryFed, receiver::onStarted));
                });
                awaitReviewState(screen, "readingQuickReview", "Real short-folio corrective attempt finishes", review ->
                    retryFed.get() > 0 && field(review, "reread") == null);
                screen.onActivity(activity -> {
                    assertTrue("Native retry, not a manual check, clears the attempted word " + target.word.index,
                        VoiceQuickReview.pending(activity, List.of(target)).isEmpty());
                    var controller = (ActiveVoiceController) field(activity, "readingVoice");
                    var recorder = (OfflineTilawa) field(controller, "runtime");
                    assertSame(warmInference.get(), field(recorder, "inference"));
                    assertNull(field(warmInference.get(), "borrower"));
                });
                cleared++;
            }
            var status = new android.os.Bundle();
            status.putInt("haafidh_masked_corrected", cleared);
            status.putInt("haafidh_masked_tail", tail.get() ? 1 : 0);
            InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
            screen.onActivity(activity -> {
                var review = (VoiceQuickReview) field(activity, "readingQuickReview");
                var controller = (ActiveVoiceController) field(activity, "readingVoice");
                // Finish the controlled fixture before checking the real next-folio open.
                setField(field(controller, "runtime"), "debugPcm", null);
                review.onPageSwipe(1);
                assertEquals("After every required word is treated, the learner can turn", 2, field(activity, "page"));
            });
            awaitPage(screen);
            var readyOnNext = new java.util.concurrent.atomic.AtomicBoolean();
            for (int attempt = 0; attempt < 120 && !readyOnNext.get(); attempt++) {
                screen.onActivity(activity -> {
                    var controller = (ActiveVoiceController) field(activity, "readingVoice");
                    var recorder = controller == null ? null : (OfflineTilawa) field(controller, "runtime");
                    readyOnNext.set(recorder != null && recorder.microphoneAcknowledged()
                        && (Long) field(recorder, "acknowledgedBytes") > 0);
                });
                if (!readyOnNext.get()) android.os.SystemClock.sleep(300);
            }
            assertTrue("Page 2 captures automatically after the real review, without another tap", readyOnNext.get());
            if (enduranceMode())
                checkCaptureAcrossInterruptions(screen, "readingVoice", "page", 2, 4, "masked");
            var resumed = new android.os.Bundle();
            resumed.putInt("haafidh_masked_page2_auto_capture", 1);
            InstrumentationRegistry.getInstrumentation().sendStatus(0, resumed);
            screen.onActivity(activity -> {
                var controller = (ActiveVoiceController) field(activity, "readingVoice");
                ((Runnable) field(controller, "stopFromNotification")).run();
            });
        }
        if(latencyMode())measureJournalProjectionReuse(app);
    }

    /** Actual Révision active: long page, native neutral omission, Husary and native retry. */
    @Test public void realActiveReviewWithLongPageAndNativeReread() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
            .grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        byte[] reading = audioFixture("folio-5-omit-2-27.pcm");
        byte[] retry = audioFixture("functional/002027.pcm");
        assertTrue("Long folio fixture is present", reading.length > 120 * 32_000);
        stagePlaybackFixture(app);
        try (InputStream source = InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("functional/002027.mp3")) {
            Files.copy(source, new File(app.getFilesDir(), "audio/husary-muallim/002027.mp3").toPath());
        }
        var prefs = new HifzPrefs(app);
        var geometry = GeometryRepository.get(app);
        var start = new VerseRef(2, 25);
        assertEquals(5, geometry.pageForVerse(start));
        assertTrue(prefs.setV6AcquiredRanges(List.of(new VerseRange(start, new VerseRef(2, 40))), geometry));
        prefs.setActiveMurajaahCursor(start);

        var fed = new java.util.concurrent.atomic.AtomicInteger();
        var livePeak = new java.util.concurrent.atomic.AtomicInteger();
        var target = new AtomicReference<Event>();
        var firstReviewDraw = new java.util.concurrent.atomic.AtomicLong();
        try (ActivityScenario<HifzSessionActivity> screen = ActivityScenario.launch(
                new Intent(app, HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE, HifzSessionActivity.MURAJAAH_ACTIVE)
                    .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE, "2026-10-30"))) {
            awaitPage(screen);
            screen.onActivity(activity -> {
                assertEquals(5, field(activity, "currentPage"));
                assertTrue((Boolean) call(activity, "nativeActivePageReview", new Class<?>[0]));
                call(activity, "ensureActiveVoiceController", new Class<?>[0]);
                var controller = (ActiveVoiceController) field(activity, "voiceController");
                watchFirstFinalDraw(activity, "voiceQuickReview", 5, firstReviewDraw);
                connectActiveWitness(activity, controller, reading, fed);
                assertTrue(((Button) field(activity, "voiceMicButton")).performClick());
                assertTrue("Actual revision capture begins", controller.busy());
            });
            if (enduranceMode()) {
                long firstSamples = android.os.SystemClock.elapsedRealtime() + 70_000;
                while (fed.get() < 15 * 32_000 && android.os.SystemClock.elapsedRealtime() < firstSamples)
                    android.os.SystemClock.sleep(250);
                assertTrue("Long capture has accepted at least 15 seconds before interruptions", fed.get() >= 15 * 32_000);
                checkCaptureAcrossInterruptions(screen, "voiceController", "currentPage", 5, 3, "active");
            }
            var busy = new java.util.concurrent.atomic.AtomicBoolean(true);
            long deadline = android.os.SystemClock.elapsedRealtime() + reading.length / 32 + 100_000;
            while (busy.get() && fed.get() < reading.length && android.os.SystemClock.elapsedRealtime() < deadline) {
                screen.onActivity(activity -> {
                    var controller = (ActiveVoiceController) field(activity, "voiceController");
                    busy.set(controller.busy());
                    if (controller.tracking())
                        livePeak.accumulateAndGet(controller.nativeVisibleWords().size(), Math::max);
                });
                android.os.SystemClock.sleep(300);
            }
            try {
                awaitReviewState(screen, "voiceQuickReview", "Automatic final report in Révision active",
                    review -> review.open() && !(Boolean) field(review, "activePageUnassessed"));
            } finally {
                screen.onActivity(activity -> {
                    var controller = (ActiveVoiceController) field(activity, "voiceController");
                    var review = (VoiceQuickReview) field(activity, "voiceQuickReview");
                    var passage = (ActiveVoicePassage) field(controller, "passage");
                    var status = new android.os.Bundle();
                    status.putInt("haafidh_active_folio", (Integer) field(activity, "currentPage"));
                    status.putInt("haafidh_active_fed", fed.get());
                    status.putInt("haafidh_active_live_peak", livePeak.get());
                    status.putInt("haafidh_active_scope_words", passage == null ? 0 : passage.scope.words().size());
                    status.putInt("haafidh_active_tail", passage != null && controller.nativePageTailObserved() ? 1 : 0);
                    status.putInt("haafidh_active_report", review != null && review.open() ? 1 : 0);
                    status.putInt("haafidh_active_unassessed", (Boolean) field(activity, "voicePageUnassessed") ? 1 : 0);
                    InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
                });
            }
            assertTrue("Live words before the final report", livePeak.get() > 25);
            awaitReviewState(screen, "voiceQuickReview", "Folio 5 report is painted", review ->
                (Integer) field(review, "painted") == 5);
            reportLatency(screen,"voiceController","active",firstReviewDraw);
            screen.onActivity(activity -> {
                var review = (VoiceQuickReview) field(activity, "voiceQuickReview");
                @SuppressWarnings("unchecked")
                List<Event> rows = (List<Event>) field(review, "rows");
                for (Event row : rows)
                    if (row.word.page == 5 && row.word.surah == 2 && row.word.ayah == 27
                            && row.word.index == 1 && VoiceCorrectionLevel.neutral(row)) {
                        target.set(row); break;
                    }
                assertNotNull("A real skipped word from 2:27 is marked for neutral verification", target.get());
                assertTrue("Other words remain to correct after this retry", rows.size() > 1);
                assertEquals("Neutral reports are not required corrections",
                    rows.stream().filter(e->!VoiceCorrectionLevel.neutral(e)).count(),
                    (long)VoiceQuickReview.blockingPending(activity,rows).size());
                call(review, "select", new Class<?>[]{Event.class}, target.get());
            });
            String id = JSONObject.quote(target.get().id);
            assertRendered(screen, "voiceQuickReview",
                "Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-style=neutral]'))"
                    + ".some(e=>e.dataset.voiceIds.split(' ').includes(" + id + "))");
            screen.onActivity(activity -> {
                var review = (VoiceQuickReview) field(activity, "voiceQuickReview");
                var listen = (Button) field(review, "listenButton");
                assertTrue("Husary is enabled on the actual pending word", listen.isEnabled());
                assertTrue(listen.performClick());
            });
            awaitReviewState(screen, "voiceQuickReview", "Actual Husary recording starts locally", review -> {
                Object audio = field(review, "audio");
                MediaPlayer player = audio == null ? null : (MediaPlayer) field(audio, "player");
                return player != null && !((Boolean) field(audio, "preparing")) && player.isPlaying();
            });
            var retryFed = new java.util.concurrent.atomic.AtomicInteger();
            var warmInference = new AtomicReference<Object>();
            screen.onActivity(activity -> {
                assertFalse("Husary alone does not clear the pending word",
                    VoiceQuickReview.pending(activity, List.of(target.get())).isEmpty());
                var review = (VoiceQuickReview) field(activity, "voiceQuickReview");
                var mic = (Button) field(review, "rereadButton");
                var controller = (ActiveVoiceController) field(activity, "voiceController");
                var mainRecorder = (OfflineTilawa) field(controller, "runtime");
                warmInference.set(field(mainRecorder, "inference"));
                assertNotNull("Keep the normal warmed page recorder installed", warmInference.get());
                assertTrue("The actual correction microphone is enabled", mic.isEnabled());
                assertTrue(mic.performClick());
                var recorder = (OfflineTilawa) field(review, "reread");
                assertNotNull("The actual correction starts an official SDK session", recorder);
                assertFalse("Bind the public audio witness before capture starts",
                    (Boolean) field(recorder, "recordStarted"));
                assertNull("Temporarily stop Husary before the learner rereads", field(review, "audio"));
                OfflineTilawa.Listener receiver = (OfflineTilawa.Listener) field(recorder, "listener");
                // Only replace the sample source, before its capture thread starts.
                // Keep the actual retry's scope, callbacks and accept/reject decision.
                setField(recorder, "debugPcm", pacedFixture(activity, retry, retryFed, receiver::onStarted));
            });
            awaitReviewState(screen, "voiceQuickReview", "Native corrective reread finishes", review ->
                retryFed.get() > 0 && field(review, "reread") == null);
            screen.onActivity(activity -> {
                var status = new android.os.Bundle();
                boolean cleared = VoiceQuickReview.pending(activity, List.of(target.get())).isEmpty();
                status.putInt("haafidh_active_retry_fed", retryFed.get());
                status.putInt("haafidh_active_retry_cleared", cleared ? 1 : 0);
                InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
                assertTrue("The SDK clears only the actual reread word, without a manual check", cleared);
                @SuppressWarnings("unchecked")
                List<Event> remaining=(List<Event>)field(field(activity,"voiceQuickReview"),"rows");
                assertEquals("Neutral reports are not required corrections after retry",
                    remaining.stream().filter(e->!VoiceCorrectionLevel.neutral(e)).count(),
                    (long)VoiceQuickReview.blockingPending(activity,remaining).size());
                var controller = (ActiveVoiceController) field(activity, "voiceController");
                var mainRecorder = (OfflineTilawa) field(controller, "runtime");
                assertSame("The finished retry returns the original loaded model to reading",
                    warmInference.get(), field(mainRecorder, "inference"));
                assertTrue((Boolean) field(mainRecorder, "ready"));
                assertNull("No corrective borrower remains after the retry", field(warmInference.get(), "borrower"));
            });
        }
    }

    private static byte[] audioFixture(String name) throws Exception {
        try (InputStream source = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name)) {
            return source.readAllBytes();
        }
    }

    private static void connectActiveWitness(Activity activity, ActiveVoiceController controller, byte[] input,
            java.util.concurrent.atomic.AtomicInteger fed) {
        var recorder = (OfflineTilawa) field(controller, "runtime");
        assertFalse("Bind the witness before real capture starts", recorder.busy());
        assertNull("Only this test supplies reference PCM", field(recorder, "debugPcm"));
        // Révision active prewarms the existing inference owner. Keep its exact recorder,
        // official SDK session, metadata writes and callbacks; only supply sample bytes.
        OfflineTilawa.Listener receiver = (OfflineTilawa.Listener) field(recorder, "listener");
        setField(recorder, "debugPcm", pacedFixture(activity, input, fed, receiver::onStarted));
    }

    private static java.util.function.ToIntFunction<byte[]> pacedFixture(Activity activity, byte[] pcm,
            java.util.concurrent.atomic.AtomicInteger fed, Runnable ready) {
        long[] start = {-1};
        return frame -> {
            if (start[0] < 0) {
                var opened = new CountDownLatch(1);
                activity.runOnUiThread(() -> {
                    try { ready.run(); } finally { opened.countDown(); }
                });
                try {
                    if (!opened.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Capture UI not ready");
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Capture startup interrupted", stopped);
                }
                start[0] = android.os.SystemClock.elapsedRealtime();
            }
            int at = fed.get(), count = Math.min(frame.length, pcm.length - at);
            if (count == 0) return 0;
            System.arraycopy(pcm, at, frame, 0, count);
            long delay = start[0] + (at + count) / 32 - android.os.SystemClock.elapsedRealtime();
            if (delay > 0) android.os.SystemClock.sleep(delay);
            fed.set(at + count);
            return count;
        };
    }

    /** Only display real, unambiguous native phonetic contrasts, never a guessed word. */
    @Test public void finalReportExplainsOnlyVerifiedNativeSoundPairs() throws Exception {
        try(ActivityScenario<SettingsActivity> screen=ActivityScenario.launch(SettingsActivity.class)){
            screen.onActivity(activity->{
                assertTrue(VoiceCorrectionLevel.ESSENTIAL.save(activity));
                String session="sound-pairs-"+UUID.randomUUID();
                List<Event> rows;
                try{
                    rows=List.of(
                        soundReport(session,1,"normal",Category.NATIVE_PRONUNCIATION,"يa","تa"),
                        soundReport(session,2,"tashkeel",Category.NATIVE_VOWEL,"بa","بu"),
                        soundReport(session,3,"normal",Category.NATIVE_PRONUNCIATION,"سaa","unknown-token"));
                }catch(JSONException invalid){throw new AssertionError(invalid);}
                assertTrue(new RecitationJournalStore(activity).append(rows));
                VoiceQuickReview review=new VoiceQuickReview(activity,()->{});
                assertTrue(review.show(rows,5,rows.get(0).id,List.of(),session));
                try{
                    var expected=(android.widget.TextView)field(review,"expectedUnit");
                    var detected=(android.widget.TextView)field(review,"detectedUnit");
                    var comparison=(android.view.View)field(review,"comparison");
                    assertEquals("The actual expected consonant is rendered in Arabic","يَ",expected.getText().toString());
                    assertEquals("Only the native detected consonant is shown","تَ",detected.getText().toString());
                    assertEquals(android.view.View.VISIBLE,comparison.getVisibility());
                    call(review,"select",new Class<?>[]{Event.class},rows.get(1));
                    assertEquals("بَ",expected.getText().toString());
                    assertEquals("بُ",detected.getText().toString());
                    assertEquals(android.view.View.VISIBLE,comparison.getVisibility());
                    call(review,"select",new Class<?>[]{Event.class},rows.get(2));
                    assertEquals("Without a verified pair, show the useful word and category only",
                        android.view.View.GONE,comparison.getVisibility());
                }finally{review.close();}
            });
        }
    }

    private static Event soundReport(String session,int index,String kind,Category category,String expected,String detected)
            throws JSONException {
        Word word=new Word(5,2,27,index);
        JSONObject detail=new JSONObject().put("source","quran_tarteel").put("kind",kind)
            .put("category",kind).put("operation","replace").put("expectedPh",expected).put("predictedPh",detected)
            .put("location",new JSONObject().put("surah",2).put("ayah",27).put("word",index));
        return Event.voice(UUID.randomUUID().toString(),session,"MASKED_READING",Instant.now(),word,category,false,false)
            .sessionOnlyVoice().withVoiceEngine(CARRYOVER_ENGINE).withNativeDiagnostics(new JSONArray().put(detail).toString(),1);
    }

    /** The on-screen rail must offer an explicit choice without moving the correction target. */
    @Test public void denseRailChoosesExactWordBeforeOpeningMicrophone() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        var args=InstrumentationRegistry.getArguments();
        String requestedProfile=args.getString("visual_profile","");
        String orientation=args.getString("visual_orientation","");
        String visualLanguage=args.getString("inter_locale","");
        if(!visualLanguage.isEmpty())assertTrue(HaafidhActivity.setLanguage(app,
            "wo".equals(visualLanguage)?2:"en".equals(visualLanguage)?1:0));
        if(!requestedProfile.isEmpty()){
            assertTrue(HaafidhActivity.setDisplayProfile(app,HaafidhActivity.DisplayProfile.valueOf(requestedProfile)));
        }
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
            .grantRuntimePermission(app.getPackageName(),android.Manifest.permission.RECORD_AUDIO);
        var chosen=new AtomicReference<Event>();
        var seeded=new AtomicReference<List<Event>>();
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,5))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                String session="dense-line-"+UUID.randomUUID();
                setField(activity,"readingVoiceSession",session);
                setField(activity,"readingPageUnassessed",false);
                assertTrue(VoiceCorrectionLevel.ESSENTIAL.save(activity));
                List<Event> reports=new ArrayList<>();
                try{
                    for(int i=1;i<=5;i++)
                        reports.add(report(session,"MASKED_READING",new Word(5,2,27,i),
                            i%2==1?"normal":"tashkeel",i%2==1?Category.NATIVE_PRONUNCIATION:Category.NATIVE_VOWEL));
                    // Two diagnostics on the same word count as one correction target.
                    reports.add(report(session,"MASKED_READING",new Word(5,2,27,1),"tashkeel",Category.NATIVE_VOWEL));
                    reports.add(report(session,"MASKED_READING",new Word(5,2,27,6),null,Category.NATIVE_PRONUNCIATION));
                }catch(JSONException bad){throw new AssertionError(bad);}
                seeded.set(reports);
                assertTrue(new RecitationJournalStore(activity).append(reports));
                assertFalse("Confirmed faults open the real on-page correction panel",allowTurn(activity,5));
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                assertTrue(review.open());
                // This fixture supplies final diagnostics without a real recitation.
                // Mirror only the exact observed/verified word boxes from a productive take.
                JSONArray exposed=new JSONArray();
                for(var box:WordGeometryRepository.shared(activity).wordsForPage(5)){
                    if(reports.stream().anyMatch(e->e.word.surah==box.surah&&e.word.ayah==box.ayah
                            &&e.word.index==box.word))exposed.put(box.boxJson());
                }
                assertEquals("Every distinct final word has exact Mushaf geometry",
                    reports.stream().map(e->e.word).distinct().count(),exposed.length());
                MushafView reader=(MushafView)field(activity,"mushaf");
                reader.setVoiceWordBoxes(5,exposed);
            });
            if(!requestedProfile.isEmpty())screen.onActivity(activity->{
                assertEquals(requestedProfile,HaafidhActivity.appliedDisplayProfile(activity).name());
                int actual=activity.getResources().getConfiguration().orientation;
                assertEquals("The viewport orientation is part of the evidence",
                    "landscape".equals(orientation)?android.content.res.Configuration.ORIENTATION_LANDSCAPE:
                        android.content.res.Configuration.ORIENTATION_PORTRAIT,actual);
            });
            chosen.set(seeded.get().get(1)); // A distinct vowel fault, next to other marked words.
            String id=JSONObject.quote(chosen.get().id);
            assertRendered(screen,"readingQuickReview",
                "(()=>{const target=[...document.querySelectorAll('#voice-word-hit-targets [data-voice-ids]')]"
                +".find(e=>e.dataset.voiceIds.split(' ').includes("+id+"));"
                +"if(!target||document.querySelector('#voice-anomaly-margin')||document.body.dataset.voiceRail)return false;"
                +"const b=target.getBoundingClientRect(),x=b.left+b.width/2,y=b.top+b.height/2;"
                +"return b.width>0&&b.height>0&&document.elementFromPoint(x,y)===target;})()");
            tapExactMushafWord(screen,"readingQuickReview",seeded.get().get(0).id);
            Event initial=seeded.get().get(0);
            awaitReviewState(screen,"readingQuickReview","The first marked word selects its own canonical position",
                review->{Event selected=(Event)field(review,"selected");return selected!=null&&selected.word.equals(initial.word);});
            assertRendered(screen,"readingQuickReview",
                "(()=>{const t=[...document.querySelectorAll('#voice-word-hit-targets [data-voice-ids]')]"
                +".find(e=>e.dataset.voiceIds.split(' ').includes("+id+"));if(!t)return false;const b=t.getBoundingClientRect();"
                +"return document.elementFromPoint(b.left+b.width/2,b.top+b.height/2)===t;})()");
            tapExactMushafWord(screen,"readingQuickReview",chosen.get().id);
            awaitReviewState(screen,"readingQuickReview","Tapping the word opens that exact correction without a frieze",
                review->{Event selected=(Event)field(review,"selected");return selected!=null&&selected.word.equals(chosen.get().word);});
            assertRendered(screen,"readingQuickReview",
                "Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-selected=true]'))"
                +".some(e=>e.dataset.voiceIds.split(' ').includes("+id+"))");
            if(!requestedProfile.isEmpty()){
                awaitReviewState(screen,"readingQuickReview","The exact Arabic target has loaded above its correction",
                    review->{
                        var word=(android.widget.TextView)field(review,"selectedWordLabel");
                        return word!=null&&word.getVisibility()==android.view.View.VISIBLE
                            &&word.getText().codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.ARABIC);
                    });
                screen.onActivity(a->{
                    var review=(VoiceQuickReview)field(a,"readingQuickReview");
                    assertEquals("Landscape docks only the correction panel, without reclassifying the phone",
                        "landscape".equals(orientation),field(review,"sidePanel"));
                    var detail=(android.widget.TextView)field(review,"nativeDetail");
                    assertEquals(android.view.View.VISIBLE,detail.getVisibility());
                    String text=detail.getText().toString();
                    assertFalse("A written correction category is visible",text.isBlank());
                    assertFalse("The panel foregrounds the result, not a symbol or verse coordinates",
                        text.startsWith("▲")||text.startsWith("◆")||text.contains("2:27"));
                });
            }
            // Save even if a later visual assertion fails, for diagnosis rather than guessing.
            String captureName=requestedProfile.isEmpty()?"frise-contraste-portrait.png":
                "frise-"+requestedProfile.toLowerCase(java.util.Locale.ROOT)+"-"+orientation+".png";
            if(!requestedProfile.isEmpty())HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot(captureName);
            // Real paint and exact tapping, without diagnosis glyphs over the original letters.
            String neutralId=JSONObject.quote(seeded.get().get(seeded.get().size()-1).id);
            assertRendered(screen,"readingQuickReview",
                "(()=>{const root=document.querySelector('#voice-anomaly-highlights');"
                +"if(!root||root.querySelector('path,circle,[stroke-dasharray]'))return false;"
                +"const selected=[...root.querySelectorAll('g[data-voice-selected=true]')]"
                +".find(e=>e.dataset.voiceIds.split(' ').includes("+id+"));"
                +"const neutral=[...root.querySelectorAll('g[data-voice-style=neutral]')]"
                +".find(e=>e.dataset.voiceIds.split(' ').includes("+neutralId+"));"
                +"return !!selected&&!!selected.querySelector('[data-voice-mark=highlight]')"
                +"&&!!neutral&&!neutral.querySelector('[data-voice-mark]');})()");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            if(!requestedProfile.isEmpty())screen.onActivity(a->{
                var review=field(a,"readingQuickReview");
                var heading=(android.widget.TextView)field(review,"title");
                var layout=heading.getLayout();
                assertNotNull("The actual correction heading is laid out",layout);
                int last=layout.getLineCount()-1;
                if("SMARTPHONE".equals(requestedProfile)&&"landscape".equals(orientation)){
                    String text=heading.getText().toString();
                    String action=a.getString(R.string.voice_carryover_correct_first_short);
                    String optional=a.getString(R.string.voice_carryover_optional_short);
                    assertTrue("Mandatory correction appears before optional rereading",
                        text.indexOf(action)>=0&&text.indexOf(optional)>text.indexOf(action));
                }
                assertTrue("Correction guidance must fit without truncation on "+requestedProfile,
                    last>=0 && layout.getLineEnd(last)==heading.length()
                        && java.util.stream.IntStream.range(0,layout.getLineCount())
                            .allMatch(line->layout.getEllipsisCount(line)==0));
            });
            if(requestedProfile.isEmpty())HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot(captureName);
            screen.onActivity(activity->{
                VoiceQuickReview review=(VoiceQuickReview)field(activity,"readingQuickReview");
                assertNull("Tapping a word never starts the microphone",field(review,"reread"));
                assertEquals("Selecting a word does not clear unrelated words",
                    seeded.get().size(),VoiceQuickReview.pending(activity,seeded.get()).size());
                review.close();
            });
        }
    }

    @Test public void everyQcfStartFreezesOnlyThePermittedReferenceWords() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        assertTrue("Use the actual carryover request configuration",BuildConfig.TAJWEEDFORMER_CARRYOVER);
        var geometry=GeometryRepository.get(app);
        var words=WordGeometryRepository.shared(app);
        List<VerseRef> full=geometry.allVersesInOrder();
        assertEquals(6236,full.size());
        var folios=new java.util.LinkedHashMap<Integer,List<VerseRef>>();
        for(VerseRef v:full)folios.computeIfAbsent(geometry.pageForVerse(v),p->new ArrayList<>()).add(v);
        assertEquals(604,folios.size());
        int starts=0, preslice=0, surahStarts=0, exactWords=0;
        for(int page=1;page<=604;page++){
            final int folio=page;
            List<VerseRef> pageVerses=folios.get(page);
            assertNotNull(pageVerses);
            var counts=new java.util.LinkedHashMap<VerseRef,Integer>();
            for(var box:words.wordsForPage(page))counts.merge(new VerseRef(box.surah,box.ayah),1,Integer::sum);
            assertEquals("Sidecar reference order",pageVerses,new ArrayList<>(counts.keySet()));
            exactWords+=counts.values().stream().mapToInt(Integer::intValue).sum();
            List<VerseRef> route=new ArrayList<>(pageVerses);
            if(page<604)route.add(folios.get(page+1).get(0)); // A real next page must not leak into this take.
            for(int start=0;start<pageVerses.size();start++){
                starts++;
                if(start>0)preslice++;
                if(start>0&&pageVerses.get(start).getSurah()!=pageVerses.get(start-1).getSurah())surahStarts++;
                var passage=ActiveVoicePassage.createPageAt(geometry,words,route,start,folio);
                assertEquals(start,passage.firstRouteIndex);
                assertEquals(pageVerses.size()-1,passage.lastRouteIndex);
                var exact=passage.request.getJSONArray("pageVerses");
                var reference=passage.request.getJSONArray("v4ReferenceVerses");
                assertEquals(pageVerses.size()-start,exact.length());
                assertEquals(exact.length(),reference.length());
                int total=0;
                for(int i=0;i<exact.length();i++){
                    VerseRef v=pageVerses.get(i+start);
                    var p=exact.getJSONObject(i);var r=reference.getJSONObject(i);
                    assertEquals(v.getSurah(),p.getInt("surah"));assertEquals(v.getAyah(),p.getInt("ayah"));
                    assertEquals(v.getSurah(),r.getInt("surah"));assertEquals(v.getAyah(),r.getInt("ayah"));
                    int n=counts.get(v);assertEquals(n,r.getInt("words"));total+=n;
                    assertEquals(new Word(folio,v.getSurah(),v.getAyah(),1),passage.scope.resolve(v.getSurah(),v.getAyah(),1));
                    assertEquals(new Word(folio,v.getSurah(),v.getAyah(),n),passage.scope.resolve(v.getSurah(),v.getAyah(),n));
                    assertNull(passage.scope.resolve(v.getSurah(),v.getAyah(),n+1));
                }
                assertEquals(total,passage.scope.words().size());
                if(start>0){VerseRef v=route.get(start-1);assertNull(passage.scope.resolve(v.getSurah(),v.getAyah(),1));}
                if(page<604){VerseRef v=route.get(route.size()-1);assertNull(passage.scope.resolve(v.getSurah(),v.getAyah(),1));}
            }
        }
        assertEquals(77432,exactWords);assertEquals(6236,starts);assertEquals(5632,preslice);assertEquals(64,surahStarts);
        List<VerseRef> sampled=new ArrayList<>(folios.get(515));
        int at=sampled.indexOf(new VerseRef(49,1));assertTrue(at>0);
        assertEquals(117,ActiveVoicePassage.createPageAt(geometry,words,sampled,0,515).scope.words().size());
        assertEquals(63,ActiveVoicePassage.createPageAt(geometry,words,sampled,at,515).scope.words().size());
        sampled.remove(at+1);
        assertEquals("Do not infer missing verses when the plan has a hole",at,
            ActiveVoicePassage.createPageAt(geometry,words,sampled,at,515).lastRouteIndex);
        var b=new android.os.Bundle();
        b.putInt("haafidh_scope_starts",starts);b.putInt("haafidh_scope_midpage",preslice);
        b.putInt("haafidh_scope_surah_midpage",surahStarts);b.putInt("haafidh_scope_words",exactWords);
        InstrumentationRegistry.getInstrumentation().sendStatus(0,b);
    }

    @Test public void atlasCountsDistinctWordsAndRemovesOnlyAnAcknowledgedHighlight() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        setAuditProfile(app);
        final int page=4;
        String session="atlas-navigation-"+UUID.randomUUID();
        Word firstWord=new Word(page,2,17,1), secondWord=new Word(page,2,17,2), doubtWord=new Word(page,2,17,3);
        Event first=report(session,"MASKED_READING",firstWord,"normal",Category.NATIVE_PRONUNCIATION);
        Event extra=report(session,"MASKED_READING",firstWord,"tashkeel",Category.NATIVE_VOWEL);
        Event second=report(session,"MASKED_READING",secondWord,"normal",Category.NATIVE_PRONUNCIATION);
        Event doubt=report(session,"MASKED_READING",doubtWord,null,Category.NATIVE_PRONUNCIATION);
        List<Event> fixture=List.of(first,extra,second,doubt);
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                setField(activity,"readingVoiceSession",session);
                setField(activity,"readingVoicePage",page);
                setField(activity,"readingPageUnassessed",false);
                assertTrue(VoiceCorrectionLevel.ESSENTIAL.save(activity));
                assertTrue(new RecitationJournalStore(activity).append(fixture));
                assertFalse("Outstanding assessed words hold this folio",allowTurn(activity,page));
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var position=(android.widget.TextView)field(review,"correctionPosition");
                assertEquals("The visible tray is the single place for the count","",((Button)field(activity,"readingReport")).getText().toString());
                assertEquals("Same word with two signals only gets one stop",
                    activity.getString(R.string.voice_review_word_position,1,2),position.getText().toString());
                var prev=(Button)field(review,"previousWord");
                var next=(Button)field(review,"nextWord");
                assertFalse("First stop cannot wrap",prev.isEnabled());
                assertTrue(next.isEnabled()&&next.performClick());
                assertEquals(secondWord,((Event)field(review,"selected")).word);
                assertEquals(activity.getString(R.string.voice_review_word_position,2,2),position.getText().toString());
                assertFalse("Last stop cannot wrap",next.isEnabled());
                assertTrue(prev.isEnabled()&&prev.performClick());
                assertEquals(firstWord,((Event)field(review,"selected")).word);
                assertFalse("Navigation cannot acknowledge a word",((Button)field(review,"ack")).isEnabled());
                var fold=(Button)field(review,"atlasFoldButton");
                assertTrue("The word tray folds using its own visible action",fold.isShown()&&fold.performClick());
                assertFalse(((android.view.View)field(review,"detailHost")).isShown());
                assertEquals(firstWord,((Event)field(review,"selected")).word);
            });
            auditCapture("09-atlas-bandeau-replie");
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var fold=(Button)field(review,"atlasFoldButton");
                assertTrue(fold.isShown()&&fold.performClick());
                assertTrue(((android.view.View)field(review,"detailHost")).isShown());
                assertEquals(firstWord,((Event)field(review,"selected")).word);
                var listAction=(Button)field(review,"reviewWordsButton");
                assertTrue(listAction.performClick());
                var list=wordChoices((android.view.View)field(review,"inlineIndex"));
                assertNotNull(list);
                assertEquals("One list row per exact word, including uncertainty",3,list.getAdapter().getCount());
                assertTrue(listAction.performClick());
            });
            auditCapture("10-atlas-deux-mots-avant");
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                // This fixture isolates the screen transition after the exact audio ends.
                // The real online/offline media gates are exercised in separate scenarios.
                setField(review,"listenedCorrectionWord",firstWord);
                call(review,"paint",new Class<?>[0]);
                var ack=(Button)field(review,"ack");
                assertTrue(ack.isEnabled()&&ack.performClick());
                var snapshot=new RecitationJournalStore(activity).snapshot(Instant.now());
                assertEquals(Verdict.ACKNOWLEDGED,snapshot.verdicts.get(first.id));
                assertEquals(Verdict.ACKNOWLEDGED,snapshot.verdicts.get(extra.id));
                assertEquals(Verdict.SIGNALLED,snapshot.verdicts.get(second.id));
                assertEquals(secondWord,((Event)field(review,"selected")).word);
                var position=(android.widget.TextView)field(review,"correctionPosition");
                assertEquals(activity.getString(R.string.voice_review_word_position,1,1),position.getText().toString());
                assertFalse("The next word cannot inherit the previous listening receipt",ack.isEnabled());
            });
            assertRendered(screen,"readingQuickReview",
                "(()=>{const a=[...document.querySelectorAll('#voice-anomaly-highlights g[data-voice-ids]')];"
                +"const find=id=>a.find(e=>e.dataset.voiceIds.split(' ').includes(id));"
                +"const pending=find("+JSONObject.quote(second.id)+");"
                +"return !find("+JSONObject.quote(first.id)+")&&!find("+JSONObject.quote(extra.id)+")"
                +"&&pending&&!!pending.querySelector('[data-voice-mark=highlight][stroke=none]');})()");
            auditCapture("11-atlas-un-mot-apres");
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                setField(review,"listenedCorrectionWord",secondWord);
                call(review,"paint",new Class<?>[0]);
                var ack=(Button)field(review,"ack");
                assertTrue(ack.isEnabled()&&ack.performClick());
                var position=(android.widget.TextView)field(review,"correctionPosition");
                assertEquals(activity.getResources().getQuantityString(R.plurals.voice_review_words_remaining,0,0),
                    position.getText().toString());
                assertTrue("One optional doubt never blocks turning",allowTurn(activity,page));
            });
        }
    }

    @Test public void densePageTwelveKeepsVerseSignsAndOptionalDoubtsSeparate() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        setAuditProfile(app);
        final int page=12;
        String session="dense-folio-12";
        List<Event> fixture=new ArrayList<>();
        var words=WordGeometryRepository.shared(app).wordsForPage(page);
        assertTrue("Full canonical page available",words.size()>40);
        JSONArray exposed=new JSONArray();
        for(var b:words)exposed.put(b.boxJson());
        for(int i=0;i<40;i++){
            var b=words.get((i*(words.size()-1))/39);
            boolean neutral=i%5<3, vowel=i%5==4;
            fixture.add(report(session,"MASKED_READING",new Word(page,b.surah,b.ayah,b.word),
                neutral?null:(vowel?"tashkeel":"normal"),
                vowel?Category.NATIVE_VOWEL:Category.NATIVE_PRONUNCIATION));
        }
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                setField(activity,"readingVoiceSession",session);
                setField(activity,"readingVoicePage",page);
                setField(activity,"readingPageUnassessed",false);
                assertTrue(VoiceCorrectionLevel.ESSENTIAL.save(activity));
                assertTrue(new RecitationJournalStore(activity).append(fixture));
                assertEquals(16,VoiceQuickReview.blockingPending(activity,fixture).size());
                assertFalse("Confirmed entries still block the page",allowTurn(activity,page));
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                assertEquals("All reports remain available, optional ones included",40,
                    ((java.util.List<?>)field(review,"rows")).size());
                ((MushafView)field(activity,"mushaf")).setVoiceWordBoxes(page,exposed);
            });
            assertRendered(screen,"readingQuickReview",
                "(()=>{const s=document.querySelector('#mushaf svg'),m=s.querySelector('#voice-anomaly-highlights');"
                +"if(!m||m.querySelectorAll('g[data-voice-style=neutral]').length!==24)return false;"
                +"const spine=document.getElementById('centermark');if(!spine||getComputedStyle(spine).visibility!=='hidden')return false;"
                +"const signs=[...s.querySelectorAll('#ayah_markers > g')].map(e=>e.getBoundingClientRect()).filter(r=>r.width>0&&r.height>0);"
                +"const cues=[...m.querySelectorAll('[data-voice-mark]')].filter(e=>getComputedStyle(e).visibility==='visible');"
                +"const intersects=(a,b)=>a.left<b.right&&a.right>b.left&&a.top<b.bottom&&a.bottom>b.top;"
                +"return signs.length>0&&cues.length>0&&!m.querySelector('path,circle,[stroke-dasharray]')"
                +"&&m.querySelectorAll('g[data-voice-style=neutral][data-voice-selected=false] [data-voice-mark]').length>=24"
                +"&&cues.every(e=>e.dataset.voiceMark==='highlight'&&e.getAttribute('stroke')==='none'&&e.getAttribute('fill-opacity')==='.29'"
                +"&&signs.every(r=>!intersects(r,e.getBoundingClientRect())));})()");
            auditCapture("05-page12-quarante-signalements");
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var action=(android.widget.Button)field(review,"reviewWordsButton");
                assertTrue("The word list action is visible and focusable",action.isShown()&&action.isFocusable());
                assertEquals(activity.getString(R.string.voice_review_show_words),action.getText().toString());
                android.graphics.Rect window=new android.graphics.Rect();
                assertTrue("The word list action has a visible hit area",action.getGlobalVisibleRect(window));
                assertEquals("The action is not clipped vertically",action.getHeight(),window.height());
                assertTrue("The list entry is not hidden off the edge",window.width()>=Math.min(action.getWidth(),48));
                assertTrue(action.performClick());
                assertEquals(activity.getString(R.string.voice_review_close_words),action.getText().toString());
                var list=wordChoices((android.view.View)field(review,"inlineIndex"));
                assertNotNull("Tapping See words opens the actual list",list);
            });
            auditCapture("08-page12-liste-des-mots");
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var list=wordChoices((android.view.View)field(review,"inlineIndex"));
                assertNotNull(list);
                int position=-1;
                for(int i=0;i<list.getAdapter().getCount();i++){
                    if(VoiceCorrectionLevel.neutral((Event)list.getAdapter().getItem(i))){position=i;break;}
                }
                assertTrue("At least one optional word is in the real list",position>=0);
                var row=(android.widget.TextView)list.getAdapter().getView(position,null,list);
                assertTrue(row.getText().toString().contains(activity.getString(R.string.voice_review_unrecognized_word)));
                assertTrue(list.performItemClick(null,position,list.getAdapter().getItemId(position)));
            });
            awaitReviewState(screen,"readingQuickReview","Selected optional word is shown without becoming a fault",review->{
                Event selected=(Event)field(review,"selected");
                var label=(android.widget.TextView)field(review,"selectedWordLabel");
                return selected!=null&&VoiceCorrectionLevel.neutral(selected)
                    && label.isShown()&&label.getText().length()>0;
            });
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var detail=(android.widget.TextView)field(review,"nativeDetail");
                assertEquals(activity.getString(R.string.voice_review_unrecognized_word),detail.getText().toString());
                var action=(android.widget.Button)field(review,"reviewWordsButton");
                assertEquals(activity.getString(R.string.voice_review_show_words),action.getText().toString());
            });
            assertRendered(screen,"readingQuickReview",
                "(()=>{const g=document.querySelector('#voice-anomaly-highlights g[data-voice-style=neutral][data-voice-selected=true]');"
                +"const chosen=g&&g.querySelector('[data-voice-mark]');"
                +"return !!chosen&&chosen.getAttribute('fill-opacity')==='.29'&&chosen.getAttribute('stroke')==='none';})()");
            auditCapture("07-page12-mot-a-verifier-selectionne");
            screen.onActivity(activity->{
                var journal=new RecitationJournalStore(activity);
                java.util.Set<String> ids=new java.util.HashSet<>();
                for(Event e:fixture)ids.add(e.id);
                assertFalse("The display must not record any correction or progress credit",
                    journal.events().stream().anyMatch(e->ids.contains(e.report)));
                assertEquals(16,VoiceQuickReview.blockingPending(activity,fixture).size());
            });
        }
    }

    @Test public void actualFatihaHitOffersOnlyTheTwoOverlappingCorrections() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        setAuditProfile(app);
        String session="overlapping-word-test-"+UUID.randomUUID();
        Event exclusive=report(session,"READING",new Word(1,1,1,2),"normal",Category.NATIVE_PRONUNCIATION);
        Event left=report(session,"READING",new Word(1,1,1,3),"normal",Category.NATIVE_PRONUNCIATION);
        Event right=report(session,"READING",new Word(1,1,1,4),"tashkeel",Category.NATIVE_VOWEL);
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,1))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                setField(activity,"readingVoiceSession",session);
                setField(activity,"readingVoicePage",1);
                setField(activity,"readingPageUnassessed",false);
                assertTrue(new RecitationJournalStore(activity).append(List.of(exclusive,left,right)));
                assertFalse(allowTurn(activity,1));
            });
            assertRendered(screen,"readingQuickReview",
                "document.querySelectorAll('#voice-word-hit-targets [data-voice-ids]').length>=3");
            auditCapture("00-fatiha-avant-choix");
            tapMushafWordCenter(screen,"readingQuickReview",left.id,false);
            awaitReviewState(screen,"readingQuickReview","The real overlap opens its two-item choice list",review->{
                android.view.View index=(android.view.View)field(review,"inlineIndex");
                return index!=null&&wordChoices(index)!=null;
            });
            awaitReviewState(screen,"readingQuickReview","Both 48dp choices fit at once",
                review->{
                    var menu=wordChoices((android.view.View)field(review,"inlineIndex"));
                    return menu!=null&&menu.getChildCount()==2&&menu.getChildAt(0).getHeight()>0
                        &&menu.getChildAt(1).getBottom()<=menu.getHeight();
                });
            auditCapture("01-fatiha-choix-des-mots");
            screen.onActivity(activity->{
                VoiceQuickReview review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var list=wordChoices((android.view.View)field(review,"inlineIndex"));
                assertEquals(2,list.getAdapter().getCount());
                assertEquals(left.id,((Event)list.getAdapter().getItem(0)).id);
                assertEquals(right.id,((Event)list.getAdapter().getItem(1)).id);
                assertTrue(list.performItemClick(null,1,list.getAdapter().getItemId(1)));
                assertEquals(right.id,((Event)field(review,"selected")).id);
            });
            tapExactMushafWord(screen,"readingQuickReview",exclusive.id);
            awaitReviewState(screen,"readingQuickReview","The unambiguous neighbour opens directly",review->
                field(review,"inlineIndex")==null&&exclusive.id.equals(((Event)field(review,"selected")).id));
            assertRendered(screen,"readingQuickReview",
                "(function(){const g=document.querySelector('#voice-anomaly-highlights');"
                +"return !!g&&!g.querySelector('[data-voice-focus], rect[stroke-dasharray]')"
                +"&&Array.from(g.querySelectorAll('path[stroke]')).every(e=>e.dataset.voiceMark==='neutral'"
                +"||e.dataset.voiceMark==='uncertain');})()");
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var label=(android.widget.TextView)field(review,"audioScope");
                var listen=(Button)field(review,"wordListenButton");
                assertFalse(label.getText().toString().contains("QuranHive"));
                assertFalse(listen.getContentDescription().toString().contains("QuranHive"));
            });
            auditCapture("02-fatiha-mot-selectionne");
            awaitReviewState(screen,"readingQuickReview","Word audio action ready",review->
                ((Button)field(review,"wordListenButton")).isEnabled());
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                var button=(Button)field(review,"wordListenButton");
                long generation=(Long)field(review,"wordPlaybackGeneration");

                // Seed the in-flight state on the UI thread; no network or timing dependency.
                setField(review,"wordRequest",new QuranHiveAudioRequest());
                assertTrue(button.performClick());
                assertNull(field(review,"wordRequest"));
                assertNull(field(review,"wordPlayer"));
                assertNull(field(review,"listenedCorrectionWord"));
                assertEquals(generation+1,(long)(Long)field(review,"wordPlaybackGeneration"));
                assertEquals(activity.getString(R.string.voice_quranhive_action),button.getText().toString());

                // Same transition for a player already allocated, including async preparation.
                setField(review,"wordPlayer",new android.media.MediaPlayer());
                assertTrue(button.performClick());
                assertNull(field(review,"wordRequest"));
                assertNull(field(review,"wordPlayer"));
                assertNull(field(review,"listenedCorrectionWord"));
                assertEquals(generation+2,(long)(Long)field(review,"wordPlaybackGeneration"));
                assertEquals(exclusive.id,((Event)field(review,"selected")).id);
                assertFalse(((Button)field(review,"ack")).isEnabled());
            });
        }
    }

    private static void auditCapture(String name) {
        String suffix=InstrumentationRegistry.getArguments().getString("auditVisual","");
        if(suffix.matches("smartphone|profil-boox")) {
            String language=InstrumentationRegistry.getArguments().getString("inter_locale","");
            if(language.matches("fr|en|wo")) suffix+="-"+language;
            HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot(name+"-"+suffix+".png");
        }
    }

    @Test public void actualJokerDialogShowsSevenDatesAndResumption() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        setAuditProfile(app);
        assertTrue(HaafidhActivity.setLanguage(app,0));
        HifzClock.setClockForTests(java.time.Clock.fixed(Instant.parse("2026-12-16T12:00:00Z"),
            java.time.ZoneOffset.UTC));
        try(ActivityScenario<SettingsActivity> screen=ActivityScenario.launch(SettingsActivity.class)){
            var date=java.time.LocalDate.of(2026,12,16);
            screen.onActivity(activity->{
                try {
                    var m=SettingsActivity.class.getDeclaredMethod("chooseJokerStart",
                        android.widget.LinearLayout.class,java.time.LocalDate.class);
                    m.setAccessible(true);
                    // Only preview the date: confirmation is never clicked and saves nothing.
                    m.invoke(activity,new android.widget.LinearLayout(activity),date);
                } catch(ReflectiveOperationException e) {throw new AssertionError(e);}
            });
            boolean picked=false;
            for(int i=0;i<20&&!picked;i++) {
                java.util.concurrent.atomic.AtomicBoolean selected=new java.util.concurrent.atomic.AtomicBoolean();
                screen.onActivity(activity->{
                    for(var root:android.view.inspector.WindowInspector.getGlobalWindowViews()){
                        if(!root.isShown()) continue;
                        var list=wordChoices(root);
                        if(list==null||list.getAdapter()==null) continue;
                        for(int row=0;row<list.getAdapter().getCount();row++){
                            if(!String.valueOf(list.getAdapter().getItem(row)).contains("16/12/2026")) continue;
                            assertTrue(list.performItemClick(null,row,list.getAdapter().getItemId(row)));
                            selected.set(true);return;
                        }
                    }
                });
                picked=selected.get();
                if(!picked)android.os.SystemClock.sleep(250);
            }
            assertTrue("The actual date choice contains Wednesday 16/12/2026",picked);
            auditCapture("06-joker-dates-et-reprise");
            assertEquals(java.time.LocalDate.of(2026,12,23),JokerCalendar.endForNewStart(date).plusDays(1));
        } finally { HifzClock.resetClockForTests(); }
    }

    private static void setAuditProfile(Context context) {
        String suffix=InstrumentationRegistry.getArguments().getString("auditVisual","");
        if(suffix.equals("smartphone")||suffix.equals("profil-boox")||suffix.equals("tablette")){
            String language=InstrumentationRegistry.getArguments().getString("inter_locale","fr");
            assertTrue(HaafidhActivity.setLanguage(context,"wo".equals(language)?2:"en".equals(language)?1:0));
            assertTrue(HaafidhActivity.setDisplayProfile(context,suffix.equals("smartphone")
                ?HaafidhActivity.DisplayProfile.SMARTPHONE:suffix.equals("tablette")
                    ?HaafidhActivity.DisplayProfile.TABLET:HaafidhActivity.DisplayProfile.BOOX));
        }
    }

    @Test public void actualPassageDialogLetsTheReaderChooseTheRightLap() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        setAuditProfile(app);
        assertTrue(HaafidhActivity.setLanguage(app,0));
        var geometry=GeometryRepository.get(app);
        var a=new VerseRef(2,94);
        var b=new VerseRef(2,95);
        var prefs=new HifzPrefs(app);
        assertTrue(prefs.setV6AcquiredRanges(List.of(new VerseRange(a,b)),geometry));
        prefs.setActiveMurajaahCursor(a);
        try(ActivityScenario<HifzSessionActivity> screen=ActivityScenario.launch(
                new Intent(app,HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
                    .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE,"2026-12-16"))){
            awaitPage(screen);
            screen.onActivity(activity->{
                setField(activity,"murajaahPlan",new GeometryRepository.EligibleLinePlan(a,b,3,List.of(a,b,a,b)));
                setField(activity,"murajaahActualEnd",b);
                setField(activity,"murajaahEndIndex",-1);
                try {
                    var m=HifzSessionActivity.class.getDeclaredMethod("chooseMurajaahOccurrence");
                    m.setAccessible(true);
                    assertEquals(true,m.invoke(activity));
                } catch (ReflectiveOperationException e) {throw new AssertionError(e);}
                var dialog=(android.app.AlertDialog)field(activity,"murajaahOccurrenceDialog");
                assertTrue(dialog.isShowing());
                assertEquals(2,dialog.getListView().getAdapter().getCount());
            });
            auditCapture("05-revision-choix-du-passage");
        }
    }

    private static android.widget.ListView wordChoices(android.view.View view){
        if(view instanceof android.widget.ListView)return (android.widget.ListView)view;
        if(view instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                android.widget.ListView match=wordChoices(group.getChildAt(i));
                if(match!=null)return match;
            }
        }
        return null;
    }

    /** BOOX acceptance: uncertainty remains visible without becoming a reason to block. */
    @Test public void uncertainMarksStayVisibleButDoNotBlockEitherMode() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,5))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            verifyUncertaintyDoesNotBlock(screen,"readingQuickReview","page","MASKED_READING");
        }
        verifyPreviousDoubtDoesNotRevealWordOnNewTake(app);
        verifyListeningFinishesOnlyTheSelectedWordWithoutRecording(app,4,17,1,2,"مثلهم",false);
        verifyListeningFinishesOnlyTheSelectedWordWithoutRecording(app,48,282,128,127,"عليم",true);
        verifyQuranHiveCompoundPositions(app);
        verifyFolio515StartScopes(app);
        chooseAlHujuratOnTheActualFolio(app);
        var prefs=new HifzPrefs(app);
        var geometry=GeometryRepository.get(app);
        var start=new VerseRef(2,27); // The actual exercise starts halfway through folio 5.
        assertEquals(5,geometry.pageForVerse(start));
        assertTrue(prefs.setV6AcquiredRanges(List.of(new VerseRange(start,new VerseRef(2,40))),geometry));
        prefs.setActiveMurajaahCursor(start);
        try(ActivityScenario<HifzSessionActivity> screen=ActivityScenario.launch(
                new Intent(app,HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
                    .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE,"2026-10-30"))){
            awaitPage(screen);
            verifyUncertaintyDoesNotBlock(screen,"voiceQuickReview","currentPage","ACTIVE_REVIEW");
        }
    }

    @Test public void deferredExactWordSurvivesBackupAndInterruptedRestore() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        new HifzPrefs(app);
        new DashboardLedger(app);
        String session="backup-word-"+UUID.randomUUID();
        var first=report(session,"READING",new Word(4,2,17,1),"normal",Category.NATIVE_PRONUNCIATION);
        var second=report(session,"READING",new Word(4,2,17,2),"normal",Category.NATIVE_PRONUNCIATION);
        try(ActivityScenario<StudyReaderActivity> opened=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,4))){
            awaitPage(opened);
        }
        var journal=new RecitationJournalStore(app);
        assertTrue(journal.append(List.of(first,second)));
        var local=VoiceQuickReview.deferredPreferences(app);
        assertTrue(local.edit().putBoolean(first.id,true).commit());
        JSONObject backup=HifzBackup.export(app);
        assertEquals(1,backup.getJSONObject("deferred_voice_words").length());
        assertTrue(backup.getJSONObject("deferred_voice_words").getJSONObject(first.id).getBoolean("v"));
        assertTrue(local.edit().clear().commit());
        HifzBackup.restore(app,backup);
        assertTrue(VoiceQuickReview.deferred(app,first));
        assertFalse(VoiceQuickReview.deferred(app,second));
        assertEquals(Verdict.SIGNALLED,journal.snapshot(Instant.now()).verdicts.get(first.id));
        JSONObject old=new JSONObject(backup.toString());
        old.remove("deferred_voice_words");
        HifzBackup.restore(app,old);
        assertTrue("Older files do not erase a surviving local deferral",VoiceQuickReview.deferred(app,first));
        JSONObject broken=new JSONObject(backup.toString());
        broken.getJSONObject("deferred_voice_words").put("unlinked",
            new JSONObject().put("t","b").put("v",true));
        String revision=HifzBackup.restoreRevision(app);
        try{HifzBackup.restore(app,broken);fail("Orphan deferral must be rejected");}
        catch(org.json.JSONException expected){assertEquals(revision,HifzBackup.restoreRevision(app));}
        assertTrue(local.edit().clear().putBoolean(second.id,true).commit());
        HifzBackup.failAfterStoreForTest="DEFERRED_WORDS";
        try {
            HifzBackup.restore(app,backup);
            fail("Expected simulated interruption");
        } catch(AssertionError simulated) {
            assertEquals("Simulated process death after DEFERRED_WORDS",simulated.getMessage());
        } finally {HifzBackup.failAfterStoreForTest=null;}
        HifzBackup.recoverIfNecessary(app);
        assertFalse(VoiceQuickReview.deferred(app,first));
        assertTrue(VoiceQuickReview.deferred(app,second));
        assertEquals(Verdict.SIGNALLED,journal.snapshot(Instant.now()).verdicts.get(second.id));
        assertTrue("Not a correction decision in either direction",
            journal.events().stream().noneMatch(e->first.id.equals(e.report)||second.id.equals(e.report)));
    }

    /** Disposable emulator only. Exercise a real cache miss and failed audio request, never just a mock error. */
    @Test public void coldWordAudioInAirplaneModeCanBeDeferredWithoutCorrectingOtherWords() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        setAuditProfile(app);
        int oldAirplane=android.provider.Settings.Global.getInt(app.getContentResolver(),"airplane_mode_on",0);
        int oldWifi=android.provider.Settings.Global.getInt(app.getContentResolver(),"wifi_on",0);
        var network=app.getSystemService(android.net.ConnectivityManager.class);
        int page=4;
        String session="offline-word-"+UUID.randomUUID();
        Event first=report(session,"READING",new Word(page,2,17,1),"normal",Category.NATIVE_PRONUNCIATION);
        Event second=report(session,"READING",new Word(page,2,17,2),"normal",Category.NATIVE_PRONUNCIATION);
        QuranHiveWordStore store=QuranHiveWordStore.shared(app);
        for(Event event:List.of(first,second)){
            QuranHiveWordReference ref=store.lookup(event.word);
            assertNotNull(ref);
            File clip=new File(store.cacheDir(),ref.clip);
            assertTrue("Start with a cold cache for this word",!clip.exists()||clip.delete());
        }
        try{
            shell("cmd connectivity airplane-mode enable");
            shell("svc wifi disable");
            for(int wait=0;wait<30&&network.getActiveNetwork()!=null;wait++)android.os.SystemClock.sleep(200);
            assertNull("No Android network route before requesting uncached audio",network.getActiveNetwork());
            try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,page))){
                awaitPage(screen);
                screen.onActivity(activity->{
                    if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                    assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
                });
                awaitPage(screen);
                screen.onActivity(activity->{
                    setField(activity,"readingVoiceSession",session);
                    setField(activity,"readingVoicePage",page);
                    setField(activity,"readingPageUnassessed",false);
                    assertTrue(new RecitationJournalStore(activity).append(List.of(first,second)));
                    assertFalse("Both confirmed reports initially block",allowTurn(activity,page));
                });
                postponeAfterRealAudioFailure(screen,first);
                screen.onActivity(activity->{
                    var snapshot=new RecitationJournalStore(activity).snapshot(Instant.now());
                    assertEquals(Verdict.SIGNALLED,snapshot.verdicts.get(first.id));
                    assertEquals(Verdict.SIGNALLED,snapshot.verdicts.get(second.id));
                    assertTrue(VoiceQuickReview.deferred(activity,first));
                    assertFalse(VoiceQuickReview.deferred(activity,second));
                    assertEquals(List.of(second),VoiceQuickReview.blockingPending(activity,List.of(first,second)));
                    assertFalse("The untouched confirmed neighbour still blocks",allowTurn(activity,page));
                });
                assertRendered(screen,"readingQuickReview",
                    "Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-deferred=\"1\"]')).some(e=>e.dataset.voiceIds.split(' ').includes("
                        +JSONObject.quote(first.id)+")&&getComputedStyle(e).visibility==='visible')");
                auditCapture("04-mode-avion-mot-reporte");
                postponeAfterRealAudioFailure(screen,second);
                screen.onActivity(activity->{
                    var journal=new RecitationJournalStore(activity);
                    assertFalse("No correction decision or credit exists for either report",
                        journal.events().stream().anyMatch(e->first.id.equals(e.report)||second.id.equals(e.report)));
                    assertTrue("Only explicit deferrals remove the navigation lock",allowTurn(activity,page));
                    var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                    review.close();
                    setField(activity,"readingVoiceSession","new-reading-review-"+UUID.randomUUID());
                    activity.onVoiceMarkerTap(first.id);
                    review=(VoiceQuickReview)field(activity,"readingQuickReview");
                    assertTrue("An earlier deferred mark opens even from a new review on that folio",review.open());
                    assertEquals(first.id,((Event)field(review,"selected")).id);
                    assertEquals(Verdict.SIGNALLED,journal.snapshot(Instant.now()).verdicts.get(first.id));
                });
            }
        }finally{
            shell("cmd connectivity airplane-mode "+(oldAirplane==1?"enable":"disable"));
            shell("svc wifi "+(oldWifi!=0?"enable":"disable"));
        }
    }

    private static void postponeAfterRealAudioFailure(ActivityScenario<StudyReaderActivity> screen,Event event){
        awaitReviewState(screen,"readingQuickReview","The exact word can be tried",review->{
            Event selected=(Event)field(review,"selected");
            return selected!=null&&event.id.equals(selected.id)&&((Button)field(review,"wordListenButton")).isEnabled();
        });
        screen.onActivity(activity->{
            var review=(VoiceQuickReview)field(activity,"readingQuickReview");
            assertEquals(android.view.View.GONE,((Button)field(review,"wordPostponeButton")).getVisibility());
            assertTrue(((Button)field(review,"wordListenButton")).performClick());
        });
        awaitReviewState(screen,"readingQuickReview","Unavailable exact audio offers a separate postponement",
            review->((Button)field(review,"wordPostponeButton")).getVisibility()==android.view.View.VISIBLE);
        if (event.word.equals(new Word(4,2,17,1))) auditCapture("03-mode-avion-reecouter-plus-tard");
        screen.onActivity(activity->{
            var review=(VoiceQuickReview)field(activity,"readingQuickReview");
            assertFalse("Audio failure cannot be acknowledged",((Button)field(review,"ack")).isEnabled());
            assertTrue(((Button)field(review,"wordPostponeButton")).performClick());
        });
    }

    private static void verifyPreviousDoubtDoesNotRevealWordOnNewTake(Context app) throws Exception {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
            .grantRuntimePermission(app.getPackageName(),android.Manifest.permission.RECORD_AUDIO);
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,5))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                String session="previous-doubt-"+UUID.randomUUID();
                setField(activity,"readingVoiceSession",session);
                setField(activity,"readingVoicePage",5);
                setField(activity,"readingPageUnassessed",false);
                Event earlier;
                try{
                    earlier=report(session,"MASKED_READING",new Word(5,2,27,2),null,
                        Category.NATIVE_PRONUNCIATION);
                }catch(JSONException bad){throw new AssertionError(bad);}
                assertTrue(new RecitationJournalStore(activity).append(List.of(earlier)));
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue("Start the new masked take with the primary microphone",
                    ((Button)field(activity,"readingMic")).performClick());
                assertEquals("The new take must have started on the same exercise",
                    session,field(activity,"readingVoiceSession"));
                assertTrue("The new take is not yet evaluated",(Boolean)field(activity,"readingPageUnassessed"));
                ActiveVoiceController controller=(ActiveVoiceController)field(activity,"readingVoice");
                assertNotNull(controller);
                call(activity,"updateReadingVoiceDisplay",new Class<?>[0]);
                assertEquals("A previous doubt must not add a word to the live mask holes",
                    controller.visibleBoxes(5).toString(),field(activity,"readingVoiceBoxes"));
                assertTrue("The doubt remains in the previous review, not erased to pass the test",
                    new RecitationJournalStore(activity).events().stream().anyMatch(e->earlier.id.equals(e.id)));
                assertTrue(VoiceQuickReview.blockingPending(activity,List.of(earlier)).isEmpty());
            });
        }
    }

    @Test public void canonicalFolioStartsAndContinuationsKeepTheirExactWords() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        setAuditProfile(app);
        verifyFolio515StartScopes(app);
        var geometry=GeometryRepository.get(app);
        var boxes=WordGeometryRepository.shared(app);
        var traverse=List.of(new VerseRef(2,281),new VerseRef(2,282),new VerseRef(2,283));
        var middle=ActiveVoicePassage.createPageAt(geometry,boxes,traverse,1,48).scope.wordsOnPage(48);
        assertEquals("A whole folio is one long verse here",128,middle.size());
        assertTrue(middle.contains(new Word(48,2,282,128)));
        var after=ActiveVoicePassage.createPageAt(geometry,boxes,traverse,2,49).scope.wordsOnPage(49);
        assertTrue(after.contains(new Word(49,2,283,1)));
        assertTrue(after.stream().allMatch(w->w.surah==2&&w.ayah==283));
        var folioEnd=ActiveVoicePassage.readingRoute(geometry,604);
        int nasEnd=folioEnd.indexOf(new VerseRef(114,6));
        assertTrue(nasEnd>=0);
        var terminal=ActiveVoicePassage.createPageAt(geometry,boxes,folioEnd,nasEnd,604).scope.wordsOnPage(604);
        assertEquals(3,terminal.size());
        assertTrue(terminal.contains(new Word(604,114,6,3)));
        chooseAlHujuratOnTheActualFolio(app);
    }

    @Test public void personalPostNasUsesHizbWithoutDisplacingStartedJuki() {
        Context app=ApplicationProvider.getApplicationContext();
        String name="post-nas-audit-"+UUID.randomUUID();
        var store=app.getSharedPreferences(name,Context.MODE_PRIVATE);
        var today=java.time.LocalDate.of(2026,12,19);
        try {
            HifzClock.setClockForTests(java.time.Clock.fixed(
                today.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(),java.time.ZoneOffset.UTC));
            assertTrue(store.edit().putBoolean(ItqanRegimeStore.INITIAL_TAIL_COMPLETED,true)
                .putString(JuzMaintenanceStore.RECEIPT+today.minusDays(1),"acquis").commit());
            var prefs=new HifzPrefs(store);
            assertTrue(prefs.itqanPostNasMaintenance());
            var before=new HashMap<>(store.getAll());
            assertFalse("New personal sessions are routed to the existing hizb engine",prefs.usesJuzMaintenance());
            assertEquals(before,store.getAll());
            String draft="{\"juz\":7,\"opened\":\"2026-12-18\",\"phase\":\"RECALL\",\"index\":2,\"revealed\":[]}";
            assertTrue(store.edit().putString(JuzMaintenanceStore.DRAFT,draft).commit());
            assertTrue(new HifzPrefs(store).usesJuzMaintenance());
            assertEquals(draft,store.getString(JuzMaintenanceStore.DRAFT,""));
            assertTrue(store.edit().remove(JuzMaintenanceStore.DRAFT)
                .putString(JuzMaintenanceStore.RECEIPT+today,"fait").commit());
            assertTrue("The completion screen remains on the old route for this day",new HifzPrefs(store).usesJuzMaintenance());
            HifzClock.setClockForTests(java.time.Clock.fixed(
                today.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant(),java.time.ZoneOffset.UTC));
            assertFalse("The next day's new session returns to hizb",new HifzPrefs(store).usesJuzMaintenance());
            assertEquals("fait",store.getString(JuzMaintenanceStore.RECEIPT+today,""));
            assertEquals("acquis",store.getString(JuzMaintenanceStore.RECEIPT+today.minusDays(1),""));
        } finally {
            HifzClock.resetClockForTests();
            app.deleteSharedPreferences(name);
        }
    }

    private static void chooseAlHujuratOnTheActualFolio(Context app)throws Exception{
        var ui=InstrumentationRegistry.getInstrumentation().getUiAutomation();
        ui.grantRuntimePermission(app.getPackageName(),android.Manifest.permission.RECORD_AUDIO);
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,515))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue("Start from the real reading toolbar",((Button)field(activity,"readingMic")).performClick());
            });
            tapAlHujuratChoice(ui);
            var selectedScope=new AtomicReference<ActiveVoicePassage>();
            for(int i=0;i<30&&selectedScope.get()==null;i++){
                screen.onActivity(activity->{
                    Object controller=field(activity,"readingVoice");
                    if(controller!=null)selectedScope.set((ActiveVoicePassage)field(controller,"passage"));
                });
                if(selectedScope.get()==null)android.os.SystemClock.sleep(120);
            }
            assertNotNull("The selected start reaches the real reading controller",selectedScope.get());
            var words=selectedScope.get().scope.wordsOnPage(515);
            assertTrue(words.contains(new Word(515,49,1,1)));
            assertTrue("The real take starts at 49:1 and never sends Al-Fath as missing words",
                words.stream().allMatch(w->w.surah==49));
        }
    }

    private static void tapAlHujuratChoice(android.app.UiAutomation ui) throws Exception {
        android.graphics.Rect choice=null;
        for(int i=0;i<30&&choice==null;i++){
            var root=ui.getRootInActiveWindow();
            if(root!=null){
                for(var row:root.findAccessibilityNodeInfosByText("49:1")){
                    String label=row.getText()==null?"":row.getText().toString().trim();
                    if(!label.startsWith("49:1")||!label.contains("الحجرات"))continue;
                    var bounds=new android.graphics.Rect();
                    row.getBoundsInScreen(bounds);
                    if(!bounds.isEmpty()){choice=bounds;break;}
                }
            }
            if(choice==null)android.os.SystemClock.sleep(120);
        }
        assertNotNull("Offer the actual 49:1 start, even when Al-Fath is earlier on the same folio",choice);
        auditCapture("06-al-hujurat-choix");
        shell("input tap "+choice.centerX()+" "+choice.centerY());
    }

    @Test public void actualMaskedRecitationOfHujuratStartsAtSourateAndReachesFolioEdge() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        var ui=InstrumentationRegistry.getInstrumentation().getUiAutomation();
        ui.grantRuntimePermission(app.getPackageName(),android.Manifest.permission.RECORD_AUDIO);
        byte[] reading=audioFixture("folio-515-from-49-1.pcm");
        var fed=new java.util.concurrent.atomic.AtomicInteger();
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,515))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                call(activity,"ensureReadingVoiceController",new Class<?>[0]);
                connectActiveWitness(activity,(ActiveVoiceController)field(activity,"readingVoice"),reading,fed);
                assertTrue(((Button)field(activity,"readingMic")).performClick());
            });
            tapAlHujuratChoice(ui);
            verifyHujuratFolioWitness(screen,"readingVoice","readingQuickReview","page",reading,fed);
        }
    }

    @Test public void actualActiveRecitationOfHujuratStartsAtSourateAndReachesFolioEdge() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        var ui=InstrumentationRegistry.getInstrumentation().getUiAutomation();
        ui.grantRuntimePermission(app.getPackageName(),android.Manifest.permission.RECORD_AUDIO);
        byte[] reading=audioFixture("folio-515-from-49-1.pcm");
        var fed=new java.util.concurrent.atomic.AtomicInteger();
        var geometry=GeometryRepository.get(app);
        var prefs=new HifzPrefs(app);
        var start=new VerseRef(49,1);
        assertTrue("Disposable test profile clears default pending range",prefs.setV6StabilizationRanges(List.of(),geometry));
        assertTrue(prefs.setV6AcquiredRanges(List.of(new VerseRange(start,new VerseRef(49,18))),geometry));
        prefs.setActiveMurajaahCursor(start);
        try(ActivityScenario<HifzSessionActivity> screen=ActivityScenario.launch(
                new Intent(app,HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
                    .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE,"2026-12-19"))){
            awaitPage(screen);
            screen.onActivity(activity->{
                assertEquals(515,field(activity,"currentPage"));
                call(activity,"ensureActiveVoiceController",new Class<?>[0]);
                connectActiveWitness(activity,(ActiveVoiceController)field(activity,"voiceController"),reading,fed);
                assertTrue(((Button)field(activity,"voiceMicButton")).performClick());
            });
            verifyHujuratFolioWitness(screen,"voiceController","voiceQuickReview","currentPage",reading,fed);
        }
    }

    private static <T extends Activity> void verifyHujuratFolioWitness(ActivityScenario<T> screen,
            String voiceField,String reviewField,String pageField,byte[] reading,
            java.util.concurrent.atomic.AtomicInteger fed) throws Exception {
        var confirmedStart=new AtomicReference<ActiveVoicePassage>();
        long deadline=android.os.SystemClock.elapsedRealtime()+reading.length/32+95_000;
        var finished=new java.util.concurrent.atomic.AtomicBoolean();
        while(!finished.get()&&android.os.SystemClock.elapsedRealtime()<deadline){
            screen.onActivity(activity->{
                var voice=(ActiveVoiceController)field(activity,voiceField);
                if(voice!=null&&field(voice,"passage") instanceof ActiveVoicePassage){
                    confirmedStart.set((ActiveVoicePassage)field(voice,"passage"));
                    // The production controller can stop at its recognized boundary before EOF.
                    finished.set(fed.get()>=reading.length||fed.get()>=reading.length*4/5&&!voice.busy());
                }
            });
            if(!finished.get()) android.os.SystemClock.sleep(250);
        }
        screen.onActivity(activity->{
            var controller=(ActiveVoiceController)field(activity,voiceField);
            var review=(VoiceQuickReview)field(activity,reviewField);
            var result=new android.os.Bundle();
            result.putInt("haafidh_hujurat_expected_pcm_bytes",reading.length);
            result.putInt("haafidh_hujurat_delivered_pcm_bytes",fed.get());
            result.putBoolean("haafidh_hujurat_capture_busy",controller!=null&&controller.busy());
            result.putBoolean("haafidh_hujurat_terminal_seen",controller!=null&&controller.nativePageTailObserved());
            result.putBoolean("haafidh_hujurat_review_open",review!=null&&review.open());
            InstrumentationRegistry.getInstrumentation().sendStatus(0,result);
        });
        assertTrue("The paced PCM actually reached the production recorder",fed.get()>=reading.length*4/5);
        assertNotNull("Started scope obtained from the live controller",confirmedStart.get());
        var words=confirmedStart.get().scope.wordsOnPage(515);
        assertEquals("Only Al-Hujurat appears in this take",63,words.size());
        assertTrue(words.stream().allMatch(w->w.surah==49));
        assertTrue(words.contains(new Word(515,49,1,1)));
        awaitReviewState(screen,reviewField,"Actual end-of-page review for folio 515",review->{
            return review.open()&&(Integer)field(review,"painted")==515&&!(Boolean)field(review,"activePageUnassessed");
        });
        screen.onActivity(activity->{
            var controller=(ActiveVoiceController)field(activity,voiceField);
            var review=(VoiceQuickReview)field(activity,reviewField);
            assertTrue("Last word of Al-Hujurat on the folio reached the official matcher",controller.nativePageTailObserved());
            @SuppressWarnings("unchecked") List<Event> reports=(List<Event>)field(review,"rows");
            assertTrue("There must be no spill from earlier Al-Fath",reports.stream().allMatch(e->e.word.surah==49));
            var result=new android.os.Bundle();
            result.putInt("haafidh_hujurat_recited_pcm_bytes",fed.get());
            result.putInt("haafidh_hujurat_confirmed_reports",VoiceQuickReview.blockingPending(activity,reports).size());
            InstrumentationRegistry.getInstrumentation().sendStatus(0,result);
            assertTrue("Clean reference recording should allow actual transition to folio 516",allowTurn(activity,515));
            review.onPageSwipe(1);
            assertEquals("Real UI next folio",516,field(activity,pageField));
        });
    }

    private static void verifyFolio515StartScopes(Context activity)throws Exception{
        int folio=515;
        var geometry=GeometryRepository.get(activity);
        var boxes=WordGeometryRepository.shared(activity);
        var alFath=new VerseRef(48,29);
        var alHujurat=new VerseRef(49,1);
        assertEquals(folio,geometry.pageForVerse(alFath));
        assertEquals(folio,geometry.pageForVerse(alHujurat));
        var route=ActiveVoicePassage.readingRoute(geometry,folio);
        int start=route.indexOf(alHujurat);
        assertTrue("The exact boundary must expose a start at 49:1",start>0);
        assertEquals(alFath,route.get(start-1));
        var direct=ActiveVoicePassage.createPageAt(geometry,boxes,route,start,folio).scope.wordsOnPage(folio);
        assertTrue(direct.contains(new Word(folio,49,1,1)));
        assertTrue("Starting directly at 49:1 never evaluates words of Al-Fath",direct.stream().allMatch(w->w.surah==49));
        var continuous=ActiveVoicePassage.createPageAt(geometry,boxes,route,start-1,folio).scope.wordsOnPage(folio);
        assertTrue("A continuous same-folio take includes both surahs",
            continuous.contains(new Word(folio,48,29,1))&&continuous.contains(new Word(folio,49,1,1)));
        assertEquals(117,continuous.size());
        assertEquals(63,direct.size());
        assertTrue(continuous.contains(new Word(folio,48,29,54)));
        assertTrue(direct.contains(new Word(folio,49,4,9)));
        int next=route.indexOf(new VerseRef(49,5));
        assertTrue(next>start);
        var nextPage=ActiveVoicePassage.createPageAt(geometry,boxes,route,next,516).scope.wordsOnPage(516);
        assertTrue(nextPage.contains(new Word(516,49,5,1)));
        assertFalse(nextPage.contains(new Word(folio,49,4,9)));
    }

    private static void verifyListeningFinishesOnlyTheSelectedWordWithoutRecording(Context app,int folio,
            int ayah,int index,int otherIndex,String expectedArabic,boolean tapWord) throws Exception {
        QuranHiveWordReference packaged=QuranHiveWordStore.shared(app).lookup(new Word(folio,2,ayah,index));
        assertNotNull("The installed Android app can resolve the packaged word index",packaged);
        var target=new AtomicReference<Event>();
        var next=new AtomicReference<Event>();
        try(ActivityScenario<StudyReaderActivity> screen=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,folio))){
            awaitPage(screen);
            screen.onActivity(activity->{
                if(!(Boolean)field(activity,"controlsVisible"))activity.onSurfaceTap();
                assertTrue(((Button)field(activity,"freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity->{
                String session="listen-before-finish-"+UUID.randomUUID();
                setField(activity,"readingVoiceSession",session);
                setField(activity,"readingPageUnassessed",false);
                try{
                    target.set(report(session,"MASKED_READING",new Word(folio,2,ayah,index),"normal",Category.NATIVE_PRONUNCIATION));
                    next.set(report(session,"MASKED_READING",new Word(folio,2,ayah,otherIndex),"normal",Category.NATIVE_PRONUNCIATION));
                }catch(JSONException bad){throw new AssertionError(bad);}
                assertTrue(new RecitationJournalStore(activity).append(List.of(target.get(),next.get())));
                assertFalse("Confirmed reports initially hold the page",allowTurn(activity,folio));
            });
            awaitReviewState(screen,"readingQuickReview","Paint the real correction before listening",
                review->review.open()&&(Integer)field(review,"painted")==folio);
            if(tapWord){
                // The preceding word is initially selected. Let its asynchronously loaded
                // detail finish laying out the page before reading the real tap coordinates.
                awaitReviewState(screen,"readingQuickReview","The neighbouring word settles before the real tap",review->{
                    Event chosen=(Event)field(review,"selected");
                    return chosen!=null&&chosen.id.equals(next.get().id)
                        &&((Button)field(review,"wordListenButton")).isEnabled();
                });
                tapExactMushafWord(screen,"readingQuickReview",target.get().id);
            }
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                if(!tapWord)call(review,"select",new Class<?>[]{Event.class},target.get());
                assertNull("No corrective microphone in the controls",
                    ((Button)field(review,"rereadButton")).getParent());
            });
            var readyForWord=new AtomicReference<String>();
            try{
                awaitReviewState(screen,"readingQuickReview","Enable playback for the exact QuranHive word",review->{
                    Event chosen=(Event)field(review,"selected");
                    var snapshot=new RecitationJournalStore(app).snapshot(Instant.now());
                    readyForWord.set("index="+(field(review,"wordReference")!=null)
                        +", page="+field(review,"painted")+", selected="+(chosen==null?"none":chosen.word.index)
                        +", verdict="+(chosen==null?"none":snapshot.verdicts.get(chosen.id)));
                    return chosen!=null&&chosen.id.equals(target.get().id)
                        &&((Button)field(review,"wordListenButton")).isEnabled();
                });
            }catch(AssertionError timeout){throw new AssertionError(
                "Expected touch/selection of word "+index+"; actual "+readyForWord.get(),timeout);}
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                String arabic=((android.widget.TextView)field(review,"selectedWordLabel")).getText().toString();
                assertEquals("Visible canonical QuranHive word for selected token",expectedArabic,arabic.replaceAll("\\p{M}",""));
                assertEquals("Exact coordinate, not whole verse",String.format(java.util.Locale.ROOT,"002_%03d_%03d.mp3",ayah,index),
                    ((QuranHiveWordReference)field(review,"wordReference")).clip);
                assertFalse("Opening a report does not count as listening",((Button)field(review,"ack")).isEnabled());
                assertTrue("Start just that word",((Button)field(review,"wordListenButton")).performClick());
                assertFalse("Tapping the start of playback is not enough",((Button)field(review,"ack")).isEnabled());
                assertNull("Listening never starts the corrective recorder",field(review,"reread"));
            });
            var durationMs=new java.util.concurrent.atomic.AtomicInteger();
            awaitReviewState(screen,"readingQuickReview","The exact isolated reference starts in Android MediaPlayer",review->{
                MediaPlayer player=(MediaPlayer)field(review,"wordPlayer");
                if(player==null)return false;
                try{if(!player.isPlaying())return false;durationMs.set(player.getDuration());}
                catch(IllegalStateException preparing){return false;}
                return durationMs.get()>0;
            });
            assertTrue("An isolated word must not play the verse",durationMs.get()<8000);
            final long deadline=android.os.SystemClock.elapsedRealtime()+durationMs.get()+8000;
            var completed=new java.util.concurrent.atomic.AtomicBoolean();
            var state=new AtomicReference<String>();
            do{
                screen.onActivity(activity->{
                    VoiceQuickReview review=(VoiceQuickReview)field(activity,"readingQuickReview");
                    MediaPlayer audio=(MediaPlayer)field(review,"wordPlayer");
                    Event chosen=(Event)field(review,"selected");
                    Object listened=field(review,"listenedCorrectionWord");
                    Verdict verdict=new RecitationJournalStore(activity).snapshot(Instant.now()).verdicts.get(target.get().id);
                    state.set("duration="+durationMs.get()+" ms, player="+(audio!=null)
                        +", sameTarget="+(chosen!=null&&chosen.word.equals(target.get().word))
                        +", ackOfExpectedWord="+target.get().word.equals(listened)
                        +", painted="+field(review,"painted")+", verdict="+verdict);
                    completed.set(((Button)field(review,"ack")).isEnabled());
                });
                if(!completed.get())android.os.SystemClock.sleep(250);
            }while(!completed.get()&&android.os.SystemClock.elapsedRealtime()<deadline);
            assertTrue("A completed isolated word enables finishing without recording: "+state.get(),completed.get());
            screen.onActivity(activity->{
                var review=(VoiceQuickReview)field(activity,"readingQuickReview");
                assertNull("No corrective microphone",field(review,"reread"));
                assertTrue(((Button)field(review,"ack")).performClick());
                var verdicts=new RecitationJournalStore(activity).snapshot(Instant.now()).verdicts;
                assertEquals("Practice without recording is not acoustic validation",
                    Verdict.ACKNOWLEDGED,verdicts.get(target.get().id));
                assertEquals("A distinct word in this same verse is not silently cleared",
                    Verdict.SIGNALLED,verdicts.get(next.get().id));
                assertFalse("A different target requires its own reference",
                    ((Button)field(review,"ack")).isEnabled());
                assertNull("Finishing never starts capture",field(review,"reread"));
            });
        }
    }

    private static void verifyQuranHiveCompoundPositions(Context app)throws Exception{
        QuranHiveWordStore store=QuranHiveWordStore.shared(app);
        var remapped=store.lookup(new Word(27,2,181,3));
        assertEquals(1,remapped.scope);
        assertEquals("002_164_027.mp3",remapped.clip);
        var hinged=store.lookup(new Word(262,15,7,1));
        assertEquals(2,hinged.scope);
        assertEquals("015_007_001.mp3",hinged.clip);
        assertEquals("015_007_002.mp3",hinged.following.clip);
        assertEquals("015_007_003.mp3",store.lookup(new Word(262,15,7,2)).clip);
        var first=store.lookup(new Word(451,37,130,3));
        var last=store.lookup(new Word(451,37,130,4));
        assertEquals(3,first.scope);
        assertEquals(3,last.scope);
        assertEquals("037_130_003.mp3",first.clip);
        assertEquals(first.clip,last.clip);
        assertNotEquals("Two boxes keep their distinct canonical label",first.text,last.text);
    }

    private static <T extends Activity> void verifyUncertaintyDoesNotBlock(ActivityScenario<T> screen,
            String reviewField,String pageField,String mode)throws Exception{
        var neutral=new AtomicReference<Event>();
        var fault=new AtomicReference<Event>();
        screen.onActivity(activity->{
            boolean reading=activity instanceof StudyReaderActivity;
            assertEquals(5,field(activity,pageField));
            String session=reading ? "uncertain-"+UUID.randomUUID()
                : (String)call(activity,"voiceSessionId",new Class<?>[0]);
            assertNotNull(session);
            if(reading){
                setField(activity,"readingVoiceSession",session);
                setField(activity,"readingPageUnassessed",false);
            }else{
                setField(activity,"voiceReviewedFolio",5);
                setField(activity,"voicePageUnassessed",false);
            }
            try{
                neutral.set(report(session,mode,new Word(5,2,27,2),null,Category.NATIVE_PRONUNCIATION));
                fault.set(report(session,mode,new Word(5,2,27,3),"normal",Category.NATIVE_PRONUNCIATION));
            }catch(JSONException bad){throw new AssertionError(bad);}
            assertTrue(new RecitationJournalStore(activity).append(List.of(neutral.get(),fault.get())));
            assertFalse("A confirmed consonant correction holds the folio",allowTurn(activity,5));
        });
        String neutralId=JSONObject.quote(neutral.get().id);
        assertRendered(screen,reviewField,
            "Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-style=neutral]'))"
            +".some(e=>e.dataset.voiceIds.split(' ').includes("+neutralId+"))");
        screen.onActivity(activity->{
            var review=(VoiceQuickReview)field(activity,reviewField);
            call(review,"applyNativeRetry",new Class<?>[]{Word.class},fault.get().word);
            assertTrue("An untreated uncertainty still has its exact location",
                VoiceQuickReview.pending(activity,List.of(neutral.get())).stream().anyMatch(e->e.id.equals(neutral.get().id)));
            Button counter=new Button(activity);
            VoiceQuickReview.counter(counter,List.of(neutral.get()),false,true);
            assertEquals("The unconfirmed words do not add a number to the fault counter","0 · □",counter.getText().toString());
            if(activity instanceof StudyReaderActivity)
                assertTrue("Zero faults: a neutral mark must never require another tap or reread",allowTurn(activity,5));
            assertTrue("No required correction remains",
                VoiceQuickReview.blockingPending(activity,List.of(neutral.get(),fault.get())).isEmpty());
        });
        assertRendered(screen,reviewField,
            "Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-style=neutral]'))"
            +".some(e=>e.dataset.voiceIds.split(' ').includes("+neutralId+"))");
        screen.onActivity(activity->{
            var review=(VoiceQuickReview)field(activity,reviewField);
            review.onPageSwipe(1);
            assertEquals("The actual swipe advances with only a neutral mark",6,field(activity,pageField));
        });
    }

    @Test public void actualLearnerScreensBlockAndRedrawAfterCorrection() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
            .grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        stagePlaybackFixture(app);
        try (ActivityScenario<StudyReaderActivity> screen = ActivityScenario.launch(
                new Intent(app, StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 4))) {
            awaitPage(screen);
            screen.onActivity(activity -> {
                if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                assertTrue(((android.view.View) field(activity, "freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            verifyScreen(screen, "MASKED_READING", "page", "readingQuickReview", "lecture-masquee.png");
        }
        var prefs = new HifzPrefs(app);
        var geometry = GeometryRepository.get(app);
        VerseRef start = new VerseRef(30, 35);
        assertTrue(prefs.setV6AcquiredRanges(List.of(new VerseRange(start, new VerseRef(30, 60))), geometry));
        prefs.setActiveMurajaahCursor(start);
        try (ActivityScenario<HifzSessionActivity> screen = ActivityScenario.launch(
                new Intent(app, HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE, HifzSessionActivity.MURAJAAH_ACTIVE)
                    .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE, "2026-10-30"))) {
            awaitPage(screen);
            verifyScreen(screen, "ACTIVE_REVIEW", "currentPage", "voiceQuickReview", "revision-active.png");
        }
    }

    @Test public void mainRecitationContinuesThroughScreenOffAndWake() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.getUiAutomation().grantRuntimePermission(
            app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        var controller = new AtomicReference<ActiveVoiceController>();
        var recorder = new AtomicReference<OfflineTilawa>();
        try (ActivityScenario<StudyReaderActivity> screen = ActivityScenario.launch(
                new Intent(app, StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 4))) {
            awaitPage(screen);
            screen.onActivity(activity -> {
                if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                assertTrue(((android.view.View) field(activity, "freeActiveMaskButton")).performClick());
            });
            awaitPage(screen);
            screen.onActivity(activity -> {
                if (!(Boolean) field(activity, "controlsVisible")) activity.onSurfaceTap();
                assertTrue(((android.view.View) field(activity, "readingMic")).performClick());
                ActiveVoiceController active = (ActiveVoiceController) field(activity, "readingVoice");
                assertNotNull(active);
                controller.set(active);
                recorder.set((OfflineTilawa) field(active, "runtime"));
            });
            Runnable stop = (Runnable) field(controller.get(), "stopFromNotification");
            long[] bytes = {0};
            boolean[] ready = {false};
            for (int attempt = 0; attempt < 120 && !ready[0]; attempt++) {
                instrumentation.runOnMainSync(() -> {
                    bytes[0] = (Long) field(recorder.get(), "acknowledgedBytes");
                    ready[0] = recorder.get().microphoneAcknowledged()
                        && RecitationForegroundService.isForeground(stop) && bytes[0] > 0;
                });
                if (!ready[0]) android.os.SystemClock.sleep(300);
            }
            assertTrue("Microphone and foreground service before standby", ready[0]);
            int generation = (Integer) field(recorder.get(), "generation");
            var power = app.getSystemService(android.os.PowerManager.class);
            try {
                shell("input keyevent KEYCODE_SLEEP");
                long deadline = android.os.SystemClock.elapsedRealtime() + 4000;
                while (power.isInteractive() && android.os.SystemClock.elapsedRealtime() < deadline)
                    android.os.SystemClock.sleep(100);
                assertFalse("Android screen is off", power.isInteractive());
                instrumentation.runOnMainSync(() ->
                    bytes[0] = (Long) field(recorder.get(), "acknowledgedBytes"));
                android.os.SystemClock.sleep(15000);
                assertFalse("Android screen remains off during capture", power.isInteractive());
                instrumentation.runOnMainSync(() -> {
                    assertTrue("Same recorder stays active with screen off", recorder.get().microphoneAcknowledged());
                    assertTrue(RecitationForegroundService.isForeground(stop));
                    assertFalse(controller.get().suspendedForLifecycle());
                    assertEquals(generation, field(recorder.get(), "generation"));
                    assertTrue("Native SDK acknowledges new PCM after screen off",
                        (Long) field(recorder.get(), "acknowledgedBytes") > bytes[0]);
                });
            } finally {
                shell("input keyevent KEYCODE_WAKEUP");
                shell("wm dismiss-keyguard");
            }
            screen.onActivity(activity -> {
                assertSame(controller.get(), field(activity, "readingVoice"));
                assertTrue(recorder.get().microphoneAcknowledged());
                assertEquals(generation, field(recorder.get(), "generation"));
                stop.run();
                assertFalse("Stopping releases the microphone service",
                    RecitationForegroundService.isForeground(stop));
            });
        }
    }

    private static <T extends Activity> void verifyScreen(ActivityScenario<T> screen, String mode,
            String pageField, String reviewField, String screenshot) throws Exception {
        AtomicReference<Event> fault = new AtomicReference<>();
        AtomicReference<Event> neutral = new AtomicReference<>();
        boolean checkHandoff = "true".equals(
            InstrumentationRegistry.getArguments().getString("checkHandoff"));
        screen.onActivity(activity -> {
            boolean reading = activity instanceof StudyReaderActivity;
            assertTrue((Boolean) call(activity, reading ? "nativeReadingPageReview" : "nativeActivePageReview",
                new Class<?>[0]));
            int page = (Integer) field(activity, pageField);
            String session = reading ? "functional-" + UUID.randomUUID()
                : (String) call(activity, "voiceSessionId", new Class<?>[0]);
            assertNotNull("La session réelle doit être ouverte", session);
            if (reading) {
                // This fixture injects the final ledger for a new exercise. A
                // previous standby test may have left an unrelated open take.
                setField(activity, "readingVoiceSession", session);
                setField(activity, "readingPageUnassessed", false);
            }
            if (checkHandoff && !reading) {
                // Model the evaluated folio that produced the injected final ledger,
                // without setting any of the navigation or recording restart flags.
                setField(activity, "voiceReviewedFolio", page);
                setField(activity, "voicePageUnassessed", false);
            }
            var boxes = WordGeometryRepository.shared(activity).wordsForPage(page);
            assertTrue(boxes.size() > 2);
            try {
                var a = boxes.get(0);
                var b = boxes.get(2);
                fault.set(report(session, mode, new Word(page, a.surah, a.ayah, a.word),
                    "normal", Category.NATIVE_PRONUNCIATION));
                neutral.set(report(session, mode, new Word(page, b.surah, b.ayah, b.word),
                    null, Category.NATIVE_PRONUNCIATION));
            } catch (JSONException error) {
                throw new AssertionError(error);
            }
            assertTrue(new RecitationJournalStore(activity).append(List.of(fault.get(), neutral.get())));
            assertFalse(allowTurn(activity, page));
            assertTrue(((VoiceQuickReview) field(activity, reviewField)).open());
        });
        String id = JSONObject.quote(fault.get().id), neutralId = JSONObject.quote(neutral.get().id);
        assertRendered(screen, reviewField,
            "(function(){const has=(selector,id)=>Array.from(document.querySelectorAll(selector))"
            +".some(e=>e.dataset.voiceIds.split(' ').includes(id));"
            +"const group=(id)=>[...document.querySelectorAll('#voice-anomaly-highlights g[data-voice-ids]')]"
            +".find(e=>e.dataset.voiceIds.split(' ').includes(id));"
            +"const fault=group("+id+"),doubt=group("+neutralId+");"
            +"return fault&&doubt&&doubt.dataset.voiceStyle==='neutral'"
            +"&&!!fault.querySelector('[data-voice-mark=highlight][stroke=none]')"
            +"&&!doubt.querySelector('[data-voice-mark]')"
            +"&&!has('#voice-anomaly-margin [data-voice-ids]',"+id+")"
            +"&&!has('#voice-anomaly-margin [data-voice-ids]',"+neutralId+");})()");
        HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot(screenshot);
        screen.onActivity(activity->{
            var review=(VoiceQuickReview)field(activity,reviewField);
            assertFalse("Without an exact listen the review cannot be acknowledged",((Button)field(review,"ack")).isEnabled());
        });
        screen.onActivity(activity -> {
            Event target = fault.get();
            VoiceQuickReview review = (VoiceQuickReview) field(activity, reviewField);
            call(review, "applyNativeRetry", new Class<?>[]{Word.class}, target.word);
            List<Event> remaining = VoiceQuickReview.pending(activity, List.of(target, neutral.get()));
            assertEquals(1, remaining.size());
            assertEquals(neutral.get().id, remaining.get(0).id);
            assertTrue("The remaining mark is informational",
                VoiceQuickReview.blockingPending(activity,List.of(target,neutral.get())).isEmpty());
        });
        assertRendered(screen, reviewField,
            "(function(){const h=Array.from(document.querySelectorAll('#voice-anomaly-highlights [data-voice-ids]'));"
            +"return h.some(e=>e.dataset.voiceStyle==='neutral'&&e.dataset.voiceIds.split(' ').includes("+neutralId+"))"
            +"&&!h.some(e=>e.dataset.voiceIds.split(' ').includes("+id+"));})()");
        screen.onActivity(activity -> {
            int page = fault.get().word.page;
            ((VoiceQuickReview) field(activity, reviewField)).onPageSwipe(1);
            assertEquals("Le feuilletage validé atteint le folio suivant", page + 1, field(activity, pageField));
        });
        awaitPage(screen);
        if (checkHandoff) {
            final int next = fault.get().word.page + 1;
            final String controllerField = "MASKED_READING".equals(mode) ? "readingVoice" : "voiceController";
            final var ready = new java.util.concurrent.atomic.AtomicBoolean();
            for (int attempt = 0; attempt < 160 && !ready.get(); attempt++) {
                screen.onActivity(activity -> {
                    assertEquals("Le redémarrage reste sur le nouveau folio", next, field(activity, pageField));
                    ActiveVoiceController controller = (ActiveVoiceController) field(activity, controllerField);
                    OfflineTilawa recorder = controller == null ? null : (OfflineTilawa) field(controller, "runtime");
                    ready.set(recorder != null && recorder.microphoneAcknowledged()
                        && (Long) field(recorder, "acknowledgedBytes") > 0);
                });
                if (!ready.get()) android.os.SystemClock.sleep(300);
            }
            assertTrue(mode + ": le micro reprend sur le folio suivant sans nouveau tap", ready.get());
            screen.onActivity(activity -> {
                ActiveVoiceController controller = (ActiveVoiceController) field(activity, controllerField);
                ((Runnable) field(controller, "stopFromNotification")).run();
            });
        }
    }

    private static void stagePlaybackFixture(Context app) throws Exception {
        File root = new File(app.getFilesDir(), "audio/husary-muallim");
        assertFalse("Ne pas remplacer un pack existant", root.exists());
        assertTrue(root.mkdirs());
        // Test internal only. The historical clip is the sole playable file used.
        for (String name : List.of(".verified-6236-v1", "source.json", "sha256.txt", "001001.mp3", "114006.mp3")) {
            Files.write(new File(root, name).toPath(), new byte[]{1});
        }
        try (InputStream audio = InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("functional/002017.mp3")) {
            Files.copy(audio, new File(root, "002017.mp3").toPath());
        }
    }

    private static <T extends Activity> void verifyPlaybackAndCorrectiveMicrophone(
            ActivityScenario<T> screen, String reviewField) throws Exception {
        screen.onActivity(activity -> {
            VoiceQuickReview review = (VoiceQuickReview) field(activity, reviewField);
            assertTrue(((Button) field(review, "listenButton")).performClick());
        });
        awaitReviewState(screen, reviewField, "Lecture Husary locale", review -> {
            Object audio = field(review, "audio");
            MediaPlayer player = audio == null ? null : (MediaPlayer) field(audio, "player");
            return player != null && !((Boolean) field(audio, "preparing")) && player.isPlaying();
        });
        screen.onActivity(activity -> {
            VoiceQuickReview review = (VoiceQuickReview) field(activity, reviewField);
            assertTrue(((Button) field(review, "rereadButton")).performClick());
            assertNull("La lecture Husary libère le micro correctif", field(review, "audio"));
        });
        awaitReviewState(screen, reviewField, "Microphone Android et démarrage du SDK officiel", review -> {
            OfflineTilawa recorder = (OfflineTilawa) field(review, "reread");
            return recorder != null && recorder.captureRequested()
                && (Boolean) field(recorder, "recordStarted") && (Boolean) field(recorder, "engineStarted");
        });
        try {
            shell("input keyevent KEYCODE_SLEEP");
            android.os.SystemClock.sleep(900);
        } finally {
            shell("input keyevent KEYCODE_WAKEUP");
            shell("wm dismiss-keyguard");
        }
        awaitReviewState(screen, reviewField, "Libération du micro correctif après veille", review ->
            field(review, "reread") == null && review.open());
    }

    private static void shell(String command) throws Exception {
        try (var stream = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command))) {
            byte[] buffer = new byte[512];
            while (stream.read(buffer) != -1) { }
        }
    }

    private static void measureJournalProjectionReuse(Context app) throws Exception {
        String key="haafidh_synthetic_projection_"+UUID.randomUUID();
        try {
            var prefs=app.getSharedPreferences(key,Context.MODE_PRIVATE);
            var store=new RecitationJournalStore(prefs,RecitationJournalStore.wordValidator(app));
            List<Event> reports=new ArrayList<>();
            for(int i=0;i<240;i++)reports.add(report("synthetic-"+i,"MASKED_READING",
                new Word(5,2,27,1+i%6),"normal",Category.NATIVE_PRONUNCIATION));
            assertTrue(store.append(reports));
            String selected=reports.get(0).id;
            Instant now=Instant.now();
            long[] one=new long[9],two=new long[9];
            for(int i=-4;i<one.length;i++){
                for(int pass=0;pass<2;pass++){
                    boolean duplicate=((i+pass)&1)==0;
                    long t=android.os.SystemClock.elapsedRealtimeNanos();
                    var marks=store.snapshot(now).verdicts;
                    var controls=duplicate?store.snapshot(now).verdicts:marks;
                    Verdict verdict=controls.get(selected);
                    long dt=android.os.SystemClock.elapsedRealtimeNanos()-t;
                    assertEquals(240,marks.size());
                    assertEquals(marks.get(selected),verdict);
                    if(i>=0)(duplicate?two:one)[i]=dt;
                }
            }
            java.util.Arrays.sort(one);java.util.Arrays.sort(two);
            var result=new android.os.Bundle();
            result.putInt("haafidh_latency_ledger_fixture_events",reports.size());
            result.putLong("haafidh_latency_ledger_two_projections_median_us",two[4]/1_000);
            result.putLong("haafidh_latency_ledger_one_projection_median_us",one[4]/1_000);
            InstrumentationRegistry.getInstrumentation().sendStatus(0,result);
        }finally{app.deleteSharedPreferences(key);}
    }

    private static boolean latencyMode() {
        return "true".equals(InstrumentationRegistry.getArguments().getString("latency"));
    }

    private static void watchFirstFinalDraw(Activity activity,String fieldName,int folio,
            java.util.concurrent.atomic.AtomicLong draw) {
        if(!latencyMode())return;
        activity.getWindow().getDecorView().getViewTreeObserver().addOnDrawListener(()->{
            if(draw.get()!=0)return;
            var review=(VoiceQuickReview)field(activity,fieldName);
            if(review==null||!review.open()||!Integer.valueOf(folio).equals(field(review,"painted"))
                    ||Boolean.TRUE.equals(field(review,"activePageUnassessed")))return;
            var overlay=(android.view.View)field(review,"overlay");
            if(overlay!=null&&overlay.isShown()&&overlay.getHeight()>0)
                draw.compareAndSet(0,android.os.SystemClock.elapsedRealtime());
        });
    }

    private static <T extends Activity> void reportLatency(ActivityScenario<T> screen,String controllerField,
            String mode,java.util.concurrent.atomic.AtomicLong draw) {
        if(!latencyMode())return;
        long deadline=android.os.SystemClock.elapsedRealtime()+5000;
        while(draw.get()==0&&android.os.SystemClock.elapsedRealtime()<deadline)
            android.os.SystemClock.sleep(70);
        assertTrue("The automatic assessed review reaches Android's draw pass",draw.get()>0);
        screen.onActivity(activity->{
            var controller=(ActiveVoiceController)field(activity,controllerField);
            long tail=controller.fixtureTailObservedMs,verdict=controller.fixtureVerdictDeliveredMs;
            long saved=controller.fixtureJournalReadyMs,shown=draw.get();
            assertTrue("Chronological trace of last native word through first review draw",
                tail>0&&tail<=verdict&&verdict<=saved&&saved<=shown);
            var runtime=(OfflineTilawa)field(controller,"runtime");
            long inputEnd=(Long)field(runtime,"inputEndedMs"), dispatch=(Long)field(runtime,"endDispatchedMs");
            // Tail can be observed in the final drain. It is not the time of the last sound.
            assertTrue("The input stop/end and native dispatch both precede the final verdict",
                inputEnd>0&&inputEnd<=dispatch&&dispatch<=verdict);
            var bundle=new android.os.Bundle();
            String pre="haafidh_latency_"+mode+"_";
            bundle.putLong(pre+"tail_to_verdict_ms",verdict-tail);
            bundle.putLong(pre+"verdict_to_saved_ms",saved-verdict);
            bundle.putLong(pre+"saved_to_draw_ms",shown-saved);
            bundle.putLong(pre+"tail_to_draw_ms",shown-tail);
            bundle.putLong(pre+"stop_or_capture_end_to_dispatch_ms",dispatch-inputEnd);
            bundle.putLong(pre+"dispatch_to_verdict_ms",verdict-dispatch);
            bundle.putLong(pre+"stop_or_capture_end_to_draw_ms",shown-inputEnd);
            InstrumentationRegistry.getInstrumentation().sendStatus(0,bundle);
        });
    }

    /** Repeated foreground/standby transitions on one real native take, not separate warmed sessions. */
    private static boolean enduranceMode() {
        return "true".equals(InstrumentationRegistry.getArguments().getString("endurance"));
    }

    private static <T extends Activity> void checkCaptureAcrossInterruptions(ActivityScenario<T> screen,
            String controllerField, String pageField, int page, int count, String mode) throws Exception {
        var controller = new AtomicReference<ActiveVoiceController>();
        var recorder = new AtomicReference<OfflineTilawa>();
        var power = ApplicationProvider.getApplicationContext().getSystemService(android.os.PowerManager.class);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var generation = new java.util.concurrent.atomic.AtomicInteger();
        screen.onActivity(activity -> {
            assertEquals(page, field(activity, pageField));
            controller.set((ActiveVoiceController) field(activity, controllerField));
            recorder.set((OfflineTilawa) field(controller.get(), "runtime"));
            assertTrue("An actual native take is open before interruption", recorder.get().microphoneAcknowledged());
            generation.set((Integer) field(recorder.get(), "generation"));
        });
        for (int i = 0; i < count; i++) {
            var bytes = new java.util.concurrent.atomic.AtomicLong();
            instrumentation.runOnMainSync(() ->
                bytes.set((Long) field(recorder.get(), "acknowledgedBytes")));
            try {
                shell("input keyevent KEYCODE_SLEEP");
                awaitPower(power, false);
                android.os.SystemClock.sleep(8_000);
                assertFalse("Device remains asleep while the microphone is in use", power.isInteractive());
                instrumentation.runOnMainSync(() -> {
                    assertTrue("Capture continues during the interruption", recorder.get().microphoneAcknowledged());
                    assertEquals(generation.get(), field(recorder.get(), "generation"));
                    assertTrue("The SDK acknowledges more PCM while asleep",
                        (Long) field(recorder.get(), "acknowledgedBytes") > bytes.get());
                });
            } finally {
                shell("input keyevent KEYCODE_WAKEUP");
                shell("wm dismiss-keyguard");
            }
            awaitPower(power, true);
            screen.onActivity(activity -> {
                assertSame("The same activity controller resumes the ongoing take", controller.get(),
                    field(activity, controllerField));
                assertSame(recorder.get(), field(controller.get(), "runtime"));
                assertEquals(page, field(activity, pageField));
                assertEquals(generation.get(), field(recorder.get(), "generation"));
                assertTrue("Microphone acknowledges after wake", recorder.get().microphoneAcknowledged());
            });
            var status = new android.os.Bundle();
            status.putInt("haafidh_endurance_" + mode + "_wake_cycles", i + 1);
            InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
        }
    }

    private static void awaitPower(android.os.PowerManager power, boolean interactive) {
        long until = android.os.SystemClock.elapsedRealtime() + 5000;
        while (power.isInteractive() != interactive && android.os.SystemClock.elapsedRealtime() < until)
            android.os.SystemClock.sleep(100);
        assertEquals("Android screen power state", interactive, power.isInteractive());
    }

    private static <T extends Activity> void awaitReviewState(ActivityScenario<T> screen, String reviewField,
            String label, java.util.function.Predicate<VoiceQuickReview> check) {
        for (int attempt = 0; attempt < 120; attempt++) {
            var result = new java.util.concurrent.atomic.AtomicBoolean();
            screen.onActivity(activity -> {
                VoiceQuickReview review = (VoiceQuickReview) field(activity, reviewField);
                result.set(review != null && check.test(review));
            });
            if (result.get()) return;
            android.os.SystemClock.sleep(300);
        }
        fail(label);
    }

    private static boolean allowTurn(Activity activity, int page) {
        return activity instanceof StudyReaderActivity
            ? (Boolean) call(activity, "allowReadingPageTurn", new Class<?>[]{int.class}, page + 1)
            : (Boolean) call(activity, "allowVoicePageTurn", new Class<?>[0]);
    }

    private static <T extends Activity> void awaitPage(ActivityScenario<T> screen) {
        HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(screen, "mushaf", "Code 75");
    }

    private static <T extends Activity> void tapExactMushafWord(ActivityScenario<T> screen,
            String reviewField,String eventId) throws Exception {
        tapMushafWordCenter(screen,reviewField,eventId,true);
    }

    private static <T extends Activity> void tapMushafWordCenter(ActivityScenario<T> screen,
            String reviewField,String eventId,boolean requireExclusive) throws Exception {
        String id=JSONObject.quote(eventId);
        AtomicReference<int[]> coordinates=new AtomicReference<>();
        CountDownLatch returned=new CountDownLatch(1);
        screen.onActivity(activity->{
            MushafView view=(MushafView)field(field(activity,reviewField),"pageView");
            view.evaluateJavascript("(()=>{const t=[...document.querySelectorAll('#voice-word-hit-targets [data-voice-ids]')]"
                +".find(e=>e.dataset.voiceIds.split(' ').includes("+id+"));if(!t)return null;"
                +"const b=t.getBoundingClientRect(),x=b.left+b.width/2,y=b.top+b.height/2;"
                +"const top=document.elementFromPoint(x,y);const exact="+requireExclusive+";"
                +"return top&&(exact?top===t:top.closest('#voice-word-hit-targets')!==null)?[x,y,window.innerWidth]:null;})()",value->{
                    try{
                        JSONArray pos=new JSONArray(value);
                        int[] where=new int[2];
                        view.getLocationOnScreen(where);
                        double cssToScreen=view.getWidth()/pos.getDouble(2);
                        coordinates.set(new int[]{where[0]+(int)Math.round(pos.getDouble(0)*cssToScreen),
                            where[1]+(int)Math.round(pos.getDouble(1)*cssToScreen)});
                    }catch(JSONException|NullPointerException invalid){/* unavailable touch target */}
                    finally{returned.countDown();}
                });
        });
        assertTrue("Real word position is returned by WebView",returned.await(3,TimeUnit.SECONDS));
        int[] point=coordinates.get();
        assertNotNull("The selected word has an unobstructed touch target",point);
        shell("input tap "+point[0]+" "+point[1]);
    }

    private static <T extends Activity> void assertRendered(ActivityScenario<T> screen, String reviewField,
            String expression) throws Exception {
        for (int attempt = 0; attempt < 30; attempt++) {
            AtomicReference<String> result = new AtomicReference<>();
            CountDownLatch returned = new CountDownLatch(1);
            screen.onActivity(activity -> {
                MushafView view = (MushafView) field(field(activity, reviewField), "pageView");
                view.evaluateJavascript(expression, value -> {
                    result.set(value);
                    returned.countDown();
                });
            });
            if (returned.await(1, TimeUnit.SECONDS) && "true".equals(result.get())) return;
            android.os.SystemClock.sleep(250);
        }
        fail("Le Mushaf réel ne reflète pas le registre");
    }

    private static Object field(Object owner, String name) {
        try {
            var field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static void setField(Object owner, String name, Object value) {
        try {
            var field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(owner, value);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static Object call(Object owner, String name, Class<?>[] params, Object... args) {
        try {
            var method = owner.getClass().getDeclaredMethod(name, params);
            method.setAccessible(true);
            return method.invoke(owner, args);
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static Event report(String session, String mode, Word word, String kind, Category category)
            throws JSONException {
        JSONObject data = new JSONObject().put("location", new JSONObject()
            .put("surah", word.surah).put("ayah", word.ayah).put("word", word.index));
        if (kind == null) {
            data.put("reviewState", "unverified_recognition").put("nativeState", "skipped");
        } else {
            data.put("source", "quran_tarteel").put("kind", kind).put("category", kind)
                .put("operation", "replace").put("priority", "normal".equals(kind)?0:1)
                .put("expectedPh", "tashkeel".equals(kind)?"a":"b")
                .put("predictedPh", "tashkeel".equals(kind)?"i":"t");
        }
        return Event.voice(UUID.randomUUID().toString(), session, mode, Instant.now(), word,
            category, kind == null, false).sessionOnlyVoice().withVoiceEngine(CARRYOVER_ENGINE)
            .withNativeDiagnostics(new JSONArray().put(data).toString(), 1);
    }
}

package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.core.app.ApplicationProvider;
import com.quransafeguard.hifz.core.VerseRef;
import com.quransafeguard.hifz.core.VerseRange;
import java.io.File;
import java.time.LocalDate;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real reader, actual buttons and fully painted pages; synthetic progress only. */
public final class FragilityReaderVisualInstrumentedTest {
    @Test public void languageRecreationKeepsOutstandingAssistedRecall() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        int originalLanguage=HaafidhActivity.languageIndex(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        try {
            assertTrue(raw.edit().clear().commit());
            assertTrue(HaafidhActivity.setLanguage(context,0));
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef start=new VerseRef(2,1), end=new VerseRef(2,74);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(new VerseRange(start,end)),geo));
            prefs.setActiveMurajaahCursor(start);
            VerseRef aid=new VerseRef(2,6);
            int page=geo.pageForVerse(aid);
            assertTrue(raw.edit().putString(ActiveReviewCorrectionStore.KEY_QUEUE,"["+page+"]").commit());
            ActiveReviewCorrectionStore store=prefs.activeReviewSlots().manualCorrection();
            int acquired=prefs.acquiredLineCountV6();
            int receipts=prefs.activeReviewSlots().receipts().size();
            Intent intent=new Intent(context,HifzSessionActivity.class)
                .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
                .putExtra(HifzSessionActivity.EXTRA_FRAGILITY_PAGE,page);
            try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(intent)){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Visible weak spot");
                assertEquals("READ",store.pending().stage);
                activity.onActivity(a->click(a,"Masquer la page"));
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Masked weak spot");
                assertEquals("RECALL",store.pending().stage);
                activity.onActivity(a->a.onVerseTap(aid));
                assertTrue(store.pending().assisted);
                String[] tags={"fr","en","wo"};
                String[] labels={"Fragilités","Weak spots","Pàcc yu jafe"};
                for(int language:new int[]{1,2,0,2,1,0}){
                    activity.onActivity(a->chooseLanguage(a,language));
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Recreated weak spot");
                    var pending = store.pending();
                    assertNotNull(pending);
                    assertEquals(page,pending.page());
                    assertEquals(0,pending.pageIndex);
                    assertEquals("RECALL",pending.stage);
                    assertTrue(pending.assisted);
                    activity.onActivity(a->{
                        assertEquals(tags[language],a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                        assertEquals(labels[language],((TextView)field(a,"program")).getText().toString());
                        assertEquals(100,((Integer)field(a,"currentMask")).intValue());
                        assertFalse(control((View)field(a,"actions"),a.getString(R.string.fragility_validate)).isEnabled());
                        assertFragilityTargetsFit(a);
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-"+tags[language]+".png");
                }
            }
            assertEquals(acquired,prefs.acquiredLineCountV6());
            assertEquals(start,prefs.activeMurajaahCursor());
            assertEquals(receipts,prefs.activeReviewSlots().receipts().size());
        } finally {
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
            HifzBackup.restore(context,original);
        }
    }

    @Test public void languageRecreationKeepsPausedTimedRecall() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        int originalLanguage=HaafidhActivity.languageIndex(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        java.time.LocalDate day=java.time.LocalDate.of(2026,11,28);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.MORNING;
        try {
            HifzClock.setClockForTests(java.time.Clock.fixed(
                day.atTime(6,0).toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            assertTrue(HaafidhActivity.setLanguage(context,0));
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef start=new VerseRef(2,1);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(
                new VerseRange(start,new VerseRef(2,74))),geo));
            prefs.setActiveMurajaahCursor(start);
            ActiveReviewSlots slots=prefs.activeReviewSlots();
            int page=geo.pageForVerse(start);
            long elapsed=30_000L;
            assertTrue(slots.checkpoint(day,slot,start,start,page,elapsed,true,40));
            Intent intent=new Intent(context,HifzSessionActivity.class).putExtra(HifzSessionActivity.EXTRA_MODE,slot.mode);
            try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(intent)) {
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Paused timed review");
                activity.onActivity(a->{
                    assertFalse((Boolean)field(a,"voiceAidEnabled"));
                    assertTrue("No automatic microphone",field(a,"voiceController")==null||!((ActiveVoiceController)field(a,"voiceController")).busy());
                    assertTrue(((View)field(a,"voiceAidButton")).performClick());
                    assertTrue((Boolean)field(a,"voiceAidEnabled"));
                });
                String[] locales={"fr","en","wo"};
                for(int language:new int[]{1,2,0,2,1,0}) {
                    activity.onActivity(a->chooseLanguage(a,language));
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Recreated timed review");
                    activity.onActivity(a->{
                        assertEquals(locales[language],a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                        assertTrue(((TextView)field(a,"program")).getText().toString()
                            .startsWith(a.getString(R.string.recall_review_am)));
                        assertTrue((Boolean)field(a,"voiceAidEnabled"));
                        assertTrue(((View)field(a,"voiceAidButton")).isSelected());
                        assertTrue("Recreation must never activate the microphone",field(a,"voiceController")==null||!((ActiveVoiceController)field(a,"voiceController")).busy());
                        assertTrue((Boolean)field(a,"activeClockPaused"));
                        assertEquals(elapsed,((SessionClock)field(a,"clock")).elapsedMs());
                        assertEquals(100,((Integer)field(a,"currentMask")).intValue());
                    });
                    var saved=slots.draft(day,slot);
                    assertNotNull(saved);
                    assertTrue(saved.paused);
                    assertEquals(elapsed,saved.elapsedMs);
                    assertEquals(40,saved.targetMinutes);
                    assertEquals(start,saved.start);
                    assertEquals(start,prefs.activeMurajaahCursor());
                    assertTrue(slots.receipts().isEmpty());
                }
                long resumedAt=android.os.SystemClock.elapsedRealtime();
                activity.onActivity(a->{
                    assertTrue(((View)field(a,"activeClockAction")).performClick());
                    assertFalse((Boolean)field(a,"activeClockPaused"));
                    chooseLanguage(a,1);
                });
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Running timed review");
                activity.onActivity(a->{
                    assertEquals("en",a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                    assertFalse((Boolean)field(a,"activeClockPaused"));
                    long measured=((SessionClock)field(a,"clock")).elapsedMs();
                    assertTrue(measured>=elapsed);
                    assertTrue(measured<=elapsed+android.os.SystemClock.elapsedRealtime()-resumedAt+1_000L);
                    assertEquals(100,((Integer)field(a,"currentMask")).intValue());
                });
                assertTrue(slots.receipts().isEmpty());
            }
        } finally {
            HifzClock.resetClockForTests();
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
            HifzBackup.restore(context,original);
        }
    }

    @Test public void sabqiLanguageRecreationKeepsARevealUntilTheMaskedRepetitionIsCounted() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original = HifzBackup.export(context);
        int originalLanguage = HaafidhActivity.languageIndex(context);
        SharedPreferences raw = context.getSharedPreferences("quran_hifz_preview_v1",0);
        LocalDate monday = LocalDate.of(2026,12,7);
        try {
            HifzClock.setClockForTests(java.time.Clock.fixed(
                monday.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(),java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            // This fixture uses a fixed historical date. Reset its synthetic ledger too:
            // otherwise a previous migration test can leave coverage starting AFTER this day.
            // The finally block restores the complete original backup, including dashboard.
            assertTrue(context.getSharedPreferences("quran_hifz_dashboard_ledger_v1",0)
                .edit().clear().commit());
            assertTrue(HaafidhActivity.setLanguage(context,0));
            HifzPrefs prefs = new HifzPrefs(context,true);
            GeometryRepository geo = GeometryRepository.get(context);
            assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("2:84-2:88"),
                Collections.emptyList(),Collections.emptyList(),false,false,3,geo));
            assertTrue(prefs.setConfiguredSabqiReps(10));
            prefs.setSabqiLineCursor(prefs.universalLearningRoute(geo).at(0).first);
            assertEquals(monday,prefs.openSabqiLesson(geo,monday));
            String token=prefs.sabqiLessonToken();
            for (int rep=0; rep<9; rep++) assertTrue(prefs.recordSabqiRepetition(token,rep,false));
            Intent intent=new Intent(context,HifzSessionActivity.class)
                .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.SABQI)
                .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE,monday.toString());
            try (ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(intent)) {
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Masked Sabqi");
                activity.onActivity(a -> {
                    assertEquals(100,field(a,"currentMask"));
                    View reveal=(View)field(a,"revealButton");
                    long tick=android.os.SystemClock.uptimeMillis();
                    for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP}) {
                        android.view.MotionEvent event=android.view.MotionEvent.obtain(tick,tick,action,8f,8f,0);
                        try { assertTrue(reveal.dispatchTouchEvent(event)); }
                        finally { event.recycle(); }
                    }
                });
                String checkpoint = raw.getString(HifzPrefs.SABQI_LESSON_SNAPSHOT,"");
                assertTrue(new JSONObject(checkpoint).getBoolean("revealPending"));
                String[] tags={"fr","en","wo"};
                for (int language : new int[]{1,2,0,2,1,0}) {
                    activity.onActivity(a -> chooseLanguage(a,language));
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                    activity.onActivity(a -> {
                        assertEquals(tags[language],a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                        assertEquals(100,field(a,"currentMask"));
                        assertEquals(a.getString(R.string.itqan_reader_reveal),
                            ((View)field(a,"revealButton")).getContentDescription());
                        assertNotNull(control((View)field(a,"actions"),a.getString(R.string.sabqi_repeat)));
                        assertEquals(9,prefs.sabqiRep());
                        assertEquals(0,prefs.sabqiAssisted());
                        assertEquals(checkpoint,raw.getString(HifzPrefs.SABQI_LESSON_SNAPSHOT,""));
                        assertTrue(prefs.progressionSnapshotV6().learned.isEmpty());
                    });
                }
                activity.onActivity(a -> click(a,a.getString(R.string.sabqi_repeat)));
                assertEquals(1,prefs.sabqiAssisted());
                assertEquals(20,prefs.sabqiLessonTargetReps());
                assertFalse(prefs.sabqiLessonReadyForCredit());
                assertTrue(prefs.progressionSnapshotV6().learned.isEmpty());
            }
        } finally {
            HifzClock.resetClockForTests();
            HifzBackup.restore(context,original);
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
        }
    }

    @Test public void deepItqanRevealSurvivesAllLanguageTransitions() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original = HifzBackup.export(context);
        int originalLanguage = HaafidhActivity.languageIndex(context);
        SharedPreferences raw = context.getSharedPreferences("quran_hifz_preview_v1", 0);
        LocalDate monday = LocalDate.of(2026, 12, 7);
        try {
            HifzClock.setClockForTests(java.time.Clock.fixed(
                monday.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(), java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            // This fixture uses a fixed historical date. Reset its synthetic ledger too:
            // otherwise a previous migration test can leave coverage starting AFTER this day.
            // The finally block restores the complete original backup, including dashboard.
            assertTrue(context.getSharedPreferences("quran_hifz_dashboard_ledger_v1",0)
                .edit().clear().commit());
            assertTrue(HaafidhActivity.setLanguage(context, 0));
            HifzPrefs prefs = new HifzPrefs(context, true);
            GeometryRepository geometry = GeometryRepository.get(context);
            List<VerseRange> ranges = UniversalLearningRoute.parse("1:1-1:1");
            assertTrue(prefs.configureNewProfile(Collections.emptyList(), ranges, ranges, true, false, 0, geometry));
            AnchoringQueue.Entry entry = prefs.currentAnchoringEntry(geometry);
            assertNotNull(entry);
            VerseRef start = GeometryRepository.parseVerse(entry.start);
            VerseRef end = GeometryRepository.parseVerse(entry.end);
            ItqanRegimeStore.UnitPlan plan = prefs.itqanUnitPlan(entry);
            assertTrue(ItqanThirtyRecoveryPolicy.eligible(plan));
            assertTrue(prefs.stampItqanUnitPlan(entry, plan));
            List<StabilizationHalfPagePolicy.Unit> blocks = StabilizationHalfPagePolicy.planPage(geometry.linesForExactIds(
                prefs.ordinaryItqanLineIds(start, end, geometry)));
            assertTrue(prefs.ensureItqanBlockProofV7(geometry, blocks.get(0).lineIds, start, end, plan, monday.toString()));
            String token = prefs.itqanBlockProofTokenV7();
            for (int rep = 0; rep < 29; rep++) assertTrue(prefs.recordItqanRepV7(token, rep, false, plan));
            Intent intent = new Intent(context, HifzSessionActivity.class)
                .putExtra(HifzSessionActivity.EXTRA_MODE, HifzSessionActivity.ITQAN)
                .putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE, monday.toString());
            try (ActivityScenario<HifzSessionActivity> activity = ActivityScenario.launch(intent)) {
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity, "mushaf", "Masked deep Itqan");
                activity.onActivity(a -> {
                    assertEquals(100, field(a, "currentMask"));
                    View reveal = (View) field(a, "revealButton");
                    long tick = android.os.SystemClock.uptimeMillis();
                    for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
                        android.view.MotionEvent event = android.view.MotionEvent.obtain(tick, tick, action, 8f, 8f, 0);
                        try { assertTrue(reveal.dispatchTouchEvent(event)); }
                        finally { event.recycle(); }
                    }
                });
                String checkpoint = raw.getString(ItqanPhysicalProof11711.KEY, "");
                assertTrue(new JSONObject(checkpoint).getBoolean("pendingReveal"));
                String[] tags = {"fr", "en", "wo"};
                for (int language : new int[]{1,2,0,2,1,0}) {
                    activity.onActivity(a -> chooseLanguage(a, language));
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                    activity.onActivity(a -> {
                        assertEquals(tags[language], a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                        assertEquals(100, field(a, "currentMask"));
                        assertEquals(a.getString(R.string.itqan_reader_reveal),
                            ((View)field(a,"revealButton")).getContentDescription());
                        assertNotNull(control((View)field(a,"actions"),a.getString(R.string.sabqi_repeat)));
                        assertEquals(29, prefs.itqanRep());
                        assertEquals(checkpoint, raw.getString(ItqanPhysicalProof11711.KEY, ""));
                    });
                }
                activity.onActivity(a -> click(a, a.getString(R.string.sabqi_repeat)));
                assertEquals(1, prefs.itqanAssisted());
                assertEquals(40, prefs.itqanBlockProofTargetV7(plan));
                assertFalse(prefs.itqanBlockProofReadyV7(plan));
                assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
            }
        } finally {
            HifzClock.resetClockForTests();
            HifzBackup.restore(context, original);
            assertTrue(HaafidhActivity.setLanguage(context, originalLanguage));
        }
    }

    @Test public void pausedMaintenanceClosesFromReaderWithoutReplacingLaterDeepReceipt() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original = HifzBackup.export(context);
        int originalLanguage = HaafidhActivity.languageIndex(context);
        SharedPreferences raw = context.getSharedPreferences("quran_hifz_preview_v1", 0);
        LocalDate saturday = LocalDate.of(2026, 12, 5);
        LocalDate monday = saturday.plusDays(2);
        LocalDate tuesday = monday.plusDays(1);
        try {
            HifzClock.setClockForTests(java.time.Clock.fixed(
                saturday.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(), java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            // Historical synthetic clock must not inherit the attendance ledger of a later fixture.
            // The original complete backup (including the ledger) is restored in finally.
            assertTrue(context.getSharedPreferences("quran_hifz_dashboard_ledger_v1",0)
                .edit().clear().commit());
            DashboardLedger attendance=new DashboardLedger(context);
            assertEquals(saturday,attendance.coverageStartDate());
            assertTrue(HaafidhActivity.setLanguage(context, 0));
            HifzPrefs prefs = new HifzPrefs(context, true);
            GeometryRepository geometry = GeometryRepository.get(context);
            List<VerseRange> declared = UniversalLearningRoute.parse("j1", geometry);
            List<VerseRange> deep = UniversalLearningRoute.parse("1:1-1:1");
            assertTrue(prefs.configureNewProfile(Collections.emptyList(), declared, deep, true, true, 0, geometry));
            JuzMaintenanceStore store = prefs.juzMaintenance();
            JuzMaintenanceStore.Draft opened = store.open(saturday, geometry, prefs.activeMurajaahCorpus());
            assertNotNull(opened);
            JuzMaintenanceStore.Plan maintenance = JuzMaintenanceStore.plan(opened.juz, geometry, prefs.activeMurajaahCorpus());
            for (int page = 0; page < 2 * maintenance.pages.size() - 1; page++)
                assertTrue(store.advance(store.read(), maintenance, saturday));
            JuzMaintenanceStore.Draft last = store.read();
            assertTrue(last.phase.masked());
            assertTrue(prefs.setUniversalItqanDisciplines(true, false));

            HifzClock.setClockForTests(java.time.Clock.fixed(
                monday.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(), java.time.ZoneOffset.UTC));
            VerseRef start = new VerseRef(1, 1);
            AnchoringQueue.Entry entry = prefs.currentAnchoringEntry(geometry);
            assertNotNull(entry);
            ItqanRegimeStore.UnitPlan plan = prefs.itqanUnitPlan(entry);
            assertTrue(prefs.setItqanProgress(0, 0, start, start));
            assertTrue(prefs.stampItqanUnitPlan(entry, plan));
            List<StabilizationHalfPagePolicy.Unit> blocks = StabilizationHalfPagePolicy.planPage(geometry.linesForExactIds(
                prefs.ordinaryItqanLineIds(start, start, geometry)));
            List<String> lines = blocks.get(0).lineIds;
            assertTrue(prefs.ensureItqanBlockProofV7(geometry, lines, start, start, plan, monday.toString()));
            String token = prefs.itqanBlockProofTokenV7();
            for (int rep = 0; rep < ItqanMaintenancePolicy.totalReps(plan); rep++)
                assertTrue(prefs.recordItqanRepV7(token, rep, false, plan));
            assertFalse("Paused Saturday maintenance does not own Monday", store.ownsDate(monday.toString()));
            assertEquals("The fixture is one physical block", 1, blocks.size());
            assertTrue("All repetitions were earned", prefs.itqanBlockProofReadyV7(plan));
            VerseRef next = prefs.itqanWorkCorpus().nextAnchored(start, prefs.repairedItqanRotationStart());
            assertEquals("Declared juz remains in the work corpus", new VerseRef(1, 2), next);
            assertEquals("Canonical cursor frozen in V7 proof", next.toString(),
                new JSONObject(raw.getString(ItqanPhysicalProof11711.KEY, "")).getString("cursor"));
            java.util.Map<String, ?> beforeInvalid = new java.util.HashMap<>(raw.getAll());
            assertFalse("The original fixture must be rejected: it supplied 1:1 instead of 1:2",
                prefs.completeStabilizationBlockV6(lines, 1, true, start, start, start,
                    monday.toString(), "INVALID SYNTHETIC RECEIPT", Collections.emptyList()));
            assertEquals("Rejection must not consume evidence or write a receipt", beforeInvalid, raw.getAll());
            assertTrue("Canonical reader payload must be accepted",
                prefs.completeStabilizationBlockV6(lines, 1, true, start, start, next,
                    monday.toString(), "SYNTHETIC DEEP RECEIPT", Collections.emptyList()));
            int acquiredAfterDeep = prefs.acquiredLineCountV6();

            HifzClock.setClockForTests(java.time.Clock.fixed(
                tuesday.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(), java.time.ZoneOffset.UTC));
            assertTrue(prefs.setUniversalItqanDisciplines(true, true));
            assertTrue("Frozen maintenance remains available",prefs.universalMaintenanceDue(tuesday));
            assertTrue(prefs.universalItqanAvailable(tuesday,geometry));
            attendance.capture(prefs,tuesday);
            RoadmapPolicy.Decision roadmap=prefs.currentRoadmapDecision(geometry);
            int learningDays=roadmap==null?prefs.learningDaysPerWeek():roadmap.learningDays;
            HifzBacklog.Due slot=HifzBacklog.onDate(HifzBacklog.pending(
                prefs,attendance,tuesday,learningDays),tuesday);
            assertNotNull("Tuesday has its genuine own-family slot",slot);
            assertEquals(HifzSessionActivity.ITQAN,slot.mode);
            assertEquals(last.raw,store.read().raw);
            Intent intent = new Intent(context, HifzSessionActivity.class)
                .putExtra(HifzSessionActivity.EXTRA_MODE, HifzSessionActivity.ITQAN);
            try (ActivityScenario<HifzSessionActivity> activity = ActivityScenario.launch(intent)) {
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity, "mushaf", "Resumed maintenance");
                activity.onActivity(a -> chooseLanguage(a, 2));
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity, "mushaf", "Resumed maintenance in Wolof");
                activity.onActivity(a -> {
                    assertEquals(last.raw, store.read().raw);
                    assertEquals(100, field(a, "currentMask"));
                    assertEquals(last.page(maintenance), field(a, "currentPage"));
                    View confirm = (View) field(a, "maintenancePageAction");
                    assertTrue(confirm.isEnabled());
                    assertTrue(confirm.performClick());
                });
                assertNull(store.read());
                assertTrue(raw.contains("itqanJuzMaintenanceReceiptV1|" + saturday));
                assertFalse(raw.contains("itqanJuzMaintenanceReceiptV1|" + tuesday));
                assertEquals(monday.toString(), prefs.lastItqanDate());
                assertEquals("SYNTHETIC DEEP RECEIPT", prefs.lastItqanLabel());
                assertEquals(acquiredAfterDeep, prefs.acquiredLineCountV6());
            }
        } finally {
            HifzClock.resetClockForTests();
            HifzBackup.restore(context, original);
            assertTrue(HaafidhActivity.setLanguage(context, originalLanguage));
        }
    }

    private static void chooseLanguage(HifzSessionActivity activity,int language) {
        View languageButton=control(activity.getWindow().getDecorView(),activity.getString(R.string.app_language));
        assertNotNull(languageButton);
        assertTrue(languageButton.performClick());
        AlertDialog picker=(AlertDialog)field(activity,"fragilityLanguagePicker");
        android.widget.ListView choices=picker.getListView();
        assertEquals(HaafidhActivity.LANGUAGE_LABELS[language],choices.getAdapter().getItem(language));
        assertTrue(choices.performItemClick(null,language,choices.getItemIdAtPosition(language)));
    }

    private static void assertFragilityTargetsFit(HifzSessionActivity activity) {
        View commands = (View) field(activity,"actions");
        android.graphics.Rect frame = new android.graphics.Rect();
        activity.getWindow().getDecorView().getGlobalVisibleRect(frame);
        int target = Ui.dp(activity,48);
        android.view.ViewParent ancestor = commands.getParent();
        while (ancestor != null && !(ancestor instanceof android.widget.HorizontalScrollView))
            ancestor = ancestor.getParent();
        assertTrue("One horizontal command viewport is required", ancestor instanceof android.widget.HorizontalScrollView);
        android.widget.HorizontalScrollView viewport = (android.widget.HorizontalScrollView) ancestor;
        assertTrue("The overflow indicator must not fade", !viewport.isScrollbarFadingEnabled());
        assertTrue("The command scrollbar must be enabled", viewport.isHorizontalScrollBarEnabled());
        assertEquals(android.widget.LinearLayout.HORIZONTAL, ((android.widget.LinearLayout) commands).getOrientation());
        int originalScroll = viewport.getScrollX();
        int previousRight = Integer.MIN_VALUE;
        int baselineTop = Integer.MIN_VALUE;
        viewport.scrollTo(0,0);
        android.graphics.Rect viewportBounds = new android.graphics.Rect();
        assertTrue(viewport.getGlobalVisibleRect(viewportBounds));
        int[] viewportLocation = new int[2];
        viewport.getLocationOnScreen(viewportLocation);
        boolean overflow = viewport.getChildAt(0).getWidth() > viewport.getWidth();
        if (overflow) assertTrue("Overflow must actually be scrollable", viewport.canScrollHorizontally(1));
        try {
            for (int label : new int[]{R.string.fragility_next,R.string.fragility_hide,R.string.fragility_reveal_verse,
                    R.string.fragility_audio,R.string.fragility_validate,R.string.fragility_defer,R.string.fragility_previous}) {
                View button = control(commands,activity.getString(label));
                assertNotNull(activity.getString(label),button);
                assertTrue("Each target must retain at least 48dp", button.getWidth() >= target && button.getHeight() >= target);
                int[] location = new int[2];
                button.getLocationOnScreen(location);
                int logicalLeft = location[0] - viewportLocation[0] + viewport.getScrollX();
                assertTrue("Commands must not overlap", logicalLeft >= previousRight);
                previousRight = logicalLeft + button.getWidth();
                if (baselineTop == Integer.MIN_VALUE) baselineTop = location[1];
                assertEquals("All seven commands must occupy one horizontal row", baselineTop, location[1]);
                if (overflow) {
                    int desired = Math.max(0, logicalLeft + button.getWidth() - viewport.getWidth());
                    viewport.scrollTo(desired,0);
                }
                android.graphics.Rect bounds = new android.graphics.Rect();
                assertTrue(button.getGlobalVisibleRect(bounds));
                assertTrue(bounds.toShortString(),bounds.width() >= target && bounds.height() >= target);
                assertTrue(bounds.toShortString(),frame.contains(bounds) && viewportBounds.contains(bounds));
                if (!overflow) assertEquals("A fitting bar must not require scrolling",0,viewport.getScrollX());
            }
        } finally {
            viewport.scrollTo(originalScroll,0);
        }
    }

    @Test public void standaloneVisibleMaskedAndDeferredPreserveAllAcquisitionAndActiveEvidence() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        try {
            assertTrue(raw.edit().clear().commit());
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef start=new VerseRef(2,1),end=new VerseRef(2,74);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(new VerseRange(start,end)),geo));
            prefs.setActiveMurajaahCursor(start);
            int page=geo.pageForVerse(new VerseRef(2,6));
            assertTrue(raw.edit().putString(ActiveReviewCorrectionStore.KEY_QUEUE,"["+page+"]").commit());
            int acquired=prefs.acquiredLineCountV6();
            int receipts=prefs.activeReviewSlots().receipts().size();
            Intent intent=new Intent(context,HifzSessionActivity.class)
                .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
                .putExtra(HifzSessionActivity.EXTRA_FRAGILITY_PAGE,page);
            try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(intent)){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Fragilité visible");
                activity.onActivity(a->{
                    assertEquals("Fragilités",((TextView)field(a,"program")).getText().toString());
                    assertEquals(0,((Integer)field(a,"currentMask")).intValue());
                    assertTrue((Boolean)field(a,"fragilityPageReady"));
                    assertNotNull(control((View)field(a,"actions"),"Masquer la page"));
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragilite-visible.png");
                double visibleInk=inkFraction(context,"fragilite-visible.png");
                assertTrue("Visible folio is blank or not fully painted: "+visibleInk,visibleInk>0.02);
                activity.onActivity(a->click(a,"Masquer la page"));
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Fragilité masquée");
                activity.onActivity(a->{
                    assertEquals(100,((Integer)field(a,"currentMask")).intValue());
                    assertTrue((Boolean)field(a,"correctionMaskedPageReady"));
                    assertTrue(control((View)field(a,"actions"),"Page récitée sans aide").isEnabled());
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragilite-masquee.png");
                double maskedInk=inkFraction(context,"fragilite-masquee.png");
                assertTrue("Masked folio exposes too much ink: "+maskedInk,maskedInk<visibleInk*0.25);
                // Pick the verse with the largest central word-box area. It must reveal
                // real ink, but not replace the mask by an entirely visible folio.
                java.util.Map<VerseRef,Double> areas=new java.util.LinkedHashMap<>();
                for(WordGeometryRepository.WordBox w:WordGeometryRepository.shared(context).wordsForPage(page)){
                    double area=Math.max(0,Math.min(w.x1,276)-Math.max(w.x0,69))
                        *Math.max(0,Math.min(w.y1,440)-Math.max(w.y0,110));
                    VerseRef v=new VerseRef(w.surah,w.ayah);
                    areas.put(v,areas.getOrDefault(v,0d)+area);
                }
                VerseRef target=null;double largest=0;
                for(java.util.Map.Entry<VerseRef,Double> entry:areas.entrySet())
                    if(entry.getValue()>largest){largest=entry.getValue();target=entry.getKey();}
                assertNotNull("Precise verse geometry required",target);
                final VerseRef chosen=target;
                activity.onActivity(a->{
                    a.onVerseTap(chosen);
                    assertTrue(prefs.activeReviewSlots().manualCorrection().pending().assisted);
                    assertFalse(control((View)field(a,"actions"),"Page récitée sans aide").isEnabled());
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Atomic targeted verse paint");
                activity.onActivity(a->{
                    assertTrue((Boolean)field(a,"fragilityPageReady"));
                    assertFalse(control((View)field(a,"actions"),"Page récitée sans aide").isEnabled());
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragilite-cible.png");
                double partialInk=inkFraction(context,"fragilite-cible.png");
                assertTrue("Targeted verse must reveal actual ink",partialInk>maskedInk+0.0002);
                assertTrue("Targeted aid must not expose the whole page",partialInk<visibleInk*0.8);
                activity.onActivity(a->click(a,"Masquer la page"));
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Fresh full mask after targeted help");
                activity.recreate();
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Fragilité masquée reprise");
                activity.onActivity(a->{
                    assertEquals(100,((Integer)field(a,"currentMask")).intValue());
                    assertTrue((Boolean)field(a,"correctionMaskedPageReady"));
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragilite-reprise.png");
                assertTrue("Resumed masked folio exposes too much ink",inkFraction(context,"fragilite-reprise.png")<visibleInk*0.25);
                activity.onActivity(a->click(a,"Reporter cette page"));
            }
            assertTrue(prefs.activeReviewSlots().manualCorrection().queuedPages().contains(page));
            assertEquals(acquired,prefs.acquiredLineCountV6());
            assertEquals(start,prefs.activeMurajaahCursor());
            assertEquals(receipts,prefs.activeReviewSlots().receipts().size());
            for(int ayah=1;ayah<=74;ayah++)
                assertTrue(prefs.activeMurajaahCorpus().contains(new VerseRef(2,ayah)));
        }finally{HifzBackup.restore(context,original);}
    }

    @Test public void threePageBatchAdvancesResumesDefersAndReturnsWithoutActiveCredit() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        try {
            assertTrue(raw.edit().clear().commit());
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef start=new VerseRef(2,1),end=new VerseRef(2,74);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(new VerseRange(start,end)),geo));
            prefs.setActiveMurajaahCursor(start);
            assertTrue(raw.edit().putString(ActiveReviewCorrectionStore.KEY_QUEUE,"[4,6,10]").commit());
            int acquired=prefs.acquiredLineCountV6();
            int receipts=prefs.activeReviewSlots().receipts().size();
            ActiveReviewCorrectionStore store=prefs.activeReviewSlots().manualCorrection();
            Intent intent=new Intent(context,HifzSessionActivity.class)
                .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
                .putExtra(HifzSessionActivity.EXTRA_FRAGILITY_PAGE,6);
            try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(intent)){
                assertPhase(activity,store,6,0,"READ");
                assertEquals(java.util.Arrays.asList(6,10,4),store.pending().pages);
                activity.onActivity(a->click(a,"Page suivante"));
                assertPhase(activity,store,10,0,"READ");
                activity.onActivity(a->assertTrue(a.dispatchKeyEvent(
                    new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_UP))));
                assertPhase(activity,store,6,0,"READ");
                assertEquals(java.util.Arrays.asList(6,10,4),store.pending().pages);
                activity.onActivity(a->assertEquals("Libre",((TextView)field(a,"timerText")).getText().toString()));
                activity.onActivity(a->click(a,"Masquer la page"));
                assertPhase(activity,store,6,0,"RECALL");
                activity.onActivity(a->click(a,"Afficher la page"));
                assertPhase(activity,store,6,0,"READ");
                activity.onActivity(a->click(a,"Masquer la page"));
                assertPhase(activity,store,6,0,"RECALL");
                VerseRef aid=null;
                for(WordGeometryRepository.WordBox w:WordGeometryRepository.shared(context).wordsForPage(6)){
                    aid=new VerseRef(w.surah,w.ayah);break;
                }
                assertNotNull(aid);
                final VerseRef selected=aid;
                activity.onActivity(a->{
                    a.onVerseTap(selected);
                    assertTrue(store.pending().assisted);
                    assertFalse(control((View)field(a,"actions"),"Page récitée sans aide").isEnabled());
                    assertNotNull(control((View)field(a,"actions"),"Masquer la page"));
                });
                activity.recreate();
                assertPhase(activity,store,6,0,"RECALL");
                activity.onActivity(a->{
                    assertFalse(control((View)field(a,"actions"),"Page récitée sans aide").isEnabled());
                    click(a,"Masquer la page");
                });
                assertPhase(activity,store,6,0,"RECALL");
                assertFalse(store.pending().assisted);
                activity.onActivity(a->click(a,"Page récitée sans aide"));
                assertPhase(activity,store,10,1,"READ");
                activity.recreate();
                assertPhase(activity,store,10,1,"READ");
                activity.onActivity(a->click(a,"Reporter cette page"));
                assertPhase(activity,store,4,2,"READ");
                assertEquals(Collections.singletonList(10),store.pending().deferred);
                activity.onActivity(a->click(a,"Masquer la page"));
                assertPhase(activity,store,4,2,"RECALL");
                activity.onActivity(a->click(a,"Page récitée sans aide"));
                for(int attempt=0;attempt<40
                        &&activity.getState()!=androidx.lifecycle.Lifecycle.State.DESTROYED;attempt++)
                    android.os.SystemClock.sleep(100);
                assertEquals("Manual batch returns instead of leaving masked completion screen",
                    androidx.lifecycle.Lifecycle.State.DESTROYED,activity.getState());
            }
            assertNull(store.pending());
            assertEquals(Collections.singletonList(10),store.queuedPages());
            assertEquals(acquired,prefs.acquiredLineCountV6());
            assertEquals(start,prefs.activeMurajaahCursor());
            assertEquals(receipts,prefs.activeReviewSlots().receipts().size());
            for(int ayah=1;ayah<=74;ayah++)
                assertTrue(prefs.activeMurajaahCorpus().contains(new VerseRef(2,ayah)));
        }finally{HifzBackup.restore(context,original);}
    }

    @Test public void legacyTimedCorrectionMigratesWithoutMandatoryTimeOrLosingAnyOfTwelvePages() throws Exception {
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        java.time.LocalDate date=java.time.LocalDate.of(2026,11,23);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.MORNING;
        GeometryRepository geometry=GeometryRepository.get(context);
        VerseRef start=new VerseRef(2,1),end=new VerseRef(2,74);
        int firstPage=geometry.pageForVerse(new VerseRef(2,6));
        java.util.List<Integer> pages=new java.util.ArrayList<>();
        for(int page=firstPage;page<firstPage+12;page++)pages.add(page);
        try{
            HifzClock.setClockForTests(java.time.Clock.fixed(
                date.atTime(6,0).toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC));
            for(int minutes:new int[]{40,60,70}){
                assertTrue(raw.edit().clear().commit());
                HifzPrefs prefs=new HifzPrefs(context);
                assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(new VerseRange(start,end)),geometry));
                prefs.setActiveMurajaahCursor(start);
                int acquired=prefs.acquiredLineCountV6();
                ActiveReviewSlots slots=prefs.activeReviewSlots();
                long elapsed=minutes*60_000L;
                ActiveReviewCorrectionStore store=slots.correction(date,slot);
                assertTrue(slots.checkpoint(date,slot,start,start,firstPage,elapsed,false,minutes));
                assertTrue(store.begin(date.toString(),start,start,elapsed,pages,firstPage));
                VerseRef next=prefs.activeMurajaahCorpus().next(start);
                assertTrue(slots.completeRecall(date,slot,start,next,"Révision fixture"));
                Intent active=new Intent(context,HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE,slot.mode);
                try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(active)){
                    activity.onActivity(a->{
                        assertNull("No compulsory fragility clock after the existing receipt",field(a,"fragilityClock"));
                        assertNull(store.pending());
                    });
                }
                assertTrue(slots.manualCorrection().queuedPages().containsAll(pages));
                Intent free=new Intent(context,HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
                    .putExtra(HifzSessionActivity.EXTRA_FRAGILITY_PAGE,firstPage);
                try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(free)){
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Untimed legacy consultation");
                    activity.onActivity(a->{
                        assertNull(field(a,"fragilityClock"));
                        assertEquals(a.getString(R.string.fragility_free),((TextView)field(a,"timerText")).getText().toString());
                        click(a,a.getString(R.string.fragility_next));
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Arabic next page");
                    assertEquals(firstPage+1,slots.manualCorrection().pending().page());
                }
                assertTrue(slots.manualCorrection().queuedPages().containsAll(pages));
                assertEquals(acquired,prefs.acquiredLineCountV6());
                assertEquals(next,prefs.activeMurajaahCursor());
                assertEquals(1,slots.receipts().size());
            }
        }finally{
            HifzClock.resetClockForTests();HifzBackup.restore(context,original);
        }
    }

    private static void selectAudioVerse(HifzSessionActivity activity, VerseRef verse) {
        click(activity, "Audio ciblé");
        AlertDialog picker = (AlertDialog) field(activity, "fragilityVersePicker");
        android.widget.ListView verses = picker.getListView();
        for (int row = 0; row < verses.getCount(); row++) {
            if (("Verset " + verse).equals(verses.getAdapter().getItem(row))) {
                assertTrue(verses.performItemClick(verses.getChildAt(row), row, row));
                return;
            }
        }
        fail("Missing audio verse " + verse);
    }

    private static void awaitPlayback(ActivityScenario<HifzSessionActivity> activity) {
        java.util.concurrent.atomic.AtomicBoolean playing = new java.util.concurrent.atomic.AtomicBoolean();
        for (int attempt = 0; attempt < 40; attempt++) {
            activity.onActivity(a -> {
                MediaPlayer player = (MediaPlayer) field(field(a, "audioPlayer"), "player");
                playing.set(player != null && !((Boolean) field(field(a, "audioPlayer"), "preparing")) && player.isPlaying());
            });
            if (playing.get()) return;
            android.os.SystemClock.sleep(100);
        }
        fail("Synthetic Android playback did not start");
    }

    /** A generated PCM clip exercises MediaPlayer without copying the private recitation pack. */
    private static void seedSyntheticAudio(File folder) throws Exception {
        Files.createDirectories(folder.toPath());
        for (String file : new String[]{".verified-6236-v1", "source.json", "sha256.txt", "001001.mp3", "114006.mp3"})
            Files.write(folder.toPath().resolve(file), new byte[]{1});
        int sampleRate = 8000;
        int pcmBytes = sampleRate * 2 * 8;
        ByteBuffer wave = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN);
        wave.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + pcmBytes);
        wave.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        wave.putShort((short) 1).putShort((short) 1).putInt(sampleRate).putInt(sampleRate * 2);
        wave.putShort((short) 2).putShort((short) 16);
        wave.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcmBytes);
        Files.write(folder.toPath().resolve("002006.mp3"), wave.array());
    }

    @Test public void continuationCannotCrossTheMorningEveningBoundary(){
        assertTrue(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.MORNING,HifzSessionActivity.SABQI));
        assertTrue(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.MORNING,HifzSessionActivity.ITQAN));
        assertTrue(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.MORNING,HifzSessionActivity.LEARNING_FINAL));
        assertFalse(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.MORNING,HifzSessionActivity.CONSOLIDATION_FINAL));
        assertTrue(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.EVENING,HifzSessionActivity.LEARNING_CONSOLIDATION));
        assertTrue(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.EVENING,HifzSessionActivity.RECENT_SABQI_REVIEW));
        assertTrue(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.EVENING,HifzSessionActivity.CONSOLIDATION_FINAL));
        assertFalse(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.EVENING,HifzSessionActivity.SABQI));
        assertFalse(MainActivity.isSameSlotContinuation(ActiveReviewSlots.Slot.EVENING,ActiveReviewSlots.Slot.MORNING.mode));
    }

    private static void assertPhase(ActivityScenario<HifzSessionActivity> activity,
            ActiveReviewCorrectionStore store,int page,int index,String stage){
        HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Batch "+page+" "+stage);
        ActiveReviewCorrectionStore.State pending=store.pending();
        assertNotNull(pending);
        assertEquals(page,pending.page());assertEquals(index,pending.pageIndex);assertEquals(stage,pending.stage);
        activity.onActivity(a->{
            assertEquals(page,((Integer)field(a,"currentPage")).intValue());
            assertTrue(((TextView)field(a,"progress")).getText().toString().contains("Page "+page+" · "+index+"/3 traitées"));
            assertEquals("READ".equals(stage)?0:100,((Integer)field(a,"currentMask")).intValue());
        });
    }

    /** Pixel proof from the actual screenshot: the central 60% excludes header,
     * footer and most margins. A blank cream page previously passed DOM tests. */
    private static double inkFraction(Context context,String name){
        java.io.File file=new java.io.File(context.getExternalFilesDir(null),name);
        android.graphics.Bitmap image=android.graphics.BitmapFactory.decodeFile(file.getAbsolutePath());
        assertNotNull("Missing actual frame "+name,image);
        long dark=0,count=0;
        try{
            int w=image.getWidth(),h=image.getHeight();
            int[] row=new int[w];
            for(int y=h/5;y<4*h/5;y++){
                image.getPixels(row,0,w,0,y,w,1);
                for(int x=w/5;x<4*w/5;x++){
                    int p=row[x];count++;
                    if(android.graphics.Color.red(p)<100&&android.graphics.Color.green(p)<100
                        &&android.graphics.Color.blue(p)<100)dark++;
                }
            }
            return (double)dark/count;
        }finally{image.recycle();}
    }

    private static Object field(Object target,String name){
        try {
            java.lang.reflect.Field f=target.getClass().getDeclaredField(name);
            f.setAccessible(true);return f.get(target);
        }catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    private static View control(View v,String label){
        if(label.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View hit=control(g.getChildAt(i),label);if(hit!=null)return hit;
            }
        }
        return null;
    }
    private static void click(HifzSessionActivity a,String label){
        View button=control((View)field(a,"actions"),label);
        assertNotNull(label,button);
        assertTrue(label,button.isEnabled());
        assertTrue(label,button.performClick());
    }

    /** Cross-feature attack: a read-only navigation must never settle an
     * outstanding timed review or change an acquisition, even while Joker is active. */
    @Test public void adversarialJokerReadingProfileLanguageAndLifecycleMatrix()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        int originalLanguage=HaafidhActivity.languageIndex(context);
        HaafidhActivity.DisplayProfile originalProfile=HaafidhActivity.displayProfile(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        LocalDate day=LocalDate.of(2026,12,7);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.MORNING;
        try{
            HifzClock.setClockForTests(java.time.Clock.fixed(day.atTime(6,0)
                .toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef first=new VerseRef(2,1);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(
                new VerseRange(first,new VerseRef(2,74))),geo));
            prefs.setActiveMurajaahCursor(first);
            assertTrue(prefs.reserveJoker(day));
            ActiveReviewSlots slots=prefs.activeReviewSlots();
            assertTrue(slots.checkpoint(day,slot,first,first,geo.pageForVerse(first),30_000L,true,40));
            int acquired=prefs.acquiredLineCountV6();
            String joker=prefs.jokerCalendar().encode();
            HaafidhActivity.DisplayProfile[] profiles={HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.DisplayProfile.BOOX,HaafidhActivity.DisplayProfile.TABLET};
            String[] tags={"fr","en","wo"};
            for(int k=0;k<profiles.length;k++){
                assertTrue(HaafidhActivity.setDisplayProfile(context,profiles[k]));
                assertTrue(HaafidhActivity.setLanguage(context,k));
                for(int boundary:new int[]{1,604}){
                    Intent intent=new Intent(context,StudyReaderActivity.class)
                        .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,boundary);
                    try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(intent)){
                        HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Adversarial initial folio");
                        scenario.onActivity(a->{
                            assertEquals(boundary,field(a,"page"));
                            assertEquals(tags[kForProfile(profiles,HaafidhActivity.appliedDisplayProfile(a))],
                                a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                            assertNull("No automatic microphone",field(a,"readingVoice"));
                            a.onPageSwipe(boundary==1?-1:1);
                            assertEquals("Bounded folio",boundary,field(a,"page"));
                            a.onPageSwipe(boundary==1?1:-1);
                            assertEquals(boundary==1?2:603,field(a,"page"));
                        });
                        HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Adversarial turned folio");
                        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
                        scenario.recreate();
                        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
                        HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(scenario,"mushaf","Adversarial recreated folio");
                        scenario.onActivity(a->{
                            assertEquals(boundary==1?2:603,field(a,"page"));
                            assertNull(field(a,"readingVoice"));
                            a.onPageSwipe(0);
                        });
                        // Visibility changes schedule an asynchronous Android layout pass.
                        // Check the actual settled geometry, not the pre-wake full-page bounds.
                        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                        awaitReaderCommandLayout(scenario);
                        scenario.onActivity(a->{
                            View mushaf=(View)field(a,"mushaf");
                            android.graphics.Rect rect=new android.graphics.Rect();
                            assertTrue("Reader must occupy a visible area",mushaf.getGlobalVisibleRect(rect));
                            assertTrue(rect.width()>0&&rect.height()>0);
                            assertReaderCommandsReachable(a,rect);
                        });
                        HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot(
                            "adversarial-reader-"+profiles[k].name()+"-"+tags[k]+"-"+boundary+".png");
                    }
                    assertEquals(acquired,prefs.acquiredLineCountV6());
                    assertEquals(first,prefs.activeMurajaahCursor());
                    assertEquals(joker,prefs.jokerCalendar().encode());
                    assertTrue(slots.receipts().isEmpty());
                    assertNotNull(slots.draft(day,slot));
                    assertEquals(30_000L,slots.draft(day,slot).elapsedMs);
                    assertTrue(slots.draft(day,slot).paused);
                }
            }
        }finally{
            HifzClock.resetClockForTests();
            HifzBackup.restore(context,original);
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
            assertTrue(HaafidhActivity.setDisplayProfile(context,originalProfile));
        }
    }
    @Test public void activeContextualReviewNeverDuplicatesControlsOrCreditsLearning()throws Exception{
        if(!BuildConfig.AL_HEEKMA_ENABLED)return;
        Context context=ApplicationProvider.getApplicationContext();
        String requested=InstrumentationRegistry.getArguments().getString("haafidhAuditProfile");
        if(requested!=null&&!requested.isEmpty())assertTrue(HaafidhActivity.setDisplayProfile(context,HaafidhActivity.DisplayProfile.valueOf(requested)));
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        LocalDate day=LocalDate.of(2026,12,7);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.MORNING;
        java.time.Instant now=day.atTime(6,0).toInstant(java.time.ZoneOffset.UTC);
        try{
            HifzClock.setClockForTests(java.time.Clock.fixed(now,java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef first=new VerseRef(2,6);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(new VerseRange(new VerseRef(2,1),new VerseRef(2,74))),geo));
            prefs.setActiveMurajaahCursor(first);
            assertTrue(prefs.reserveJoker(day));
            ActiveReviewSlots slots=prefs.activeReviewSlots();
            int folio=geo.pageForVerse(first);
            assertTrue(slots.checkpoint(day,slot,first,first,folio,30_000L,true,40));
            String session=ActiveAidSession.session(day,slot);
            WordGeometryRepository.WordBox w=WordGeometryRepository.shared(context).wordsForPage(folio).get(5);
            RecitationJournal.Event signal=RecitationJournal.Event.voice("active-contextual-audit",session,"ACTIVE_REVIEW",now,
                new RecitationJournal.Word(folio,w.surah,w.ayah,w.word),RecitationJournal.Category.OMITTED_WORD,false,false).sessionOnlyVoice();
            RecitationJournalStore journal=new RecitationJournalStore(context);
            assertTrue(journal.append(Collections.singletonList(signal)));
            int acquired=prefs.acquiredLineCountV6();
            int receipts=slots.receipts().size();
            String unchanged=raw.getString(RecitationJournalStore.KEY,null);
            try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(
                new Intent(context,HifzSessionActivity.class).putExtra(HifzSessionActivity.EXTRA_MODE,slot.mode))){
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Active correction reader");
                activity.onActivity(a->{
                    assertEquals(folio,field(a,"currentPage"));
                    assertEquals("1",((android.widget.Button)field(a,"voiceReportButton")).getText().toString());
                    a.onVoiceMarkerTap(signal.id);
                    VoiceQuickReview review=(VoiceQuickReview)field(a,"voiceQuickReview");
                    assertNotNull(review);assertTrue(review.open());
                    assertSame(field(a,"mushaf"),field(review,"pageView"));
                    assertFalse(((View)field(a,"generalAudioButton")).isShown());
                    assertFalse(((View)field(a,"voiceMicButton")).isShown());
                    assertFalse(((View)field(a,"murajaahFinishButton")).isShown());
                    assertTrue(((View)field(a,"voiceReportButton")).isShown());
                    assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                });
                // The earlier test fixture explicitly used 40 minutes. The UI audit now checks the compact layout separately.
                activity.onActivity(a->{
                    VoiceQuickReview review=(VoiceQuickReview)field(a,"voiceQuickReview");
                    View panel=(View)field(review,"overlay"),sheet=(View)field(a,"mushaf");
                    assertTrue(sheet.getHeight()>0&&sheet.getWidth()>0);
                    if(!(Boolean)field(review,"sidePanel"))assertTrue("Single fault must not reserve an empty panel",panel.getHeight()<=Ui.dp(a,180));
                    if(Ui.windowWidthDp(a)>=600&&Ui.windowHeightDp(a)>=600&&HaafidhActivity.appliedDisplayProfile(a)!=HaafidhActivity.DisplayProfile.SMARTPHONE)
                        assertTrue("Wide BOOX/tablet correction must be lateral",Boolean.TRUE.equals(field(review,"sidePanel")));
                    for(String name:new String[]{"program","progress","timerText"}){
                        View v=(View)field(a,name);android.graphics.Rect rect=new android.graphics.Rect();
                        assertTrue(name+" must be visible",v.getGlobalVisibleRect(rect));
                        assertTrue(name+" must not overflow its horizontal bounds",rect.width()>=v.getWidth()-1);
                    }
                });
                java.util.concurrent.CountDownLatch railLatch=new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.atomic.AtomicReference<String> rail=new java.util.concurrent.atomic.AtomicReference<>();
                activity.onActivity(a->((MushafView)field(a,"mushaf")).evaluateJavascript(
                    "String(document.querySelectorAll('#voice-anomaly-margin button').length)+\':\'+document.body.dataset.voiceRail",v->{rail.set(v);railLatch.countDown();}));
                assertTrue(railLatch.await(10,java.util.concurrent.TimeUnit.SECONDS));
                assertEquals("\"1:right\"",rail.get());
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("active-contextual-final-no-duplicates.png");
                activity.onActivity(a->{
                    VoiceQuickReview review=(VoiceQuickReview)field(a,"voiceQuickReview");
                    review.close();
                    assertEquals(folio,field(a,"currentPage"));
                    assertTrue(((View)field(a,"generalAudioButton")).isShown());
                    assertTrue(((View)field(a,"voiceMicButton")).isShown());
                    assertTrue(((View)field(a,"murajaahFinishButton")).isShown());
                    assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                });
            }
            assertEquals(acquired,prefs.acquiredLineCountV6());
            assertEquals(receipts,slots.receipts().size());
            assertEquals(unchanged,raw.getString(RecitationJournalStore.KEY,null));
        }finally{
            HifzClock.resetClockForTests();
            HifzBackup.restore(context,original);
        }
    }

    @Test public void approvedActiveReviewBarDuringJokerAcrossProfiles()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        int originalLanguage=HaafidhActivity.languageIndex(context);
        HaafidhActivity.DisplayProfile originalProfile=HaafidhActivity.displayProfile(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        LocalDate day=LocalDate.of(2026,12,7);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.MORNING;
        try{
            HifzClock.setClockForTests(java.time.Clock.fixed(day.atTime(6,0)
                .toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            assertTrue(context.getSharedPreferences("quran_hifz_dashboard_ledger_v1",0).edit().clear().commit());
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef first=new VerseRef(2,1);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(new VerseRange(first,new VerseRef(2,74))),geo));
            prefs.setActiveMurajaahCursor(first);
            assertTrue(prefs.reserveJoker(day));
            ActiveReviewSlots slots=prefs.activeReviewSlots();
            assertTrue(slots.checkpoint(day,slot,first,first,geo.pageForVerse(first),30_000L,true,40));
            int acquired=prefs.acquiredLineCountV6();
            String joker=prefs.jokerCalendar().encode();
            HaafidhActivity.DisplayProfile[] profiles={HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.DisplayProfile.BOOX,HaafidhActivity.DisplayProfile.TABLET};
            for(int k=0;k<profiles.length;k++){
                assertTrue(HaafidhActivity.setDisplayProfile(context,profiles[k]));
                assertTrue(HaafidhActivity.setLanguage(context,k));
                try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(
                    new Intent(context,HifzSessionActivity.class).putExtra(HifzSessionActivity.EXTRA_MODE,slot.mode))){
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Approved command bar");
                    activity.onActivity(a->{
                        ViewGroup row=(ViewGroup)field(a,"actions");
                        java.util.ArrayList<android.widget.Button> commands=new java.util.ArrayList<>();
                        collectVisibleButtons(row,commands);
                        boolean old=BuildConfig.PHONETIC_ENABLED;
                        String[] labels=old?new String[]{a.getString(R.string.review_next_corpus_passage),
                            a.getString(R.string.voice_assistance),a.getString(R.string.voice_microphone),
                            a.getString(R.string.voice_report),a.getString(R.string.reading_recall),a.getString(R.string.itqan_reader_reveal),
                            a.getString(R.string.review_confirm_through_here),a.getString(R.string.review_previous_corpus_passage)}
                            :BuildConfig.AL_HEEKMA_ENABLED?new String[]{a.getString(R.string.review_next_corpus_passage),
                                a.getString(R.string.voice_microphone),a.getString(R.string.reading_recall),
                                a.getString(R.string.free_mem_audio),a.getString(R.string.review_confirm_through_here),
                                a.getString(R.string.review_previous_corpus_passage)}
                            :new String[]{a.getString(R.string.voice_microphone),a.getString(R.string.reading_recall),a.getString(R.string.free_mem_audio),a.getString(R.string.review_confirm_through_here)};
                        assertEquals("Contextual idle commands",labels.length,commands.size());
                        if(!old){
                            assertEquals(View.GONE,((View)field(a,"voiceAidButton")).getVisibility());
                            assertEquals(View.GONE,((View)field(a,"voiceStopButton")).getVisibility());
                            assertEquals(View.VISIBLE,((View)field(a,"generalAudioButton")).getVisibility());
                        }
                        int touch=Ui.dp(a,48),minWidth=Ui.dp(a,44);
                        int top=Integer.MIN_VALUE;
                        for(int i=0;i<commands.size();i++){
                            android.widget.Button button=commands.get(i);
                            assertEquals("Command position "+i,labels[i],button.getContentDescription().toString());
                            assertEquals("",button.getText().toString());
                            assertTrue(button.getWidth()>=minWidth&&button.getHeight()>=touch);
                            android.graphics.Rect visible=new android.graphics.Rect();
                            assertTrue("All commands must be immediately visible at 360dp",button.getGlobalVisibleRect(visible));
                            assertTrue("Command clipped "+i,visible.width()>=button.getWidth()-1);
                            android.graphics.Rect r=new android.graphics.Rect(0,0,button.getWidth(),button.getHeight());
                            row.offsetDescendantRectToMyCoords(button,r);
                            if(i==0)top=r.top;
                            assertEquals("All contextual commands must occupy one horizontal row",top,r.top);
                            if(i>0){
                                android.widget.Button previous=commands.get(i-1);
                                android.graphics.Rect p=new android.graphics.Rect(0,0,previous.getWidth(),previous.getHeight());
                                row.offsetDescendantRectToMyCoords(previous,p);
                                assertTrue("Commands overlap or reverse",p.right<=r.left);
                            }
                        }
                        assertFalse(commands.get(old?6:BuildConfig.AL_HEEKMA_ENABLED?4:3).isEnabled());
                        ActiveVoiceController idle=(ActiveVoiceController)field(a,"voiceController");
                        assertTrue("Prewarm is allowed; capture is not",idle==null||!idle.busy());
                        assertTrue("Public APK must still have a usable canonical mask", (Boolean)field(a,"activeAyahThemesReady"));
                        assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                        assertTrue("Mask button actually restores canonical mask",commands.get(old?4:BuildConfig.AL_HEEKMA_ENABLED?2:1).performClick());
                        if(old)assertTrue(((View)field(a,"voiceAidButton")).performClick());
                        else assertTrue(((View)field(a,"voiceMicButton")).performLongClick());
                        assertTrue((Boolean)field(a,"voiceAidEnabled"));
                        if(old)assertTrue(((View)field(a,"voiceAidButton")).performClick());
                        else assertTrue(((View)field(a,"voiceMicButton")).performLongClick());
                        assertFalse((Boolean)field(a,"voiceAidEnabled"));
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Approved bar after aid toggle");
                    activity.onActivity(a->{
                        assertEquals(100,field(field(a,"mushaf"),"lastMask"));
                        assertEquals(6,((org.json.JSONArray)field(a,"activePageLandmarks")).length());
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("approved-bar-"+profiles[k].name()+".png");
                }
                assertEquals(acquired,prefs.acquiredLineCountV6());
                assertEquals(first,prefs.activeMurajaahCursor());
                assertEquals(joker,prefs.jokerCalendar().encode());
                assertTrue(slots.receipts().isEmpty());
                assertEquals(30_000L,slots.draft(day,slot).elapsedMs);
                assertTrue(slots.draft(day,slot).paused);
            }
        }finally{
            HifzClock.resetClockForTests();
            HifzBackup.restore(context,original);
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
            assertTrue(HaafidhActivity.setDisplayProfile(context,originalProfile));
        }
    }

    /** Synthetic PCM only: interruption must not lose audio or allow playback while
     * capture/checker owns a take. No acoustic accuracy is inferred. */
    private static void stressLocalVoiceTakeInterruption(Context context)throws Exception{
        VoiceTakeStore store=new VoiceTakeStore(context);
        String first=java.util.UUID.randomUUID().toString();
        String second=java.util.UUID.randomUUID().toString();
        String session="stress-"+first;
        byte[] pcm=new byte[2560];
        java.util.Arrays.fill(pcm,(byte)37);
        store.reserveFinalization(first);
        try{
            try(VoicePcmSegments writer=store.begin(first,session)){
                writer.append(pcm);
                writer.checkpoint();
                assertTrue(store.forSession(session).isEmpty());
                assertFalse(store.delete(first));
                try{store.playable(first);fail("Live recording must not be playable");}
                catch(java.io.IOException expected){}
            }finally{store.ended(first);}
            assertTrue("Checker pending: no early playback",store.forSession(session).isEmpty());
            assertFalse(store.delete(first));
            try{store.playable(first);fail("Draining recording must not be playable");}
            catch(java.io.IOException expected){}
            store.releaseFinalization(first); // interruption before checker completion
            assertEquals(1,store.forSession(session).size());
            VoiceTakeStore.Take recovered=store.forSession(session).get(0);
            assertEquals(first,recovered.id);
            assertFalse(recovered.evaluated);
            assertFalse(recovered.complete);
            assertTrue(recovered.reports.isEmpty());
            File[] wav=store.playable(first);
            assertEquals(1,wav.length);
            assertEquals(44L+pcm.length,wav[0].length());
            try(java.io.RandomAccessFile audio=new java.io.RandomAccessFile(wav[0],"r")){
                audio.seek(44);assertEquals(37,audio.readUnsignedByte());
            }
            store.reserveFinalization(second);
            try(VoicePcmSegments writer=store.begin(second,session)){
                writer.append(new byte[5120]);
                assertEquals(1,store.forSession(session).size());
                assertEquals(first,store.forSession(session).get(0).id);
            }finally{store.ended(second);}
            store.finalized(second,Collections.emptyList(),false,false,Collections.emptySet());
            store.releaseFinalization(second);
            assertEquals(2,store.forSession(session).size());
            assertEquals(44L+pcm.length,store.playable(first)[0].length());
            assertEquals(44L+5120,store.playable(second)[0].length());
            assertTrue(store.delete(second));
            assertEquals(1,store.forSession(session).size());
            assertEquals(first,store.forSession(session).get(0).id);
        }finally{
            store.ended(first);store.ended(second);
            store.releaseFinalization(first);store.releaseFinalization(second);
            store.delete(first);store.delete(second);
        }
    }

    @Test public void compactFragilityHistoryExposesUncertainSignalWithoutCreatingCredit()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        JSONObject original=HifzBackup.export(context);
        int language=HaafidhActivity.languageIndex(context);
        HaafidhActivity.DisplayProfile oldProfile=HaafidhActivity.displayProfile(context);
        RecitationJournalStore journal=new RecitationJournalStore(context);
        try{
            assertTrue(context.getSharedPreferences("quran_hifz_preview_v1",0).edit()
                .remove(RecitationJournalStore.KEY).commit());
            GeometryRepository geo=GeometryRepository.get(context);
            int page=geo.pageForVerse(new VerseRef(2,110));
            WordGeometryRepository.WordBox box=WordGeometryRepository.shared(context).wordsForPage(page).get(0);
            RecitationJournal.Word word=new RecitationJournal.Word(page,box.surah,box.ayah,box.word);
            java.time.Instant now=java.time.Instant.now().minusSeconds(1);
            assertTrue(journal.append(Collections.singletonList(RecitationJournal.Event.voice("ui-audit-signal","ui-audit-session",
                "ACTIVE_REVIEW",now,word,RecitationJournal.Category.OMITTED_WORD,true,false))));
            int acquired=new HifzPrefs(context).acquiredLineCountV6();
            for(int l=0;l<3;l++){
                assertTrue(HaafidhActivity.setLanguage(context,l));
                assertTrue(HaafidhActivity.setDisplayProfile(context,HaafidhActivity.DisplayProfile.SMARTPHONE));
                try(ActivityScenario<FragilityHistoryActivity> scenario=ActivityScenario.launch(
                    new Intent(context,FragilityHistoryActivity.class))){
                    scenario.onActivity(a->{
                        assertEquals(1,field(a,"tab"));
                        assertEquals(true,field(a,"pendingOnly"));
                        ViewGroup tabs=(ViewGroup)field(a,"tabs");
                        assertEquals(3,tabs.getChildCount());
                        for(int i=0;i<3;i++)assertTrue(tabs.getChildAt(i).getBackground() instanceof android.graphics.drawable.ColorDrawable);
                        assertNotNull(control(a.getWindow().getDecorView(),a.getString(R.string.fr_history_pending_count,1)));
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-pending-compact-"+l+".png");
                    scenario.onActivity(a->{
                        View pages=control(a.getWindow().getDecorView(),a.getString(R.string.fr_history_pages));
                        assertNotNull(pages);assertTrue(pages.performClick());
                        assertEquals(0,field(a,"tab"));
                        String shortcut=a.getString(R.string.fr_history_pending_count,1)+" · "+
                            a.getString(R.string.fr_history_pending_hint);
                        View pending=control(a.getWindow().getDecorView(),shortcut);
                        assertNotNull("Accessible pending shortcut in Pages",pending);
                        assertTrue(pending.isClickable()&&pending.isEnabled());
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-pages-compact-"+l+".png");
                    scenario.onActivity(a->{
                        String shortcut=a.getString(R.string.fr_history_pending_count,1)+" · "+
                            a.getString(R.string.fr_history_pending_hint);
                        View pending=control(a.getWindow().getDecorView(),shortcut);
                        assertNotNull(pending);assertTrue(pending.performClick());
                        assertEquals(1,field(a,"tab"));
                        assertEquals(true,field(a,"pendingOnly"));
                        assertNull(field(a,"filter"));
                    });
                    scenario.onActivity(a->{
                        View evolution=control(a.getWindow().getDecorView(),a.getString(R.string.fr_history_evolution));
                        assertNotNull(evolution);assertTrue(evolution.performClick());
                        assertEquals(false,field(a,"diagnosticExpanded"));
                        assertNotNull(control(a.getWindow().getDecorView(),a.getString(R.string.fr_history_diagnostic)));
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-evolution-compact-"+l+".png");
                }
                assertEquals(acquired,new HifzPrefs(context).acquiredLineCountV6());
                assertEquals(1,journal.events().size());
                assertTrue(journal.snapshot(java.time.Instant.now()).assistance.isEmpty());
            }
        }finally{HifzBackup.restore(context,original);HaafidhActivity.setLanguage(context,language);HaafidhActivity.setDisplayProfile(context,oldProfile);}
    }

    private static void awaitFragilityPreviews(ActivityScenario<FragilityHistoryActivity> scenario,int expected){
        // A compositor callback is necessary but insufficient: a visible
        // screenshot can still contain a completely blank second WebView.
        for(int attempt=0;attempt<100;attempt++){
            java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
            java.util.List<android.graphics.Rect> bounds=new java.util.ArrayList<>();
            scenario.onActivity(a->{
                if(!a.previewsRendered(expected))return;
                for(Object value:(java.util.List<?>)field(a,"previews")){
                    android.view.View v=(android.view.View)value;
                    android.graphics.Rect visible=new android.graphics.Rect();
                    int[] xy=new int[2];v.getLocationOnScreen(xy);
                    if(!v.getGlobalVisibleRect(visible)||visible.width()<v.getWidth()-2||
                            visible.height()<v.getHeight()-2)return;
                    bounds.add(new android.graphics.Rect(xy[0],xy[1],xy[0]+v.getWidth(),xy[1]+v.getHeight()));
                }
                ready.set(bounds.size()==expected);
            });
            if(ready.get()){
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                android.graphics.Bitmap screenshot=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
                if(screenshot!=null)try{
                    boolean all=true;
                    for(android.graphics.Rect r:bounds){
                        if(r.left<0||r.top<0||r.right>screenshot.getWidth()||r.bottom>screenshot.getHeight()){
                            all=false;break;
                        }
                        // Require ink across many horizontal bands of the
                        // actual displayed miniature, not just one annotation.
                        int bands=0;
                        for(int band=1;band<11;band++){
                            int y0=r.top+r.height()*band/12,y1=r.top+r.height()*(band+1)/12;
                            int x0=r.left+r.width()/10,x1=r.right-r.width()/10;
                            int dark=0,total=0;
                            for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
                                int pixel=screenshot.getPixel(x,y);
                                if(android.graphics.Color.red(pixel)<175&&android.graphics.Color.green(pixel)<175
                                        &&android.graphics.Color.blue(pixel)<175)dark++;
                                total++;
                            }
                            if(total>0&&dark*200>=total)bands++;
                        }
                        if(bands<6){all=false;break;}
                    }
                    if(all)return;
                }finally{screenshot.recycle();}
            }
            android.os.SystemClock.sleep(100);
        }
        fail("Expected "+expected+" visible nonblank Fragilities thumbnails with distributed Quran ink");
    }

    @Test public void populatedFragilityHistorySeparatesRecentArchiveAndPendingAcrossLocales()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        int language=HaafidhActivity.languageIndex(context);
        HaafidhActivity.DisplayProfile oldProfile=HaafidhActivity.displayProfile(context);
        RecitationJournalStore journal=new RecitationJournalStore(context);
        try{
            assertTrue(context.getSharedPreferences("quran_hifz_preview_v1",0).edit()
                .remove(RecitationJournalStore.KEY).commit());
            WordGeometryRepository geo=WordGeometryRepository.shared(context);
            WordGeometryRepository.WordBox recent=geo.wordsForPage(17).get(0),old=geo.wordsForPage(18).get(0);
            RecitationJournal.Word a=new RecitationJournal.Word(17,recent.surah,recent.ayah,recent.word);
            RecitationJournal.Word b=new RecitationJournal.Word(18,old.surah,old.ayah,old.word);
            java.time.Instant now=java.time.Instant.now().minusSeconds(10);
            assertTrue(journal.append(java.util.Arrays.asList(
                RecitationJournal.Event.manual("populated-recent","populated-session-a","MANUAL",now,a,RecitationJournal.Category.WRONG_WORD),
                RecitationJournal.Event.manual("populated-archive","populated-session-b","MANUAL",now.minus(java.time.Duration.ofDays(40)),b,RecitationJournal.Category.OMITTED_WORD),
                RecitationJournal.Event.voice("populated-pending","populated-session-c","ACTIVE_REVIEW",now,b,RecitationJournal.Category.OMITTED_WORD,true,false))));
            int acquired=new HifzPrefs(context).acquiredLineCountV6();
            HaafidhActivity.DisplayProfile[] profiles={HaafidhActivity.DisplayProfile.BOOX,
                HaafidhActivity.DisplayProfile.SMARTPHONE,HaafidhActivity.DisplayProfile.TABLET};
            for(int l=0;l<3;l++){
                assertTrue(HaafidhActivity.setLanguage(context,l));
                assertTrue(HaafidhActivity.setDisplayProfile(context,profiles[l]));
                try(ActivityScenario<FragilityHistoryActivity> scenario=ActivityScenario.launch(
                    new Intent(context,FragilityHistoryActivity.class))){
                    scenario.onActivity(activity->{
                        assertEquals(1,field(activity,"tab"));
                        assertEquals(true,field(activity,"pendingOnly"));
                        View retained=control(activity.getWindow().getDecorView(),activity.getString(R.string.fr_history_retained_count,2));
                        assertNotNull(retained);assertTrue(retained.performClick());
                        assertEquals(false,field(activity,"pendingOnly"));
                        assertNull(field(activity,"filter"));
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-filled-errors-"+l+".png");
                    scenario.onActivity(activity->{
                        View pages=control(activity.getWindow().getDecorView(),activity.getString(R.string.fr_history_pages));
                        assertNotNull(pages);assertTrue(pages.performClick());
                        FragilityHistory history=(FragilityHistory)field(activity,"history");
                        assertEquals(java.util.Collections.singleton(17),history.recentPages.keySet());
                        assertEquals(2,history.retained.size());
                        assertEquals(1,((List<?>)field(activity,"previews")).size());
                    });
                    awaitFragilityPreviews(scenario,1);
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-filled-recent-"+l+".png");
                    scenario.onActivity(activity->{
                        View archive=control(activity.getWindow().getDecorView(),activity.getString(R.string.fr_history_archive));
                        assertNotNull(archive);assertTrue(archive.performClick());
                        assertEquals(true,field(activity,"archive"));
                        assertEquals(2,((List<?>)field(activity,"previews")).size());
                    });
                    awaitFragilityPreviews(scenario,2);
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-filled-archive-"+l+".png");
                    scenario.onActivity(activity->{
                        View evolution=control(activity.getWindow().getDecorView(),activity.getString(R.string.fr_history_evolution));
                        assertNotNull(evolution);assertTrue(evolution.performClick());
                        assertEquals(false,field(activity,"diagnosticExpanded"));
                        assertEquals(1,((FragilityHistory)field(activity,"history")).events);
                        View ninety=control(activity.getWindow().getDecorView(),activity.getString(R.string.fr_history_days,90));
                        assertNotNull(ninety);assertTrue(ninety.performClick());
                        assertEquals(2,((FragilityHistory)field(activity,"history")).events);
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("fragility-filled-evolution-"+l+".png");
                    scenario.onActivity(activity->{
                        View diagnostic=control(activity.getWindow().getDecorView(),activity.getString(R.string.fr_history_diagnostic));
                        assertNotNull(diagnostic);assertTrue(diagnostic.performClick());
                        assertEquals(true,field(activity,"diagnosticExpanded"));
                    });
                }
                assertEquals(acquired,new HifzPrefs(context).acquiredLineCountV6());
                assertEquals(3,journal.events().size());
                assertEquals(1,FragilityHistory.pending(journal.snapshot(java.time.Instant.now())).size());
            }
        }finally{HifzBackup.restore(context,original);HaafidhActivity.setLanguage(context,language);HaafidhActivity.setDisplayProfile(context,oldProfile);}
    }

    @Test public void jokerVoiceJournalBackupAndNineProfileLocaleCombinations()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        int originalLanguage=HaafidhActivity.languageIndex(context);
        HaafidhActivity.DisplayProfile originalProfile=HaafidhActivity.displayProfile(context);
        SharedPreferences raw=context.getSharedPreferences("quran_hifz_preview_v1",0);
        LocalDate day=LocalDate.of(2026,12,8);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.MORNING;
        java.time.Instant now=day.atTime(6,0).toInstant(java.time.ZoneOffset.UTC);
        try{
            HifzClock.setClockForTests(java.time.Clock.fixed(now,java.time.ZoneOffset.UTC));
            assertTrue(raw.edit().clear().commit());
            assertTrue(context.getSharedPreferences("quran_hifz_dashboard_ledger_v1",0).edit().clear().commit());
            HifzPrefs prefs=new HifzPrefs(context);
            GeometryRepository geo=GeometryRepository.get(context);
            VerseRef first=new VerseRef(2,1);
            assertTrue(prefs.setV6AcquiredRanges(Collections.singletonList(
                new VerseRange(first,new VerseRef(2,74))),geo));
            prefs.setActiveMurajaahCursor(first);
            assertTrue(prefs.reserveJoker(day));
            assertTrue("Midweek activation covers the preceding Monday",prefs.isJoker(day.minusDays(1)));
            assertFalse("Sunday is not Joker",prefs.isJoker(JokerCalendar.monday(day).plusDays(6)));
            assertTrue(prefs.isJoker(day));
            ActiveReviewSlots slots=prefs.activeReviewSlots();
            int page=geo.pageForVerse(first);
            assertTrue(slots.checkpoint(day,slot,first,first,page,30_000L,true,40));
            WordGeometryRepository.WordBox box=WordGeometryRepository.shared(context).wordsForPage(page).get(0);
            RecitationJournal.Word word=new RecitationJournal.Word(page,box.surah,box.ayah,box.word);
            RecitationJournalStore journal=new RecitationJournalStore(context);
            RecitationJournal.Event signal=RecitationJournal.Event.voice("stress-signal","stress-take",
                "ACTIVE_REVIEW",now,word,RecitationJournal.Category.WRONG_WORD,true,false);
            assertTrue(journal.append(Collections.singletonList(signal)));
            assertTrue(journal.append(Collections.singletonList(signal)));
            int acquired=prefs.acquiredLineCountV6();
            String joker=prefs.jokerCalendar().encode();
            stressLocalVoiceTakeInterruption(context);
            JSONObject backup=HifzBackup.export(context);
            for(int i=0;i<2;i++){
                HifzBackup.restore(context,backup);
                assertEquals(1,journal.events().size());
                assertEquals(1,journal.snapshot(now).unverified);
                assertTrue(journal.snapshot(now).assistance.isEmpty());
            }
            HaafidhActivity.DisplayProfile[] profiles={HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.DisplayProfile.BOOX,HaafidhActivity.DisplayProfile.TABLET};
            String[] tags={"fr","en","wo"};
            for(HaafidhActivity.DisplayProfile profile:profiles){
                assertTrue(HaafidhActivity.setDisplayProfile(context,profile));
                for(int language=0;language<tags.length;language++){
                    final String tag=tags[language];
                    assertTrue(HaafidhActivity.setLanguage(context,language));
                    try(ActivityScenario<HifzSessionActivity> activity=ActivityScenario.launch(
                        new Intent(context,HifzSessionActivity.class).putExtra(HifzSessionActivity.EXTRA_MODE,slot.mode))){
                        HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Cross-feature Joker review");
                        activity.onActivity(a->{
                            assertEquals(tag,a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                            assertEquals(profile,HaafidhActivity.appliedDisplayProfile(a));
                            assertTrue("No automatic microphone",field(a,"voiceController")==null||!((ActiveVoiceController)field(a,"voiceController")).busy());
                            View aid=(View)field(a,"voiceAidButton");
                            assertTrue(aid.performClick());
                            assertTrue((Boolean)field(a,"voiceAidEnabled"));
                            assertTrue(aid.performClick());
                            assertFalse((Boolean)field(a,"voiceAidEnabled"));
                        });
                        activity.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
                        activity.recreate();
                        activity.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
                        HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(activity,"mushaf","Cross-feature restored review");
                        activity.onActivity(a->assertTrue("No microphone restart after recreation",field(a,"voiceController")==null||!((ActiveVoiceController)field(a,"voiceController")).busy()));
                    }
                    assertEquals(acquired,prefs.acquiredLineCountV6());
                    assertEquals(first,prefs.activeMurajaahCursor());
                    assertEquals(joker,prefs.jokerCalendar().encode());
                    assertEquals(30_000L,slots.draft(day,slot).elapsedMs);
                    assertTrue(slots.draft(day,slot).paused);
                    assertTrue(slots.receipts().isEmpty());
                    assertEquals(1,journal.events().size());
                    assertTrue(journal.snapshot(now).categories.isEmpty());
                    assertTrue(journal.snapshot(now).assistance.isEmpty());
                }
            }
        }finally{
            HifzClock.resetClockForTests();
            HifzBackup.restore(context,original);
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
            assertTrue(HaafidhActivity.setDisplayProfile(context,originalProfile));
        }
    }

    private static void collectVisibleButtons(View v,java.util.List<android.widget.Button> out){
        if(v.getVisibility()!=View.VISIBLE)return;
        if(v instanceof android.widget.Button)out.add((android.widget.Button)v);
        else if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)collectVisibleButtons(group.getChildAt(i),out);
        }
    }

    private static int kForProfile(HaafidhActivity.DisplayProfile[] values,HaafidhActivity.DisplayProfile selected){
        for(int k=0;k<values.length;k++)if(values[k]==selected)return k;
        throw new AssertionError("Unexpected applied profile "+selected);
    }

    private static void awaitReaderCommandLayout(ActivityScenario<StudyReaderActivity> scenario){
        // Do not wait for the overlap assertion to become true: that could hide
        // a persistent layout defect. Wait only for the requested layout pass.
        for(int attempt=0;attempt<30;attempt++){
            java.util.concurrent.atomic.AtomicBoolean settled=new java.util.concurrent.atomic.AtomicBoolean();
            scenario.onActivity(a->{
                View mushaf=(View)field(a,"mushaf");
                View strip=(View)field(a,"readerActionStrip");
                View root=a.getWindow().getDecorView();
                settled.set(strip.isShown()&&strip.isLaidOut()&&mushaf.isLaidOut()
                    &&!root.isLayoutRequested()&&!strip.isLayoutRequested()&&!mushaf.isLayoutRequested()
                    &&strip.getHeight()>0&&mushaf.getHeight()>0);
            });
            if(settled.get())return;
            android.os.SystemClock.sleep(50);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        }
        fail("Reader layout did not settle after waking controls");
    }

    private static void assertReaderCommandsReachable(StudyReaderActivity a,android.graphics.Rect page){
        android.widget.HorizontalScrollView strip=(android.widget.HorizontalScrollView)field(a,"readerActionStrip");
        ViewGroup row=(ViewGroup)field(a,"readerActions");
        assertTrue("Reader command strip must be visible after explicit wake",strip.isShown());
        assertEquals(android.widget.LinearLayout.HORIZONTAL,((android.widget.LinearLayout)row).getOrientation());
        assertTrue(strip.isHorizontalScrollBarEnabled());
        assertFalse(strip.isScrollbarFadingEnabled());
        android.graphics.Rect bounds=new android.graphics.Rect();
        assertTrue(strip.getGlobalVisibleRect(bounds));
        assertTrue("Command bar overlaps Quran page",bounds.top>=page.bottom);
        int target=Ui.dp(a,48),oldScroll=strip.getScrollX(),lastRight=Integer.MIN_VALUE;
        try{
            strip.scrollTo(0,0);
            if(row.getWidth()>strip.getWidth())assertTrue("Hidden actions must remain scrollable",strip.canScrollHorizontally(1));
            for(int j=0;j<row.getChildCount();j++){
                View button=row.getChildAt(j);
                if(!(button instanceof android.widget.Button)||button.getVisibility()!=View.VISIBLE)continue;
                assertTrue("Clipped or undersized command",button.getWidth()>=target&&button.getHeight()>=target);
                assertNotNull("Missing accessible command name",button.getContentDescription());
                assertFalse(button.getContentDescription().toString().trim().isEmpty());
                assertTrue("Unexpected permanent text on pictogram",((android.widget.Button)button).getText().length()==0);
                assertTrue("Overlapping icon targets",button.getLeft()>=lastRight);
                lastRight=button.getRight();
                strip.scrollTo(Math.max(0,button.getRight()-strip.getWidth()),0);
                android.graphics.Rect actual=new android.graphics.Rect();
                assertTrue("Off-screen command unreachable",button.getGlobalVisibleRect(actual));
                assertTrue("Command remains horizontally clipped after scroll",actual.width()>=target-1);
            }
        }finally{strip.scrollTo(oldScroll,0);}
    }
}

package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.res.Configuration;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Locale;
import java.time.DayOfWeek;
import java.time.LocalDate;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HaafidhLanguagePersistenceInstrumentedTest {
    @Test public void newUserRetainsDraftThroughRecreationAndOnlyDeclaresAcquisOnConfirm() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        new HifzPrefs(context);
        JSONObject original = HifzBackup.export(context);
        int originalLanguage = HaafidhActivity.languageIndex(context);
        try {
            assertTrue(context.getSharedPreferences("quran_hifz_preview_v1",Context.MODE_PRIVATE).edit().clear().commit());
            assertTrue(HaafidhActivity.setLanguage(context,0));
            try (ActivityScenario<MainActivity> user = ActivityScenario.launch(MainActivity.class)) {
                user.onActivity(activity -> {
                    var prefs = new HifzPrefs(activity);
                    assertTrue(prefs.universalSetupPending());
                    assertTrue(prefs.itqanRanges().isEmpty());
                    assertTrue(activity.findViewById(R.id.setup_next).performClick());
                    EditText declared=activity.findViewById(R.id.setup_declared);
                    android.view.ViewGroup panel=(android.view.ViewGroup)declared.getParent();
                    assertTrue(panel.getChildAt(panel.indexOfChild(declared)+1).performClick());
                    android.app.AlertDialog picker=(android.app.AlertDialog)HifzAndMapRuntimeSmokeInstrumentedTest.reflect(activity,"setupRangePicker");
                    picker.<android.widget.NumberPicker>findViewById(R.id.setup_range_last_ayah).setValue(7);
                    assertTrue(picker.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick());
                    assertEquals("1:1-1:7",declared.getText().toString());
                    assertTrue(activity.findViewById(R.id.setup_next).performClick());
                    activity.<EditText>findViewById(R.id.setup_learning).setText("114:1-114:6");
                    assertTrue(prefs.itqanRanges().isEmpty());
                });
                assertTrue(HaafidhActivity.setLanguage(context,1));
                user.recreate();
                user.onActivity(activity -> {
                    assertEquals("en",activity.getResources().getConfiguration().getLocales().get(0).getLanguage());
                    assertEquals("114:1-114:6",activity.<EditText>findViewById(R.id.setup_learning).getText().toString());
                    assertEquals("1:1-1:7",activity.<EditText>findViewById(R.id.setup_declared).getText().toString());
                    for (int step = 0; step < 2; step++)
                        assertTrue(activity.findViewById(R.id.setup_next).performClick());
                    activity.<android.widget.Spinner>findViewById(R.id.setup_volume).setSelection(1);
                    assertTrue(activity.findViewById(R.id.setup_next).performClick());
                    assertTrue(activity.findViewById(R.id.setup_confirm).isShown());
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("setup-summary-en.png");
                user.onActivity(activity -> assertTrue(activity.findViewById(R.id.setup_confirm).performClick()));
                var prefs = new HifzPrefs(context);
                assertFalse(prefs.universalSetupPending());
                assertEquals(2,prefs.learningLinesPerSession());
                assertEquals(1,prefs.itqanRanges().size());
                assertEquals(1,prefs.configuredUniversalLearningRanges().size());
                assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
                assertTrue(prefs.progressionSnapshotV6().learned.isEmpty());
            }
        } finally {
            HifzBackup.restore(context,original);
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
        }
    }

    @Test public void roundTripsAllLanguagePairsAndKeepsAllBackupStores() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        int originalLanguage = HaafidhActivity.languageIndex(context);
        JSONObject before = HifzBackup.export(context);
        before.remove("exportedAtEpochMs");
        int[] cycle = {0, 1, 2, 0, 2, 1};
        String[] tags = {"fr", "en", "wo"};
        String[] labels = {"Masquer la page", "Hide the page", "Nëbb xët wi"};
        String[] speedUnits = {"s/ligne", "s/line", "s/rëdd"};
        String[] diagnosticVersions = {"Version : 2.0.0 (63)", "Version: 2.0.0 (63)", "Sumb: 2.0.0 (63)"};
        String[] days = {
            "Lundi Mardi Mercredi Jeudi Vendredi Samedi Dimanche",
            "Monday Tuesday Wednesday Thursday Friday Saturday Sunday",
            "Altine Talaata Àllarba Alxames Àjjuma Gaawu Dibéer"
        };
        String[] months = {
            "janvier février mars avril mai juin juillet août septembre octobre novembre décembre",
            "January February March April May June July August September October November December",
            "Saŋwiyee Féewaryee Màrs Awril Me Suweŋ Sulet Ut Sàttumbar Oktoobar Nowàmbar Desàmbar"
        };
        try {
            for (int i = 0; i < 120; i++) {
                int language = cycle[i % cycle.length];
                assertTrue(HaafidhActivity.setLanguage(context, language));
                assertEquals(language, HaafidhActivity.languageIndex(context));
                Configuration config = new Configuration(context.getResources().getConfiguration());
                config.setLocale(Locale.forLanguageTag(tags[language]));
                Context display = context.createConfigurationContext(config);
                assertEquals(labels[language], display.getString(R.string.fragility_hide));
                assertEquals(diagnosticVersions[language], display.getString(R.string.diagnostic_version,"2.0.0",63));
                HifzSpeedStore speed = new HifzSpeedStore(display);
                assertTrue(speed.consolidationSummary().contains(" " + speedUnits[language] + " · "));
                assertTrue(speed.maintenanceSummary().contains(" " + speedUnits[language] + " · "));
                String[] remaining = {"17 lignes à apprendre","17 lines left to learn","17 rëdd yu war a mokkal"};
                assertEquals(remaining[language],display.getString(R.string.settings_lines_remaining,17));
                String positions=display.getString(R.string.settings_live_positions,"49:1","114:6");
                assertTrue(positions.contains("49:1"));
                assertTrue(positions.contains("114:6"));
                String[] expectedDays = days[language].split(" ");
                for (DayOfWeek day : DayOfWeek.values())
                    assertEquals(expectedDays[day.getValue()-1], CalendarText.weekday(display,day,false));
                String[] expectedMonths = months[language].split(" ");
                for (int month = 1; month <= 12; month++)
                    assertEquals("1 "+expectedMonths[month-1]+" 2028", CalendarText.date(display,LocalDate.of(2028,month,1)));
                LocalDate leapDay = LocalDate.of(2028,2,29);
                assertEquals(expectedDays[leapDay.getDayOfWeek().getValue()-1]+" 29 "+expectedMonths[1]+" 2028",
                    CalendarText.dateWithWeekday(display,leapDay,true));
                assertEquals(6,display.getResources().getStringArray(R.array.setup_weekdays).length);
                assertEquals(7,display.getResources().getStringArray(R.array.calendar_weekdays_short).length);
                JSONObject after = HifzBackup.export(context);
                after.remove("exportedAtEpochMs");
                assertEquals("Hifz backup changed while switching language", before.toString(), after.toString());
            }
        } finally {
            assertTrue(HaafidhActivity.setLanguage(context, originalLanguage));
        }
    }

    @Test public void settingsDiagnosticShowsInstalledVersionInEachLanguage() throws Exception {
        var instrumentation=InstrumentationRegistry.getInstrumentation();
        Context context=instrumentation.getTargetContext();
        new HifzPrefs(context);
        JSONObject original=HifzBackup.export(context);
        int originalLanguage=HaafidhActivity.languageIndex(context);
        String[] tags={"fr","en","wo"};
        try {
            assertTrue(context.getSharedPreferences("quran_hifz_preview_v1",Context.MODE_PRIVATE)
                .edit().clear().commit());
            for (int language=0;language<tags.length;language++){
                assertTrue(HaafidhActivity.setLanguage(context,language));
                final int localeIndex=language;
                try (ActivityScenario<SettingsActivity> corpus=ActivityScenario.launch(SettingsActivity.class)){
                    corpus.onActivity(activity -> {
                        clickSettingsRow(activity,R.string.settings_corpus);
                        assertVisibleCorpusLabel(activity, new String[]{"Passages à mémoriser","Passages to memorize","Pàcc yi ngay mokkal"}[localeIndex]);
                        assertVisibleCorpusLabel(activity, new String[]{"Passages à consolider","Passages to consolidate","Pàcc yi ngay dëgëral"}[localeIndex]);
                        assertVisibleCorpusLabel(activity, new String[]{
                            "Passage à consolider", "Passage to consolidate", "Pàcc bu ngay dëgëral"
                        }[localeIndex]);
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("corpus-"+tags[language]+".png");
                }
                try (ActivityScenario<SettingsActivity> settings=ActivityScenario.launch(SettingsActivity.class)){
                    settings.onActivity(activity -> {
                        clickSettingsRow(activity,R.string.settings_advanced);
                        HifzPrefs prefs=new HifzPrefs(activity);
                        GeometryRepository geometry=(GeometryRepository)
                            HifzAndMapRuntimeSmokeInstrumentedTest.reflect(activity,"geometry");
                        android.widget.TextView summary=(android.widget.TextView)
                            HifzAndMapRuntimeSmokeInstrumentedTest.reflect(activity,"effectiveCorpusStatus");
                        assertTrue(summary.isShown());
                        java.util.List<com.quransafeguard.hifz.core.VerseRange> learning=
                            SettingsActivity.remainingLearningRanges(prefs,geometry);
                        java.util.List<com.quransafeguard.hifz.core.VerseRange> pending=
                            prefs.unconsolidatedPromotedRanges();
                        String first=learning.isEmpty()?activity.getString(R.string.setup_none):
                            summarizeRanges(learning);
                        String second=pending.isEmpty()?activity.getString(R.string.setup_none):
                            summarizeRanges(pending);
                        assertEquals(activity.getString(R.string.settings_work_corpus,first,second),
                            summary.getText().toString());
                        assertEquals(prefs.sabqiLinesRemaining(geometry)==0,learning.isEmpty());
                        if(!prefs.universalProfile() && !learning.isEmpty())
                            assertEquals(prefs.sabqiEnd(),learning.get(learning.size()-1).getEndInclusive());
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("settings-"+tags[language]+".png");
                    settings.onActivity(activity -> clickSettingsRow(activity,R.string.settings_diagnostic));
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("diagnostic-"+tags[language]+".png");
                    var nodes=instrumentation.getUiAutomation().getRootInActiveWindow();
                    assertNotNull("Diagnostic window unavailable",nodes);
                    Context display=HaafidhActivity.localizedContext(context,language);
                    String installedVersion=display.getString(R.string.diagnostic_version,
                        BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE);
                    assertFalse("Installed version missing in "+tags[language],
                        nodes.findAccessibilityNodeInfosByText(installedVersion).isEmpty());
                }
            }
        } finally {
            HifzBackup.restore(context,original);
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
        }
    }

    private static void assertVisibleCorpusLabel(SettingsActivity activity, String expected) {
        var matches=new java.util.ArrayList<android.view.View>();
        activity.getWindow().getDecorView().findViewsWithText(matches, expected,
            android.view.View.FIND_VIEWS_WITH_TEXT);
        assertTrue("Missing corpus label: "+expected, matches.stream().anyMatch(view ->
            view.isShown() && view instanceof android.widget.TextView
                && expected.contentEquals(((android.widget.TextView)view).getText())));
    }

    private static String summarizeRanges(java.util.List<com.quransafeguard.hifz.core.VerseRange> ranges) {
        java.util.List<String> labels=new java.util.ArrayList<>();
        for(var range:ranges) labels.add(QuranSurahNames.range(range.getStart(),range.getEndInclusive()));
        return android.text.TextUtils.join("  ·  ",labels);
    }

    private static void clickSettingsRow(SettingsActivity activity,int label) {
        String text=activity.getString(label);
        var matches=new java.util.ArrayList<android.view.View>();
        activity.getWindow().getDecorView().findViewsWithText(matches,text,
            android.view.View.FIND_VIEWS_WITH_TEXT);
        for (var match:matches){
            if (match instanceof android.widget.TextView
                    && text.contentEquals(((android.widget.TextView)match).getText())
                    && match.getParent() instanceof android.view.View
                    && match.getParent().getParent() instanceof android.view.View) {
                var row=(android.view.View)match.getParent().getParent();
                if (row.isClickable() && row.performClick()) return;
            }
        }
        fail("Settings row missing: "+text);
    }

    @Test public void freeMemoryKeepsCounterMaskAndSelectionThroughAllLanguagePairs() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        new HifzPrefs(context);
        JSONObject original = HifzBackup.export(context);
        int originalLanguage = HaafidhActivity.languageIndex(context);
        android.content.SharedPreferences free = context.getSharedPreferences("free_mem_preview",Context.MODE_PRIVATE);
        try {
            assertTrue(free.edit().putInt("page",1).putInt("count",12).putInt("mask",50)
                .putString("start","1:1").putString("end","1:7").commit());
            assertTrue(HaafidhActivity.setLanguage(context,0));
            try (ActivityScenario<FreeMemActivity> scenario = ActivityScenario.launch(FreeMemActivity.class)) {
                JSONObject before = HifzBackup.export(context);
                before.remove("exportedAtEpochMs");
                int[] cycle = {0,1,2,0,2,1,0};
                String[] tags = {"fr","en","wo"};
                String[] labels = {"Répétitions","Repetitions","Baamtu"};
                for (int language : cycle) {
                    assertTrue(HaafidhActivity.setLanguage(context,language));
                    scenario.recreate();
                    scenario.onActivity(activity -> {
                        assertEquals(tags[language],activity.getResources().getConfiguration().getLocales().get(0).getLanguage());
                        android.widget.TextView counter = (android.widget.TextView)
                            HifzAndMapRuntimeSmokeInstrumentedTest.reflect(activity,"counter");
                        assertEquals("12",counter.getText().toString());
                        assertEquals(labels[language],counter.getContentDescription().toString());
                        android.widget.TextView selection = (android.widget.TextView)
                            HifzAndMapRuntimeSmokeInstrumentedTest.reflect(activity,"selection");
                        assertEquals(activity.getString(R.string.free_mem_selection,
                            QuranSurahNames.range(GeometryRepository.parseVerse("1:1"),GeometryRepository.parseVerse("1:7")),50),
                            selection.getText().toString());
                        assertEquals(1,free.getInt("page",-1));
                        assertEquals(12,free.getInt("count",-1));
                        assertEquals(50,free.getInt("mask",-1));
                        assertEquals("1:1",free.getString("start",""));
                        assertEquals("1:7",free.getString("end",""));
                    });
                    JSONObject after = HifzBackup.export(context);
                    after.remove("exportedAtEpochMs");
                    assertEquals("Free memory language recreation changed Hifz data",before.toString(),after.toString());
                }
            }
        } finally {
            HifzBackup.restore(context,original);
            assertTrue(HaafidhActivity.setLanguage(context,originalLanguage));
        }
    }
}

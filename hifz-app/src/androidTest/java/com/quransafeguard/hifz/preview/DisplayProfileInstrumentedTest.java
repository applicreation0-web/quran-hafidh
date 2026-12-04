package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class DisplayProfileInstrumentedTest {
    @Test public void localizedPickerPersistsProfileWithoutChangingHifz() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String argument = InstrumentationRegistry.getArguments().getString("displayMatrixProfile");
        HaafidhActivity.DisplayProfile profile = argument != null
            ? HaafidhActivity.DisplayProfile.valueOf(argument)
            : Ui.windowWidthDp(context) < 600 ? HaafidhActivity.DisplayProfile.SMARTPHONE
                : HaafidhActivity.DisplayProfile.TABLET;
        SharedPreferences preferences = context.getSharedPreferences("haafidh_display", Context.MODE_PRIVATE);
        String previousLanguage = preferences.getString("language", null);
        String previousProfile = preferences.getString("display_profile", null);
        try {
            assertTrue(preferences.edit().remove("display_profile").commit());
            assertEquals(HaafidhActivity.DisplayProfile.AUTOMATIC, HaafidhActivity.displayProfile(context));
            HaafidhActivity.DisplayProfile detected = HaafidhActivity.appliedDisplayProfile(context);
            assertTrue(detected != HaafidhActivity.DisplayProfile.AUTOMATIC);
            assertTrue(HaafidhActivity.setDisplayProfile(context, HaafidhActivity.DisplayProfile.AUTOMATIC));
            assertEquals(detected, HaafidhActivity.appliedDisplayProfile(context));
            Configuration landscapeWindow = new Configuration(context.getResources().getConfiguration());
            landscapeWindow.smallestScreenWidthDp = 393;
            landscapeWindow.screenWidthDp = 820;
            landscapeWindow.screenHeightDp = 393;
            Context resized = context.createConfigurationContext(landscapeWindow);
            assertEquals(820, Ui.windowWidthDp(resized));
            HaafidhActivity.DisplayProfile resizedProfile = HaafidhActivity.appliedDisplayProfile(resized);
            if (Build.VERSION.SDK_INT >= 30 || detected == HaafidhActivity.DisplayProfile.BOOX) {
                assertEquals("A window configuration override must not change the device profile",
                    detected, resizedProfile);
            } else {
                assertEquals("Older Android uses smallest width when maximum window metrics are unavailable",
                    HaafidhActivity.DisplayProfile.SMARTPHONE, resizedProfile);
            }
            assertEquals(HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.detectDisplayProfile(393, "Google", "Pixel"));
            assertEquals(HaafidhActivity.DisplayProfile.BOOX,
                HaafidhActivity.detectDisplayProfile(393, "unknown", "Onyx International"));
            try (ActivityScenario<SettingsActivity> automatic = ActivityScenario.launch(SettingsActivity.class)) {
                automatic.onActivity(activity -> {
                    TextView display = text(activity.findViewById(android.R.id.content),
                        activity.getString(R.string.settings_display));
                    assertNotNull(display);
                    assertTrue(clickableAncestor(display).performClick());
                    assertNotNull(text(activity.findViewById(android.R.id.content),
                        activity.getString(R.string.display_automatic_applied,
                            activity.getString(HaafidhActivity.appliedDisplayProfile(activity).label))));
                });
            }
            for (int language = 0; language < 3; language++) {
                String tag = new String[]{"fr", "en", "wo"}[language];
                assertTrue(HaafidhActivity.setLanguage(context, language));
                try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
                    String backupBefore = stableBackup(context);
                    scenario.onActivity(activity -> {
                        assertLocale(activity, tag);
                        AlertDialog chooser = activity.chooseDisplayProfile(selected ->
                            assertEquals(profile, selected));
                        ListView list = chooser.getListView();
                        for (HaafidhActivity.DisplayProfile option : HaafidhActivity.DisplayProfile.values()) {
                            assertEquals(activity.getString(option.label),
                                list.getAdapter().getItem(option.ordinal()).toString());
                        }
                        assertTrue(list.performItemClick(list.getChildAt(profile.ordinal()),
                            profile.ordinal(), list.getAdapter().getItemId(profile.ordinal())));
                        assertEquals(profile, HaafidhActivity.displayProfile(activity));
                    });
                    scenario.recreate();
                    scenario.onActivity(activity -> {
                        assertLocale(activity, tag);
                        verifyPolicy(activity, profile, argument != null);
                        View root = activity.findViewById(android.R.id.content);
                        TextView display = text(root, activity.getString(R.string.settings_display));
                        assertNotNull(display);
                        assertTrue(clickableAncestor(display).performClick());
                        TextView selected = text(activity.findViewById(android.R.id.content),
                            activity.getString(profile.label));
                        assertNotNull("The active profile must be visible in Settings", selected);
                    });
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("display-profile-" + tag + ".png");
                    assertEquals(backupBefore, stableBackup(context));
                }
            }
        } finally {
            SharedPreferences.Editor restore = preferences.edit();
            if (previousLanguage == null) restore.remove("language");
            else restore.putString("language", previousLanguage);
            if (previousProfile == null) restore.remove("display_profile");
            else restore.putString("display_profile", previousProfile);
            assertTrue(restore.commit());
        }
    }

    @Test public void readerConsultationKeepsItsActionsAfterRotation() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        Assume.assumeTrue(Ui.windowShortSideDp(context) < 600);
        SharedPreferences reading = context.getSharedPreferences("hifz_tafsir_reading", Context.MODE_PRIVATE);
        String priorTab = reading.getString("consultation_tab", null);
        String priorSource = reading.getString("translation_source", null);
        assertTrue(reading.edit().putString("consultation_tab", "TRANSLATION")
            .putString("translation_source", ReadingSource.CHIADMI.id).commit());
        UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        Intent intent = new Intent(context, StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE, "1:1");
        try {
            assertTrue(automation.setRotation(UiAutomation.ROTATION_FREEZE_0));
            try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(intent)) {
                await(scenario, activity -> verseUnchanged(activity, "selected")
                    && activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT);
                scenario.onActivity(activity -> assertTrue(
                    ((View) field(activity, "tafsirButton")).performClick()));
                await(scenario, DisplayProfileInstrumentedTest::visibleConsultationActions);
                assertTrue(automation.setRotation(UiAutomation.ROTATION_FREEZE_90));
                await(scenario, activity -> activity.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE && visibleConsultationActions(activity));
                try {
                    await(scenario, DisplayProfileInstrumentedTest::visibleMissingTranslationMessage);
                } finally {
                    HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("consultation-landscape.png");
                }
                assertTrue(automation.setRotation(UiAutomation.ROTATION_FREEZE_0));
                await(scenario, activity -> activity.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_PORTRAIT && visibleConsultationActions(activity));
            }
        } finally {
            automation.setRotation(UiAutomation.ROTATION_FREEZE_0);
            automation.setRotation(UiAutomation.ROTATION_UNFREEZE);
            SharedPreferences.Editor restore = reading.edit();
            if (priorTab == null) restore.remove("consultation_tab");
            else restore.putString("consultation_tab", priorTab);
            if (priorSource == null) restore.remove("translation_source");
            else restore.putString("translation_source", priorSource);
            assertTrue(restore.commit());
        }
    }

    private static boolean visibleConsultationActions(StudyReaderActivity activity) {
        View host = (View) field(activity, "bottomTafsir");
        View pane = (View) field(activity, "readerPane");
        if (host == null || !host.isShown() || host.getHeight() <= 0
                || host.getHeight() > Math.round(pane.getHeight() * .65f) + 1
                || !verseUnchanged(activity, "selected") || !verseUnchanged(activity, "consultationVerse"))
            return false;
        TextView tab = text(host, activity.getString(R.string.reading_translations));
        View close = described(host, activity.getString(R.string.reading_close));
        return fullyVisible(tab) && fullyVisible(close);
    }

    private static boolean verseUnchanged(StudyReaderActivity activity, String name) {
        return "1:1".equals(String.valueOf(field(activity, name)));
    }

    private static boolean visibleMissingTranslationMessage(StudyReaderActivity activity) {
        View host = (View) field(activity, "bottomTafsir");
        TextView message = text(host, activity.getString(R.string.reading_missing));
        Rect visible = new Rect();
        return message != null && message.getGlobalVisibleRect(visible)
            && visible.height() >= message.getLineHeight();
    }

    private static boolean fullyVisible(View view) {
        Rect visible = new Rect();
        return view != null && view.getHeight() > 0 && view.getGlobalVisibleRect(visible)
            && visible.height() >= view.getHeight() - 1;
    }

    private static View described(View root, String expected) {
        if (expected.equals(root.getContentDescription())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = described(group.getChildAt(i), expected);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Object field(StudyReaderActivity activity, String name) {
        try {
            java.lang.reflect.Field field = StudyReaderActivity.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(activity);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void await(ActivityScenario<StudyReaderActivity> scenario, Predicate<StudyReaderActivity> condition)
            throws InterruptedException {
        long until = SystemClock.uptimeMillis() + 20000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            scenario.onActivity(activity -> ready.set(condition.test(activity)));
            if (ready.get()) return;
            Thread.sleep(100);
        } while (SystemClock.uptimeMillis() < until);
        assertTrue("Reader selection, panel resize and visible actions", ready.get());
    }

    private static void verifyPolicy(Context context, HaafidhActivity.DisplayProfile profile, boolean matrix) {
        assertEquals(profile, HaafidhActivity.displayProfile(context));
        assertEquals(profile == HaafidhActivity.DisplayProfile.BOOX,
            HaafidhActivity.isEinkDisplay(context));
        if (matrix) {
            int width = Ui.windowWidthDp(context);
            if (profile == HaafidhActivity.DisplayProfile.SMARTPHONE) assertTrue(width < 440);
            else assertTrue(width >= 600);
            assertEquals(profile != HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.displayFitsFixedOverview(context));
        }

        Configuration wideWindow = new Configuration(context.getResources().getConfiguration());
        wideWindow.screenWidthDp = 700;
        wideWindow.smallestScreenWidthDp = 700;
        ProgressGridView juz = new ProgressGridView(context.createConfigurationContext(wideWindow));
        juz.setPageWindow(1, 20);
        juz.measure(View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertEquals("The selected profile controls the Juz grid even on a wide screen",
            profile == HaafidhActivity.DisplayProfile.SMARTPHONE ? 560 : 300, juz.getMeasuredHeight());

        Configuration narrowWindow = new Configuration(context.getResources().getConfiguration());
        narrowWindow.screenWidthDp = 400;
        assertFalse(HaafidhActivity.displayUsesWideLayout(context.createConfigurationContext(narrowWindow), 600));
        Configuration shortWindow = new Configuration(context.getResources().getConfiguration());
        shortWindow.screenHeightDp = 480;
        assertFalse(HaafidhActivity.displayFitsFixedOverview(context.createConfigurationContext(shortWindow)));
        Configuration largeFont = new Configuration(context.getResources().getConfiguration());
        largeFont.fontScale = 2f;
        assertFalse(HaafidhActivity.displayFitsFixedOverview(context.createConfigurationContext(largeFont)));
    }

    private static void assertLocale(Context context, String tag) {
        assertEquals(tag, context.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    private static TextView text(View view, String expected) {
        if (view instanceof TextView && expected.contentEquals(((TextView) view).getText()))
            return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = text(group.getChildAt(i), expected);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static View clickableAncestor(View view) {
        while (!view.isClickable() && view.getParent() instanceof View)
            view = (View) view.getParent();
        return view;
    }

    private static String stableBackup(Context context) throws Exception {
        JSONObject backup = HifzBackup.export(context);
        backup.remove("exportedAtEpochMs");
        return backup.toString();
    }
}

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
import static org.junit.Assert.assertNull;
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
                        verifyReadingActionStrip(activity, profile);
                        View root = activity.findViewById(android.R.id.content);
                        TextView display = text(root, activity.getString(R.string.settings_display));
                        assertNotNull(display);
                        assertTrue(clickableAncestor(display).performClick());
                        String applied = activity.getString(profile.label);
                        String detectedLabel = activity.getString(detected.label);
                        TextView summary = text(activity.findViewById(android.R.id.content),
                            activity.getString(R.string.display_forced_applied_detected,
                                applied, detectedLabel));
                        assertNotNull("The applied and detected profiles must both be visible", summary);
                        assertNull("The profile summary must not be truncated", summary.getEllipsize());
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

    private static void verifyReadingActionStrip(Context context, HaafidhActivity.DisplayProfile profile) {
        android.widget.LinearLayout row = Ui.row(context);
        row.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout nested = Ui.row(context);
        row.addView(nested);
        int[] icons = {R.drawable.ic_ui_previous, R.drawable.ic_ui_hide_page,
            R.drawable.ic_ui_focus, R.drawable.ic_ui_play, R.drawable.ic_ui_validate,
            R.drawable.ic_hifz_catchup_clock, R.drawable.ic_ui_next};
        java.util.List<android.widget.Button> buttons = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger clicks = new java.util.concurrent.atomic.AtomicInteger();
        for (int i = 0; i < icons.length; i++) {
            android.widget.Button action = Ui.iconButton(context, icons[i], "test " + i,
                v -> clicks.incrementAndGet());
            (i < 4 ? nested : row).addView(action);
            buttons.add(action);
        }
        android.widget.HorizontalScrollView strip = Ui.readerActionStrip(context, row);
        int width = Ui.dp(context, 360);
        strip.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        strip.layout(0, 0, width, strip.getMeasuredHeight());
        int expectedWidth = Ui.dp(context, profile == HaafidhActivity.DisplayProfile.SMARTPHONE
            && Ui.windowShortSideDp(context) <= 360 ? 44 : 48);
        int center = -1;
        for (android.widget.Button action : buttons) {
            assertEquals(expectedWidth, action.getMeasuredWidth());
            assertEquals(Ui.dp(context,48), action.getMeasuredHeight());
            assertEquals(Ui.dp(context,24), action.getCompoundDrawables()[0].getBounds().width());
            assertEquals("", action.getText().toString());
            Rect bounds = new Rect();
            action.getDrawingRect(bounds);
            row.offsetDescendantRectToMyCoords(action,bounds);
            if (center == -1) center = bounds.centerY();
            assertEquals("All actions must share one horizontal centerline", center, bounds.centerY());
            assertTrue("Seven commands must fit a 360dp strip",bounds.left >= 0 && bounds.right <= width);
            assertTrue(action.performClick());
        }
        assertEquals(icons.length,clicks.get());
        int narrow = Ui.dp(context,280);
        strip.measure(View.MeasureSpec.makeMeasureSpec(narrow, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        strip.layout(0,0,narrow,strip.getMeasuredHeight());
        assertTrue("Overflow must remain reachable",strip.canScrollHorizontally(1));
    }

    /** Exercise every ordered pair of display profiles in each supported locale. */
    @Test public void all36LocalizedProfileTransitionsPreserveHifzBackup() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences preferences = context.getSharedPreferences("haafidh_display", Context.MODE_PRIVATE);
        String priorLanguage = preferences.getString("language", null);
        String priorProfile = preferences.getString("display_profile", null);
        int checked = 0;
        try {
            String[] tags = {"fr", "en", "wo"};
            for (int language = 0; language < tags.length; language++) {
                String tag = tags[language];
                assertTrue(HaafidhActivity.setLanguage(context, language));
                for (HaafidhActivity.DisplayProfile from : HaafidhActivity.DisplayProfile.values()) {
                    for (HaafidhActivity.DisplayProfile to : HaafidhActivity.DisplayProfile.values()) {
                        if (from == to) continue;
                        assertTrue(HaafidhActivity.setDisplayProfile(context, from));
                        String before = stableBackup(context);
                        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
                            scenario.onActivity(activity -> {
                                assertLocale(activity, tag);
                                assertEquals(from, HaafidhActivity.displayProfile(activity));
                                AlertDialog chooser = activity.chooseDisplayProfile(selected -> assertEquals(to, selected));
                                ListView list = chooser.getListView();
                                assertEquals(activity.getString(to.label), list.getAdapter().getItem(to.ordinal()).toString());
                                assertTrue(list.performItemClick(list.getChildAt(to.ordinal()),
                                    to.ordinal(), list.getAdapter().getItemId(to.ordinal())));
                                assertEquals(to, HaafidhActivity.displayProfile(activity));
                            });
                            scenario.recreate();
                            scenario.onActivity(activity -> {
                                assertLocale(activity, tag);
                                assertEquals(to, HaafidhActivity.displayProfile(activity));
                                if (to == HaafidhActivity.DisplayProfile.AUTOMATIC) {
                                    assertTrue(HaafidhActivity.appliedDisplayProfile(activity)
                                        != HaafidhActivity.DisplayProfile.AUTOMATIC);
                                } else {
                                    assertEquals(to, HaafidhActivity.appliedDisplayProfile(activity));
                                }
                            });
                            assertEquals(tag + " " + from + " -> " + to, before, stableBackup(context));
                        }
                        checked++;
                    }
                }
            }
            assertEquals(36, checked);
        } finally {
            SharedPreferences.Editor restore = preferences.edit();
            if (priorLanguage == null) restore.remove("language");
            else restore.putString("language", priorLanguage);
            if (priorProfile == null) restore.remove("display_profile");
            else restore.putString("display_profile", priorProfile);
            assertTrue(restore.commit());
        }
    }

    /** Render the real dual-rail view with physical QCF geometry and synthetic cursors.
     *  This is an isolated Android Canvas check, not evidence of a physical BOOX.
     */
    @Test public void capTimelineReservesBothLanesAtLargeFont() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        GeometryRepository geometry = GeometryRepository.get(context);
        java.time.LocalDate today = java.time.LocalDate.of(2026, 11, 14);
        com.quransafeguard.hifz.core.VerseRef learning =
            new com.quransafeguard.hifz.core.VerseRef(2, 125);
        com.quransafeguard.hifz.core.VerseRef mastery =
            new com.quransafeguard.hifz.core.VerseRef(53, 35);
        java.util.List<CapHifzForecast.Quarter> quarters = CapHifzForecast.quarters(
            geometry, today, geometry.firstLineIndex(learning),
            geometry.firstLineIndex(mastery), false,
            day -> WeeklyProgramPolicy.actionFor(day.getDayOfWeek(),
                HifzPrefs.WeeklyProgram.MANUAL_SEVEN, 3),
            true, true, java.util.List.of(), java.util.Set.of(), null, .9);
        java.lang.reflect.Field spacingField =
            CapHifzTimelineView.class.getDeclaredField("spacing");
        spacingField.setAccessible(true);
        for (String language : new String[]{"fr", "en", "wo"}) {
            for (float scale : new float[]{1.5f, 2f}) {
                for (int widthDp : new int[]{320, 390, 600, 800, 1024}) {
                    Configuration config = new Configuration(context.getResources().getConfiguration());
                    config.setLocale(java.util.Locale.forLanguageTag(language));
                    config.fontScale = scale;
                    config.screenWidthDp = widthDp;
                    Context sized = context.createConfigurationContext(config);
                    InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                        CapHifzTimelineView view = new CapHifzTimelineView(sized, geometry,
                            quarters, today, true, true, ignored -> {}, (sabqi, milestone) -> {},
                            today.getYear(), learning, mastery, false, null, 0, false);
                        int width = Ui.dp(sized, widthDp);
                        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                        int height = view.getMeasuredHeight();
                        assertTrue("Timeline must allocate real height", height > 0);
                        view.layout(0, 0, width, height);
                        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
                            width, height, android.graphics.Bitmap.Config.ARGB_8888);
                        try {
                            view.draw(new android.graphics.Canvas(bitmap));
                            TimelineSpacing spacing = (TimelineSpacing) spacingField.get(view);
                            assertNotNull(spacing);
                            float density = sized.getResources().getDisplayMetrics().density;
                            float minimum = (2 * spacing.height + 8f) * density;
                            assertTrue(language + " / " + scale + " / " + widthDp
                                + ": both lanes must fit", height + 1f >= minimum);
                        } catch (IllegalAccessException error) {
                            throw new AssertionError(error);
                        } finally {
                            bitmap.recycle();
                        }
                    });
                }
            }
        }
    }

    @Test public void readerConsultationKeepsItsActionsAfterRotation() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        Assume.assumeTrue(Ui.windowShortSideDp(context) < 600);
        SharedPreferences reading = context.getSharedPreferences("hifz_tafsir_reading", Context.MODE_PRIVATE);
        String priorSource = reading.getString("translation_source", null);
        assertTrue(reading.edit()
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
                    ((View) field(activity, "translationButton")).performClick()));
                await(scenario, DisplayProfileInstrumentedTest::visibleConsultationActions);
                scenario.onActivity(activity -> {
                    if (HaafidhActivity.appliedDisplayProfile(activity) == HaafidhActivity.DisplayProfile.SMARTPHONE
                            && Ui.windowHeightDp(activity) >= 600
                            && Ui.windowHeightDp(activity) > Ui.windowWidthDp(activity)) {
                        View host = (View) field(activity, "bottomTafsir");
                        View pane = (View) field(activity, "readerPane");
                        View mushaf = (View) field(activity, "mushafContainer");
                        float density = activity.getResources().getDisplayMetrics().density;
                        int maxPanel = Math.max(Math.round(180 * density), Math.round(pane.getHeight() * .30f));
                        assertTrue("Phone consultation must leave space for the Mushaf", host.getHeight() <= maxPanel + 1);
                        assertTrue("Mushaf must be larger than the commentary panel", mushaf.getHeight() > host.getHeight());
                    }
                });
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("consultation-portrait.png");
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
            if (priorSource == null) restore.remove("translation_source");
            else restore.putString("translation_source", priorSource);
            assertTrue(restore.commit());
        }
    }

    /** Profile changes must restore the consultation cursor, not just the selected Mushaf verse. */
    @Test public void readerRestoresTranslationCursorAcrossProfileChanges() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences display = context.getSharedPreferences("haafidh_display", Context.MODE_PRIVATE);
        SharedPreferences reading = context.getSharedPreferences("hifz_tafsir_reading", Context.MODE_PRIVATE);
        String priorProfile = display.getString("display_profile", null);
        String priorLanguage = display.getString("language", null);
        String priorSource = reading.getString("translation_source", null);
        SharedPreferences study = context.getSharedPreferences("hifz_study", Context.MODE_PRIVATE);
        boolean hadPage = study.contains("page");
        int priorPage = study.getInt("page", 1);
        try {
            assertTrue(HaafidhActivity.setLanguage(context, 0));
            assertTrue(HaafidhActivity.setDisplayProfile(context, HaafidhActivity.DisplayProfile.SMARTPHONE));
            assertTrue(reading.edit().putString("translation_source", ReadingSource.CHIADMI.id).commit());
            Intent intent = new Intent(context, StudyReaderActivity.class)
                .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1)
                .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE, "1:1");
            try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(intent)) {
                await(scenario, activity -> verseUnchanged(activity, "selected"));
                scenario.onActivity(activity -> assertTrue(
                    ((View) field(activity, "translationButton")).performClick()));
                await(scenario, activity -> consultationHost(activity) != null);
                scenario.onActivity(activity -> {
                    View next = described(consultationHost(activity), activity.getString(R.string.reading_next));
                    assertNotNull(next);
                    assertTrue(next.performClick());
                });
                await(scenario, DisplayProfileInstrumentedTest::translationCursorRestored);
                for (HaafidhActivity.DisplayProfile profile : new HaafidhActivity.DisplayProfile[]{
                        HaafidhActivity.DisplayProfile.BOOX, HaafidhActivity.DisplayProfile.TABLET,
                        HaafidhActivity.DisplayProfile.AUTOMATIC, HaafidhActivity.DisplayProfile.SMARTPHONE}) {
                    java.util.concurrent.atomic.AtomicReference<StudyReaderActivity> previous =
                        new java.util.concurrent.atomic.AtomicReference<>();
                    scenario.onActivity(previous::set);
                    scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
                    assertTrue(HaafidhActivity.setDisplayProfile(context, profile));
                    scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
                    await(scenario, activity -> activity != previous.get()
                        && HaafidhActivity.displayProfile(activity) == profile
                        && translationCursorRestored(activity));
                    assertEquals(ReadingSource.CHIADMI.id, reading.getString("translation_source", null));
                }
            }
        } finally {
            SharedPreferences.Editor restore = display.edit();
            if (priorProfile == null) restore.remove("display_profile");
            else restore.putString("display_profile", priorProfile);
            if (priorLanguage == null) restore.remove("language");
            else restore.putString("language", priorLanguage);
            assertTrue(restore.commit());
            SharedPreferences.Editor source = reading.edit();
            if (priorSource == null) source.remove("translation_source");
            else source.putString("translation_source", priorSource);
            assertTrue(source.commit());
            SharedPreferences.Editor page = study.edit();
            if (hadPage) page.putInt("page", priorPage);
            else page.remove("page");
            assertTrue(page.commit());
        }
    }

    private static View consultationHost(StudyReaderActivity activity) {
        View side = (View) field(activity, "sideTafsir");
        if (side != null && side.isShown()) return side;
        View bottom = (View) field(activity, "bottomTafsir");
        return bottom != null && bottom.isShown() ? bottom : null;
    }

    private static boolean translationCursorRestored(StudyReaderActivity activity) {
        View host = consultationHost(activity);
        View button = (View) field(activity, "translationButton");
        return host != null && button != null && button.isSelected()
            && verseUnchanged(activity, "selected")
            && "1:2".equals(String.valueOf(field(activity, "consultationVerse")))
            && Integer.valueOf(1).equals(field(activity, "page"))
            && described(host, activity.getString(R.string.reading_close)) != null;
    }

    private static boolean visibleConsultationActions(StudyReaderActivity activity) {
        View host = (View) field(activity, "bottomTafsir");
        View pane = (View) field(activity, "readerPane");
        if (host == null || !host.isShown() || host.getHeight() <= 0
                || host.getHeight() >= pane.getHeight()
                || !verseUnchanged(activity, "selected") || !verseUnchanged(activity, "consultationVerse"))
            return false;
        View translation = (View) field(activity, "translationButton");
        View close = described(host, activity.getString(R.string.reading_close));
        return translation.isSelected() && fullyVisible(translation) && fullyVisible(close);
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

package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONObject;
import org.junit.Test;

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
            assertTrue(HaafidhActivity.isEinkDisplay(context, true));
            assertTrue(HaafidhActivity.setDisplayProfile(context, HaafidhActivity.DisplayProfile.AUTOMATIC));
            assertEquals("An explicit Automatic choice ignores the legacy override",
                HaafidhActivity.isEinkDisplay(context, false), HaafidhActivity.isEinkDisplay(context, true));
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

    private static void verifyPolicy(Context context, HaafidhActivity.DisplayProfile profile, boolean matrix) {
        assertEquals(profile, HaafidhActivity.displayProfile(context));
        assertEquals(profile == HaafidhActivity.DisplayProfile.BOOX,
            HaafidhActivity.isEinkDisplay(context, false));
        if (matrix) {
            int width = Ui.windowWidthDp(context);
            if (profile == HaafidhActivity.DisplayProfile.SMARTPHONE) assertTrue(width < 440);
            else assertTrue(width >= 600);
            assertEquals(profile != HaafidhActivity.DisplayProfile.SMARTPHONE,
                HaafidhActivity.displayFitsFixedOverview(context));
        }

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

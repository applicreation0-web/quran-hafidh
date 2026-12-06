package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.view.WindowManager;

import java.util.Locale;

/** Uses a locale-specific context without mutating process defaults or persisted engine state. */
public abstract class HaafidhActivity extends Activity {
    private static final String PREFERENCES = "haafidh_display";
    private static final String LANGUAGE = "language";
    private static final String DISPLAY_PROFILE = "display_profile";

    static final String[] LANGUAGE_LABELS = {"Français", "English", "Wolof"};
    private static final String[] LANGUAGE_TAGS = {"fr", "en", "wo"};

    enum DisplayProfile {
        AUTOMATIC("automatic", R.string.display_automatic),
        BOOX("boox", R.string.display_boox),
        SMARTPHONE("smartphone", R.string.display_smartphone),
        TABLET("tablet", R.string.display_tablet);

        final String id;
        final int label;

        DisplayProfile(String id, int label) {
            this.id = id;
            this.label = label;
        }
    }

    static int languageIndex(Context context) {
        String tag = context.getSharedPreferences(PREFERENCES, MODE_PRIVATE).getString(LANGUAGE, "fr");
        for (int i = 0; i < LANGUAGE_TAGS.length; i++) if (LANGUAGE_TAGS[i].equals(tag)) return i;
        return 0;
    }

    static boolean setLanguage(Context context, int index) {
        if (index < 0 || index >= LANGUAGE_TAGS.length) throw new IllegalArgumentException("Invalid language");
        return context.getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putString(LANGUAGE, LANGUAGE_TAGS[index]).commit();
    }

    static DisplayProfile displayProfile(Context context) {
        String selected = context.getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getString(DISPLAY_PROFILE, DisplayProfile.AUTOMATIC.id);
        for (DisplayProfile profile : DisplayProfile.values()) {
            if (profile.id.equals(selected)) return profile;
        }
        return DisplayProfile.AUTOMATIC;
    }

    static boolean setDisplayProfile(Context context, DisplayProfile profile) {
        return context.getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putString(DISPLAY_PROFILE, profile.id).commit();
    }

    static DisplayProfile appliedDisplayProfile(Context context) {
        DisplayProfile selected = displayProfile(context);
        return selected == DisplayProfile.AUTOMATIC ? detectedDisplayProfile(context) : selected;
    }

    private static DisplayProfile detectedDisplayProfile(Context context) {
        return detectDisplayProfile(deviceShortSideDp(context), Build.MANUFACTURER, Build.BRAND,
            Build.MODEL, Build.PRODUCT);
    }

    private static int deviceShortSideDp(Context context) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowManager windows = context.getSystemService(WindowManager.class);
            if (windows != null) {
                // Use the full display for the device profile, even in split-screen.
                // Layout breakpoints continue to use the activity's available window.
                Rect bounds = windows.getMaximumWindowMetrics().getBounds();
                int shortSide = Math.round(Math.min(bounds.width(), bounds.height())
                    / context.getResources().getDisplayMetrics().density);
                if (shortSide > 0) return shortSide;
            }
        }
        int smallestWidth = context.getResources().getConfiguration().smallestScreenWidthDp;
        return smallestWidth > 0 ? smallestWidth : Ui.windowShortSideDp(context);
    }

    static DisplayProfile detectDisplayProfile(int shortSideDp, String... deviceIdentifiers) {
        for (String identifier : deviceIdentifiers) {
            if (identifier == null) continue;
            String[] tokens = identifier.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
            for (String token : tokens) {
                if ("onyx".equals(token) || "boox".equals(token) || "onyxboox".equals(token))
                    return DisplayProfile.BOOX;
            }
        }
        return shortSideDp >= DisplayLayout.TABLET_SHORT_SIDE_DP ? DisplayProfile.TABLET : DisplayProfile.SMARTPHONE;
    }

    static String displayProfileSummary(Context context) {
        DisplayProfile selected = displayProfile(context);
        String detected = context.getString(detectedDisplayProfile(context).label);
        if (selected == DisplayProfile.AUTOMATIC) {
            return context.getString(R.string.display_automatic_applied, detected);
        }
        return context.getString(R.string.display_forced_applied_detected,
            context.getString(selected.label), detected);
    }

    static boolean isEinkDisplay(Context context) {
        return appliedDisplayProfile(context) == DisplayProfile.BOOX;
    }

    static boolean displayUsesWideLayout(Context context, int minimumWidthDp) {
        return appliedDisplayProfile(context) != DisplayProfile.SMARTPHONE
            && Ui.windowWidthDp(context) >= minimumWidthDp;
    }

    static boolean displayFitsFixedOverview(Context context) {
        Configuration config = context.getResources().getConfiguration();
        return displayUsesWideLayout(context, 600)
            && Ui.windowHeightDp(context) >= 650 && config.fontScale <= 1.5f;
    }

    private int displayedLanguage;
    private DisplayProfile displayedProfile;

    @Override protected void attachBaseContext(Context base) {
        displayedLanguage = languageIndex(base);
        displayedProfile = displayProfile(base);
        super.attachBaseContext(localizedContext(base, displayedLanguage));
    }

    @Override protected void onResume() {
        super.onResume();
        if (displayedLanguage != languageIndex(this) || displayedProfile != displayProfile(this)) recreate();
    }

    static Context localizedContext(Context base, int language) {
        // Override the locale alone so Android can still update orientation,
        // dimensions and accessibility settings on the existing activity.
        Configuration config = new Configuration();
        config.setLocale(Locale.forLanguageTag(LANGUAGE_TAGS[language]));
        return base.createConfigurationContext(config);
    }

    final android.app.AlertDialog chooseLanguage() {
        return chooseLanguage(this);
    }

    static android.app.AlertDialog chooseLanguage(Activity activity) {
        return new android.app.AlertDialog.Builder(activity)
            .setTitle(R.string.app_language)
            .setSingleChoiceItems(LANGUAGE_LABELS, languageIndex(activity), (dialog, index) -> {
                dialog.dismiss();
                if (index == languageIndex(activity)) return;
                if (setLanguage(activity, index)) activity.recreate();
                else android.widget.Toast.makeText(activity, R.string.setup_save_error, android.widget.Toast.LENGTH_LONG).show();
            })
            .setNegativeButton(R.string.ui_close, null)
            .show();
    }
}

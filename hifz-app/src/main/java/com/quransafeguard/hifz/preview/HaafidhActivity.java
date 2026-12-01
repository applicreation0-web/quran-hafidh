package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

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

    static boolean isEinkDisplay(Context context, boolean legacyForced) {
        DisplayProfile profile = displayProfile(context);
        if (profile == DisplayProfile.BOOX) return true;
        if (profile != DisplayProfile.AUTOMATIC) return false;
        // An upgraded installation retains its previous E-Ink choice until
        // the user explicitly selects one of the display profiles.
        if (legacyForced && !context.getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .contains(DISPLAY_PROFILE)) return true;
        String maker = (android.os.Build.MANUFACTURER + " " + android.os.Build.BRAND)
            .toLowerCase(Locale.ROOT);
        return maker.contains("onyx") || maker.contains("boox");
    }

    static boolean displayUsesWideLayout(Context context, int minimumWidthDp) {
        return displayProfile(context) != DisplayProfile.SMARTPHONE
            && Ui.windowWidthDp(context) >= minimumWidthDp;
    }

    static boolean displayFitsFixedOverview(Context context) {
        Configuration config = context.getResources().getConfiguration();
        return displayUsesWideLayout(context, 600)
            && config.screenHeightDp >= 650 && config.fontScale <= 1.5f;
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

    final android.app.AlertDialog chooseDisplayProfile(java.util.function.Consumer<DisplayProfile> onSelected) {
        DisplayProfile[] profiles = DisplayProfile.values();
        String[] labels = new String[profiles.length];
        for (int i = 0; i < profiles.length; i++) labels[i] = getString(profiles[i].label);
        return new android.app.AlertDialog.Builder(this)
            .setTitle(R.string.display_profile)
            .setSingleChoiceItems(labels, displayProfile(this).ordinal(), (dialog, index) -> {
                dialog.dismiss();
                if (setDisplayProfile(this, profiles[index])) {
                    displayedProfile = profiles[index];
                    onSelected.accept(profiles[index]);
                } else {
                    android.widget.Toast.makeText(this, R.string.setup_save_error,
                        android.widget.Toast.LENGTH_LONG).show();
                }
            })
            .setNegativeButton(R.string.ui_close, null).show();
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

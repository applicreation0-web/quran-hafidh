package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

/** Uses a locale-specific context without mutating process defaults or persisted engine state. */
public abstract class HaafidhActivity extends Activity {
    private static final String PREFERENCES = "haafidh_display";
    private static final String LANGUAGE = "language";

    static final String[] LANGUAGE_LABELS = {"Français", "English", "Wolof"};
    private static final String[] LANGUAGE_TAGS = {"fr", "en", "wo"};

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

    private int displayedLanguage;

    @Override protected void attachBaseContext(Context base) {
        displayedLanguage = languageIndex(base);
        super.attachBaseContext(localizedContext(base, displayedLanguage));
    }

    @Override protected void onResume() {
        super.onResume();
        if (displayedLanguage != languageIndex(this)) recreate();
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

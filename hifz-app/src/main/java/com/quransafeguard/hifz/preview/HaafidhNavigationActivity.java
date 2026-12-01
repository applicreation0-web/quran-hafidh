package com.quransafeguard.hifz.preview;

import android.content.Context;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;

import java.util.function.BooleanSupplier;

/** Locale-aware screens that handle Back inside the activity before returning to Android. */
abstract class HaafidhNavigationActivity extends ComponentActivity {
    private int displayedLanguage;
    private HaafidhActivity.DisplayProfile displayedProfile;

    @Override protected void attachBaseContext(Context base) {
        displayedLanguage = HaafidhActivity.languageIndex(base);
        displayedProfile = HaafidhActivity.displayProfile(base);
        super.attachBaseContext(HaafidhActivity.localizedContext(base, displayedLanguage));
    }

    @Override protected void onResume() {
        super.onResume();
        if (displayedLanguage != HaafidhActivity.languageIndex(this)
                || displayedProfile != HaafidhActivity.displayProfile(this)) recreate();
    }

    final android.app.AlertDialog chooseDisplayProfile(java.util.function.Consumer<HaafidhActivity.DisplayProfile> onSelected) {
        HaafidhActivity.DisplayProfile[] profiles = HaafidhActivity.DisplayProfile.values();
        String[] labels = new String[profiles.length];
        for (int i = 0; i < profiles.length; i++) labels[i] = getString(profiles[i].label);
        return new android.app.AlertDialog.Builder(this)
            .setTitle(R.string.display_profile)
            .setSingleChoiceItems(labels, HaafidhActivity.displayProfile(this).ordinal(), (dialog, index) -> {
                dialog.dismiss();
                if (HaafidhActivity.setDisplayProfile(this, profiles[index])) {
                    displayedProfile = profiles[index];
                    onSelected.accept(profiles[index]);
                } else {
                    android.widget.Toast.makeText(this, R.string.setup_save_error,
                        android.widget.Toast.LENGTH_LONG).show();
                }
            })
            .setNegativeButton(R.string.ui_close, null).show();
    }

    final void handleSystemBack(BooleanSupplier action) {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (action.getAsBoolean()) return;
                setEnabled(false);
                try { getOnBackPressedDispatcher().onBackPressed(); }
                finally { setEnabled(true); }
            }
        });
    }

}

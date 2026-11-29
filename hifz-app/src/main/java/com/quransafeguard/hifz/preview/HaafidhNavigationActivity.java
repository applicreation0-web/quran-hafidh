package com.quransafeguard.hifz.preview;

import android.content.Context;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;

import java.util.function.BooleanSupplier;

/** Locale-aware screens that handle Back inside the activity before returning to Android. */
abstract class HaafidhNavigationActivity extends ComponentActivity {
    private int displayedLanguage;

    @Override protected void attachBaseContext(Context base) {
        displayedLanguage = HaafidhActivity.languageIndex(base);
        super.attachBaseContext(HaafidhActivity.localizedContext(base, displayedLanguage));
    }

    @Override protected void onResume() {
        super.onResume();
        if (displayedLanguage != HaafidhActivity.languageIndex(this)) recreate();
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

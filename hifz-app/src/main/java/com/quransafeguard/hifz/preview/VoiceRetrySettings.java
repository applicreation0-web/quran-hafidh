package com.quransafeguard.hifz.preview;

import android.content.Context;

/** The setting controls native acceptance of an explicit retry of a verse. */
enum VoiceRetrySettings {
    LENIENT("lenient", R.string.voice_retry_lenient),
    BALANCED("balanced", R.string.voice_retry_balanced),
    STRICT("strict", R.string.voice_retry_strict);

    private static final String FILE = "haafidh-voice";
    // Code 72 intentionally starts with the official most lenient retry level.
    // Later explicit changes are retained under the new key.
    private static final String SEVERITY = "retry-severity-v2";

    final String key;
    final int label;

    VoiceRetrySettings(String key, int label) {
        this.key = key;
        this.label = label;
    }

    static VoiceRetrySettings read(Context context) {
        String key = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(SEVERITY, LENIENT.key);
        for (VoiceRetrySettings level : values()) if (level.key.equals(key)) return level;
        return LENIENT;
    }

    void save(Context context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(SEVERITY, key).apply();
    }

    static CharSequence[] labels(Context context) {
        VoiceRetrySettings[] levels = values();
        CharSequence[] labels = new CharSequence[levels.length];
        for (int i = 0; i < levels.length; i++) labels[i] = context.getText(levels[i].label);
        return labels;
    }
}

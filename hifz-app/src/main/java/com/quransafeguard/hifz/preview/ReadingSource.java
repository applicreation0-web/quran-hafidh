package com.quransafeguard.hifz.preview;

/** Stable identifiers for the consultation panel, independent of UI locale and Hifz preferences. */
enum ReadingSource {
    JALALAYN("en.jalalayn", Kind.TAFSIR, "en", "Al-Jalalayn", "Tafsīr al-Jalālayn", "historical"),
    CLEARY("en.cleary", Kind.TRANSLATION, "en", "Thomas Cleary", "The Qur’an: A New Translation", "starlatch-2004"),
    CHIADMI("fr.chiadmi", Kind.TRANSLATION, "fr", "Mohammed Chiadmi", "Le Noble Coran", "tawhid"),
    LOO_NGAABU("wo.loo_ngaabu", Kind.TRANSLATION, "wo", "Sëriñ Seexunaa Lóo Ngaabu",
        "Alxuraan — Ci pirim aw dégginam ci wolof", "latin-2014");

    enum Kind { TAFSIR, TRANSLATION }

    final String id, language, author, title, editionId;
    final Kind kind;

    ReadingSource(String id, Kind kind, String language, String author, String title, String editionId) {
        this.id = id;
        this.kind = kind;
        this.language = language;
        this.author = author;
        this.title = title;
        this.editionId = editionId;
    }

    static ReadingSource translation(String id) {
        for (ReadingSource source : values()) {
            if (source.kind == Kind.TRANSLATION && source.id.equals(id)) return source;
        }
        return CLEARY;
    }

    String menuLabel() {
        String languageName;
        switch (this) {
            case CHIADMI: languageName = "Français"; break;
            case LOO_NGAABU: languageName = "Wolof"; break;
            default: languageName = "English"; break;
        }
        return languageName + " — " + author;
    }
}

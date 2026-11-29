package com.quransafeguard.hifz.preview;

/** Stable identifiers for the consultation panel, independent of UI locale and Hifz preferences. */
enum ReadingSource {
    JALALAYN("en.jalalayn", Kind.TAFSIR, "en", "Al-Jalalayn", "Tafsīr al-Jalālayn", "historical"),
    CLEARY("en.cleary", Kind.TRANSLATION, "en", "Thomas Cleary", "The Qur’an: A New Translation", "starlatch-2004"),
    CHIADMI("fr.chiadmi", Kind.TRANSLATION, "fr", "Mohammed Chiadmi", "Le Noble Coran", "tawhid"),
    LOO_NGAABU("wo.loo_ngaabu", Kind.TRANSLATION, "wo", "Sëriñ Seexunaa Lóo Ngaabu",
        "Alxuraan — Ci pirim aw dégginam ci wolof", "latin-2014");

    static final String WOLOF_CONSOLIDATED_EDITION = "latin-2020-consolidated";
    static final String CHIADMI_ELECTRONIC_EDITION = "electronic-2013-v1.1";

    boolean acceptsEdition(String candidate) {
        return editionId.equals(candidate) || (this == LOO_NGAABU
            && WOLOF_CONSOLIDATED_EDITION.equals(candidate))
            || (this == CHIADMI && CHIADMI_ELECTRONIC_EDITION.equals(candidate));
    }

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

    /** User-approved 2.0.0 scope. Keep the registry and persisted import IDs
     * stable for future releases; do not offer a missing English translation. */
    static ReadingSource[] releaseTranslations() {
        return new ReadingSource[]{CHIADMI, LOO_NGAABU};
    }

    static ReadingSource releaseTranslation(String id) {
        for (ReadingSource source : releaseTranslations()) {
            if (source.id.equals(id)) return source;
        }
        return CHIADMI;
    }

    String languageName() {
        switch (this) {
            case CHIADMI: return "Français";
            case LOO_NGAABU: return "Wolof";
            default: return "English";
        }
    }

    String menuLabel() {
        return languageName() + " — " + author;
    }
}

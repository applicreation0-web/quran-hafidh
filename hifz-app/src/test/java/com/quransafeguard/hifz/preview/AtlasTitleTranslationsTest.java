package com.quransafeguard.hifz.preview;

import org.json.JSONException;
import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public final class AtlasTitleTranslationsTest {
    private static final String UNIT = "s001a001b007";
    private static final String PASSAGE = "s001a001b004";
    private static final String CONTEXT = PASSAGE + "|" + UNIT;
    private static final String ROW = "{\"id\":\"%s\",\"fr\":\"Titre %s\",\"en\":\"Title %s\",\"wo\":\"Tur %s\"}";

    private static String row(String id, String label) {
        return String.format(java.util.Locale.ROOT, ROW, id, label, label, label);
    }

    private static String pack(String units, String passages, String contexts) {
        return "{\"schema\": \"" + AtlasTitleTranslations.SCHEMA + "\",\"units\":[" + units
            + "],\"passages\":[" + passages + "],\"contexts\":[" + contexts + "]}";
    }

    @Test public void captionsUseLocaleAndPreferAnExplicitIntersectionCaption() throws Exception {
        AtlasTitleTranslations titles = AtlasTitleTranslations.parse(
            pack(row(UNIT, "A"), row(PASSAGE, "B"), row(CONTEXT, "C")),
            Set.of(UNIT), Set.of(PASSAGE), Set.of(CONTEXT));
        assertEquals("Titre A", titles.unit(UNIT, 0));
        assertEquals("Title B", titles.passage(PASSAGE, 1));
        assertEquals("Tur B", titles.context(PASSAGE, "another-unit", 2));
        assertEquals("Tur C", titles.context(PASSAGE, UNIT, 2));
    }

    @Test public void reviewedEnglishDisplayCaptionIsOptionalAndDoesNotChangeOtherLocales() throws Exception {
        String original = row(PASSAGE, "B");
        String reviewed = original.substring(0, original.length() - 1) + ",\"display_en\":\"Short caption\"}";
        AtlasTitleTranslations titles = AtlasTitleTranslations.parse(
            pack(row(UNIT, "A"), reviewed, ""), Set.of(UNIT), Set.of(PASSAGE), Set.of());
        assertEquals("Short caption", titles.passage(PASSAGE, 1));
        assertEquals("Titre B", titles.passage(PASSAGE, 0));
        assertEquals("Tur B", titles.passage(PASSAGE, 2));
        assertEquals("Title A", titles.unit(UNIT, 1));
        assertThrows(IllegalArgumentException.class, () -> AtlasTitleTranslations.parse(
            pack(row(UNIT, "A"), reviewed.replace("Short caption", " "), ""),
            Set.of(UNIT), Set.of(PASSAGE), Set.of()));
    }

    @Test public void rejectsIncompleteDuplicateAndMisalignedRows() {
        assertThrows(IllegalArgumentException.class, () -> AtlasTitleTranslations.parse(
            pack("", row(PASSAGE, "B"), ""), Set.of(UNIT), Set.of(PASSAGE), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> AtlasTitleTranslations.parse(
            pack(row(PASSAGE, "A"), row(PASSAGE, "B"), ""), Set.of(UNIT), Set.of(PASSAGE), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> AtlasTitleTranslations.parse(
            pack(row(UNIT, "A") + "," + row(UNIT, "A"), row(PASSAGE, "B"), ""),
            Set.of(UNIT, "another-unit"), Set.of(PASSAGE), Set.of()));
        assertThrows(JSONException.class, () -> AtlasTitleTranslations.parse(
            pack(row(UNIT, "A").replace("\"wo\"", "\"es\""), row(PASSAGE, "B"), ""),
            Set.of(UNIT), Set.of(PASSAGE), Set.of()));
    }
}

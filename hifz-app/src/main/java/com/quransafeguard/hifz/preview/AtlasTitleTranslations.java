package com.quransafeguard.hifz.preview;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Editorial display translations keyed by the identities in the approved source catalogue. */
final class AtlasTitleTranslations {
    static final String FILE_NAME = "atlas_localized_titles_v1.json";
    static final String SCHEMA = "HAAFIDH_ATLAS_LOCALIZED_TITLES_V1";
    private static final String[] LANGUAGES = {"fr", "en", "wo"};
    private static final String[] LEVELS = {"units", "passages", "contexts"};

    private final Map<String, String[]> units;
    private final Map<String, String[]> passages;
    private final Map<String, String[]> contexts;

    private AtlasTitleTranslations(Map<String, String[]> units, Map<String, String[]> passages,
                                   Map<String, String[]> contexts) {
        this.units = units;
        this.passages = passages;
        this.contexts = contexts;
    }

    static AtlasTitleTranslations parse(String raw, Set<String> unitIds, Set<String> passageIds,
                                        Set<String> contextIds) throws JSONException {
        JSONObject root = new JSONObject(raw);
        if (!SCHEMA.equals(root.getString("schema")) || root.length() != LEVELS.length + 1) {
            throw new IllegalArgumentException("Unsupported Atlas title translations");
        }
        return new AtlasTitleTranslations(
            readRows(root.getJSONArray(LEVELS[0]), unitIds),
            readRows(root.getJSONArray(LEVELS[1]), passageIds),
            readRows(root.getJSONArray(LEVELS[2]), contextIds));
    }

    private static Map<String, String[]> readRows(JSONArray rows, Set<String> expected) throws JSONException {
        if (rows.length() != expected.size()) {
            throw new IllegalArgumentException("Incomplete Atlas title translations");
        }
        Map<String, String[]> translations = new HashMap<>();
        for (int row = 0; row < rows.length(); row++) {
            JSONObject entry = rows.getJSONObject(row);
            String id = requireText(entry, "id");
            if (!expected.contains(id) || translations.containsKey(id)
                    || entry.length() != LANGUAGES.length + 1 + (entry.has("display_en") ? 1 : 0)) {
                throw new IllegalArgumentException("Invalid or duplicate Atlas translation identity");
            }
            String[] labels = new String[LANGUAGES.length];
            for (int lang = 0; lang < LANGUAGES.length; lang++) {
                labels[lang] = requireText(entry, LANGUAGES[lang]);
            }
            // Keep the historical English field in the private overlay; use the reviewed caption for display only.
            if (entry.has("display_en")) labels[1] = requireText(entry, "display_en");
            translations.put(id, labels);
        }
        return translations;
    }

    private static String requireText(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IllegalArgumentException("Missing Atlas translation text");
        }
        String text = ((String) value).trim();
        if (text.length() > 1000 || text.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid Atlas translation text");
        }
        return text;
    }

    String unit(String id, int language) { return units.get(id)[language]; }
    String passage(String id, int language) { return passages.get(id)[language]; }

    String context(String passageId, String unitId, int language) {
        String[] own = contexts.get(passageId + "|" + unitId);
        return own == null ? passage(passageId, language) : own[language];
    }

    static String sourceCaption(Context context, String title) {
        if (title == null || title.isEmpty()) return "";
        return context.getString(R.string.atlas_source_title_value, title);
    }
}

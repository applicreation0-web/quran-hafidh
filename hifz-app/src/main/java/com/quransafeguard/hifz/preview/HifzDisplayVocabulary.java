package com.quransafeguard.hifz.preview;

import android.content.Context;

/** Display-only compatibility for labels persisted by pre-0.7.5 builds. */
final class HifzDisplayVocabulary {
    private HifzDisplayVocabulary() {}

    static String canonicalize(String label) {
        if (label == null || label.isEmpty()) return label;
        // Reserve the new Itqān label before translating historical "Entretien"
        // (which originally meant passive review), then restore it verbatim.
        String scoped=label.replace("Finale Renforcement Sabqi","__FINAL_SABQI__")
            .replace("Finale Consolidation Itqān","__FINAL_ITQAN__")
            .replace("Finale Sabqi","__FINAL_SABQI__")
            .replace("Finale Itqān","__FINAL_ITQAN__")
            .replace("Itqān · Entretien","__ITQAN_MAINTENANCE__")
            .replace("Entretien · Itqān","__ITQAN_MAINTENANCE_REVERSED__")
            .replace("Itqān · Maintien de la maîtrise","__ITQAN_MAINTENANCE__")
            .replace("Itqān · Consolidation","__ITQAN_CONSOLIDATION__");
        return scoped
  .replace("Reprise du soir", "Apprentissage · reprise")
  .replace("Leçon neuve", "Apprentissage")
  .replace("Sabqi review", "Apprentissage · reprise")
  .replace("Ṣabqī", "Apprentissage")
  .replace("Sabqi", "Apprentissage")
  .replace("Itqān installé", "Stabilisation installée")
  .replace("Itqan installé", "Stabilisation installée")
  .replace("Itqān", "Stabilisation")
  .replace("Itqan", "Stabilisation")
  .replace("Ancrage fractionné", "Stabilisation")
  .replace("Ancrage", "Stabilisation")
  .replace("Entretien installé", "Révision passive installée")
  .replace("Entretien", "Révision passive")
  .replace("Murājaʿah", "Révision")
  .replace("Murajaah", "Révision")
  .replace("Boule de neige", "Révision cumulative")
  .replace("boule de neige", "révision cumulative")
  .replace("__ITQAN_MAINTENANCE__", "Itqān · Maintien de la maîtrise")
  .replace("__ITQAN_MAINTENANCE_REVERSED__", "Itqān · Maintien de la maîtrise")
  .replace("__ITQAN_CONSOLIDATION__", "Itqān · Consolidation")
  .replace("__FINAL_SABQI__", "Finale Sabqi")
  .replace("__FINAL_ITQAN__", "Finale Itqān");
    }
    /** Localize known structured receipt tokens at display time. Unknown legacy text is preserved. */
    static String localizedReceipt(Context context, String label) {
        String canonical = canonicalize(label);
        if (canonical == null || canonical.isEmpty() || HaafidhActivity.languageIndex(context) == 0)
            return canonical;
        String[] tokens = canonical.split(" · ", -1);
        for (int i = 0; i < tokens.length; i++) {
            tokens[i] = localizedReceiptToken(context, tokens[i]);
        }
        return String.join(" · ", tokens);
    }

    private static String localizedReceiptToken(Context context, String token) {
        if (token.startsWith("✓ ")) return "✓ " + localizedReceiptToken(context, token.substring(2));
        switch (token) {
            case "Apprentissage": return context.getString(R.string.path_learn);
            case "Révision active": return context.getString(R.string.path_active_review);
            case "Révision passive": return context.getString(R.string.calendar_title_passive);
            case "Révision": return context.getString(R.string.session_feedback_review);
            case "Stabilisation": return context.getString(R.string.path_deepen);
            case "Renforcement": return context.getString(R.string.path_strengthen);
            case "Consolidation": return context.getString(R.string.path_consolidate);
            case "Maintien de la maîtrise": return context.getString(R.string.path_maintain);
            case "Finale Sabqi": return context.getString(R.string.today_sabqi_final);
            case "Finale Itqān": return context.getString(R.string.today_itqan_final);
            case "matin": return context.getString(R.string.calendar_morning);
            case "soir": return context.getString(R.string.calendar_evening);
            case "Acquis": return context.getString(R.string.progress_acquired);
            case "validé": return context.getString(R.string.session_feedback_receipt_confirmed);
            case "en attente du Sabqi": return context.getString(R.string.programme_feedback_await_sabqi);
            case "en attente de l’Itqān": return context.getString(R.string.programme_feedback_await_itqan);
            case "révision cumulative": return context.getString(R.string.programme_feedback_cumulative_review);
            case "aucune nouvelle unité": return context.getString(R.string.programme_feedback_no_new_unit);
        }
        if (token.startsWith("testé : "))
            return context.getString(R.string.session_feedback_receipt_tested, token.substring("testé : ".length()));
        if (token.startsWith("réel : "))
            return context.getString(R.string.session_feedback_receipt_read, token.substring("réel : ".length()));
        if (token.startsWith("prochain curseur "))
            return context.getString(R.string.session_feedback_receipt_next_position, token.substring("prochain curseur ".length()));
        if (token.startsWith("révélations "))
            return context.getString(R.string.session_feedback_receipt_reveals, token.substring("révélations ".length()));
        if (token.matches("bloc \\d+/\\d+"))
            return context.getString(R.string.programme_feedback_block_number, token.substring("bloc ".length()));
        if (token.matches("séance \\d+/\\d+"))
            return context.getString(R.string.today_session_number, token.substring("séance ".length()));
        if (token.matches("\\d+ unité\\(s\\)"))
            return context.getString(R.string.session_feedback_receipt_units, token.substring(0, token.indexOf(' ')));
        return token;
    }
}

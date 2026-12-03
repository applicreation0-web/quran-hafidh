package com.quransafeguard.hifz.preview;

import android.content.Context;

/** Presentation labels selected by the frozen correspondence IDs. */
final class CorrespondenceLabels {
    private CorrespondenceLabels() {}

    static String title(Context context, CorrespondenceCases.Entry entry) {
        int label = titleResource(entry.id);
        return label != 0 ? context.getString(label)
            : context.getString(R.string.atlas_correspond_original_title, entry.title);
    }

    static String brief(Context context, CorrespondenceCases.Entry entry) {
        String key = "atlas_brief_" + entry.id.toLowerCase(java.util.Locale.ROOT);
        int resource = context.getResources().getIdentifier(key, "string", context.getPackageName());
        return resource == 0 ? entry.brief : context.getString(resource);
    }

    static String limit(Context context, CorrespondenceCases.Entry entry) {
        String key = "atlas_limit_" + entry.id.toLowerCase(java.util.Locale.ROOT);
        int resource = context.getResources().getIdentifier(key, "string", context.getPackageName());
        return context.getString(resource == 0 ? R.string.atlas_limit_general : resource);
    }

    private static int titleResource(String id) {
        switch (id) {
            case "R007": return R.string.atlas_title_r007;
            case "R008": return R.string.atlas_title_r008;
            case "R011": return R.string.atlas_title_r011;
            case "R014": return R.string.atlas_title_r014;
            case "R015": return R.string.atlas_title_r015;
            case "R018": return R.string.atlas_title_r018;
            case "R019": return R.string.atlas_title_r019;
            case "R023": return R.string.atlas_title_r023;
            case "R025": return R.string.atlas_title_r025;
            case "R026": return R.string.atlas_title_r026;
            case "R027": return R.string.atlas_title_r027;
            case "R028": return R.string.atlas_title_r028;
            case "R029": return R.string.atlas_title_r029;
            case "R030": return R.string.atlas_title_r030;
            case "R031": return R.string.atlas_title_r031;
            case "R034": return R.string.atlas_title_r034;
            case "R035": return R.string.atlas_title_r035;
            case "R036": return R.string.atlas_title_r036;
            case "R037": return R.string.atlas_title_r037;
            case "R039": return R.string.atlas_title_r039;
            case "R040": return R.string.atlas_title_r040;
            case "R041": return R.string.atlas_title_r041;
            case "R043": return R.string.atlas_title_r043;
            case "R044": return R.string.atlas_title_r044;
            case "R045": return R.string.atlas_title_r045;
            case "R047": return R.string.atlas_title_r047;
            case "R048": return R.string.atlas_title_r048;
            case "R049": return R.string.atlas_title_r049;
            case "R051": return R.string.atlas_title_r051;
            case "R053": return R.string.atlas_title_r053;
            case "R054": return R.string.atlas_title_r054;
            case "R055": return R.string.atlas_title_r055;
            case "R057": return R.string.atlas_title_r057;
            case "R058": return R.string.atlas_title_r058;
            case "R059": return R.string.atlas_title_r059;
            case "R060": return R.string.atlas_title_r060;
            case "R061": return R.string.atlas_title_r061;
            case "R063": return R.string.atlas_title_r063;
            case "R064": return R.string.atlas_title_r064;
            case "R065": return R.string.atlas_title_r065;
            case "R066": return R.string.atlas_title_r066;
            case "R068": return R.string.atlas_title_r068;
            case "R069": return R.string.atlas_title_r069;
            case "R070": return R.string.atlas_title_r070;
            case "R071": return R.string.atlas_title_r071;
            case "R073": return R.string.atlas_title_r073;
            case "R074": return R.string.atlas_title_r074;
            case "R075": return R.string.atlas_title_r075;
            case "R078": return R.string.atlas_title_r078;
            case "R079": return R.string.atlas_title_r079;
            case "R082": return R.string.atlas_title_r082;
            case "R083": return R.string.atlas_title_r083;
            case "R091": return R.string.atlas_title_r091;
            case "R092": return R.string.atlas_title_r092;
            case "R093": return R.string.atlas_title_r093;
            case "R094": return R.string.atlas_title_r094;
            case "R096": return R.string.atlas_title_r096;
            case "R098": return R.string.atlas_title_r098;
            case "R102": return R.string.atlas_title_r102;
            case "R106": return R.string.atlas_title_r106;
            case "R111": return R.string.atlas_title_r111;
            default: return 0;
        }
    }

    static String relation(Context context, String type) {
        int label;
        switch (type) {
            case "Répétition": label = R.string.atlas_correspond_repeat; break;
            case "Progression": label = R.string.atlas_correspond_progress; break;
            case "Opposition": label = R.string.atlas_correspond_contrast; break;
            case "Parallélisme": label = R.string.atlas_correspond_parallel; break;
            case "Ressemblance": label = R.string.atlas_correspond_similarity; break;
            case "Alternance": label = R.string.atlas_correspond_alternation; break;
            case "Inversion": label = R.string.atlas_correspond_inversion; break;
            case "Centre": label = R.string.atlas_correspond_centre; break;
            case "Début–Fin": label = R.string.atlas_correspond_frame; break;
            default: label = R.string.atlas_relation_other;
        }
        return context.getString(label);
    }
}

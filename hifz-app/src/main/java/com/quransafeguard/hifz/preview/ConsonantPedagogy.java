package com.quransafeguard.hifz.preview;

import android.content.Context;
import org.json.JSONObject;

/**
 * Local instructional descriptions only. Based on the makharij in Ibn al-Jazari's
 * Muqaddimah, cross-checked against Arabic articulatory phonetics.
 * https://www.islam.museum/en/concept/makharij-al-huruf/
 * https://www.phonetik.uni-muenchen.de/studium/skripten/languagedemos/Demos/arabic.html
 * Not an acoustic rule, a new diagnostic or a claim that Hikma is infallible.
 */
final class ConsonantPedagogy {
    static final String LETTERS="ءبتثجحخدذرزسشصضطظعغفقكلمنهوي";
    private ConsonantPedagogy(){}

    static String canonical(String letter){
        if(letter==null||letter.length()!=1)return "";
        if("أإؤئ".contains(letter))return "ء";
        return LETTERS.contains(letter)?letter:"";
    }

    static int index(String letter){
        String canonical=canonical(letter);
        return canonical.isEmpty()?-1:LETTERS.indexOf(canonical);
    }

    private static String shortVowel(Context context,String mark){
        switch(mark){
            case "َ":return context.getString(R.string.voice_guide_fatha);
            case "ِ":return context.getString(R.string.voice_guide_kasra);
            case "ُ":return context.getString(R.string.voice_guide_damma);
            default:return "";
        }
    }

    // Arabic labels are isolated inside the three left-to-right interface languages.
    private static String pair(Context context,String expected,String expectedGuide,String detected,String detectedGuide){
        return context.getString(R.string.voice_guide_pair,
            "\u2067"+expected+"\u2069",expectedGuide,"\u2067"+detected+"\u2069",detectedGuide);
    }

    static String explain(Context context,RecitationJournal.Event event){
        JSONObject d=VoiceCorrectionLevel.diagnosticFor(event);
        if(d==null)return "";
        switch(event.category){
            case OMITTED_WORD:case SKIPPED_PASSAGE:
                return context.getString(R.string.voice_guide_omission);
            case NATIVE_PRONUNCIATION:case NATIVE_VOWEL:
                JSONObject a=d.optJSONObject("expectedUnit"),b=d.optJSONObject("detectedUnit");
                if(a==null||b==null)return "";
                String x=a.optString("letter"),y=b.optString("letter");
                if(event.category==RecitationJournal.Category.NATIVE_PRONUNCIATION){
                    int i=index(x),j=index(y);
                    String[] guides=context.getResources().getStringArray(R.array.voice_consonant_guides);
                    if(i<0||j<0||i==j||guides.length!=LETTERS.length())return "";
                    return pair(context,x,guides[i],y,guides[j]);
                }
                String v=a.optString("haraka"),w=b.optString("haraka");
                String expected=shortVowel(context,v),detected=shortVowel(context,w);
                if(expected.isEmpty()||detected.isEmpty()||v.equals(w))return "";
                return pair(context,"◌"+v,expected,"◌"+w,detected);
            default:return "";
        }
    }
}

package com.quransafeguard.hifz.preview;

import android.content.Context;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Independent family selection; this registry contains only the currently supported
 * presentation families. A new native family must be qualified before registration.
 * The native recognition never reads this preference. */
final class VoiceFaultProfile {
    enum Family {
        OMISSION(1,R.string.voice_profile_omission),
        CONSONANT(2,R.string.voice_profile_consonant),
        SHORT_VOWEL(4,R.string.voice_profile_vowel),
        TAJWEED(8,R.string.voice_native_tajweed);
        final int bit,label;
        Family(int bit,int label){this.bit=bit;this.label=label;}
    }
    static final String KEY="voiceFaultFamilyMaskV1";
    static final int DEFAULT=7;
    static int supportedMask(){
        int result=0;
        for(Family f:Family.values())result|=f.bit;
        return result;
    }
    static int read(Context context){
        return context.getSharedPreferences("quran_hifz_preview_v1",Context.MODE_PRIVATE)
            .getInt(KEY,DEFAULT)&supportedMask()|DEFAULT;
    }
    static boolean save(Context context,int mask){
        return context.getSharedPreferences("quran_hifz_preview_v1",Context.MODE_PRIVATE)
            .edit().putInt(KEY,(mask&supportedMask())|DEFAULT).commit();
    }
    static Family family(Event event){
        if(event==null||event.category==null)return null;
        switch(event.category){
            case OMITTED_WORD:case SKIPPED_PASSAGE:return Family.OMISSION;
            case NATIVE_PRONUNCIATION:return Family.CONSONANT;
            case NATIVE_VOWEL:return Family.SHORT_VOWEL;
            case NATIVE_TAJWEED:return Family.TAJWEED;
            default:return null;
        }
    }
    static boolean allows(int mask,Event event){
        Family f=family(event);
        return f!=null&&(mask&f.bit)!=0;
    }
    private VoiceFaultProfile(){}
}

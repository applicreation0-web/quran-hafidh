package com.quransafeguard.hifz.preview;

import android.content.Context;

enum CarryoverTolerance {
    EASY("easy",R.string.voice_v4_easy),
    NORMAL("normal",R.string.voice_v4_normal),
    HARD("hard",R.string.voice_v4_hard);

    private static final String FILE="haafidh-voice";
    private static final String KEY="quran-tarteel-matching-strictness";
    final String key;
    final int label;

    CarryoverTolerance(String key,int label){this.key=key;this.label=label;}

    static CarryoverTolerance read(Context context){
        String key=context.getSharedPreferences(FILE,Context.MODE_PRIVATE).getString(KEY,NORMAL.key);
        for(CarryoverTolerance level:values())if(level.key.equals(key))return level;
        return NORMAL;
    }

    void save(Context context){
        context.getSharedPreferences(FILE,Context.MODE_PRIVATE).edit().putString(KEY,key).apply();
    }

    static CharSequence[] labels(Context context){
        CarryoverTolerance[] levels=values();
        CharSequence[] result=new CharSequence[levels.length];
        for(int i=0;i<levels.length;i++)result[i]=context.getText(levels[i].label);
        return result;
    }
}

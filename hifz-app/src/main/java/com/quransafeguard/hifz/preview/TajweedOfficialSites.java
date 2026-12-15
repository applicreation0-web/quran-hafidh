package com.quransafeguard.hifz.preview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Quran Lab calibrated check, steps 4–6.
 * This is the documented alternative inventory, not an additional recognizer.
 * No word-level omission/addition inference or invented diagnostic.
 */
final class TajweedOfficialSites {
    private TajweedOfficialSites() {}
    static final class Alternative {
        final String rule;
        final int position;
        final int[] window;
        Alternative(String rule,int position,int[] window) {
            this.rule=rule;this.position=position;this.window=window;
        }
    }
    static final class Site {
        final int start, end;
        final List<Alternative> alternatives;
        Site(int start,int end,List<Alternative> alternatives) {
            this.start=start;this.end=end;
            this.alternatives=Collections.unmodifiableList(alternatives);
        }
    }
    private static boolean vowel(int token){return token>=31&&token<=36;}
    private static String substitution(int from,int to){
        if(!vowel(from))return "cons_sub";
        if(from<=33&&to==from+3)return "short_to_long";
        if(from>=34&&to==from-3)return "long_to_short";
        return "vowel_sub";
    }
    static List<Site> enumerate(int[] path){
        List<Site> sites=new ArrayList<>();
        for(int start=0;start<path.length;start++){
            if(path[start]<2||path[start]>29)continue;
            int end=start+1;
            if(end<path.length&&vowel(path[end]))end++;
            int[] window=Arrays.copyOfRange(path,start,end);
            List<Alternative> alternatives=new ArrayList<>();
            for(int i=0;i<window.length;i++){
                int from=window[i];
                int low=vowel(from)?31:2, high=vowel(from)?36:30;
                for(int to=low;to<=high;to++){
                    if(to==from)continue;
                    int[] replaced=window.clone();replaced[i]=to;
                    alternatives.add(new Alternative(substitution(from,to),i,replaced));
                }
                int[] removed=new int[window.length-1];
                System.arraycopy(window,0,removed,0,i);
                System.arraycopy(window,i+1,removed,i,window.length-i-1);
                alternatives.add(new Alternative(vowel(from)?"vowel_del":"cons_del",i,removed));
                if(!vowel(from)&&(i+1==window.length||!vowel(window[i+1]))){
                    for(int to=31;to<=36;to++){
                        int[] inserted=new int[window.length+1];
                        System.arraycopy(window,0,inserted,0,i+1);
                        inserted[i+1]=to;
                        System.arraycopy(window,i+1,inserted,i+2,window.length-i-1);
                        alternatives.add(new Alternative("vowel_ins",i,inserted));
                    }
                }
            }
            sites.add(new Site(start,end,alternatives));
        }
        return Collections.unmodifiableList(sites);
    }
}

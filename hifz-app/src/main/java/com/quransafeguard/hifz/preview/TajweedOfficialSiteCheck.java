package com.quransafeguard.hifz.preview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Quran Lab documented calibrated CTC check, steps 1–9.
 * Caller must establish the applicable whole-ayah start-to-stop take.
 * No word-level lexical inference or extra acoustic threshold.
 */
final class TajweedOfficialSiteCheck {
    interface Calibration extends TajweedCorrectionSensitivity.Calibration {
        double weight(String context,String rule);
        double clipMin(String context);
        double clipMax(String context);
        List<String> classes();
    }
    static final class Evidence {
        final String rule;
        final double llrA,llrB,fused;
        final int[] alternative;
        Evidence(String rule,double a,double b,double fused,int[] alternative){
            this.rule=rule;this.llrA=a;this.llrB=b;this.fused=fused;
            this.alternative=alternative.clone();
        }
    }
    static final class SiteResult {
        final int index,word;
        final Map<String,Evidence> classes;
        SiteResult(int index,int word,Map<String,Evidence> classes){
            this.index=index;this.word=word;
            this.classes=Collections.unmodifiableMap(new LinkedHashMap<>(classes));
        }
        /** One official site winner; independent from family visibility. */
        Evidence winner(Calibration cal,String context,TajweedCorrectionSensitivity preset){
            Evidence best=null;
            for(String rule:cal.classes()){
                Evidence e=classes.get(rule);
                if(e!=null&&preset.evaluate(cal,context,rule,e.fused,true)
                        ==TajweedCorrectionSensitivity.Result.ABOVE_THRESHOLD
                        &&(best==null||e.fused>best.fused))best=e;
            }
            return best;
        }
    }
    private TajweedOfficialSiteCheck(){}
    static List<SiteResult> evaluate(float[] headA,int framesA,float[] headB,int framesB,
            int[] path,int[] wordOfUnit,Calibration calibration,String context){
        if(path.length!=wordOfUnit.length||path.length==0||framesA<=0||framesB<=0)
            throw new IllegalArgumentException("Invalid reference or take");
        TajweedCtcWindow a=new TajweedCtcWindow(headA,framesA,path,false);
        TajweedCtcWindow b=new TajweedCtcWindow(headB,framesB,path,true);
        double baseA=a.baseline(),baseB=b.baseline();
        if(!Double.isFinite(baseA)||!Double.isFinite(baseB))
            throw new IllegalArgumentException("Reference not evaluable");
        double min=calibration.clipMin(context),max=calibration.clipMax(context);
        List<SiteResult> results=new ArrayList<>();
        for(TajweedOfficialSites.Site site:TajweedOfficialSites.enumerate(path)){
            Map<String,Evidence> best=new LinkedHashMap<>();
            for(TajweedOfficialSites.Alternative alt:site.alternatives){
                double la=a.alternative(site.start,site.end,alt.window)-baseA;
                double lb=b.alternative(site.start,site.end,alt.window)-baseB;
                double fused=TajweedCtcReference.fused(la,lb,calibration.weight(context,alt.rule),min,max);
                Evidence old=best.get(alt.rule);
                if(old==null||fused>old.fused)
                    best.put(alt.rule,new Evidence(alt.rule,la,lb,fused,alt.window));
            }
            results.add(new SiteResult(site.start,wordOfUnit[site.start],best));
        }
        return Collections.unmodifiableList(results);
    }
}

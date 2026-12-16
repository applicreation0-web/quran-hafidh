package com.quransafeguard.hifz.preview;

import java.util.*;

/** Isolated contract proof only, not wired to the learner app.
 * A greedy mismatch is an observation, never evidence for a dashboard fault.
 * Only the existing official final-site winner may select a phonetic family.
 * Lexical confirmation remains unavailable; this does not invent a scorer. */
public final class TajweedDashboardAudit {
    enum Family { OMISSION, CONSONANT, SHORT_VOWEL }
    enum Assessment { UNAVAILABLE, PARTIAL, COMPLETE }
    enum Display { NONE, NEUTRAL, PHONETIC }
    static Family family(String rule) {
        if ("cons_sub".equals(rule)) return Family.CONSONANT;
        if ("vowel_sub".equals(rule)) return Family.SHORT_VOWEL;
        return null; // No unapproved family inferred from a raw edit.
    }
    static Family selected(TajweedOfficialSiteCheck.SiteResult site,
            TajweedOfficialSiteCheck.Calibration cal, String context,
            TajweedCorrectionSensitivity preset, boolean finalApplicableLocalized,
            Set<Family> enabled) {
        if (!finalApplicableLocalized || cal==null || site==null) return null;
        TajweedOfficialSiteCheck.Evidence winner=site.winner(cal,context,preset);
        Family f=winner==null?null:family(winner.rule);
        return f!=null&&enabled.contains(f)?f:null;
    }
    static Assessment assessment(Set<Family> enabled, Set<Family> evaluated) {
        if(evaluated.isEmpty())return Assessment.UNAVAILABLE;
        return evaluated.containsAll(enabled)?Assessment.COMPLETE:Assessment.PARTIAL;
    }
    static Display display(boolean observed, boolean confirmedPhonetic) {
        return confirmedPhonetic?Display.PHONETIC:observed?Display.NONE:Display.NEUTRAL;
    }
    static boolean blocks(Set<String> pendingConfirmedIds) {return !pendingConfirmedIds.isEmpty();}
    static boolean zeroClaim(Assessment a,int confirmed) {return a==Assessment.COMPLETE&&confirmed==0;}
    static void check(boolean yes,String label) {if(!yes)throw new AssertionError(label);}
    static TajweedOfficialSiteCheck.Calibration cal=new TajweedOfficialSiteCheck.Calibration(){
        public String status(String c,String r){return "ghunnah".equals(r)?"off":"validated";}
        public Double threshold(String c,String r,String p){return 2.0;}
        public double weight(String c,String r){return 0.5;}
        public double clipMin(String c){return -30;}
        public double clipMax(String c){return 30;}
        public List<String> classes(){return List.of("cons_sub","vowel_sub","ghunnah","insertion");}
    };
    static TajweedOfficialSiteCheck.SiteResult site(String rule,double fused){
        return new TajweedOfficialSiteCheck.SiteResult(0,0,Map.of(rule,
            new TajweedOfficialSiteCheck.Evidence(rule,fused,fused,fused,new int[]{2})));
    }
    public static void main(String[] args) {
        var all=EnumSet.allOf(Family.class);
        int checks=0;
        for(var preset:TajweedCorrectionSensitivity.values()){
            check(selected(null,cal,"c16_l64",preset,true,all)==null,"raw diff is not a site"); checks++;
            check(selected(site("cons_sub",3),cal,"c16_l64",preset,false,all)==null,"inapplicable take"); checks++;
            check(selected(site("cons_sub",2),cal,"c16_l64",preset,true,all)==null,"threshold equality"); checks++;
            check(selected(site("cons_sub",3),cal,"c16_l64",preset,true,all)==Family.CONSONANT,"official consonant flag"); checks++;
            check(selected(site("vowel_sub",3),cal,"c16_l64",preset,true,all)==Family.SHORT_VOWEL,"official vowel flag"); checks++;
            check(selected(site("ghunnah",30),cal,"c16_l64",preset,true,all)==null,"off ghunnah"); checks++;
            check(selected(site("insertion",30),cal,"c16_l64",preset,true,all)==null,"no invented omission"); checks++;
            check(selected(site("cons_sub",3),cal,"c16_l64",preset,true,EnumSet.of(Family.SHORT_VOWEL))==null,"disabled family"); checks++;
        }
        check(assessment(all,EnumSet.of(Family.CONSONANT,Family.SHORT_VOWEL))==Assessment.PARTIAL,"omission unavailable");checks++;
        check(!zeroClaim(Assessment.PARTIAL,0),"no fake zero");checks++;
        check(!zeroClaim(Assessment.UNAVAILABLE,0),"no fake zero unavailable");checks++;
        check(zeroClaim(Assessment.COMPLETE,0),"complete zero");checks++;
        check(display(true,false)==Display.NONE,"observed raw diff no marker");checks++;
        check(display(false,false)==Display.NEUTRAL,"unrecognized neutral");checks++;
        check(display(true,true)==Display.PHONETIC,"confirmed flag shown");checks++;
        check(!blocks(Set.of()),"neutral does not enter queue");checks++;
        check(blocks(Set.of("confirmed-site-1")),"confirmed pending blocks");checks++;
        System.out.println("HAAFIDH_DASHBOARD_POLICY_PROBE "+checks+" deterministic checks passed; simulated calibration, not acoustic or UI acceptance");
    }
}

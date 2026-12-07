package com.quransafeguard.hifz.preview;

import java.time.*;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Descriptive statistics only. Report dates and human retention dates are
 * different clocks. Counts below use report date, current decision status.
 * Recording counts describe local available recordings, not all past reviews.
 */
final class VoiceStatistics {
    final int automatic,manual,complete,partial,unevaluated;
    final Map<Verdict,Integer> statuses;
    final Set<Integer> observedPages;
    private VoiceStatistics(int automatic,int manual,int complete,int partial,int unevaluated,
            Map<Verdict,Integer> statuses,Set<Integer> observedPages){
        this.automatic=automatic;this.manual=manual;this.complete=complete;
        this.partial=partial;this.unevaluated=unevaluated;
        this.statuses=Collections.unmodifiableMap(new EnumMap<>(statuses));
        this.observedPages=Collections.unmodifiableSet(new TreeSet<>(observedPages));
    }
    int count(Verdict verdict){return statuses.getOrDefault(verdict,0);}
    static VoiceStatistics build(Snapshot snapshot,Collection<VoiceTakeStore.Take> takes,Instant now,int days){
        if(days!=14&&days!=30&&days!=90)throw new IllegalArgumentException("Unsupported interval");
        Instant cutoff=now.minus(Duration.ofDays(days));
        Map<Verdict,Integer> statuses=new EnumMap<>(Verdict.class);
        int automatic=0,manual=0,complete=0,partial=0,unevaluated=0;
        Set<Integer> pages=new TreeSet<>();
        for(Event report:snapshot.reports){
            if(report.at.isBefore(cutoff)||report.at.isAfter(now))continue;
            if(report.origin==Origin.MANUAL){manual++;continue;}
            automatic++;
            Verdict v=snapshot.verdicts.get(report.id);
            if(v!=null)statuses.merge(v,1,Integer::sum);
        }
        Set<String> seen=new HashSet<>();
        for(VoiceTakeStore.Take take:takes){
            Instant started=Instant.ofEpochMilli(take.started);
            if(started.isBefore(cutoff)||started.isAfter(now)||!seen.add(take.id))continue;
            if(!take.evaluated||take.observedPages.isEmpty()){unevaluated++;continue;}
            if(take.complete)complete++;else partial++;
            pages.addAll(take.observedPages);
        }
        return new VoiceStatistics(automatic,manual,complete,partial,unevaluated,statuses,pages);
    }
}

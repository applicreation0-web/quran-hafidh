package com.quransafeguard.hifz.preview;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Read-only descriptive history. Counts human-retained reports; never converts
 * unevaluated review time or legacy flags into an error rate or a score.
 */
final class FragilityHistory {
    final List<Event> retained;
    final Map<Integer,List<Event>> recentPages;
    final Map<Category,Integer> categories;
    final Map<Word,Integer> assistance;
    final int distinctWords,recurringWords,newWords,assistedWords,autonomousWords;
    final Map<LocalDate,Integer> weeks;
    final Map<YearMonth,Integer> months;
    final int events;
    private FragilityHistory(List<Event> retained,Map<Integer,List<Event>> recentPages,
            Map<Category,Integer> categories,Map<Word,Integer> assistance,int distinctWords,
            int recurringWords,int newWords,int assistedWords,int autonomousWords,
            Map<LocalDate,Integer> weeks,Map<YearMonth,Integer> months,int events){
        this.retained=Collections.unmodifiableList(retained);this.recentPages=Collections.unmodifiableMap(recentPages);
        this.categories=Collections.unmodifiableMap(categories);this.assistance=assistance;
        this.distinctWords=distinctWords;this.recurringWords=recurringWords;this.newWords=newWords;
        this.assistedWords=assistedWords;this.autonomousWords=autonomousWords;
        this.weeks=Collections.unmodifiableMap(weeks);this.months=Collections.unmodifiableMap(months);this.events=events;
    }
    /** Pending evidence is discoverable but never contributes to retained history or assistance. */
    static List<Event> pending(Snapshot snapshot){
        List<Event> pending=new ArrayList<>();
        for(Event e:snapshot.reports){
            Verdict v=snapshot.verdicts.get(e.id);
            if(!e.sessionOnly&&(v==Verdict.SIGNALLED||v==Verdict.UNCERTAIN))pending.add(e);
        }
        pending.sort(Comparator.comparing((Event e)->e.at).reversed().thenComparing(e->e.id));
        return Collections.unmodifiableList(pending);
    }
    static int incidentCount(Collection<Event> reports){
        Set<String> incidents=new HashSet<>();
        for(Event report:reports)incidents.add(incidentKey(report));
        return incidents.size();
    }
    static FragilityHistory build(Snapshot snapshot,Instant now,int days,ZoneId zone){
        if(days!=14&&days!=30&&days!=90)throw new IllegalArgumentException("Unsupported interval");
        Instant cutoff=now.minus(Duration.ofDays(days)),recent=now.minus(Duration.ofDays(14));
        List<Event> retained=new ArrayList<>();
        Map<Integer,List<Event>> pages=new TreeMap<>();
        Map<Category,Integer> categories=new EnumMap<>(Category.class);
        Map<Word,Set<String>> sessions=new HashMap<>();
        Set<Word> earlier=new HashSet<>(),assisted=new HashSet<>(),autonomous=new HashSet<>();
        Map<LocalDate,Integer> weeks=new TreeMap<>();
        Map<YearMonth,Integer> months=new TreeMap<>();
        int count=0;
        Map<String,Event> incidents=new LinkedHashMap<>();
        for(Event r:snapshot.reports){
            if(snapshot.verdicts.get(r.id)!=Verdict.RETAINED)continue;
            Instant at=snapshot.confirmedAt.get(r.id);
            if(at==null||at.isAfter(now))continue;
            retained.add(r);
            if(!at.isBefore(recent))pages.computeIfAbsent(r.word.page,k->new ArrayList<>()).add(r);
            // Assistance conditions describe the actual retained reports, not just
            // the chosen representative of a deduplicated incident.
            boolean exact=r.category==Category.WRONG_WORD||r.category==Category.OMITTED_WORD;
            if(exact&&!at.isBefore(cutoff)&&r.origin==Origin.VOICE){
                if(r.assisted)assisted.add(r.word);else autonomous.add(r.word);
            }
            // Preserve all decisions for inspection, but count a retried session incident once.
            Event prior=incidents.get(incidentKey(r));
            if(prior==null||at.isAfter(snapshot.confirmedAt.get(prior.id)))incidents.put(incidentKey(r),r);
        }
        for(Event r:incidents.values()){
            Instant at=snapshot.confirmedAt.get(r.id);
            // Additions and skipped passages have an anchor, not a confirmed exact word.
            boolean exact=r.category==Category.WRONG_WORD||r.category==Category.OMITTED_WORD;
            if(at.isBefore(cutoff)){if(exact)earlier.add(r.word);continue;}
            count++;categories.merge(r.category,1,Integer::sum);
            LocalDate day=at.atZone(zone).toLocalDate();
            weeks.merge(day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),1,Integer::sum);
            months.merge(YearMonth.from(day),1,Integer::sum);
            if(exact){
                sessions.computeIfAbsent(r.word,k->new HashSet<>()).add(r.session);

            }
        }
        int recurring=0,fresh=0;
        for(Map.Entry<Word,Set<String>> e:sessions.entrySet()){
            if(earlier.contains(e.getKey())||e.getValue().size()>1)recurring++;
            else fresh++;
        }
        retained.sort(Comparator.comparing((Event e)->snapshot.confirmedAt.get(e.id)).reversed());
        for(Map.Entry<Integer,List<Event>> e:pages.entrySet())e.setValue(Collections.unmodifiableList(e.getValue()));
        return new FragilityHistory(retained,pages,categories,snapshot.assistance,sessions.size(),recurring,fresh,
            assisted.size(),autonomous.size(),weeks,months,count);
    }
}

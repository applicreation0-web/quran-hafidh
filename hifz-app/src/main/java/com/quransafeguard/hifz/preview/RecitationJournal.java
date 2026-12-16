package com.quransafeguard.hifz.preview;

import java.time.Instant;
import java.time.Duration;
import java.util.*;

/**
 * Pure, append-only evidence projection. A machine verdict is NOT a human decision.
 * No dependency on audio, UI, learning receipts, cursor or scheduling.
 * Consumers must provide exact canonical word references verified by WordGeometryRepository.
 */
final class RecitationJournal {
    static final String TILAWA_ENGINE="Tilawa Core 2.1.0";
    static final String HEEKMA_ENGINE="Al-Heekma Quran Library 5.2.0 / Zipformer 3.1";
    static final String CARRYOVER_ENGINE="Quran Tarteel 1.2.0 / TajweedFormer";
    enum Category { WRONG_WORD, OMITTED_WORD, ADDED_WORD, SKIPPED_PASSAGE, NATIVE_PRONUNCIATION, NATIVE_VOWEL, NATIVE_TAJWEED }
    enum Origin { VOICE, MANUAL, PHONETIC }
    enum Verdict { SIGNALLED, UNCERTAIN, RETAINED, REJECTED, AUTOCORRECTED, ACKNOWLEDGED }
    enum Type { REPORT, DECISION, ASSISTED_EXPOSURE }

    static final class Word {
        final int page, surah, ayah, index;
        Word(int page,int surah,int ayah,int index) {
            if(page<1||page>604||surah<1||surah>114||ayah<1||ayah>286||index<1)
                throw new IllegalArgumentException("Invalid canonical word reference");
            this.page=page;this.surah=surah;this.ayah=ayah;this.index=index;
        }
        @Override public boolean equals(Object other) {
            if(!(other instanceof Word))return false;
            Word w=(Word)other;
            return page==w.page&&surah==w.surah&&ayah==w.ayah&&index==w.index;
        }
        @Override public int hashCode(){return Objects.hash(page,surah,ayah,index);}
    }

    static final class Event {
        final String id, session, report, mode;
        final Instant at;
        final Type type;
        final Word word;
        final Category category;
        final Origin origin;
        final Verdict verdict;
        final boolean assisted;
        final boolean sessionOnly;
        final String engine;
        final String nativeDiagnostics;
        final int nativeGeneration;
        private Event(String id,String session,String report,String mode,Instant at,Type type,
                Word word,Category category,Origin origin,Verdict verdict,boolean assisted) {
            this(id,session,report,mode,at,type,word,category,origin,verdict,assisted,false);
        }
        private Event(String id,String session,String report,String mode,Instant at,Type type,
                Word word,Category category,Origin origin,Verdict verdict,boolean assisted,boolean sessionOnly) {
            this(id,session,report,mode,at,type,word,category,origin,verdict,assisted,sessionOnly,
                origin==Origin.VOICE?TILAWA_ENGINE:null);
        }
        private Event(String id,String session,String report,String mode,Instant at,Type type,
                Word word,Category category,Origin origin,Verdict verdict,boolean assisted,boolean sessionOnly,String engine) {
            this(id,session,report,mode,at,type,word,category,origin,verdict,assisted,sessionOnly,engine,null,-1);
        }
        private Event(String id,String session,String report,String mode,Instant at,Type type,
                Word word,Category category,Origin origin,Verdict verdict,boolean assisted,boolean sessionOnly,
                String engine,String nativeDiagnostics,int nativeGeneration) {
            this.nativeDiagnostics=nativeDiagnostics;
            this.nativeGeneration=nativeGeneration;
            this.id=required(id);this.session=required(session);this.report=report;this.mode=required(mode);
            this.at=Objects.requireNonNull(at);this.type=Objects.requireNonNull(type);
            this.word=word;this.category=category;this.origin=origin;this.verdict=verdict;
            this.assisted=assisted;this.sessionOnly=sessionOnly;this.engine=engine;
        }
        static Event voice(String id,String session,String mode,Instant at,Word word,
                Category category,boolean uncertain,boolean assisted){
            return new Event(id,session,null,mode,at,Type.REPORT,Objects.requireNonNull(word),
                Objects.requireNonNull(category),Origin.VOICE,uncertain?Verdict.UNCERTAIN:Verdict.SIGNALLED,assisted);
        }
        Event withVoiceEngine(String name){
            if(type!=Type.REPORT||origin!=Origin.VOICE||(!HEEKMA_ENGINE.equals(name)&&!TILAWA_ENGINE.equals(name)&&!CARRYOVER_ENGINE.equals(name)))
                throw new IllegalArgumentException("Invalid voice engine");
            return new Event(id,session,report,mode,at,type,word,category,origin,verdict,assisted,sessionOnly,name);
        }
        Event sessionOnlyVoice(){
            if(type!=Type.REPORT||origin!=Origin.VOICE)throw new IllegalStateException("Only voice reports");
            return new Event(id,session,report,mode,at,type,word,category,origin,verdict,assisted,true,engine);
        }
        Event withNativeDiagnostics(String details,int generation){
            if(type!=Type.REPORT||origin!=Origin.VOICE||!sessionOnly||(!HEEKMA_ENGINE.equals(engine)&&!CARRYOVER_ENGINE.equals(engine))
                    ||details==null||generation<0)throw new IllegalArgumentException("Invalid native diagnostic");
            return new Event(id,session,report,mode,at,type,word,category,origin,verdict,assisted,
                sessionOnly,engine,details,generation);
        }
        static Event phonetic(String id,String session,Instant at,Word word){
            return new Event(id,session,null,"PHONETIC_REVIEW",at,Type.REPORT,Objects.requireNonNull(word),
                Category.WRONG_WORD,Origin.PHONETIC,Verdict.UNCERTAIN,false);
        }
        static Event manual(String id,String session,String mode,Instant at,Word word,Category category){
            return new Event(id,session,null,mode,at,Type.REPORT,Objects.requireNonNull(word),
                Objects.requireNonNull(category),Origin.MANUAL,Verdict.RETAINED,false);
        }
        /** Only explicit human decisions use RETAINED or REJECTED. Uncertainty is never implicitly retained. */
        static Event decision(String id,String session,String mode,Instant at,String report,Verdict verdict){
            if(verdict!=Verdict.RETAINED&&verdict!=Verdict.REJECTED&&verdict!=Verdict.AUTOCORRECTED&&verdict!=Verdict.ACKNOWLEDGED)
                throw new IllegalArgumentException("Not a final decision");
            return new Event(id,session,required(report),mode,at,Type.DECISION,null,null,null,verdict,false);
        }
        /** Actual covered word, pre-visible via assistance in active review. Never call on page display alone. */
        static Event exposure(String id,String session,Instant at,Word word){
            return new Event(id,session,null,"ACTIVE_REVIEW",at,Type.ASSISTED_EXPOSURE,
                Objects.requireNonNull(word),null,null,null,true);
        }
        private static String required(String s){
            if(s==null||s.trim().isEmpty()||s.length()>256)throw new IllegalArgumentException("Missing evidence identity");
            return s;
        }
        boolean same(Event e){
            return id.equals(e.id)&&session.equals(e.session)&&Objects.equals(report,e.report)&&mode.equals(e.mode)
                &&at.equals(e.at)&&type==e.type&&Objects.equals(word,e.word)&&category==e.category
                &&origin==e.origin&&verdict==e.verdict&&assisted==e.assisted&&sessionOnly==e.sessionOnly&&Objects.equals(engine,e.engine)
                &&Objects.equals(nativeDiagnostics,e.nativeDiagnostics)&&nativeGeneration==e.nativeGeneration;
        }
    }

    static final class Snapshot {
        final List<Event> reports;
        final Map<String,Verdict> verdicts;
        final Map<Word,Integer> assistance;
        final Map<String,Instant> confirmedAt;
        final Map<Category,Integer> categories;
        final Set<Integer> recentPages;
        final int unverified;
        private Snapshot(List<Event> reports,Map<String,Verdict> verdicts,Map<Word,Integer> assistance,
                Map<Category,Integer> categories,Set<Integer> recentPages,int unverified,Map<String,Instant> confirmedAt){
            this.reports=Collections.unmodifiableList(new ArrayList<>(reports));
            this.verdicts=Collections.unmodifiableMap(new LinkedHashMap<>(verdicts));
            this.assistance=Collections.unmodifiableMap(new LinkedHashMap<>(assistance));
            this.confirmedAt=Collections.unmodifiableMap(new LinkedHashMap<>(confirmedAt));
            this.categories=Collections.unmodifiableMap(new EnumMap<>(categories));
            this.recentPages=Collections.unmodifiableSet(new TreeSet<>(recentPages));this.unverified=unverified;
        }
    }

    private RecitationJournal(){}

    /** Conservative incident identity across retries of one pedagogical session. */
    static String incidentKey(Event r){
        return r.session+"|"+r.word.page+"|"+r.word.surah+"|"+r.word.ayah+"|"+r.word.index+"|"+r.category;
    }

    static Snapshot project(List<Event> raw,Instant now){
        Objects.requireNonNull(now);
        LinkedHashMap<String,Event> unique=new LinkedHashMap<>();
        for(Event e:raw){
            Event prior=unique.putIfAbsent(e.id,e);
            if(prior!=null&&!prior.same(e))throw new IllegalArgumentException("Conflicting event identity");
        }
        List<Event> ordered=new ArrayList<>(unique.values());
        // Stable input order resolves equal timestamp events; never alphabetically reorder decisions.
        ordered.sort(Comparator.comparing(e->e.at));
        Map<String,Event> reports=new LinkedHashMap<>();
        Map<String,Verdict> verdicts=new LinkedHashMap<>();
        Map<String,Instant> retainedAt=new HashMap<>();
        Map<String,String> retainedSession=new HashMap<>();
        Map<Word,Map<String,Instant>> exposures=new HashMap<>();
        for(Event e:ordered){
            if(e.at.isAfter(now))continue;
            if(e.type==Type.ASSISTED_EXPOSURE){
                exposures.computeIfAbsent(e.word,k->new HashMap<>()).merge(e.session,e.at,
                    (a,b)->a.isAfter(b)?a:b);
            }else if(e.type==Type.REPORT){
                reports.put(e.id,e);verdicts.put(e.id,e.verdict);
                if(e.verdict==Verdict.RETAINED){retainedAt.put(e.id,e.at);retainedSession.put(e.id,e.session);}
            }else if(e.type==Type.DECISION){
                Event report=reports.get(e.report);
                if(report==null)throw new IllegalArgumentException("Decision without earlier report");
                if(e.verdict==Verdict.ACKNOWLEDGED&&(!report.sessionOnly||!report.session.equals(e.session)))
                    throw new IllegalArgumentException("Acknowledgement outside correction session");
                if(e.verdict==Verdict.RETAINED && verdicts.get(e.report)!=Verdict.RETAINED){
                    retainedAt.put(e.report,e.at);retainedSession.put(e.report,e.session);
                }
                verdicts.put(e.report,e.verdict);
            }
        }
        Map<Category,Integer> categories=new EnumMap<>(Category.class);
        Map<Word,List<Event>> retainedByWord=new LinkedHashMap<>();
        Set<Integer> pages=new TreeSet<>();
        Set<String> seenIncidents=new HashSet<>();
        int unverified=0;
        Instant cutoff=now.minus(Duration.ofDays(14));
        for(Event r:reports.values()){
            Verdict verdict=verdicts.get(r.id);
            if(verdict==Verdict.SIGNALLED||verdict==Verdict.UNCERTAIN){if(!r.sessionOnly)unverified++;continue;}
            if(verdict!=Verdict.RETAINED)continue;
            String incident=incidentKey(r);
            if(seenIncidents.add(incident))categories.merge(r.category,1,Integer::sum);
            Instant confirmed=retainedAt.get(r.id);
            if(confirmed!=null&&!confirmed.isBefore(cutoff)&&!confirmed.isAfter(now))pages.add(r.word.page);
            // An addition has no expected word of its own. Do not reveal its anchor.
            if(!r.sessionOnly&&(r.category==Category.WRONG_WORD || r.category==Category.OMITTED_WORD))
                retainedByWord.computeIfAbsent(r.word,k->new ArrayList<>()).add(r);
        }
        Map<Word,Integer> assistance=new LinkedHashMap<>();
        for(Map.Entry<Word,List<Event>> entry:retainedByWord.entrySet()){
            int left=0;
            // Multiple legitimate incidents on a word coexist. Revoking one cannot erase another.
            Map<String,Instant> latest=exposures.getOrDefault(entry.getKey(),Collections.emptyMap());
            List<Instant> times=new ArrayList<>(latest.values());
            Collections.sort(times);
            for(Event r:entry.getValue()){
                Instant activated=retainedAt.get(r.id);
                int lo=0,hi=times.size();
                while(lo<hi){
                    int mid=(lo+hi)>>>1;
                    if(times.get(mid).isAfter(activated))hi=mid;else lo=mid+1;
                }
                int count=times.size()-lo;
                // A retained incident's source and decision sessions cannot consume
                // their own assistance; subtract each at most once.
                String decision=retainedSession.get(r.id);
                Instant sourceTime=latest.get(r.session),decisionTime=latest.get(decision);
                if(sourceTime!=null&&sourceTime.isAfter(activated))count--;
                if(!r.session.equals(decision)&&decisionTime!=null&&decisionTime.isAfter(activated))count--;
                left=Math.max(left,Math.max(0,3-count));
                if(left==3)break;
            }
            if(left>0)assistance.put(entry.getKey(),left);
        }
        return new Snapshot(new ArrayList<>(reports.values()),verdicts,assistance,categories,pages,unverified,retainedAt);
    }
}

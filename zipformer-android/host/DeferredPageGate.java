package com.quransafeguard.phonetic;

import java.util.*;

/** Host-side batch ownership only. Never feeds a live tracker or changes Hifz credit.
 * The caller must terminate a cancelled worker process; its output is discarded immediately.
 */
public final class DeferredPageGate {
    public static final class Word {
        public final int page,surah,ayah,index;
        public Word(int p,int s,int a,int w){
            if(p<1||p>604||s<1||s>114||a<1||a>286||w<1)throw new IllegalArgumentException();
            page=p;surah=s;ayah=a;index=w;
        }
        @Override public boolean equals(Object o){
            if(!(o instanceof Word))return false;
            Word w=(Word)o;return page==w.page&&surah==w.surah&&ayah==w.ayah&&index==w.index;
        }
        @Override public int hashCode(){return Objects.hash(page,surah,ayah,index);}
    }
    public static final class Ticket {
        public final long generation;
        public final int page;
        public final String take;
        private final Set<Word> words;
        private Ticket(long g,int p,String t,Collection<Word> w){
            generation=g;page=p;take=t;words=Collections.unmodifiableSet(new HashSet<>(w));
        }
        public boolean contains(Word word){return words.contains(word);}
    }
    private boolean capture;
    private long generation;
    private Ticket active,worker;
    /** Live start never waits for a phonetic result. Return the worker to cancel. */
    public synchronized Ticket captureStarting(){
        capture=true;generation++;active=null;return worker;
    }
    public synchronized void captureEnded(){capture=false;}
    /** No synthetic boundaries: only a sealed recording of exactly one fully observed page scope. */
    public synchronized Ticket begin(String take,int page,Collection<Word> scope,
            Collection<Word> observed,boolean captureSealed,boolean coverageComplete){
        if(capture||worker!=null||!captureSealed||!coverageComplete||scope==null||observed==null||scope.isEmpty()
                ||!validTake(take))return null;
        Set<Word> exact=new HashSet<>(scope);
        if(exact.size()!=scope.size()||!exact.equals(new HashSet<>(observed)))return null;
        Word prior=null;
        for(Word w:scope){
            if(w==null||w.page!=page)return null;
            if(prior==null){if(w.index!=1)return null;}
            else if(w.surah==prior.surah&&w.ayah==prior.ayah){if(w.index!=prior.index+1)return null;}
            else if(w.index!=1||!((w.surah==prior.surah&&w.ayah==prior.ayah+1)||
                    (w.surah==prior.surah+1&&w.ayah==1)))return null;
            prior=w;
        }
        active=new Ticket(++generation,page,take,exact);worker=active;return active;
    }
    /** Only exact native coordinates within the frozen take may be used as evidence.
     * This is NOT a phonetic category qualification or an automatic journal decision.
     */
    public synchronized boolean accepts(Ticket t,Word word){
        return !capture&&t!=null&&t==active&&t==worker&&t.generation==generation
                &&word!=null&&t.contains(word);
    }
    /** Process death or confirmed normal release, not merely cancellation requested. */
    public synchronized void workerExited(Ticket t){
        if(t!=null&&worker==t){worker=null;active=null;}
    }
    private static boolean validTake(String take){
        if(take==null)return false;
        try{return take.equals(UUID.fromString(take).toString());}
        catch(IllegalArgumentException invalid){return false;}
    }
    public synchronized boolean isCaptureActive(){return capture;}
}

package com.quransafeguard.hifz.preview;

import android.content.SharedPreferences;
import com.quransafeguard.hifz.core.VerseRef;
import com.quransafeguard.hifz.core.QuranCanon;
import com.quransafeguard.hifz.core.EligibleCorpus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;

/** Evidence of user-confirmed traversal, never inferred from attendance or elapsed minutes. */
final class ActiveReviewCoverage {
    static final String KEY = "activeReviewCoverageV1";
    static final String OCCURRENCE_KEY = "activeReviewOccurrenceV2";
    private static final int LIMIT = QuranCanon.TOTAL_VERSES + 1;
    private ActiveReviewCoverage() {}

    static BitSet through(List<VerseRef> traversal, VerseRef endpoint) {
        BitSet result=new BitSet(LIMIT);
        for(VerseRef verse:traversal){
            result.set(GeometryRepository.ordinal(verse));
            if(verse.equals(endpoint))return result;
        }
        throw new IllegalArgumentException("Endpoint outside active plan");
    }

    /** The endpoint position is chosen by the learner, never inferred from a repeated verse. */
    static String confirm(List<VerseRef> traversal, VerseRef endpoint, int endpointIndex) {
        if (endpointIndex < 0 || endpointIndex >= traversal.size()
                || !endpoint.equals(traversal.get(endpointIndex)))
            throw new IllegalArgumentException("Occurrence outside active plan");
        if (endpointIndex == traversal.indexOf(endpoint)) return encode(through(traversal, endpoint));
        StringBuilder proof = new StringBuilder("2|");
        for (int i=0; i<=endpointIndex; i++) {
            if (i>0) proof.append(',');
            proof.append(GeometryRepository.ordinal(traversal.get(i)));
        }
        // Confirm that the exact occurrence can also be decoded after restore.
        decodeOccurrences(proof.toString());
        return proof.toString();
    }

    private static List<VerseRef> decodeOccurrences(String raw) {
        if (raw.length() > 100000) throw new IllegalArgumentException("Invalid coverage proof");
        String[] parts = raw.substring(2).split(",", -1);
        List<VerseRef> route = new ArrayList<>();
        BitSet visited = new BitSet(LIMIT);
        int[] ordinals = new int[parts.length];
        int i=0;
        for (String part : parts) {
            if (!part.matches("[1-9][0-9]{0,3}")) throw new IllegalArgumentException("Invalid review occurrence");
            int ordinal = Integer.parseInt(part);
            if (ordinal >= LIMIT) throw new IllegalArgumentException("Invalid review occurrence");
            ordinals[i++] = ordinal;
            visited.set(ordinal);
            route.add(QuranCanon.INSTANCE.fromOrdinal(ordinal));
        }
        int priorOccurrence=route.indexOf(route.get(route.size()-1));
        if (priorOccurrence == route.size()-1)
            throw new IllegalArgumentException("Occurrence proof must identify a repeated endpoint");
        for (int index=1; index<ordinals.length; index++) {
            int next=visited.nextSetBit(ordinals[index-1]+1);
            if (next<0) next=visited.nextSetBit(1);
            if (ordinals[index] != next)
                throw new IllegalArgumentException("Invalid occurrence order");
        }
        return route;
    }

    static String encode(BitSet bits){
        if(bits.isEmpty()||bits.get(0)||bits.length()>LIMIT)throw new IllegalArgumentException("Invalid coverage");
        StringBuilder out=new StringBuilder();
        for(int start=bits.nextSetBit(0);start>=0;){
            int end=bits.nextClearBit(start)-1;
            if(out.length()>0)out.append(',');
            out.append(start).append(':').append(end);
            start=bits.nextSetBit(end+1);
        }
        return out.toString();
    }

    static BitSet decode(String raw){
        if(raw==null||raw.isEmpty()||raw.length()>100000)throw new IllegalArgumentException("Invalid coverage proof");
        BitSet result=new BitSet(LIMIT);
        if (raw.startsWith("2|")) {
            for (VerseRef verse : decodeOccurrences(raw)) result.set(GeometryRepository.ordinal(verse));
            return result;
        }
        int previous=-1;
        for(String pair:raw.split(",",-1)){
            String[] parts=pair.split(":",-1);
            if(parts.length!=2||!parts[0].matches("[0-9]{1,4}")||!parts[1].matches("[0-9]{1,4}"))
                throw new IllegalArgumentException("Invalid coverage range");
            int start=Integer.parseInt(parts[0]),end=Integer.parseInt(parts[1]);
            if(start<1||start<=previous||end<start||end>=LIMIT)throw new IllegalArgumentException("Invalid coverage range");
            result.set(start,end+1);
            previous=end;
        }
        return result;
    }

    static List<VerseRef> restoreTraversal(String proof, VerseRef start, VerseRef end) {
        if (proof == null) return Collections.emptyList();
        if (proof.startsWith("2|")) {
            List<VerseRef> route = decodeOccurrences(proof);
            if (!start.equals(route.get(0)) || !end.equals(route.get(route.size()-1)))
                throw new IllegalArgumentException("Confirmed review proof does not match its endpoints");
            return route;
        }
        BitSet covered = decode(proof);
        int first = GeometryRepository.ordinal(start);
        int last = GeometryRepository.ordinal(end);
        if (!covered.get(first) || !covered.get(last))
            throw new IllegalArgumentException("Confirmed review proof does not match its endpoints");
        List<VerseRef> traversal = new ArrayList<>();
        for (int ordinal = first; ; ordinal = ordinal == QuranCanon.TOTAL_VERSES ? 1 : ordinal + 1) {
            if (covered.get(ordinal)) traversal.add(QuranCanon.INSTANCE.fromOrdinal(ordinal));
            if (ordinal == last) break;
        }
        if (traversal.size() != covered.cardinality())
            throw new IllegalArgumentException("Confirmed review proof outside its original traversal");
        return traversal;
    }

    private static String legacyProjection(String precise) {
        if (!precise.startsWith("2|")) throw new IllegalArgumentException("Invalid occurrence evidence");
        List<VerseRef> route = decodeOccurrences(precise);
        return encode(through(route, route.get(route.size()-1)));
    }

    /** Old readers keep a safe subset; new readers verify the two proofs describe the same stop. */
    static String resolveStoredProof(String legacy, String precise) {
        if (legacy != null && legacy.startsWith("2|"))
            throw new IllegalArgumentException("Occurrence evidence must be stored separately");
        if (precise == null) return legacy;
        if (!legacyProjection(precise).equals(legacy))
            throw new IllegalArgumentException("Exact occurrence does not match the legacy coverage");
        return precise;
    }

    static String readStoredProof(SharedPreferences prefs, LocalDate date, ActiveReviewSlots.Slot slot) {
        String suffix = "|" + date + "|" + slot.name();
        return resolveStoredProof(prefs.getString(KEY+suffix,null),
            prefs.getString(OCCURRENCE_KEY+suffix,null));
    }

    static void append(SharedPreferences.Editor edit,LocalDate date,ActiveReviewSlots.Slot slot,String proof){
        if(proof==null)return; // Historical callers retain their receipts, not invented coverage.
        String suffix = "|" + date + "|" + slot.name();
        if (proof.startsWith("2|")) {
            edit.putString(KEY+suffix, legacyProjection(proof)).putString(OCCURRENCE_KEY+suffix, proof);
        } else {
            decode(proof);
            edit.putString(KEY+suffix,proof).remove(OCCURRENCE_KEY+suffix);
        }
    }

    static String summary(SharedPreferences prefs,ActiveReviewSlots slots,EligibleCorpus corpus,LocalDate today){
        BitSet acquired=new BitSet(LIMIT),covered=new BitSet(LIMIT);
        for(com.quransafeguard.hifz.core.VerseRange range:corpus.getRanges())
            acquired.set(GeometryRepository.ordinal(range.getStart()),GeometryRepository.ordinal(range.getEndInclusive())+1);
        int proofs=0,unknown=0;
        for(int offset=9;offset>=0;offset--){
            LocalDate day=today.minusDays(offset);
            for(ActiveReviewSlots.Slot slot:ActiveReviewSlots.Slot.values()){
                if(slots.receipt(day,slot)==null)continue;
                String raw=readStoredProof(prefs,day,slot);
                if(raw==null){unknown++;continue;}
                covered.or(decode(raw));proofs++;
            }
        }
        covered.and(acquired);
        if(proofs==0)return "Couverture sur 10 jours : historique non mesuré";
        String result = "Couverture confirmée sur 10 jours : " + covered.cardinality()
            + "/" + acquired.cardinality() + " versets";
        if (unknown > 0) return result + " · " + unknown + " séance(s) ancienne(s) non mesurée(s)";
        if (!today.minusDays(9).isBefore(slots.programmeStart()) && !covered.equals(acquired))
            return result + " · rotation incomplète sur les dix derniers jours";
        return result;
    }
}

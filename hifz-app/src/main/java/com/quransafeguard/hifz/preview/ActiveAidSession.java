package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.SharedPreferences;
import com.quransafeguard.hifz.core.VerseRef;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.nio.charset.StandardCharsets;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Durable record of assisted words actually painted, then settled only against
 * the existing, user-confirmed review coverage. Receipt and cursor remain independent.
 * Idempotent repair on reopening after a process death.
 */
final class ActiveAidSession {
    static final String PREFIX="activeAidPaintedV1|";
    private final SharedPreferences prefs;
    private final RecitationJournalStore journal;
    ActiveAidSession(Context context){
        prefs=context.getSharedPreferences("quran_hifz_preview_v1",Context.MODE_PRIVATE);
        journal=new RecitationJournalStore(context);
    }
    static String session(LocalDate date,ActiveReviewSlots.Slot slot){return "active|"+date+"|"+slot.name();}

    private static String exposureId(String session,Word word){
        return UUID.nameUUIDFromBytes((session+"|aid|"+word.page+"|"+word.surah+"|"+word.ayah+"|"+word.index)
            .getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Reject damaged or forged staged records before replacing any backup store. */
    static void validateStaged(String key,String raw,java.util.function.Predicate<Word> validWord){
        if(!key.startsWith(PREFIX))throw new IllegalArgumentException("Invalid assistance key");
        String[] parts=key.substring(PREFIX.length()).split("\\|",-1);
        if(parts.length!=3||!"active".equals(parts[0]))throw new IllegalArgumentException("Invalid assistance session");
        String session=session(LocalDate.parse(parts[1]),ActiveReviewSlots.Slot.valueOf(parts[2]));
        if(!key.equals(PREFIX+session))throw new IllegalArgumentException("Noncanonical assistance key");
        Set<Word> seen=new HashSet<>();
        for(Event e:RecitationJournalStore.decode(raw)){
            if(e.type!=Type.ASSISTED_EXPOSURE||!session.equals(e.session)||e.word==null
                    ||!exposureId(session,e.word).equals(e.id)||!seen.add(e.word)||!validWord.test(e.word))
                throw new IllegalArgumentException("Invalid staged assistance evidence");
        }
    }

    void recordPainted(LocalDate date,ActiveReviewSlots.Slot slot,Collection<Word> words){
        if(words.isEmpty())return;
        String session=session(date,slot),key=PREFIX+session;
        List<Event> staged=new ArrayList<>(RecitationJournalStore.decode(prefs.getString(key,"")));
        Set<Word> seen=new HashSet<>();
        for(Event e:staged)seen.add(e.word);
        Instant now=Instant.now();
        boolean changed=false;
        for(Word word:words)if(seen.add(word)){
            changed=true;
            String id=exposureId(session,word);
            staged.add(Event.exposure(id,session,now,word));
        }
        if(changed&&!prefs.edit().putString(key,RecitationJournalStore.encode(staged)).commit())
            throw new IllegalStateException("Unable to persist assistance evidence");
    }

    /** Never infer coverage from a visit, timer, Tracker position or a missing receipt. */
    void reconcile(){
        ActiveReviewSlots slots=new ActiveReviewSlots(prefs);
        for(String key:new ArrayList<>(prefs.getAll().keySet())){
            if(!key.startsWith(PREFIX))continue;
            String[] parts=key.substring(PREFIX.length()).split("\\|",-1);
            if(parts.length!=3||!"active".equals(parts[0]))continue;
            LocalDate date=LocalDate.parse(parts[1]);
            ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.valueOf(parts[2]);
            if(slots.receipt(date,slot)==null)continue;
            String proof=prefs.getString(ActiveReviewCoverage.KEY+"|"+date+"|"+slot.name(),null);
            if(proof==null)continue;
            BitSet covered=ActiveReviewCoverage.decode(proof);
            List<Event> valid=new ArrayList<>();
            for(Event e:RecitationJournalStore.decode(prefs.getString(key,"")))
                if(e.type==Type.ASSISTED_EXPOSURE&&e.session.equals(session(date,slot))
                    &&covered.get(GeometryRepository.ordinal(new VerseRef(e.word.surah,e.word.ayah))))
                    valid.add(e);
            if(!valid.isEmpty()&&!journal.append(valid))throw new IllegalStateException("Unable to settle assistance");
            // Journal write is idempotent, so process death between these commits is safe.
            prefs.edit().remove(key).commit();
        }
    }
}

package com.quransafeguard.hifz.preview;

import java.time.Instant;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

public final class RecitationJournalStoreTest {
    private final Instant t=Instant.parse("2026-12-07T06:00:00Z");
    private final Word word=new Word(2,2,1,1);
    private Event signal(String id,boolean uncertain){
        return Event.voice(id,"s1","ACTIVE_REVIEW",t,word,Category.WRONG_WORD,uncertain,false);
    }
    @Test public void legacyEmptyAndProcessRestart() {
        InMemoryPrefs disk=new InMemoryPrefs();
        RecitationJournalStore store=new RecitationJournalStore(disk,w->w.equals(word));
        assertTrue(store.events().isEmpty());
        assertTrue(store.append(Arrays.asList(signal("a",false),signal("b",true))));
        store=new RecitationJournalStore(disk,w->w.equals(word));
        assertEquals(2,store.snapshot(t).unverified);
        assertTrue(store.snapshot(t).assistance.isEmpty());
        assertTrue(store.retainExamined(Collections.singletonList("a"),"s1","ACTIVE_REVIEW",t.plusSeconds(1)));
        assertEquals(Integer.valueOf(3),store.snapshot(t.plusSeconds(1)).assistance.get(word));
        assertEquals(1,store.snapshot(t.plusSeconds(1)).unverified);
    }
    @Test public void retryIsIdempotentAndRejectDoesNotEraseHistory(){
        InMemoryPrefs disk=new InMemoryPrefs();
        RecitationJournalStore store=new RecitationJournalStore(disk,w->true);
        Event e=Event.manual("a","s1","ACTIVE_REVIEW",t,word,Category.OMITTED_WORD);
        assertTrue(store.append(Collections.singletonList(e)));
        assertTrue(store.append(Collections.singletonList(e)));
        assertEquals(1,store.events().size());
        assertTrue(store.append(Collections.singletonList(Event.decision("b","s2","ACTIVE_REVIEW",t.plusSeconds(1),"a",Verdict.REJECTED))));
        assertEquals(2,store.events().size());
        assertTrue(store.snapshot(t.plusSeconds(2)).assistance.isEmpty());
    }
    @Test public void invalidBatchDoesNotWriteAnything(){
        InMemoryPrefs disk=new InMemoryPrefs();
        RecitationJournalStore store=new RecitationJournalStore(disk,w->true);
        assertTrue(store.append(Collections.singletonList(signal("a",false))));
        String before=disk.getString(RecitationJournalStore.KEY,"");
        try{store.append(Arrays.asList(signal("b",false),signal("a",true)));fail();}
        catch(IllegalArgumentException expected){}
        assertEquals(before,disk.getString(RecitationJournalStore.KEY,""));
    }
    @Test public void uncertainCannotBeBulkRetained(){
        RecitationJournalStore store=new RecitationJournalStore(new InMemoryPrefs(),w->true);
        assertTrue(store.append(Collections.singletonList(signal("a",true))));
        try{store.retainExamined(Collections.singletonList("a"),"s1","ACTIVE_REVIEW",t.plusSeconds(1));fail();}
        catch(IllegalArgumentException expected){}
        assertEquals(1,store.events().size());
        assertTrue(store.snapshot(t.plusSeconds(1)).assistance.isEmpty());
    }
    @Test public void canonicalWordValidationFailsClosed(){
        RecitationJournalStore store=new RecitationJournalStore(new InMemoryPrefs(),w->false);
        try{store.append(Collections.singletonList(signal("a",false)));fail();}
        catch(IllegalArgumentException expected){}
        assertTrue(store.events().isEmpty());
    }
    @Test public void backupRoundtripAndMachineVerdictCannotBePromoted(){
        String raw=RecitationJournalStore.encode(Collections.singletonList(signal("a",false)));
        assertEquals(raw,RecitationJournalStore.encode(RecitationJournalStore.decode(raw)));
        try{RecitationJournalStore.decode(raw.replace("SIGNALLED","RETAINED"));fail();}
        catch(IllegalArgumentException expected){}
    }
    @Test public void historicalSnapshotDoesNotApplyFutureDecision(){
        Snapshot s=project(Arrays.asList(signal("a",false),Event.decision("b","s1","ACTIVE_REVIEW",t.plusSeconds(5),"a",Verdict.RETAINED)),t);
        assertEquals(1,s.unverified);assertTrue(s.assistance.isEmpty());
    }
}

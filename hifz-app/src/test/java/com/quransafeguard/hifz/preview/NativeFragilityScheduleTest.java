package com.quransafeguard.hifz.preview;

import org.junit.Test;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.Instant;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;
import java.util.*;
import static org.junit.Assert.*;

public class NativeFragilityScheduleTest {
    @Test public void twoDistinctLaterSessionsAndNoDuplicateCredit(){
        long morning=NativeFragilitySchedule.sessionOrder("active|2026-12-15|MORNING");
        long evening=NativeFragilitySchedule.sessionOrder("active|2026-12-15|EVENING");
        long next=NativeFragilitySchedule.sessionOrder("active|2026-12-16|MORNING");
        Map<Integer,NativeFragilitySchedule.Entry> rows=new TreeMap<>();
        rows.put(5,new NativeFragilitySchedule.Entry(morning,morning,2));
        assertFalse(NativeFragilitySchedule.recall(rows,5,morning));
        assertTrue(NativeFragilitySchedule.recall(rows,5,evening));
        assertEquals(1,rows.get(5).remaining);
        assertFalse(NativeFragilitySchedule.recall(rows,5,evening));
        rows=NativeFragilitySchedule.decode(NativeFragilitySchedule.encode(rows));
        assertTrue(NativeFragilitySchedule.recall(rows,5,next));
        assertTrue(rows.isEmpty());
    }
    @Test public void maskedReadingSchedulesConfirmedNativeFaultsAndExcludesGaps() throws Exception {
        Map<Integer,NativeFragilitySchedule.Entry> rows=new TreeMap<>();
        long morning=NativeFragilitySchedule.sessionOrder("active|2026-12-15|MORNING");
        Word word=new Word(1,1,1,1);
        JSONObject loc=new JSONObject().put("surah",1).put("ayah",1).put("word",1);
        Event gap=Event.voice("gap","reading|2026-12-15|1","READING",Instant.EPOCH,word,
            Category.NATIVE_PRONUNCIATION,true,false).sessionOnlyVoice().withVoiceEngine(CARRYOVER_ENGINE)
            .withNativeDiagnostics(new JSONArray().put(new JSONObject().put("location",loc)
                .put("reviewState","unverified_recognition")).toString(),1);
        Event fault=Event.voice("fault","reading|2026-12-15|1","READING",Instant.EPOCH,word,
            Category.NATIVE_PRONUNCIATION,false,false).sessionOnlyVoice().withVoiceEngine(CARRYOVER_ENGINE)
            .withNativeDiagnostics(new JSONArray().put(new JSONObject().put("location",loc)
                .put("source","quran_tarteel").put("category","normal").put("operation","replace")).toString(),1);
        assertFalse(NativeFragilitySchedule.schedule(rows,gap,morning));
        assertTrue(NativeFragilitySchedule.schedule(rows,fault,morning));
        assertFalse(NativeFragilitySchedule.schedule(rows,fault,morning));
        assertFalse(NativeFragilitySchedule.recall(rows,1,morning));
        assertTrue(NativeFragilitySchedule.recall(rows,1,morning+1));
        assertFalse(NativeFragilitySchedule.recall(rows,1,morning+1));
        assertTrue(NativeFragilitySchedule.recall(rows,1,morning+2));
        assertTrue(rows.isEmpty());
    }
}

package com.quransafeguard.hifz.preview;

import org.junit.Test;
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
}

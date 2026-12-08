package com.quransafeguard.hifz.preview;

import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

public final class PhoneticTakeReferenceTest {
    private JSONObject ref(int page,int[][] words)throws Exception{
        JSONArray a=new JSONArray();
        for(int[] w:words)a.put(new JSONArray().put(w[0]).put(w[1]).put(w[2]));
        return new JSONObject().put("version",1).put("page",page).put("words",a);
    }
    @Test public void referenceRoundTripsWithoutProgressData()throws Exception{
        PhoneticTakeReference r=PhoneticTakeReference.decode(ref(2,new int[][]{{2,1,1},{2,1,2},{2,2,1}}));
        assertEquals(2,r.page);
        assertEquals(Arrays.asList(Arrays.asList(2,1),Arrays.asList(2,2)),r.verses());
        assertEquals(r.words,PhoneticTakeReference.decode(r.encode()).words);
        assertEquals(new Word(2,2,1,2),r.words.get(1));
        assertEquals(3,r.encode().length());
        assertNull(PhoneticTakeReference.fromCompleted(null,null));
    }
    @Test(expected=IllegalArgumentException.class) public void wordGapRejected()throws Exception{
        PhoneticTakeReference.decode(ref(2,new int[][]{{2,1,1},{2,1,3}}));
    }
    @Test(expected=IllegalArgumentException.class) public void midVerseStartRejected()throws Exception{
        PhoneticTakeReference.decode(ref(2,new int[][]{{2,1,2}}));
    }
    @Test(expected=IllegalArgumentException.class) public void skippedVerseRejected()throws Exception{
        PhoneticTakeReference.decode(ref(2,new int[][]{{2,1,1},{2,3,1}}));
    }
}

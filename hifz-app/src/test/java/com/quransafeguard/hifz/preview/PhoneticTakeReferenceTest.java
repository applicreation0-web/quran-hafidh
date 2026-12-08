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
    private JSONObject multi(int[][] words)throws Exception{
        JSONArray a=new JSONArray();
        for(int[] w:words)a.put(new JSONArray().put(w[0]).put(w[1]).put(w[2]).put(w[3]));
        return new JSONObject().put("version",2).put("page",words[0][0]).put("words",a);
    }
    @Test public void multipageReferencePreservesExactWordOwnership()throws Exception{
        for(int count:new int[]{2,5,10,20}){
            int[][] words=new int[count*2][4];
            for(int i=0;i<count;i++){
                words[2*i]=new int[]{2+i,2,1+i,1};
                words[2*i+1]=new int[]{2+i,2,1+i,2};
            }
            PhoneticTakeReference r=PhoneticTakeReference.decode(multi(words));
            assertEquals(count,r.pages.size());assertEquals(count,r.verses().size());
            assertEquals(r.words,PhoneticTakeReference.decode(r.encode()).words);
            for(int i=0;i<count;i++)assertEquals(new Word(2+i,2,1+i,2),r.resolve(2,1+i,2));
            assertNull(r.resolve(2,count+1,1));
        }
    }
    @Test public void verseCrossingPageKeepsItsWordIndex()throws Exception{
        PhoneticTakeReference r=PhoneticTakeReference.decode(multi(new int[][]{{2,2,1,1},{3,2,1,2},{3,2,2,1}}));
        assertEquals(new Word(3,2,1,2),r.resolve(2,1,2));
        assertEquals(2,r.verses().size());
    }
    @Test(expected=IllegalArgumentException.class) public void reversePageRejected()throws Exception{
        PhoneticTakeReference.decode(multi(new int[][]{{4,2,1,1},{3,2,2,1}}));
    }
    @Test(expected=IllegalArgumentException.class) public void missingPageRejected()throws Exception{
        PhoneticTakeReference.decode(multi(new int[][]{{2,2,1,1},{4,2,2,1}}));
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

package com.quransafeguard.hifz.preview;
import java.util.ArrayDeque;
import java.util.Queue;
import org.junit.Test;
import static org.junit.Assert.*;
public final class VoicePcmBatchTest {
    @Test public void normalFrameDoesNotWaitForMoreAudio(){
        Queue<byte[]> q=new ArrayDeque<>();
        byte[] first={1,2};q.add(new byte[]{3,4});
        assertSame(first,VoicePcmBatch.coalesce(first,q));
        assertEquals(1,q.size());
    }
    @Test public void backlogPreservesExactBytesIncludingShortFinalFrame(){
        Queue<byte[]> q=new ArrayDeque<>();
        q.add(new byte[]{3,4});q.add(new byte[]{5,6});q.add(new byte[]{7,8});
        q.add(new byte[]{9,10});
        assertArrayEquals(new byte[]{1,2,3,4,5,6,7,8},VoicePcmBatch.coalesce(new byte[]{1,2},q));
        assertArrayEquals(new byte[]{9,10},q.remove());
        assertTrue(q.isEmpty());
    }
    @Test public void fullColdStartBufferDrainsInOrderWithoutLoss(){
        Queue<byte[]> q=new ArrayDeque<>();
        for(int i=0;i<1500;i++)q.add(new byte[]{(byte)i,(byte)(i>>>8)});
        int i=0;
        while(!q.isEmpty()){
            byte[] chunk=VoicePcmBatch.coalesce(q.remove(),q);
            for(int j=0;j<chunk.length;j+=2){
                assertEquals(i,(chunk[j]&255)|((chunk[j+1]&255)<<8));i++;
            }
        }
        assertEquals(1500,i);
    }
}

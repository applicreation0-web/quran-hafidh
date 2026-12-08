package com.quransafeguard.hifz.preview;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PhoneticCapturePriorityTest {
    @Test public void cancelsBeforeLiveAndIgnoresStaleOwners(){
        PhoneticCapturePriority gate=new PhoneticCapturePriority();
        Object a=new Object(),b=new Object(),review=new Object(),next=new Object();
        int[] cancels={0};
        for(int i=0;i<10000;i++){
            assertTrue(gate.openReview(review,()->cancels[0]++));
            assertTrue(gate.ownsReview(review));
            assertFalse(gate.openReview(next,()->fail("duplicate review")));
            gate.captureStarting(a);
            assertFalse(gate.ownsReview(review));
            assertFalse(gate.openReview(next,()->fail("capture active")));
            gate.captureStarting(b);
            gate.captureEnded(a);
            assertFalse(gate.openReview(next,()->fail("second capture active")));
            gate.captureEnded(b);
            assertTrue(gate.openReview(next,()->{}));
            gate.closeReview(review);
            assertTrue(gate.ownsReview(next));
            gate.closeReview(next);
        }
        assertEquals(10000,cancels[0]);
    }
    @Test public void cancellationFailureNeverBlocksCapture(){
        PhoneticCapturePriority gate=new PhoneticCapturePriority();
        Object capture=new Object(),review=new Object();
        assertTrue(gate.openReview(review,()->{throw new IllegalStateException();}));
        gate.captureStarting(capture);
        assertFalse(gate.ownsReview(review));
        assertFalse(gate.openReview(review,()->{}));
        gate.captureEnded(capture);
        assertTrue(gate.openReview(review,()->{}));
    }
}

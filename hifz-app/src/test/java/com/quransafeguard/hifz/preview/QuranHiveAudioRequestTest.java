package com.quransafeguard.hifz.preview;

import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public final class QuranHiveAudioRequestTest {
    @Test public void delayedOldTransferDoesNotQueueTheNewWord() throws Exception {
        var old=new QuranHiveAudioRequest();
        var recent=new QuranHiveAudioRequest();
        CountDownLatch oldStarted=new CountDownLatch(1), oldCanExit=new CountDownLatch(1);
        CountDownLatch socketClosed=new CountDownLatch(1), newestStarted=new CountDownLatch(1);
        CountDownLatch oldExited=new CountDownLatch(1);
        AtomicBoolean staleResultAllowed=new AtomicBoolean();
        old.bind(socketClosed::countDown);
        old.start(()->{
            oldStarted.countDown();
            try{
                // Model an old socket close that is delayed even after interruption.
                for(;;)try{oldCanExit.await();break;}catch(InterruptedException ignored){}
                old.checkActive();
                staleResultAllowed.set(true);
            }catch(InterruptedIOException inactive){/* no word is published */}
            finally{oldExited.countDown();}
        });
        try{
            assertTrue(oldStarted.await(2,TimeUnit.SECONDS));
            old.cancel();
            recent.start(newestStarted::countDown);
            assertTrue("New request must start while old is still stuck",newestStarted.await(2,TimeUnit.SECONDS));
            assertTrue("Underlying cancellation callback is invoked",socketClosed.await(2,TimeUnit.SECONDS));
            assertEquals(1,oldExited.getCount());
        }finally{oldCanExit.countDown();old.cancel();recent.cancel();}
        assertTrue(oldExited.await(2,TimeUnit.SECONDS));
        assertFalse("A cancelled request cannot publish a successful stale result",staleResultAllowed.get());
    }

    @Test public void cancellationClosesLateRegistrationOnce() throws Exception {
        var request=new QuranHiveAudioRequest();
        CountDownLatch cleanup=new CountDownLatch(1);
        AtomicInteger calls=new AtomicInteger();
        request.cancel();
        try{
            request.bind(()->{calls.incrementAndGet();cleanup.countDown();});
            fail("A cancelled request must reject late connection registration");
        }catch(InterruptedIOException cancelled){/* expected */}
        request.cancel();
        assertTrue(cleanup.await(2,TimeUnit.SECONDS));
        assertEquals(1,calls.get());
    }

    @Test public void anOldStreamingBodyStopsAtTheNextRead() throws Exception {
        var request=new QuranHiveAudioRequest();
        AtomicInteger reads=new AtomicInteger();
        InputStream input=new InputStream(){
            @Override public int read(){throw new AssertionError();}
            @Override public int read(byte[] b,int off,int len){
                if(reads.incrementAndGet()>1)throw new AssertionError("A cancelled body was read again");
                request.cancel();
                return 32;
            }
        };
        try{
            QuranHiveWordReference.readAtMost(input,1024,request);
            fail("Partial response must not be used, even if the body remained readable");
        }catch(InterruptedIOException cancelled){assertEquals(1,reads.get());}
    }
}

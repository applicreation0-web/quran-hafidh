package com.quransafeguard.hifz.preview;

import java.io.InterruptedIOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** A replaced reference cannot delay the active one or publish a stale playback.
 * Transport cleanup is best-effort on a worker; no connection is closed on the UI thread.
 */
final class QuranHiveAudioRequest {
    private static final ExecutorService WORKERS=Executors.newCachedThreadPool(work->{
        Thread thread=new Thread(work,"Haafidh-word-reference");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean cancelled;
    private Runnable closeTransport;
    private Future<?> worker;

    synchronized void start(Runnable task){
        if(!cancelled&&worker==null)worker=WORKERS.submit(()->{if(!cancelled)task.run();});
    }

    void checkActive() throws InterruptedIOException {
        if(cancelled||Thread.currentThread().isInterrupted())
            throw new InterruptedIOException("Word reference superseded");
    }

    void bind(Runnable close) throws InterruptedIOException {
        synchronized(this){
            if(!cancelled){closeTransport=close;return;}
        }
        WORKERS.execute(close);
        throw new InterruptedIOException("Word reference superseded");
    }

    synchronized void unbind(Runnable close){
        if(closeTransport==close)closeTransport=null;
    }

    void cancel(){
        Runnable close;
        Future<?> task;
        synchronized(this){
            if(cancelled)return;
            cancelled=true;
            close=closeTransport;closeTransport=null;
            task=worker;
        }
        if(task!=null)task.cancel(true);
        if(close!=null)WORKERS.execute(close);
    }
}

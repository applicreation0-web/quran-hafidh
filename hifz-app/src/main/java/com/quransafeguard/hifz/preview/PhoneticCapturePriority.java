package com.quransafeguard.hifz.preview;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Main-thread arbitration only: cancellation cannot block the live tracker.
 * No engine, geometry, audio, or learning dependencies. */
final class PhoneticCapturePriority {
    private final Set<Object> captures=Collections.newSetFromMap(new IdentityHashMap<>());
    private Object reviewOwner;
    private Runnable revoke;
    static final PhoneticCapturePriority PROCESS=new PhoneticCapturePriority();
    boolean openReview(Object owner,Runnable cancellation){
        if(owner==null||cancellation==null||!captures.isEmpty()||reviewOwner!=null)return false;
        reviewOwner=owner;revoke=cancellation;return true;
    }
    void closeReview(Object owner){
        if(reviewOwner==owner){reviewOwner=null;revoke=null;}
    }
    void captureStarting(Object owner){
        captures.add(owner);
        Runnable cancel=revoke;
        reviewOwner=null;revoke=null;
        if(cancel!=null)try{cancel.run();}catch(RuntimeException ignored){/* never block live start */}
    }
    void captureEnded(Object owner){captures.remove(owner);}
    boolean ownsReview(Object owner){return owner!=null&&reviewOwner==owner&&captures.isEmpty();}
}

package com.quransafeguard.phonetic;

import java.util.*;
import static com.quransafeguard.phonetic.DeferredPageGate.*;

public final class DeferredPageGateStress {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        DeferredPageGate gate=new DeferredPageGate();
        String take=UUID.randomUUID().toString();
        Word a=new Word(2,2,1,1),b=new Word(2,2,1,2),c=new Word(2,2,2,1);
        List<Word> page=Arrays.asList(a,b,c);
        Word wrongPage=new Word(3,2,2,1),wrongWord=new Word(2,2,3,1);
        check(gate.begin(take,2,page,page,false,true)==null);
        check(gate.begin(take,2,page,page,true,false)==null);
        check(gate.begin(take,2,page,Arrays.asList(a,b),true,true)==null);
        check(gate.begin(take,2,Arrays.asList(a,b,wrongPage),Arrays.asList(a,b,wrongPage),true,true)==null);
        check(gate.begin(take,2,Arrays.asList(b,c),Arrays.asList(b,c),true,true)==null);
        check(gate.begin(take,2,Arrays.asList(a,c,b),Arrays.asList(a,c,b),true,true)==null);
        for(int i=0;i<10000;i++){
            Ticket t=gate.begin(take,2,page,page,true,true);
            check(t!=null&&gate.accepts(t,a)&&gate.accepts(t,c));
            check(!gate.accepts(t,wrongPage)&&!gate.accepts(t,wrongWord));
            check(gate.begin(take,2,page,page,true,true)==null);
            check(gate.captureStarting()==t&&gate.isCaptureActive());
            check(!gate.accepts(t,a));
            gate.captureEnded();
            check(!gate.accepts(t,a));
            check(gate.begin(take,2,page,page,true,true)==null);
            gate.workerExited(t);
            Ticket next=gate.begin(take,2,page,page,true,true);
            check(next!=null&&!gate.accepts(t,a)&&gate.accepts(next,a));
            gate.workerExited(t); // late exit from previous worker cannot cancel current
            check(gate.accepts(next,b));
            gate.workerExited(next);
            check(!gate.accepts(next,c));
        }
        System.out.println("PASS: 10,000 capture/cancel/restart cycles; scope, stale callbacks and worker ownership");
    }
}

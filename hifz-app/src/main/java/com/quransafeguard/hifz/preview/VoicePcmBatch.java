package com.quransafeguard.hifz.preview;

import java.io.ByteArrayOutputStream;
import java.util.Queue;

/** Preserve exact PCM ordering. Normal live input stays at 80 ms.
 * Coalesce at most four frames only when a backlog has already accumulated. */
final class VoicePcmBatch {
    private VoicePcmBatch(){}
    static byte[] coalesce(byte[] first,Queue<byte[]> remaining){
        if(remaining.size()<3)return first;
        ByteArrayOutputStream out=new ByteArrayOutputStream(first.length*4);
        out.write(first,0,first.length);
        for(int i=0;i<3;i++){
            byte[] next=remaining.poll();
            if(next==null)break;
            out.write(next,0,next.length);
        }
        return out.toByteArray();
    }
}

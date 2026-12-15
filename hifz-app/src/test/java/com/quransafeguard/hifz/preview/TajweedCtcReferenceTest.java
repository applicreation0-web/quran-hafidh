package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class TajweedCtcReferenceTest {
    private static final int C = TajweedCtcReference.CLASSES;
    private static float[] head(int frames) {
        float[] h = new float[frames*C];
        Arrays.fill(h, Float.NEGATIVE_INFINITY);
        for (int t=0;t<frames;t++) {
            h[t*C]=(float)Math.log(.2);
            h[t*C+1]=(float)Math.log(.1);
            h[t*C+2]=(float)Math.log(.4);
            h[t*C+3]=(float)Math.log(.3);
        }
        return h;
    }

    private static double enumerate(float[] h,int frames,int[] target,boolean fold,int t,
                                    int previous,int matched,double mass) {
        if(t==frames) return matched==target.length?mass:0;
        double total=0;
        for(int raw=0;raw<4;raw++) {
            int k=fold&&raw==1?0:raw;
            int m=matched;
            if(k!=0&&k!=previous) {
                if(m==target.length||target[m]!=k)continue;
                m++;
            }
            total+=enumerate(h,frames,target,fold,t+1,k,m,mass*Math.exp(h[t*C+raw]));
        }
        return total;
    }

    @Test public void exactAgainstEnumeratedPaths() {
        for(int frames=1;frames<=5;frames++) for(boolean fold:new boolean[]{false,true})
            for(int[] path:new int[][]{{},{2},{2,2},{2,3},{3,2,3}}) {
                float[] h=head(frames);
                double brute=enumerate(h,frames,path,fold,0,-1,0,1);
                assertEquals(Math.log(brute),
                    TajweedCtcReference.likelihood(h,frames,path,fold),1e-10);
            }
    }

    @Test public void repeatedUnitRequiresBlank() {
        assertEquals(Double.NEGATIVE_INFINITY,
            TajweedCtcReference.likelihood(head(2),2,new int[]{2,2},false),0.0);
    }

    @Test public void fusionPrecedesClipping() {
        assertEquals(5.0,TajweedCtcReference.fused(50,-40,.5,-30,30),1e-12);
        assertEquals(30.0,TajweedCtcReference.fused(60,40,.5,-30,30),1e-12);
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectReferenceWordBar() {
        TajweedCtcReference.likelihood(head(1),1,new int[]{1},false);
    }
}

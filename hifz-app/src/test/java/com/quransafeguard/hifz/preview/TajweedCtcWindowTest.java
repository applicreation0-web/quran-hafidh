package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.util.Random;
import static org.junit.Assert.*;

public class TajweedCtcWindowTest {
    @Test public void exactForSubstitutionDeletionInsertionAndAllEdges(){
        Random random=new Random(75);
        int[] p={3,3,31,5,32,8};
        for(boolean fold:new boolean[]{false,true}){
            for(int frames:new int[]{0,3,9,24}){
                float[] h=new float[frames*38];
                for(int i=0;i<h.length;i++)h[i]=-random.nextFloat()*12;
                TajweedCtcWindow window=new TajweedCtcWindow(h,frames,p,fold);
                assertEquals(TajweedCtcReference.likelihood(h,frames,p,fold),window.baseline(),1e-9);
                for(int start=0;start<=p.length;start++)for(int end=start;end<=p.length;end++){
                    for(int[] replacement:new int[][]{ {},{3},{31},{5,5},{8,32,3} }){
                        int[] q=new int[p.length-(end-start)+replacement.length];
                        System.arraycopy(p,0,q,0,start);
                        System.arraycopy(replacement,0,q,start,replacement.length);
                        System.arraycopy(p,end,q,start+replacement.length,p.length-end);
                        assertEquals("window "+start+":"+end,TajweedCtcReference.likelihood(h,frames,q,fold),
                            window.alternative(start,end,replacement),1e-9);
                    }
                }
            }
        }
    }
    @Test public void vendorSiteInventory(){
        java.util.List<TajweedOfficialSites.Site> sites=TajweedOfficialSites.enumerate(new int[]{3,31,30,4,34});
        assertEquals(2,sites.size());
        assertEquals(0,sites.get(0).start);
        assertEquals(2,sites.get(0).end);
        assertEquals(3,sites.get(1).start);
        assertTrue(sites.get(0).alternatives.stream().anyMatch(a->a.rule.equals("short_to_long")));
        assertTrue(sites.get(1).alternatives.stream().anyMatch(a->a.rule.equals("long_to_short")));
        assertTrue(TajweedOfficialSites.enumerate(new int[]{3}).get(0).alternatives.stream().anyMatch(a->a.rule.equals("vowel_ins")));
        assertFalse(sites.get(0).alternatives.stream().anyMatch(a->a.rule.equals("insertion")));
    }
}

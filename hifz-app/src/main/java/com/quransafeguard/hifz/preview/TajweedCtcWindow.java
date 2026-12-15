package com.quransafeguard.hifz.preview;

import java.util.Arrays;

/** Exact unbanded window join for the documented CTC likelihood.
 * The unchanged prefix/suffix are evaluated once, with no pruning.
 * No confidence threshold, no word matching, no new acoustic model.
 */
final class TajweedCtcWindow {
    private static final double NEG=Double.NEGATIVE_INFINITY;
    private static final int C=TajweedCtcReference.CLASSES;
    private final int[] path;
    private final int frames,states;
    private final double[][] emissions,forward,backward;

    TajweedCtcWindow(float[] head,int frames,int[] path,boolean foldWordBar){
        if(frames<0||head.length!=(long)frames*C)throw new IllegalArgumentException("CTC shape");
        this.path=path.clone();this.frames=frames;states=2*path.length+1;
        for(int p:path)validateToken(p);
        emissions=new double[frames][C];
        for(int t=0;t<frames;t++){
            for(int c=0;c<C;c++){
                double v=head[t*C+c];
                if(Double.isNaN(v)||v==Double.POSITIVE_INFINITY)throw new IllegalArgumentException("CTC value");
                emissions[t][c]=v;
            }
            if(foldWordBar)emissions[t][0]=add(emissions[t][0],emissions[t][1]);
        }
        // forward[t] is the mass after exactly t frames.
        forward=new double[frames+1][states];
        backward=new double[frames+1][states];
        Arrays.fill(forward[0],NEG);forward[0][0]=0;
        for(int t=1;t<=frames;t++){
            for(int s=0;s<states;s++){
                double v=forward[t-1][s];
                if(s>0)v=add(v,forward[t-1][s-1]);
                if(s>1&&skip(token(s-2),token(s)))v=add(v,forward[t-1][s-2]);
                forward[t][s]=v+emissions[t-1][token(s)];
            }
        }
        Arrays.fill(backward[frames],NEG);
        backward[frames][states-1]=0;
        if(states>1)backward[frames][states-2]=0;
        // backward[t][s] is the mass of frames t..end, after state s at t.
        for(int t=frames-1;t>=0;t--){
            for(int s=0;s<states;s++){
                double v=emissions[t][token(s)]+backward[t+1][s];
                if(s+1<states)v=add(v,emissions[t][token(s+1)]+backward[t+1][s+1]);
                if(s+2<states&&skip(token(s),token(s+2)))
                    v=add(v,emissions[t][token(s+2)]+backward[t+1][s+2]);
                backward[t][s]=v;
            }
        }
    }
    private static void validateToken(int p){if(p<=1||p>=C)throw new IllegalArgumentException("CTC path");}
    private int token(int s){return (s&1)==0?0:path[s/2];}
    private static boolean skip(int from,int to){return to!=0&&from!=to;}
    private static double add(double a,double b){return TajweedCtcReference.logAdd(a,b);}
    double baseline(){return states==1?forward[frames][0]:add(forward[frames][states-1],forward[frames][states-2]);}

    double alternative(int start,int end,int[] replacement){
        if(start<0||end<start||end>path.length)throw new IllegalArgumentException("CTC window");
        for(int p:replacement)validateToken(p);
        int left=2*start,right=left+2*replacement.length;
        int originalRight=2*end,shift=originalRight-right;
        int candidateStates=states-shift;
        // Dynamic region includes the blanks at both ends of the change.
        int width=right-left+1;
        double[] prior=new double[width],next=new double[width];
        Arrays.fill(prior,NEG);if(left==0)prior[0]=0;
        double joined=NEG;
        for(int t=0;t<frames;t++){
            // Count each path exactly once when it first enters the unchanged
            // suffix. This also handles a direct skip over an empty window.
            if(right+1<candidateStates){
                int dest=right+1,unit=candidateToken(dest,left,right,shift,replacement);
                double v=prefixOrWindow(prior,t,dest-1,left);
                if(dest>=2&&skip(candidateToken(dest-2,left,right,shift,replacement),unit))
                    v=add(v,prefixOrWindow(prior,t,dest-2,left));
                joined=add(joined,v+emissions[t][unit]+backward[t+1][dest+shift]);
            }
            for(int j=0;j<width;j++){
                int s=left+j,unit=candidateToken(s,left,right,shift,replacement);
                double v=prior[j];
                if(s>0)v=add(v,prefixOrWindow(prior,t,s-1,left));
                if(s>1&&skip(candidateToken(s-2,left,right,shift,replacement),unit))
                    v=add(v,prefixOrWindow(prior,t,s-2,left));
                next[j]=v+emissions[t][unit];
            }
            double[] swap=prior;prior=next;next=swap;
        }
        if(right==candidateStates-1){
            joined=add(joined,prior[width-1]);
            if(candidateStates>1)joined=add(joined,prefixOrWindow(prior,frames,right-1,left));
        }
        return joined;
    }
    private double prefixOrWindow(double[] row,int t,int state,int left){
        return state<left?forward[t][state]:row[state-left];
    }
    private int candidateToken(int s,int left,int right,int shift,int[] replacement){
        if((s&1)==0)return 0;
        if(s<left)return token(s);
        if(s>right)return token(s+shift);
        return replacement[(s-left)/2];
    }
}

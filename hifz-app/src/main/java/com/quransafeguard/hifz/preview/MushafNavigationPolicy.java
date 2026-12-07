package com.quransafeguard.hifz.preview;

/** Arabic book navigation, independent of UI language and Android layout direction.
 * A rightward finger movement turns the current leaf to the right, revealing
 * the next canonical page to its left. Page numbers themselves never reverse.
 */
final class MushafNavigationPolicy {
    private MushafNavigationPolicy() {}

    static int swipeDelta(float dx,float dy,float threshold) {
        if(!Float.isFinite(dx)||!Float.isFinite(dy)||!Float.isFinite(threshold)||threshold<=0)
            return 0;
        if(Math.abs(dx)<threshold || Math.abs(dx)<=Math.abs(dy)*1.35f)return 0;
        return dx>0?1:-1;
    }

    /** Zero means no move. The caller remains responsible for its session scope. */
    static int boundedPage(int current,int delta,int first,int last) {
        if(first<1||last>604||first>last||current<first||current>last
                ||delta<-1||delta>1)throw new IllegalArgumentException("Invalid page navigation");
        return Math.max(first,Math.min(last,current+delta));
    }
}

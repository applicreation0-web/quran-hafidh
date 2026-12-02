package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Refrain visual rail, using the same GRAPHIC vocabulary as Atlas:
 * horizontal axis, circular nodes and concentric selection rings.
 * Mnemonic labels derive from the indexed neighbouring Quran verses.
 * Never load, quote, or infer any Atlas titles to build a refrain label.
 * Read-only navigation: no Hifz progress, timing or preferences writes.
 */
final class RefrainTimeline {
    private RefrainTimeline() {}
    interface OnSelect { void selected(String verse); }

    static final class State {
        int selected=-1;
        boolean open;
        final Set<String> stations=new HashSet<>(),nodes=new HashSet<>();
        State(Bundle saved) {
            if(saved==null)return;
            selected=saved.getInt("friseSelected",-1);
            open=saved.getBoolean("friseOpen",false);
            ArrayList<String> s=saved.getStringArrayList("friseStations");
            ArrayList<String> n=saved.getStringArrayList("friseNodes");
            if(s!=null)stations.addAll(s);
            if(n!=null)nodes.addAll(n);
        }
        void save(Bundle out){
            out.putInt("friseSelected",selected);
            out.putBoolean("friseOpen",open);
            out.putStringArrayList("friseStations",new ArrayList<>(stations));
            out.putStringArrayList("friseNodes",new ArrayList<>(nodes));
        }
    }

    private static final class Marks extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int count,slot;
        private int current;
        Marks(Activity a,int count,int slot,int selected){
            super(a);this.count=count;this.slot=slot;current=selected;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void select(int i){current=i;invalidate();} // No E-Ink animation or full QCF refresh.
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            float y=Ui.dp(getContext(),33),half=slot/2f;
            paint.setColor(Ui.INK);
            paint.setStrokeWidth(Math.max(1,Ui.dp(getContext(),1)));
            if(count>1){
                paint.setStyle(Paint.Style.STROKE);
                c.drawLine(half,y,(count-1)*slot+half,y,paint);
            }
            for(int i=0;i<count;i++){
                float x=i*slot+half;
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(x,y,Ui.dp(getContext(),i==current?8:4),paint);
                if(i==current){
                    paint.setStyle(Paint.Style.STROKE);
                    c.drawCircle(x,y,Ui.dp(getContext(),12),paint);
                    c.drawCircle(x,y,Ui.dp(getContext(),16),paint);
                }
            }
            paint.setStyle(Paint.Style.FILL);
        }
    }

    static String cue(Activity activity, String verse) {
        String key = "refrain_cue_" + verse.replace(':', '_');
        int resource = activity.getResources().getIdentifier(key, "string", activity.getPackageName());
        return activity.getString(resource);
    }

    static String phase(Activity activity, String[] node) {
        int station = Integer.parseInt(node[3]);
        int resource;
        switch (node[0]) {
            case "R047": resource = R.string.refrain_phase_r047_1; break;
            case "R048":
                if (station < 4) resource = R.string.refrain_phase_r048_1;
                else if (station < 7) resource = R.string.refrain_phase_r048_4;
                else if (station < 9) resource = R.string.refrain_phase_r048_7;
                else if (station < 16) resource = R.string.refrain_phase_r048_9;
                else if (station < 24) resource = R.string.refrain_phase_r048_16;
                else resource = R.string.refrain_phase_r048_24;
                break;
            case "R059":
                if (station < 2) resource = R.string.refrain_phase_r059_1;
                else if (station < 5) resource = R.string.refrain_phase_r059_2;
                else if (station < 8) resource = R.string.refrain_phase_r059_5;
                else if (station < 9) resource = R.string.refrain_phase_r059_8;
                else resource = R.string.refrain_phase_r059_9;
                break;
            default: throw new IllegalArgumentException("Unknown refrain relation");
        }
        return activity.getString(resource);
    }

    private static void reading(Activity a,String ref,String page){
        a.startActivity(new Intent(a,StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,Integer.parseInt(page))
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE,ref));
    }

    /** Exact same 3 dossiers: 4 Al-Qamar, 31 Ar-Rahman, 10 Al-Mursalat. */
    static void append(Activity a,LinearLayout host,String id,String initialRef,State state,OnSelect onSelect){
        ArrayList<String[]> nodes=new ArrayList<>();
        for(String[] n:RefrainTimelineData.NODES)if(id.equals(n[0]))nodes.add(n);
        if(nodes.isEmpty())return;
        for(String[] n:nodes)if(n.length!=17||n[14].isEmpty()||n[15].isEmpty()||n[16].isEmpty())
            throw new IllegalStateException("Unverified Quran-context refrain station");

        final int visible=Math.min(6, nodes.size());
        final int screenDp=a.getResources().getConfiguration().screenWidthDp;
        final int slotDp=Math.max(42,(screenDp-100)/visible);
        final int slotPx=Ui.dp(a,slotDp);
        final int cueHeight = Ui.dp(a, Math.round(40 * Math.max(
            1f, a.getResources().getConfiguration().fontScale)));
        final int railHeight = Ui.dp(a, 40) + cueHeight;
        final int[] current={state.selected};
        if(current[0]<0||current[0]>=nodes.size()){
            current[0]=0;
            for(int i=0;i<nodes.size();i++)
                if(initialRef.equals(nodes.get(i)[5])){current[0]=i;break;}
        }
        state.selected=current[0];

        LinearLayout panel=Ui.column(a);
        panel.setPadding(Ui.dp(a,2),Ui.dp(a,2),Ui.dp(a,2),Ui.dp(a,2));
        LinearLayout line=Ui.row(a);
        line.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView scroll=new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        FrameLayout rail=new FrameLayout(a);
        int totalWidth=slotPx*nodes.size();
        Marks marks=new Marks(a,nodes.size(),slotPx,current[0]);
        rail.addView(marks,new FrameLayout.LayoutParams(totalWidth,railHeight));
        LinearLayout stations=Ui.row(a);
        ArrayList<TextView> labels=new ArrayList<>();
        for(int i=0;i<nodes.size();i++){
            String[] n=nodes.get(i);
            LinearLayout card=Ui.column(a);
            // Ui.column is padded/opaque by default: keep the Atlas circles and line visible.
            card.setPadding(0,0,0,0);
            card.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView number=Ui.text(a,n[3],11,false);
            number.setGravity(Gravity.CENTER);
            card.addView(number,new LinearLayout.LayoutParams(-1,Ui.dp(a,17)));
            View dotSpacer=new View(a);
            card.addView(dotSpacer,new LinearLayout.LayoutParams(-1,Ui.dp(a,23)));
            String beforeCue = cue(a, n[8]);
            TextView title=Ui.text(a,beforeCue,screenDp<540?11.5f:15f,false);
            title.setTextColor(Ui.INK);
            title.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(title,new LinearLayout.LayoutParams(-1,cueHeight));
            labels.add(title);
            card.setContentDescription(a.getString(R.string.atlas_refrain_station,n[3],n[4],n[5],beforeCue));
            stations.addView(card,new LinearLayout.LayoutParams(slotPx,railHeight));
        }
        rail.addView(stations,new FrameLayout.LayoutParams(totalWidth,railHeight));
        scroll.addView(rail,new HorizontalScrollView.LayoutParams(totalWidth,railHeight));

        TextView detail=Ui.text(a,"",screenDp<540?12:14,false);
        detail.setTextColor(Ui.INK);
        detail.setGravity(Gravity.CENTER);
        detail.setMinHeight(Ui.dp(a,42));
        detail.setOnClickListener(v->{
            String[] n=nodes.get(current[0]);reading(a,n[5],n[6]);
        });

        Runnable[] redraw=new Runnable[1];
        redraw[0]=()->{
            state.selected=current[0];marks.select(current[0]);
            String[] n=nodes.get(current[0]);
            String before=n[8]+" "+cue(a, n[8]),after=n[11]+" "+cue(a, n[11]);
            detail.setText(phase(a, n)+" · "+n[5]+"\n"+
                a.getString(R.string.atlas_refrain_before_after,before,after));
            detail.setContentDescription(a.getString(R.string.atlas_refrain_read,n[5],before,after));
            for(int i=0;i<labels.size();i++)
                labels.get(i).setTypeface(Ui.typeface(a, i==current[0]?
                    android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL));
            int left=Math.max(0,(current[0]-visible+1)*slotPx);
            int right=(current[0]+1)*slotPx;
            int x=scroll.getScrollX();
            int viewport=scroll.getWidth()>0?scroll.getWidth():visible*slotPx;
            if(x>left)scroll.scrollTo(left,0);
            else if(x+viewport<right)scroll.scrollTo(Math.max(0,right-viewport),0);
        };
        // Both taps and arrows share the same selection, never alter Hifz.
        for(int i=0;i<stations.getChildCount();i++){
            final int index=i;
            View card=stations.getChildAt(i);
            card.setOnClickListener(v->{
                current[0]=index;redraw[0].run();
                if(onSelect!=null)onSelect.selected(nodes.get(index)[5]);
            });
        }
        Button previous=Ui.iconButton(a,R.drawable.ic_ui_previous,a.getString(R.string.correspondence_previous),v->{
            current[0]=(current[0]+nodes.size()-1)%nodes.size();redraw[0].run();
            if(onSelect!=null)onSelect.selected(nodes.get(current[0])[5]);
        });
        Button next=Ui.iconButton(a,R.drawable.ic_ui_next,a.getString(R.string.correspondence_next),v->{
            current[0]=(current[0]+1)%nodes.size();redraw[0].run();
            if(onSelect!=null)onSelect.selected(nodes.get(current[0])[5]);
        });
        line.addView(previous,new LinearLayout.LayoutParams(Ui.dp(a,48),railHeight));
        line.addView(scroll,new LinearLayout.LayoutParams(0,railHeight,1f));
        line.addView(next,new LinearLayout.LayoutParams(Ui.dp(a,48),railHeight));
        panel.addView(line,new LinearLayout.LayoutParams(-1,railHeight));
        panel.addView(detail,new LinearLayout.LayoutParams(-1,-2));
        host.addView(panel,new LinearLayout.LayoutParams(-1,-2));
        scroll.post(redraw[0]);
    }
}

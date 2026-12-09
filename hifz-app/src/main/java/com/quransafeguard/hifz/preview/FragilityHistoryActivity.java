package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.webkit.WebView;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;
import com.quransafeguard.hifz.core.VerseRef;
import org.brotli.dec.BrotliInputStream;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Independent untimed consultation. No learning receipt, cursor or scheduled debt. */
public final class FragilityHistoryActivity extends HaafidhActivity {
    private RecitationJournalStore journal;
    private LinearLayout content,tabs;
    private final List<WebView> previews=new ArrayList<>();
    private final Set<WebView> renderedPreviews=Collections.newSetFromMap(new IdentityHashMap<>());
    private int tab=0,offset=0,days=14;
    private boolean archive=false;
    private Category filter;
    private Snapshot snapshot;
    private FragilityHistory history;
    private VoiceReviewDialog review;
    private boolean pendingOnly;
    private boolean diagnosticExpanded;
    private static final int PAGE_BATCH=4,ERROR_BATCH=20;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){
            diagnosticExpanded=state.getBoolean("diagnosticExpanded");pendingOnly=state.getBoolean("pendingOnly");tab=state.getInt("tab");offset=state.getInt("offset");days=state.getInt("days",14);archive=state.getBoolean("archive");
            String savedFilter=state.getString("filter");
            if(savedFilter!=null)filter=Category.valueOf(savedFilter);
        }
        journal=new RecitationJournalStore(this);
        if(state==null)try{if(!FragilityHistory.pending(journal.snapshot(Instant.now())).isEmpty()){tab=1;pendingOnly=true;}}catch(RuntimeException invalid){/* refresh exposes the unreadable journal without deleting it */}
        review=new VoiceReviewDialog(this);
        LinearLayout root=Ui.column(this);
        root.setBackgroundColor(Ui.PAPER);
        LinearLayout top=Ui.row(this);
        top.addView(Ui.iconButton(this,R.drawable.ic_ui_back,getString(R.string.setup_previous),v->finish()));
        TextView title=Ui.bookText(this,getString(R.string.fragility_title),18,true);
        Ui.weight(title,1f);title.setGravity(Gravity.CENTER);top.addView(title);
        root.addView(top);
        tabs=Ui.row(this);root.addView(tabs);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        content=Ui.column(this);content.setPadding(Ui.dp(this,8),Ui.dp(this,4),Ui.dp(this,8),Ui.dp(this,8));scroll.addView(content);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1f));
        setContentView(root);Ui.respectSystemBars(this,root,0,0,0,0);
    }
    @Override protected void onResume(){super.onResume();refresh();}
    @Override protected void onSaveInstanceState(Bundle out){
        out.putBoolean("diagnosticExpanded",diagnosticExpanded);out.putBoolean("pendingOnly",pendingOnly);out.putInt("tab",tab);out.putInt("offset",offset);out.putInt("days",days);out.putBoolean("archive",archive);
        if(filter!=null)out.putString("filter",filter.name());
        super.onSaveInstanceState(out);
    }
    @Override protected void onPause(){if(review!=null)review.closeAudio();super.onPause();}
    @Override protected void onDestroy(){if(review!=null)review.closeAudio();clearPreviews();super.onDestroy();}
    private void clearPreviews(){
        for(WebView view:previews){
            if(view.getParent() instanceof ViewGroup)((ViewGroup)view.getParent()).removeView(view);
            view.destroy();
        }
        previews.clear();
        renderedPreviews.clear();
    }
    /** Instrumentation waits for real compositor readiness, not just WebView creation. */
    boolean previewsRendered(int expected){
        return previews.size()==expected&&renderedPreviews.containsAll(previews);
    }
    private void refresh(){
        clearPreviews();content.removeAllViews();tabs.removeAllViews();
        int[] labels={R.string.fr_history_pages,R.string.fr_history_errors,R.string.fr_history_evolution};
        for(int i=0;i<3;i++){
            final int selected=i;
            Button b=flat(getString(labels[i]),i==tab,v->{tab=selected;offset=0;filter=null;pendingOnly=selected==1&&snapshot!=null&&!FragilityHistory.pending(snapshot).isEmpty();refresh();});
            b.setSelected(i==tab);
            b.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),0);
            if(Ui.windowWidthDp(this)<420)b.setTextSize(14f);
            tabs.addView(b,new LinearLayout.LayoutParams(0,-2,1f));
        }
        try{
            Instant now=Instant.now();snapshot=journal.snapshot(now);
            history=FragilityHistory.build(snapshot,now,days,ZoneId.systemDefault());
            if(tab==0)pages();else if(tab==1)errors();else evolution(now);
        }catch(RuntimeException invalid){line(getString(R.string.home_fragility_queue_error),false);}
    }
    /** Flat 48dp touch targets: no heavy filled panels or permanent outlines on e-ink. */
    private Button flat(String label,boolean selected,View.OnClickListener listener){
        Button b=Ui.smallButton(this,0,label,listener);
        b.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        b.setTextColor(Ui.INK);
        b.setTypeface(Ui.text(this,"",14,selected).getTypeface());
        b.setTextSize(14f);
        b.setAllCaps(false);
        b.setMaxLines(2);
        b.setMinHeight(Ui.dp(this,48));
        b.setMinimumHeight(Ui.dp(this,48));
        b.setPadding(Ui.dp(this,3),0,Ui.dp(this,3),0);
        b.setPaintFlags(selected?b.getPaintFlags()|android.graphics.Paint.UNDERLINE_TEXT_FLAG:
            b.getPaintFlags()&~android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        b.setSelected(selected);
        return b;
    }
    private void actionRow(String title,String subtitle,View.OnClickListener listener){
        LinearLayout row=Ui.settingRow(this,title,subtitle,listener);
        // One accessible action with its visible title and explanatory subtitle.
        row.setContentDescription(title+" · "+subtitle);
        row.setFocusable(true);
        content.addView(row);
        content.addView(Ui.divider(this));
    }
    private void line(String text,boolean strong){
        TextView view=Ui.text(this,text,strong?15f:13f,strong);view.setPadding(0,Ui.dp(this,5),0,Ui.dp(this,5));content.addView(view);
    }
    private void pendingShortcut(){
        int count=FragilityHistory.pending(snapshot).size();
        if(count==0)return;
        actionRow(getString(R.string.fr_history_pending_count,count),getString(R.string.fr_history_pending_hint),v->{
            tab=1;pendingOnly=true;filter=null;offset=0;refresh();
        });
    }
    private void pages(){
        pendingShortcut();
        LinearLayout period=Ui.row(this);
        period.addView(flat(getString(R.string.fr_history_recent),!archive,v->{archive=false;offset=0;refresh();}),new LinearLayout.LayoutParams(0,-2,1f));
        period.addView(flat(getString(R.string.fr_history_archive),archive,v->{archive=true;offset=0;refresh();}),new LinearLayout.LayoutParams(0,-2,1f));
        content.addView(period);
        Map<Integer,List<Event>> rows=new TreeMap<>();
        if(archive)for(Event e:history.retained)rows.computeIfAbsent(e.word.page,k->new ArrayList<>()).add(e);
        else rows.putAll(history.recentPages);
        List<Integer> keys=new ArrayList<>(rows.keySet());
        offset=boundedOffset(offset,keys.size(),PAGE_BATCH);
        if(keys.isEmpty())line(getString(R.string.fr_history_empty),false);
        for(int i=offset;i<Math.min(keys.size(),offset+PAGE_BATCH);i++){
            int page=keys.get(i);List<Event> events=rows.get(page);
            LinearLayout row=Ui.row(this);row.setGravity(Gravity.CENTER_VERTICAL);
            WebView preview=thumbnail(page,events);
            if(preview!=null)row.addView(preview,new LinearLayout.LayoutParams(Ui.dp(this,66),Ui.dp(this,105)));
            LinearLayout info=Ui.column(this);Ui.weight(info,1f);
            int incidents=FragilityHistory.incidentCount(events);
            info.addView(Ui.text(this,getString(incidents==1?R.string.fr_history_page_count_one:R.string.fr_history_page_count,page,incidents),15f,true));
            Set<String> refs=new LinkedHashSet<>();
            for(Event e:events)refs.add(e.word.surah+":"+e.word.ayah);
            List<String> references=new ArrayList<>(refs);
            String summary=references.size()<=2?String.join(" · ",references):
                String.join(" · ",references.subList(0,2))+" …";
            info.addView(Ui.text(this,summary,12f,false));
            Instant last=null;
            for(Event e:events){
                Instant at=snapshot.confirmedAt.get(e.id);
                if(at!=null&&(last==null||at.isAfter(last)))last=at;
            }
            if(last!=null)info.addView(Ui.text(this,last.atZone(ZoneId.systemDefault()).toLocalDate().toString(),12f,false));
            info.addView(flat(getString(R.string.voice_open_page),false,v->inspect(events.get(0))));
            info.setPadding(Ui.dp(this,8),0,0,0);
            row.addView(info);content.addView(row);content.addView(Ui.divider(this));
        }
        pager(keys.size(),PAGE_BATCH);
        // Older flags and queues have no invented dates, word coordinates or statistics.
        HifzPrefs prefs=new HifzPrefs(this);
        GeometryRepository geometry=GeometryRepository.get(this);
        ActiveReviewSlots slots=prefs.activeReviewSlots();
        List<Integer> legacy=FragilityQueuePolicy.merge(slots.manualCorrection().queuedPages(),prefs.weakVersePages(geometry));
        ActiveReviewCorrectionStore.State pending=slots.manualCorrection().pending();
        if(pending!=null)legacy=FragilityQueuePolicy.merge(legacy,pending.pages);
        java.time.LocalDate today=HifzClock.today();
        for(ActiveReviewSlots.Slot slot:ActiveReviewSlots.Slot.values()){
            java.time.LocalDate date=slots.dateToResume(today,slot);
            ActiveReviewCorrectionStore.State old=slots.correction(date,slot).pending();
            if(old!=null)legacy=FragilityQueuePolicy.merge(legacy,old.pages);
        }
        if(!legacy.isEmpty()){
            line(getString(R.string.fr_history_legacy),true);
            final List<Integer> choices=legacy;
            String[] labels=new String[choices.size()];
            for(int i=0;i<labels.length;i++)labels[i]=getString(R.string.home_fragility_page,choices.get(i));
            content.addView(flat(getString(R.string.fr_history_legacy_open),false,v->new AlertDialog.Builder(this)
                .setTitle(R.string.fr_history_legacy).setItems(labels,(d,i)->{
                    // Read freely, without clearing any old queue or creating a receipt.
                    startActivity(new Intent(this,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,choices.get(i)));
                }).setNegativeButton(R.string.ui_close,null).show()));
        }
    }
    private WebView thumbnail(int page,List<Event> reports){
        try{
            String path=String.format(Locale.ROOT,"mushaf/hafs/kfqc/svg-br/%03d.svg.br",page);
            String svg;
            try(InputStream raw=getAssets().open(path);BrotliInputStream br=new BrotliInputStream(raw);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;while((n=br.read(buffer))!=-1)out.write(buffer,0,n);
                svg=new String(out.toByteArray(),StandardCharsets.UTF_8);
            }
            int start=svg.indexOf("<svg"),end=svg.lastIndexOf("</svg>");
            if(start<0||end<start)return null;
            Set<Word> exact=new HashSet<>();
            for(Event e:reports)if(e.category==Category.WRONG_WORD||e.category==Category.OMITTED_WORD)exact.add(e.word);
            StringBuilder marks=new StringBuilder("<g fill='none' stroke='#121211' stroke-width='2'>");
            for(WordGeometryRepository.WordBox b:WordGeometryRepository.shared(this).wordsForPage(page))
                if(exact.contains(new Word(page,b.surah,b.ayah,b.word)))
                    marks.append(String.format(Locale.ROOT,"<rect x='%f' y='%f' width='%f' height='%f'/>",b.x0,b.y0,b.x1-b.x0,b.y1-b.y0));
            marks.append("</g>");
            String html="<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>html,body{margin:0;background:#faf8f2;overflow:hidden}svg{display:block;width:100%;height:100vh}</style></head><body>"
                +svg.substring(start,end)+marks+"</svg></body></html>";
            WebView view=new WebView(this);
            // Tiny static previews do not need a hardware compositor surface.
            // Avoid transparent WebView layers disappearing in a scrolling list.
            // The main MushafView and its live reveal path are untouched.
            view.setLayerType(View.LAYER_TYPE_SOFTWARE,null);
            view.setBackgroundColor(Ui.PAPER);
            view.getSettings().setJavaScriptEnabled(false);view.getSettings().setAllowFileAccess(false);view.getSettings().setAllowContentAccess(false);
            view.getSettings().setBlockNetworkLoads(true);
            view.setWebViewClient(new WebViewClient(){
                @Override public void onPageFinished(WebView v,String url){
                    if(!previews.contains(v))return;
                    v.postVisualStateCallback(0,new WebView.VisualStateCallback(){
                        @Override public void onComplete(long requestId){
                            if(previews.contains(v)){
                                renderedPreviews.add(v);
                                v.postInvalidateOnAnimation();
                            }
                        }
                    });
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
                }
            });
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.setOnTouchListener((v,event)->true);
            previews.add(view);view.loadDataWithBaseURL(null,html,"text/html","UTF-8",null);
            return view;
        }catch(Exception missing){return null;}
    }
    private void errors(){
        List<Event> pending=FragilityHistory.pending(snapshot);
        {
            LinearLayout selection=Ui.row(this);
            Button todo=flat(getString(R.string.fr_history_pending_count,pending.size()),pendingOnly,v->{pendingOnly=true;filter=null;offset=0;refresh();});
            todo.setSelected(pendingOnly);
            Button all=flat(getString(R.string.fr_history_retained_count,history.retained.size()),!pendingOnly,v->{pendingOnly=false;filter=null;offset=0;refresh();});
            all.setSelected(!pendingOnly);
            selection.addView(todo,new LinearLayout.LayoutParams(0,-2,1f));
            selection.addView(all,new LinearLayout.LayoutParams(0,-2,1f));content.addView(selection);
        }
        LinearLayout actions=Ui.row(this);
        actions.addView(flat(getString(filter==null?R.string.fr_history_all:category(filter)),false,v->chooseFilter()),new LinearLayout.LayoutParams(0,-2,1f));
        actions.addView(flat(getString(R.string.fr_history_manual),false,v->manualPage()),new LinearLayout.LayoutParams(0,-2,1f));
        content.addView(actions);content.addView(Ui.divider(this));
        List<Event> rows=new ArrayList<>();
        for(Event e:pendingOnly?pending:history.retained)if(filter==null||filter==e.category)rows.add(e);
        offset=boundedOffset(offset,rows.size(),ERROR_BATCH);
        if(rows.isEmpty())line(getString(pendingOnly?R.string.fr_history_pending_empty:R.string.fr_history_empty),false);
        for(int i=offset;i<Math.min(rows.size(),offset+ERROR_BATCH);i++){
            Event e=rows.get(i);
            Instant evidenceDate=pendingOnly?e.at:snapshot.confirmedAt.get(e.id);
            String date=evidenceDate==null?"—":evidenceDate.atZone(ZoneId.systemDefault()).toLocalDate().toString();
            String label=getString(category(e.category))+" · "+getString(R.string.voice_word_reference,e.word.page,e.word.surah,e.word.ayah,e.word.index);
            Verdict verdict=snapshot.verdicts.get(e.id);
            String status=date+" · "+getString(pendingOnly?(verdict==Verdict.UNCERTAIN?R.string.voice_uncertain:R.string.voice_unverified):
                e.origin==Origin.MANUAL?R.string.fr_history_manual_origin:e.origin==Origin.PHONETIC?R.string.phonetic_review_title:R.string.fr_history_voice_origin);
            actionRow(label,status,v->{
                if(pendingOnly)review.showSignal(e,this::refresh);else errorDetails(e);
            });
        }
        pager(rows.size(),ERROR_BATCH);
    }
    private void chooseFilter(){
        Category[] cats=Category.values();String[] labels=new String[cats.length+1];labels[0]=getString(R.string.fr_history_all);
        for(int i=0;i<cats.length;i++)labels[i+1]=getString(category(cats[i]));
        new AlertDialog.Builder(this).setTitle(R.string.fr_history_errors).setItems(labels,(d,i)->{filter=i==0?null:cats[i-1];offset=0;refresh();}).show();
    }
    private void errorDetails(Event e){
        String[] options={getString(R.string.voice_open_page),getString(R.string.voice_reject)};
        new AlertDialog.Builder(this).setTitle(category(e.category)).setItems(options,(d,i)->{
            if(i==0)inspect(e);
            else new AlertDialog.Builder(this).setTitle(R.string.voice_reject).setMessage(R.string.fr_history_reject_note)
                .setPositiveButton(android.R.string.ok,(a,b)->{
                    try{
                        Event decision=Event.decision(UUID.randomUUID().toString(),e.session,e.mode,Instant.now(),e.id,Verdict.REJECTED);
                        if(!journal.append(Collections.singletonList(decision)))throw new IllegalStateException("Write failed");
                        refresh();
                    }catch(RuntimeException failure){Toast.makeText(this,R.string.voice_error,Toast.LENGTH_SHORT).show();}
                }).setNegativeButton(R.string.voice_cancel,null).show();
        }).setNegativeButton(R.string.ui_close,null).show();
    }
    private void inspect(Event e){
        Intent intent=new Intent(this,StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,e.word.page)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE,e.word.surah+":"+e.word.ayah);
        if(e.category==Category.WRONG_WORD||e.category==Category.OMITTED_WORD)
            intent.putExtra(StudyReaderActivity.EXTRA_VOICE_WORD,e.word.page+":"+e.word.surah+":"+e.word.ayah+":"+e.word.index);
        startActivity(intent);
    }
    private void manualPage(){
        NumberPicker picker=new NumberPicker(this);picker.setMinValue(1);picker.setMaxValue(604);
        new AlertDialog.Builder(this).setTitle(R.string.fr_history_manual).setView(picker)
            .setPositiveButton(android.R.string.ok,(d,w)->manualWord(picker.getValue()))
            .setNegativeButton(R.string.voice_cancel,null).show();
    }
    private void manualWord(int page){
        List<WordGeometryRepository.WordBox> words=WordGeometryRepository.shared(this).wordsForPage(page);
        String[] labels=new String[words.size()];
        for(int i=0;i<labels.length;i++){
            WordGeometryRepository.WordBox b=words.get(i);labels[i]=getString(R.string.voice_word_reference,page,b.surah,b.ayah,b.word);
        }
        new AlertDialog.Builder(this).setTitle(R.string.fr_history_manual).setItems(labels,(d,i)->{
            WordGeometryRepository.WordBox b=words.get(i);Word word=new Word(page,b.surah,b.ayah,b.word);
            Category[] cats=Category.values();String[] names=new String[cats.length];
            for(int j=0;j<names.length;j++)names[j]=getString(category(cats[j]));
            new AlertDialog.Builder(this).setTitle(labels[i]).setItems(names,(a,j)->{
                try{
                    Event e=Event.manual(UUID.randomUUID().toString(),UUID.randomUUID().toString(),"MANUAL",Instant.now(),word,cats[j]);
                    if(!journal.append(Collections.singletonList(e)))throw new IllegalStateException("Write failed");
                    refresh();
                }catch(RuntimeException invalid){Toast.makeText(this,R.string.voice_error,Toast.LENGTH_SHORT).show();}
            }).setNegativeButton(R.string.ui_close,null).show();
        }).setNegativeButton(R.string.ui_close,null).show();
    }
    private void evolution(Instant now){
        LinearLayout periods=Ui.row(this);
        for(int interval:new int[]{14,30,90}){
            Button b=flat(getString(R.string.fr_history_days,interval),days==interval,v->{days=interval;refresh();});
            b.setSelected(days==interval);periods.addView(b,new LinearLayout.LayoutParams(0,-2,1f));
        }
        content.addView(periods);
        VoiceStatistics voice=VoiceStatistics.build(snapshot,new VoiceTakeStore(this).forSession(null),now,days);
        pendingShortcut();
        // Main view is pedagogical; diagnostic coverage is never a success score.
        line(getString(R.string.fr_history_events,history.events),true);
        if(history.events==0)line(getString(R.string.fr_history_no_data),false);
        else{
            line(getString(R.string.fr_history_words,history.distinctWords,history.recurringWords,history.newWords),false);
            line(getString(days==90?R.string.fr_history_months:R.string.fr_history_weeks),true);
            countBars(days==90?history.months:history.weeks);
        }
        content.addView(Ui.divider(this));
        content.addView(flat(getString(R.string.fr_history_diagnostic),diagnosticExpanded,v->{diagnosticExpanded=!diagnosticExpanded;refresh();}));
        if(diagnosticExpanded){
            line(getString(R.string.fr_history_coverage_summary,voice.complete,voice.partial,voice.unevaluated),false);
            line(getString(R.string.voice_stats_reports,voice.automatic,voice.manual),true);
            line(getString(R.string.voice_unverified)+" : "+voice.count(Verdict.SIGNALLED),false);
            line(getString(R.string.voice_uncertain)+" : "+voice.count(Verdict.UNCERTAIN),false);
            line(getString(R.string.voice_retained)+" : "+voice.count(Verdict.RETAINED),false);
            line(getString(R.string.voice_rejected)+" : "+voice.count(Verdict.REJECTED),false);
            line(getString(R.string.voice_stats_autocorrected)+" : "+voice.count(Verdict.AUTOCORRECTED),false);
            line(getString(R.string.voice_stats_recordings,voice.complete,voice.partial,voice.unevaluated,voice.observedPages.size()),false);
            if(history.events>0){
                for(Map.Entry<Category,Integer> e:history.categories.entrySet())line(getString(category(e.getKey()))+" : "+e.getValue(),false);
                line(getString(R.string.fr_history_aided,history.assistedWords,history.autonomousWords),false);
                line(getString(days==90?R.string.fr_history_weeks:R.string.fr_history_months),true);
                countBars(days==90?history.weeks:history.months);
            }
            line(getString(R.string.fr_history_stats_note),false);
        }
    }

    /** Compact, non-animated monochrome counts; never a mastery percentage. */
    private void countBars(Map<?,Integer> counts){
        int max=1;
        for(int count:counts.values())max=Math.max(max,count);
        for(Map.Entry<?,Integer> entry:counts.entrySet()){
            line(entry.getKey()+" · "+entry.getValue(),false);
            final float ratio=(float)entry.getValue()/max;
            View bar=new View(this){
                private final android.graphics.Paint paint=new android.graphics.Paint();
                @Override protected void onDraw(android.graphics.Canvas canvas){
                    super.onDraw(canvas);
                    paint.setColor(Ui.LINE);
                    canvas.drawRect(0,0,getWidth(),getHeight(),paint);
                    paint.setColor(Ui.INK);
                    canvas.drawRect(0,0,getWidth()*ratio,getHeight(),paint);
                }
            };
            bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            content.addView(bar,new LinearLayout.LayoutParams(-1,Ui.dp(this,5)));
        }
    }
    private int category(Category c){
        switch(c){case OMITTED_WORD:return R.string.voice_omitted;case ADDED_WORD:return R.string.voice_added;
            case SKIPPED_PASSAGE:return R.string.voice_skipped;default:return R.string.voice_wrong;}
    }
    private static int boundedOffset(int offset,int count,int batch){
        return Math.max(0,Math.min(offset,count==0?0:((count-1)/batch)*batch));
    }
    private void pager(int count,int batch){
        if(count<=batch)return;
        LinearLayout row=Ui.row(this);
        Button next=Ui.iconButton(this,R.drawable.ic_ui_previous,getString(R.string.fragility_next),v->{offset+=batch;refresh();});
        next.setEnabled(offset+batch<count);row.addView(next);
        TextView label=Ui.text(this,(offset+1)+"–"+Math.min(offset+batch,count)+" / "+count,13,false);Ui.weight(label,1f);label.setGravity(Gravity.CENTER);row.addView(label);
        Button previous=Ui.iconButton(this,R.drawable.ic_ui_next,getString(R.string.fragility_previous),v->{offset-=batch;refresh();});
        previous.setEnabled(offset>0);row.addView(previous);content.addView(row);
    }
}

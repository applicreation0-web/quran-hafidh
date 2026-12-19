package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import com.quransafeguard.hifz.core.VerseRef;
import org.json.*;
import java.time.Instant;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** An explicit correction layer in the same Activity. The learning reader,
 * its mask, selection, cursor and recognition state are never mutated.
 * Only final session-local signals are acknowledged; no new Hifz credit. */
final class VoiceQuickReview implements MushafView.Listener {
    private final Activity activity;
    private final Runnable changed;
    private final java.util.function.BooleanSupplier mainCaptureBusy;
    private OfflineTilawa reread;
    private Button rereadButton;
    private boolean rereadFinishing;
    private android.content.BroadcastReceiver rereadScreenReceiver;
    private final List<Event> rows=new ArrayList<>();
    private boolean hadFinalReport;
    private boolean partialTake;
    private boolean activePageReview;
    private boolean activePageUnassessed;
    private final Set<String> failedNativeRetries=new HashSet<>();
    private java.util.function.IntConsumer activePageSwipe;
    void setActivePageReview(boolean enabled){setActivePageReview(enabled,null);}
    void setActivePageReview(boolean enabled,java.util.function.IntConsumer swipe){
        activePageReview=enabled;activePageSwipe=swipe;
    }
    void setActivePageUnassessed(boolean unassessed){activePageUnassessed=unassessed;}
    private String rememberedSession,rememberedId;
    private int rememberedPage=-1;
    private TextView unlocatedDetail;
    private FrameLayout overlay;
    private MushafView pageView;
    private Button listenButton;
    private TextView title, correctionPosition;
    private Button previousWord, nextWord;
    private LinearLayout correctionNavigation;
    private View atlasActions;
    private Button atlasFoldButton;
    private boolean atlasFolded,atlasVerifyMode;
    private LinearLayout atlasTabStrip;
    private Button atlasFaultsTab,atlasVerifyTab;
    private Word atlasLastFaultWord,atlasLastDoubtWord;
    private TextView nativeDetail, expectedUnit, detectedUnit, audioScope, correctionExplanation;
    private LinearLayout comparison;
    private List<VoiceTakeStore.UnlocatedDiagnostic> unlocated=Collections.emptyList();
    private Button ack;
    private Button nextButton;
    private HifzAudioDialog audio;
    private Word listenedCorrectionWord;
    private Button wordListenButton,wordPostponeButton,reviewWordsButton;
    private boolean wordAudioFailed,wordLookupFinished;
    private TextView selectedWordLabel,wordAudioStatus;
    private QuranHiveWordReference wordReference;
    private android.media.MediaPlayer wordPlayer;
    private volatile long wordPlaybackGeneration;
    private static final java.util.concurrent.ExecutorService WORD_INDEX =
        java.util.concurrent.Executors.newSingleThreadExecutor();
    private QuranHiveAudioRequest wordRequest;
    private Event selected;
    private int painted=-1;
    private String session;
    private int requestedPage=-1;
    private android.app.AlertDialog index;
    private android.app.AlertDialog unlocatedDialog;
    private FrameLayout pageHost;
    private FrameLayout faultRail;
    private long railRevision;
    private TextView pageError;
    private View inlineIndex;
    private boolean inlineRail, reopenRail;
    private ViewGroup contextualHost;
    private Button sessionMicrophone;
    private int contextualFolio;
    // Other diagnostic folios use a masked projection in the same frame.
    // The live learning reader is never advanced or credited by the review.
    private MushafView livePage, projectedPage;
    private int liveVisibility, liveAccessibility;
    private FrameLayout detailHost;
    private ScrollView detailScroll;
    private boolean sidePanel;
    private ViewGroup.LayoutParams originalContextualParams;

    static int pauseIcon() {
        return VoiceCorrectionLevel.nativeDashboard()?R.drawable.ic_ui_voice_pause:R.drawable.ic_ui_pause;
    }

    static boolean sidePanel(Activity activity) {
        int width=Ui.windowWidthDp(activity), height=Ui.windowHeightDp(activity);
        // CDC §21.5: follow the historical Tafsir breakpoint on sufficiently wide
        // BOOX/tablet portrait and landscape, with a compact 250–300dp panel.
        var profile=HaafidhActivity.appliedDisplayProfile(activity);
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            if(width<=height)return false;
            if(profile==HaafidhActivity.DisplayProfile.SMARTPHONE)
                // A short, wide phone is still a phone; only correction docks beside the page.
                return width>=720&&height>=320&&width-phoneCorrectionPanelWidthDp(width)>=350;
        }
        if(width<=height&&profile==HaafidhActivity.DisplayProfile.SMARTPHONE)return false;
        return DisplayLayout.sideConsultation(width,height)&&width-sidePanelWidthDp(width)>=350;
    }

    private static int sidePanelWidthDp(int width){
        return Math.max(250,Math.min(300,width/3));
    }

    private static int phoneCorrectionPanelWidthDp(int width){
        return Math.max(224,Math.min(264,width/3));
    }

    private int bodyHeight() {
        float fraction=HaafidhActivity.appliedDisplayProfile(activity)==HaafidhActivity.DisplayProfile.SMARTPHONE?(activePageReview?.30f:.22f):(activePageReview?.34f:.26f);
        return Ui.dp(activity,Math.max(64,Math.min(280,Math.round(Ui.windowHeightDp(activity)*fraction))));
    }

    boolean showContextual(List<Event> reports,int folio,String id,List<Event> preview,
                            String sessionId,ViewGroup host,MushafView reader,Button microphone,boolean side) {
        close();
        contextualHost=host;
        originalContextualParams=host.getLayoutParams();
        if(side&&originalContextualParams instanceof LinearLayout.LayoutParams){
            LinearLayout.LayoutParams compact=new LinearLayout.LayoutParams((LinearLayout.LayoutParams)originalContextualParams);
            int width=Ui.windowWidthDp(activity);
            compact.width=Ui.dp(activity,BuildConfig.TAJWEEDFORMER_CARRYOVER
                &&HaafidhActivity.appliedDisplayProfile(activity)==HaafidhActivity.DisplayProfile.SMARTPHONE
                ?phoneCorrectionPanelWidthDp(width):sidePanelWidthDp(width));
            compact.weight=0;
            host.setLayoutParams(compact);
        }
        sessionMicrophone=microphone;
        contextualFolio=folio;
        livePage=reader;
        liveVisibility=reader.getVisibility();
        liveAccessibility=reader.getImportantForAccessibility();
        pageView=reader;
        sidePanel=side;
        return show(reports,folio,id,preview,sessionId);
    }
    private long indexGeneration;
    VoiceQuickReview(Activity a,Runnable changed){this(a,changed,()->false);}
    VoiceQuickReview(Activity a,Runnable changed,java.util.function.BooleanSupplier mainCaptureBusy){
        this.activity=a;this.changed=changed;this.mainCaptureBusy=mainCaptureBusy;
    }
    static List<Event> pending(Activity a,List<Event> candidates){
        return VoiceCorrectionLevel.actionable(a,rawPending(a,candidates));
    }
    // An uncertain Carryover observation is visible for optional review, not a correction gate.
    static List<Event> blockingPending(Activity a,List<Event> candidates){
        return blockingRows(a,pending(a,candidates));
    }
    private static final String DEFERRED_PREFS="haafidh-deferred-voice-references";
    static android.content.SharedPreferences deferredPreferences(android.content.Context a){
        return a.getSharedPreferences(DEFERRED_PREFS,android.content.Context.MODE_PRIVATE);
    }
    static boolean deferred(android.content.Context a,Event report){
        return BuildConfig.TAJWEEDFORMER_CARRYOVER&&deferredPreferences(a).getBoolean(report.id,false);
    }
    // Old deferred reports may be shown on their own folio, but never enter a new
    // take's list of blocking reports. The journal verdict is not changed.
    static List<Event> withDeferred(Activity a,List<Event> current,int page,String mode){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER)return current;
        Map<String,?> ids=deferredPreferences(a).getAll();
        if(ids.isEmpty())return current;
        List<Event> reports=new ArrayList<>(current);
        Set<String> seen=new HashSet<>();
        for(Event event:current)seen.add(event.id);
        for(Event event:new RecitationJournalStore(a).events())
            if(event.type==RecitationJournal.Type.REPORT&&event.origin==Origin.VOICE&&event.word.page==page
                    &&mode.equals(event.mode)&&Boolean.TRUE.equals(ids.get(event.id))&&seen.add(event.id))
                reports.add(event);
        return reports;
    }
    private static List<Event> blockingRows(Activity a,List<Event> rows){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER)return rows;
        List<Event> blockers=new ArrayList<>(rows.size());
        for(Event row:rows)if(VoicePageReviewPolicy.blocksOnWord(true,VoiceCorrectionLevel.neutral(row),deferred(a,row)))
            blockers.add(row);
        return blockers;
    }
    private static List<Event> rawPending(Activity a,List<Event> candidates){
        Snapshot snapshot=new RecitationJournalStore(a).snapshot(Instant.now());
        List<Event> result=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        for(Event e:candidates){
            Verdict v=snapshot.verdicts.get(e.id);
            if(e.sessionOnly&&e.origin==Origin.VOICE&&(v==Verdict.SIGNALLED||v==Verdict.UNCERTAIN)&&ids.add(e.id))result.add(e);
        }
        return result;
    }
    static List<Event> combined(List<Event> finalPending,List<Event> preview){
        Map<String,Event> unique=new LinkedHashMap<>();
        for(Event e:finalPending)unique.put(e.id,e);
        for(Event e:preview)unique.putIfAbsent(e.id,e);
        return new ArrayList<>(unique.values());
    }
    static List<Event> combined(android.content.Context context,List<Event> finalPending,List<Event> preview){
        // Heekma's dashboard is a final-report view, including in Integral.
        // Live native callbacks still drive the independent word reveal.
        return VoiceCorrectionLevel.actionable(context,VoiceCorrectionLevel.nativeDashboard()
            ?finalPending:combined(finalPending,preview));
    }
    static String countLabel(List<Event> reports){
        if(VoiceCorrectionLevel.nativeDashboard()){
            var confirmed=reports.stream().filter(e->!VoiceCorrectionLevel.neutral(e));
            return Long.toString(BuildConfig.TAJWEEDFORMER_CARRYOVER
                ?confirmed.map(e->e.word).distinct().count():confirmed.count());
        }
        int certain=0,uncertain=0;
        for(Event e:reports){if(e.verdict==Verdict.UNCERTAIN)uncertain++;else certain++;}
        // Count individually actionable reports, not distinct words. Geometry still groups by word.
        if(certain==0&&uncertain==0)return "0";
        return (certain>0?certain+"!":"")+(certain>0&&uncertain>0?" / ":"")+(uncertain>0?uncertain+"?":"");
    }
    static void counter(Button b,List<Event> reports,boolean busy){
        counter(b,reports,busy,true);
    }
    static void counter(Button b,List<Event> reports,boolean busy,boolean evaluated){
        if(b==null)return;
        reports=VoiceCorrectionLevel.actionable(b.getContext(),reports);
        int count=reports.size();
        long verify=reports.stream().filter(VoiceCorrectionLevel::neutral).count();
        long faults=BuildConfig.TAJWEEDFORMER_CARRYOVER
            ?reports.stream().filter(e->!VoiceCorrectionLevel.neutral(e)).map(e->e.word).distinct().count():count-verify;
        String label=countLabel(reports);
        if(verify>0&&!BuildConfig.TAJWEEDFORMER_CARRYOVER)label+=" · "+verify+"□";
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&!evaluated&&faults==0)label="";
        boolean visible=busy||count>0;
        b.setVisibility(visible?View.VISIBLE:View.GONE);
        b.setEnabled(visible);
        b.setText(visible?label:"");b.setSingleLine(true);
        b.setCompoundDrawablePadding(Ui.dp(b.getContext(),2));
        b.setTextSize(12f);b.setTextColor(Ui.INK);b.setPadding(Ui.dp(b.getContext(),4),0,Ui.dp(b.getContext(),4),0);
        ViewGroup.LayoutParams lp=b.getLayoutParams();
        if(lp!=null){lp.width=Ui.dp(b.getContext(),label.length()>9?132:label.length()>3?108:68);b.setLayoutParams(lp);}
        String description=b.getContext().getString(R.string.voice_report);
        if(visible&&(verify>0||!label.isEmpty())){
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                if(evaluated||faults>0)description+=" · "+b.getResources().getQuantityString(
                    R.plurals.voice_review_words_remaining,(int)faults,faults);
                if(verify>0)description+=" · "+b.getContext().getString(R.string.voice_page_optional_marks);
            }else description+=" "+label;
        }
        Ui.setIconDescription(b,description);
    }
    /** An unassessed V4 take only offers the report action. Zero belongs
     * to a finalized, applicable evaluation with no remaining faults. */
    static void unassessedAction(Button button,boolean captureBusy,boolean finalized){
        if(button==null)return;
        boolean visible=captureBusy||finalized;
        button.setVisibility(visible?View.VISIBLE:View.GONE);
        button.setEnabled(visible);
        button.setText("");
        Ui.setIconDescription(button,button.getContext().getString(
            captureBusy?R.string.voice_report:R.string.voice_v4_page_unassessed));
    }

    private static final Comparator<Event> CORRECTION_ORDER=Comparator
        .comparingInt((Event e)->e.word.page).thenComparingInt(e->e.word.surah)
        .thenComparingInt(e->e.word.ayah).thenComparingInt(e->e.word.index);

    private static NativeDiagnosticPedagogy.Priority priority(Event event) {
        if(VoiceCorrectionLevel.neutral(event))return NativeDiagnosticPedagogy.Priority.MAJOR;
        if(CARRYOVER_ENGINE.equals(event.engine)){
            JSONObject diagnostic=VoiceCorrectionLevel.diagnosticFor(event);
            return diagnostic!=null&&CarryoverReview.selected(diagnostic,false)
                ?NativeDiagnosticPedagogy.Priority.MAJOR:NativeDiagnosticPedagogy.Priority.SECONDARY;
        }
        switch (event.category) {
            case WRONG_WORD: case OMITTED_WORD: case ADDED_WORD: case SKIPPED_PASSAGE:
                return NativeDiagnosticPedagogy.Priority.MAJOR;
            default:
                try {
                    return event.nativeDiagnostics == null ? NativeDiagnosticPedagogy.Priority.UNSPECIFIED
                        : NativeDiagnosticPedagogy.priority(new JSONArray(event.nativeDiagnostics).optJSONObject(0));
                } catch (JSONException invalid) {
                    return NativeDiagnosticPedagogy.Priority.UNSPECIFIED;
                }
        }
    }

    private static String marker(Event event) {
        if(VoiceCorrectionLevel.neutral(event))return "□";
        if (event.category == Category.OMITTED_WORD || event.category == Category.SKIPPED_PASSAGE) return "−";
        if (event.category == Category.ADDED_WORD) return "+";
        if (event.category == Category.WRONG_WORD && event.nativeDiagnostics == null) return "⇄";
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&event.category==Category.NATIVE_VOWEL)return "◌";
        if(VoiceCorrectionLevel.nativeDashboard())return NativeDiagnosticPedagogy.marker(VoiceCorrectionLevel.diagnosticFor(event));
        try {
            return event.nativeDiagnostics == null ? "·"
                : NativeDiagnosticPedagogy.marker(new JSONArray(event.nativeDiagnostics).optJSONObject(0));
        } catch (JSONException invalid) {
            return "·";
        }
    }

    // Uncertain native reports are excluded before rendering. Keep the legacy verdict unchanged.
    static boolean displayUncertain(android.content.Context context,Event event,Verdict verdict){
        return verdict==Verdict.UNCERTAIN;
    }
    private static String displayMarker(Event event,boolean uncertain){
        String symbol=marker(event);
        return uncertain&&!VoiceCorrectionLevel.neutral(event)&&!symbol.endsWith("?")?symbol+"?":symbol;
    }
    /** A shape never replaces the written diagnostic, including when a tight folio has no safe room. */
    static String carryoverShape(Event event){
        if(event==null||!CARRYOVER_ENGINE.equals(event.engine))return "";
        if(VoiceCorrectionLevel.neutral(event))return "○";
        if(event.category==Category.OMITTED_WORD||event.category==Category.SKIPPED_PASSAGE)return "⊟";
        JSONObject detail=VoiceCorrectionLevel.diagnosticFor(event);
        if(detail==null||!CarryoverReview.selected(detail,false))return "";
        if(event.category==Category.NATIVE_PRONUNCIATION)return "◆";
        if(event.category==Category.NATIVE_VOWEL)return "▲";
        return "";
    }

    private int reportTitle() {
        return BuildConfig.AL_HEEKMA_ENABLED ? R.string.voice_hikma_reports : R.string.voice_report;
    }

    private static int reviewRank(Event event) {
        if(CARRYOVER_ENGINE.equals(event.engine)){
            JSONObject diagnostic=VoiceCorrectionLevel.diagnosticFor(event);
            return diagnostic==null?Integer.MAX_VALUE:diagnostic.optInt("priority",Integer.MAX_VALUE);
        }
        return VoiceCorrectionLevel.neutral(event)?3:priority(event).ordinal();
    }

    boolean show(List<Event> reports,int preferredPage,String preferredId){
        return show(reports,preferredPage,preferredId,Collections.emptyList(),null);
    }
    boolean show(List<Event> reports,int preferredPage,String preferredId,List<Event> preview,String sessionId){
        if(activity.isFinishing()||activity.isDestroyed())return false;
        List<Event> pending=combined(activity,pending(activity,reports),preview);
        if(pending.isEmpty()&&!VoiceCorrectionLevel.nativeDashboard())return false;
        close();
        rows.clear();rows.addAll(pending);
        rows.sort(VoiceCorrectionLevel.nativeDashboard()
            ? Comparator.comparingInt(VoiceQuickReview::reviewRank).thenComparing(CORRECTION_ORDER) : CORRECTION_ORDER);
        if(VoiceCorrectionLevel.nativeDashboard()&&sessionId!=null){
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER)
                rows.removeIf(e->!sessionId.equals(e.session)&&!(e.word.page==preferredPage&&deferred(activity,e)));
            else rows.removeIf(e->!sessionId.equals(e.session));
        }
        selected=rows.isEmpty()?null:rows.get(0);
        if(!VoiceCorrectionLevel.nativeDashboard())for(Event e:rows)if(e.word.page==preferredPage){selected=e;break;}
        if(VoiceCorrectionLevel.nativeDashboard()&&preferredId==null&&Objects.equals(sessionId,rememberedSession)){
            if(rememberedId==null&&rememberedPage>0)selected=null;
            else for(Event e:rows)if(e.id.equals(rememberedId)){selected=e;break;}
        }
        if(preferredId!=null)for(Event e:rows)if(e.id.equals(preferredId)){selected=e;break;}
        session=BuildConfig.TAJWEEDFORMER_CARRYOVER&&sessionId!=null?sessionId:
            selected==null?sessionId:selected.session;
        hadFinalReport=reports.stream().anyMatch(event->Objects.equals(session,event.session));
        if(VoiceCorrectionLevel.nativeDashboard()){
            VoiceTakeStore store=new VoiceTakeStore(activity);
            VoiceTakeStore.Take evaluated=store.latestFinalizedNativeReview(session);
            partialTake=BuildConfig.TAJWEEDFORMER_CARRYOVER&&activePageReview?activePageUnassessed:
                evaluated!=null&&evaluated.evaluated&&!evaluated.complete;
            unlocated=VoiceCorrectionLevel.showUnlocated(activity)?store.unlocatedDiagnostics(session):Collections.emptyList();
        }
        if(session!=null)rows.removeIf(e->!session.equals(e.session)
            &&!(e.word.page==preferredPage&&deferred(activity,e)));
        if(activePageReview){
            rows.removeIf(e->e.word.page!=preferredPage);
            List<Event> blockers=blockingRows(activity,rows);
            selected=rows.isEmpty()?null:(!BuildConfig.TAJWEEDFORMER_CARRYOVER||blockers.isEmpty()
                ?rows.get(0):Collections.min(blockers,CORRECTION_ORDER));
            if(preferredId!=null)for(Event e:rows)if(e.id.equals(preferredId)){selected=e;break;}
        }
        boolean contextual=contextualHost!=null;
        FrameLayout root=activity.findViewById(android.R.id.content);
        if(root==null)return false;
        if(atlasWordReview()){
            List<Event> unique=atlasUniqueWords();
            if(preferredId==null&&selected!=null&&VoiceCorrectionLevel.neutral(selected)){
                for(Event e:unique)if(!VoiceCorrectionLevel.neutral(e)){selected=e;break;}
            }
            atlasVerifyMode=selected!=null&&VoiceCorrectionLevel.neutral(selected);
        }
        overlay=new FrameLayout(activity);
        overlay.setBackgroundColor(Ui.PAPER);overlay.setClickable(true);overlay.setFocusableInTouchMode(true);
        LinearLayout column=Ui.column(activity);column.setGravity(Gravity.CENTER_HORIZONTAL);
        if(contextual)column.setPadding(Ui.dp(activity,4),0,Ui.dp(activity,4),0);
        if(atlasWordReview()){
            android.graphics.drawable.GradientDrawable shell=new android.graphics.drawable.GradientDrawable();
            shell.setColor(0xffeee7d8);
            float radius=Ui.dp(activity,12);
            shell.setCornerRadii(new float[]{radius,radius,radius,radius,0,0,0,0});
            overlay.setBackground(shell);
            column.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            View boundary=new View(activity);
            boundary.setBackgroundColor(0xffbdb29b);
            LinearLayout.LayoutParams edge=new LinearLayout.LayoutParams(-1,Ui.dp(activity,1));
            edge.setMarginStart(Ui.dp(activity,10));edge.setMarginEnd(Ui.dp(activity,10));
            column.addView(boundary,edge);
        }
        LinearLayout header=Ui.row(activity);header.setGravity(Gravity.CENTER_VERTICAL);
        if(!VoiceCorrectionLevel.nativeDashboard())
            header.addView(Ui.iconButton(activity,R.drawable.ic_ui_back,activity.getString(R.string.reading_back),v->close()));
        title=Ui.text(activity,"",14f,false);title.setGravity(Gravity.CENTER);
        if(VoiceCorrectionLevel.nativeDashboard()){
            Runnable toggleIndex=()->{
                if(inlineIndex!=null){reopenRail=false;closeInlineIndex();}
                else if(!rows.isEmpty())showIndex(atlasWordReview()?atlasIndexEntries():new ArrayList<>(rows));
                else if(!unlocated.isEmpty())showUnlocatedDetails();
                else showNativeDetails();
            };
            if(contextual){
                title.setOnClickListener(v->toggleIndex.run());
                if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                    reviewWordsButton=Ui.smallButton(activity,0,activity.getString(R.string.voice_review_show_words),
                        v->toggleIndex.run());
                    reviewWordsButton.setTextSize(14f);
                    reviewWordsButton.setTypeface(Ui.typeface(activity,android.graphics.Typeface.BOLD));
                }
            }
            else header.addView(Ui.iconButton(activity,R.drawable.ic_ui_voice_report,activity.getString(reportTitle()),v->toggleIndex.run()));
            title.setMaxLines(activePageReview?(compactPhoneSide()?6:4):2);
            title.setTypeface(Ui.typeface(activity,android.graphics.Typeface.BOLD));
            title.setOnLongClickListener(v->{showNativeDetails();return true;});
        }
        header.addView(title,new LinearLayout.LayoutParams(0,contextual?-2:Ui.dp(activity,48),1f));
        if(atlasWordReview()){
            atlasFoldButton=Ui.iconButton(activity,R.drawable.ic_ui_back,activity.getString(R.string.voice_atlas_fold),
                v->setAtlasFolded(!atlasFolded));
            atlasFoldButton.setContentDescription(activity.getString(R.string.voice_atlas_fold));
            atlasFoldButton.setRotation(-90f);
            Ui.quietDisabledIcon(atlasFoldButton);
            header.addView(atlasFoldButton,new LinearLayout.LayoutParams(Ui.dp(activity,48),Ui.dp(activity,48)));
        }
        if(contextual){title.setTextSize(activePageReview?(compactPhoneSide()?14f:16f):13f);title.setIncludeFontPadding(false);title.setEllipsize(android.text.TextUtils.TruncateAt.END);}
        column.addView(header,new LinearLayout.LayoutParams(-1,-2));
        if(atlasWordReview()){
            atlasTabStrip=Ui.row(activity);
            atlasFaultsTab=Ui.smallButton(activity,0,"",v->switchAtlasGroup(false));
            atlasVerifyTab=Ui.smallButton(activity,0,"",v->switchAtlasGroup(true));
            for(Button tab:new Button[]{atlasFaultsTab,atlasVerifyTab}){
                tab.setTextSize(13f);tab.setMaxLines(2);
                tab.setPadding(Ui.dp(activity,4),0,Ui.dp(activity,4),0);
                // The shared button's selected state draws a box and switches ink to paper.
                // Tabs use only an underline and readable ink, even when focused on BOOX.
                tab.setBackground(null);
                tab.setTextColor(Ui.INK);
                atlasTabStrip.addView(tab,new LinearLayout.LayoutParams(0,Ui.dp(activity,48),1));
            }
            column.addView(atlasTabStrip,new LinearLayout.LayoutParams(-1,-2));
            updateAtlasTabs();
            int width=sidePanel?-1:Math.min(Ui.dp(activity,424),Ui.dp(activity,Ui.windowWidthDp(activity)-12));
            LinearLayout.LayoutParams navigationParams=new LinearLayout.LayoutParams(width,-2);
            navigationParams.gravity=Gravity.CENTER_HORIZONTAL;
            column.addView(buildCorrectionNavigation(),navigationParams);
        }else if(reviewWordsButton!=null)column.addView(reviewWordsButton,new LinearLayout.LayoutParams(-2,-2));
        updateReviewWordsButton();
        // Use the existing Haafidh consultation convention: a fixed action strip,
        // with independently scrollable content. Portrait keeps the full page width.
        final int windowWidth=Ui.windowWidthDp(activity), windowHeight=Ui.windowHeightDp(activity);
        final boolean sidePanel=contextual?this.sidePanel:VoiceCorrectionLevel.nativeDashboard()
            && HaafidhActivity.displayUsesWideLayout(activity,720) && windowWidth>windowHeight
            && DisplayLayout.sideConsultation(windowWidth,windowHeight);
        LinearLayout correctionPanel=contextual?column:Ui.column(activity);
        LinearLayout correctionBody=Ui.column(activity);
        if(atlasWordReview())correctionBody.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        if(contextual)correctionBody.setPadding(Ui.dp(activity,4),Ui.dp(activity,2),Ui.dp(activity,4),Ui.dp(activity,2));
        LinearLayout workspace=sidePanel&&!contextual?Ui.row(activity):column;
        if(sidePanel&&!contextual)column.addView(workspace,new LinearLayout.LayoutParams(-1,0,1f));
        if(VoiceCorrectionLevel.nativeDashboard()){
            nativeDetail=Ui.text(activity,"",14f,false);
            nativeDetail.setMaxLines(2);
            nativeDetail.setGravity(Gravity.CENTER);
            nativeDetail.setVisibility(View.GONE);
            nativeDetail.setOnClickListener(v->showNativeDetails());
            unlocatedDetail=Ui.text(activity,"",12f,false);
            unlocatedDetail.setVisibility(View.GONE);
            unlocatedDetail.setOnClickListener(v->showUnlocatedDetails());
            if(!contextual){
            pageHost=new FrameLayout(activity);
            pageError=Ui.text(activity,"",14f,false);
            pageError.setGravity(Gravity.CENTER);
            pageError.setVisibility(View.GONE);
            pageHost.addView(pageError,new FrameLayout.LayoutParams(-1,-1));
            pageHost.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                if(or>ol&&ob>ot&&(r-l!=or-ol||b-t!=ob-ot)){
                    reopenRail=false;closeInlineIndex();
                }
            });
            if(!BuildConfig.TAJWEEDFORMER_CARRYOVER)faultRail=new FrameLayout(activity);
            workspace.addView(pageHost,sidePanel?new LinearLayout.LayoutParams(0,-1,58f):new LinearLayout.LayoutParams(-1,0,1f));
            }
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                selectedWordLabel=Ui.text(activity,"",26f,false);
                selectedWordLabel.setTypeface(android.graphics.Typeface.DEFAULT);
                selectedWordLabel.setGravity(Gravity.CENTER);
                selectedWordLabel.setTextDirection(View.TEXT_DIRECTION_RTL);
                selectedWordLabel.setVisibility(View.GONE);
                selectedWordLabel.setPadding(0,Ui.dp(activity,4),0,Ui.dp(activity,3));
                correctionBody.addView(selectedWordLabel,new LinearLayout.LayoutParams(-1,-2));
            }
            correctionBody.addView(nativeDetail,new LinearLayout.LayoutParams(-1,-2));
            comparison=Ui.row(activity);
            comparison.setGravity(Gravity.CENTER);
            comparison.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            expectedUnit=addComparisonColumn(R.string.voice_hikma_expected);
            detectedUnit=addComparisonColumn(BuildConfig.TAJWEEDFORMER_CARRYOVER
                ?R.string.voice_carryover_detected_label:R.string.voice_hikma_detected);
            correctionBody.addView(comparison,new LinearLayout.LayoutParams(-1,-2));
            audioScope=Ui.text(activity,"",12f,false);
            audioScope.setGravity(Gravity.CENTER);
            correctionBody.addView(audioScope,new LinearLayout.LayoutParams(-1,-2));
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                wordAudioStatus=Ui.text(activity,"",13f,false);
                wordAudioStatus.setGravity(Gravity.CENTER);
                wordAudioStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                wordAudioStatus.setVisibility(View.GONE);
                correctionBody.addView(wordAudioStatus,new LinearLayout.LayoutParams(-1,-2));
                wordPostponeButton=Ui.smallButton(activity,0,
                    activity.getString(R.string.voice_quranhive_postpone),v->postponeWord());
                Ui.quietDisabledIcon(wordPostponeButton);
                wordPostponeButton.setVisibility(View.GONE);
                correctionBody.addView(wordPostponeButton,new LinearLayout.LayoutParams(-1,-2));
            }
            correctionExplanation=Ui.text(activity,"",14f,false);
            correctionExplanation.setTextDirection(View.TEXT_DIRECTION_LTR);
            correctionExplanation.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            correctionExplanation.setVisibility(View.GONE);
            correctionExplanation.setTextIsSelectable(true);
            correctionBody.addView(correctionExplanation,new LinearLayout.LayoutParams(-1,-2));
            correctionBody.addView(unlocatedDetail,new LinearLayout.LayoutParams(-1,-2));
        }
        LinearLayout bar=Ui.row(activity);bar.setGravity(Gravity.CENTER);
        listenButton=Ui.iconButton(activity,BuildConfig.TAJWEEDFORMER_CARRYOVER?R.drawable.ic_ui_play:R.drawable.ic_ui_audio,
            activity.getString(BuildConfig.TAJWEEDFORMER_CARRYOVER?R.string.voice_review_husary_verse:
                VoiceCorrectionLevel.nativeDashboard()?R.string.voice_correction_listen:R.string.voice_husary),v->listen());
        rereadButton=Ui.iconButton(activity,R.drawable.ic_ui_voice_mic,activity.getString(R.string.voice_microphone),v->reread());
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            wordListenButton=Ui.smallButton(activity,0,
                activity.getString(R.string.voice_quranhive_action),v->listenWord());
            wordListenButton.setTypeface(Ui.typeface(activity, android.graphics.Typeface.BOLD));
            wordListenButton.setContentDescription(activity.getString(R.string.voice_quranhive_action));
            Ui.quietDisabledIcon(wordListenButton);
            wordListenButton.setEnabled(false);
            bar.addView(wordListenButton,new LinearLayout.LayoutParams(-2,-2));
            LinearLayout optionalVerse=Ui.row(activity);
            optionalVerse.setGravity(Gravity.CENTER);
            optionalVerse.addView(listenButton);
            TextView verseLabel=Ui.text(activity,activity.getString(BuildConfig.TAJWEEDFORMER_CARRYOVER?R.string.voice_review_husary_verse:R.string.voice_review_listen_verse),13f,false);
            verseLabel.setOnClickListener(v->{if(listenButton.isEnabled())listen();});
            verseLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            optionalVerse.addView(verseLabel,new LinearLayout.LayoutParams(-2,-2));
            correctionBody.addView(optionalVerse,new LinearLayout.LayoutParams(-1,-2));
        }else{
            bar.addView(listenButton);
            bar.addView(rereadButton);
        }
        ack=Ui.iconButton(activity,R.drawable.ic_ui_validate,activity.getString(
            BuildConfig.TAJWEEDFORMER_CARRYOVER?R.string.voice_carryover_practised_without_recording:
            VoiceCorrectionLevel.nativeDashboard()?R.string.voice_correction_acknowledge:R.string.voice_retain),v->acknowledge());
        bar.addView(ack);
        nextButton=Ui.iconButton(activity,R.drawable.ic_ui_jump_next,activity.getString(R.string.fragility_next),v->next());
        if(atlasWordReview()&&reviewWordsButton!=null){
            reviewWordsButton.setTextSize(13f);
            Ui.quietDisabledIcon(reviewWordsButton);
            reviewWordsButton.setPaintFlags(reviewWordsButton.getPaintFlags()|android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            reviewWordsButton.setPadding(Ui.dp(activity,6),0,Ui.dp(activity,6),0);
            bar.addView(reviewWordsButton,new LinearLayout.LayoutParams(-2,Ui.dp(activity,48)));
        }else bar.addView(nextButton);
        listenButton.setEnabled(false);rereadButton.setEnabled(false);ack.setEnabled(false);nextButton.setEnabled(false);
        if(VoiceCorrectionLevel.nativeDashboard()){
            Ui.quietDisabledIcon(listenButton);Ui.quietDisabledIcon(rereadButton);
            Ui.quietDisabledIcon(ack);Ui.quietDisabledIcon(nextButton);
            bar.addView(Ui.iconButton(activity,R.drawable.ic_ui_close,activity.getString(R.string.ui_close),v->close()));
            View actions=Ui.readerActionStrip(activity,bar,true);
            if(atlasWordReview())atlasActions=actions;
            correctionPanel.addView(actions,new LinearLayout.LayoutParams(-1,-2));
            ScrollView bodyScroll=new ScrollView(activity){
                @Override protected void onMeasure(int widthSpec,int heightSpec){
                    if(!sidePanel){
                        int maximum=bodyHeight();
                        int mode=View.MeasureSpec.getMode(heightSpec);
                        if(mode!=View.MeasureSpec.UNSPECIFIED)maximum=Math.min(maximum,View.MeasureSpec.getSize(heightSpec));
                        heightSpec=View.MeasureSpec.makeMeasureSpec(maximum,View.MeasureSpec.AT_MOST);
                    }
                    super.onMeasure(widthSpec,heightSpec);
                }
            };
            bodyScroll.setFillViewport(sidePanel);
            bodyScroll.addView(correctionBody,new FrameLayout.LayoutParams(-1,-2));
            // Keep the measured detail in place while the index covers it.
            // An invisible view still contributes its natural size to measurement.
            detailHost=new FrameLayout(activity);
            detailHost.addView(bodyScroll,new FrameLayout.LayoutParams(-1,sidePanel?-1:-2));
            correctionPanel.addView(detailHost,sidePanel?new LinearLayout.LayoutParams(-1,0,1f):new LinearLayout.LayoutParams(-1,-2));
            if(!contextual)workspace.addView(correctionPanel,sidePanel?new LinearLayout.LayoutParams(0,-1,42f):new LinearLayout.LayoutParams(-1,-2));
            detailScroll=bodyScroll;
        }else column.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        if(contextual){
            overlay.addView(column,new FrameLayout.LayoutParams(-1,sidePanel?-1:-2));
            contextualHost.addView(overlay,new ViewGroup.LayoutParams(-1,sidePanel?-1:-2));
            contextualHost.setVisibility(View.VISIBLE);
            new EinkController().local(overlay,new HifzPrefs(activity));
        }else{
            overlay.addView(column,new FrameLayout.LayoutParams(-1,-1));
            root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
            if(VoiceCorrectionLevel.nativeDashboard())Ui.respectSystemBars(activity,overlay,0,0,0,0);
        }
        overlay.requestFocus();
        overlay.setOnKeyListener((v,key,event)->{if(key==KeyEvent.KEYCODE_BACK&&event.getAction()==KeyEvent.ACTION_UP){if(inlineIndex!=null){reopenRail=false;closeInlineIndex();}else close();return true;}return false;});
        try{
            if(!contextual){
            pageView=new MushafView(activity);
            pageView.setListener(this);
            if(pageHost!=null){
                pageHost.addView(pageView,0,new FrameLayout.LayoutParams(-1,-1));
                if(faultRail!=null){
                    pageView.enableNativeCorrectionRailLayout();
                    pageHost.addView(faultRail,new FrameLayout.LayoutParams(Ui.dp(activity,28),-1));
                }
                pageView.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                    if(r-l!=or-ol||b-t!=ob-ot)v.post(()->paint());
                });
            }
            else column.addView(pageView,1,new LinearLayout.LayoutParams(-1,0,1f));
            }
            if(selected==null)showEmptyPage(!activePageReview&&VoiceCorrectionLevel.nativeDashboard()&&Objects.equals(session,rememberedSession)&&rememberedPage>0
                ?rememberedPage:preferredPage);else select(selected);
        }catch(RuntimeException failed){onError(activity.getString(R.string.voice_error));}
        return true;
    }
    boolean open(){return overlay!=null;}
    void openIndex(){
        if(!open())return;
        if(inlineIndex!=null)return;
        if(atlasFolded)setAtlasFolded(false);
        if(!rows.isEmpty())showIndex(atlasWordReview()?atlasIndexEntries():new ArrayList<>(rows));
        else if(!unlocated.isEmpty())showUnlocatedDetails();
    }
    void suspend(){
        if(!open())return;
        if(!VoiceCorrectionLevel.nativeDashboard()){close();return;}
        dismissUnlocated();
        cancelReread();
        closeAudio();
        paint();
    }

    void saveState(android.os.Bundle state){
        if(!VoiceCorrectionLevel.nativeDashboard()||!open()||session==null||requestedPage<1)return;
        state.putString("nativeReviewSession",session);
        state.putInt("nativeReviewPage",requestedPage);
        state.putString("nativeReviewId",selected==null?null:selected.id);
    }

    void restorePosition(android.os.Bundle state){
        rememberedSession=state.getString("nativeReviewSession");
        rememberedPage=state.getInt("nativeReviewPage",-1);
        rememberedId=state.getString("nativeReviewId");
    }

    private void dismissUnlocated(){
        android.app.AlertDialog dialog=unlocatedDialog;
        unlocatedDialog=null;
        if(dialog!=null)dialog.dismiss();
    }

    void closeAudio(){
        stopWordAudio();
        HifzAudioDialog previous=audio;audio=null;
        if(previous!=null)previous.close();
        if(VoiceCorrectionLevel.nativeDashboard()&&listenButton!=null){
            Ui.setButtonIcon(listenButton,BuildConfig.TAJWEEDFORMER_CARRYOVER?R.drawable.ic_ui_play:R.drawable.ic_ui_audio);
            Ui.setIconDescription(listenButton,activity.getString(BuildConfig.TAJWEEDFORMER_CARRYOVER
                ?R.string.voice_review_husary_verse:R.string.voice_correction_listen));
        }
    }
    void close(){
        listenedCorrectionWord=null;
        if(overlay==null)return;
        FrameLayout old=overlay;overlay=null;
        MushafView previousPage=contextualHost==null?pageView:null;
        if(contextualHost!=null){contextualHost.setVisibility(View.GONE);if(originalContextualParams!=null)contextualHost.setLayoutParams(originalContextualParams);}
        originalContextualParams=null;
        contextualHost=null;
        if(sessionMicrophone!=null)sessionMicrophone.setEnabled(true);
        sessionMicrophone=null;
        detailHost=null;detailScroll=null;
        pageView=null;pageHost=null;pageError=null;faultRail=null;
        reopenRail=false;
        if(VoiceCorrectionLevel.nativeDashboard()){
            rememberedSession=session;
            rememberedId=selected==null?null:selected.id;
            rememberedPage=requestedPage;
        }
        painted=-1;requestedPage=-1;selected=null;rows.clear();
        nativeDetail=null;expectedUnit=null;detectedUnit=null;comparison=null;audioScope=null;correctionExplanation=null;unlocatedDetail=null;unlocated=Collections.emptyList();
        if(old.getParent() instanceof ViewGroup)((ViewGroup)old.getParent()).removeView(old);
        if(previousPage!=null)previousPage.setListener(null);
        cleanup(this::cancelReread);
        cleanup(this::closeAudio);
        selectedWordLabel=null;wordAudioStatus=null;wordListenButton=null;wordPostponeButton=null;reviewWordsButton=null;correctionNavigation=null;correctionPosition=null;previousWord=null;nextWord=null;wordReference=null;
        atlasFolded=false;atlasActions=null;atlasFoldButton=null;
        atlasVerifyMode=false;atlasTabStrip=null;atlasFaultsTab=null;atlasVerifyTab=null;
        atlasLastFaultWord=null;atlasLastDoubtWord=null;
        cleanup(this::closeInlineIndex);
        cleanup(this::dismissUnlocated);
        android.app.AlertDialog previousIndex=index;index=null;
        if(previousIndex!=null)cleanup(previousIndex::dismiss);
        if(previousPage!=null)cleanup(previousPage::destroySafely);
        cleanup(this::releaseProjection);
        livePage=null;
        cleanup(changed);
    }
    private static void cleanup(Runnable action){
        try{action.run();}
        catch(RuntimeException unavailable){android.util.Log.w("HaafidhVoice","Correction cleanup failed",unavailable);}
    }
    private void showEmptyPage(int page){
        reopenRail=false;closeInlineIndex();cancelReread();closeAudio();selected=null;
        String label=activity.getString(reportTitle())+" · "+reviewCount();
        if(VoiceCorrectionLevel.nativeDashboard())label=nativeHeading(page,null,mainCaptureBusy.getAsBoolean());
        title.setText(label);
        title.setContentDescription(title.getText()+" · "+activity.getString(R.string.voice_review_remaining));
        updateNativeDetail();
        bindWordReference(null);
        navigate(Math.max(1,Math.min(604,page)));
    }
    private void select(Event e){
        if(!open()||e==null)return;
        if(atlasFolded)setAtlasFolded(false);
        boolean keepRail=inlineRail||reopenRail;
        reopenRail=false;
        if(selected==null||!selected.word.equals(e.word))listenedCorrectionWord=null;
        closeInlineIndex();cancelReread();closeAudio();selected=e;
        if(atlasWordReview()){
            if(atlasVerifyMode)atlasLastDoubtWord=e.word;else atlasLastFaultWord=e.word;
        }
        reopenRail=keepRail;
        int category=category(e);
        Snapshot snap=new RecitationJournalStore(activity).snapshot(Instant.now());
        boolean provisional=!snap.verdicts.containsKey(e.id);
        String state=activity.getString(snap.verdicts.getOrDefault(e.id,e.verdict)==Verdict.UNCERTAIN?R.string.voice_uncertain:R.string.voice_unverified);
        String label=activity.getString(category)+" · "+e.word.surah+":"+e.word.ayah;
        String detail=state+" · "+reviewCount()+(provisional?" · "+activity.getString(R.string.voice_interim_page,e.word.page):"");
        if(partialTake&&!provisional)detail+=" · "+activity.getString(R.string.voice_review_partial);
        if(VoiceCorrectionLevel.nativeDashboard()){
            String heading=nativeHeading(e.word.page,e.word,provisional||mainCaptureBusy.getAsBoolean());
            List<Event> sameWord=new ArrayList<>();
            for(Event other:rows)if(e.word.equals(other.word))sameWord.add(other);
            if(!atlasWordReview()&&sameWord.size()>1)heading+=" · "+(sameWord.indexOf(e)+1)+"/"+sameWord.size();
            title.setText(heading);
            title.setContentDescription(heading+" · "+label+" · "+activity.getString(R.string.voice_review_remaining));
        }else title.setText(label+" · "+detail);
        updateNativeDetail();
        bindWordReference(e);
        navigate(e.word.page);
    }

    private JSONArray selectedDiagnostics(){
        if(selected==null||selected.nativeDiagnostics==null)return new JSONArray();
        if(VoiceCorrectionLevel.nativeDashboard()){
            JSONObject diagnostic=VoiceCorrectionLevel.diagnosticFor(selected);
            return diagnostic==null?new JSONArray():new JSONArray().put(diagnostic);
        }
        try{return new JSONArray(selected.nativeDiagnostics);}
        catch(JSONException invalid){return new JSONArray();}
    }

    private boolean compactPhoneSide() {
        return BuildConfig.TAJWEEDFORMER_CARRYOVER&&sidePanel&&contextualHost!=null
            &&HaafidhActivity.appliedDisplayProfile(activity)==HaafidhActivity.DisplayProfile.SMARTPHONE;
    }

    private String nativeHeading(int page,Word word,boolean provisional){
        String heading=activity.getString(provisional?R.string.voice_hikma_interim_page:R.string.voice_hikma_final_page,page);
        if(!provisional&&activePageReview&&activePageUnassessed&&rows.isEmpty())
            return heading+"\n"+activity.getString(BuildConfig.TAJWEEDFORMER_CARRYOVER?R.string.voice_v4_page_unassessed:R.string.voice_hikma_no_match);
        if(!provisional&&rows.isEmpty()&&unlocated.isEmpty()&&!hadFinalReport
                &&!new VoiceTakeStore(activity).hasEvaluatedNativeReview(session))
            return heading+"\n"+activity.getString(BuildConfig.TAJWEEDFORMER_CARRYOVER?R.string.voice_v4_page_unassessed:R.string.voice_hikma_no_match);
        if(atlasWordReview()&&!provisional){
            List<Event> unique=atlasUniqueWords();
            if(!atlasFolded&&!activePageUnassessed&&!unique.isEmpty())return activity.getString(R.string.voice_atlas_tray_title);
            if(!atlasFolded&&activePageUnassessed)return activity.getString(R.string.voice_v4_page_unassessed);
            int faults=(int)unique.stream().filter(e->!VoiceCorrectionLevel.neutral(e)).count();
            int doubts=unique.size()-faults;
            String count=faults>0?activity.getString(R.string.voice_atlas_fix_count,faults):"";
            if(doubts>0)count+=(count.isEmpty()?"":" · ")+activity.getString(R.string.voice_atlas_check_count,doubts);
            if(activePageUnassessed)return activity.getString(R.string.voice_v4_page_unassessed)
                +(count.isEmpty()?"":"\n"+count);
            return count.isEmpty()?activity.getString(R.string.voice_carryover_page_ready_short):count;
        }
        if((partialTake||activePageUnassessed)&&!provisional)heading+=" · "+activity.getString(R.string.voice_review_partial);
        int faultCount=VoiceCorrectionLevel.displayed(activity,rows).size();
        int neutralCount=rows.size()-faultCount;
        String number=faultCount==0&&(provisional||activePageUnassessed)?"":
            activity.getResources().getQuantityString(R.plurals.voice_hikma_report_count,faultCount,faultCount);
        List<Event> blockers=blockingRows(activity,rows);
        long deferredCount=rows.stream().filter(e->deferred(activity,e)).map(e->e.word).distinct().count();
        // Keep the action visible independently of the number of readings on small screens.
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&activePageReview&&contextualHost!=null&&!provisional){
            StringBuilder compact=new StringBuilder(heading);
            if(!atlasWordReview()&&!number.isEmpty())compact.append('\n').append(number);
            int state=blockers.isEmpty()?(activePageUnassessed?R.string.voice_v4_page_unassessed:
                R.string.voice_carryover_page_ready_short):R.string.voice_carryover_correct_first_short;
            // Put the required action ahead of optional notes in the narrow side column.
            boolean actionFirst=compactPhoneSide();
            if(actionFirst)compact.append('\n').append(activity.getString(state));
            if(neutralCount>0)compact.append('\n').append(activity.getString(R.string.voice_carryover_optional_short));
            if(deferredCount>0)compact.append('\n').append(activity.getString(R.string.voice_quranhive_deferred_detail));
            if(!actionFirst)compact.append('\n').append(activity.getString(state));
            return compact.toString();
        }
        if(neutralCount>0)number+=(number.isEmpty()?"":" · ")+(BuildConfig.TAJWEEDFORMER_CARRYOVER
            ?activity.getString(R.string.voice_page_optional_marks):activity.getString(R.string.voice_page_verify_count,neutralCount));
        if(deferredCount>0)number+=(number.isEmpty()?"":" · ")+activity.getString(R.string.voice_quranhive_deferred_detail);
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&blockers.size()>1){
            long words=blockers.stream().map(event->event.word).distinct().count();
            if(words<blockers.size())number+=" · "+activity.getString(R.string.voice_v4_pending_word_count,words);
        }
        return heading+"\n"+number+(word==null?"":" · "+word.surah+":"+word.ayah)
            +(activePageReview&&!provisional?"\n"+activity.getString(
                blockers.isEmpty()&&activePageUnassessed&&BuildConfig.TAJWEEDFORMER_CARRYOVER?R.string.voice_v4_page_unassessed:
                blockers.isEmpty()?R.string.voice_page_corrections_complete:R.string.voice_page_corrections_required):"");
    }

    private TextView addComparisonColumn(int label){
        LinearLayout column=Ui.column(activity);
        column.setGravity(Gravity.CENTER);
        TextView name=Ui.text(activity,activity.getString(label),12f,false);
        name.setGravity(Gravity.CENTER);
        column.addView(name,new LinearLayout.LayoutParams(-1,-2));
        TextView unit=Ui.text(activity,"",25f,false);
        unit.setTypeface(android.graphics.Typeface.DEFAULT);
        unit.setGravity(Gravity.CENTER);
        unit.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        unit.setMaxLines(1);
        column.addView(unit,new LinearLayout.LayoutParams(-1,-2));
        comparison.addView(column,new LinearLayout.LayoutParams(0,-2,1));
        return unit;
    }

    private boolean atlasWordReview(){
        return BuildConfig.TAJWEEDFORMER_CARRYOVER&&contextualHost!=null&&activePageReview;
    }

    private void setAtlasFolded(boolean folded){
        if(!atlasWordReview()||atlasFoldButton==null)return;
        atlasFolded=folded;
        if(folded){reopenRail=false;closeInlineIndex();closeAudio();}
        int visibility=folded?View.GONE:View.VISIBLE;
        if(atlasActions!=null)atlasActions.setVisibility(visibility);
        if(detailHost!=null)detailHost.setVisibility(visibility);
        updateAtlasTabs();
        updateCorrectionNavigation();
        int label=folded?R.string.voice_atlas_expand:R.string.voice_atlas_fold;
        atlasFoldButton.setRotation(folded?90f:-90f);
        atlasFoldButton.setContentDescription(activity.getString(label));
        int folio=requestedPage>0?requestedPage:contextualFolio;
        title.setText(nativeHeading(folio,selected==null?null:selected.word,mainCaptureBusy.getAsBoolean()));
        title.setContentDescription(title.getText());
    }

    void hideDuplicateBadgeCount(Button badge){
        // Retain the existing toolbar shortcut and accessibility label.
        if(open()&&atlasWordReview()&&badge!=null&&badge.length()>0)badge.setText("");
    }

    private List<Event> atlasUniqueWords(){
        return ReviewWordNavigation.stops(rows,e->true,e->e.word,
            Comparator.<Event,Boolean>comparing(VoiceCorrectionLevel::neutral)
                .thenComparing(CORRECTION_ORDER).thenComparingInt(e->Objects.equals(e.session,session)?0:1));
    }

    private List<Event> atlasIndexEntries(){
        List<Event> matches=atlasUniqueWords();
        matches.removeIf(e->VoiceCorrectionLevel.neutral(e)!=atlasVerifyMode);
        return matches;
    }

    private List<Event> atlasPaintRows(){
        // The tabs only filter presentation. Never edit journal, pending rows, or page guards.
        if(mainCaptureBusy.getAsBoolean())return rows;
        Set<Word> visible=new HashSet<>();
        for(Event e:atlasIndexEntries())visible.add(e.word);
        List<Event> matches=new ArrayList<>();
        for(Event e:rows)if(visible.contains(e.word))matches.add(e);
        return matches;
    }

    private List<Event> atlasStops(){return atlasIndexEntries();}

    private void updateAtlasTabs(){
        if(atlasTabStrip==null)return;
        List<Event> unique=atlasUniqueWords();
        atlasTabStrip.setVisibility(atlasFolded||unique.isEmpty()?View.GONE:View.VISIBLE);
        int faults=(int)unique.stream().filter(e->!VoiceCorrectionLevel.neutral(e)).count();
        setAtlasTab(atlasFaultsTab,activity.getString(R.string.voice_atlas_faults_tab,faults),!atlasVerifyMode);
        setAtlasTab(atlasVerifyTab,activity.getString(R.string.voice_atlas_doubts_tab,unique.size()-faults),atlasVerifyMode);
    }

    private void setAtlasTab(Button tab,String label,boolean active){
        if(!label.contentEquals(tab.getText()))tab.setText(label);
        tab.setSelected(active);
        tab.setTypeface(Ui.typeface(activity,active?android.graphics.Typeface.BOLD:android.graphics.Typeface.NORMAL));
        int underline=android.graphics.Paint.UNDERLINE_TEXT_FLAG;
        tab.setPaintFlags(active?tab.getPaintFlags()|underline:tab.getPaintFlags()&~underline);
    }

    private void switchAtlasGroup(boolean verify){
        if(atlasVerifyMode==verify||atlasFolded||!open())return;
        atlasVerifyMode=verify;
        Word previous=verify?atlasLastDoubtWord:atlasLastFaultWord;
        List<Event> targets=atlasIndexEntries();
        for(Event entry:targets)if(entry.word.equals(previous)){select(entry);return;}
        if(targets.isEmpty())showEmptyPage(requestedPage>0?requestedPage:contextualFolio);
        else select(targets.get(0));
    }

    private int atlasPosition(List<Event> stops){
        if(selected!=null)
            for(int i=0;i<stops.size();i++)if(stops.get(i).word.equals(selected.word))return i;
        return -1;
    }

    private void moveAtlasWord(int direction){
        List<Event> stops=atlasStops();
        int next=ReviewWordNavigation.step(atlasPosition(stops),direction,stops.size());
        if(next>=0)select(stops.get(next));
    }

    private LinearLayout buildCorrectionNavigation(){
        correctionNavigation=Ui.row(activity);
        correctionNavigation.setGravity(Gravity.CENTER_VERTICAL);
        boolean compact=compactPhoneSide();
        if(compact){
            previousWord=Ui.iconButton(activity,R.drawable.ic_ui_back,
                activity.getString(R.string.voice_review_previous_word),button->moveAtlasWord(-1));
            nextWord=Ui.iconButton(activity,R.drawable.ic_ui_jump_next,
                activity.getString(R.string.voice_review_next_word),button->moveAtlasWord(1));
        }else{
            previousWord=Ui.smallButton(activity,0,activity.getString(R.string.voice_review_previous_short),button->moveAtlasWord(-1));
            nextWord=Ui.smallButton(activity,0,activity.getString(R.string.voice_review_next_short),button->moveAtlasWord(1));
            for(Button button:new Button[]{previousWord,nextWord}){
                button.setTextSize(13f);
                Ui.quietDisabledIcon(button);
                button.setPadding(Ui.dp(activity,4),0,Ui.dp(activity,4),0);
            }
        }
        previousWord.setContentDescription(activity.getString(R.string.voice_review_previous_word));
        nextWord.setContentDescription(activity.getString(R.string.voice_review_next_word));
        correctionNavigation.addView(previousWord,new LinearLayout.LayoutParams(-2,Ui.dp(activity,48)));
        LinearLayout progress=Ui.row(activity);
        progress.setGravity(Gravity.CENTER);
        View rings=new View(activity){
            private final android.graphics.Paint ink=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y);
                ink.setColor(Ui.INK);
                ink.setStrokeWidth(Ui.dp(activity,1));
                ink.setStyle(android.graphics.Paint.Style.STROKE);
                canvas.drawCircle(x,y,r*.88f,ink);
                canvas.drawCircle(x,y,r*.61f,ink);
                ink.setStyle(android.graphics.Paint.Style.FILL);
                canvas.drawCircle(x,y,r*.28f,ink);
            }
        };
        rings.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        rings.setClickable(false);
        LinearLayout.LayoutParams ringParams=new LinearLayout.LayoutParams(Ui.dp(activity,20),Ui.dp(activity,20));
        ringParams.rightMargin=Ui.dp(activity,4);
        progress.addView(rings,ringParams);
        correctionPosition=Ui.text(activity,"",14f,true);
        correctionPosition.setGravity(Gravity.CENTER);
        correctionPosition.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        progress.addView(correctionPosition,new LinearLayout.LayoutParams(-2,-2));
        correctionNavigation.addView(progress,new LinearLayout.LayoutParams(0,-2,1f));
        correctionNavigation.addView(nextWord,new LinearLayout.LayoutParams(-2,Ui.dp(activity,48)));
        return correctionNavigation;
    }

    private void updateCorrectionNavigation(){
        if(correctionNavigation==null)return;
        List<Event> stops=atlasStops();
        int current=atlasPosition(stops), remaining=stops.size();
        boolean provisional=mainCaptureBusy.getAsBoolean()||activePageUnassessed;
        correctionNavigation.setVisibility(atlasFolded||provisional&&remaining==0?View.GONE:View.VISIBLE);
        String label=current>=0
            ?activity.getString(R.string.voice_review_word_position,current+1,remaining)
            :activity.getResources().getQuantityString(R.plurals.voice_review_words_remaining,remaining,remaining);
        if(!label.contentEquals(correctionPosition.getText()))correctionPosition.setText(label);
        boolean covered=inlineIndex!=null&&!inlineRail;
        previousWord.setEnabled(!covered&&ReviewWordNavigation.step(current,-1,remaining)>=0);
        nextWord.setEnabled(!covered&&ReviewWordNavigation.step(current,1,remaining)>=0);
    }

    private void updateReviewWordsButton(){
        if(reviewWordsButton==null)return;
        int label=inlineIndex==null?R.string.voice_review_show_words:R.string.voice_review_close_words;
        reviewWordsButton.setText(label);
        reviewWordsButton.setContentDescription(activity.getString(label));
        reviewWordsButton.setVisibility((atlasWordReview()?atlasIndexEntries():rows).isEmpty()?View.GONE:View.VISIBLE);
    }

    private int reviewWordLabel(Event event){
        return BuildConfig.TAJWEEDFORMER_CARRYOVER&&VoiceCorrectionLevel.neutral(event)
            ?R.string.voice_review_unrecognized_word:category(event);
    }

    private void updateNativeDetail(){
        updateAtlasTabs();
        updateReviewWordsButton();
        updateCorrectionNavigation();
        if(nativeDetail==null)return;
        JSONObject diagnostic=selectedDiagnostics().optJSONObject(0);
        boolean lexical=selected!=null&&(selected.category==Category.OMITTED_WORD||selected.category==Category.SKIPPED_PASSAGE);
        String detail="";
        if(selected!=null){
            String categoryLabel=BuildConfig.TAJWEEDFORMER_CARRYOVER&&VoiceCorrectionLevel.neutral(selected)
                ?activity.getString(R.string.voice_review_unrecognized_word)
                :diagnostic==null||lexical?activity.getString(category(selected)):diagnosticKind(diagnostic);
            // The chosen Arabic word remains in context; coordinates belong to navigation,
            // not the normal correction result. The previous report remains available on tap.
            detail=BuildConfig.TAJWEEDFORMER_CARRYOVER
                ?categoryLabel:categoryLabel+" · "+selected.word.surah+":"+selected.word.ayah;
            if(deferred(activity,selected))detail+=" · "+activity.getString(R.string.voice_quranhive_deferred_detail);
            if(displayUncertain(activity,selected,selected.verdict)&&!VoiceCorrectionLevel.neutral(selected))
                detail+=" · "+activity.getString(R.string.voice_uncertain);
        }
        nativeDetail.setText(detail);
        nativeDetail.setVisibility(detail.isEmpty()?View.GONE:View.VISIBLE);
        boolean carryoverSounds=selected!=null&&CARRYOVER_ENGINE.equals(selected.engine)
            &&NativeDiagnosticPedagogy.isCarryoverSoundSubstitution(diagnostic);
        String expected,detected;
        if(carryoverSounds){
            String[] pair=NativeDiagnosticPedagogy.carryoverSoundPair(diagnostic);
            expected=pair==null?"":pair[0];
            detected=pair==null?"":pair[1];
        }else{
            expected=lexical?NativeDiagnosticPedagogy.referenceWord(diagnostic):NativeDiagnosticPedagogy.displayedUnit(diagnostic,true);
            detected=NativeDiagnosticPedagogy.displayedUnit(diagnostic,false);
        }
        comparison.setVisibility(selected!=null&&(!expected.isEmpty()||!lexical&&!detected.isEmpty())?View.VISIBLE:View.GONE);
        expectedUnit.setText(expected.isEmpty()?"—":expected);
        detectedUnit.setText(detected.isEmpty()?"—":detected);
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER){
            audioScope.setText(R.string.voice_hikma_hussary_whole_verse);
            audioScope.setVisibility(selected==null?View.GONE:View.VISIBLE);
        }
        if(correctionExplanation!=null){
            // Explain only the native diagnostic actually provided by Hikma.
            // Never manufacture a word or pronunciation for a missing signal.
            String explanation=VoiceCorrectionLevel.nativeDashboard()
                ?ConsonantPedagogy.explain(activity,selected)
                :diagnostic==null||lexical?"":compactNativeExplanation(diagnostic);
            if(VoiceCorrectionLevel.neutral(selected))explanation=atlasWordReview()?"":activity.getString(BuildConfig.TAJWEEDFORMER_CARRYOVER
                ?R.string.voice_page_optional_word:VoiceCorrectionLevel.skipped(selected)
                    ?R.string.voice_v4_skipped_word:R.string.voice_page_verify_word);
            if(VoiceCorrectionLevel.nativeDashboard()&&selected==null&&partialTake&&!activePageReview&&!mainCaptureBusy.getAsBoolean())
                explanation=activity.getString(R.string.voice_review_unrecognized);
            correctionExplanation.setText(explanation.trim());
            correctionExplanation.setVisibility(explanation.trim().isEmpty()?View.GONE:View.VISIBLE);
        }
        if(unlocatedDetail!=null){
            unlocatedDetail.setText(activity.getString(R.string.voice_native_unlocated,unlocated.size()));
            unlocatedDetail.setVisibility(unlocated.size()>0?View.VISIBLE:View.GONE);
        }
    }

    private String reviewCount(){
        return countLabel(rows);
    }

    private void showNativeDetails(){
        JSONArray local=selectedDiagnostics();
        List<String> lines=new ArrayList<>();
        if(VoiceCorrectionLevel.nativeDashboard()&&selected!=null
                &&(selected.category==Category.OMITTED_WORD||selected.category==Category.SKIPPED_PASSAGE)){
            lines.add(activity.getString(category(selected))+" · "+selected.word.surah+":"+selected.word.ayah);
            String word=NativeDiagnosticPedagogy.referenceWord(local.optJSONObject(0));
            if(!word.isEmpty())lines.add(word);
        }else for(int i=0;i<local.length();i++){
            JSONObject d=local.optJSONObject(i);
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                String expected=d.optString("expectedPh"), actual=d.optString("predictedPh");
                lines.add(pedagogicalText(d)+(expected.isEmpty()&&actual.isEmpty()?"":"\n"+expected+" → "+actual));
            }else lines.add(VoiceCorrectionLevel.nativeDashboard()?pedagogicalText(d):pedagogicalText(d)+"\n"+diagnosticText(d));
        }
        if(VoiceCorrectionLevel.nativeDashboard()){
            String explanation=ConsonantPedagogy.explain(activity,selected);
            if(!explanation.isEmpty())lines.add(explanation);
        }
        lines.add(activity.getString(R.string.voice_hikma_disclaimer));
        new android.app.AlertDialog.Builder(activity)
            .setTitle(reportTitle()).setMessage(android.text.TextUtils.join("\n\n",lines))
            .setPositiveButton(android.R.string.ok,null).show();
    }

    private void showUnlocatedDetails(){
        if(!open()||unlocated.isEmpty())return;
        showUnlocatedDetails(0);
    }

    private void showUnlocatedDetails(int position){
        VoiceTakeStore.UnlocatedDiagnostic signal=unlocated.get(position);
        LinearLayout panel=Ui.column(activity);
        int pad=Ui.dp(activity,16);
        panel.setPadding(pad,pad,pad,pad);
        panel.addView(Ui.text(activity,pedagogicalText(signal.detail)+"\n"+diagnosticText(signal.detail),14f,false));
        LinearLayout actions=Ui.row(activity);
        actions.setGravity(Gravity.CENTER);
        panel.addView(actions);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.voice_native_unlocated,unlocated.size())
                +" · "+(position+1)+"/"+unlocated.size())
            .setView(panel).setPositiveButton(android.R.string.ok,null).create();
        actions.addView(Ui.iconButton(activity,R.drawable.ic_ui_validate,
            activity.getString(R.string.voice_correction_acknowledge),v->{
                if(mainCaptureBusy.getAsBoolean())return;
                try{
                    new VoiceTakeStore(activity).acknowledgeUnlocated(session,signal);
                    List<VoiceTakeStore.UnlocatedDiagnostic> remaining=new ArrayList<>(unlocated);
                    remaining.remove(position);
                    unlocated=remaining;
                    dialog.dismiss();
                    if(selected==null)showEmptyPage(requestedPage);else select(selected);
                    changed.run();
                    if(!remaining.isEmpty())showUnlocatedDetails(Math.min(position,remaining.size()-1));
                }catch(Exception failed){
                    Toast.makeText(activity,R.string.voice_error,Toast.LENGTH_SHORT).show();
                }
            }));
        if(unlocated.size()>1)actions.addView(Ui.iconButton(activity,R.drawable.ic_ui_jump_next,
            activity.getString(R.string.fragility_next),v->{
                dialog.dismiss();
                showUnlocatedDetails((position+1)%unlocated.size());
            }));
        unlocatedDialog=dialog;
        dialog.setOnDismissListener(ignored->{if(unlocatedDialog==dialog)unlocatedDialog=null;});
        dialog.show();
    }

    private String diagnosticKind(JSONObject d){
        if(d==null)return "";
        List<String> parts=new ArrayList<>();
        Set<String> rules=NativeDiagnosticPedagogy.rules(d);
        if(!d.optBoolean("isWordRepeat") && "tajweed".equals(d.optString("kind")) && !rules.isEmpty()){
            for(String rule:rules){
                int label=0;
                switch(rule){
                    case "Shadda":label=R.string.voice_ped_shadda;break;
                    case "Madd":label=R.string.voice_ped_madd;break;
                    case "Ghunnah":label=R.string.voice_ped_ghunnah;break;
                    case "Qalqalah":label=R.string.voice_ped_qalqalah;break;
                    case "Ikhfāʾ":label=R.string.voice_ped_ikhfaa;break;
                }
                parts.add(label==0?rule:activity.getString(label));
            }
        }else{
            String kind=d.optString("kind"),operation=d.optString("operation");
            if(d.optBoolean("isWordRepeat"))parts.add(activity.getString(R.string.voice_native_repeat));
            else if("tashkeel".equals(kind))parts.add(activity.getString(
                "delete".equals(operation)?R.string.voice_hikma_vowel_delete:
                "insert".equals(operation)?R.string.voice_hikma_vowel_insert:
                "replace".equals(operation)?R.string.voice_hikma_vowel_replace:R.string.voice_ped_vowel));
            else if("normal".equals(kind))parts.add(activity.getString(
                "delete".equals(operation)?R.string.voice_hikma_sound_delete:
                "insert".equals(operation)?R.string.voice_hikma_sound_insert:
                "replace".equals(operation)?R.string.voice_hikma_sound_replace:R.string.voice_native_pronunciation));
            else if("tajweed".equals(kind))parts.add(activity.getString(R.string.voice_hikma_tajweed_unspecified));
            else if(!kind.isEmpty())parts.add(kind);
        }
        return android.text.TextUtils.join(" · ",parts);
    }

    // The heading already describes the localized diagnostic family and the columns show
    // the two native units. Keep the main correction panel compact in FR/EN/WO.
    private String compactNativeExplanation(JSONObject d){
        if(d==null)return "";
        List<String> parts=new ArrayList<>();
        if(!VoiceCorrectionLevel.nativeDashboard()&&d.optInt("expectedLen",-1)>0&&d.optInt("predictedLen",-1)>=0)
            parts.add(activity.getString(R.string.voice_ped_lengths,d.optInt("expectedLen"),d.optInt("predictedLen")));
        String word=NativeDiagnosticPedagogy.referenceWord(d);
        if(!word.isEmpty())parts.add(activity.getString(NativeDiagnosticPedagogy.wordSupportsExpected(d)
            ?R.string.voice_ped_reference_match:R.string.voice_ped_reference_word,word));
        return android.text.TextUtils.join("\n",parts);
    }

    private String pedagogicalText(JSONObject d){
        if(d==null)return "";
        List<String> parts=new ArrayList<>();
        String kind=diagnosticKind(d);
        if(!kind.isEmpty())parts.add(kind);
        String expected=NativeDiagnosticPedagogy.displayedUnit(d,true);
        String detected=NativeDiagnosticPedagogy.displayedUnit(d,false);
        // Preserve native raw symbols in details; never translate unknown tokens by guessing.
        if(!expected.isEmpty())parts.add(activity.getString(R.string.voice_native_expected,expected));
        if(!detected.isEmpty())parts.add(activity.getString(R.string.voice_native_detected,detected));
        if(!VoiceCorrectionLevel.nativeDashboard()&&d.optInt("expectedLen",-1)>0&&d.optInt("predictedLen",-1)>=0)
            parts.add(activity.getString(R.string.voice_ped_lengths,d.optInt("expectedLen"),d.optInt("predictedLen")));
        String word=NativeDiagnosticPedagogy.referenceWord(d);
        if(!word.isEmpty())parts.add(activity.getString(NativeDiagnosticPedagogy.wordSupportsExpected(d)
            ?R.string.voice_ped_reference_match:R.string.voice_ped_reference_word,word));
        return android.text.TextUtils.join(" · ",parts);
    }

    private String diagnosticText(JSONObject detail){
        if(detail==null)return "";
        String kind=detail.optString("kind");
        int category="tajweed".equals(kind)?R.string.voice_native_tajweed
            :"tashkeel".equals(kind)?R.string.voice_native_vowel:R.string.voice_native_pronunciation;
        String operation=detail.optString("operation");
        int op="insert".equals(operation)?R.string.voice_native_insert
            :"delete".equals(operation)?R.string.voice_native_delete
            :"replace".equals(operation)?R.string.voice_native_replace:0;
        List<String> parts=new ArrayList<>();parts.add(activity.getString(category));
        if(detail.optBoolean("isWordRepeat"))parts.add(activity.getString(R.string.voice_native_repeat));
        else if(op!=0)parts.add(activity.getString(op));
        for(String key:new String[]{"expectedSymbol","predictedSymbol","expectedLen","predictedLen"}){
            if(detail.isNull(key)||detail.optString(key).isEmpty())continue;
            int label=key.startsWith("expected")?R.string.voice_native_expected:R.string.voice_native_detected;
            parts.add(activity.getString(label,detail.optString(key)));
        }
        Set<String> rules=new LinkedHashSet<>();
        for(String key:new String[]{"refRules","insertedRules","replacedRules","missingRules"}){
            JSONArray array=detail.optJSONArray(key);
            if(array==null)continue;
            for(int i=0;i<array.length();i++){
                JSONObject rule=array.optJSONObject(i);
                if(rule==null)continue;
                String name=rule.optString("nameAr");
                if(name.isEmpty())name=rule.optString("nameEn");
                if(!name.isEmpty())rules.add(name);
            }
        }
        parts.addAll(rules);
        return android.text.TextUtils.join(" · ",parts);
    }

    private static int category(Event e){
        if(VoiceCorrectionLevel.neutral(e))return R.string.voice_page_verify_label;
        if(e.category==Category.NATIVE_PRONUNCIATION)return R.string.voice_native_pronunciation;
        if(e.category==Category.NATIVE_VOWEL)return R.string.voice_native_vowel;
        if(e.category==Category.NATIVE_TAJWEED)return R.string.voice_native_tajweed;
        if(e.category==Category.OMITTED_WORD)return R.string.voice_omitted;
        if(e.category==Category.ADDED_WORD)return R.string.voice_added;
        if(e.category==Category.SKIPPED_PASSAGE)return R.string.voice_skipped;
        return R.string.voice_wrong;
    }

    private void navigate(int page){
        updateCorrectionNavigation();
        ack.setEnabled(false);rereadButton.setEnabled(false);listenButton.setEnabled(false);
        if(nextButton!=null)nextButton.setEnabled(!rows.isEmpty());
        if(contextualHost!=null){
            requestedPage=page;
            if(page==contextualFolio){
                releaseProjection();
                pageView=livePage;
                painted=pageView!=null&&pageView.isPaintedFolio(page)?page:-1;
                paint();
            }else{
                try{
                    if(projectedPage==null){
                        if(livePage==null||!(livePage.getParent() instanceof FrameLayout))
                            throw new IllegalStateException("No contextual Mushaf frame");
                        FrameLayout frame=(FrameLayout)livePage.getParent();
                        liveVisibility=livePage.getVisibility();
                        liveAccessibility=livePage.getImportantForAccessibility();
                        projectedPage=new MushafView(activity);
                        projectedPage.setListener(this);
                        frame.addView(projectedPage,new FrameLayout.LayoutParams(-1,-1));
                        livePage.setVisibility(View.INVISIBLE);
                        livePage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                    }
                    pageView=projectedPage;
                    if(pageView.isPaintedFolio(page)){painted=page;paint();return;}
                    painted=-1;
                    pageView.showCorrectionFullPreparedPage(page,GeometryRepository.get(activity).lineIdsOnPage(page));
                }catch(RuntimeException failed){onError(activity.getString(R.string.voice_error));}
            }
            return;
        }
        if(faultRail!=null){
            boolean right=railOnRight(page);
            int width=Ui.dp(activity,28);
            FrameLayout.LayoutParams sheet=(FrameLayout.LayoutParams)pageView.getLayoutParams();
            if(sheet.leftMargin!=(right?0:width)||sheet.rightMargin!=(right?width:0)){
                sheet.leftMargin=right?0:width;
                sheet.rightMargin=right?width:0;
                pageView.setLayoutParams(sheet);
            }
            faultRail.setLayoutParams(new FrameLayout.LayoutParams(width,-1,right?Gravity.RIGHT:Gravity.LEFT));
        }
        if(painted==page){paint();return;}
        if(faultRail!=null)faultRail.removeAllViews();
        painted=-1;requestedPage=page;
        if(pageView==null){onError(activity.getString(R.string.voice_error));return;}
        if(pageError!=null)pageError.setVisibility(View.GONE);
        try{pageView.showCorrectionVisiblePage(page,GeometryRepository.get(activity).lineIdsOnPage(page));}
        catch(RuntimeException failed){onError(activity.getString(R.string.voice_error));}
    }

    private void releaseProjection(){
        MushafView previous=projectedPage;projectedPage=null;
        if(previous!=null){
            previous.setListener(null);
            try{previous.destroySafely();}
            finally{if(livePage!=null){livePage.setVisibility(liveVisibility);livePage.setImportantForAccessibility(liveAccessibility);}}
        }
    }

    private void showIndex(List<Event> entries){
        if(!open()||entries.isEmpty()||index!=null)return;
        if(VoiceCorrectionLevel.nativeDashboard()){showInlineIndex(entries);return;}
        CharSequence[] labels=new CharSequence[entries.size()];
        int checked=-1;
        for(int i=0;i<entries.size();i++){
            Event e=entries.get(i);
            labels[i]=(displayUncertain(activity,e,e.verdict)?"? ":"! ")
                +activity.getString(R.string.voice_word_reference,e.word.page,e.word.surah,e.word.ayah,e.word.index)
                +" · "+activity.getString(category(e));
            if(selected==e)checked=i;
        }
        index=new android.app.AlertDialog.Builder(activity).setTitle(
                activity.getString(R.string.voice_report)+" · "+countLabel(rows))
            .setSingleChoiceItems(labels,checked,(dialog,which)->{
                dialog.dismiss();
                Event entry=entries.get(which);
                if(open()&&rows.contains(entry))select(entry);
            })
            .setNegativeButton(android.R.string.cancel,null).create();
        index.setOnDismissListener(dialog->index=null);
        index.show();
    }
    // Use a non-modal overlay while the original QCF viewport stays measured.
    // Reopening a rail after navigation may only restore it if it still fits.
    private void showInlineIndex(List<Event> entries){showInlineIndex(entries,false);}
    private void showInlineIndex(List<Event> entries,boolean railOnly){
        showInlineIndex(entries,railOnly,false);
    }
    private void showInlineIndex(List<Event> entries,boolean railOnly,boolean lineChoice){
        if((pageHost==null&&contextualHost==null)||pageView==null||inlineIndex!=null)return;
        cancelReread();closeAudio();
        final List<Event> items=new ArrayList<>(entries);
        LinearLayout panel=Ui.column(activity);
        panel.setBackgroundColor(Ui.PAPER);panel.setClickable(true);
        LinearLayout heading=Ui.row(activity);
        heading.addView(Ui.iconButton(activity,R.drawable.ic_ui_close,activity.getString(R.string.ui_close),v->{reopenRail=false;closeInlineIndex();}));
        TextView label=Ui.text(activity,lineChoice?activity.getString(R.string.voice_quranhive_choose_word):
            activity.getString(R.string.voice_report)+" · "+countLabel(rows),14f,false);
        label.setGravity(Gravity.CENTER_VERTICAL);
        androidx.core.view.ViewCompat.setAccessibilityHeading(label,true);
        heading.addView(label,new LinearLayout.LayoutParams(0,Ui.dp(activity,48),1f));
        if(contextualHost==null||lineChoice)panel.addView(heading);
        ListView list=new ListView(activity);
        Map<Word,String> choiceWords=new java.util.HashMap<>();
        BaseAdapter adapter=new BaseAdapter(){
            @Override public int getCount(){return items.size();}
            @Override public Object getItem(int position){return items.get(position);}
            @Override public long getItemId(int position){return position;}
            @Override public View getView(int position,View recycled,ViewGroup parent){
                Event e=items.get(position);
                TextView row=recycled instanceof TextView?(TextView)recycled:Ui.text(activity,"",14f,false);
                String signal=BuildConfig.TAJWEEDFORMER_CARRYOVER?carryoverShape(e):
                    displayMarker(e,displayUncertain(activity,e,e.verdict));
                row.setTextDirection(View.TEXT_DIRECTION_LTR);
                String word=choiceWords.get(e.word);
                String full=(word==null?"":"\u2067"+word+"\u2069 · ")+signal+" "
                    +activity.getString(R.string.voice_word_reference,e.word.page,e.word.surah,e.word.ayah,e.word.index)
                    +" · "+activity.getString(category(e));
                String visibleChoice=full;
                if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&(contextualHost!=null||lineChoice)){
                    String name=word==null||word.isEmpty()
                        ?activity.getString(R.string.voice_review_verse_word,e.word.ayah,e.word.index)
                        :"\u2067"+word+"\u2069";
                    visibleChoice=name+(atlasWordReview()&&word!=null&&!word.isEmpty()
                        ?" · "+e.word.surah+":"+e.word.ayah:"")+" · "+activity.getString(reviewWordLabel(e));
                }
                row.setText(inlineRail?e.word.page+"\n"+(position+1)
                    +(BuildConfig.TAJWEEDFORMER_CARRYOVER?"":signal):visibleChoice);
                row.setContentDescription(visibleChoice);
                row.setGravity(inlineRail?Gravity.CENTER:Gravity.CENTER_VERTICAL);
                int targetHeight=Ui.dp(activity,48);
                row.setMinimumHeight(targetHeight);
                row.setMinHeight(targetHeight);
                int pad=Ui.dp(activity,inlineRail?2:12);
                row.setTextSize(inlineRail?12f:14f);
                row.setPadding(pad,Ui.dp(activity,8),pad,Ui.dp(activity,8));
                row.setBackgroundColor(selected==e?0xffdedbd2:Ui.PAPER);
                return row;
            }
        };
        list.setAdapter(adapter);
        if((lineChoice||contextualHost!=null)&&BuildConfig.TAJWEEDFORMER_CARRYOVER)WORD_INDEX.execute(()->{
            Map<Word,String> loaded=new java.util.HashMap<>();
            for(Event item:items)try{
                QuranHiveWordReference reference=QuranHiveWordStore.shared(activity).lookup(item.word);
                if(reference!=null)loaded.put(item.word,reference.text);
            }catch(java.io.IOException unavailable){/* exact coordinates stay displayed */}
            activity.runOnUiThread(()->{
                if(inlineIndex!=panel||loaded.isEmpty())return;
                choiceWords.putAll(loaded);adapter.notifyDataSetChanged();
            });
        });
        list.setOnItemClickListener((parent,view,position,id)->{
            Event entry=items.get(position);
            if(open()&&rows.contains(entry))select(entry);
        });
        panel.addView(list,new LinearLayout.LayoutParams(-1,0,1f));
        inlineIndex=panel;inlineRail=false;
        updateReviewWordsButton();
        updateCorrectionNavigation();
        if(contextualHost!=null){
            // Keep two full-size choices visible instead of cropping the second line.
            // Larger lists scroll in the same detail area. The action strip stays in place.
            detailScroll.setVisibility(View.INVISIBLE);
            panel.setPadding(0,0,0,0);
            int visibleChoices=Math.min(2,items.size());
            boolean twoWordPreview=lineChoice&&BuildConfig.TAJWEEDFORMER_CARRYOVER;
            int minimum=twoWordPreview?Ui.dp(activity,48+visibleChoices*48+3):Ui.dp(activity,104);
            int height=lineChoice?Math.max(detailScroll.getHeight(),minimum):detailScroll.getHeight();
            if(sidePanel&&detailHost.getHeight()>0)height=Math.min(height,detailHost.getHeight());
            detailHost.addView(panel,new FrameLayout.LayoutParams(-1,height));
            int checked=items.indexOf(selected);
            if(twoWordPreview&&items.size()<=2)list.setSelection(0);
            else if(checked>=0)list.setSelection(checked);
            paint();
            return;
        }
        if(railOnly)panel.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams sheet=(FrameLayout.LayoutParams)pageView.getLayoutParams();
        FrameLayout.LayoutParams popup=new FrameLayout.LayoutParams(-1,
            Math.min(Ui.dp(activity,144),Math.max(Ui.dp(activity,96),pageHost.getHeight()/3)),
            Gravity.TOP);
        popup.leftMargin=sheet.leftMargin;
        popup.rightMargin=sheet.rightMargin;
        pageHost.addView(panel,popup);
        pageView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if(nextButton!=null)nextButton.setEnabled(false);
        ack.setEnabled(false);listenButton.setEnabled(false);rereadButton.setEnabled(false);
        int checked=items.indexOf(selected);if(checked>=0)list.setSelection(checked);
        // Only the full session index may become a persistent rail; a word-specific
        // choice remains temporary. Never resize the WebView or steal a reserved gutter.
        if(!lineChoice&&items.size()==rows.size()&&painted>0)measureRail(panel,heading,list,railOnly);
        else if(railOnly)closeInlineIndex();
    }
    private void measureRail(LinearLayout panel,LinearLayout heading,ListView list,boolean railOnly){
        final long generation=++indexGeneration;
        final MushafView measured=pageView;
        final int folio=painted;
        final long render=measured.voiceMarkerGeneration();
        final int nativeWidth=measured.getWidth();
        if(nativeWidth<=0){if(railOnly)closeInlineIndex();return;}
        String js="(function(){var h=document.getElementById('box'),m=document.getElementById('mushaf');"
            +"if(!h||!m)return null;var f=h.getBoundingClientRect(),q=m.getBoundingClientRect();"
            +"if(f.width<=0||q.width<=0)return null;var l=q.left-12,r=q.right+12;"
            +"['sidemarks','centermark','rubmark','pagebadge','voice-anomaly-margin'].forEach(function(id){"
            +"var el=document.getElementById(id);if(!el)return;var nodes=id==='voice-anomaly-margin'?Array.from(el.children):[el];"
            +"nodes.forEach(function(n){var b=n.getBoundingClientRect();if(!b.width||!b.height)return;"
            +"if(b.right<=q.left)l=Math.min(l,b.left-4);else if(b.left>=q.right)r=Math.max(r,b.right+4);"
            +"else if(b.left<q.left)l=Math.min(l,b.left-4);else if(b.right>q.right)r=Math.max(r,b.right+4);});});"
            +"return [Math.max(0,l-f.left),Math.max(0,f.right-r),f.width];})()";
        measured.evaluateJavascript(js,value->{
            if(generation!=indexGeneration||inlineIndex!=panel||pageView!=measured||painted!=folio
                    ||render!=measured.voiceMarkerGeneration()||nativeWidth!=measured.getWidth()){
                if(railOnly&&inlineIndex==panel)closeInlineIndex();
                return;
            }
            try{
                JSONArray bounds=new JSONArray(value);
                double cssWidth=bounds.getDouble(2);
                if(!(cssWidth>0))return;
                double pxPerCss=nativeWidth/cssWidth;
                double density=activity.getResources().getDisplayMetrics().density;
                double left=bounds.getDouble(0)*pxPerCss/density;
                double right=bounds.getDouble(1)*pxPerCss/density;
                double available=Math.max(left,right);
                if(!Double.isFinite(available)||available<56||pageHost.getHeight()<Ui.dp(activity,96)
                        ||activity.getResources().getConfiguration().fontScale>1.3f)return;
                int width=Ui.dp(activity,Math.min(64,(int)Math.floor(available-8)));
                inlineRail=true;
                boolean dockLeft=left>=right;
                FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(width,-1,
                    dockLeft?Gravity.LEFT:Gravity.RIGHT);
                // The measurements start at the WebView edge. Keep the native
                // folio gutter clear when the index docks on the same side.
                FrameLayout.LayoutParams sheet=(FrameLayout.LayoutParams)measured.getLayoutParams();
                params.leftMargin=dockLeft?sheet.leftMargin:0;
                params.rightMargin=dockLeft?0:sheet.rightMargin;
                panel.setLayoutParams(params);panel.setVisibility(View.VISIBLE);
                // Header title is redundant in a symbol rail; retain the existing close icon.
                if(heading.getChildCount()>1)heading.getChildAt(1).setVisibility(View.GONE);
                pageView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
                ((BaseAdapter)list.getAdapter()).notifyDataSetChanged();
                paint();
            }catch(Exception invalid){/* keep the safe temporary index */}
            finally{if(railOnly&&inlineIndex==panel&&!inlineRail)closeInlineIndex();}
        });
    }
    private void closeInlineIndex(){
        ++indexGeneration;
        if(inlineIndex==null)return;
        if(inlineIndex.getParent() instanceof ViewGroup)((ViewGroup)inlineIndex.getParent()).removeView(inlineIndex);
        inlineIndex=null;inlineRail=false;
        updateReviewWordsButton();
        updateCorrectionNavigation();
        if(detailScroll!=null)detailScroll.setVisibility(View.VISIBLE);
        if(pageView!=null)pageView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if(open()&&painted>0)paint();
    }
    private void paint(){
        if(!open()||painted<1||pageView==null||!pageView.isPaintedFolio(painted))return;
        // Markers and buttons describe the same frame, so project the journal just once.
        Map<String,Verdict> verdicts=new RecitationJournalStore(activity).snapshot(Instant.now()).verdicts;
        markers(pageView,painted,atlasWordReview()?atlasPaintRows():rows,selected==null?null:selected.id,true,verdicts,
            faultRail==null?null:railCallback(),!mainCaptureBusy.getAsBoolean());
        if(reopenRail&&inlineIndex==null&&!rows.isEmpty()){
            reopenRail=false;showInlineIndex(new ArrayList<>(rows),true);return;
        }
        boolean covered=inlineIndex!=null&&!inlineRail;
        if(sessionMicrophone!=null)sessionMicrophone.setEnabled(mainCaptureBusy.getAsBoolean());
        if(nextButton!=null)nextButton.setEnabled(!covered&&!rows.isEmpty()&&(selected==null||rows.size()>1));
        if(selected==null||painted!=selected.word.page||covered){
            listenButton.setEnabled(false);ack.setEnabled(false);rereadButton.setEnabled(false);
            if(wordListenButton!=null)wordListenButton.setEnabled(false);
            if(wordPostponeButton!=null)wordPostponeButton.setVisibility(View.GONE);
            return;
        }
        boolean captureBusy=mainCaptureBusy.getAsBoolean();
        listenButton.setEnabled(reread==null&&(!VoiceCorrectionLevel.nativeDashboard()||!captureBusy));
        if(VoiceCorrectionLevel.nativeDashboard()&&audio==null)
            Ui.setIconDescription(listenButton,activity.getString(BuildConfig.TAJWEEDFORMER_CARRYOVER?R.string.voice_review_husary_verse:R.string.voice_review_listen_verse));
        Verdict verdict=verdicts.get(selected.id);
        // A live preview is view-only until Tilawa has finalized the take.
        boolean finalized=verdict==Verdict.SIGNALLED||verdict==Verdict.UNCERTAIN;
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            ack.setEnabled(finalized&&reread==null&&!captureBusy&&selected.word.equals(listenedCorrectionWord));
        }else ack.setEnabled(VoicePageReviewPolicy.canAcknowledge(finalized,reread!=null,captureBusy,
            activePageReview,failedNativeRetries.contains(selected.id)));
        boolean eligible=!VoiceCorrectionLevel.nativeDashboard()||CARRYOVER_ENGINE.equals(selected.engine)
            ||priority(selected)==NativeDiagnosticPedagogy.Priority.MAJOR;
        rereadButton.setEnabled(!BuildConfig.TAJWEEDFORMER_CARRYOVER
            &&(reread!=null||eligible&&finalized&&!mainCaptureBusy.getAsBoolean()));
        if(wordListenButton!=null)wordListenButton.setEnabled(wordLookupFinished&&finalized&&!captureBusy);
        updatePostponeAction(verdict);
    }

    private boolean canPostpone(Verdict verdict){
        return selected!=null&&painted==selected.word.page&&VoicePageReviewPolicy.canPostponeWord(
            BuildConfig.TAJWEEDFORMER_CARRYOVER,
            verdict==Verdict.SIGNALLED&&!VoiceCorrectionLevel.neutral(selected)&&!deferred(activity,selected),
            wordAudioFailed,mainCaptureBusy.getAsBoolean(),selected.word.equals(listenedCorrectionWord));
    }

    private void updatePostponeAction(Verdict verdict){
        if(wordPostponeButton==null)return;
        boolean available=canPostpone(verdict)&&!(inlineIndex!=null&&!inlineRail);
        wordPostponeButton.setVisibility(available?View.VISIBLE:View.GONE);
        wordPostponeButton.setEnabled(available);
    }

    private void postponeWord(){
        if(!open()||wordPostponeButton==null||!wordPostponeButton.isEnabled()||selected==null)return;
        Event target=selected;
        Map<String,Verdict> snapshot=new RecitationJournalStore(activity).snapshot(Instant.now()).verdicts;
        if(!canPostpone(snapshot.get(target.id)))return;
        android.content.SharedPreferences.Editor edit=deferredPreferences(activity).edit();
        for(Event event:rows)
            if(event.word.equals(target.word)&&event.session.equals(target.session)&&event.mode.equals(target.mode)
                    &&snapshot.get(event.id)==Verdict.SIGNALLED&&!VoiceCorrectionLevel.neutral(event))
                edit.putBoolean(event.id,true);
        // Only a presentation preference. A report stays SIGNALLED, uncredited,
        // and visible after reopening; no journal decision or schedule is written.
        if(!edit.commit()){
            Toast.makeText(activity,R.string.voice_error,Toast.LENGTH_SHORT).show();
            return;
        }
        List<Event> blockers=blockingRows(activity,rows);
        select(blockers.isEmpty()?target:blockers.get(0));
        changed.run();
    }
    private static CharSequence styledRailLabel(String label){
        android.text.SpannableString styled=new android.text.SpannableString(label);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("◌[ًٌٍَُِّْ]").matcher(label);
        while(m.find())styled.setSpan(new android.text.style.RelativeSizeSpan(1.25f),
            m.start(),m.end(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return styled;
    }

    private android.webkit.ValueCallback<String> railCallback(){
        long revision=++railRevision;
        int page=painted;
        return raw->{
            if(!open()||faultRail==null||page!=painted||revision!=railRevision)return;
            faultRail.removeAllViews();
            try{
                JSONArray groups=new JSONArray(raw);
                int height=faultRail.getHeight();
                // The independent native overlay reserves only the measured width
                // needed for the longest line, bounded to preserve the Mushaf.
                int desired=Ui.dp(activity,28);
                android.graphics.Paint measurement=new android.graphics.Paint();
                measurement.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                for(int i=0;i<groups.length();i++){
                    String label=groups.getJSONObject(i).getString("label");
                    measurement.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                        12,activity.getResources().getDisplayMetrics()));
                    float measured=android.text.Layout.getDesiredWidth(styledRailLabel(label),new android.text.TextPaint(measurement));
                    desired=Math.max(desired,(int)Math.ceil(measured)+Ui.dp(activity,10));
                }
                int cap=Math.max(Ui.dp(activity,28),Math.min(Ui.dp(activity,88),(int)(pageHost.getWidth()*.22f)));
                int needed=Math.min(cap,desired);
                FrameLayout.LayoutParams current=(FrameLayout.LayoutParams)faultRail.getLayoutParams();
                if(current.width!=needed){
                    boolean right=railOnRight(page);
                    FrameLayout.LayoutParams sheet=(FrameLayout.LayoutParams)pageView.getLayoutParams();
                    sheet.leftMargin=right?0:needed;sheet.rightMargin=right?needed:0;
                    pageView.setLayoutParams(sheet);
                    faultRail.setLayoutParams(new FrameLayout.LayoutParams(needed,-1,right?Gravity.RIGHT:Gravity.LEFT));
                    return; // the existing page layout listener repaints at the new size
                }
                for(int i=0;i<groups.length();i++){
                    JSONObject line=groups.getJSONObject(i);
                    double center=line.getDouble("y")*height;
                    double firstBoundary=i==0?0:
                        (center+groups.getJSONObject(i-1).getDouble("y")*height)/2;
                    double lastBoundary=i+1==groups.length()?height:
                        (center+groups.getJSONObject(i+1).getDouble("y")*height)/2;
                    int top=(int)Math.max(firstBoundary,center-Ui.dp(activity,24));
                    int bottom=(int)Math.min(lastBoundary,center+Ui.dp(activity,24));
                    if(bottom<=top)continue;
                    String railLabel=line.getString("label");
                    boolean diacritic=railLabel.contains("◌");
                    TextView marker=Ui.text(activity,railLabel,12f,true);
                    marker.setText(styledRailLabel(railLabel));
                    marker.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    if(diacritic){
                        marker.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                        marker.getPaint().setFakeBoldText(true);
                    }
                    marker.setGravity(Gravity.CENTER);
                    marker.setTextDirection(View.TEXT_DIRECTION_LTR);
                    marker.setContentDescription(BuildConfig.TAJWEEDFORMER_CARRYOVER
                        ?activity.getString(R.string.voice_v4_pending_word_count,line.optInt("count",1))
                        :activity.getString(R.string.voice_report)+" "+railLabel);
                    boolean chosen=line.optBoolean("selected"),mixed=line.optBoolean("mixed");
                    android.graphics.drawable.GradientDrawable badge=new android.graphics.drawable.GradientDrawable();
                    badge.setCornerRadius(Ui.dp(activity,4));
                    badge.setColor(!BuildConfig.TAJWEEDFORMER_CARRYOVER&&chosen?0xff222222:0xfffaf8f2);
                    if(chosen&&BuildConfig.TAJWEEDFORMER_CARRYOVER)badge.setStroke(Ui.dp(activity,2),0xff222222);
                    else if(mixed)badge.setStroke(Math.max(1,Ui.dp(activity,1)),0xff222222);
                    marker.setBackground(badge);
                    marker.setTextColor(!BuildConfig.TAJWEEDFORMER_CARRYOVER&&chosen?0xffffffff:0xff222222);
                    JSONArray ids=line.getJSONArray("ids");
                    marker.setOnClickListener(v->{
                        if(!open()||page!=painted||revision!=railRevision)return;
                        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){onVoiceRailTap(ids);return;}
                        int next=0;
                        for(int j=0;j<ids.length();j++)
                            if(selected!=null&&selected.id.equals(ids.optString(j)))next=(j+1)%ids.length();
                        onVoiceMarkerTap(ids.optString(next));
                    });
                    FrameLayout.LayoutParams bounds=new FrameLayout.LayoutParams(-1,bottom-top);
                    bounds.topMargin=top;
                    if(BuildConfig.TAJWEEDFORMER_CARRYOVER){faultRail.addView(marker,bounds);continue;}
                    android.widget.HorizontalScrollView scroll=new android.widget.HorizontalScrollView(activity);
                    scroll.setFillViewport(true);
                    scroll.setHorizontalScrollBarEnabled(true);
                    scroll.setContentDescription(marker.getContentDescription());
                    marker.setSingleLine(true);
                    marker.setPadding(Ui.dp(activity,2),0,Ui.dp(activity,2),0);
                    scroll.addView(marker,new FrameLayout.LayoutParams(-2,-1));
                    faultRail.addView(scroll,bounds);
                }
            }catch(JSONException invalid){
                android.util.Log.w("HaafidhVoice","Correction rail coordinates unavailable",invalid);
            }
        };
    }

    private void next(){
        if(rows.isEmpty()||rows.size()==1&&selected!=null)return;
        select(rows.get((rows.indexOf(selected)+1)%rows.size()));
    }
    private void acknowledge(){
        if(!open()||!ack.isEnabled()||selected==null
                ||painted!=selected.word.page
                ||BuildConfig.TAJWEEDFORMER_CARRYOVER&&!selected.word.equals(listenedCorrectionWord))return;
        Event e=selected;RecitationJournalStore journal=new RecitationJournalStore(activity);
        Instant now=Instant.now();Map<String,Verdict> snapshot=journal.snapshot(now).verdicts;
        Verdict v=snapshot.get(e.id);
        try{
            if(v!=Verdict.SIGNALLED&&v!=Verdict.UNCERTAIN)return;
            List<Event> resolved=new ArrayList<>();
            for(Event row:rows){
                Verdict rowVerdict=snapshot.get(row.id);
                boolean finalized=rowVerdict==Verdict.SIGNALLED||rowVerdict==Verdict.UNCERTAIN;
                boolean sameWord=e.word.equals(row.word);
                if(row==e||finalized&&sameWord&&(atlasWordReview()
                        ||CARRYOVER_ENGINE.equals(e.engine)&&(!BuildConfig.TAJWEEDFORMER_CARRYOVER
                            ||e.session.equals(row.session)&&e.mode.equals(row.mode))))resolved.add(row);
            }
            Verdict resolution=VoiceCorrectionLevel.nativeDashboard()?Verdict.ACKNOWLEDGED:Verdict.RETAINED;
            List<Event> decisions=new ArrayList<>();
            List<Event> confirmed=new ArrayList<>();
            for(Event row:resolved){
                decisions.add(Event.decision(UUID.randomUUID().toString(),row.session,row.mode,now,row.id,resolution));
                if(CARRYOVER_ENGINE.equals(row.engine)&&VoiceCorrectionLevel.diagnosticFor(row)!=null)confirmed.add(row);
            }
            // A completed reference and a manual acknowledgement prove practice, not acoustic success.
            boolean saved=BuildConfig.TAJWEEDFORMER_CARRYOVER?journal.append(decisions)
                :journal.appendWithNativeReviewSchedule(decisions,confirmed);
            if(!saved)throw new IllegalStateException("Cannot persist acknowledgement");
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                android.content.SharedPreferences.Editor edit=deferredPreferences(activity).edit();
                for(Event row:resolved)edit.remove(row.id);
                edit.apply();
            }
            int i=rows.indexOf(e);
            boolean keepRail=inlineRail;closeInlineIndex();
            rows.removeAll(resolved);changed.run();
            reopenRail=keepRail&&!rows.isEmpty();
            if(rows.isEmpty()){
                if(VoiceCorrectionLevel.nativeDashboard())showEmptyPage(e.word.page);else close();
                return;
            }
            if(atlasWordReview()){
                List<Event> stops=atlasStops();
                Event following=null;
                for(Event stop:stops)if(CORRECTION_ORDER.compare(stop,e)>0){following=stop;break;}
                if(following==null&&!stops.isEmpty())following=stops.get(stops.size()-1);
                if(following==null)showEmptyPage(e.word.page);else select(following);
                return;
            }
            Event remaining=rows.get(Math.min(i,rows.size()-1));
            if(VoiceCorrectionLevel.nativeDashboard())
                for(Event candidate:rows)if(candidate.word.equals(e.word)){remaining=candidate;break;}
            select(remaining);
        }catch(RuntimeException failed){Toast.makeText(activity,R.string.voice_error,Toast.LENGTH_SHORT).show();}
    }
    private void listen(){
        if(selected==null||painted!=selected.word.page||reread!=null
                ||VoiceCorrectionLevel.nativeDashboard()&&mainCaptureBusy.getAsBoolean())return;
        stopWordAudio();
        if(audio!=null){audio.toggleCorrectionPlayback();return;}
        if(!new HifzAudioGate(activity).installed()){Toast.makeText(activity,R.string.session_feedback_install_audio,Toast.LENGTH_LONG).show();return;}
        List<VerseRef> verses=correctionVerses(selected,rows);
        HifzAudioPack pack=new HifzAudioPack(activity);
        if(!verses.stream().allMatch(pack::hasVerse))verses=Collections.singletonList(new VerseRef(selected.word.surah,selected.word.ayah));
        // The pinned Muallim pack has only per-ayah boundaries. No speculative seek.
        if(!verses.stream().allMatch(pack::hasVerse)){
            Toast.makeText(activity,activity.getString(R.string.audio_missing_verse,verses.get(0)),Toast.LENGTH_LONG).show();
            return;
        }
        final HifzAudioDialog player=new HifzAudioDialog(activity,pageView,verses);
        audio=player;
        player.attachCorrectionControl(listenButton,null);
    }

    private void bindWordReference(Event event){
        if(selectedWordLabel==null)return;
        wordReference=null;wordLookupFinished=false;
        wordListenButton.setEnabled(false);
        selectedWordLabel.setText("");
        selectedWordLabel.setVisibility(View.GONE);
        setWordStatus(0);
        audioScope.setVisibility(View.GONE);
        if(event==null)return;
        final Word target=event.word;
        WORD_INDEX.execute(()->{
            QuranHiveWordReference result=null;
            try{result=QuranHiveWordStore.shared(activity).lookup(target);}
            catch(java.io.IOException unavailable){
                android.util.Log.w("HaafidhQuranHive","Word index unavailable: "+unavailable.getClass().getSimpleName());
            }
            final QuranHiveWordReference ready=result;
            activity.runOnUiThread(()->{
                if(!open()||selected!=event||selectedWordLabel==null)return;
                wordReference=ready;wordLookupFinished=true;
                if(ready!=null){
                    selectedWordLabel.setText(ready.text);
                    selectedWordLabel.setVisibility(View.VISIBLE);
                    selectedWordLabel.setContentDescription(ready.text);
                    updateAudioScope();
                }else setWordStatus(R.string.voice_quranhive_no_match);
                paint();
            });
        });
    }

    private void updateAudioScope(){
        if(audioScope==null||wordReference==null)return;
        int scope=wordReference.scope;
        int label=scope==1?R.string.voice_quranhive_other_occurrence:
            scope==2?R.string.voice_quranhive_two_clips:scope==3?R.string.voice_quranhive_connected_name:0;
        if(label!=0)audioScope.setText(label);
        audioScope.setVisibility(label==0?View.GONE:View.VISIBLE);
    }

    private void setWordStatus(int resource){
        wordAudioFailed=resource==R.string.voice_quranhive_unavailable;
        if(wordAudioStatus==null)return;
        wordAudioStatus.setVisibility(resource==0?View.GONE:View.VISIBLE);
        if(resource!=0)wordAudioStatus.setText(resource);
        if(wordPostponeButton!=null){
            Verdict verdict=wordAudioFailed&&selected!=null
                ?new RecitationJournalStore(activity).snapshot(Instant.now()).verdicts.get(selected.id):null;
            updatePostponeAction(verdict);
        }
    }

    private void stopWordAudio(){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER)return;
        wordPlaybackGeneration++;
        QuranHiveAudioRequest request=wordRequest;wordRequest=null;
        if(request!=null)request.cancel();
        android.media.MediaPlayer old=wordPlayer;
        wordPlayer=null;
        HifzAudioDialog.releaseLocalPlayer(old);
        refreshWordAudioAction();
        setWordStatus(0);
    }

    private boolean wordAudioActive(){
        return wordRequest!=null||wordPlayer!=null;
    }

    private void refreshWordAudioAction(){
        if(wordListenButton==null)return;
        String label=activity.getString(wordAudioActive()
            ?R.string.voice_quranhive_stop:R.string.voice_quranhive_action);
        wordListenButton.setText(label);
        wordListenButton.setContentDescription(label);
    }

    private boolean wordPlaybackIsCurrent(long generation,Word target){
        return generation==wordPlaybackGeneration&&audio==null&&open()&&selected!=null&&selected.word.equals(target)
            &&painted==target.page&&!mainCaptureBusy.getAsBoolean();
    }

    private void listenWord(){
        if(wordListenButton==null||!wordListenButton.isEnabled()||selected==null||!wordLookupFinished
                ||painted!=selected.word.page||mainCaptureBusy.getAsBoolean())return;
        if(wordAudioActive()){stopWordAudio();return;}
        closeAudio();
        if(wordReference==null){setWordStatus(R.string.voice_quranhive_unavailable);return;}
        final long generation=wordPlaybackGeneration;
        final Word target=selected.word;
        final QuranHiveWordReference reference=wordReference;
        setWordStatus(R.string.voice_quranhive_loading);
        final QuranHiveAudioRequest request=new QuranHiveAudioRequest();
        wordRequest=request;
        refreshWordAudioAction();
        request.start(()->{
            final List<java.io.File> parts=new ArrayList<>(2);
            try{
                QuranHiveWordStore store=QuranHiveWordStore.shared(activity);
                parts.add(store.playable(reference,request));
                if(reference.following!=null)parts.add(store.playable(reference.following,request));
            }catch(java.io.IOException|SecurityException unavailable){parts.clear();}
            activity.runOnUiThread(()->{
                if(wordRequest!=request)return;
                wordRequest=null;
                if(!wordPlaybackIsCurrent(generation,target)){refreshWordAudioAction();return;}
                if(parts.isEmpty()){
                    refreshWordAudioAction();
                    setWordStatus(R.string.voice_quranhive_unavailable);
                    return;
                }
                playWordPart(parts,0,generation,target);
            });
        });
    }

    private void playWordPart(List<java.io.File> parts,int index,long generation,Word target){
        if(!wordPlaybackIsCurrent(generation,target))return;
        android.media.MediaPlayer player=new android.media.MediaPlayer();
        wordPlayer=player;
        try{
            player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            player.setDataSource(parts.get(index).getPath());
            player.setOnPreparedListener(p->{
                if(wordPlayer!=p||!wordPlaybackIsCurrent(generation,target))return;
                try{p.start();setWordStatus(0);}
                catch(IllegalStateException unavailable){
                    stopWordAudio();setWordStatus(R.string.voice_quranhive_unavailable);
                }
            });
            player.setOnCompletionListener(p->{
                if(wordPlayer!=p||!wordPlaybackIsCurrent(generation,target))return;
                if(index+1<parts.size()){
                    wordPlayer=null;
                    p.release();
                    playWordPart(parts,index+1,generation,target);
                    return;
                }
                stopWordAudio();
                listenedCorrectionWord=target;
                setWordStatus(R.string.voice_quranhive_listened);
                paint();
            });
            player.setOnErrorListener((p,what,extra)->{
                if(wordPlayer==p&&wordPlaybackIsCurrent(generation,target)){
                    stopWordAudio();setWordStatus(R.string.voice_quranhive_unavailable);
                }
                return true;
            });
            player.prepareAsync();
        }catch(java.io.IOException|RuntimeException unavailable){
            stopWordAudio();
            setWordStatus(R.string.voice_quranhive_unavailable);
        }
    }

    /** Use whole, consecutive ayahs containing nearby reports, never speculative
     * intra-ayah timestamps. The same canonical segment is used for listening and rereading. */
    static List<VerseRef> correctionVerses(Event selected,List<Event> rows){
        TreeSet<Integer> ayahs=new TreeSet<>();
        int surah=selected.word.surah,at=selected.word.ayah,folio=selected.word.page;
        ayahs.add(at);
        if(VoiceCorrectionLevel.nativeDashboard())return Collections.singletonList(new VerseRef(surah,at));
        for(Event e:rows)if(e.word.page==folio&&e.word.surah==surah
                &&e.verdict==Verdict.SIGNALLED)ayahs.add(e.word.ayah);
        int first=at,last=at;
        while(ayahs.contains(first-1))first--;
        while(ayahs.contains(last+1))last++;
        List<VerseRef> result=new ArrayList<>();
        for(int i=first;i<=last;i++)result.add(new VerseRef(surah,i));
        return result;
    }
    private void reread(){
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER)return;
        if(reread!=null){
            if(!rereadFinishing){rereadFinishing=true;rereadButton.setEnabled(false);
                Ui.setIconDescription(rereadButton,activity.getString(R.string.voice_state_finishing));reread.stop();
                if(reread!=null&&!reread.busy())finishReread(activity.getString(R.string.voice_no_final_report));}
            return;
        }
        if(!open()||selected==null||painted!=selected.word.page||mainCaptureBusy.getAsBoolean()
                ||!(VoiceCorrectionLevel.nativeDashboard()?rereadButton.isEnabled():ack.isEnabled()))return;
        if(activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            if(activePageReview&&!BuildConfig.TAJWEEDFORMER_CARRYOVER){
                failedNativeRetries.add(selected.id);paint();
                Toast.makeText(activity,R.string.voice_page_mic_unavailable,Toast.LENGTH_LONG).show();
            }
            activity.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},OfflineTilawa.PERMISSION);return;
        }
        closeAudio();
        final String attemptedId=selected.id;
        try{
            // The official retry API only evaluates retryWords in a single ayah.
            // Listening may use adjacent ayahs, but recording must target the exact one.
            List<VerseRef> verses=VoiceCorrectionLevel.nativeDashboard()
                ?Collections.singletonList(new VerseRef(selected.word.surah,selected.word.ayah))
                :correctionVerses(selected,rows);
            HifzAudioPack pack=new HifzAudioPack(activity);
            if(!verses.stream().allMatch(pack::hasVerse))verses=Collections.singletonList(new VerseRef(selected.word.surah,selected.word.ayah));
            ActiveVoicePassage passage=ActiveVoicePassage.createAt(GeometryRepository.get(activity),
                WordGeometryRepository.shared(activity),verses,0);
            Word targetWord=selected.word;
            boolean carryoverFull=VoiceCorrectionLevel.read(activity)==VoiceCorrectionLevel.FULL;
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                passage.request.put("v4StartWord",targetWord.index);
            }else if(BuildConfig.AL_HEEKMA_ENABLED){
                Set<Integer> targets=new LinkedHashSet<>();
                targets.add(targetWord.index);
                passage.request.put("retryWords",new JSONArray(targets));
                passage.request.put("retrySeverity",VoiceRetrySettings.read(activity).key);
            }
            VoiceObservationWindow coverage=new VoiceObservationWindow(passage.scope);
            String attempt=UUID.randomUUID().toString();
            TilawaEvidenceAdapter adapter=new TilawaEvidenceAdapter(session,attempt,selected.mode,Instant.now(),passage.scope.words(),Collections.emptyList());
            Map<String,JSONObject> checker=new LinkedHashMap<>();
            NativeRecitation nativeReview=BuildConfig.AL_HEEKMA_ENABLED
                ?new NativeRecitation(passage.scope,session,attempt,selected.mode):null;
            reread=new OfflineTilawa(activity,overlay,new OfflineTilawa.Listener(){
                private boolean started;
                public void onStarted(){started=true;}
                public void onEvent(JSONObject event){
                    if(nativeReview!=null&&nativeReview.accept(event)){
                        if(activePageReview&&nativeReview.reachedNativeEnd()&&!rereadFinishing&&reread!=null){
                            rereadFinishing=true;rereadButton.setEnabled(false);reread.stop();
                        }
                        return;
                    }
                    if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&activePageReview
                            &&"v4_observed".equals(event.optString("type"))&&!rereadFinishing&&reread!=null){
                        JSONArray words=event.optJSONArray("words");
                        for(int i=0;words!=null&&i<words.length();i++){
                            JSONObject word=words.optJSONObject(i);
                            if(word!=null&&targetWord.surah==word.optInt("surah")
                                    &&targetWord.ayah==word.optInt("ayah")&&targetWord.index==word.optInt("word")){
                                rereadFinishing=true;rereadButton.setEnabled(false);reread.stop();break;
                            }
                        }
                    }
                    coverage.accept(event);
                    if("checker".equals(event.optString("type"))&&!event.optString("id").isEmpty())
                        checker.put(event.optString("id")+":"+event.optInt("occurrence",1),event);
                }
                public void onFinished(JSONArray mistakes){
                    try{
                        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
                            boolean accepted=CarryoverReview.acceptsRetry(
                                passage.scope,mistakes.getJSONObject(0),targetWord,carryoverFull);
                            if(accepted)applyNativeRetry(targetWord);
                            boolean pending=rows.stream().anyMatch(e->e.id.equals(attemptedId));
                            if(pending&&started)allowManualCorrection(targetWord);
                            finishReread(activity.getString(pending
                                ?R.string.voice_page_verify_label:R.string.voice_retry_accepted));
                            return;
                        }
                        List<Event> signals=new ArrayList<>();
                        for(Event e:adapter.finalReports(mistakes,new JSONArray(checker.values()))){
                            Event accepted=adapter.reviewableForTake(e,coverage);
                            if(accepted!=null)signals.add(accepted);
                        }
                        if(nativeReview!=null)signals=nativeReview.finalReports(signals,adapter.confirmedOmissionBounds(signals,coverage));
                        int displayedCount=VoiceCorrectionLevel.displayed(activity,signals).size();
                        Boolean retryAccepted=nativeReview==null?null:nativeReview.retryAccepted();
                        String result=activity.getString(R.string.voice_no_final_report);
                        if(nativeReview!=null&&nativeReview.hasMatch()){
                            result=activity.getString(R.string.voice_hikma_reread_finished)
                                +" · "+activity.getString(reportTitle())+" · "+displayedCount;
                            if(Boolean.TRUE.equals(retryAccepted)){
                                applyNativeRetry(targetWord);
                                // A single accepted word cannot silently resolve a multiword report.
                                if(activePageReview&&rows.stream().anyMatch(e->e.id.equals(attemptedId)))failedNativeRetries.add(attemptedId);
                            }else if(activePageReview)failedNativeRetries.add(attemptedId);
                        }else if(nativeReview!=null&&activePageReview&&(nativeReview.hasLiveEvidence()||nativeReview.hasSpeechEvidence())){
                            failedNativeRetries.add(attemptedId);
                        }else if(nativeReview==null&&coverage.complete()){
                            result=signals.isEmpty()?activity.getString(R.string.voice_no_reports)
                                :activity.getString(R.string.voice_report)+" · "+countLabel(signals);
                        }
                        finishReread(result);
                    }catch(Exception invalid){onFailure();}
                }
                public void onFailure(){
                    if(activePageReview){
                        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){if(started)allowManualCorrection(targetWord);}
                        else failedNativeRetries.add(attemptedId);
                    }
                    finishReread(activity.getString(R.string.voice_error));
                }
            },true);
            rereadScreenReceiver=new android.content.BroadcastReceiver(){
                public void onReceive(android.content.Context context,android.content.Intent intent){
                    if(android.content.Intent.ACTION_SCREEN_OFF.equals(intent.getAction())){cancelReread();if(open())paint();}
                }
            };
            android.content.IntentFilter filter=new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF);
            if(android.os.Build.VERSION.SDK_INT>=33)activity.registerReceiver(rereadScreenReceiver,filter,android.content.Context.RECEIVER_NOT_EXPORTED);
            else activity.registerReceiver(rereadScreenReceiver,filter);
            ack.setEnabled(false);listenButton.setEnabled(false);
            Ui.setButtonIcon(rereadButton,R.drawable.ic_ui_stop);
            Ui.setIconDescription(rereadButton,activity.getString(R.string.voice_finish));
            reread.start(passage.request,session,attempt);
        }catch(Exception invalid){
            if(activePageReview&&!BuildConfig.TAJWEEDFORMER_CARRYOVER)failedNativeRetries.add(attemptedId);
            finishReread(activity.getString(R.string.voice_error));
        }
    }
    private void allowManualCorrection(Word target){
        for(Event row:rows)if(target.equals(row.word))failedNativeRetries.add(row.id);
    }
    private void applyNativeRetry(Word target){
        List<Event> withdrawn=new ArrayList<>();
        // A successful native retry resolves the same word's original pending
        // diagnostics even when some are hidden by the display level.
        for(Event event:rawPending(activity,new RecitationJournalStore(activity).events())){
            if(!Objects.equals(session,event.session)||!event.word.equals(target))continue;
            if(VoiceCorrectionLevel.neutral(event)){withdrawn.add(event);continue;}
            if(activePageReview&&BuildConfig.AL_HEEKMA_ENABLED&&!VoiceFaultProfile.allows(VoiceFaultProfile.read(activity),event))continue;
            if(CARRYOVER_ENGINE.equals(event.engine)){
                JSONObject diagnostic=VoiceCorrectionLevel.diagnosticFor(event);
                if(diagnostic==null||!CarryoverReview.selected(diagnostic,
                        VoiceCorrectionLevel.read(activity)==VoiceCorrectionLevel.FULL))continue;
            }
            switch(event.category){
                case OMITTED_WORD:
                    // A native accepted retry of this exact word resolves a single-word
                    // omission, but cannot resolve an entire skipped passage.
                case NATIVE_PRONUNCIATION: case NATIVE_VOWEL: case NATIVE_TAJWEED:
                    withdrawn.add(event);
                    break;
                default: break;
            }
        }
        if(withdrawn.isEmpty())return;
        // The upstream result sheet withdraws the original diagnostics on an
        // accepted word. A separate journal verdict preserves user acknowledgements.
        Instant now=Instant.now();
        List<Event> decisions=new ArrayList<>();
        for(Event event:withdrawn)decisions.add(Event.decision(UUID.randomUUID().toString(),
            event.session,event.mode,now,event.id,Verdict.AUTOCORRECTED));
        List<Event> confirmed=new ArrayList<>();
        for(Event event:VoiceCorrectionLevel.displayed(activity,withdrawn))
            if(CARRYOVER_ENGINE.equals(event.engine))confirmed.add(event);
        if(!new RecitationJournalStore(activity).appendWithNativeReviewSchedule(decisions,confirmed))
            throw new IllegalStateException("Native correction could not be persisted");
        int previousIndex=rows.indexOf(selected);
        Set<String> withdrawnIds=new HashSet<>();
        for(Event event:withdrawn)withdrawnIds.add(event.id);
        rows.removeIf(event->withdrawnIds.contains(event.id));
        finishNativeWithdrawal(previousIndex,target.page);
    }

    private void finishNativeWithdrawal(int previousIndex,int page){
        if(rows.isEmpty())showEmptyPage(page);
        else select(rows.get(Math.max(0,Math.min(previousIndex,rows.size()-1))));
        changed.run();
    }

    private void finishReread(String message){
        cancelReread();
        if(open()){paint();Toast.makeText(activity,message,Toast.LENGTH_LONG).show();}
    }
    private void cancelReread(){
        OfflineTilawa old=reread;reread=null;rereadFinishing=false;
        if(old!=null)cleanup(old::close);
        if(rereadScreenReceiver!=null){
            try{activity.unregisterReceiver(rereadScreenReceiver);}catch(IllegalArgumentException ignored){}
            rereadScreenReceiver=null;
        }
        if(rereadButton!=null){Ui.setButtonIcon(rereadButton,R.drawable.ic_ui_voice_mic);
            Ui.setIconDescription(rereadButton,activity.getString(R.string.voice_microphone));}
        if(listenButton!=null)listenButton.setEnabled(true);
    }
    @Override public void onReady(){}
    @Override public void onError(String message){
        if(!open())return;
        painted=-1;
        ack.setEnabled(false);listenButton.setEnabled(false);rereadButton.setEnabled(false);
        if(pageError!=null){pageError.setText(message);pageError.setVisibility(View.VISIBLE);}
        else Toast.makeText(activity,message,Toast.LENGTH_LONG).show();
    }
    void contextualPageShown(int page){
        if(contextualHost!=null&&open()){
            contextualFolio=page;
            if(projectedPage==null&&requestedPage==page){painted=page;paint();}
        }
    }

    @Override public void onPageShown(int page){
        if(!open()||page!=requestedPage)return;
        if(pageError!=null)pageError.setVisibility(View.GONE);
        painted=page;
        try{paint();}catch(RuntimeException failed){onError(activity.getString(R.string.voice_error));}
    }
    @Override public void onVerseTap(VerseRef v){for(Event e:rows)if(e.word.page==painted&&e.word.surah==v.getSurah()&&e.word.ayah==v.getAyah()){select(e);return;}}
    @Override public void onVoiceRailTap(JSONArray ids){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER||!open()||painted!=requestedPage
                ||pageView==null||!pageView.isPaintedFolio(painted))return;
        Set<String> tapped=new HashSet<>();
        for(int i=0;i<ids.length();i++)tapped.add(ids.optString(i));
        Map<Word,Event> choices=new LinkedHashMap<>();
        Set<String> matched=new HashSet<>();
        for(Event e:rows){
            if(e.word.page!=painted||!tapped.contains(e.id))continue;
            matched.add(e.id);
            if(selected!=null&&selected.id.equals(e.id))choices.put(e.word,e);
            else choices.putIfAbsent(e.word,e);
        }
        if(choices.isEmpty()||!matched.equals(tapped))return;
        List<Event> words=new ArrayList<>(choices.values());
        words.sort(java.util.Comparator.comparingInt((Event e)->e.word.surah)
            .thenComparingInt(e->e.word.ayah).thenComparingInt(e->e.word.index));
        reopenRail=false;
        closeInlineIndex();
        if(words.size()==1){select(words.get(0));return;}
        showInlineIndex(words,false,true);
    }
    @Override public void onVoiceMarkerTap(String id){
        for(Event e:rows)if(e.id.equals(id)&&e.word.page==painted){
            // The selected diagnostic is explicit, even when several share one word.
            // Next and acknowledgement advance to the remaining diagnostic without opening the index.
            if(VoiceCorrectionLevel.nativeDashboard()&&selected==e){
                List<Event> at=new ArrayList<>();
                for(Event other:rows)if(other.word.equals(e.word))at.add(other);
                e=at.get((at.indexOf(e)+1)%at.size());
            }
            select(e);return;
        }
    }
    @Override public void onPageSwipe(int delta){
        if(VoiceCorrectionLevel.nativeDashboard()){
            if(activePageReview){
                if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&activePageSwipe!=null)activePageSwipe.accept(delta);
                return;
            }
            int page=requestedPage+delta;
            if(!open()||page<1||page>604||delta==0)return;
            for(Event e:rows)if(e.word.page==page){select(e);return;}
            showEmptyPage(page);
            return;
        }
        if(delta>0)next();else if(rows.size()>1)select(rows.get((rows.indexOf(selected)+rows.size()-1)%rows.size()));
    }
    private static boolean markWord(Event e){
        if(e.category==Category.OMITTED_WORD||e.category==Category.SKIPPED_PASSAGE)return true;
        if(e.nativeDiagnostics==null)return e.category==Category.WRONG_WORD;
        if(VoiceCorrectionLevel.nativeDashboard())return VoiceCorrectionLevel.neutral(e)||VoiceCorrectionLevel.diagnosticFor(e)!=null;
        try{
            JSONObject first=new JSONArray(e.nativeDiagnostics).optJSONObject(0);
            return first!=null&&(!first.has("covered")||first.optBoolean("covered"));
        }catch(JSONException invalid){return false;}
    }

    /** Rendering families only. Native verdicts and the journal are never changed. */
    private static boolean phoneticHighlight(Event e){
        return e.origin==Origin.PHONETIC||e.category==Category.NATIVE_PRONUNCIATION
            ||e.category==Category.NATIVE_VOWEL||e.category==Category.NATIVE_TAJWEED;
    }

    /** Actual QCF word coordinates only. No glyph reveal, no guessed insertion position.
     * Margin groups use the real SVG screen transform and avoid page/Hizb badges. */
    static void markers(MushafView view,int page,List<Event> events,String selected,boolean showWords,Map<String,Verdict> verdicts){
        markers(view,page,events,selected,showWords,verdicts,null,false);
    }

    private static void markers(MushafView view,int page,List<Event> events,String selected,boolean showWords,
            Map<String,Verdict> verdicts,android.webkit.ValueCallback<String> rail,boolean finalReview){
        if(view==null||!view.isPaintedFolio(page))return;
        events=VoiceCorrectionLevel.actionable(view.getContext(),events);
        JSONArray rows=new JSONArray();
        List<WordGeometryRepository.WordBox> boxes=events.isEmpty()?Collections.emptyList():WordGeometryRepository.shared(view.getContext()).wordsForPage(page);
        for(Event e:events){
            if(e.word.page!=page)continue;
            for(WordGeometryRepository.WordBox b:boxes)if(b.surah==e.word.surah&&b.ayah==e.word.ayah&&b.word==e.word.index){
                boolean uncertain=displayUncertain(view.getContext(),e,verdicts.getOrDefault(e.id,e.verdict));
                try{rows.put(new JSONObject().put("id",e.id).put("wordKey",b.key).put("b",b.boxJson())
                    .put("uncertain",uncertain)
                    .put("neutral",VoiceCorrectionLevel.neutral(e))
                    .put("softNeutral",CARRYOVER_ENGINE.equals(e.engine)&&VoiceCorrectionLevel.neutral(e))
                    .put("consonant",CARRYOVER_ENGINE.equals(e.engine)&&e.category==Category.NATIVE_PRONUNCIATION
                        && VoiceCorrectionLevel.diagnosticFor(e)!=null
                        && CarryoverReview.selected(VoiceCorrectionLevel.diagnosticFor(e),false))
                    .put("shortVowel",CARRYOVER_ENGINE.equals(e.engine)&&e.category==Category.NATIVE_VOWEL
                        && VoiceCorrectionLevel.diagnosticFor(e)!=null
                        && CarryoverReview.selected(VoiceCorrectionLevel.diagnosticFor(e),false))
                    .put("symbol",VoiceCorrectionLevel.nativeDashboard()?displayMarker(e,uncertain):"·")
                    .put("word",showWords&&markWord(e)&&(!VoiceCorrectionLevel.nativeDashboard()||e.category!=Category.ADDED_WORD))
                    .put("selected",e.id.equals(selected))
                    .put("deferred",showWords&&deferred(view.getContext(),e))
                    .put("phonetic",(VoiceCorrectionLevel.nativeDashboard()?phoneticHighlight(e):e.origin==Origin.PHONETIC)&&!uncertain&&verdicts.getOrDefault(e.id,e.verdict)==Verdict.SIGNALLED)
                    .put("addition",e.category==Category.ADDED_WORD)
                    .put("omission",e.category==Category.OMITTED_WORD||e.category==Category.SKIPPED_PASSAGE));}catch(JSONException bad){/* reject malformed coordinates */}
                break;
            }
        }
        if(VoiceCorrectionLevel.nativeDashboard()){
            String script=heekmaMarkerScript(rows,page,view.voiceMarkerGeneration(),showWords,
                view.getContext().getString(R.string.voice_report),rail!=null,
                BuildConfig.TAJWEEDFORMER_CARRYOVER?view.getContext().getString(R.string.voice_v4_pending_word_count,12345):"",
                BuildConfig.TAJWEEDFORMER_CARRYOVER&&finalReview);
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&finalReview)
                script="(function(){var result="+script+"showFinalVoiceInkSafeMarks();return result;})();";
            view.evaluateJavascript(script,result->{
                    if(rail!=null)rail.onReceiveValue(result);
                    view.localCounterChanged();
                });
            return;
        }
        String js="(function(){if(window.__voiceMarkersDispose)window.__voiceMarkersDispose();"+
            "var svg=document.querySelector('#mushaf svg'),host=document.getElementById('box'),rows="+rows.toString()+";"+
            "if(!svg||!host||!svg.viewBox||svg.viewBox.baseVal.width!==345||svg.viewBox.baseVal.height!==550||!rows.length)return;"+
            "var ns='http://www.w3.org/2000/svg',g=document.createElementNS(ns,'g');g.id='voice-anomaly-highlights';g.style.pointerEvents='none';svg.appendChild(g);"+
            "var hits=document.createElementNS(ns,'g');hits.id='voice-word-hit-targets';hits.style.pointerEvents='none';svg.appendChild(hits);"+
            "rows.forEach(function(r){if(!r.word)return;var b=r.b,z=document.createElementNS(ns,r.uncertain?'line':'rect');"+
            "if(r.uncertain){z.setAttribute('x1',b[0]);z.setAttribute('x2',b[2]);z.setAttribute('y1',b[3]);z.setAttribute('y2',b[3]);z.setAttribute('stroke-dasharray','2 2');}"+
            "else{z.setAttribute('x',b[0]);z.setAttribute('y',b[1]);z.setAttribute('width',b[2]-b[0]);z.setAttribute('height',b[3]-b[1]);z.setAttribute('fill','#777');z.setAttribute('fill-opacity','.24');}"+
            "if(r.uncertain){z.setAttribute('stroke','#222');z.setAttribute('stroke-width',r.selected?'1.4':'.65');}else{z.setAttribute('stroke','none');z.setAttribute('fill-opacity',r.selected?'.34':'.20');}g.appendChild(z);"+
            (VoiceCorrectionLevel.nativeDashboard()&&showWords?
                "var hit=document.createElementNS(ns,'rect');hit.setAttribute('x',b[0]);hit.setAttribute('y',b[1]);hit.setAttribute('width',b[2]-b[0]);hit.setAttribute('height',b[3]-b[1]);hit.setAttribute('fill','transparent');hit.style.pointerEvents='all';hit.onclick=function(e){e.stopPropagation();HifzNative.voiceMarkerTap(r.id,"+page+","+view.voiceMarkerGeneration()+");};hits.appendChild(hit);":"")+
            "});"+
            "var layer=document.createElement('div');layer.id='voice-anomaly-margin';layer.style.cssText='position:absolute;inset:0;pointer-events:none;z-index:12';host.appendChild(layer);"+
            "var frame=0,disposed=false;function layout(){if(disposed)return;layer.replaceChildren();var t=svg.getScreenCTM(),f=host.getBoundingClientRect();if(!t)return;"+
            "var groups=[];rows.forEach(function(r){var p=new DOMPoint(0,(r.b[1]+r.b[3])/2).matrixTransform(t);var y=p.y-f.top;var a=groups.find(function(g){return Math.abs(g.y-y)<16;});if(!a){a={y:y,rows:[]};groups.push(a);}a.rows.push(r);});"+
            "var q=svg.getBoundingClientRect(),x=q.left-f.left-27;if(x<0)return;"+
            "var badges=['pagebadge','rubmark'].map(function(id){return document.getElementById(id);}).filter(Boolean).map(function(e){return e.getBoundingClientRect();});"+
            "groups.forEach(function(a){var y=a.y-11;if(badges.some(function(b){return x+f.left+24>b.left&&x+f.left<b.right&&y+f.top+24>b.top&&y+f.top<b.bottom;}))return;"+
            "var b=document.createElement('button');b.type='button';b.textContent=a.rows.length>1?(a.rows.every(function(r){return r.uncertain;})?a.rows.length+'?':a.rows.every(function(r){return !r.uncertain;})?a.rows.length+'!':a.rows.length+'±'):(a.rows[0].uncertain?'?':'!');"+
            "b.style.cssText='position:absolute;left:'+x+'px;top:'+y+'px;width:24px;height:24px;padding:0;background:#faf8f0;color:#222;border:1px '+(a.rows.every(function(r){return r.uncertain;})?'dashed':'solid')+' #222;border-radius:50%;font-size:13px;pointer-events:auto';"+
            "b.setAttribute('aria-label','"+ "!" +" '+a.rows.length);b.onclick=function(ev){ev.stopPropagation();HifzNative.voiceMarkerTap(a.rows[0].id,"+page+","+view.voiceMarkerGeneration()+");};layer.appendChild(b);});}"+
            "function resize(){cancelAnimationFrame(frame);frame=requestAnimationFrame(layout);}window.addEventListener('resize',resize);"+
            "window.__voiceMarkersDispose=function(){disposed=true;cancelAnimationFrame(frame);window.removeEventListener('resize',resize);layer.remove();g.remove();hits.remove();window.__voiceMarkersDispose=null;};layout();})();";
        view.evaluateJavascript(js,ignored->view.localCounterChanged());
    }
    // Independent Al-Heekma drawing path. Do not change historical Tilawa rendering.
    private static boolean railOnRight(int page){
        return BuildConfig.TAJWEEDFORMER_CARRYOVER||page%2==1;
    }

    static String heekmaMarkerScript(JSONArray rows,int page,long generation,boolean showWords,String reportLabel){
        return heekmaMarkerScript(rows,page,generation,showWords,reportLabel,false,"",false);
    }

    private static String heekmaMarkerScript(JSONArray rows,int page,long generation,boolean showWords,String reportLabel,boolean nativeRail,String wordCountLabel,boolean atlasFinal){
        return "(function(rows,page,generation,showWords,reportLabel,nativeRail,rightRail,wordCountLabel){\nif(window.__voiceMarkersDispose)window.__voiceMarkersDispose();\nvar svg=document.querySelector('#mushaf svg'),host=document.getElementById('box');\nif(!svg||!host||!svg.viewBox||svg.viewBox.baseVal.width!==345||svg.viewBox.baseVal.height!==550)return [];\nvar directWord="+BuildConfig.TAJWEEDFORMER_CARRYOVER+";\nvar atlasFinal="+atlasFinal+";\n// Hide the decorative binding beads only while reviewing this take.\nif(directWord){var spine=document.getElementById('centermark');if(spine)spine.style.visibility=atlasFinal?'hidden':'';}\nif(showWords&&!nativeRail&&!directWord){document.body.dataset.voiceRail=rightRail?'right':'left';document.body.dataset.voiceClean='1';document.body.style.setProperty('--voice-rail-width','32px');updateSideMarks();updateCenterMark();updatePageBadge();}\nif(!rows.length)return [];\nvar ns='http://www.w3.org/2000/svg';\n// The reader sidecar is normalized; pages 1 and 2 retain nonzero SVG origins. Convert once for every overlay and hit target.\nrows=rows.filter(function(r){return validWordBox(r.b);}).map(function(r){return Object.assign({},r,{b:wordBoxInSvgSpace(r.b,svg)});}).filter(function(r){return r.b!==null;});\nif(!rows.length)return [];\nvar vb=svg.viewBox.baseVal;\nvar countsOnly="+BuildConfig.TAJWEEDFORMER_CARRYOVER+";\nfunction distinctWords(rs){return new Set(rs.map(function(r){return r.wordKey||r.id;})).size;}\nfunction wordBadge(n){return n===1?'●':String(n);}\n// Reuse the outside blank space on height-limited landscape screens.\n// Keep the full 15px diacritics, never squeeze adjacent rows vertically.\nfunction collectRailGroups(){\n var t=svg.getScreenCTM(),f=host.getBoundingClientRect(),groups=[];\n if(!t||!f.height)return groups;\n var bands=(typeof pageGeo!=='undefined'&&pageGeo&&pageGeo.lines)||[];\n rows.filter(function(r){return !r.neutral;}).forEach(function(r){var cy=(r.b[1]+r.b[3])/2;var band=bands.find(function(l){return cy>=Number(l.top)&&cy<=Number(l.bottom);});\n var mid=band?(Number(band.top)+Number(band.bottom))/2:cy;\n var y=new DOMPoint(0,mid).matrixTransform(t).y-f.top;\n var key=band?'line:'+String(band.id):'word:'+r.b.join(',');\n var a=groups.find(function(g){return g.key===key;});if(!a){a={key:key,y:y,rows:[]};groups.push(a);}a.rows.push(r);});\n return groups.sort(function(a,b){return a.y-b.y;});\n}\nfunction assignRailLanes(groups,height){\n var ends=[],h=Math.min(24,height);\n groups.forEach(function(a){a.top=Math.max(0,Math.min(height-h,a.y-h/2));a.height=h;\n var lane=ends.findIndex(function(end){return end+1<=a.top;});\n if(lane<0)lane=ends.length;\n ends[lane]=a.top+h;a.lane=lane;});\n return Math.max(1,ends.length);\n}\n// Pack the portrait column at integral CSS-pixel boundaries. A real gap\n// prevents fractional WebView rounding from making adjacent buttons overlap.\n// Prefer the original line centre, shifting only as much as the available height requires.\nfunction packRailGroups(groups,height,lanes){\n var H=Math.max(1,Math.floor(height)),gap=1;\n for(var lane=0;lane<lanes;lane++){\n   var col=groups.filter(function(a,i){return i%lanes===lane;});\n   var h=Math.max(1,Math.min(24,Math.floor((H-gap*Math.max(0,col.length-1))/Math.max(1,col.length))));\n   var previous=-gap;\n   col.forEach(function(a,i){\n     var lower=previous+gap,upper=Math.max(lower,H-h-(col.length-1-i)*(h+gap));\n     a.top=Math.max(lower,Math.min(upper,Math.round(a.y-h/2)));\n     a.height=h;a.lane=lane;previous=a.top+h;\n   });\n }\n}\nfunction fitVoiceRail(){\n if(nativeRail||!showWords)return {width:32,laneWidth:32,lanes:1,stagger:false};\n var groups=collectRailGroups(),ctx=document.createElement('canvas').getContext('2d'),desired=32;\n if(ctx)groups.forEach(function(a){var label=countsOnly?wordBadge(distinctWords(a.rows)):lineLabel(a.rows.map(function(r){return r.symbol;}));ctx.font='700 12px sans-serif';var measured=ctx.measureText(label).width;var marks=label.match(/◌[ًٌٍَُِّْ]/g)||[];marks.forEach(function(mark){ctx.font='700 12px sans-serif';var base=ctx.measureText(mark).width;ctx.font='700 15px sans-serif';measured+=Math.max(0,ctx.measureText(mark).width-base);});desired=Math.max(desired,Math.ceil(measured)+10);});\n var cap=Math.max(32,Math.min(88,Math.floor(host.clientWidth*0.22)));\n var laneWidth=Math.min(desired,cap),lanes=1,stagger=false;\n // Reserve multiple columns only when the full height-limited Mushaf and\n // its original 72px decoration gutters still fit. No portrait widening.\n var spare=Math.floor(host.clientWidth-(Math.max(0,host.clientHeight-4)*345/550)-72);\n var needed=assignRailLanes(groups,host.clientHeight);\n if(host.clientWidth>host.clientHeight&&needed>1&&spare>=needed*32){\n   lanes=needed;laneWidth=Math.min(desired,88,Math.floor(Math.min(spare,264)/lanes));\n   if(laneWidth>=32)stagger=true;else{lanes=1;laneWidth=Math.min(desired,cap);}\n }\n // On portrait phones reuse the existing width budget for a second column\n // only if a 24px row cannot be retained in one column. Do not steal more\n // page width than the original cap.\n if(!stagger){\n   var capacity=Math.max(1,Math.floor((host.clientHeight+1)/25));\n   var count=Math.max(1,Math.ceil(groups.length/capacity));\n   var permitted=Math.max(1,Math.floor(cap/32));\n   lanes=Math.min(count,permitted);\n   laneWidth=Math.min(desired,Math.floor(cap/lanes));\n }\n var width=laneWidth*lanes;\n document.body.style.setProperty('--voice-rail-width',width+'px');\n updateSideMarks();updateCenterMark();updatePageBadge();\n return {width:width,laneWidth:laneWidth,lanes:lanes,stagger:stagger};\n}\nif(!directWord)fitVoiceRail();\nfunction make(tag,attrs,parent){var el=document.createElementNS(ns,tag);Object.keys(attrs).forEach(function(k){el.setAttribute(k,attrs[k]);});if(parent)parent.appendChild(el);return el;}\nvar marks=make('g',{id:'voice-anomaly-highlights'},svg);marks.style.pointerEvents='none';\nvar hits=make('g',{id:'voice-word-hit-targets'},svg);hits.style.pointerEvents='none';\nvar words=new Map();\nrows.forEach(function(r){var b=r.b;if(!Array.isArray(b)||b.length!==4||!b.every(Number.isFinite)||b[2]<=b[0]||b[3]<=b[1])return;\nvar key=b.join(','),a=words.get(key);if(!a){a={b:b,rows:[]};words.set(key,a);}a.rows.push(r);});\nfunction send(id){HifzNative.voiceMarkerTap(id,page,generation);}\nvar audioExclusion=null;\n// Apply only to audio polygons, only in this correction document. Preserve the\n// black glyphs; remove the audio tint below confirmed anomaly backgrounds.\nif(showWords){\n var certainBoxes=Array.from(words.values()).filter(function(a){return a.rows.some(function(r){return r.word;});});\n if(certainBoxes.length){\n  audioExclusion=make('defs',{},svg);\n  var mask=make('mask',{id:'heekma-audio-exclusion',maskUnits:'userSpaceOnUse',maskContentUnits:'userSpaceOnUse',x:vb.x,y:vb.y,width:vb.width,height:vb.height},audioExclusion);\n  make('rect',{x:vb.x,y:vb.y,width:vb.width,height:vb.height,fill:'white'},mask);\n  certainBoxes.forEach(function(a){var b=a.b;make('rect',{x:b[0],y:b[1],width:b[2]-b[0],height:b[3]-b[1],fill:'black'},mask);});\n  var css=make('style',{},audioExclusion);\n  css.textContent='#mushaf svg .ayahPolygon.audio { mask: url(#heekma-audio-exclusion); }';\n }\n}\n// Round-trip physical QCF boxes once; use screen pixels for a real gap at every zoom.\nvar carryoverMono="+BuildConfig.TAJWEEDFORMER_CARRYOVER+";\nvar ink=(typeof pageWordBoxes!=='undefined')?pageWordBoxes.map(function(p){return wordBoxInSvgSpace(p,svg);}).filter(Boolean):[];\nvar matrix=carryoverMono?svg.getScreenCTM():null;\nvar sx=matrix?Math.abs(matrix.a):0,sy=matrix?Math.abs(matrix.d):0;\nvar verseSigns=carryoverMono?voiceAyahSignBoxes(svg,sx,sy):[];\nvar hitCandidates=[];\nwords.forEach(function(a){\nvar b=a.b,rs=a.rows.filter(function(r){return r.word;});if(!rs.length)return;\nvar target=rs.find(function(r){return r.selected;})||rs[0];\nvar selected=rs.some(function(r){return r.selected;});\nvar deferred=directWord&&rs.some(function(r){return r.deferred;});\n// Presentation priority only: preserve every native event and its independent acknowledgement.\n// An omission stays paper-coloured even if the live reader had revealed that exact word.\n// Use the existing sheet colour (white E-Ink, cream LCD), never the surrounding UI paper.\nvar confirmed=rs.filter(function(r){return !r.uncertain;});\nvar omission=confirmed.some(function(r){return r.omission;});\nvar memory=confirmed.some(function(r){return !r.phonetic&&!r.omission;});\nvar style=omission?'omission':memory?'memory':confirmed.length?'phonetic':'uncertain';\nif(style==='uncertain'&&rs.every(function(r){return r.neutral;}))style='neutral';\nvar shade=!directWord&&style==='memory'?(selected?'.18':'.14'):'0';\nvar mark=make('g',{'data-voice-style':style,'data-voice-selected':selected?'true':'false','data-voice-box':b.join(','),'data-voice-ids':rs.map(function(r){return r.id;}).join(' '),'data-voice-deferred':deferred?'1':'0','data-voice-final-ink-safe':atlasFinal?'1':'0'},marks);\n// A fixed 10-unit band in the physical line, with a small horizontal inset,\n// keeps adjacent diagnostic marks separate and never changes the source mask.\nvar bands=(typeof pageGeo!=='undefined'&&pageGeo&&pageGeo.lines)||[];\nvar cy=(b[1]+b[3])/2;\nvar band=bands.find(function(l){return cy>=Number(l.top)&&cy<=Number(l.bottom);});\nvar h=10,mid=band?(Number(band.top)+Number(band.bottom))/2:cy;\nvar y=mid-h/2;\nvar inset=Math.min(1.1,(b[2]-b[0])*0.12);\nvar box={x:b[0]+inset,y:y,width:b[2]-b[0]-2*inset,height:h,rx:1.1,stroke:'none'};\nvar neighbors=ink.filter(function(p){return p.some(function(v,i){return Math.abs(v-b[i])>0.01;});});\nif(omission&&!atlasFinal){\n // Preserve the existing omission mask; never erase adjacent words or verse signs.\n rectMinus([b],neighbors.concat(verseSigns)).forEach(function(p){make('rect',{x:p[0],y:p[1],width:p[2]-p[0],height:p[3]-p[1],stroke:'none',fill:'var(--sheet)'},mark);});\n}else if(shade!=='0')make('rect',Object.assign({},box,{fill:'#000','fill-opacity':shade}),mark);\nif(directWord){\n // Corrections use one translucent wash, with no outline or glyph.\n // After the take, every pending word uses the same background without altering the Mushaf mask.\n if(atlasFinal||confirmed.length||selected){\n   var alpha=atlasFinal?'.29':selected?(confirmed.length&&!deferred?'.45':confirmed.length?'.16':'.10'):(deferred?'.10':'.29');\n   rectMinus([b],neighbors.concat(verseSigns)).forEach(function(p){\n     make('rect',{x:p[0],y:p[1],width:p[2]-p[0],height:p[3]-p[1],fill:'#000',\n       'fill-opacity':alpha,stroke:'none','data-voice-mark':'highlight'},mark);\n   });\n }\n}else{\nif(style==='neutral')make('rect',Object.assign({},box,{fill:rs.some(function(r){return r.softNeutral;})?'var(--sheet)':'none','fill-opacity':'.18',stroke:'#555','stroke-width':'.6','stroke-dasharray':'1.4 1.4'}),mark);\nif(style==='phonetic'&&confirmed.some(function(r){return r.shortVowel;})){\n var sy=y+h;\n [sy-2.6,sy-1.0].forEach(function(yy){\n   make('line',{x1:box.x,x2:box.x+box.width,y1:yy,y2:yy,stroke:'#222','stroke-width':'.55'},mark);\n });\n}\nif((style==='phonetic'||style==='uncertain')&&(style==='uncertain'||confirmed.some(function(r){return !r.shortVowel;}))){\n var patternId='haafidh-voice-'+(style==='uncertain'?'dots':'hatch');\n if(!document.getElementById(patternId)){\n  var defs=marks.querySelector('defs')||make('defs',{},marks);\n  var pattern=make('pattern',{id:patternId,width:4,height:4,patternUnits:'userSpaceOnUse'},defs);\n  if(style==='uncertain')make('circle',{cx:2,cy:2,r:.45,fill:'#000','fill-opacity':'.28'},pattern);\n  else make('path',{d:'M-1 1L1 -1M0 4L4 0M3 5L5 3',stroke:'#000','stroke-width':'.65','stroke-opacity':'.25',fill:'none'},pattern);\n }\n make('rect',Object.assign({},box,{fill:'url(#'+patternId+')'}),mark);\n}\n}\nif(showWords){var hit=make('rect',{x:b[0],y:b[1],width:b[2]-b[0],height:b[3]-b[1],fill:'transparent'},hits);\nhit.style.pointerEvents='all';hit.setAttribute('data-voice-ids',rs.map(function(r){return r.id;}).join(' '));\nif(directWord)hitCandidates.push({box:b,wordKey:target.wordKey||b.join(','),ids:[target.id]});\nhit.onclick=function(ev){\n ev.stopPropagation();\n if(directWord){\n   var m=svg.getScreenCTM(), choices=[];\n   if(m)try{var p=new DOMPoint(ev.clientX,ev.clientY).matrixTransform(m.inverse());choices=voiceHitChoices(hitCandidates,p.x,p.y);}catch(invalid){}\n   if(choices.length>1){HifzNative.voiceRailTap(JSON.stringify(choices),page,generation);return;}\n   if(choices.length===1){send(choices[0]);return;}\n }\n send(target.id);\n};}\n});\nrefreshVoiceDiagnosticVisibility(svg);\nif(directWord){\n window.__voiceMarkersDispose=function(){marks.remove();hits.remove();if(audioExclusion)audioExclusion.remove();window.__voiceMarkersDispose=null;};\n return [];\n}\nfunction lineLabel(symbols){\n var counts=new Map();\n symbols.forEach(function(symbol){var key=symbol||'·';counts.set(key,(counts.get(key)||0)+1);});\n return Array.from(counts.entries()).map(function(pair){return (counts.size>1||pair[1]>1?pair[1]:'')+pair[0];}).join(' ')||'·';\n}\nif(nativeRail){\n window.__voiceMarkersDispose=function(){marks.remove();hits.remove();if(audioExclusion)audioExclusion.remove();window.__voiceMarkersDispose=null;};\n var f=host.getBoundingClientRect(),t=svg.getScreenCTM(),lines=new Map();\n if(!t||!f.height)return [];\n var bands=(typeof pageGeo!=='undefined'&&pageGeo&&pageGeo.lines)||[];\n rows.filter(function(r){return !r.neutral;}).forEach(function(r){\n  var cy=(r.b[1]+r.b[3])/2;\n  var band=bands.find(function(l){return cy>=Number(l.top)&&cy<=Number(l.bottom);});\n  if(!band)return;\n  var mid=(Number(band.top)+Number(band.bottom))/2;\n  var y=(new DOMPoint(0,mid).matrixTransform(t).y-f.top)/f.height;\n  if(y<0||y>1)return;\n  var line=lines.get(band.id);if(!line){line={y:y,ids:[],selected:false,symbols:[],words:new Set()};lines.set(band.id,line);}\n  line.ids.push(r.id);line.selected=line.selected||r.selected;line.symbols.push(r.symbol);line.words.add(r.wordKey||r.id);\n });\n return Array.from(lines.values()).sort(function(a,b){return a.y-b.y;}).map(function(line){line.label=countsOnly?wordBadge(line.words.size):lineLabel(line.symbols);line.count=countsOnly?line.words.size:String(line.ids.length);line.mixed=!countsOnly&&(line.symbols.some(function(s){return s!==line.symbols[0];})||(line.symbols.length>1&&line.symbols[0]==='·'));delete line.words;return line;});\n}\nvar layer=document.createElement('div');layer.id='voice-anomaly-margin';layer.style.cssText='position:absolute;inset:0;pointer-events:none;z-index:12';host.appendChild(layer);\nvar frame=0,disposed=false;\nfunction overlap(a,b){return a.left<b.right&&a.right>b.left&&a.top<b.bottom&&a.bottom>b.top;}\nfunction layout(){\n if(disposed)return;layer.replaceChildren();\n var plan=fitVoiceRail();\n var f=host.getBoundingClientRect(),q=svg.getBoundingClientRect();if(!f.width||!f.height)return;\n var groups=collectRailGroups();\n var lanes=assignRailLanes(groups,f.height);\n var stagger=plan.stagger&&lanes<=plan.lanes;\n if(!stagger)packRailGroups(groups,f.height,plan.lanes);\n var width=Math.max(30,plan.laneWidth-2);\n var base=rightRail?f.width-width-1:1;\n var thread=document.createElement('div');thread.setAttribute('aria-hidden','true');thread.style.cssText='position:absolute;left:'+(base+width/2)+'px;top:'+(q.top-f.top)+'px;height:'+q.height+'px;width:1px;background:#777;pointer-events:none';layer.appendChild(thread);\n groups.forEach(function(a,i){\n var h=a.height,y=a.top;\n var x=base+(rightRail?-1:1)*a.lane*plan.laneWidth;\n var b=document.createElement('button');b.type='button';b.dir='ltr';b.style.unicodeBidi='isolate';\n var symbols=a.rows.map(function(r){return r.symbol;});\n var mixed=!countsOnly&&(symbols.some(function(s){return s!==symbols[0];})||(symbols.length>1&&symbols[0]==='·'));\n var selected=a.rows.some(function(r){return r.selected;});\n var wordCount=distinctWords(a.rows);b.textContent=countsOnly?wordBadge(wordCount):lineLabel(symbols);b.dataset.voiceIds=a.rows.map(function(r){return r.id;}).join(' ');b.dataset.mixed=String(mixed);b.dataset.selected=String(selected);b.dataset.lane=String(a.lane);b.dataset.anchorY=String(a.y);\n b.style.cssText='position:absolute;left:'+x+'px;top:'+y+'px;width:'+width+'px;height:'+h+'px;box-sizing:border-box;min-height:0;min-width:0;appearance:none;padding:0 2px;background:'+(!countsOnly&&selected?'#222':'var(--paper)')+';color:'+(!countsOnly&&selected?'#fff':'#222')+';border:'+(countsOnly&&selected?'2px solid #222':mixed?'1px solid #222':'0')+';border-radius:4px;font-size:12px;line-height:18px;font-weight:700;font-family:sans-serif;unicode-bidi:isolate;white-space:nowrap;overflow-x:auto;overflow-y:hidden;scrollbar-width:thin;pointer-events:auto';\n if(b.textContent.includes('◌')){var label=b.textContent;b.replaceChildren();label.split(/(◌[ًٌٍَُِّْ])/).forEach(function(part){if(!part)return;if(/^◌[ًٌٍَُِّْ]$/.test(part)){var glyph=document.createElement('span');glyph.textContent=part;glyph.style.cssText='font-size:15px;font-weight:700;line-height:1;vertical-align:baseline;-webkit-text-stroke:0.22px currentColor';b.appendChild(glyph);}else b.appendChild(document.createTextNode(part));});}\n b.setAttribute('aria-label',countsOnly?(wordCountLabel?wordCountLabel.replace('12345',String(wordCount)):reportLabel+' '+wordCount):reportLabel+' '+b.textContent);\n b.onclick=function(ev){ev.stopPropagation();if("+BuildConfig.TAJWEEDFORMER_CARRYOVER+"){HifzNative.voiceRailTap(JSON.stringify(a.rows.map(function(r){return r.id;})),page,generation);return;}var idx=a.rows.findIndex(function(r){return r.selected;});send(a.rows[(idx+1)%a.rows.length].id);};\n layer.appendChild(b);\n // Dense lines may scroll horizontally inside the reserved gutter; never cover Quran ink or replace types by a bare count.\n if(b.scrollWidth>b.clientWidth){b.style.textAlign='start';b.dataset.overflow='true';}else b.dataset.overflow='false';\n });\n}\nfunction resize(){cancelAnimationFrame(frame);frame=requestAnimationFrame(layout);}\nwindow.addEventListener('resize',resize);\nwindow.__voiceMarkersDispose=function(){disposed=true;cancelAnimationFrame(frame);window.removeEventListener('resize',resize);layer.remove();marks.remove();hits.remove();if(audioExclusion)audioExclusion.remove();window.__voiceMarkersDispose=null;};\nlayout();\n})"+"("+rows+","+page+","+generation+","+showWords+","+JSONObject.quote(reportLabel)+","+nativeRail+","+railOnRight(page)+","+JSONObject.quote(wordCountLabel)+");";
    }

}

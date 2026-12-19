package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.app.Dialog;
import android.net.Uri;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.SuperscriptSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.quransafeguard.hifz.core.QuranCanon;
import com.quransafeguard.hifz.core.VerseRef;


import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Lecture/Etude. Tafsir stays outside all memorisation modes; audio belongs to Hifz modes only. */
public final class StudyReaderActivity extends HaafidhNavigationActivity implements MushafView.Listener {
    private static final float TAFSIR_MIN_SP = 16f;
    private static final float TAFSIR_MAX_SP = 26f;
    private static final float TAFSIR_DEFAULT_SP = 18f;
    private static final String TAFSIR_PREFS = "hifz_tafsir_reading";
    private static final String TAFSIR_FONT_KEY = "commentary_font_size_sp";
    private static final String TAFSIR_EDITION_KEY = "edition";
    private static final String TRANSLATION_KEY = "translation_source";
    private static final int IMPORT_TRANSLATION = 91;
    /** Jump straight to a page (int extra) and, optionally, highlight one verse on it (string extra, e.g. "2:255"). */
    public static final String EXTRA_JUMP_PAGE = "jumpPage";
    public static final String EXTRA_JUMP_VERSE = "jumpVerse";
    static final String EXTRA_VOICE_WORD = "voiceWordOutline";
    static final String EXTRA_VOICE_UNCERTAIN = "voiceWordUncertain";
    static final String EXTRA_TILAWA_CORRECTION="tilawaCorrectionReport";
    private RecitationJournal.Event tilawaCorrection;
    private boolean correctionRendered;
    private AlertDialog tilawaCorrectionDialog;
    private RecitationJournal.Word voiceInspectionWord;
    private boolean voiceInspectionUncertain;
    private ActiveVoiceController readingVoice;
    private VoiceReviewDialog readingVoiceReview;
    private VoiceQuickReview readingQuickReview;
    private Button readingStop, readingAudioButton;
    // Instrumentation witness; release never retains the chooser.
    private AlertDialog fixtureReadingStartDialog;
    private boolean readingStopForReview;
    private boolean readingPageFinalizing;
    private boolean readingRequestedPageEnd;
    private boolean readingPageUnassessed;
    private int readingDeferredReviewFolio=-1;
    private boolean readingRestartOnPaint;
    private List<RecitationJournal.Event> readingPreview=Collections.emptyList();
    private String readingPreferredId;
    private HifzAudioDialog readingAudio;
    private LinearLayout readingAudioHost;
    private Button readingMic,readingReport;
    private int readingVoicePage=-1;
    private boolean readingAutoFollow;
    private boolean readingResumed;
    private String readingVoiceSession;
    private String readingVoiceBoxes="";
    public static final String EXTRA_MAP_PREVIEW = "ibnKathirMapPreview";

    private MushafView mushaf;
    private AnnotationOverlayView annotationOverlay;
    private AnnotationStore annotationStore;
    private Button annotationButton;
    private Button annotationUndoButton;
    private Button annotationClearButton;
    // The pen starts closed; its undo/erase tools only appear while it is open.
    private boolean annotationEnabled = false;
    private int page = 1;
    private VerseRef selected;
    private VerseRef pendingJumpVerse;
    private Button tafsirButton, translationButton;
    private ReadingSource.Kind consultationKind = ReadingSource.Kind.TAFSIR;
    private Button semanticButton;
    /** Independent read-only QCF page link; never changes the user's selected Tafsir verse. */
    private VerseRef contextualDiscriminantVerse;
    /** Lecture-only, opt-in Révision active gomme: no timer, validation or Hifz writes. */
    private Button freeActiveMaskButton;
    private boolean freeActiveMask;
    private android.app.AlertDialog correspondenceSelector;
    private boolean correspondenceLaunching;
    private boolean freeActiveMaskPageReady;
    private AyahThemesCueIndex ayahThemesCues;
    private boolean semanticCuesEnabled;
    private android.app.Dialog semanticTitleDialog;
    /** Phone Tafsir: a non-modal bottom panel inside the reader (Mushaf stays tappable above it). */
    private FrameLayout bottomTafsir, bottomCorrection;
    private LinearLayout topControls, readerActions, pageRail, rootRow, sideTafsir;
    private FrameLayout readerPane, mushafContainer;
    private View contextualActions, readerActionStrip;
    private TextView surahPicker;
    private TextView readingVoiceStatus;
    private TextView rubPicker;
    private boolean controlsVisible = true;
    private boolean mapPreview;
    private MawdudiMapData mapPreviewUnits;
    private VerseRef consultationVerse;
    private ReadingSource pendingImportSource;
    private Uri pendingImportUri;
    private EditText pendingChecksum;
    private AlertDialog importDialog;
    private int consultationRequest;
    // Atlas-only navigation state; never changes ordinary reading or Hifz settings.
    private boolean mapUnitPreview;
    private TextView atlasCueFooter;
    private Button atlasPassageUp,atlasPassageDown;
    private java.util.List<MawdudiPassageIndex.Passage> atlasPassages=java.util.Collections.emptyList();
    private int atlasPassagePosition=-1;
    private boolean keepAtlasPassageOnNextPage;
    private boolean restoreAtlasTafsir;
    private boolean largeScreen;
    private HifzPrefs hifzPrefs;
    private PrivateTranslationStore translationStore;
    private GeometryRepository geometry;
    private final EinkController eink = new EinkController();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Runnable autoHide = this::hideControls;

    private Bundle nativeReviewRestore;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if(VoiceCorrectionLevel.nativeDashboard()&&state!=null&&state.containsKey("nativeReviewSession"))
            nativeReviewRestore=state;
        if(state!=null){
            readingVoiceSession=state.getString("readingVoiceExercise");
            readingPageUnassessed=state.getBoolean("readingPageUnassessed");
            readingRestartOnPaint=state.getBoolean("readingRestartOnPaint");
        }
        handleSystemBack(this::onInAppBack);
        mapPreview = getIntent().getBooleanExtra(EXTRA_MAP_PREVIEW, false);
        mapUnitPreview = mapPreview && getIntent().getBooleanExtra("map114UnitMode", false);
        if(mapPreview) {
            try {
                mapPreviewUnits=MawdudiMapData.load(this,MawdudiPassageIndex.load(this));
            }catch(Exception missingPrivateData){
                // Fail closed: no fabricated/mislocated unit boundary annotations.
                mapPreviewUnits=null;
            }
        }
        if(mapUnitPreview) {
            // Read-only unit passage list. Never re-segment an Ayah Themes passage.
            try {
                int s=getIntent().getIntExtra("map114Surah",0);
                int lo=getIntent().getIntExtra("map114FocusStart",0);
                int hi=getIntent().getIntExtra("map114FocusEnd",0);
                java.util.ArrayList<MawdudiPassageIndex.Passage> inside=new java.util.ArrayList<>();
                for(MawdudiPassageIndex.Passage candidate:MawdudiPassageIndex.load(this).forSurah(s))
                    if(candidate.lastAyah>=lo&&candidate.firstAyah<=hi)inside.add(candidate);
                atlasPassages=inside;
                if(state!=null){
                    String savedId=state.getString("map114ReaderPassageId");
                    for(int k=0;k<inside.size();k++)
                        if(inside.get(k).id.equals(savedId)){atlasPassagePosition=k;break;}
                    // Compatibility with already-saved activities on the same catalog.
                    if(savedId==null)atlasPassagePosition=state.getInt("map114PassageIndex",-1);
                } else {
                    // Direct passage selection from Atlas must survive opening Lecture
                    // even when multiple Ayah Themes passages start on one QCF page.
                    String requestedId=getIntent().getStringExtra("map114PassageId");
                    int requestedStart=getIntent().getIntExtra("map114SelectedStart",-1);
                    int requestedEnd=getIntent().getIntExtra("map114SelectedEnd",-1);
                    for(int k=0;k<inside.size();k++){
                        MawdudiPassageIndex.Passage candidate=inside.get(k);
                        if(requestedId!=null&&requestedId.equals(candidate.id)
                            &&requestedStart==candidate.firstAyah
                            &&requestedEnd==candidate.lastAyah){
                            atlasPassagePosition=k;break;
                        }
                    }
                }
                if(atlasPassagePosition<0||atlasPassagePosition>=inside.size())atlasPassagePosition=-1;
            }catch(RuntimeException missingIndex){atlasPassages=java.util.Collections.emptyList();}
        }
        int jumpPage = state==null ? getIntent().getIntExtra(EXTRA_JUMP_PAGE, 0) : 0;
        page = jumpPage >= 1 && jumpPage <= 604
            ? jumpPage : getSharedPreferences("hifz_study", MODE_PRIVATE).getInt("page", 1);
        if(state!=null)page=state.getInt("map114ReaderPage",page);
        // A saved reader cursor wins over the original one-shot launch jump.
        String jumpVerse = state!=null ? state.getString("map114SelectedVerse")
            : getIntent().getStringExtra(EXTRA_JUMP_VERSE);
        if (jumpVerse != null) {
            try { pendingJumpVerse = GeometryRepository.parseVerse(jumpVerse); } catch (RuntimeException malformed) { /* ignore */ }
        }
        String voiceWord=state==null?getIntent().getStringExtra(EXTRA_VOICE_WORD):state.getString(EXTRA_VOICE_WORD);
        if(voiceWord!=null&&!mapPreview){
            try{
                String[] parts=voiceWord.split(":",-1);
                if(parts.length==4)voiceInspectionWord=new RecitationJournal.Word(Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]),Integer.parseInt(parts[2]),Integer.parseInt(parts[3]));
                voiceInspectionUncertain=state==null?getIntent().getBooleanExtra(EXTRA_VOICE_UNCERTAIN,false)
                    :state.getBoolean(EXTRA_VOICE_UNCERTAIN,false);
            }catch(RuntimeException invalid){voiceInspectionWord=null;}
        }
        String correctionId=getIntent().getStringExtra(EXTRA_TILAWA_CORRECTION);
        if(!mapPreview&&correctionId!=null)try{
            RecitationJournal.Snapshot s=new RecitationJournalStore(this).snapshot(java.time.Instant.now());
            for(RecitationJournal.Event e:s.reports)
                if(e.sessionOnly&&e.id.equals(correctionId)&&
                    (s.verdicts.get(e.id)==RecitationJournal.Verdict.SIGNALLED||
                    s.verdicts.get(e.id)==RecitationJournal.Verdict.UNCERTAIN)){tilawaCorrection=e;break;}
        }catch(RuntimeException invalid){/* never acknowledge unknown evidence */}
        if (!mapPreview&&!getIntent().hasExtra(EXTRA_TILAWA_CORRECTION)) getSharedPreferences("hifz_study", MODE_PRIVATE).edit().putInt("page", page).apply();
        hifzPrefs = new HifzPrefs(this);
        translationStore = new PrivateTranslationStore(this);
        largeScreen = usesSideConsultation();
        // CP02 Lecture-only: 1053 Ayah Themes starts with exact QCF word-1 geometry.
        // No private pack means no markers, NEVER a fallback to old documentary headings.
        ayahThemesCues=AyahThemesCueIndex.load(this);
        semanticCuesEnabled=ayahThemesCues!=null
            && (mapPreview||getSharedPreferences("hifz_study",MODE_PRIVATE)
                .getBoolean("ayah_themes_start_markers_visible",true));

        if(state!=null){
            freeActiveMask=state.getBoolean("readerFreeActiveMask",false);
            semanticCuesEnabled=ayahThemesCues!=null&&state.getBoolean("map114SemanticCues",semanticCuesEnabled);
            controlsVisible=state.getBoolean("map114ControlsVisible",true);
            restoreAtlasTafsir=state.getBoolean("map114TafsirOpen",false);
            annotationEnabled=state.getBoolean("readerAnnotationEnabled", false);
            if (state.getBoolean("readerTranslationOpen", false))
                consultationKind = ReadingSource.Kind.TRANSLATION;
            consultationVerse=parseConsultationVerse(state.getString("consultationVerse"));
            if (state.containsKey("pendingTranslation")) {
                pendingImportSource=ReadingSource.translation(state.getString("pendingTranslation"));
                String savedUri = state.getString("pendingTranslationUri");
                if (savedUri != null && !freeActiveMask) {
                    pendingImportUri = Uri.parse(savedUri);
                }
            }
        }

        rootRow = new LinearLayout(this);
        rootRow.setOrientation(LinearLayout.HORIZONTAL);
        rootRow.setBackgroundColor(Ui.PAPER);
        readerPane = new FrameLayout(this);
        readerPane.setBackgroundColor(Ui.PAPER);
        if (largeScreen || VoiceCorrectionLevel.nativeDashboard()) {
            rootRow.addView(readerPane, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 58f));
            sideTafsir = Ui.column(this);
            sideTafsir.setVisibility(View.GONE);
            rootRow.addView(sideTafsir, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 42f));
            setContentView(rootRow);
            Ui.respectSystemBars(this, rootRow, 0, 0, 0, 0);
        } else {
            setContentView(readerPane);
            Ui.respectSystemBars(this, readerPane, 0, 0, 0, 0);
        }

        LinearLayout readerStack = Ui.column(this);
        readerStack.setPadding(0, 0, 0, 0);
        readerPane.addView(readerStack, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        topControls = Ui.row(this);
        topControls.setGravity(Gravity.CENTER_VERTICAL);
        topControls.setBackgroundColor(Ui.PAPER);
        topControls.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        Button back = Ui.iconButton(this, R.drawable.ic_ui_back, getString(R.string.reading_back), v -> finish());
        LinearLayout titleRow = Ui.row(this);
        Ui.weight(titleRow, 1f);
        titleRow.setGravity(Gravity.CENTER);
        readingVoiceStatus=Ui.text(this,"",12f,false);
        readingVoiceStatus.setGravity(Gravity.CENTER);
        readingVoiceStatus.setMaxLines(2);
        readingVoiceStatus.setVisibility(View.GONE);
        titleRow.addView(readingVoiceStatus);
        // The rub'/hizb boundary is shown once, by the reader's right-gutter écusson; the header
        // no longer repeats it.
        TextView balance = Ui.text(this, "", 1f, false);
        balance.setMinWidth(Ui.dp(this, 44));
        topControls.addView(back);
        topControls.addView(titleRow);
        topControls.addView(balance, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        readerStack.addView(topControls, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mushaf = new MushafView(this);
        mushaf.setListener(this);
        annotationStore = new AnnotationStore(this);
        annotationOverlay = new AnnotationOverlayView(this);
        annotationOverlay.setStore(annotationStore);
        annotationOverlay.setDrawingEnabled(annotationEnabled);
        mushafContainer = new FrameLayout(this);
        mushafContainer.addView(mushaf, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mushafContainer.addView(annotationOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        readerStack.addView(mushafContainer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        readerActions = Ui.row(this);
        readerActions.setGravity(Gravity.CENTER);
        readerActions.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        readerActions.setMinimumHeight(Ui.dp(this, 48));
        tafsirButton = tafsirReaderAction();
        readerActions.addView(tafsirButton);
        translationButton = Ui.iconButton(this, R.drawable.ic_ui_translations,
            getString(R.string.reading_translations), v -> openConsultation(ReadingSource.Kind.TRANSLATION));
        readerActions.addView(translationButton);
        semanticButton = Ui.iconButton(this, R.drawable.ic_ui_semantic_anchor, getString(R.string.reading_anchors_show), v -> toggleSemanticCues());
        semanticButton.setVisibility(ayahThemesCues!=null?View.VISIBLE:View.GONE);
        readerActions.addView(semanticButton);
        // Correspondences are reached through the single contextual QCF margin mark.
        // One discreet access point, using the existing Révision pictogram.
        // The 100% mask only affects the current Lecture surface.
        freeActiveMaskButton=Ui.iconButton(this,R.drawable.ic_ui_revision,getString(R.string.reading_recall),
            v -> toggleFreeActiveMask());
        freeActiveMaskButton.setVisibility(View.VISIBLE);
        readerActions.addView(freeActiveMaskButton);
        if(!mapPreview&&(voiceInspectionWord==null||tilawaCorrection!=null)){
            readingAudioButton=Ui.iconButton(this,R.drawable.ic_ui_audio,getString(R.string.voice_review_husary_open),v->toggleReadingAudio());
            readerActions.addView(readingAudioButton);
        }
        updateFreeActiveMaskButton();
        if(!mapPreview&&voiceInspectionWord==null&&tilawaCorrection==null&&OfflineTilawa.assetsAvailable(this)){
            readingVoiceReview=new VoiceReviewDialog(this);
            readingMic=Ui.iconButton(this,R.drawable.ic_ui_voice_mic,getString(R.string.voice_microphone),v->toggleReadingVoice());
            readingReport=Ui.iconButton(this,R.drawable.ic_ui_voice_report,getString(R.string.voice_report),v->openReadingVoiceReport());
            readerActions.addView(readingMic);
            readingStop=Ui.iconButton(this,R.drawable.ic_ui_stop,getString(R.string.voice_finish),v->finishReadingQuickVoice(false));
            readingStop.setVisibility(View.GONE);readerActions.addView(readingStop);
            readerActions.addView(readingReport);
            readingReport.setOnLongClickListener(v->{if(VoiceCorrectionLevel.nativeDashboard()||BuildConfig.TAJWEEDFORMER_ENABLED)openReadingVoiceReport();else readingVoiceReview.show(readingReports(currentReadingReportSession()),currentReadingReportSession());return true;});
            if(!VoiceCorrectionLevel.nativeDashboard()&&!BuildConfig.TAJWEEDFORMER_ENABLED)readingMic.setOnLongClickListener(v->{if(readingVoice==null||!readingVoice.busy()){readingVoiceReview.show(readingReports(currentReadingReportSession()),currentReadingReportSession());return true;}return false;});
            refreshReadingVoiceReport();
        }
        updateSemanticButton();
        if(!mapPreview)freeActiveMaskButton.setOnLongClickListener(v->{if(readingVoice==null||!readingVoice.busy()){toggleSemanticCues();return true;}return false;});
        annotationButton = Ui.iconButton(this, R.drawable.ic_ui_edit, getString(R.string.reading_annotate), v -> toggleAnnotationMode());
        annotationButton.setSelected(annotationEnabled);
        Ui.setIconDescription(annotationButton, getString(annotationEnabled
            ? R.string.reading_pen_disable : R.string.reading_pen_enable));
        readerActions.addView(annotationButton);
        if(tilawaCorrection!=null)readerActions.addView(Ui.iconButton(this,R.drawable.ic_ui_validate,
            getString(R.string.voice_retain),v->acknowledgeTilawaCorrection()));
        annotationUndoButton = Ui.iconButton(this, R.drawable.ic_ui_undo, getString(R.string.reading_annotation_undo),
            v -> annotationOverlay.undoLastStroke());
        annotationClearButton = Ui.iconButton(this, R.drawable.ic_ui_annotation_erase, getString(R.string.reading_annotation_clear),
            v -> annotationOverlay.clearCurrentPage());
        LinearLayout contextRow = Ui.row(this);
        contextRow.setGravity(Gravity.CENTER);
        contextualActions = contextRow;
        if (mapUnitPreview) {
            atlasPassageUp = Ui.iconButton(this, R.drawable.ic_ui_passage_up,
                getString(R.string.reading_passage_previous), v -> moveAtlasPassage(-1));
            atlasPassageDown = Ui.iconButton(this, R.drawable.ic_ui_passage_down,
                getString(R.string.reading_passage_next), v -> moveAtlasPassage(1));
            contextRow.addView(atlasPassageUp);
            contextRow.addView(atlasPassageDown);
            updateAtlasPassageButtons();
        }
        contextRow.addView(annotationUndoButton);
        contextRow.addView(annotationClearButton);
        updateContextualActions();
        readerActions.addView(contextRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        readerActionStrip = Ui.readerActionStrip(this, readerActions);
        readerStack.addView(readerActionStrip, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        readingAudioHost=Ui.column(this);
        readingAudioHost.setVisibility(View.GONE);
        readingAudioHost.getViewTreeObserver().addOnGlobalLayoutListener(this::syncReadingAudioButton);
        readerStack.addView(readingAudioHost,new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        pageRail = Ui.row(this);
        pageRail.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 1));
        // Must stay the exact same size as rubPicker below: pageRail centers each child by its
        // own bounding box (padding + line height), so any size difference between the two shifts
        // their text baselines off the shared row line even though the row itself looks centered.
        // Arabic script does read visually lighter than rubPicker's plain Latin digits/word at an
        // identical size, but that's a much smaller defect than a broken baseline, so it stays.
        surahPicker = Ui.bookText(this, getString(R.string.picker_choose_surah), 13f, true);
        surahPicker.setGravity(Gravity.CENTER);
        surahPicker.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        surahPicker.setClickable(true);
        surahPicker.setFocusable(true);
        surahPicker.setEnabled(false);
        surahPicker.setContentDescription(getString(R.string.reading_go_surah));
        surahPicker.setOnClickListener(v -> showSurahPicker());
        pageRail.addView(surahPicker, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rubPicker = Ui.bookText(this, "", 13f, true);
        rubPicker.setGravity(Gravity.CENTER);
        rubPicker.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        rubPicker.setClickable(true);
        rubPicker.setFocusable(true);
        rubPicker.setContentDescription(getString(R.string.reading_go_hizb));
        rubPicker.setOnClickListener(v -> showRubPicker());
        pageRail.addView(rubPicker, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        updateRubPickerLabel();
        LinearLayout.LayoutParams railParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        railParams.topMargin = 0;
        readerStack.addView(pageRail, railParams);
        // Caption is beneath the real 15-line QCF page, never over the text.
        // Refresh it on every physical page change, not only when a word is tapped.
        if(mapUnitPreview){
            atlasCueFooter=Ui.text(this,"",12f,false);
            atlasCueFooter.setMinHeight(Ui.dp(this,56));
            atlasCueFooter.setGravity(Gravity.CENTER);
            atlasCueFooter.setMaxLines(5);
            atlasCueFooter.setEllipsize(null);
            atlasCueFooter.setOnClickListener(v->showFullAtlasCue());
            atlasCueFooter.setPadding(Ui.dp(this,5),Ui.dp(this,2),Ui.dp(this,5),Ui.dp(this,3));
            atlasCueFooter.setContentDescription(getString(R.string.reading_active_passage));
            readerStack.addView(atlasCueFooter,new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if(VoiceCorrectionLevel.nativeDashboard()){
            bottomCorrection=new FrameLayout(this);
            bottomCorrection.setVisibility(View.GONE);
            readerStack.addView(bottomCorrection,new LinearLayout.LayoutParams(-1,-2));
        }

        if (!largeScreen) {
            bottomTafsir = new FrameLayout(this);
            bottomTafsir.setBackgroundColor(Ui.PAPER);
            bottomTafsir.setVisibility(View.GONE);
            bottomTafsir.setClickable(true);
            bottomTafsir.setFocusable(true);
            int panelHeight = consultationPanelHeight(Ui.dp(this, Ui.windowHeightDp(this)));
            readerStack.addView(bottomTafsir, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, panelHeight));
            readerPane.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                int height = bottom - top;
                if (height <= 0 || height == oldBottom - oldTop) return;
                ViewGroup.LayoutParams params = bottomTafsir.getLayoutParams();
                int resized = consultationPanelHeight(height);
                if (params.height != resized) {
                    params.height = resized;
                    bottomTafsir.setLayoutParams(params);
                }
                if (isTafsirOpen()) showControls();
            });
        }
        scheduleAutoHide();
        loadGeometryForSurahPicker();
        if (pendingImportUri != null)
            showTranslationChecksum(state.getString("pendingTranslationChecksum", ""));
    }

    private boolean usesSideConsultation() {
        return DisplayLayout.sideConsultation(Ui.windowWidthDp(this), Ui.windowHeightDp(this));
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        // A resized window can cross the breakpoint without rotating the device.
        if (largeScreen != usesSideConsultation()) {
            recreate();
            return;
        }
        if (isTafsirOpen() && consultationVerse != null) {
            // The reader handles rotation in place. Rebuild the consultation
            // with the new dimensions while keeping the selected verse and tab.
            showConsultation(consultationVerse);
        }
    }

    private void loadGeometryForSurahPicker() {
        io.execute(() -> {
            try {
                GeometryRepository loaded = GeometryRepository.get(getApplicationContext());
                runOnUiThread(() -> {
                    geometry = loaded;
                    if (surahPicker != null) { surahPicker.setEnabled(true); updateSurahPickerLabel(); }
                });
            } catch (Throwable ignored) {
                // Surah picker stays disabled; page swipe/back navigation still works without it.
            }
        });
    }

    private void updateSurahPickerLabel() {
        if (geometry == null || surahPicker == null) return;
        surahPicker.setText(QuranSurahNames.labelFor(geometry.firstSurahOnPage(page)) + " ▾");
    }

    private void showSurahPicker() {
        if (geometry == null) return;
        showControls();
        QuranSurahNames.showPicker(this, geometry, this::setPage);
    }

    private void updateRubPickerLabel() {
        if (rubPicker == null) return;
        rubPicker.setText(QuranRubNames.compactLabel(page) + " ▾");
    }

    private void showRubPicker() {
        showControls();
        QuranRubNames.showPicker(this, this::setPage);
    }

    /** Same icon grammar as Amorces/Annoter; the hint stays in the description/tooltip. */
    private Button tafsirReaderAction() {
        Button button = Ui.iconButton(this, R.drawable.ic_ui_tafsir, getString(R.string.reading_tafsir), v -> openConsultation(ReadingSource.Kind.TAFSIR));
        return button;
    }

    /**
     * Strict source-first lookup: no unrelated case is offered as a default.
     * The link stays hidden during Lecture's free masked recall, and never
     * changes a Mushaf page, Hifz engine, mask, credit or session cursor.
     */
    private void updateDiscriminantButton() {
        contextualDiscriminantVerse=null;
        if(freeActiveMask)return;
        List<VerseRef> onPage=AtlasDiscriminantCases.versesOnPage(page);
        if(selected!=null&&onPage.contains(selected))contextualDiscriminantVerse=selected;
        else if(!onPage.isEmpty())contextualDiscriminantVerse=onPage.get(0);
    }

    private void openSelectedDiscriminant() {
        // Revalidate the exact current-page source; toolbar never navigates to
        // a stale selection from another page and never unwraps a masked Quran.
        if(freeActiveMask||contextualDiscriminantVerse==null)return;
        final VerseRef source=contextualDiscriminantVerse;
        if(AtlasDiscriminantCases.indexFor(source.getSurah(),source.getAyah())<0)return;
        try {
            if(!AtlasDiscriminantCases.versesOnPage(page).contains(source))return;
        } catch(RuntimeException unavailable) {return;}
        startActivity(new Intent(this,AtlasDiscriminantActivity.class)
            .putExtra(AtlasDiscriminantActivity.EXTRA_SURAH,source.getSurah())
            .putExtra(AtlasDiscriminantActivity.EXTRA_AYAH,source.getAyah())
            .putExtra(AtlasDiscriminantActivity.EXTRA_ORIGIN,"Lecture")
            .putExtra(AtlasDiscriminantActivity.EXTRA_PAGE,page)
            .putExtra(AtlasDiscriminantActivity.EXTRA_CASE_INDEX,
                AtlasDiscriminantCases.indexFor(source.getSurah(),source.getAyah())));
        // The existing Lecture activity remains underneath, retaining selection,
        // QCF page, annotation state and current mask without writing Hifz prefs.
    }

    // Android instrumented contract: identify the same activity across the round trip.
    int selectedDiscriminantPageForTest(){return page;}
    VerseRef selectedDiscriminantVerseForTest(){return selected;}
    boolean freeActiveMaskForTest(){return freeActiveMask;}
    boolean discriminantAvailableForTest(){return !freeActiveMask&&contextualDiscriminantVerse!=null;}

    private void setPage(int requested) {
        int next = Math.max(1, Math.min(604, requested));
        if(mapPreview) {
            // In the map-linked reader, turning a page cannot escape the
            // selected Ayah Themes passage. The ordinary Hifz reader is unchanged.
            try {
                int surah=getIntent().getIntExtra("map114Surah",0);
                int first=getIntent().getIntExtra("map114FocusStart",0);
                int last=getIntent().getIntExtra("map114FocusEnd",0);
                GeometryRepository qcf=GeometryRepository.get(this);
                if(surah>=1&&surah<=114&&first>=1&&last>=first) {
                    next=Math.max(qcf.pageForVerse(new VerseRef(surah,first)),
                        Math.min(MawdudiMapModel.lastPageForVerse(new VerseRef(surah,last),qcf),next));
                }
            } catch(RuntimeException invalidPreview) {return;}
        }
        if (next == page) { keepAtlasPassageOnNextPage=false;showControls(); return; }
        if(nativeReadingPageReview()&&!allowReadingPageTurn(next))return;
        if(!readingAutoFollow){
            if(VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null)readingQuickReview.close();
            stopReadingVoice();readingVoicePage=-1;
        }
        closeReadingAudio();
        if(readingVoiceReview!=null)readingVoiceReview.closeAudio();
        if(mapUnitPreview&&!keepAtlasPassageOnNextPage)selectAtlasPassageOnPage(next);
        keepAtlasPassageOnNextPage=false;
        closeSemanticTitle();
        closeTafsirPanels();
        mushaf.clearReveal();
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&nativeReadingPageReview()&&readingVoiceSession!=null)
            readingReviewPreferences().edit().remove(page+".session").remove(page+".unassessed").apply();
        page = next;
        if(nativeReadingPageReview()){readingVoiceSession=null;readingPreview=Collections.emptyList();}
        if(readingAutoFollow){readingVoicePage=page;readingVoiceBoxes="";}
        selected = null;
        refreshReadingVoiceReport();

        if (!mapPreview&&!getIntent().hasExtra(EXTRA_TILAWA_CORRECTION)) getSharedPreferences("hifz_study", MODE_PRIVATE).edit().putInt("page", page).apply();
        updateSurahPickerLabel();
        updateRubPickerLabel();
        // Masked folios must never be cleared and then repainted in the open:
        // the next page is bootstrapped atomically with its own QCF word holes.
        if(freeActiveMask)showFreeActiveMaskPage();
        else if(!showMap114Focus())mushaf.show(page, Collections.emptyList(), Collections.emptyList(), 0);
        updateDiscriminantButton();
        showControls();
    }

    private void go(int delta) { setPage(page + delta); }

    // Same physical-folio review contract as scheduled active review.
    // Both native transports use the existing folio navigation policy.
    private boolean nativeReadingPageReview(){
        return (VoiceCorrectionLevel.nativeDashboard()||BuildConfig.TAJWEEDFORMER_ENABLED)&&freeActiveMask&&!mapPreview;
    }
    private void finalizeReadingPage(boolean requestedPageEnd){
        if(readingPageFinalizing||readingVoice==null||!readingVoice.busy())return;
        readingPageFinalizing=true;
        readingRequestedPageEnd=requestedPageEnd;
        readingStopForReview=true;
        readingVoiceStatus.setText(R.string.voice_state_finishing);
        readingVoice.finishPage(requestedPageEnd);
        if(!readingVoice.busy())readingPageFinalizing=false;
    }
    private boolean allowReadingPageTurn(int next){
        boolean hasExercise=readingVoiceSession!=null;
        VoicePageReviewPolicy.Turn decision=VoicePageReviewPolicy.pageTurn(readingPageFinalizing,
            readingVoice!=null&&readingVoice.busy(),
            ()->hasExercise&&!VoiceQuickReview.blockingPending(this,readingReports(currentReadingReportSession())).isEmpty(),
            hasExercise&&readingPageUnassessed);
        if(decision==VoicePageReviewPolicy.Turn.WAIT)return false;
        if(decision==VoicePageReviewPolicy.Turn.FINISH_CAPTURE){finalizeReadingPage(true);return false;}
        if(decision==VoicePageReviewPolicy.Turn.TREAT_WORDS){
            if(readingQuickReview==null||!readingQuickReview.open())openReadingQuickReview(null);
            Toast.makeText(this,R.string.voice_page_corrections_required,Toast.LENGTH_SHORT).show();
            return false;
        }
        if(decision==VoicePageReviewPolicy.Turn.REPEAT_PASSAGE){
            new AlertDialog.Builder(this).setMessage(BuildConfig.TAJWEEDFORMER_ENABLED?R.string.voice_v4_page_unassessed:R.string.voice_page_no_match)
                .setPositiveButton(R.string.voice_new_take,(d,w)->{
                    if(readingQuickReview!=null)readingQuickReview.close();
                    toggleReadingVoice();
                }).setNegativeButton(R.string.ui_close,(d,w)->{
                    if(readingQuickReview!=null)readingQuickReview.close();
                    refreshReadingVoiceReport();
                }).show();
            return false;
        }
        readingRestartOnPaint=hasExercise&&next==page+1;
        return true;
    }

    private android.content.SharedPreferences readingReviewPreferences(){
        return getSharedPreferences("haafidh-masked-voice-review",MODE_PRIVATE);
    }

    private void saveReadingReview(){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER||!nativeReadingPageReview()||readingVoiceSession==null)return;
        readingReviewPreferences().edit().putString(page+".session",readingVoiceSession)
            .putBoolean(page+".unassessed",readingPageUnassessed).apply();
    }

    private void restoreReadingReview(){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER||!nativeReadingPageReview())return;
        if(readingVoiceSession!=null){
            if(readingVoicePage<1)readingVoicePage=page;
            return;
        }
        android.content.SharedPreferences saved=readingReviewPreferences();
        readingVoiceSession=saved.getString(page+".session",null);
        if(readingVoiceSession==null)return;
        readingPageUnassessed=saved.getBoolean(page+".unassessed",true);
        readingVoicePage=page;
        readingVoiceBoxes="";
    }

    private String readingSession(int folio){
        return "reading|"+HifzClock.today()+"|"+folio;
    }
    private List<RecitationJournal.Event> readingReports(String session){
        List<RecitationJournal.Event> result=new ArrayList<>();
        if(session==null)return result;
        for(RecitationJournal.Event e:new RecitationJournalStore(this).events())
            if(e.type==RecitationJournal.Type.REPORT&&e.origin==RecitationJournal.Origin.VOICE
                    &&e.session.equals(session))result.add(e);
        return result;
    }
    private List<RecitationJournal.Event> readingFeedbackReports(String session){
        List<RecitationJournal.Event> reports=readingReports(session);
        return readingVoice!=null&&readingVoice.busy()?reports:
            VoiceQuickReview.withDeferred(this,reports,page,"READING");
    }
    private String currentReadingReportSession(){
        return readingVoiceSession!=null?readingVoiceSession:nativeReadingPageReview()?null:readingSession(page);
    }
    private void refreshReadingVoiceReport(){
        if(readingReport==null)return;
        if((VoiceCorrectionLevel.nativeDashboard()||BuildConfig.TAJWEEDFORMER_ENABLED)&&!freeActiveMask){
            readingReport.setVisibility(View.GONE);return;
        }
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!BuildConfig.TAJWEEDFORMER_CARRYOVER){
            VoiceQuickReview.unassessedAction(readingReport,readingVoice!=null&&readingVoice.busy(),
                readingVoiceSession!=null&&readingPageUnassessed);
            return;
        }
        try{
            String session=currentReadingReportSession();
            if(!BuildConfig.PHONETIC_ENABLED){
                List<RecitationJournal.Event> reports=readingFeedbackReports(session);
                List<RecitationJournal.Event> pending=VoiceQuickReview.combined(this,VoiceQuickReview.pending(this,reports),readingPreview);
                boolean busy=readingVoice!=null&&readingVoice.busy();
                VoiceQuickReview.counter(readingReport,pending,readingVoiceSession!=null||busy
                    ||VoiceCorrectionLevel.nativeDashboard()&&(!reports.isEmpty()||new VoiceTakeStore(this).latestFinalizedNativeReview(session)!=null),
                    !busy&&!readingPageUnassessed&&session!=null);
                refreshReadingQuickMarkers();
            }else{
                boolean available=!readingReports(session).isEmpty()||new VoiceTakeStore(this).hasAnyRecording();
                readingReport.setVisibility(OfflineTilawa.assetsAvailable(this)||available||readingVoice!=null&&readingVoice.busy()?View.VISIBLE:View.GONE);
            }
        }catch(RuntimeException invalid){
            // Preserve the last count rather than making a live exercise inaccessible.
            if(readingVoiceSession!=null){readingReport.setVisibility(View.VISIBLE);readingReport.setEnabled(true);}
            android.util.Log.w("HaafidhVoice","Reading report refresh failed",invalid);
        }
    }
    private void readingVoiceError(){Toast.makeText(this,R.string.voice_error,Toast.LENGTH_SHORT).show();}
    private void readingVoiceError(String code){
        if(code==null||code.isEmpty()){readingVoiceError();return;}
        Toast.makeText(this,OfflineTilawa.errorMessage(this,code),Toast.LENGTH_LONG).show();
    }
    private void stopReadingVoice(){if(readingVoice!=null&&readingVoice.busy())readingVoice.stop();}
    private void openReadingVoiceReport(){
        if(VoiceCorrectionLevel.nativeDashboard()&&!freeActiveMask)return;
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!freeActiveMask)return;
        if(readingVoiceReview==null)return;
        if(VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null&&readingQuickReview.open()){
            readingQuickReview.openIndex();return;
        }
        if(nativeReadingPageReview()&&readingVoice!=null&&readingVoice.busy()){finalizeReadingPage(true);return;}
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!BuildConfig.TAJWEEDFORMER_CARRYOVER){
            if(readingPageUnassessed)Toast.makeText(this,R.string.voice_v4_page_unassessed,Toast.LENGTH_SHORT).show();
            return;
        }
        if(readingVoice!=null&&readingVoice.busy()&&!BuildConfig.PHONETIC_ENABLED){pauseReadingForBilan(null,VoiceCorrectionLevel.nativeDashboard());return;}
        if(readingVoice!=null&&readingVoice.busy()){finishReadingQuickVoice(true);return;}
        openReadingQuickReview(null,VoiceCorrectionLevel.nativeDashboard());
    }
    private void pauseReadingForBilan(String id){pauseReadingForBilan(id,false);}
    private void pauseReadingForBilan(String id,boolean index){pauseReadingForBilan(id,index,null);}
    private void pauseReadingForBilan(String id,boolean index,org.json.JSONArray choices){
        if(readingVoice==null||!readingVoice.busy()) {openReadingQuickReview(id,index);return;}
        if(!readingVoice.pauseForReview(()->{
            if(!readingResumed||isFinishing()||isDestroyed())return;
            readingVoiceStatus.setText(R.string.voice_state_paused);
            Ui.setButtonIcon(readingMic,R.drawable.ic_ui_voice_mic);
            Ui.setIconDescription(readingMic,getString(R.string.voice_resume));
            try{readingPreview=readingVoice.interimReports();}catch(Exception invalid){android.util.Log.w("HaafidhVoice","Drained interim report unavailable",invalid);}
            refreshReadingVoiceReport();showControls();openReadingQuickReview(id,index);
            if(choices!=null&&readingQuickReview!=null&&readingQuickReview.open())readingQuickReview.onVoiceRailTap(choices);
        }))readingVoiceError();
    }
    private void finishReadingQuickVoice(boolean review){
        if(readingVoice==null||!readingVoice.busy())return;
        if(nativeReadingPageReview()){finalizeReadingPage(false);return;}
        readingStopForReview=review||!BuildConfig.PHONETIC_ENABLED;
        readingVoiceStatus.setText(R.string.voice_state_finishing);stopReadingVoice();
    }
    private void openReadingQuickReview(String id){openReadingQuickReview(id,false);}
    private void openReadingQuickReview(String id,boolean index){
        if(index&&readingQuickReview!=null&&readingQuickReview.open()){readingQuickReview.openIndex();return;}
        if(VoiceCorrectionLevel.nativeDashboard()&&!freeActiveMask)return;
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!freeActiveMask)return;
        try{
            String session=currentReadingReportSession();
            if(readingQuickReview==null)readingQuickReview=new VoiceQuickReview(this,()->{
                refreshReadingVoiceReport();
                updateContextualActions();
                scheduleAutoHide();
            },()->readingVoice!=null&&readingVoice.busy());
            readingQuickReview.setActivePageReview(nativeReadingPageReview(),this::onPageSwipe);
            readingQuickReview.setActivePageUnassessed(readingPageUnassessed);
            updateReadingVoiceDisplay();
            if(nativeReviewRestore!=null){
                if(java.util.Objects.equals(currentReadingReportSession(),nativeReviewRestore.getString("nativeReviewSession")))
                    readingQuickReview.restorePosition(nativeReviewRestore);
                nativeReviewRestore=null;
            }
            boolean side=VoiceQuickReview.sidePanel(this);
            List<RecitationJournal.Event> reports=readingFeedbackReports(session);
            boolean shown=VoiceCorrectionLevel.nativeDashboard()
                ?readingQuickReview.showContextual(reports,page,id,readingPreview,session,
                    side?sideTafsir:bottomCorrection,mushaf,readingMic,side)
                :readingQuickReview.show(reports,page,id,readingPreview,session);
            if(shown&&VoiceCorrectionLevel.nativeDashboard())showControls();
            if(shown&&index)readingQuickReview.openIndex();
            if(!shown){
                if(VoiceCorrectionLevel.nativeDashboard()){readingVoiceError();return;}
                if(readingVoice!=null&&readingVoice.paused())new AlertDialog.Builder(this).setTitle(R.string.voice_report)
                    .setMessage(R.string.voice_interim_empty).setPositiveButton(android.R.string.ok,null).show();
                else readingVoiceReview.show(readingReports(session),session);
            }
        }catch(RuntimeException invalid){readingVoiceError();}
    }
    private void refreshReadingQuickMarkers(){
        if(mushaf==null||mapPreview||tilawaCorrection!=null||voiceInspectionWord!=null||BuildConfig.PHONETIC_ENABLED||!freeActiveMask)return;
        if(VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null&&readingQuickReview.open()){
            readingQuickReview.contextualPageShown(page);return;
        }
        try{
            List<RecitationJournal.Event> markers=VoiceQuickReview.combined(this,
                VoiceQuickReview.pending(this,readingFeedbackReports(currentReadingReportSession())),readingPreview);
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&readingAttemptInProgress())
                markers.removeIf(e->VoiceCorrectionLevel.neutral(e)||VoiceQuickReview.deferred(this,e));
            VoiceQuickReview.markers(mushaf,page,markers,null,VoiceCorrectionLevel.nativeDashboard(),Collections.emptyMap());
        }catch(RuntimeException invalid){
            android.util.Log.w("HaafidhVoice","Reading marker refresh failed");
        }
    }
    @Override public void onVoiceRailTap(org.json.JSONArray ids){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER||!(freeActiveMask&&readingVoiceReview!=null&&!BuildConfig.PHONETIC_ENABLED))return;
        if(readingQuickReview==null||!readingQuickReview.open()){
            if(readingVoice!=null&&readingVoice.busy()){pauseReadingForBilan(null,false,ids);return;}
            openReadingQuickReview(null);
        }
        if(readingQuickReview!=null&&readingQuickReview.open())readingQuickReview.onVoiceRailTap(ids);
    }
    @Override public void onVoiceMarkerTap(String id){
        if(VoiceCorrectionLevel.nativeDashboard()&&!freeActiveMask)return;
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!freeActiveMask)return;
        if(readingVoiceReview==null||BuildConfig.PHONETIC_ENABLED)return;
        if(VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null&&readingQuickReview.open()){
            readingQuickReview.onVoiceMarkerTap(id);return;
        }
        if(readingVoice!=null&&readingVoice.busy()){
            for(RecitationJournal.Event e:VoiceQuickReview.combined(this,VoiceQuickReview.pending(this,readingReports(currentReadingReportSession())),readingPreview))
                if(e.id.equals(id)&&e.word.page==page){pauseReadingForBilan(id);return;}
            return;
        }
        for(RecitationJournal.Event e:VoiceQuickReview.pending(this,readingFeedbackReports(currentReadingReportSession())))
            if(e.id.equals(id)&&e.word.page==page){openReadingQuickReview(id);return;}
    }
    private void closeReadingAudio(){
        if(readingAudio!=null){readingAudio.close();readingAudio=null;}
        syncReadingAudioButton();
    }
    private void syncReadingAudioButton(){
        if(readingAudioButton==null)return;
        boolean show=readingAudioHost!=null&&readingAudioHost.getVisibility()==View.VISIBLE;
        if(readingAudioButton.isSelected()==show&&readingAudioButton.getContentDescription()!=null)return;
        readingAudioButton.setSelected(show);
        Ui.setIconDescription(readingAudioButton,getString(show?R.string.voice_review_husary_close:R.string.voice_review_husary_open));
    }
    private void toggleReadingAudio(){
        if(VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null)readingQuickReview.close();
        if(!readingResumed||geometry==null||mapPreview||isTafsirOpen())return;
        if(readingVoice!=null&&readingVoice.busy()){stopReadingVoice();return;}
        if(readingAudioHost.getVisibility()==View.VISIBLE){closeReadingAudio();return;}
        if(!new HifzAudioGate(this).installed()){
            Toast.makeText(this,R.string.session_feedback_install_audio,Toast.LENGTH_LONG).show();
            startActivity(new Intent(this,SettingsActivity.class));return;
        }
        try{
            closeReadingAudio();
            if(readingVoiceReview!=null)readingVoiceReview.closeAudio();
            List<VerseRef> verses=tilawaCorrection!=null&&tilawaCorrection.word.page==page
                ?Collections.singletonList(new VerseRef(tilawaCorrection.word.surah,tilawaCorrection.word.ayah))
                :geometry.versesOnLines(geometry.lineIdsOnPage(page));
            if(verses.isEmpty())return;
            readingAudio=new HifzAudioDialog(this,mushaf,verses);
            readingAudio.attachInline(readingAudioHost);
            syncReadingAudioButton();
            showControls();
        }catch(RuntimeException invalid){readingVoiceError();}
    }
    private void showReadingVoiceSuspended(){
        if(!readingResumed||readingVoice==null||!readingVoice.suspendedForLifecycle())return;
        readingVoiceStatus.setText(R.string.voice_state_paused);
        readingVoiceStatus.setVisibility(View.VISIBLE);
        if(readingMic!=null){
            Ui.setButtonIcon(readingMic,R.drawable.ic_ui_voice_mic);
            Ui.setIconDescription(readingMic,getString(R.string.voice_resume));
        }
        readingVoiceBoxes="";updateReadingVoiceDisplay();
    }
    private void toggleReadingVoice(){
        if(VoiceCorrectionLevel.nativeDashboard()&&!freeActiveMask)return;
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!freeActiveMask)return;
        if(VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null&&readingQuickReview.open()){
            if(readingVoice==null||!readingVoice.busy())return;
            readingQuickReview.close();
        }
        if(readingVoice!=null&&readingVoice.suspendedForLifecycle()){
            if(readingResumed){
                closeReadingAudio();readingVoice.requestLifecycleResume(()->{
                    if(!readingResumed||isFinishing()||isDestroyed())return;
                    readingVoiceStatus.setText(R.string.voice_preparing);
                    Ui.setButtonIcon(readingMic,BuildConfig.PHONETIC_ENABLED?R.drawable.ic_ui_stop:VoiceQuickReview.pauseIcon());
                    Ui.setIconDescription(readingMic,getString(BuildConfig.PHONETIC_ENABLED?R.string.voice_finish:R.string.voice_pause_action));
                });
            }
            return;
        }
        if(readingVoice!=null&&readingVoice.busy()){
            if(BuildConfig.PHONETIC_ENABLED){readingVoiceStatus.setText(R.string.voice_state_finishing);stopReadingVoice();}
            else if(readingVoice.paused()){
                readingVoice.resumeAfterReview();Ui.setButtonIcon(readingMic,VoiceQuickReview.pauseIcon());
                Ui.setIconDescription(readingMic,getString(R.string.voice_pause_action));readingVoiceStatus.setText(R.string.voice_preparing);
            }else readingVoice.pauseForReview(()->{
                if(!readingResumed)return;readingVoiceStatus.setText(R.string.voice_state_paused);
                Ui.setButtonIcon(readingMic,R.drawable.ic_ui_voice_mic);Ui.setIconDescription(readingMic,getString(R.string.voice_resume));
            });
            return;
        }
        if(!readingResumed||geometry==null||annotationEnabled||isTafsirOpen()
                ||mapPreview||voiceInspectionWord!=null||tilawaCorrection!=null){readingVoiceError();return;}
        try{
            final int folio=page;
            List<VerseRef> route=(freeActiveMask||VoiceCorrectionLevel.nativeDashboard())&&!BuildConfig.PHONETIC_ENABLED
                ?ActiveVoicePassage.readingRoute(geometry,folio)
                :ActiveVoicePassage.completeVerses(geometry,geometry.lineIdsOnPage(folio));
            if(route.isEmpty()){readingVoiceError();return;}
            final String recoverySession=currentReadingReportSession();
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&!VoiceQuickReview.blockingPending(this,readingReports(recoverySession)).isEmpty()){
                openReadingQuickReview(null);
                return;
            }
            List<Integer> starts=new ArrayList<>();
            List<String> labels=new ArrayList<>();
            int recovered=recoverySession==null?-1:new VoiceTakeStore(this).recoveryIndex(recoverySession,folio,route,
                WordGeometryRepository.shared(this));
            if(recovered>=0){
                starts.add(recovered);
                labels.add(getString(R.string.voice_resume_verse,readingStartLabel(route.get(recovered))));
            }
            for(int i=0;i<route.size();){
                if(nativeReadingPageReview()&&geometry.pageForVerse(route.get(i))!=folio)break;
                VoiceSegmentPlan segment=nativeReadingPageReview()
                    ?VoiceSegmentPlan.atPage(route,i,folio,geometry::pageForVerse)
                    :VoiceSegmentPlan.at(route,i);
                starts.add(i);
                labels.add(readingStartLabel(route.get(i))+" · "+route.get(segment.last));
                // A folio review can continue across surahs, but the learner may
                // also start at the next surah on this same page.
                if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&nativeReadingPageReview()){
                    for(int next=i+1;next<=segment.last;next++){
                        if(route.get(next).getSurah()==route.get(next-1).getSurah())continue;
                        starts.add(next);
                        labels.add(readingStartLabel(route.get(next))+" · "+route.get(segment.last));
                    }
                }
                i=segment.last+1;
            }
            // Single eligible passage needs no redundant selection. Multiple surahs still require a choice.
            if(starts.size()==1){startReadingVoice(route,starts.get(0),folio,false);return;}
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(R.string.voice_select_passage)
                .setItems(labels.toArray(new String[0]),(d,index)->{
                    if(page==folio&&readingResumed&&!annotationEnabled&&!isTafsirOpen()
                            &&java.util.Objects.equals(recoverySession,currentReadingReportSession()))
                        startReadingVoice(route,starts.get(index),folio,recovered>=0&&index==0);
                }).setNegativeButton(R.string.voice_cancel,null).create();
            if(BuildConfig.CARRYOVER_PCM_FIXTURE){
                fixtureReadingStartDialog=dialog;
                dialog.setOnDismissListener(d->{if(fixtureReadingStartDialog==dialog)fixtureReadingStartDialog=null;});
            }
            dialog.show();
        }catch(RuntimeException invalid){readingVoiceError();}
    }
    private String readingStartLabel(VerseRef verse){
        return verse+" "+QuranSurahNames.name(verse.getSurah());
    }
    private org.json.JSONArray readingMaskCues(int folio){
        return ayahThemesCues==null?new org.json.JSONArray():ayahThemesCues.forPage(folio);
    }
    private org.json.JSONArray readingLandmarks(){
        return WordGeometryRepository.shared(this).pageLandmarkBoxes(page);
    }
    private void startReadingVoice(List<VerseRef> route,int index,int folio,boolean recover){
        if(VoiceCorrectionLevel.nativeDashboard()&&!freeActiveMask)return;
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!freeActiveMask)return;
        try{
            if(readingVoice!=null&&readingVoice.busy())return;
            ActiveVoicePassage passage=nativeReadingPageReview()
                ?ActiveVoicePassage.createPageAt(geometry,WordGeometryRepository.shared(this),route,index,folio)
                :ActiveVoicePassage.createAt(geometry,WordGeometryRepository.shared(this),route,index);
            java.util.Set<RecitationJournal.Word> visible=new java.util.HashSet<>();
            if(!freeActiveMask||!freeActiveMaskPageReady)visible.addAll(passage.scope.wordsOnPage(folio));
            else{
                java.util.Set<String> holes=new java.util.HashSet<>();
                // Use the same optional cue policy as the masked folio renderer.
                org.json.JSONArray base=readingLandmarks(),cues=readingMaskCues(folio);
                for(int i=0;i<base.length();i++)holes.add(base.getJSONArray(i).toString());
                for(int i=0;i<cues.length();i++){
                    org.json.JSONArray boxes=cues.getJSONObject(i).getJSONArray("boxes");
                    for(int j=0;j<boxes.length();j++)holes.add(boxes.getJSONArray(j).toString());
                }
                for(WordGeometryRepository.WordBox box:WordGeometryRepository.shared(this).wordsForPage(folio))
                    if(holes.contains(box.boxJson().toString()))
                        visible.add(new RecitationJournal.Word(folio,box.surah,box.ayah,box.word));
                visible.retainAll(passage.scope.words());
            }
            closeReadingAudio();
            if(readingVoiceReview!=null)readingVoiceReview.closeAudio();
            ensureReadingVoiceController();
            readingVoicePage=folio;
            if(nativeReadingPageReview()&&!recover&&(!BuildConfig.TAJWEEDFORMER_CARRYOVER||readingVoiceSession==null)){
                // A new folio starts with its own exercise identifier.
                readingVoiceSession=readingSession(folio)+"|"+java.util.UUID.randomUUID();
                readingPreview=Collections.emptyList();
            }else if(readingVoiceSession==null)readingVoiceSession=readingSession(folio);
            if(nativeReadingPageReview()){
                readingPageUnassessed=true; // No evaluated result until final evidence is committed.
                readingRequestedPageEnd=false;
                saveReadingReview();
            }
            readingVoiceBoxes="";
            // Clear prior display holes before the recorder's first asynchronous frame.
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&freeActiveMask)
                mushaf.setVoiceWordBoxes(folio,new org.json.JSONArray());
            refreshReadingVoiceReport();showControls();
            Toast.makeText(this,R.string.voice_preparing,Toast.LENGTH_SHORT).show();
            VoicePauseCheckpoint saved=recover?new VoiceTakeStore(this).recoveryCheckpoint(readingVoiceSession,folio,route,WordGeometryRepository.shared(this)):null;
            if(recover&&(saved==null||saved.resumeIndex(route,folio)!=index)){readingVoiceError("RECOVERY_CHANGED");return;}
            readingVoice.start(passage,visible,readingVoiceSession,"READING",saved==null?null:saved.beforeResume(route,index));
        }catch(Exception invalid){
            android.util.Log.e("HaafidhVoice","Reading passage initialization failed",invalid);
            readingVoiceError("PASSAGE_START");
        }
    }
    private void ensureReadingVoiceController(){
            if(readingVoice==null)readingVoice=new ActiveVoiceController(this,mushafContainer,new ActiveVoiceController.Host(){
                @Override public void lifecyclePaused(){showReadingVoiceSuspended();}
                @Override public void captureStarted(){
                    readingVoiceStatus.setText(R.string.voice_live_status);
                    readingVoiceStatus.setVisibility(View.VISIBLE);
                    if(readingMic!=null)Ui.setIconDescription(readingMic,getString(BuildConfig.PHONETIC_ENABLED?R.string.voice_finish:R.string.voice_pause_action));
                    refreshReadingVoiceReport();showControls();
                    // No obsolete "tap to finish" toast over the recitation.
                }
                @Override public void recordingChanged(boolean recording){
                    readingVoiceStatus.setText(recording?R.string.voice_preparing:R.string.voice_microphone);
                    readingVoiceStatus.setVisibility(recording?View.VISIBLE:View.GONE);
                    if(readingMic!=null){
                        readingMic.setSelected(recording);
                        Ui.setButtonIcon(readingMic,recording?(BuildConfig.PHONETIC_ENABLED?R.drawable.ic_ui_stop:VoiceQuickReview.pauseIcon()):R.drawable.ic_ui_voice_mic);
                        Ui.setIconDescription(readingMic,getString(recording?(BuildConfig.PHONETIC_ENABLED?R.string.voice_finish:R.string.voice_pause_action):R.string.voice_microphone));
                    }
                    if(readingResumed&&!isFinishing()&&!isDestroyed()){
                        updateReadingVoiceDisplay();refreshReadingVoiceReport();showControls();
                    }
                }
                @Override public void previewChanged(List<RecitationJournal.Event> reports){readingPreview=reports;if(readingResumed)refreshReadingVoiceReport();}
                @Override public void displayChanged(int next){updateReadingVoiceDisplay();followReadingVoicePage();}
                @Override public void nativePageBoundary(){
                    if(!nativeReadingPageReview())return;
                    final int folio=page;
                    mushaf.post(()->{
                        if((readingResumed||BuildConfig.TAJWEEDFORMER_CARRYOVER)
                                &&!isFinishing()&&!isDestroyed()&&page==folio
                                &&readingVoicePage==folio&&readingVoice!=null&&readingVoice.tracking())
                            finalizeReadingPage(true);
                    });
                }
                @Override public void reportAvailable(List<RecitationJournal.Event> reports){
                    boolean pageFinalized=readingPageFinalizing;readingPageFinalizing=false;
                    if(nativeReadingPageReview())
                        readingPageUnassessed=!readingVoice.nativeMatched()
                            ||!(BuildConfig.TAJWEEDFORMER_CARRYOVER?readingVoice.nativePageTailObserved()
                                :pageFinalized&&readingRequestedPageEnd||readingVoice.nativeRangeComplete());
                    saveReadingReview();
                    updateReadingVoiceDisplay();
                    refreshReadingVoiceReport();boolean review=readingStopForReview||pageFinalized;readingStopForReview=false;
                    final String preferred=readingPreferredId;readingPreferredId=null;
                    if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&pageFinalized&&!readingResumed)
                        readingDeferredReviewFolio=readingVoicePage;
                    if((review||nativeReadingPageReview())&&(VoiceCorrectionLevel.nativeDashboard()||!reports.isEmpty()))mushaf.post(()->{
                        if(readingResumed&&!isFinishing()&&!isDestroyed()&&readingVoicePage==page&&!readingVoice.busy()
                                &&(VoiceCorrectionLevel.nativeDashboard()||!VoiceQuickReview.pending(StudyReaderActivity.this,reports).isEmpty()))openReadingQuickReview(preferred);
                    });
                }
                @Override public void evaluationUnavailable(){
                    readingPageFinalizing=false;readingStopForReview=false;readingPreferredId=null;
                    readingPageUnassessed=true;
                    saveReadingReview();
                    if(readingResumed&&page==readingVoicePage&&!isFinishing()&&!isDestroyed()){
                        readingVoiceStatus.setText(R.string.voice_v4_page_unassessed);
                        readingVoiceStatus.setVisibility(View.VISIBLE);
                    }
                    refreshReadingVoiceReport();showControls();
                }
                @Override public void failure(){
                    readingPageFinalizing=false;readingStopForReview=false;
                    if(nativeReadingPageReview())readingPageUnassessed=true;
                    saveReadingReview();
                    refreshReadingVoiceReport();readingVoiceError(readingVoice.failureCode());
                }
            });
    }
    private void followReadingVoicePage(){
        if(nativeReadingPageReview())return; // manual page turn after final review only
        if((!freeActiveMask&&!VoiceCorrectionLevel.nativeDashboard())||!readingResumed||readingVoice==null||!readingVoice.tracking()
                ||readingVoicePage!=page||!mushaf.isPaintedFolio(page)||readingVoice.lastReachedPage()<=page)return;
        readingAutoFollow=true;
        try{setPage(page+1);}finally{readingAutoFollow=false;}
    }
    private boolean readingAttemptInProgress(){
        return readingPageUnassessed||readingVoice!=null&&readingVoice.busy();
    }
    private void updateReadingVoiceDisplay(){
        if(!readingResumed||isFinishing()||isDestroyed()||mushaf==null||readingVoicePage!=page)return;
        if(!freeActiveMask||!freeActiveMaskPageReady||!mushaf.isPaintedFolio(page))return;
        try{
            org.json.JSONArray boxes=readingVoice==null?new org.json.JSONArray():readingVoice.visibleBoxes(page);
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&readingVoiceSession!=null
                    &&!readingAttemptInProgress()){
                java.util.Set<RecitationJournal.Word> verification=new java.util.HashSet<>();
                for(RecitationJournal.Event entry:readingReports(readingVoiceSession))
                    if(entry.word.page==page&&VoiceCorrectionLevel.neutral(entry))verification.add(entry.word);
                if(!verification.isEmpty())for(WordGeometryRepository.WordBox box:WordGeometryRepository.shared(this).wordsForPage(page))
                    if(verification.contains(new RecitationJournal.Word(page,box.surah,box.ayah,box.word)))boxes.put(box.boxJson());
            }
            String encoded=boxes.toString();
            if(!encoded.equals(readingVoiceBoxes)){readingVoiceBoxes=encoded;mushaf.setVoiceWordBoxes(page,boxes);}
        }catch(Exception invalid){readingVoiceError();}
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(code,permissions,grants);
        if(code==OfflineTilawa.PERMISSION&&readingVoice!=null&&(!VoiceCorrectionLevel.nativeDashboard()||freeActiveMask)){
            readingVoice.permissionResult(grants);
            if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)
                Toast.makeText(this,R.string.voice_permission_retry,Toast.LENGTH_SHORT).show();
        }
    }

    /** With the Tafsir open, tapping another verse selects it and refreshes the same panel in
     *  place (no close/reopen, same A−/A+ size and edition from the reading prefs). */
    @Override public void onVerseTap(VerseRef verse) {
        boolean tafsirWasOpen = isTafsirOpen();
        closeSemanticTitle();
        if(mapUnitPreview){
            int s=getIntent().getIntExtra("map114Surah",0);
            int first=getIntent().getIntExtra("map114FocusStart",0);
            int last=getIntent().getIntExtra("map114FocusEnd",0);
            if(verse.getSurah()!=s||verse.getAyah()<first||verse.getAyah()>last)return;
        }
        if(mapUnitPreview){
            for(int k=0;k<atlasPassages.size();k++){
                MawdudiPassageIndex.Passage candidate=atlasPassages.get(k);
                if(candidate.surah==verse.getSurah()&&candidate.contains(verse.getAyah())){
                    atlasPassagePosition=k;if(!freeActiveMask)showMap114Focus();updateAtlasCueFooter();
                    updateAtlasPassageButtons();break;
                }
            }
        }
        selected = verse;
        updateDiscriminantButton();

        if(!mapUnitPreview&&!freeActiveMask)mushaf.setSelection(Collections.singletonList(verse), Collections.emptyList());
        refreshOpenTafsir(verse);
        if (tafsirWasOpen && !largeScreen) hideControls(); else showControls();
    }

    /** A gutter link is always checked against the exact current verse/page.
     * No hint may open during the free active mask. */
    @Override public void onAtlasDiscriminantTap(VerseRef verse) {
        if(verse==null||freeActiveMask||
            AtlasDiscriminantCases.indexFor(verse.getSurah(),verse.getAyah())<0)return;
        try {
            if(!AtlasDiscriminantCases.versesOnPage(page).contains(verse))return;
        }catch(RuntimeException missingQcf){return;}
        contextualDiscriminantVerse=verse;
        openSelectedDiscriminant();
    }

    /** Correspondences use the same contextual entry policy as Similitudes. */
    @Override public void onCorrespondenceTap(VerseRef verse) {
        if(verse==null||freeActiveMask)return;
        if(correspondenceLaunching||correspondenceSelector!=null)return;
        try {
            GeometryRepository original=GeometryRepository.get(this);
            if(!CorrespondenceCases.versesOnPage(page,original).contains(verse))return;
            correspondenceSelector=CorrespondenceComparisonActivity.chooseCase(
                this,CorrespondenceCases.forVerse(verse),entry->{
                if(correspondenceLaunching||freeActiveMask
                    ||!CorrespondenceCases.versesOnPage(page,original).contains(verse))return false;
                correspondenceLaunching=true;
                startActivity(new Intent(this,CorrespondenceComparisonActivity.class)
                    .putExtra(CorrespondenceComparisonActivity.EXTRA_SURAH,verse.getSurah())
                    .putExtra(CorrespondenceComparisonActivity.EXTRA_AYAH,verse.getAyah())
                    .putExtra(CorrespondenceComparisonActivity.EXTRA_ID,entry.id)
                    .putExtra(CorrespondenceComparisonActivity.EXTRA_ORIGIN,"Lecture"));
                return true;
            },opened->correspondenceSelector=null);
        } catch(RuntimeException unavailable) { /* No QCF means no inferred correspondence. */ }
    }

    @Override public void onPageSwipe(int delta) { go(delta); }
    @Override public void onSurfaceTap() {
        if (isTafsirOpen()) return;
        if (controlsVisible) hideControls(); else showControls();
    }
    @Override public void onSemanticCueTap(String passageId) {
        if((!semanticCuesEnabled&&!freeActiveMask)||ayahThemesCues==null){closeSemanticTitle();return;}
        // A title is shown only for a real first-word anchor on this QCF page.
        String label=ayahThemesCues.titleForVisibleStart(page,passageId);
        if(label==null){closeSemanticTitle();return;}
        showControls();
        if(mapUnitPreview){
            updateAtlasCueFooter();
            return;
        }
        semanticTitleDialog=SemanticTitlePopup.showEnglish(this,label,semanticTitleDialog);
        SemanticTitlePopup.positionAboveIcons(this,semanticTitleDialog,readerActions);
        readerActions.post(() ->
            SemanticTitlePopup.positionAboveIcons(this,semanticTitleDialog,readerActions));
    }

    /** A visible caption is valid only for the current, titled word cue and current page. */
    private void closeSemanticTitle() {
        if (semanticTitleDialog != null && semanticTitleDialog.isShowing())
            semanticTitleDialog.dismiss();
        semanticTitleDialog = null;
    }

    /** Lecture-only Ayah Themes visual cues, never Hifz mask/cursor changes. */
    private void toggleAnnotationMode() {
        if(readingVoice!=null&&readingVoice.busy()){stopReadingVoice();return;}
        annotationEnabled = !annotationEnabled;
        annotationOverlay.setDrawingEnabled(annotationEnabled);
        annotationButton.setSelected(annotationEnabled);
        Ui.setIconDescription(annotationButton,
            annotationEnabled ? getString(R.string.reading_pen_disable) : getString(R.string.reading_pen_enable));
        updateContextualActions();
    }

    private void toggleSemanticCues() {
        if(ayahThemesCues==null)return;
        semanticCuesEnabled=!semanticCuesEnabled;
        if(!semanticCuesEnabled)closeSemanticTitle();
        if(!mapPreview)getSharedPreferences("hifz_study",MODE_PRIVATE).edit()
            .putBoolean("ayah_themes_start_markers_visible",semanticCuesEnabled).apply();
        updateSemanticButton();
        applySemanticCues();
        updateAtlasCueFooter();
        showControls();
    }

    private void updateSemanticButton() {
        if (semanticButton == null) return;
        semanticButton.setSelected(semanticCuesEnabled);
        String description=semanticCuesEnabled?getString(R.string.reading_anchors_hide)
            :getString(R.string.reading_anchors_show);
        Ui.setIconDescription(semanticButton,description);
        if(freeActiveMaskButton!=null&&!mapPreview&&ayahThemesCues!=null)
            androidx.core.view.ViewCompat.replaceAccessibilityAction(freeActiveMaskButton,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                description,(view,args)->view.performLongClick());
        int icon=R.drawable.ic_ui_semantic_anchor;
        if (icon != 0) Ui.setButtonIcon(semanticButton, icon);
    }

    private void applySemanticCues() {
        if (mushaf == null) return;
        if(freeActiveMask){applyFreeActiveMask();return;}
        if(!semanticCuesEnabled||ayahThemesCues==null){
            mushaf.clearSemanticCues();
            return;
        }
        if(mapUnitPreview){
            org.json.JSONArray all=ayahThemesCues.forUnitPage(page,
                getIntent().getIntExtra("map114Surah",0),
                getIntent().getIntExtra("map114FocusStart",0),
                getIntent().getIntExtra("map114FocusEnd",0));
            org.json.JSONArray active=new org.json.JSONArray();
            if(atlasPassagePosition>=0&&atlasPassagePosition<atlasPassages.size()){
                String activeId=atlasPassages.get(atlasPassagePosition).id;
                for(int i=0;i<all.length();i++){
                    org.json.JSONObject cue=all.optJSONObject(i);
                    if(cue!=null&&activeId.equals(cue.optString("id")))active.put(cue);
                }
            }
            mushaf.setSemanticCues(active,false,true);
        }
        else mushaf.setSemanticCues(ayahThemesCues.forPage(page),false,true);
    }

    /** The eraser operates on actual QCF lines, not on empty Lecture selections.
     * Booting with all physical lines also supplies page word boxes for full-glyph coverage.
     * Neither a study session nor Hifz persistence is touched.
     */
    private void showFreeActiveMaskPage() {
        java.util.List<String> pageLines=java.util.Collections.emptyList();
        try {
            pageLines=GeometryRepository.get(this).lineIdsOnPage(page);
        } catch(RuntimeException geometryUnavailable) {
            // Keep a readable page when precise line geometry is unavailable.
        }
        // Prepare the mask BEFORE loading the folio; the first WebView paint
        // must already contain the exact white eraser and protected word holes.
        // Loading with mask=0 then calling setMask(100) showed the full Quran
        // briefly on BOOX, leaving permanent E-Ink ghosting until GC.
        freeActiveMaskPageReady=false;
        org.json.JSONArray landmarks=new org.json.JSONArray();
        org.json.JSONArray anchors=new org.json.JSONArray();
        try {
            if(!pageLines.isEmpty()) {
                landmarks=WordGeometryRepository.shared(this).pageLandmarkBoxes(page);
                anchors=readingMaskCues(page);
                if(landmarks.length()==6) {
                    freeActiveMaskPageReady=true;
                    for(int i=0;i<anchors.length();i++) {
                        org.json.JSONObject cue=anchors.getJSONObject(i);
                        if(cue.getInt("anchorWordCount")!=1
                            || cue.getJSONArray("boxes").length()!=1
                            || cue.getString("id").isEmpty()){
                            freeActiveMaskPageReady=false;break;
                        }
                    }
                }
            }
        } catch(Exception missingExactGeometry) { freeActiveMaskPageReady=false; }
        // One atomic native boot: never redraw the old page with successive
        // geometry, anchor and mask setters before the masked folio is ready.
        mushaf.showFreeActivePreparedPage(page,pageLines,landmarks,anchors,
            freeActiveMaskPageReady);
        updateFreeActiveMaskButton();
    }

    /** Read-only reproduction of the *existing* Révision active word-hole mask.
     * No session is created, no counters/cursors are advanced and no prefs are changed.
     * All masking is disabled if any authentic word anchor is unverifiable.
     */
    private void applyFreeActiveMask() {
        // The initial WebView document is already masked. Do not mutate it in
        // three successive JS redraws (which each trigger a BOOX refresh).
        if(freeActiveMaskPageReady) { updateFreeActiveMaskButton(); return; }
        freeActiveMaskPageReady=false;
        org.json.JSONArray landmarks=new org.json.JSONArray();
        org.json.JSONArray anchors=new org.json.JSONArray();
        try {
            {
                landmarks=WordGeometryRepository.shared(this).pageLandmarkBoxes(page);
                anchors=readingMaskCues(page);
                // Do not report a ready mask if WebView cannot mask any physical QCF line.
                if(!GeometryRepository.get(this).lineIdsOnPage(page).isEmpty() && landmarks.length()==6) {
                    freeActiveMaskPageReady=true;
                    for(int i=0;i<anchors.length();i++) {
                        org.json.JSONObject cue=anchors.getJSONObject(i);
                        if(cue.getInt("anchorWordCount")!=1
                           ||cue.getJSONArray("boxes").length()!=1
                           ||cue.getString("id").isEmpty()) {
                            freeActiveMaskPageReady=false;break;
                        }
                    }
                }
            }
        } catch(Exception unavailable) {
            freeActiveMaskPageReady=false;
        }
        mushaf.setMaskFollowsSelection(false);
        mushaf.setLandmarkLines(null,null);
        if(freeActiveMaskPageReady) {
            mushaf.setPageLandmarkBoxes(landmarks);
            mushaf.setSemanticCues(anchors,true,false);
            mushaf.setMask(100);
        } else {
            // Identical fail-open rule to scheduled Révision active: do not cover
            // the Quran when source-first-word geometry is incomplete.
            mushaf.setMask(0);
            mushaf.clearPageLandmarkBoxes();
            mushaf.clearSemanticCues();
        }
        updateFreeActiveMaskButton();
    }

    private void toggleFreeActiveMask() {
        if(VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null)readingQuickReview.close();
        if(readingVoice!=null&&readingVoice.busy()){stopReadingVoice();return;}
        freeActiveMask=!freeActiveMask;
        if(VoiceCorrectionLevel.nativeDashboard()&&!freeActiveMask){
            readingVoiceSession=null;readingPageUnassessed=false;readingRestartOnPaint=false;
            readingPreview=Collections.emptyList();readingVoicePage=-1;
        }
        if(freeActiveMask){
            closeTafsirPanels();
            restoreReadingReview();
        }
        // Remove relation links before showing the first masked frame.
        if(freeActiveMask)AtlasDiscriminantMarkers.show(mushaf,page,null,true);
        freeActiveMaskPageReady=false;
        closeSemanticTitle();
        mushaf.clearReveal();
        // Never send an unmask command when ACTIVATING the free mask.
        // It used to expose the page before the asynchronous mask callback.
        if(!freeActiveMask) {
            mushaf.setMask(0);
            mushaf.clearPageLandmarkBoxes();
            mushaf.clearSemanticCues();
        }
        if(!freeActiveMask)mushaf.setMaskFollowsSelection(true);
        applyReadingMaskEntropy();
        updateFreeActiveMaskButton();
        updateDiscriminantButton();
        // Repaint the same original QCF folio without Atlas focus overlays.
        // On-page-shown installs exact holes *before* enabling the 100% mask.
        if(freeActiveMask)showFreeActiveMaskPage();
        else if(!showMap114Focus())
            mushaf.show(page,Collections.emptyList(),Collections.emptyList(),0);
        showControls();
    }

    private void applyReadingMaskEntropy() {
        SharedPreferences reader = getSharedPreferences("hifz_study", MODE_PRIVATE);
        String key = freeActiveMask ? "activeMaskEntropy" : "defaultMaskEntropy";
        String entropy = reader.getString(key, "");
        if (entropy.isEmpty()) {
            entropy = hifzPrefs.existingMaskEntropy(freeActiveMask ? HifzSessionActivity.MURAJAAH_ACTIVE : "reader_default");
            if (entropy == null || entropy.isEmpty()) entropy = java.util.UUID.randomUUID().toString();
            reader.edit().putString(key, entropy).apply();
        }
        mushaf.setMaskEntropy(entropy);
    }

    private void updateFreeActiveMaskButton() {
        if(freeActiveMaskButton==null)return;
        freeActiveMaskButton.setSelected(freeActiveMask);
        Ui.setIconDescription(freeActiveMaskButton,freeActiveMask
            ?(freeActiveMaskPageReady
                ?getString(R.string.reading_mask_disable)
                :getString(R.string.reading_mask_disable_no_anchors))
            :getString(R.string.reading_mask_enable));
    }

    private void selectAtlasPassageOnPage(int nextPage){
        if(!mapUnitPreview||atlasPassages.isEmpty())return;
        int s=getIntent().getIntExtra("map114Surah",0);
        int first=getIntent().getIntExtra("map114FocusStart",0);
        int last=getIntent().getIntExtra("map114FocusEnd",0);
        try{
            GeometryRepository qcf=geometry!=null?geometry:GeometryRepository.get(this);
            if(atlasPassagePosition>=0&&atlasPassagePosition<atlasPassages.size()){
                MawdudiPassageIndex.Passage active=atlasPassages.get(atlasPassagePosition);
                int lo=Math.max(first,active.firstAyah),hi=Math.min(last,active.lastAyah);
                if(nextPage>=qcf.pageForVerse(new VerseRef(s,lo))
                    &&nextPage<=MawdudiMapModel.lastPageForVerse(new VerseRef(s,hi),qcf))return;
            }
            for(VerseRef verse:qcf.versesOnLines(qcf.lineIdsOnPage(nextPage))){
                if(verse.getSurah()!=s||verse.getAyah()<first||verse.getAyah()>last)continue;
                for(int k=0;k<atlasPassages.size();k++)
                    if(atlasPassages.get(k).contains(verse.getAyah())) {
                        atlasPassagePosition=k;updateAtlasPassageButtons();return;
                    }
            }
        }catch(RuntimeException noGeometry){/* Preserve focus if QCF geometry is unavailable. */}
    }

    private void updateAtlasPassageButtons(){
        if(atlasPassageUp==null||atlasPassageDown==null)return;
        boolean previous=atlasPassagePosition>0;
        boolean following=atlasPassagePosition>=0&&atlasPassagePosition<atlasPassages.size()-1;
        atlasPassageUp.setEnabled(previous);atlasPassageUp.setAlpha(previous?1f:0.32f);
        atlasPassageDown.setEnabled(following);atlasPassageDown.setAlpha(following?1f:0.32f);
    }

    private void moveAtlasPassage(int direction){
        if(!mapUnitPreview||atlasPassages.isEmpty()||(direction!=1&&direction!=-1))return;
        if(atlasPassagePosition<0)selectAtlasPassageOnPage(page);
        int next=atlasPassagePosition+direction;
        if(next<0||next>=atlasPassages.size())return;
        atlasPassagePosition=next;
        MawdudiPassageIndex.Passage active=atlasPassages.get(next);
        int first=Math.max(active.firstAyah,getIntent().getIntExtra("map114FocusStart",1));
        int target=GeometryRepository.get(this).pageForVerse(new VerseRef(active.surah,first));
        if(page!=target){keepAtlasPassageOnNextPage=true;setPage(target);}
        else{
            if(!showMap114Focus())mushaf.show(page,Collections.emptyList(),Collections.emptyList(),0);
            applySemanticCues();
            updateAtlasCueFooter();
        }
        updateAtlasPassageButtons();
    }

    private void showFullAtlasCue(){
        if(!mapUnitPreview||atlasPassagePosition<0||atlasPassagePosition>=atlasPassages.size())return;
        MawdudiPassageIndex.Passage active=atlasPassages.get(atlasPassagePosition);
        String label=ayahThemesCues==null?null:ayahThemesCues.titleForPassage(active.id);
        String caption=mapPreviewUnits==null
            ?AtlasTitleTranslations.sourceCaption(this,MawdudiMapScreen.cleanPassageCaption(label))
            :mapPreviewUnits.localizedPassageCaption(this,active.id,label);
        if(caption.isEmpty())return;
        semanticTitleDialog=SemanticTitlePopup.showEnglishFull(this,caption,semanticTitleDialog);
        SemanticTitlePopup.positionAboveIcons(this,semanticTitleDialog,readerActions);
    }

    private void updateAtlasCueFooter(){
        if(!mapUnitPreview||atlasCueFooter==null)return;
        if(ayahThemesCues==null)return;
        if(atlasPassagePosition<0||atlasPassagePosition>=atlasPassages.size())
            selectAtlasPassageOnPage(page);
        if(atlasPassagePosition<0||atlasPassagePosition>=atlasPassages.size()){
            atlasCueFooter.setText(R.string.reading_no_anchor);return;
        }
        MawdudiPassageIndex.Passage active=atlasPassages.get(atlasPassagePosition);
        String sourceTitle=ayahThemesCues.titleForPassage(active.id);
        String title=AtlasTitleTranslations.sourceCaption(this,MawdudiMapScreen.cleanPassageCaption(sourceTitle));
        String unitTitle="";
        if(mapPreviewUnits!=null){
            int first=getIntent().getIntExtra("map114FocusStart",active.firstAyah);
            MawdudiMapData.Macro unit=mapPreviewUnits.at(active.surah,first);
            unitTitle=mapPreviewUnits.localizedUnitCaption(this,unit.id);
            title=mapPreviewUnits.localizedContextCaption(this,active.id,unit.id,sourceTitle);
        }
        if(title==null||title.isEmpty()){
            atlasCueFooter.setText(R.string.reading_no_anchor);return;
        }
        SpannableStringBuilder caption=new SpannableStringBuilder();
        if(!unitTitle.isEmpty()){
            caption.append(unitTitle);
            caption.setSpan(new StyleSpan(Typeface.BOLD),0,caption.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            caption.setSpan(new AbsoluteSizeSpan(Math.round(16f*getResources().getDisplayMetrics().scaledDensity)),0,caption.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            caption.append("\n");
        }
        int passageStart=caption.length();
        caption.append(title);
        caption.setSpan(new StyleSpan(Typeface.ITALIC),passageStart,caption.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        atlasCueFooter.setText(caption);
    }
    private void showControls() {
        controlsVisible = true;
        readerActions.setVisibility(View.VISIBLE);
        readerActionStrip.setVisibility(View.VISIBLE);
        boolean shortConsultation = isTafsirOpen() && compactLandscapeConsultation();
        topControls.setVisibility(shortConsultation ? View.GONE : View.VISIBLE);
        pageRail.setVisibility(shortConsultation ? View.GONE : View.VISIBLE);
        boolean dedicated = shortConsultation && isDedicatedConsultation(readerPane.getHeight());
        mushafContainer.setVisibility(dedicated ? View.GONE : View.VISIBLE);
        if (atlasCueFooter != null) atlasCueFooter.setVisibility(shortConsultation ? View.GONE : View.VISIBLE);
        updateContextualActions();
        scheduleAutoHide();
    }

    private boolean isContextualVoiceReviewOpen(){
        return VoiceCorrectionLevel.nativeDashboard()&&readingQuickReview!=null&&readingQuickReview.open();
    }

    private void hideControls() {
        if (topControls == null || readerActions == null || pageRail == null) return;
        if (isTafsirOpen()||isContextualVoiceReviewOpen()||readingVoiceSession!=null||readingVoice!=null&&readingVoice.busy()) return;
        controlsVisible = false;
        topControls.setVisibility(View.GONE);
        readerActions.setVisibility(View.GONE);
        readerActionStrip.setVisibility(View.GONE);
        pageRail.setVisibility(View.GONE);
        updateContextualActions();
        if (mushaf != null) mushaf.removeCallbacks(autoHide);
    }

    private void scheduleAutoHide() {
        if (mushaf == null) return;
        mushaf.removeCallbacks(autoHide);
        if (isTafsirOpen() || isContextualVoiceReviewOpen() || readingVoiceSession!=null || readingVoice!=null&&readingVoice.busy() || (hifzPrefs != null && eink.isEink(this, hifzPrefs))) return;
        mushaf.postDelayed(autoHide, 3600L);
    }

    private void openConsultation(ReadingSource.Kind kind) {
        if(readingVoice!=null&&readingVoice.busy()){stopReadingVoice();return;}
        if (freeActiveMask) return;
        if (selected == null) {
            Toast.makeText(this, R.string.reading_select_verse, Toast.LENGTH_LONG).show();
            showControls();
            return;
        }
        consultationKind = kind;
        showConsultation(consultationVerse == null ? selected : consultationVerse);
    }

    private boolean isTafsirOpen() {
        // On wide screens the correction borrows the consultation host, not its semantics.
        if(isContextualVoiceReviewOpen())return false;
        return (largeScreen && sideTafsir != null && sideTafsir.getVisibility() == View.VISIBLE)
            || (!largeScreen && bottomTafsir != null && bottomTafsir.getVisibility() == View.VISIBLE);
    }

    private void refreshOpenTafsir(VerseRef verse) {
        if (verse != null && isTafsirOpen()) showConsultation(verse);
    }

    private void showConsultation(VerseRef requested) {
        if (freeActiveMask) return;
        int first = 1;
        int last = QuranCanon.INSTANCE.ayahCount(requested.getSurah());
        if (mapPreview) {
            first = getIntent().getIntExtra("map114FocusStart", requested.getAyah());
            last = getIntent().getIntExtra("map114FocusEnd", requested.getAyah());
            if (mapUnitPreview && atlasPassagePosition >= 0 && atlasPassagePosition < atlasPassages.size()) {
                MawdudiPassageIndex.Passage focus = atlasPassages.get(atlasPassagePosition);
                first = Math.max(first, focus.firstAyah);
                last = Math.min(last, focus.lastAyah);
            }
        }
        if (first < 1 || last < first || last > QuranCanon.INSTANCE.ayahCount(requested.getSurah())) return;
        VerseRef verse = new VerseRef(requested.getSurah(), MapJalalaynDialog.boundedAyah(first, last, requested.getAyah()));
        consultationVerse = verse;
        ViewGroup host = largeScreen ? sideTafsir : bottomTafsir;
        if (host == null) return;
        int request = ++consultationRequest;
        Runnable close = this::closeTafsirPanels;
        boolean translation = consultationKind == ReadingSource.Kind.TRANSLATION;
        LinearLayout panel = translation ? buildTranslationPanel(verse, first, last, request, close)
            : buildTafsirPanel(verse, first, last, request, close);
        if (compactLandscapeConsultation()) panel.setPadding(0, 0, 0, 0);
        host.removeAllViews();
        host.addView(panel, new ViewGroup.LayoutParams(-1, -1));
        if (bottomTafsir != null && readerPane.getHeight() > 0) {
            ViewGroup.LayoutParams size = bottomTafsir.getLayoutParams();
            size.height = consultationPanelHeight(readerPane.getHeight());
            bottomTafsir.setLayoutParams(size);
        }
        host.setVisibility(View.VISIBLE);
        tafsirButton.setSelected(!translation);
        translationButton.setSelected(translation);
        showControls();
        eink.local(host, hifzPrefs);
    }

    private void addVerseNavigation(LinearLayout row, VerseRef verse, int first, int last) {
        Button previous = Ui.readerActionButton(this, R.drawable.ic_ui_next, getString(R.string.reading_previous),
            v -> showConsultation(new VerseRef(verse.getSurah(), MapJalalaynDialog.stepAyah(first, last, verse.getAyah(), -1))));
        Button next = Ui.readerActionButton(this, R.drawable.ic_ui_previous, getString(R.string.reading_next),
            v -> showConsultation(new VerseRef(verse.getSurah(), MapJalalaynDialog.stepAyah(first, last, verse.getAyah(), 1))));
        previous.setEnabled(verse.getAyah() > first);
        next.setEnabled(verse.getAyah() < last);
        row.addView(next);
        row.addView(previous);
    }

    private boolean canRenderConsultation(int request) {
        return !freeActiveMask && !isFinishing() && !isDestroyed()
            && request == consultationRequest && isTafsirOpen();
    }

    private static VerseRef parseConsultationVerse(String value) {
        if (value == null || !value.matches("[0-9]{1,3}:[0-9]{1,3}")) return null;
        String[] key = value.split(":");
        try { return new VerseRef(Integer.parseInt(key[0]), Integer.parseInt(key[1])); }
        catch (IllegalArgumentException invalid) { return null; }
    }

    private void closeBottomTafsir() {
        if (bottomTafsir == null) return;
        bottomTafsir.removeAllViews();
        bottomTafsir.setVisibility(View.GONE);
        activeTafsirTarget = null;
        mushaf.clearReveal();
        eink.local(bottomTafsir, hifzPrefs);
        showControls();
    }

    private void closeTafsirPanels() {
        consultationRequest++;
        consultationVerse = null;
        activeTafsirTarget = null;
        if (tafsirButton != null) tafsirButton.setSelected(false);
        if (translationButton != null) translationButton.setSelected(false);
        closeSideTafsir();
        if (bottomTafsir != null && bottomTafsir.getVisibility() == View.VISIBLE) closeBottomTafsir();
    }

    private void closeSideTafsir() {
        if (sideTafsir != null) {
            sideTafsir.removeAllViews();
            sideTafsir.setVisibility(View.GONE);
        }
    }

    private LinearLayout buildTafsirPanel(VerseRef verse, int first, int last, int request, Runnable closeAction) {
        SharedPreferences readingPrefs = getSharedPreferences(TAFSIR_PREFS, MODE_PRIVATE);
        final float[] fontSize = {
            Math.max(TAFSIR_MIN_SP, Math.min(TAFSIR_MAX_SP,
                readingPrefs.getFloat(TAFSIR_FONT_KEY, TAFSIR_DEFAULT_SP)))
        };
        final TafsirRepository.Entry[] loaded = { null };
        final MultiTafsirRepository.Edition[] currentEdition = {
            MultiTafsirRepository.Edition.fromStorage(readingPrefs.getString(TAFSIR_EDITION_KEY, "jalalayn"))
        };

        LinearLayout shell = Ui.column(this);
        shell.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 6));

        LinearLayout titleRow = Ui.row(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.bookText(this, getString(R.string.reading_tafsir) + " · " + verse, 13.5f, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 4), 0);
        Ui.weight(title, 1);
        titleRow.addView(title);

        TextView source = Ui.text(this, "", 10.5f, false);
        source.setTextColor(Ui.MUTED);
        source.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), Ui.dp(this, 3));
        source.setVisibility(View.GONE);

        Button minus = tafsirTextControl("A−", getString(R.string.reading_font_down), v -> {
            fontSize[0] = Math.max(TAFSIR_MIN_SP, fontSize[0] - 2f);
            readingPrefs.edit().putFloat(TAFSIR_FONT_KEY, fontSize[0]).apply();
            if (loaded[0] != null) renderTafsirText(loaded[0], fontSize[0]);
        });
        Button plus = tafsirTextControl("A+", getString(R.string.reading_font_up), v -> {
            fontSize[0] = Math.min(TAFSIR_MAX_SP, fontSize[0] + 2f);
            readingPrefs.edit().putFloat(TAFSIR_FONT_KEY, fontSize[0]).apply();
            if (loaded[0] != null) renderTafsirText(loaded[0], fontSize[0]);
        });
        Button info = Ui.readerActionButton(this, R.drawable.ic_ui_info, getString(R.string.reading_reference), v ->
            source.setVisibility(source.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        Button close = Ui.readerActionButton(this, R.drawable.ic_ui_close, getString(R.string.reading_close), v -> closeAction.run());
        LinearLayout editionChoice = Ui.column(this);
        titleRow.addView(editionChoice, new LinearLayout.LayoutParams(0, -2, 1f));
        editionChoice.setVisibility(View.GONE);
        shell.addView(titleRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));
        LinearLayout controls = Ui.row(this);
        controls.setGravity(Gravity.CENTER);
        addVerseNavigation(controls, verse, first, last);
        controls.addView(minus);
        controls.addView(plus);
        controls.addView(info);
        controls.addView(close);
        shell.addView(Ui.readerActionStrip(this, controls));

        final LinearLayout textColumn = Ui.column(this);
        textColumn.setPadding(0, 0, 0, 0);
        this.activeTafsirTarget = textColumn;
        // References and the Tafsir share the same scrolling viewport, so a
        // long source label at large font scales cannot push the reading area
        // off-screen. Keep textColumn separate: renderTafsir clears only it.
        LinearLayout readingColumn = Ui.column(this);
        readingColumn.addView(source);
        readingColumn.addView(textColumn);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(readingColumn);
        shell.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        io.execute(() -> {
            try {
                Map<MultiTafsirRepository.Edition, TafsirRepository.Entry> available =
                    mapPreview ? Collections.singletonMap(MultiTafsirRepository.Edition.JALALAYN,
                        new TafsirRepository(this).load(verse)) : new MultiTafsirRepository(this).loadAvailable(verse);
                runOnUiThread(() -> {
                    if (!canRenderConsultation(request)) return;
                    textColumn.removeAllViews();
                    editionChoice.removeAllViews();
                    MultiTafsirRepository.Edition resolved = currentEdition[0];
                    if (!available.isEmpty() && !available.containsKey(resolved)) {
                        resolved = available.containsKey(MultiTafsirRepository.Edition.JALALAYN)
                            ? MultiTafsirRepository.Edition.JALALAYN
                            : available.keySet().iterator().next();
                    }
                    currentEdition[0] = resolved;

                    if (available.isEmpty() || available.get(resolved) == null) {
                        editionChoice.setVisibility(View.GONE);
                        title.setText(getString(R.string.reading_tafsir) + " · " + verse);
                        source.setText("");
                        textColumn.addView(tafsirText(getString(R.string.reading_tafsir_missing), fontSize[0], false));
                        return;
                    }

                    TafsirRepository.Entry entry = available.get(currentEdition[0]);
                    loaded[0] = entry;
                    applyTafsirIdentity(title, source, verse, entry);
                    renderTafsir(textColumn, entry, fontSize[0]);

                    if (available.size() <= 1) {
                        editionChoice.setVisibility(View.GONE);
                    } else {
                        editionChoice.setVisibility(View.VISIBLE);
                        Button selector = tafsirEditionSelector(currentEdition[0].displayName + " ▾");
                        selector.setOnClickListener(v -> showTafsirEditionMenu(
                            selector, available, currentEdition, readingPrefs, verse,
                            loaded, title, source, textColumn, fontSize));
                        editionChoice.addView(selector, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40)));
                    }
                });
            } catch (Throwable error) {
                runOnUiThread(() -> {
                    if (!canRenderConsultation(request)) return;
                    editionChoice.setVisibility(View.GONE);
                    textColumn.removeAllViews();
                    textColumn.addView(tafsirText(getString(R.string.reading_tafsir_missing), fontSize[0], false));
                });
            }
        });
        return shell;
    }

    private LinearLayout buildTranslationPanel(VerseRef verse, int first, int last, int request, Runnable closeAction) {
        SharedPreferences prefs = getSharedPreferences(TAFSIR_PREFS, MODE_PRIVATE);
        String language = getResources().getConfiguration().getLocales().get(0).getLanguage();
        ReadingSource chosen = ReadingSource.preferredTranslation(prefs.getString(TRANSLATION_KEY, null), language);
        LinearLayout panel = Ui.column(this);
        String selection = getString(R.string.reading_choose_translation);
        if (chosen != null) {
            selection = getResources().getConfiguration().fontScale >= 1.3f
                ? chosen.languageName() : chosen.menuLabel();
        }
        Button selector = tafsirEditionSelector(selection + " ▾");
        final boolean[] editorialReview = {false};
        selector.setContentDescription(chosen == null ? selection : chosen.menuLabel());
        selector.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(this, selector);
            for (ReadingSource source : ReadingSource.releaseTranslations()) {
                menu.getMenu().add(source.menuLabel()).setOnMenuItemClickListener(item -> {
                    if (!canRenderConsultation(request)) return false;
                    prefs.edit().putString(TRANSLATION_KEY, source.id).apply();
                    showConsultation(verse);
                    return true;
                });
            }
            if (editorialReview[0]) {
                menu.getMenu().add(R.string.reading_editorial_review).setEnabled(false);
            }
            if (chosen != null) {
                menu.getMenu().add(R.string.reading_import).setOnMenuItemClickListener(item -> {
                    if (!canRenderConsultation(request)) return false;
                    selectTranslationFile(chosen);
                    return true;
                });
            }
            menu.show();
        });
        LinearLayout sources = Ui.row(this);
        sources.addView(selector, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        panel.addView(sources);

        boolean compact = compactLandscapeConsultation() && Ui.windowWidthDp(this) >= 460;
        LinearLayout controls = compact ? sources : Ui.row(this);
        if (!compact) controls.setGravity(Gravity.CENTER);
        TextView heading = Ui.bookText(this, verse.toString(), 13.5f, true);
        heading.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        sources.addView(heading);
        addVerseNavigation(controls, verse, first, last);
        TextView body = tafsirText(getString(chosen == null ? R.string.reading_english_unavailable
            : R.string.reading_loading), consultationFont(prefs), false);
        // A one-line status has no interline space. Keep a full line in the viewport
        // even when the system scales the interface typeface.
        body.setLineSpacing(0f, 1f);
        body.setMinimumHeight(body.getLineHeight());
        body.setTextIsSelectable(true);
        boolean[] installed = { false };
        for (int delta : new int[]{-2, 2}) {
            controls.addView(tafsirTextControl(delta < 0 ? "A−" : "A+",
                getString(delta < 0 ? R.string.reading_font_down : R.string.reading_font_up), v -> {
                    float size = Math.max(TAFSIR_MIN_SP, Math.min(TAFSIR_MAX_SP, consultationFont(prefs) + delta));
                    prefs.edit().putFloat(TAFSIR_FONT_KEY, size).apply();
                    body.setTextSize(size);
                    if (!installed[0]) body.setMinimumHeight(body.getLineHeight());
                }));
        }
        TextView details = Ui.text(this, chosen == null ? "" : chosen.author + "\n" + chosen.title, 12f, false);
        details.setVisibility(View.GONE);
        Button importPack = tafsirEditionSelector(getString(R.string.reading_import));
        importPack.setSingleLine(false);
        importPack.setMinimumHeight(Ui.dp(this, 44));
        if (chosen != null) {
            importPack.setOnClickListener(v -> selectTranslationFile(chosen));
            controls.addView(Ui.readerActionButton(this, R.drawable.ic_ui_info, getString(R.string.reading_reference), v -> {
                boolean expanded = details.getVisibility() != View.VISIBLE;
                details.setVisibility(expanded ? View.VISIBLE : View.GONE);
            }));
        }
        controls.addView(Ui.readerActionButton(this, R.drawable.ic_ui_close, getString(R.string.reading_close), v -> closeAction.run()));
        if (!compact) panel.addView(Ui.readerActionStrip(this, controls));
        LinearLayout text = Ui.column(this);
        if (compactLandscapeConsultation())
            text.setPadding(text.getPaddingLeft(), Ui.dp(this, 4), text.getPaddingRight(), text.getPaddingBottom());
        text.addView(details);
        text.addView(body);
        // Keep the text readable when the landscape panel has little vertical space.
        if (chosen != null)
            text.addView(importPack, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(text);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        if (chosen == null) return panel;
        io.execute(() -> {
            PrivateTranslationStore.Entry entry;
            try {
                entry = translationStore.load(chosen, verse);
            } catch (RuntimeException invalid) {
                runOnUiThread(() -> {
                    if (canRenderConsultation(request)) body.setText(R.string.reading_invalid);
                });
                return;
            }
            runOnUiThread(() -> {
                if (!canRenderConsultation(request)) return;
                if (entry == null) {
                    body.setText(R.string.reading_missing);
                    return;
                }
                installed[0] = true;
                body.setMinimumHeight(0);
                body.setLineSpacing(0f, 1.08f);
                importPack.setVisibility(View.GONE);
                // The reference is bibliographic only. Import remains available in the source menu.
                // Review status stays available in the source menu, without interrupting the Quran text.
                // The actual corpus qualification and production gate are unchanged.
                editorialReview[0] = entry.editorialReview;
                StringBuilder display = new StringBuilder();
                if (entry.firstAyah != entry.lastAyah)
                    display.append(verse.getSurah()).append(':').append(entry.firstAyah)
                        .append('–').append(entry.lastAyah).append("\n");
                display.append(entry.text);
                for (String note : entry.notes) display.append("\n\n").append(note);
                body.setText(java.text.Normalizer.normalize(display, java.text.Normalizer.Form.NFC));
                eink.local(panel, hifzPrefs);
            });
        });
        return panel;
    }

    private float consultationFont(SharedPreferences prefs) {
        return Math.max(TAFSIR_MIN_SP, Math.min(TAFSIR_MAX_SP,
            prefs.getFloat(TAFSIR_FONT_KEY, TAFSIR_DEFAULT_SP)));
    }

    private int consultationPanelHeight(int availableHeight) {
        float density = getResources().getDisplayMetrics().density;
        boolean shortWindow = compactLandscapeConsultation();
        int standard = DisplayLayout.consultationHeight(availableHeight, density, shortWindow, mapPreview);
        // On phones in portrait, the scrollable commentary must not take 42% of the window.
        // Keep both control rows and readable text, and leave the rest for the complete QCF page.
        if (!mapPreview && !shortWindow
                && HaafidhActivity.appliedDisplayProfile(this) == HaafidhActivity.DisplayProfile.SMARTPHONE
                && Ui.windowHeightDp(this) >= 600
                && Ui.windowHeightDp(this) > Ui.windowWidthDp(this)) {
            int compactPanel = Math.max(Math.round(180 * density), Math.round(availableHeight * .30f));
            return Math.min(standard, compactPanel);
        }
        return standard;
    }

    private boolean compactLandscapeConsultation() {
        return !largeScreen && DisplayLayout.isShort(Ui.windowHeightDp(this));
    }

    private boolean isDedicatedConsultation(int height) {
        return height > 0 && DisplayLayout.dedicatedConsultation(
            height / getResources().getDisplayMetrics().density);
    }

    private void updateContextualActions() {
        boolean reviewOpen=isContextualVoiceReviewOpen();
        boolean visible = controlsVisible && !isTafsirOpen() && !reviewOpen;
        contextualActions.setVisibility(visible && (mapUnitPreview || annotationEnabled)
            ? View.VISIBLE : View.GONE);
        annotationUndoButton.setVisibility(annotationEnabled ? View.VISIBLE : View.GONE);
        annotationClearButton.setVisibility(annotationEnabled ? View.VISIBLE : View.GONE);
        if(readingMic!=null&&!BuildConfig.PHONETIC_ENABLED){
            boolean busy=readingVoice!=null&&readingVoice.busy();
            int regular=busy||freeActiveMask?View.GONE:View.VISIBLE;
            tafsirButton.setVisibility(regular);translationButton.setVisibility(regular);
            // The validated normal Lecture strip has six roles, not a duplicate
            // learning/semantic button. Private cues remain accessible by long press.
            semanticButton.setVisibility(View.GONE);
            annotationButton.setVisibility(regular);
            freeActiveMaskButton.setVisibility(busy||reviewOpen?View.GONE:View.VISIBLE);
            if(readingAudioButton!=null){
                readingAudioButton.setVisibility(busy||reviewOpen?View.GONE:View.VISIBLE);
                // In masked idle mode the agreed order is eye, microphone, player.
                // In ordinary reading the player precedes the microphone.
                int audioIndex=readerActions.indexOfChild(readingAudioButton);
                int micIndex=readerActions.indexOfChild(readingMic);
                if(audioIndex>=0&&micIndex>=0&&(freeActiveMask?audioIndex<micIndex:audioIndex>micIndex)){
                    readerActions.removeView(readingAudioButton);
                    int target=readerActions.indexOfChild(readingMic)+(freeActiveMask?1:0);
                    readerActions.addView(readingAudioButton,target);
                }
            }
            if(readingStop!=null)readingStop.setVisibility(busy?View.VISIBLE:View.GONE);
            if(VoiceCorrectionLevel.nativeDashboard()||BuildConfig.TAJWEEDFORMER_ENABLED){
                readingMic.setVisibility(busy||freeActiveMask&&!reviewOpen?View.VISIBLE:View.GONE);
                refreshReadingVoiceReport();
            }
        }
    }

    private void selectTranslationFile(ReadingSource source) {
        if (freeActiveMask) return;
        pendingImportSource = source;
        // Document providers can report SQLite packs with different MIME types.
        // The importer verifies the checksum and SQLite contents after selection.
        Intent choose = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*");
        try { startActivityForResult(choose, IMPORT_TRANSLATION); }
        catch (android.content.ActivityNotFoundException unavailable) {
            pendingImportSource = null;
            Toast.makeText(this, R.string.reading_invalid, Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != IMPORT_TRANSLATION) return;
        if (pendingImportSource == null || resultCode != RESULT_OK || data == null
                || data.getData() == null || freeActiveMask) {
            clearTranslationSelection();
            return;
        }
        pendingImportUri = data.getData();
        showTranslationChecksum("");
    }

    private void showTranslationChecksum(String draft) {
        pendingChecksum = new EditText(this);
        pendingChecksum.setSingleLine(true);
        pendingChecksum.setHint("SHA-256");
        pendingChecksum.setText(draft);
        importDialog = new AlertDialog.Builder(this).setTitle(pendingImportSource.menuLabel())
            .setMessage(R.string.reading_checksum).setView(pendingChecksum)
            .setOnCancelListener(dialog -> clearTranslationSelection())
            .setNegativeButton(android.R.string.cancel, (dialog, button) -> clearTranslationSelection())
            .setPositiveButton(R.string.reading_import, (dialog, button) -> {
                String expected = pendingChecksum.getText().toString().trim();
                ReadingSource source = pendingImportSource;
                Uri selectedFile = pendingImportUri;
                clearTranslationSelection();
                importTranslation(source, selectedFile, expected);
            }).show();
    }

    private void clearTranslationSelection() {
        pendingImportSource = null;
        pendingImportUri = null;
        pendingChecksum = null;
    }

    private void importTranslation(ReadingSource source, Uri uri, String checksum) {
        io.execute(() -> {
            boolean success;
            try {
                translationStore.install(source, getContentResolver().openInputStream(uri), checksum);
                success = true;
            } catch (java.io.IOException | RuntimeException failure) {
                success = false;
            }
            boolean installed = success;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, installed ? R.string.reading_installed : R.string.reading_invalid,
                    Toast.LENGTH_LONG).show();
                if (installed && isTafsirOpen() && consultationVerse != null) showConsultation(consultationVerse);
            });
        });
    }

    private Button tafsirTextControl(String label, String description, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(13f);
        button.setTextColor(Ui.INK);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(description);
        button.setOnClickListener(listener);
        button.setStateListAnimator(null);
        button.setElevation(0f);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        button.setLayoutParams(new LinearLayout.LayoutParams(Ui.readerActionWidth(this), Ui.dp(this, 48)));
        return button;
    }

    private Button tafsirEditionSelector(String label) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(12f);
        button.setTextColor(Ui.INK);
        button.setTypeface(Ui.typeface(this, Typeface.NORMAL));
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setStateListAnimator(null);
        button.setElevation(0f);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 8), 0);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        return button;
    }

    private void showTafsirEditionMenu(
            Button anchor,
            Map<MultiTafsirRepository.Edition, TafsirRepository.Entry> available,
            MultiTafsirRepository.Edition[] currentEdition,
            SharedPreferences readingPrefs,
            VerseRef verse,
            TafsirRepository.Entry[] loaded,
            TextView title,
            TextView source,
            LinearLayout textColumn,
            float[] fontSize) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (MultiTafsirRepository.Edition edition : MultiTafsirRepository.Edition.values()) {
            if (!available.containsKey(edition)) continue;
            menu.getMenu().add(edition.displayName).setOnMenuItemClickListener(item -> {
                if (freeActiveMask || activeTafsirTarget != textColumn || !isTafsirOpen()) return false;
                currentEdition[0] = edition;
                readingPrefs.edit().putString(TAFSIR_EDITION_KEY, edition.storageValue).apply();
                anchor.setText(edition.displayName + " ▾");
                TafsirRepository.Entry entry = available.get(edition);
                loaded[0] = entry;
                applyTafsirIdentity(title, source, verse, entry);
                renderTafsir(textColumn, entry, fontSize[0]);
                return true;
            });
        }
        menu.show();
    }

    private LinearLayout activeTafsirTarget;
    private void renderTafsirText(TafsirRepository.Entry entry, float fontSp) {
        if (activeTafsirTarget != null) renderTafsir(activeTafsirTarget, entry, fontSp);
    }

    private void applyTafsirIdentity(TextView title, TextView source, VerseRef verse,
                                     TafsirRepository.Entry entry) {
        title.setText(entry.editionName + " · " + verse.getSurah() + ":" + verse.getAyah());
        // Keep the visible reference bibliographic; the repository retains full provenance.
        if (TafsirRepository.EDITION_NAME.equals(entry.editionName)) {
            String bibliography = "Jalāl al-Dīn al-Maḥallī / Jalāl al-Dīn al-Suyūṭī\nTafsīr al-Jalālayn";
            if ("Feras Hamza".equals(entry.translator)) bibliography += "\nFeras Hamza (2008)";
            source.setText(bibliography);
        } else {
            String author = entry.author == null ? "" : entry.author.trim();
            String work = entry.work == null ? "" : entry.work.trim();
            String translator = entry.translator == null ? "" : entry.translator.trim();
            String bibliography = android.text.TextUtils.join("\n", java.util.Arrays.asList(author, work, translator));
            source.setText(bibliography.trim().isEmpty() ? entry.editionName : bibliography.trim());
        }
    }

    private void renderTafsir(LinearLayout target, TafsirRepository.Entry entry, float fontSp) {
        target.removeAllViews();
        addRunBlocks(target, entry.commentaryRuns, fontSp, false);
        if (!entry.notes.isEmpty()) {
            // "Notes (n) ›" as a plain foldable line, not a boxed button (spec §8).
            String closedLabel = "Notes (" + entry.notes.size() + ") ›";
            String openLabel = "Notes (" + entry.notes.size() + ") ⌄";
            TextView notesToggle = Ui.bookText(this, closedLabel, 13f, true);
            notesToggle.setMinHeight(Ui.dp(this, 44));
            notesToggle.setGravity(Gravity.CENTER_VERTICAL);
            notesToggle.setClickable(true);
            notesToggle.setFocusable(true);
            LinearLayout notes = Ui.column(this);
            notes.setPadding(0, 0, 0, 0);
            notes.setVisibility(View.GONE);
            notesToggle.setOnClickListener(v -> {
                boolean open = notes.getVisibility() != View.VISIBLE;
                notes.setVisibility(open ? View.VISIBLE : View.GONE);
                notesToggle.setText(open ? openLabel : closedLabel);
            });
            target.addView(notesToggle);
            for (TafsirRepository.Note note : entry.notes) {
                TextView label = tafsirText(Integer.toString(note.number) + ".", fontSp, true);
                label.setPadding(0, Ui.dp(this, 6), 0, 0);
                notes.addView(label);
                addRunBlocks(notes, note.runs, Math.max(TAFSIR_MIN_SP, fontSp - 1f), true);
            }
            target.addView(notes);
        }
    }

    private void addRunBlocks(LinearLayout target, List<TafsirRepository.Run> runs, float fontSp, boolean note) {
        ArrayList<TafsirRepository.Run> block = new ArrayList<>();
        Boolean poetry = null;
        for (TafsirRepository.Run run : runs) {
            boolean isPoetry = run.style == TafsirRepository.RunStyle.POETRY;
            if (poetry != null && poetry != isPoetry) {
                addRunBlock(target, block, fontSp, note, poetry);
                block.clear();
            }
            poetry = isPoetry;
            block.add(run);
        }
        if (!block.isEmpty()) addRunBlock(target, block, fontSp, note, Boolean.TRUE.equals(poetry));
    }

    private void addRunBlock(LinearLayout target, List<TafsirRepository.Run> runs,
                             float fontSp, boolean note, boolean poetry) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        for (TafsirRepository.Run run : runs) {
            String value = poetry ? run.text : run.text.replaceAll("\\n{2,}", "\n");
            int start = text.length();
            text.append(value);
            int end = text.length();
            if (end <= start) continue;
            switch (run.style) {
                case ITALIC:
                case TRANSLITERATION:
                case POETRY:
                    text.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case BOLD:
                case TECHNICAL_TERM:
                    text.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case BOLD_ITALIC:
                    text.setSpan(new StyleSpan(Typeface.BOLD_ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case NOTE_REF:
                    text.setSpan(new SuperscriptSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    text.setSpan(new RelativeSizeSpan(.78f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                default:
                    break;
            }
        }
        TextView view = tafsirText(text, fontSp, false);
        view.setLineSpacing(0f, poetry ? 1.35f : (note ? 1.30f : 1.25f));
        if (poetry) {
            view.setGravity(Gravity.START);
            view.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 4), Ui.dp(this, 4));
        }
        target.addView(view);
    }

    private TextView tafsirText(CharSequence value, float sp, boolean bold) {
        TextView text = Ui.text(this, value.toString(), sp, bold);
        text.setText(value);
        text.setTextIsSelectable(false);
        return text;
    }

    /** Atlas uses the existing Sabqi/Itqan context veil, scoped to the active genuine passage. */
    private boolean showMap114Focus() {
        if(freeActiveMask)return false; // no Atlas fade-away behind the free recall mask
        if(mapUnitPreview) {
            int surah=getIntent().getIntExtra("map114Surah",0);
            int unitFirst=getIntent().getIntExtra("map114FocusStart",0);
            int unitLast=getIntent().getIntExtra("map114FocusEnd",0);
            if(surah<1||surah>114||unitFirst<1||unitLast<unitFirst)return false;
            try {
                GeometryRepository qcf=GeometryRepository.get(this);
                if(atlasPassagePosition<0||atlasPassagePosition>=atlasPassages.size())
                    selectAtlasPassageOnPage(page);
                if(atlasPassagePosition<0||atlasPassagePosition>=atlasPassages.size())
                    return false;
                MawdudiPassageIndex.Passage active=atlasPassages.get(atlasPassagePosition);
                int first=Math.max(unitFirst,active.firstAyah);
                int last=Math.min(unitLast,active.lastAyah);
                java.util.List<VerseRef> focus=new java.util.ArrayList<>();
                for(VerseRef v:qcf.versesOnLines(qcf.lineIdsOnPage(page)))
                    if(v.getSurah()==surah&&v.getAyah()>=first&&v.getAyah()<=last&&!focus.contains(v))
                        focus.add(v);
                if(focus.isEmpty())return false;
                if(selected==null||!focus.contains(selected))selected=focus.get(0);

                // The focus veil is the only selection: no unrelated weak-spot outlines.
                mushaf.setHighlightVerses(java.util.Collections.emptyList());
                mushaf.show(page,focus,
                    qcf.lineIdsForVerseRange(new VerseRef(surah,first),new VerseRef(surah,last)),
                    0,true);
                updateAtlasPassageButtons();
                return true;
            }catch(RuntimeException badGeometry){return false;}
        }
        String id=getIntent().getStringExtra("map114PassageId");
        if(!mapPreview||id==null)return false;
        try {
            MawdudiPassageIndex.Passage passage=null;
            for(MawdudiPassageIndex.Passage p:MawdudiPassageIndex.load(this).all())if(p.id.equals(id)){passage=p;break;}
            if(passage==null)return false;
            int first=getIntent().getIntExtra("map114FocusStart",passage.firstAyah);
            int last=getIntent().getIntExtra("map114FocusEnd",passage.lastAyah);
            if(!passage.contains(first)||!passage.contains(last)||first>last)return false;
            GeometryRepository qcf=GeometryRepository.get(this);
            java.util.List<VerseRef> focus=new java.util.ArrayList<>();
            for(VerseRef verse:MawdudiMapModel.highlightedVerses(passage,page,qcf))
                if(verse.getAyah()>=first&&verse.getAyah()<=last)focus.add(verse);
            selected=focus.isEmpty()?null:focus.get(0);

            mushaf.setHighlightVerses(focus);
            mushaf.show(page,focus,focus.isEmpty()?Collections.emptyList():qcf.lineIdsForVerseRange(
                new VerseRef(passage.surah,first),new VerseRef(passage.surah,last)),0,!focus.isEmpty());
            return true;
        } catch(RuntimeException invalidMapFocus) {return false;}
    }
    private void acknowledgeTilawaCorrection(){
        RecitationJournal.Event e=tilawaCorrection;
        if(e==null||page!=e.word.page||freeActiveMask||!correctionRendered)return;
        if(tilawaCorrectionDialog!=null&&tilawaCorrectionDialog.isShowing())return;
        tilawaCorrectionDialog=new android.app.AlertDialog.Builder(this).setTitle(R.string.voice_retain)
            .setMessage(getString(R.string.voice_word_reference,e.word.page,e.word.surah,e.word.ayah,e.word.index))
            .setPositiveButton(R.string.joker_confirm,(dialog,w)->{
                try{
                    RecitationJournalStore journal=new RecitationJournalStore(this);
                    java.time.Instant now=java.time.Instant.now();
                    RecitationJournal.Verdict verdict=journal.snapshot(now).verdicts.get(e.id);
                    if(verdict!=RecitationJournal.Verdict.SIGNALLED&&verdict!=RecitationJournal.Verdict.UNCERTAIN)return;
                    if(!journal.append(java.util.Collections.singletonList(RecitationJournal.Event.decision(
                        java.util.UUID.randomUUID().toString(),e.session,e.mode,now,e.id,RecitationJournal.Verdict.RETAINED))))
                        throw new IllegalStateException("Save failed");
                    tilawaCorrection=null;finish();
                }catch(RuntimeException failed){android.widget.Toast.makeText(this,R.string.voice_error,android.widget.Toast.LENGTH_SHORT).show();}
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if(readingQuickReview!=null)readingQuickReview.saveState(out);
        // All Lecture entry points consume their Intent jump only once.
        out.putInt("map114ReaderPage",page);
        out.putString("readingVoiceExercise",readingVoiceSession);
        out.putBoolean("readingPageUnassessed",readingPageUnassessed);
        out.putBoolean("readingRestartOnPaint",readingRestartOnPaint);
        if(voiceInspectionWord!=null){
            RecitationJournal.Word w=voiceInspectionWord;
            out.putString(EXTRA_VOICE_WORD,w.page+":"+w.surah+":"+w.ayah+":"+w.index);
            out.putBoolean(EXTRA_VOICE_UNCERTAIN,voiceInspectionUncertain);
        }
        VerseRef selection = selected == null ? pendingJumpVerse : selected;
        out.putString("map114SelectedVerse", selection == null ? null : selection.toString());
        out.putBoolean("map114SemanticCues",semanticCuesEnabled);
        out.putBoolean("readerFreeActiveMask",freeActiveMask);
        out.putBoolean("readerAnnotationEnabled", annotationEnabled);
        out.putBoolean("readerTranslationOpen", consultationKind == ReadingSource.Kind.TRANSLATION);
        out.putBoolean("map114ControlsVisible",controlsVisible);
        out.putBoolean("map114TafsirOpen", restoreAtlasTafsir || isTafsirOpen());
        if (consultationVerse != null) out.putString("consultationVerse", consultationVerse.toString());
        if (pendingImportSource != null) out.putString("pendingTranslation", pendingImportSource.id);
        if (pendingImportUri != null && pendingChecksum != null) {
            out.putString("pendingTranslationUri", pendingImportUri.toString());
            out.putString("pendingTranslationChecksum", pendingChecksum.getText().toString());
        }
        if(atlasPassagePosition>=0&&atlasPassagePosition<atlasPassages.size())
            out.putString("map114ReaderPassageId",atlasPassages.get(atlasPassagePosition).id);
        if(mapUnitPreview)out.putInt("map114PassageIndex",atlasPassagePosition);
        super.onSaveInstanceState(out);
    }

    @Override public void onReady() {
        if(freeActiveMask){
            mushaf.setMaskFollowsSelection(false);
            applyReadingMaskEntropy();
        }
        if (pendingJumpVerse != null) {
            selected = pendingJumpVerse;

            if(!showMap114Focus()) {
                if(freeActiveMask)showFreeActiveMaskPage();
                else mushaf.show(page, Collections.singletonList(pendingJumpVerse), Collections.emptyList(), 0);
            }
            pendingJumpVerse = null;
        } else {
            if(freeActiveMask)showFreeActiveMaskPage();
            else if(!showMap114Focus())mushaf.show(page, Collections.emptyList(), Collections.emptyList(), 0);
        }
        if (restoreAtlasTafsir) {
            restoreAtlasTafsir = false;
            if (selected != null) openConsultation(consultationKind);
        }
        updateDiscriminantButton();
    }
    @Override public void onError(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
    @Override public void onPageShown(int shown) {
        if(shown!=page)closeSemanticTitle();
        page = shown;
        restoreReadingReview();
        if(nativeReviewRestore!=null&&(!VoiceCorrectionLevel.nativeDashboard()||freeActiveMask))mushaf.post(()->{
            if(!readingResumed||nativeReviewRestore==null||isFinishing()||isDestroyed())return;
            if(readingVoiceReview==null||mapPreview||tilawaCorrection!=null)return;
            if(java.util.Objects.equals(currentReadingReportSession(),nativeReviewRestore.getString("nativeReviewSession")))
                openReadingQuickReview(null);
            else nativeReviewRestore=null;
        });
        correctionRendered=tilawaCorrection!=null&&shown==tilawaCorrection.word.page;
        // The glyph SVG is never changed: add only safe outside-gutter markers.
        try {
            GeometryRepository original=freeActiveMask?null:GeometryRepository.get(this);
            org.json.JSONArray simRows=freeActiveMask?new org.json.JSONArray():
                AtlasDiscriminantMarkers.onPage(shown,original);
            org.json.JSONArray corrRows=new org.json.JSONArray();
            if(!freeActiveMask && original!=null)
                for(VerseRef ref:CorrespondenceCases.versesOnPage(shown,original))
                    corrRows.put(ref.toString());
            CorrespondenceGutterMarkers.show(mushaf,simRows,corrRows);
        }catch(RuntimeException missingQcf){
            AtlasDiscriminantMarkers.show(mushaf,shown,null,true);
        }
        annotationOverlay.setPage(shown);
        if(voiceInspectionWord!=null&&!freeActiveMask)
            VoiceWordOutline.show(mushaf,shown,voiceInspectionWord,voiceInspectionUncertain);
        updateSurahPickerLabel();
        updateRubPickerLabel();
        applySemanticCues();
        if(readingVoice!=null&&readingVoicePage==shown){
            if(readingVoice.busy())try{readingVoice.notePaintedPage(mushaf,shown);}catch(RuntimeException invalid){readingVoiceError();}
            updateReadingVoiceDisplay();
        }
        refreshReadingQuickMarkers();
        updateAtlasCueFooter();
        updateAtlasPassageButtons();
        if(mapUnitPreview){
            // Lecture Atlas has no study/debug side-beads or ornamental parallel bars.
            // Rubʿ/Hizb badge and every original QCF glyph remain untouched.
            mushaf.evaluateJavascript("(function(){['centermark','sidemarks'].forEach(function(id){"
                +"var v=document.getElementById(id);if(v)v.style.setProperty('display','none','important');"
                +"});})();",null);
        }
        if(mapPreview&&mapPreviewUnits!=null){
            int surah=getIntent().getIntExtra("map114Surah",0);
            if(surah>=1&&surah<=114){
                GeometryRepository originalQcf=GeometryRepository.get(this);
                if(mapUnitPreview)
                    MapUnitMarkers.showScoped(mushaf,shown,surah,
                        mapPreviewUnits.forSurah(surah),originalQcf);
                else
                    MapUnitMarkers.show(mushaf,shown,surah,
                        mapPreviewUnits.forSurah(surah),originalQcf);
            }
        }
        updateDiscriminantButton();
        followReadingVoicePage();
        if(readingRestartOnPaint&&nativeReadingPageReview()&&readingResumed&&shown==page){
            readingRestartOnPaint=false;
            mushaf.post(()->{
                if(readingResumed&&!isFinishing()&&!isDestroyed()&&page==shown&&nativeReadingPageReview()
                        &&(readingVoice==null||!readingVoice.busy())){
                    try{
                        List<VerseRef> route=ActiveVoicePassage.readingRoute(geometry,shown);
                        if(!route.isEmpty())startReadingVoice(route,0,shown,false);
                        else readingVoiceError();
                    }catch(RuntimeException invalid){readingVoiceError();}
                }
            });
        }
    }
    @Override public void finish() {
        if(mapUnitPreview){
            Intent back=new Intent().putExtra(EXTRA_JUMP_PAGE,page)
                .putExtra("map114Surah",getIntent().getIntExtra("map114Surah",0))
                .putExtra("map114UnitOrdinal",getIntent().getIntExtra("map114UnitOrdinal",0));
            if(atlasPassagePosition>=0&&atlasPassagePosition<atlasPassages.size()){
                MawdudiPassageIndex.Passage active=atlasPassages.get(atlasPassagePosition);
                back.putExtra("map114ReturnPassageId",active.id)
                    .putExtra("map114ReturnPassageStart",active.firstAyah)
                    .putExtra("map114ReturnPassageEnd",active.lastAyah);
            }
            setResult(RESULT_OK,back);
        }
        super.finish();
    }

    private boolean onInAppBack() {
        if(readingQuickReview!=null&&readingQuickReview.open()){readingQuickReview.close();return true;}
        if (!isTafsirOpen()) return false;
        closeTafsirPanels();
        return true;
    }
    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_PAGE_UP) { go(-1); return true; }
        if (keyCode == KeyEvent.KEYCODE_PAGE_DOWN) { go(1); return true; }
        return super.onKeyDown(keyCode, event);
    }
    @Override public void onBackPressed(){if(readingQuickReview!=null&&readingQuickReview.open()){readingQuickReview.close();return;}super.onBackPressed();}
    @Override protected void onPause() {
        if(readingQuickReview!=null)readingQuickReview.suspend();
        readingResumed=false;
        if(readingVoice!=null&&readingVoice.busy()&&
                (isFinishing()||!readingVoice.suspendForLifecycle(this::showReadingVoiceSuspended)))stopReadingVoice();
        if(readingVoiceReview!=null)readingVoiceReview.closeAudio();
        correspondenceLaunching=true;
        if(mushaf!=null)mushaf.removeCallbacks(autoHide);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        readingResumed=true;refreshReadingVoiceReport();updateReadingVoiceDisplay();showReadingVoiceSuspended();
        if(readingDeferredReviewFolio==page&&mushaf!=null){
            final int reviewed=readingDeferredReviewFolio;
            readingDeferredReviewFolio=-1;
            mushaf.post(()->{
                if(readingResumed&&!isFinishing()&&!isDestroyed()&&page==reviewed
                        &&nativeReadingPageReview()&&readingVoice!=null&&!readingVoice.busy())
                    openReadingQuickReview(null);
            });
        }
        if(!VoiceCorrectionLevel.nativeDashboard()&&readingVoiceReview!=null)readingVoiceReview.resumeAfterCorrection(currentReadingReportSession());
        correspondenceLaunching=false;
        updateDiscriminantButton();
        if(readingVoiceSession!=null&&readerActions!=null)showControls();else if(controlsVisible)scheduleAutoHide();
    }

    @Override protected void onDestroy() {
        if(readingQuickReview!=null)readingQuickReview.close();
        if(tilawaCorrectionDialog!=null)tilawaCorrectionDialog.dismiss();
        closeReadingAudio();
        if(readingVoice!=null)readingVoice.close();
        if(readingVoiceReview!=null)readingVoiceReview.closeAudio();
        if (importDialog != null) importDialog.dismiss();
        if(correspondenceSelector!=null)correspondenceSelector.dismiss();
        consultationRequest++;
        io.shutdownNow();
        if (semanticTitleDialog != null && semanticTitleDialog.isShowing()) semanticTitleDialog.dismiss();
        if (mushaf != null) {
            mushaf.removeCallbacks(autoHide);
            mushaf.destroySafely();
        }
        super.onDestroy();
    }
}

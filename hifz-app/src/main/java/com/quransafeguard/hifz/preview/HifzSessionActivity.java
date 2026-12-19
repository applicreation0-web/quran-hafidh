package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.quransafeguard.hifz.core.EligibleCorpus;
import com.quransafeguard.hifz.core.HifzSchedule;
import com.quransafeguard.hifz.core.SessionKind;
import com.quransafeguard.hifz.core.VerseRef;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** Structured Apprentissage / Stabilisation / Révision session using the independent domain engine. */
public final class HifzSessionActivity extends HaafidhActivity implements MushafView.Listener {
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_SCHEDULED_DATE = "scheduled_date";
    public static final String EXTRA_FRAGILITY_PAGE = "fragility_page";
    static final String EXTRA_FINISHED_ACTIVE_SLOT = "finished_active_slot";
    static final String EXTRA_FINISHED_ACTIVE_DATE = "finished_active_date";
    private boolean standaloneFragility;
    private int standaloneMinutes;
    private Button generalAudioButton, fragilityMaskButton;
    private AlertDialog fragilityVersePicker;
    private AlertDialog fragilityLanguagePicker;
    public static final String SABQI = "SABQI";
    public static final String SABQI_TODAY_REVIEW = "SABQI_TODAY_REVIEW";
    public static final String ITQAN = "ITQAN";
    public static final String RECENT_SABQI_REVIEW = "RECENT_SABQI_REVIEW";
    public static final String LEARNING_CONSOLIDATION = "LEARNING_CONSOLIDATION";
    public static final String CONSOLIDATION_FINAL = "CONSOLIDATION_FINAL";
    public static final String LEARNING_FINAL = "LEARNING_FINAL";
    public static final String POST_FINAL_RECALL = "POST_FINAL_RECALL";
    public static final String EXTRA_POST_FINAL_FAMILY = "extra_post_final_family";
    public static final String MURAJAAH = "MURAJAAH";
    public static final String MURAJAAH_ACTIVE = "MURAJAAH_ACTIVE";

    private String mode;
    private HifzPrefs prefs;
    private HifzSpeedStore speedStore;
    private HifzSessionMetricsStore metricsStore;
    private GeometryRepository geometry;
    private MushafView mushaf;
    private AnnotationOverlayView annotationOverlay;
    private AnnotationStore annotationStore;
    private Button annotationButton;
    private Button annotationUndoButton;
    private Button annotationClearButton;
    // The pen starts closed; its undo/erase tools only appear while it is open.
    private boolean annotationEnabled = false;
    private TextView program, progress, timerText, voiceStatus;
    private LinearLayout actions, audioHost, commandBar;
    private ActiveVoiceController voiceController;
    private VoiceReviewDialog voiceReviewDialog;
    private VoiceQuickReview voiceQuickReview;
    private Button voiceStopButton;
    private List<RecitationJournal.Event> voicePreview=Collections.emptyList();
    private boolean voiceExerciseStarted;
    private String voiceQuickPreferredId;
    private ActiveAidSession voiceAidSession;
    private FrameLayout voiceHost;
    private Button voiceMicButton, voiceAidButton, voiceReportButton;
    private LinearLayout activeVoiceActions;
    private boolean voiceAidEnabled, voiceManualBrowse;
    private VerseRef voiceNextSegment;
    private boolean voiceInterimRequested;
    private String pendingFinalVoiceReview;
    private int voiceDisplayedPage=-1;
    private int structuredVoicePage=-1;
    private String voiceLastBoxes="";
    private java.util.Set<RecitationJournal.Word> voicePaintedAid=Collections.emptySet();
    private java.util.List<RecitationJournal.Event> voiceReports=Collections.emptyList();
    private HifzAudioDialog audioPlayer;
    private SessionClock clock;
    private final EinkController eink = new EinkController();
    private FrameLayout sideVoiceCorrection, bottomVoiceCorrection;
    private long lastCheckpointBucket = -1L;
    private int currentPage = 1;
    private List<VerseRef> currentSelection = Collections.emptyList();
    private List<String> currentLineIds = Collections.emptyList();
    private int currentMask = 0;
    private GeometryRepository.FiveLineBlock sabqiBlock;
    private GeometryRepository.VerseUnit itqanUnit;
    private AnchoringQueue.Entry anchoringEntry;
    private int itqanTargetReps = PreviewConfig.ITQAN_TOTAL_REPS;
    private AnchoringQueue.ItqanProtocol itqanSessionProtocol = AnchoringQueue.ItqanProtocol.FULL;
    private ItqanRegimeStore.UnitPlan itqanUnitPlan;
    private String itqanProofToken="";
    private SemanticPassageRepository semanticPassages;
    private AyahThemesCueIndex ayahThemesTitles;
    private android.app.Dialog semanticTitleDialog;
    private JuzMaintenanceStore.Plan maintenancePlan;
    private JuzMaintenanceStore.Draft maintenanceDraft;
    private Button maintenancePageAction;
    private boolean maintenancePageReady;
    private ItqanMaintenancePolicy.Regime itqanRegime = ItqanMaintenancePolicy.Regime.DEEP_FIRST_PASS;
    private boolean fractionatedItqan;
    private int itqanBlockIndex;
    private int itqanBlockCount = 1;
    private ItqanPlanSnapshot itqanBonusDecision;
    /** Non-null only for a verified, immutable pre-An-Nas two-page window. */
    private ItqanFourSessionSnapshot frozenItqan;
    private GeometryRepository.EligibleLinePlan murajaahPlan;
    private VerseRef murajaahActualEnd;
    private int murajaahEndIndex = -1;
    private AlertDialog murajaahOccurrenceDialog;
    private boolean timedSessionLimitReached;
    private boolean repActionLocked;
    private boolean hasShown;
    private boolean sessionCompleted;
    private boolean awaitingValidation;
    private int unitFirstPage = 1;
    private int unitLastPage = 1;
    private int itqanBlockPage = 1;
    private boolean revealedThisRep;
    private Button revealButton;
    private Button murajaahFinishButton;
    private Button discriminantButton;
    private VerseRef discriminantVerse;
    // UI-only authorization, populated only after the existing active validation succeeds.
    private VerseRef validatedDiscriminantVerse;
    private VerseRef validatedCorrespondenceVerse;
    private Button validatedCorrespondenceButton;
    private AlertDialog correspondenceSelector;
    /** One real partial-validation dialog at a time; safe across slow BOOX taps. */
    private AlertDialog murajaahPartialValidationDialog;
    private VerseRef correspondenceSelectorVerse;
    private boolean correspondenceSelectorClockWasRunning;
    private boolean sessionResumed;
    private boolean waitingForEveningLesson;
    private boolean correspondenceLaunching;
    /** Automatic page correction: visible reread, then 100% masked recall, no flags. */
    private ActiveReviewCorrectionStore correctionStore;
    private ActiveReviewCorrectionStore.State correctionState;
    private ActiveReviewSlots activeSlots;
    private ActiveReviewSlots.Slot activeSlot;
    private ActiveReviewSlots.Draft activeDraft;
    private boolean activeClockPaused;
    private boolean activeReaderReady;
    private Button activeClockAction;
    private boolean activeCorrectionRecoveryRequired;
    private boolean sessionRenderFailed; // Recovery failure is not a validated session.
    private boolean correctionMaskedPageReady;
    private SessionClock fragilityClock;
    private boolean fragilityPageReady, fragilityTimeoutPosted, fragilityClockFailed;
    private Button correctionPageDoneButton;
    private LocalDate sessionDate;
    /** Today's date is captured once on entry; never silently changes mid-session. */
    private LocalDate dateAtSessionOpen;
    private String sabqiLessonToken="";
    private final ConsolidationCycleEngine consolidationEngine = new ConsolidationCycleEngine();
    private ConsolidationCycleEngine.Session consolidationSession;
    private PostFinalRecallStore postFinalStore;
    private PostFinalRecallStore.Review currentPostFinalReview;
    private boolean postFinalRecallFinished;
    private String requestedPostFinalFamily;
    private static final String STATE_ITQAN_MAINTENANCE = "itqanMaintenanceRoute";
    private static final String STATE_ITQAN_DATE = "itqanSessionDate";
    private boolean universalSession;
    private boolean itqanMaintenanceSession;

    private Bundle nativeReviewRestore;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if(VoiceCorrectionLevel.nativeDashboard()&&state!=null&&state.containsKey("nativeReviewSession"))
            nativeReviewRestore=state;
        voiceExerciseStarted=state!=null&&state.getBoolean("voiceExerciseStarted");
        mode = getIntent().getStringExtra(EXTRA_MODE);
        standaloneFragility=getIntent().hasExtra(EXTRA_FRAGILITY_PAGE);
        if(standaloneFragility)mode=MURAJAAH_ACTIVE;
        ActiveReviewSlots.Slot requestedActiveSlot = ActiveReviewSlots.Slot.fromMode(mode);
        if (requestedActiveSlot != null) mode = MURAJAAH_ACTIVE;
        if (!SABQI.equals(mode) && !SABQI_TODAY_REVIEW.equals(mode) && !ITQAN.equals(mode)
                && !RECENT_SABQI_REVIEW.equals(mode) && !LEARNING_CONSOLIDATION.equals(mode)
                && !CONSOLIDATION_FINAL.equals(mode) && !LEARNING_FINAL.equals(mode)
                && !POST_FINAL_RECALL.equals(mode)
                && !MURAJAAH.equals(mode) && !MURAJAAH_ACTIVE.equals(mode)) mode = SABQI;
        prefs = new HifzPrefs(this);
        if (prefs.isJoker(HifzClock.today()) && JokerSessionPolicy.suspended(mode)) {
            new AlertDialog.Builder(this).setTitle(R.string.joker_title)
                .setMessage(R.string.joker_suspended)
                .setPositiveButton(R.string.ui_close,(dialog,which)->finish())
                .setOnCancelListener(dialog->finish()).show();
            return;
        }
        correctionStore = new ActiveReviewCorrectionStore(this);
        postFinalStore = new PostFinalRecallStore(this);
        requestedPostFinalFamily=getIntent().getStringExtra(EXTRA_POST_FINAL_FAMILY);
        String recordedSessionDate = SABQI_TODAY_REVIEW.equals(mode) && prefs.elapsedFor(mode) > 0L
            ? prefs.sabqiTodayReviewDate()
            : "";
        String scheduledSessionDate = getIntent().getStringExtra(EXTRA_SCHEDULED_DATE);
        String requestedSessionDate = recordedSessionDate != null && !recordedSessionDate.isEmpty()
            ? recordedSessionDate
            : scheduledSessionDate;
        LocalDate capturedToday = HifzClock.today();
        dateAtSessionOpen = capturedToday;
        try {
            sessionDate = requestedSessionDate == null || requestedSessionDate.isEmpty()
                ? capturedToday : LocalDate.parse(requestedSessionDate);
        } catch (RuntimeException invalidRecordedDate) {
            sessionDate = capturedToday;
        }
        universalSession = prefs.universalProfile();
        if (universalSession && ITQAN.equals(mode)) {
            if (state != null && state.containsKey(STATE_ITQAN_DATE))
                sessionDate = LocalDate.parse(state.getString(STATE_ITQAN_DATE));
            itqanMaintenanceSession = state != null && state.containsKey(STATE_ITQAN_MAINTENANCE)
                ? state.getBoolean(STATE_ITQAN_MAINTENANCE)
                : prefs.universalMaintenanceDue(capturedToday);
        }
        if (MURAJAAH_ACTIVE.equals(mode)) {
            try {
                activeSlots = prefs.activeReviewSlots();
                if(standaloneFragility){
                    activeSlot=ActiveReviewSlots.Slot.MORNING;
                    correctionStore=activeSlots.manualCorrection();
                } else {
                ActiveReviewCorrectionStore.State saved=correctionStore.pending();
                if(saved!=null)sessionDate=LocalDate.parse(saved.date);
                else if(prefs.isActiveMurajaahCursorValid()) {
                    String revealedDate=correctionStore.revealedSessionDate(
                        prefs.activeMurajaahCursor(),prefs.lastActiveMurajaahDate());
                    if(revealedDate!=null)sessionDate=LocalDate.parse(revealedDate);
                    else {
                        activeSlot = requestedActiveSlot == null
                            ? ActiveReviewSlots.Slot.MORNING : requestedActiveSlot;
                        // Rebind yesterday's real checkpoint to today's chosen
                        // slot, without manufacturing yesterday's receipt.
                        activeSlots.carryForward(capturedToday, activeSlot);
                        sessionDate = activeSlots.dateToResume(capturedToday, activeSlot);
                        String restoredDate = state == null ? null : state.getString("activeSessionDate");
                        if (restoredDate != null) {
                            LocalDate restored = LocalDate.parse(restoredDate);
                            if (restored.equals(capturedToday)
                                    || activeSlots.correction(restored,activeSlot).pending()!=null)
                                sessionDate = restored;
                        }
                        correctionStore = activeSlots.correction(sessionDate, activeSlot);
                        activeDraft = activeSlots.draft(sessionDate, activeSlot);
                        activeClockPaused = activeDraft != null && activeDraft.paused;
                    }
                }
                }
            }catch(RuntimeException damaged) {
                activeCorrectionRecoveryRequired=true;
                android.util.Log.e("QuranHifz","Corrective page state requires recovery",damaged);
            }
        }
        // Resume the original frozen evening/final session, including its calendar date,
        // instead of assigning yesterday's repetitions to today's new cumulative set.
        ConsolidationCycleEngine.Family resumeFamily =
            LEARNING_CONSOLIDATION.equals(mode)||LEARNING_FINAL.equals(mode)
            ? ConsolidationCycleEngine.Family.LEARNING
            : RECENT_SABQI_REVIEW.equals(mode)||CONSOLIDATION_FINAL.equals(mode)
              ? ConsolidationCycleEngine.Family.STABILIZATION : null;
        if(resumeFamily!=null) {
            String prefix=LEARNING_FINAL.equals(mode)?"learning-final-"
                : CONSOLIDATION_FINAL.equals(mode)?"stabilization-final-"
                : LEARNING_CONSOLIDATION.equals(mode)?"learning-":"stabilization-";
            String original=prefs.unfinishedConsolidationSessionDate(resumeFamily,prefix);
            if(original!=null)sessionDate=LocalDate.parse(original);
        }
        speedStore = new HifzSpeedStore(this);
        metricsStore = new HifzSessionMetricsStore(this);
        try {
            geometry = GeometryRepository.get(this);
            semanticPassages = SemanticPassageRepository.shared(this);
            ayahThemesTitles = AyahThemesCueIndex.load(this);
        } catch (Throwable error) {
            Ui.showFatal(this, getString(R.string.session_feedback_geometry_unavailable));
            return;
        }
        if (SABQI.equals(mode) || ITQAN.equals(mode)) {
            // Each family carries its own real physical cursor. An absent
            // Tuesday Itqan or Monday Sabqi leaves its date unearned; the next
            // eligible own-family weekday completes the same next lines with
            // TODAY's dated receipt. Never replay an old date or create credit.
            DashboardLedger attendance=new DashboardLedger(this);
            attendance.capture(prefs);
            RoadmapPolicy.Decision roadmap=prefs.currentRoadmapDecision(geometry);
            int learningDays=roadmap==null?prefs.learningDaysPerWeek():roadmap.learningDays;
            HifzBacklog.Due slot=HifzBacklog.onDate(HifzBacklog.pending(
                prefs,attendance,capturedToday,learningDays),capturedToday);
            if(slot==null || !slot.mode.equals(mode) || !capturedToday.equals(sessionDate)) {
                new AlertDialog.Builder(this).setTitle(R.string.session_feedback_not_scheduled)
                    .setMessage(R.string.session_feedback_missed_lesson)
                    .setPositiveButton(R.string.session_feedback_back,(dialog,which)->finish())
                    .setOnCancelListener(dialog->finish()).show();
                return;
            }
        }
        if(standaloneFragility){
            try{
                ActiveReviewCorrectionStore.State pending=correctionStore.pending();
                if(pending==null){
                    if(!activeSlots.settleOtherCorrections(null,null))
                        throw new IllegalStateException("Pending correction");
                    int page=getIntent().getIntExtra(EXTRA_FRAGILITY_PAGE,-1);
                    List<Integer> batch=FragilityQueuePolicy.startingAt(
                        FragilityQueuePolicy.merge(correctionStore.queuedPages(),
                            prefs.weakVersePages(geometry)),page);
                    standaloneMinutes=prefs.activeReviewMinutes(geometry);
                    VerseRef anchor=prefs.activeMurajaahCursor();
                    if(!correctionStore.begin(HifzClock.today().toString(),anchor,anchor,
                            standaloneMinutes*60_000L,batch,page))
                        throw new IllegalStateException("Unable to open correction");
                }else{
                    standaloneMinutes=(int)(pending.activeElapsedMs/60_000L);
                    boolean validMinutes = prefs.universalProfile()
                        ? standaloneMinutes > 0 && ActiveReviewDurationPolicy.validProfileMinutes(standaloneMinutes)
                        : standaloneMinutes == 40 || standaloneMinutes == 60 || standaloneMinutes == 70;
                    if(!validMinutes)
                        throw new IllegalStateException("Invalid manual correction budget");
                }
            }catch(RuntimeException problem){
                Ui.showFatal(this,getString(R.string.session_feedback_fragility_unavailable));
                return;
            }
        }
        murajaahActualEnd = prefs.murajaahActualEnd();
        clock = new SessionClock(persistedSessionElapsed(), elapsed -> {
            if(standaloneFragility||(activeSlot!=null&&correctionState!=null&&activeReceiptLabel()!=null))return;
            if (activeSlot != null && !sessionCompleted && correctionState==null
                    && !carryActiveOverMidnight()) {
                expireActiveReview();
                return;
            }
            if (timerText != null) {
                timerText.setText(SessionTimerPolicy.label(mode, sessionDisplayElapsed(elapsed), targetMinutes()));
            }
            long bucket = elapsed / (activeSlot == null ? 5_000L : 1_000L);
            if (bucket != lastCheckpointBucket) {
                lastCheckpointBucket = bucket;
                if (activeSlot == null) prefs.setElapsedFor(mode, elapsed);
                checkpointMurajaah(elapsed);
            }
            if (isTimedMode() && PreviewConfig.timedSessionComplete(elapsed, targetMinutes())) {
                onTimedSessionLimit(elapsed);
            }
        });
        // Restore only display preferences of this exact active-review session.
        // Never restore an active microphone or manufacture a new review receipt.
        if(state!=null&&MURAJAAH_ACTIVE.equals(mode)&&activeSlot!=null&&!standaloneFragility
                &&ActiveAidSession.session(sessionDate,activeSlot).equals(state.getString("voiceUiSession"))){
            voiceAidEnabled=state.getBoolean("voiceAidEnabled");
            voiceManualBrowse=state.getBoolean("voiceManualBrowse");
            voiceNextSegment=readAtlasVerse(state,"voiceNextSegment");
            voiceReviewedFolio=state.getInt("voiceReviewedFolio",-1);
            voicePageUnassessed=state.getBoolean("voicePageUnassessed");
            int[] coveredWords=state.getIntArray("voicePageCovered");
            if(coveredWords!=null&&coveredWords.length%4==0)for(int i=0;i<coveredWords.length;i+=4)
                voicePageCovered.add(new RecitationJournal.Word(coveredWords[i],coveredWords[i+1],coveredWords[i+2],coveredWords[i+3]));
        }
        buildUi();
        renderMode();
        if(state!=null){
            discriminantVerse=readAtlasVerse(state,"atlasSelected");
            correspondenceSelectorVerse=readAtlasVerse(state,"correspondenceSelectorVerse");
            correspondenceSelectorClockWasRunning=state.getBoolean("correspondenceSelectorClockWasRunning");
            if(MURAJAAH_ACTIVE.equals(mode)&&activeReceiptLabel()!=null){
                validatedDiscriminantVerse=readAtlasVerse(state,"atlasValidated");
                validatedCorrespondenceVerse=readAtlasVerse(state,"correspondenceValidated");
            }
            updateDiscriminantAction();
        }
    }

    private void buildUi() {
        LinearLayout root = Ui.column(this); root.setPadding(0,0,0,0);
        LinearLayout top = Ui.row(this); top.setPadding(Ui.dp(this,4),0,Ui.dp(this,6),0);
        top.addView(Ui.iconButton(this,R.drawable.ic_ui_back,getString(R.string.setup_previous),v->finish()));
        boolean wideBoox = displayUsesWideLayout(this, 600) && Ui.windowShortSideDp(this) >= 600;
        program = Ui.text(this,getString(R.string.session_feedback_loading),wideBoox ? 16f : 12.5f,true);
        Ui.weight(program,1f);
        program.setGravity(Gravity.CENTER_VERTICAL);
        program.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),0);
        program.setMaxLines(2);
        program.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(program);
        if (MURAJAAH_ACTIVE.equals(mode) || universalSession && (SABQI.equals(mode) || ITQAN.equals(mode)))
            top.addView(Ui.iconButton(this, R.drawable.ic_ui_language, getString(R.string.app_language),
                view -> {
                    if (audioHost.getVisibility() == View.VISIBLE
                            || fragilityVersePicker != null && fragilityVersePicker.isShowing()) {
                        onError(getString(R.string.fragility_language_after_aid));
                        return;
                    }
                    fragilityLanguagePicker = chooseLanguage();
                }));
        root.addView(top,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout meta = Ui.row(this);
        meta.setPadding(Ui.dp(this,8),0,Ui.dp(this,8),Ui.dp(this,1));
        progress = Ui.text(this,"",wideBoox ? 14f : 10.8f,false);
        progress.setTextColor(Ui.MUTED);
        progress.setMaxLines(2);
        progress.setEllipsize(TextUtils.TruncateAt.END);
        Ui.weight(progress,1f);
        meta.addView(progress);
        timerText = Ui.text(this,"",wideBoox ? 13f : 10.5f,false);
        timerText.setTextColor(Ui.MUTED);
        timerText.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        timerText.setSingleLine(true);
        meta.addView(timerText);
        if (activeSlot != null) {
            activeClockAction = Ui.iconButton(this, R.drawable.ic_ui_pause, getString(R.string.session_pause_action), v -> toggleActiveClock());
            meta.addView(activeClockAction);
        }
        // Keep the progress/time header readable on narrow windows. Voice actions
        // use the existing one-line scrollable strip there, without shrinking touch targets.
        LinearLayout voiceActions=Ui.row(this);
        if(MURAJAAH_ACTIVE.equals(mode)&&activeSlot!=null&&!standaloneFragility){
            activeVoiceActions=voiceActions;
            voiceAidSession=new ActiveAidSession(this);
            voiceReviewDialog=new VoiceReviewDialog(this);
            try{voiceAidSession.reconcile();reloadVoiceReports();}catch(RuntimeException invalid){voiceNotice();}
            voiceAidButton=Ui.iconButton(this,R.drawable.ic_ui_voice_aid,getString(R.string.voice_assistance),v->toggleVoiceAid());
            voiceAidButton.setSelected(voiceAidEnabled);
            Ui.setIconDescription(voiceAidButton,getString(voiceAidEnabled?R.string.voice_assistance_disable:R.string.voice_assistance));
            voiceActions.addView(voiceAidButton);
            if(OfflineTilawa.assetsAvailable(this)){
                voiceMicButton=Ui.iconButton(this,R.drawable.ic_ui_voice_mic,getString(R.string.voice_microphone),v->toggleVoiceMicrophone());
                voiceActions.addView(voiceMicButton);
            }
            voiceReportButton=Ui.iconButton(this,R.drawable.ic_ui_voice_report,getString(R.string.voice_report),v->{
                if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&voiceController!=null&&voiceController.busy()){
                    finalizeVoicePage(true);return;
                }
                if(VoiceCorrectionLevel.nativeDashboard()){openActiveVoiceIndex();return;}
                if(BuildConfig.TAJWEEDFORMER_ENABLED&&!BuildConfig.TAJWEEDFORMER_CARRYOVER){
                    if(voiceController!=null&&voiceController.busy())finalizeVoicePage(false);
                    else if(voicePageUnassessed)Toast.makeText(this,R.string.voice_v4_page_unassessed,Toast.LENGTH_SHORT).show();
                    return;
                }
                if(voiceController!=null&&voiceController.busy()){
                    if(BuildConfig.PHONETIC_ENABLED)requestVoiceInterim();else pauseActiveForBilan(null);
                    return;
                }
                if(BuildConfig.PHONETIC_ENABLED){reloadVoiceReports();voiceReviewDialog.show(voiceReports,voiceSessionId(),sessionCompleted);}
                else openQuickVoiceReview(null);
            });
            voiceReportButton.setVisibility(View.GONE);
            try{reloadVoiceReports();}catch(RuntimeException invalid){voiceNotice();}
            voiceActions.addView(voiceReportButton);
            if(!BuildConfig.TAJWEEDFORMER_ENABLED)
                voiceReportButton.setOnLongClickListener(v->{if(VoiceCorrectionLevel.nativeDashboard())openActiveVoiceIndex();else voiceReviewDialog.show(voiceReports,voiceSessionId());return true;});
            if(voiceMicButton!=null){
                voiceStopButton=Ui.iconButton(this,R.drawable.ic_ui_stop,getString(R.string.voice_finish),v->finishQuickVoice());
                voiceStopButton.setVisibility(View.GONE);voiceActions.addView(voiceStopButton,voiceActions.indexOfChild(voiceReportButton));
                voiceMicButton.setOnLongClickListener(v->{if(voiceController==null||!voiceController.busy())toggleVoiceAid();return true;});
            }
        }
        if(structuredVoiceMode()&&OfflineTilawa.assetsAvailable(this)){
            voiceReviewDialog=new VoiceReviewDialog(this);
            voiceMicButton=Ui.iconButton(this,R.drawable.ic_ui_voice_mic,getString(R.string.voice_microphone),v->toggleStructuredVoice());
            voiceReportButton=Ui.iconButton(this,R.drawable.ic_ui_voice_report,getString(R.string.voice_report),v->openStructuredVoiceReport());
            voiceActions.addView(voiceMicButton);voiceActions.addView(voiceReportButton);
            reloadVoiceReports();
        }
        root.addView(meta,new LinearLayout.LayoutParams(-1,-2));
        voiceStatus=Ui.text(this,"",11f,false);
        voiceStatus.setTextColor(Ui.MUTED);
        voiceStatus.setGravity(Gravity.CENTER);
        voiceStatus.setVisibility(View.GONE);
        root.addView(voiceStatus);

        audioHost = Ui.column(this);
        audioHost.setPadding(0,0,0,0);
        audioHost.setVisibility(View.GONE);
        root.addView(audioHost, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mushaf = new MushafView(this);
        mushaf.setMaskEntropy(prefs.maskEntropyFor(mode));
        mushaf.setListener(this);
        annotationStore = new AnnotationStore(this);
        annotationOverlay = new AnnotationOverlayView(this);
        annotationOverlay.setStore(annotationStore);
        annotationOverlay.setDrawingEnabled(annotationEnabled);
        // Saved Lecture notes are recall hints even when drawing is disabled.
        annotationOverlay.setVisibility(MURAJAAH_ACTIVE.equals(mode)?View.GONE:View.VISIBLE);
        FrameLayout mushafContainer = new FrameLayout(this);
        voiceHost=mushafContainer;
        mushafContainer.addView(mushaf, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mushafContainer.addView(annotationOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(mushafContainer,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f));

        LinearLayout controlBar = Ui.row(this);commandBar=controlBar;
        controlBar.setGravity(Gravity.CENTER);
        controlBar.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,2));
        actions = Ui.row(this);
        actions.setGravity(Gravity.CENTER);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        voiceActions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        controlBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        // Keep the entire command bar on one line, including contextual controls.
        if(activeVoiceActions==null&&voiceActions.getChildCount()>0)controlBar.addView(voiceActions);
        controlBar.addView(actions);
        discriminantButton=Ui.iconButton(this,R.drawable.ic_ui_atlas_similar,getString(R.string.atlas_marker_similarity),v->openRevisionDiscriminant());
        discriminantButton.setVisibility(View.GONE);
        controlBar.addView(discriminantButton);
        if(MURAJAAH_ACTIVE.equals(mode)){
            validatedCorrespondenceButton=Ui.iconButton(this,R.drawable.ic_ui_correspondances,getString(R.string.correspondence_title),
                v->openValidatedCorrespondence());
            validatedCorrespondenceButton.setVisibility(View.GONE);
            controlBar.addView(validatedCorrespondenceButton);
        }
        if (!MURAJAAH_ACTIVE.equals(mode)) {
            annotationButton = Ui.iconButton(this, R.drawable.ic_ui_edit, getString(R.string.reading_annotate), v -> toggleAnnotationMode());
            annotationButton.setSelected(annotationEnabled);
            controlBar.addView(annotationButton);
            annotationUndoButton = Ui.iconButton(this, R.drawable.ic_ui_undo, getString(R.string.reading_annotation_undo), v -> annotationOverlay.undoLastStroke());
            annotationClearButton = Ui.iconButton(this, R.drawable.ic_ui_annotation_erase, getString(R.string.reading_annotation_clear), v -> annotationOverlay.clearCurrentPage());
            annotationUndoButton.setVisibility(View.GONE);
            annotationClearButton.setVisibility(View.GONE);
            controlBar.addView(annotationUndoButton);
            controlBar.addView(annotationClearButton);
        }
        // Audio only when the recitation pack is actually installed.
        if (!MURAJAAH_ACTIVE.equals(mode) || new HifzAudioGate(this).installed()) {
            generalAudioButton=Ui.iconButton(this,R.drawable.ic_ui_audio,getString(R.string.free_mem_audio),v->openAudio());
            controlBar.addView(generalAudioButton);
            if(MURAJAAH_ACTIVE.equals(mode)&&!VoiceCorrectionLevel.nativeDashboard())generalAudioButton.setOnLongClickListener(v->{if(voiceController==null||!voiceController.busy()){reloadVoiceReports();voiceReviewDialog.show(voiceReports,voiceSessionId());return true;}return false;});
        }
        // Preserve the established 48dp touch targets. Only narrow windows that
        // cannot accommodate every visible command need horizontal scrolling.
        android.widget.HorizontalScrollView commandScroll=MURAJAAH_ACTIVE.equals(mode)
            ?Ui.readerActionStrip(this, controlBar,true):Ui.readerActionStrip(this, controlBar);
        root.addView(commandScroll,new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));

        if(VoiceCorrectionLevel.nativeDashboard()&&MURAJAAH_ACTIVE.equals(mode)){
            bottomVoiceCorrection=new FrameLayout(this);
            bottomVoiceCorrection.setVisibility(View.GONE);
            root.addView(bottomVoiceCorrection,new LinearLayout.LayoutParams(-1,-2));
            sideVoiceCorrection=new FrameLayout(this);
            sideVoiceCorrection.setVisibility(View.GONE);
            LinearLayout consultation=Ui.row(this);
            consultation.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            consultation.setBackgroundColor(Ui.PAPER);
            consultation.addView(root,new LinearLayout.LayoutParams(0,-1,58f));
            consultation.addView(sideVoiceCorrection,new LinearLayout.LayoutParams(0,-1,42f));
            setContentView(consultation);
            Ui.respectSystemBars(this, consultation, 0, 0, 0, 0);
        }else{
            setContentView(root);
            Ui.respectSystemBars(this, root, 0, 0, 0, 0);
        }
    }

    private void voiceNotice(){
        Toast.makeText(this,R.string.voice_error,Toast.LENGTH_SHORT).show();
    }
    private void voiceNotice(String code){
        if(code==null||code.isEmpty()){voiceNotice();return;}
        Toast.makeText(this,OfflineTilawa.errorMessage(this,code),Toast.LENGTH_LONG).show();
    }

    private boolean structuredVoiceMode(){
        // Official Hikma scope: active review and masked free reading only.
        // Keep historical experimental engines isolated; do not change Hifz receipts.
        if(BuildConfig.TAJWEEDFORMER_ENABLED)return false;
        if(VoiceCorrectionLevel.nativeDashboard())return false;
        return SABQI.equals(mode)||SABQI_TODAY_REVIEW.equals(mode)||ITQAN.equals(mode)
            ||RECENT_SABQI_REVIEW.equals(mode)||LEARNING_CONSOLIDATION.equals(mode)
            ||CONSOLIDATION_FINAL.equals(mode)||LEARNING_FINAL.equals(mode)||POST_FINAL_RECALL.equals(mode);
    }

    private String voiceSessionId(){
        if(sessionDate==null)return null;
        if(structuredVoiceMode())return "structured|"+mode+"|"+sessionDate;
        return activeSlot==null?null:ActiveAidSession.session(sessionDate,activeSlot);
    }

    private void reloadVoiceReports(){
        String session=voiceSessionId();
        if(session==null)return;
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!BuildConfig.TAJWEEDFORMER_CARRYOVER){
            // Until a final V4 result exists, no older voice journal can drive
            // markers or the navigation lock for this engine's current take.
            voiceReports=Collections.emptyList();
            refreshQuickVoiceMarkers();
            return;
        }
        java.util.ArrayList<RecitationJournal.Event> reports=new java.util.ArrayList<>();
        for(RecitationJournal.Event e:new RecitationJournalStore(this).events())
            if(e.type==RecitationJournal.Type.REPORT&&e.session.equals(session)&&e.origin==RecitationJournal.Origin.VOICE)
                reports.add(e);
        voiceReports=reports;
        if(voiceReportButton!=null){
            if(MURAJAAH_ACTIVE.equals(mode)&&!BuildConfig.PHONETIC_ENABLED){
                refreshQuickVoiceMarkers();
            }else{
                boolean recorded=new VoiceTakeStore(this).hasAnyRecording();
                voiceReportButton.setVisibility(OfflineTilawa.assetsAvailable(this)||!reports.isEmpty()||recorded?View.VISIBLE:View.GONE);
            }
        }
    }

    private List<RecitationJournal.Event> voiceFeedbackReports(){
        return voiceController!=null&&voiceController.busy()?voiceReports:
            VoiceQuickReview.withDeferred(this,voiceReports,currentPage,"ACTIVE_REVIEW");
    }
    private void refreshQuickVoiceMarkers(){
        if(!MURAJAAH_ACTIVE.equals(mode)||mushaf==null||correctionState!=null||BuildConfig.PHONETIC_ENABLED)return;
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&!BuildConfig.TAJWEEDFORMER_CARRYOVER){
            VoiceQuickReview.unassessedAction(voiceReportButton,voiceController!=null&&voiceController.busy(),
                voicePageUnassessed&&voiceReviewedFolio==currentPage);
            return;
        }
        try{
            List<RecitationJournal.Event> pending=VoiceQuickReview.combined(this,VoiceQuickReview.pending(this,voiceFeedbackReports()),voicePreview);
            boolean busy=voiceController!=null&&voiceController.busy();
            if(nativeActivePageReview())pending.removeIf(e->e.word.page!=currentPage||busy&&VoiceQuickReview.deferred(this,e));
            VoiceQuickReview.counter(voiceReportButton,pending,voiceExerciseStarted||busy
                ||VoiceCorrectionLevel.nativeDashboard()&&(!pending.isEmpty()||!voiceReports.isEmpty()||new VoiceTakeStore(this).latestFinalizedNativeReview(voiceSessionId())!=null),
                !busy&&!voicePageUnassessed&&voiceReviewedFolio==currentPage);
            if(voiceQuickReview!=null)voiceQuickReview.hideDuplicateBadgeCount(voiceReportButton);
            if(VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null&&voiceQuickReview.open()){
                voiceQuickReview.contextualPageShown(currentPage);
            }else if(voiceDisplayedPage==currentPage)VoiceQuickReview.markers(mushaf,currentPage,pending,null,VoiceCorrectionLevel.nativeDashboard(),Collections.emptyMap());
        }catch(RuntimeException invalid){
            if(VoiceCorrectionLevel.nativeDashboard()&&voiceReportButton!=null&&voiceExerciseStarted){
                voiceReportButton.setVisibility(View.VISIBLE);voiceReportButton.setEnabled(true);
            }
            android.util.Log.w("HaafidhVoice","Active review marker refresh failed");
        }
    }
    private void openActiveVoiceIndex(){
        if(voiceQuickReview!=null&&voiceQuickReview.open()){voiceQuickReview.openIndex();return;}
        if(voiceController!=null&&voiceController.busy())pauseActiveForBilan(null,true);
        else openQuickVoiceReview(null,true);
    }
    private void openQuickVoiceReview(String id){openQuickVoiceReview(id,false);}
    private void openQuickVoiceReview(String id,boolean index){
        if(index&&voiceQuickReview!=null&&voiceQuickReview.open()){voiceQuickReview.openIndex();return;}
        if(VoiceCorrectionLevel.nativeDashboard()&&(!MURAJAAH_ACTIVE.equals(mode)||correctionState!=null
                ||sideVoiceCorrection==null))return;
        try{
            reloadVoiceReports();
            if(voiceQuickReview==null)voiceQuickReview=new VoiceQuickReview(this,()->{reloadVoiceReports();updateQuickVoiceBar();},()->voiceController!=null&&voiceController.busy());
            if(nativeReviewRestore!=null){
                if(java.util.Objects.equals(voiceSessionId(),nativeReviewRestore.getString("nativeReviewSession")))
                    voiceQuickReview.restorePosition(nativeReviewRestore);
                nativeReviewRestore=null;
            }
            voiceQuickReview.setActivePageReview(nativeActivePageReview(),this::onPageSwipe);
            voiceQuickReview.setActivePageUnassessed(voicePageUnassessed||nativeActivePageReview()
                &&voiceReviewedFolio!=currentPage&&!currentPageHasVoiceCorrections());
            boolean side=VoiceQuickReview.sidePanel(this);
            boolean shown=VoiceCorrectionLevel.nativeDashboard()
                ?voiceQuickReview.showContextual(voiceFeedbackReports(),currentPage,id,voicePreview,voiceSessionId(),
                    side?sideVoiceCorrection:bottomVoiceCorrection,mushaf,voiceMicButton,side)
                :voiceQuickReview.show(voiceReports,currentPage,id,voicePreview,voiceSessionId());
            if(shown&&VoiceCorrectionLevel.nativeDashboard()){
                voiceQuickReview.hideDuplicateBadgeCount(voiceReportButton);
                updateQuickVoiceBar();
            }
            if(shown&&index)voiceQuickReview.openIndex();
            if(!shown){
                if(VoiceCorrectionLevel.nativeDashboard()){voiceNotice();return;}
                if(voiceController!=null&&voiceController.paused())new android.app.AlertDialog.Builder(this).setTitle(R.string.voice_report)
                    .setMessage(R.string.voice_interim_empty).setPositiveButton(android.R.string.ok,null).show();
                else voiceReviewDialog.show(voiceReports,voiceSessionId());
            }
        }catch(RuntimeException invalid){voiceNotice();}
    }
    private void pauseActiveForBilan(String id){pauseActiveForBilan(id,false);}
    private void pauseActiveForBilan(String id,boolean index){pauseActiveForBilan(id,index,null);}
    private void pauseActiveForBilan(String id,boolean index,org.json.JSONArray choices){
        if(voiceController==null||!voiceController.busy()){openQuickVoiceReview(id,index);return;}
        if(!voiceController.pauseForReview(()->{
            if(!sessionResumed||sessionCompleted||isFinishing()||isDestroyed())return;
            voiceStatus.setText(R.string.voice_state_paused);
            Ui.setButtonIcon(voiceMicButton,R.drawable.ic_ui_voice_mic);
            Ui.setIconDescription(voiceMicButton,getString(R.string.voice_resume));
            try{voicePreview=voiceController.interimReports();}catch(Exception invalid){android.util.Log.w("HaafidhVoice","Drained interim report unavailable",invalid);}
            updateQuickVoiceBar();openQuickVoiceReview(id,index);
            if(choices!=null&&voiceQuickReview!=null&&voiceQuickReview.open())voiceQuickReview.onVoiceRailTap(choices);
        }))voiceNotice();
    }
    private void finishQuickVoice(){
        if(voiceController==null||!voiceController.busy())return;
        if(nativeActivePageReview()){finalizeVoicePage(false);return;}
        // An explicit stop remains available, independently of page advancement.
        // Explicit stop opens finalized pending reports, not a paused preview.
        reviewAfterExplicitVoiceStop=!BuildConfig.PHONETIC_ENABLED;
        voiceStatus.setText(R.string.voice_state_finishing);voiceController.stop();
    }
    @Override public void onVoiceRailTap(org.json.JSONArray ids){
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER||!(nativeActivePageReview()&&!BuildConfig.PHONETIC_ENABLED))return;
        if(voiceQuickReview==null||!voiceQuickReview.open()){
            if(voiceController!=null&&voiceController.busy()){pauseActiveForBilan(null,false,ids);return;}
            openQuickVoiceReview(null);
        }
        if(voiceQuickReview!=null&&voiceQuickReview.open())voiceQuickReview.onVoiceRailTap(ids);
    }
    @Override public void onVoiceMarkerTap(String id){
        if(VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null&&voiceQuickReview.open()){
            voiceQuickReview.onVoiceMarkerTap(id);return;
        }
        if(!MURAJAAH_ACTIVE.equals(mode)||BuildConfig.PHONETIC_ENABLED)return;
        if(voiceController!=null&&voiceController.busy()){
            for(RecitationJournal.Event e:VoiceQuickReview.combined(this,VoiceQuickReview.pending(this,voiceReports),voicePreview))
                if(e.id.equals(id)&&e.word.page==currentPage){pauseActiveForBilan(id);return;}
            return;
        }
        for(RecitationJournal.Event e:VoiceQuickReview.pending(this,voiceFeedbackReports()))
            if(e.id.equals(id)&&e.word.page==currentPage){openQuickVoiceReview(id);return;}
    }
    private void updateQuickVoiceBar(){
        if(!MURAJAAH_ACTIVE.equals(mode)||activeVoiceActions==null||voiceMicButton==null||actions==null||correctionState!=null||BuildConfig.PHONETIC_ENABLED)return;
        boolean busy=voiceController!=null&&voiceController.busy();
        boolean reviewOpen=VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null&&voiceQuickReview.open();
        voiceMicButton.setVisibility(reviewOpen&&!busy?View.GONE:View.VISIBLE);
        if(voiceAidButton!=null)voiceAidButton.setVisibility(View.GONE);
        if(voiceStopButton!=null)voiceStopButton.setVisibility(busy?View.VISIBLE:View.GONE);
        refreshQuickVoiceMarkers();
        for(int i=0;i<actions.getChildCount();i++){
            View child=actions.getChildAt(i);if(child==activeVoiceActions)continue;
            if(child instanceof LinearLayout&&((LinearLayout)child).getChildCount()==1){
                View b=((LinearLayout)child).getChildAt(0);
                 boolean jump=getString(R.string.review_next_corpus_passage).contentEquals(b.getContentDescription()==null?"":b.getContentDescription())
                    ||getString(R.string.review_previous_corpus_passage).contentEquals(b.getContentDescription()==null?"":b.getContentDescription());
                // Restore Hikma corpus navigation when capture and correction are closed.
                child.setVisibility(busy||reviewOpen||(!VoiceCorrectionLevel.nativeDashboard()&&jump)||b==revealButton?View.GONE:View.VISIBLE);
            }
        }
        if(generalAudioButton!=null)generalAudioButton.setVisibility(busy||reviewOpen?View.GONE:View.VISIBLE);
        updateDiscriminantAction();
    }

    /** Offer the consolidated report only after a successful active-review receipt.
     * The receipt is already committed; dismissing the report never creates a fragility.
     * A live or draining recorder must finish writing its evidence first. */
    private void requestFinalVoiceReview(){
        if(VoiceCorrectionLevel.nativeDashboard()){
            try{reloadVoiceReports();}catch(RuntimeException e){voiceNotice();}
            return;
        }
        if(!MURAJAAH_ACTIVE.equals(mode)||voiceReviewDialog==null||standaloneFragility)return;
        pendingFinalVoiceReview=voiceSessionId();
        if(voiceHost!=null)voiceHost.post(this::maybeShowFinalVoiceReview);
    }

    private void maybeShowFinalVoiceReview(){
        if(pendingFinalVoiceReview==null||!sessionResumed||!sessionCompleted
                ||isFinishing()||isDestroyed()||voiceReviewDialog==null
                ||(voiceController!=null&&voiceController.busy()))return;
        String session=pendingFinalVoiceReview;
        if(!session.equals(voiceSessionId())){pendingFinalVoiceReview=null;return;}
        try{
            reloadVoiceReports();
            RecitationJournal.Snapshot snapshot=new RecitationJournalStore(this).snapshot(java.time.Instant.now());
            boolean unresolved=false;
            for(RecitationJournal.Event e:VoiceCorrectionLevel.displayed(this,voiceReports)){
                RecitationJournal.Verdict verdict=snapshot.verdicts.get(e.id);
                if(verdict==RecitationJournal.Verdict.SIGNALLED||verdict==RecitationJournal.Verdict.UNCERTAIN){
                    unresolved=true;break;
                }
            }
            pendingFinalVoiceReview=null;
            if(unresolved){if(!BuildConfig.PHONETIC_ENABLED)openQuickVoiceReview(null);else voiceReviewDialog.show(voiceReports,session);}
        }catch(RuntimeException invalid){pendingFinalVoiceReview=null;voiceNotice();}
    }

    private java.util.Set<RecitationJournal.Word> eligibleAidWords(int page){
        java.util.Set<RecitationJournal.Word> out=new java.util.LinkedHashSet<>();
        if(!voiceAidEnabled||murajaahPlan==null||!activeAyahThemesReady)return out;
        java.util.Set<VerseRef> eligible=new java.util.HashSet<>(murajaahPlan.traversalVerses);
        java.util.Map<RecitationJournal.Word,Integer> due=new RecitationJournalStore(this)
            .snapshot(java.time.Instant.now()).assistance;
        java.util.Set<String> existing=new java.util.HashSet<>();
        for(int i=0;i<activePageLandmarks.length();i++)existing.add(activePageLandmarks.optJSONArray(i).toString());
        for(int i=0;i<activePageAmorces.length();i++){
            org.json.JSONObject cue=activePageAmorces.optJSONObject(i);
            org.json.JSONArray boxes=cue==null?null:cue.optJSONArray("boxes");
            if(boxes!=null)for(int j=0;j<boxes.length();j++)existing.add(boxes.optJSONArray(j).toString());
        }
        for(WordGeometryRepository.WordBox b:WordGeometryRepository.shared(this).wordsForPage(page)){
            RecitationJournal.Word word=new RecitationJournal.Word(page,b.surah,b.ayah,b.word);
            if(due.containsKey(word)&&eligible.contains(new VerseRef(b.surah,b.ayah))
                    &&!existing.contains(b.boxJson().toString()))out.add(word);
        }
        return out;
    }

    private org.json.JSONArray combinedVoiceBoxes(int page,java.util.Set<RecitationJournal.Word> aid){
        org.json.JSONArray out=new org.json.JSONArray();
        java.util.Set<String> seen=new java.util.HashSet<>();
        for(int i=0;i<activePageLandmarks.length();i++){
            org.json.JSONArray box=activePageLandmarks.optJSONArray(i);
            if(box!=null&&seen.add(box.toString()))out.put(box);
        }
        for(WordGeometryRepository.WordBox b:WordGeometryRepository.shared(this).wordsForPage(page)){
            if(aid.contains(new RecitationJournal.Word(page,b.surah,b.ayah,b.word))){
                org.json.JSONArray box=b.boxJson();if(seen.add(box.toString()))out.put(box);
            }
        }
        if(nativeActivePageReview()){
            java.util.Set<RecitationJournal.Word> reveal=new java.util.HashSet<>(voicePageCovered);
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER||voiceController==null||!voiceController.busy())
            for(RecitationJournal.Event e:voiceReports)
                if(e.word.page==page&&(VoiceCorrectionLevel.neutral(e)||
                        VoiceCorrectionLevel.diagnosticFor(e)!=null&&!VoiceFaultProfile.allows(VoiceFaultProfile.read(this),e)))reveal.add(e.word);
            for(WordGeometryRepository.WordBox b:WordGeometryRepository.shared(this).wordsForPage(page))
                if(reveal.contains(new RecitationJournal.Word(page,b.surah,b.ayah,b.word))){
                    org.json.JSONArray box=b.boxJson();if(seen.add(box.toString()))out.put(box);
                }
        }
        if(voiceController!=null){
            org.json.JSONArray observed=voiceController.visibleBoxes(page);
            for(int i=0;i<observed.length();i++){
                org.json.JSONArray box=observed.optJSONArray(i);
                if(box!=null&&seen.add(box.toString()))out.put(box);
            }
        }
        return out;
    }

    private void updateVoiceBoxes(){
        if(!MURAJAAH_ACTIVE.equals(mode)||activeSlot==null||!activeAyahThemesReady
                ||voiceDisplayedPage!=currentPage||sessionCompleted||correctionState!=null
                ||mushaf==null||(!voiceAidEnabled&&voiceController==null&&!nativeActivePageReview()))return;
        try{
            org.json.JSONArray boxes=combinedVoiceBoxes(currentPage,voicePaintedAid);
            String encoded=boxes.toString();
            if(!encoded.equals(voiceLastBoxes)){voiceLastBoxes=encoded;mushaf.setPageLandmarkBoxes(boxes);}
        }catch(RuntimeException invalid){voiceNotice();}
    }

    private void toggleVoiceAid(){
        if(sessionCompleted||correctionState!=null||murajaahPlan==null)return;
        voiceAidEnabled=!voiceAidEnabled;
        voiceAidButton.setSelected(voiceAidEnabled);
        Ui.setIconDescription(voiceAidButton,getString(voiceAidEnabled?R.string.voice_assistance_disable:R.string.voice_assistance));
        showCurrent(); // atomic boot with exact additional word holes
    }

    private boolean reviewAfterExplicitVoiceStop;
    // Page turns in native active review are exclusively explicit user actions.
    private boolean voicePageFinalizing;
    private int voiceReviewedFolio=-1;
    private boolean voiceRestartOnPaint;
    private boolean voiceBoundaryStop;
    private boolean voiceRequestedPageEnd;
    private boolean voicePageUnassessed;
    private int voiceDeferredReviewFolio=-1;
    private final java.util.Set<RecitationJournal.Word> voicePageCovered=new java.util.LinkedHashSet<>();

    private boolean nativeActivePageReview(){
        return (VoiceCorrectionLevel.nativeDashboard()||BuildConfig.TAJWEEDFORMER_ENABLED)&&MURAJAAH_ACTIVE.equals(mode)&&correctionState==null&&!sessionCompleted;
    }

    private boolean currentPageHasVoiceCorrections(){
        for(RecitationJournal.Event event:VoiceQuickReview.pending(this,voiceReports))
            if(event.word.page==currentPage)return true;
        return false;
    }

    private boolean currentPageHasBlockingVoiceCorrections(){
        for(RecitationJournal.Event event:VoiceQuickReview.blockingPending(this,voiceReports))
            if(event.word.page==currentPage)return true;
        return false;
    }

    private void finalizeVoicePage(boolean requestedPageEnd){
        if(voicePageFinalizing||voiceController==null||!voiceController.busy())return;
        voicePageFinalizing=true;
        voiceRequestedPageEnd=requestedPageEnd;
        voiceReviewedFolio=currentPage;
        voiceStatus.setText(R.string.voice_state_finishing);
        voiceController.finishPage(requestedPageEnd);
        if(!voiceController.busy())voicePageFinalizing=false;
    }

    /** A swipe is a request to finish the current page first, not permission to skip its review. */
    private boolean allowVoicePageTurn(){return allowVoicePageTurn(1);}

    private boolean allowVoicePageTurn(int delta){
        if(!nativeActivePageReview())return true;
        VoicePageReviewPolicy.Turn decision;
        try{
            decision=VoicePageReviewPolicy.pageTurn(voicePageFinalizing,voiceController!=null&&voiceController.busy(),
                ()->{reloadVoiceReports();return currentPageHasBlockingVoiceCorrections();},voicePageUnassessed);
        }catch(RuntimeException invalid){voiceNotice();return false;}
        if(decision==VoicePageReviewPolicy.Turn.WAIT)return false;
        if(decision==VoicePageReviewPolicy.Turn.FINISH_CAPTURE){finalizeVoicePage(true);return false;}
        if(decision==VoicePageReviewPolicy.Turn.TREAT_WORDS){
            if(voiceQuickReview==null||!voiceQuickReview.open())openQuickVoiceReview(null);
            android.widget.Toast.makeText(this,R.string.voice_page_corrections_required,android.widget.Toast.LENGTH_SHORT).show();
            return false;
        }
        if(decision==VoicePageReviewPolicy.Turn.REPEAT_PASSAGE){
            // Closing the prompt lets the user return to the current folio.
            new AlertDialog.Builder(this).setMessage(BuildConfig.TAJWEEDFORMER_ENABLED?R.string.voice_v4_page_unassessed:R.string.voice_page_no_match)
                .setPositiveButton(R.string.voice_new_take,(dialog,which)->{
                    if(voiceQuickReview!=null)voiceQuickReview.close();
                    if(!BuildConfig.TAJWEEDFORMER_CARRYOVER){voiceNextSegment=null;voiceManualBrowse=true;}
                    startActiveVoice(-1);
                }).setNegativeButton(R.string.ui_close,(dialog,which)->{
                    if(voiceQuickReview!=null)voiceQuickReview.close();
                }).show();
            return false;
        }
        voiceRestartOnPaint=delta==1&&voiceReviewedFolio==currentPage;
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&voiceSessionId()!=null)
            activeVoiceReviewPreferences().edit().remove(voiceSessionId()).apply();
        voiceReviewedFolio=-1;
        voicePageCovered.clear();
        voiceManualBrowse=true;
        voiceNextSegment=null;
        return true;
    }

    private android.content.SharedPreferences activeVoiceReviewPreferences(){
        return getSharedPreferences("haafidh-active-voice-review",MODE_PRIVATE);
    }

    private void saveActiveVoiceReview(){
        String session=voiceSessionId();
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER||!nativeActivePageReview()||session==null)return;
        try{
            org.json.JSONObject state=new org.json.JSONObject().put("folio",currentPage)
                .put("unassessed",voicePageUnassessed||voicePageFinalizing);
            if(voiceNextSegment!=null)state.put("segment",voiceNextSegment.toString());
            activeVoiceReviewPreferences().edit().putString(session,state.toString()).apply();
        }catch(org.json.JSONException impossible){throw new IllegalStateException(impossible);}
    }

    private void restoreActiveVoiceReview(){
        String session=voiceSessionId();
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER||!nativeActivePageReview()||session==null||murajaahPlan==null)return;
        String raw=activeVoiceReviewPreferences().getString(session,null);
        if(raw==null)return;
        try{
            org.json.JSONObject state=new org.json.JSONObject(raw);
            int folio=state.getInt("folio");
            if(murajaahPlan.traversalVerses.stream().noneMatch(verse->geometry.pageForVerse(verse)==folio))return;
            currentPage=folio;
            voiceReviewedFolio=folio;
            voicePageUnassessed=state.getBoolean("unassessed");
            voiceExerciseStarted=true;
            for(VerseRef verse:murajaahPlan.traversalVerses)
                if(geometry.pageForVerse(verse)==folio&&verse.toString().equals(state.optString("segment"))){
                    voiceNextSegment=verse;
                    voiceManualBrowse=false;
                    break;
                }
        }catch(org.json.JSONException invalid){
            voiceReviewedFolio=currentPage;
            voicePageUnassessed=true;
        }
    }

    private void requestVoiceInterim(){
        if(voiceInterimRequested||voiceController==null)return;
        Runnable ready=()->{
            voiceInterimRequested=false;
            if(!sessionResumed||isFinishing()||sessionCompleted||!voiceController.paused())return;
            try{
                int reached=voiceController.lastReachedPage();
                int page=reached>0?reached:currentPage;
                java.util.Set<Integer> observed=voiceController.observedPages();
                java.util.List<RecitationJournal.Event> interim=voiceController.interimReports();
                page=VoiceReviewDialog.initialInterimPage(interim,observed,page);
                voiceStatus.setText(R.string.voice_state_paused);
                if(voiceMicButton!=null){
                    Ui.setButtonIcon(voiceMicButton,BuildConfig.PHONETIC_ENABLED?R.drawable.ic_ui_resume:R.drawable.ic_ui_voice_mic);
                    Ui.setIconDescription(voiceMicButton,getString(R.string.voice_resume));
                }
                voiceReviewDialog.showInterim(interim,observed,page,
                    ()->{
                        if(sessionResumed&&!sessionCompleted){
                            voiceController.resumeAfterReview();
                            voiceStatus.setText(R.string.voice_preparing);
                            if(voiceMicButton!=null){
                                Ui.setButtonIcon(voiceMicButton,R.drawable.ic_ui_stop);
                                Ui.setIconDescription(voiceMicButton,getString(R.string.voice_finish));
                            }
                        }
                    },()->{reviewAfterExplicitVoiceStop=!BuildConfig.PHONETIC_ENABLED&&!VoiceCorrectionLevel.nativeDashboard();voiceStatus.setText(R.string.voice_state_finishing);voiceController.stop();});
            }catch(Exception invalid){voiceNotice();}
        };
        if(voiceController.paused()){ready.run();return;}
        voiceInterimRequested=true;
        if(!voiceController.pauseForReview(ready))voiceInterimRequested=false;
    }

    private void openStructuredVoiceReport(){
        if(voiceReviewDialog==null)return;
        if(voiceController!=null&&voiceController.busy()){
            voiceController.stop();return;
        }
        try{reloadVoiceReports();voiceReviewDialog.show(voiceReports,voiceSessionId());}
        catch(RuntimeException invalid){voiceNotice();}
    }

    private boolean settleStructuredVoice(){
        if(!structuredVoiceMode()||voiceController==null||!voiceController.busy())return true;
        clearStructuredVoiceDisplay();
        voiceController.stop();
        return false; // explicit second tap after the recording is drained
    }

    private void toggleStructuredVoice(){
        if(resumeSuspendedVoice())return;
        if(!settleStructuredVoice())return;
        if(!sessionResumed||sessionCompleted||sessionRenderFailed||annotationEnabled
                ||voiceDisplayedPage!=currentPage||currentLineIds.isEmpty()||repActionLocked
                ||prefs.isJoker(HifzClock.today())&&JokerSessionPolicy.suspended(mode)){
            voiceNotice();return;
        }
        try{
            final int folio=currentPage;
            final java.util.List<String> owned=new ArrayList<>(currentLineIds);
            owned.retainAll(geometry.lineIdsOnPage(folio));
            List<VerseRef> route=new ArrayList<>(ActiveVoicePassage.completeVerses(geometry,owned));
            if(!currentSelection.isEmpty())route.retainAll(currentSelection);
            if(route.isEmpty()){voiceNotice();return;}
            final String recoverySession=voiceSessionId();
            List<Integer> starts=new ArrayList<>();
            List<String> labels=new ArrayList<>();
            int recovered=new VoiceTakeStore(this).recoveryIndex(recoverySession,folio,route,
                WordGeometryRepository.shared(this));
            if(recovered>=0){
                starts.add(recovered);
                labels.add(getString(R.string.voice_resume_verse,route.get(recovered).toString()));
            }
            for(int i=0;i<route.size();){
                VoiceSegmentPlan segment=VoiceSegmentPlan.at(route,i);
                starts.add(i);labels.add(route.get(i)+" — "+route.get(segment.last));i=segment.last+1;
            }
            new AlertDialog.Builder(this).setTitle(R.string.voice_microphone)
                .setItems(labels.toArray(new String[0]),(d,i)->{
                    if(sessionResumed&&!sessionCompleted&&folio==currentPage
                            &&java.util.Objects.equals(recoverySession,voiceSessionId())
                            &&voiceDisplayedPage==folio&&currentLineIds.containsAll(owned))
                        startStructuredVoice(route,starts.get(i),folio,recovered>=0&&i==0);
                }).setNegativeButton(android.R.string.cancel,null).show();
        }catch(RuntimeException invalid){voiceNotice();}
    }

    private void startStructuredVoice(List<VerseRef> route,int index,int page,boolean recover){
        try{
            if(!settleStructuredVoice()||annotationEnabled||sessionCompleted)return;
            ActiveVoicePassage passage=ActiveVoicePassage.createAt(geometry,WordGeometryRepository.shared(this),route,index);
            java.util.Set<RecitationJournal.Word> hints=mushaf.voicePreVisible(passage.scope,page);
            closeAudio();
            if(voiceReviewDialog!=null)voiceReviewDialog.closeAudio();
            if(voiceController==null)voiceController=new ActiveVoiceController(this,voiceHost,new ActiveVoiceController.Host(){
                @Override public void lifecyclePaused(){showSuspendedVoice();}
                @Override public void captureStarted(){
                    voiceStatus.setText(R.string.voice_listening);
                    voiceStatus.setVisibility(View.VISIBLE);
                    if(voiceMicButton!=null)Ui.setIconDescription(voiceMicButton,getString(R.string.voice_listening));
                    if(sessionResumed)Toast.makeText(HifzSessionActivity.this,R.string.voice_listening,Toast.LENGTH_SHORT).show();
                }
                @Override public void recordingChanged(boolean recording){
                    voiceStatus.setText(recording?R.string.voice_preparing:R.string.voice_microphone);
                    voiceStatus.setVisibility(recording?View.VISIBLE:View.GONE);
                    if(voiceMicButton!=null){
                        voiceMicButton.setSelected(recording);
                        Ui.setButtonIcon(voiceMicButton,recording?R.drawable.ic_ui_stop:R.drawable.ic_ui_voice_mic);
                        Ui.setIconDescription(voiceMicButton,getString(recording?R.string.voice_finish:R.string.voice_microphone));
                    }
                    if(voiceReportButton!=null&&recording)voiceReportButton.setVisibility(View.VISIBLE);
                    if(!recording){clearStructuredVoiceDisplay();reloadVoiceReports();}
                    else updateStructuredVoiceBoxes();
                }
                @Override public void displayChanged(int ignored){updateStructuredVoiceBoxes();}
                @Override public void reportAvailable(List<RecitationJournal.Event> reports){reloadVoiceReports();}
                @Override public void failure(){reloadVoiceReports();voiceNotice(voiceController.failureCode());}
            });
            voiceLastBoxes="";
            structuredVoicePage=page;
            Toast.makeText(this,R.string.voice_preparing,Toast.LENGTH_SHORT).show();
            VoicePauseCheckpoint saved=recover?new VoiceTakeStore(this).recoveryCheckpoint(voiceSessionId(),page,route,WordGeometryRepository.shared(this)):null;
            if(recover&&(saved==null||saved.resumeIndex(route,page)!=index)){voiceNotice("RECOVERY_CHANGED");return;}
            voiceController.start(passage,hints,voiceSessionId(),mode,saved==null?null:saved.beforeResume(route,index));
        }catch(Exception invalid){voiceNotice("PASSAGE_START");}
    }

    private void clearStructuredVoiceDisplay(){
        structuredVoicePage=-1;
        voiceLastBoxes="";
        if(mushaf!=null&&voiceDisplayedPage==currentPage)
            mushaf.setVoiceWordBoxes(currentPage,new org.json.JSONArray());
    }

    private void updateStructuredVoiceBoxes(){
        if(!structuredVoiceMode()||mushaf==null||voiceController==null||!sessionResumed
                ||structuredVoicePage!=currentPage||voiceDisplayedPage!=currentPage||isFinishing()||isDestroyed())return;
        org.json.JSONArray boxes=voiceController.visibleBoxes(currentPage);
        String encoded=boxes.toString();
        if(!encoded.equals(voiceLastBoxes)){
            voiceLastBoxes=encoded;mushaf.setVoiceWordBoxes(currentPage,boxes);
        }
    }

    /** Catch up one physical folio at a time, only after the prior folio painted.
     * Fast Tracker callbacks cannot skip the render handshake or reverse the Mushaf.
     */
    private void followActiveVoicePage(){
        if(VoiceCorrectionLevel.nativeDashboard()||BuildConfig.TAJWEEDFORMER_ENABLED)return;
        if(!MURAJAAH_ACTIVE.equals(mode)||voiceController==null||!voiceController.tracking()
                ||!sessionResumed||sessionCompleted||correctionState!=null||voiceManualBrowse
                ||voiceDisplayedPage!=currentPage)return;
        if(voiceController.lastReachedPage()>currentPage)goPage(1);
    }

    private boolean resumeSuspendedVoice(){
        if(voiceController==null||!voiceController.suspendedForLifecycle())return false;
        if(!sessionResumed||sessionCompleted||correctionState!=null)return true;
        closeAudio();
        voiceController.requestLifecycleResume(()->{
            if(!sessionResumed||isFinishing()||isDestroyed())return;
            voiceStatus.setText(R.string.voice_preparing);
            Ui.setButtonIcon(voiceMicButton,MURAJAAH_ACTIVE.equals(mode)&&!BuildConfig.PHONETIC_ENABLED?VoiceQuickReview.pauseIcon():R.drawable.ic_ui_stop);
            Ui.setIconDescription(voiceMicButton,getString(MURAJAAH_ACTIVE.equals(mode)&&!BuildConfig.PHONETIC_ENABLED?R.string.voice_pause_action:R.string.voice_finish));
        });
        return true;
    }
    private void showSuspendedVoice(){
        if(!sessionResumed||voiceController==null||!voiceController.suspendedForLifecycle())return;
        voiceStatus.setText(R.string.voice_state_paused);
        voiceStatus.setVisibility(View.VISIBLE);
        if(voiceMicButton!=null){
            Ui.setButtonIcon(voiceMicButton,BuildConfig.PHONETIC_ENABLED?R.drawable.ic_ui_resume:R.drawable.ic_ui_voice_mic);
            Ui.setIconDescription(voiceMicButton,getString(R.string.voice_resume));
        }
        // Repaint the exact existing projection, never infer or advance a word.
        voiceLastBoxes="";
        updateStructuredVoiceBoxes();updateVoiceBoxes();
    }

    private void toggleVoiceMicrophone(){
        if(!MURAJAAH_ACTIVE.equals(mode))return;
        if(VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null&&voiceQuickReview.open()){
            if(voiceController==null||!voiceController.busy())return;
            voiceQuickReview.close();
        }
        if(resumeSuspendedVoice())return;
        if(voiceController!=null&&voiceController.busy()){
            if(voiceController.paused()&&sessionResumed&&!sessionCompleted){
                voiceController.resumeAfterReview();
                voiceStatus.setText(R.string.voice_preparing);
                Ui.setButtonIcon(voiceMicButton,BuildConfig.PHONETIC_ENABLED?R.drawable.ic_ui_stop:VoiceQuickReview.pauseIcon());
                Ui.setIconDescription(voiceMicButton,getString(BuildConfig.PHONETIC_ENABLED?R.string.voice_finish:R.string.voice_pause_action));
            }else if(!BuildConfig.PHONETIC_ENABLED){
                voiceController.pauseForReview(()->{
                    if(!sessionResumed||sessionCompleted)return;
                    voiceStatus.setText(R.string.voice_state_paused);
                    Ui.setButtonIcon(voiceMicButton,BuildConfig.PHONETIC_ENABLED?R.drawable.ic_ui_resume:R.drawable.ic_ui_voice_mic);
                    Ui.setIconDescription(voiceMicButton,getString(R.string.voice_resume));
                    updateQuickVoiceBar();
                });
            }else{reviewAfterExplicitVoiceStop=false;voiceStatus.setText(R.string.voice_state_finishing);voiceController.stop();}
            return;
        }
        if(sessionCompleted||correctionState!=null||murajaahPlan==null||!activeAyahThemesReady
                ||activeSlot==null||!sessionResumed){voiceNotice("SESSION_NOT_READY");return;}
        final int folio=currentPage;
        final String recoverySession=voiceSessionId();
        final int recovered=new VoiceTakeStore(this).recoveryIndex(recoverySession,folio,
            murajaahPlan.traversalVerses,WordGeometryRepository.shared(this));
        if(recovered>=0&&!voiceManualBrowse){
            VerseRef verse=murajaahPlan.traversalVerses.get(recovered);
            new AlertDialog.Builder(this).setTitle(R.string.voice_select_passage)
                .setItems(new String[]{getString(R.string.voice_resume_verse,verse.toString()),
                    getString(R.string.voice_new_take)},(d,i)->{
                        if(sessionResumed&&!sessionCompleted&&folio==currentPage
                            &&java.util.Objects.equals(recoverySession,voiceSessionId())
                            &&murajaahPlan!=null&&recovered<murajaahPlan.traversalVerses.size()
                            &&verse.equals(murajaahPlan.traversalVerses.get(recovered)))
                            startActiveVoice(i==0?recovered:-1);
                    }).setNegativeButton(R.string.voice_cancel,null).show();
            return;
        }
        startActiveVoice(-1);
    }

    private void ensureActiveVoiceController(){
            if(voiceController==null)voiceController=new ActiveVoiceController(this,voiceHost,new ActiveVoiceController.Host(){
                @Override public void lifecyclePaused(){showSuspendedVoice();}
                @Override public void captureStarted(){
                    voiceStatus.setText(R.string.voice_live_status);
                    voiceStatus.setVisibility(View.VISIBLE);
                    if(voiceMicButton!=null)Ui.setIconDescription(voiceMicButton,getString(BuildConfig.PHONETIC_ENABLED?R.string.voice_finish:R.string.voice_pause_action));
                    updateQuickVoiceBar();
                }
                @Override public void recordingChanged(boolean recording){
                    voiceStatus.setText(recording?R.string.voice_preparing:R.string.voice_microphone);
                    voiceStatus.setVisibility(recording?View.VISIBLE:View.GONE);
                    if(voiceMicButton!=null){
                        voiceMicButton.setSelected(recording);
                        Ui.setButtonIcon(voiceMicButton,recording?R.drawable.ic_ui_stop:R.drawable.ic_ui_voice_mic);
                        Ui.setIconDescription(voiceMicButton,getString(recording?R.string.voice_finish:R.string.voice_microphone));
                    }
                    if(recording&&!BuildConfig.PHONETIC_ENABLED){
                        Ui.setButtonIcon(voiceMicButton,VoiceQuickReview.pauseIcon());
                        Ui.setIconDescription(voiceMicButton,getString(R.string.voice_pause_action));
                    }
                    if(voiceReportButton!=null&&recording&&BuildConfig.PHONETIC_ENABLED)voiceReportButton.setVisibility(View.VISIBLE);
                    if(!recording){voiceInterimRequested=false;updateVoiceBoxes();}
                    updateQuickVoiceBar();
                }
                @Override public void previewChanged(List<RecitationJournal.Event> reports){
                    voicePreview=reports;
                    if(sessionResumed&&!sessionCompleted&&correctionState==null)refreshQuickVoiceMarkers();
                }
                @Override public void displayChanged(int nextPage){
                    if(!sessionResumed||sessionCompleted||correctionState!=null)return;
                    updateVoiceBoxes();
                    followActiveVoicePage();
                }
                @Override public void nativePageBoundary(){
                    if(!nativeActivePageReview()||voiceHost==null)return;
                    final int folio=currentPage;
                    voiceHost.post(()->{if((sessionResumed||BuildConfig.TAJWEEDFORMER_CARRYOVER)
                            &&!isFinishing()&&!isDestroyed()&&currentPage==folio
                            &&voiceController!=null&&voiceController.tracking()){
                        voiceBoundaryStop=true;finalizeVoicePage(true);
                    }});
                }
                @Override public void reportAvailable(java.util.List<RecitationJournal.Event> reports){
                    boolean pageFinalized=voicePageFinalizing;
                    voicePageFinalizing=false;
                    boolean boundary=voiceBoundaryStop;voiceBoundaryStop=false;
                    if((pageFinalized||BuildConfig.TAJWEEDFORMER_CARRYOVER)&&nativeActivePageReview()){
                        voiceReviewedFolio=currentPage;
                        voicePageUnassessed=!voiceController.nativeMatched()
                            ||(BuildConfig.TAJWEEDFORMER_CARRYOVER?!voiceController.nativePageTailObserved()
                                :!voiceRequestedPageEnd&&!voiceController.nativeRangeComplete());
                        for(RecitationJournal.Word word:voiceController.nativeVisibleWords())if(word.page==currentPage)voicePageCovered.add(word);
                        try{reloadVoiceReports();updateVoiceBoxes();}catch(RuntimeException invalid){voiceNotice();}
                        final int folio=currentPage;
                        int next=voiceController.pageSegmentEnd()+1;
                        boolean hasNextOnFolio=!voicePageUnassessed&&murajaahPlan!=null&&next>0
                            &&next<murajaahPlan.traversalVerses.size()
                            &&geometry.pageForVerse(murajaahPlan.traversalVerses.get(next))==folio;
                        if(hasNextOnFolio&&(boundary||BuildConfig.TAJWEEDFORMER_CARRYOVER)){
                            voiceNextSegment=murajaahPlan.traversalVerses.get(next);
                            voiceManualBrowse=false;
                            if(BuildConfig.TAJWEEDFORMER_CARRYOVER)voicePageUnassessed=true;
                            saveActiveVoiceReview();
                            if(boundary&&(sessionResumed||!BuildConfig.TAJWEEDFORMER_CARRYOVER)){
                                voiceHost.post(()->{if(sessionResumed&&currentPage==folio&&nativeActivePageReview())startActiveVoice(-1);});
                                return;
                            }
                        }
                        saveActiveVoiceReview();
                        if(BuildConfig.TAJWEEDFORMER_CARRYOVER&&!sessionResumed)voiceDeferredReviewFolio=folio;
                        if(voiceHost!=null)voiceHost.post(()->{
                            if(sessionResumed&&!sessionCompleted&&!isFinishing()&&!isDestroyed()&&currentPage==folio)
                                openQuickVoiceReview(null);
                        });
                    }
                    int last=voiceController.completedRouteIndex();
                    if(last>=0&&murajaahPlan!=null&&!voiceManualBrowse){
                        voiceNextSegment=last+1<murajaahPlan.traversalVerses.size()
                            ?murajaahPlan.traversalVerses.get(last+1):null;
                        if(voiceNextSegment!=null){
                        if(sessionResumed&&!sessionCompleted)
                            Toast.makeText(HifzSessionActivity.this,R.string.voice_next_segment,Toast.LENGTH_SHORT).show();
                        }
                    }
                    try{reloadVoiceReports();}catch(RuntimeException invalid){voiceNotice();}
                    if(voiceHost!=null){
                        boolean explicit=reviewAfterExplicitVoiceStop;reviewAfterExplicitVoiceStop=false;
                        final String preferred=voiceQuickPreferredId;voiceQuickPreferredId=null;
                        if(explicit&&!sessionCompleted)voiceHost.post(()->{
                            if(sessionResumed&&!sessionCompleted&&!isFinishing()&&!isDestroyed()
                                    &&voiceController!=null&&!voiceController.busy()){
                                try{reloadVoiceReports();if(VoiceCorrectionLevel.nativeDashboard()||!VoiceQuickReview.pending(HifzSessionActivity.this,voiceReports).isEmpty())openQuickVoiceReview(preferred);}
                                catch(RuntimeException invalid){voiceNotice();}
                            }
                        });
                        voiceHost.post(HifzSessionActivity.this::maybeShowFinalVoiceReview);
                        // No work during live tracking and no forced end at a guessed
                        // audio boundary. Only a truly finished page may auto-open.
                        final String take=voiceController.completedTakeId();
                        final int folio=currentPage;
                        if(BuildConfig.PHONETIC_ENABLED&&take!=null&&!voiceManualBrowse)
                            voiceHost.post(()->{
                                if(sessionResumed&&!sessionCompleted&&correctionState==null
                                        &&!voiceManualBrowse&&currentPage==folio
                                        &&voiceController!=null&&!voiceController.busy()
                                        &&take.equals(voiceController.completedTakeId())
                                        &&voiceReviewDialog!=null&&!isFinishing()&&!isDestroyed()){
                                    try{voiceReviewDialog.openAutomaticPageReview(take,folio);}
                                    catch(RuntimeException invalid){/* optional; manual review remains available */}
                                }
                            });
                    }
                }
                @Override public void evaluationUnavailable(){
                    voicePageFinalizing=false;voiceBoundaryStop=false;
                    voiceReviewedFolio=currentPage;voicePageUnassessed=true;
                    if(!BuildConfig.TAJWEEDFORMER_CARRYOVER)voiceNextSegment=null;
                    saveActiveVoiceReview();
                    reviewAfterExplicitVoiceStop=false;voiceQuickPreferredId=null;
                    if(sessionResumed&&!sessionCompleted&&!isFinishing()&&!isDestroyed()){
                        voiceStatus.setText(R.string.voice_v4_page_unassessed);
                        voiceStatus.setVisibility(View.VISIBLE);
                    }
                    updateQuickVoiceBar();
                }
                @Override public void failure(){
                    voicePageUnassessed=nativeActivePageReview();
                    voicePageFinalizing=false;voiceReviewedFolio=voicePageUnassessed?currentPage:-1;
                    voiceRestartOnPaint=false;voiceBoundaryStop=false;
                    saveActiveVoiceReview();
                    reviewAfterExplicitVoiceStop=false;
                    try{reloadVoiceReports();}catch(RuntimeException ignored){}
                    voiceNotice(voiceController.failureCode());
                    if(voiceHost!=null)voiceHost.post(HifzSessionActivity.this::maybeShowFinalVoiceReview);
                }
            });
    }

    private void startActiveVoice(int recovered){
        if(sessionCompleted||correctionState!=null||murajaahPlan==null||!activeAyahThemesReady
                ||activeSlot==null||!sessionResumed||voiceController!=null&&voiceController.busy())return;
        try{
            closeAudio();
            if(voiceReviewDialog!=null)voiceReviewDialog.closeAudio();
            List<VerseRef> route=murajaahPlan.traversalVerses;
            final int recoveryFolio=currentPage;
            int continuation=recovered>=0?recovered:voiceNextSegment==null?-1:route.indexOf(voiceNextSegment);
            ActiveVoicePassage passage;
            if(nativeActivePageReview()){
                // A stored segment must never implicitly turn the Mushaf page.
                int start=-1;
                if(continuation>=0&&!voiceManualBrowse&&geometry.pageForVerse(route.get(continuation))==currentPage)start=continuation;
                else for(int i=0;i<route.size();i++)if(geometry.pageForVerse(route.get(i))==currentPage){start=i;break;}
                if(start<0)throw new IllegalArgumentException("No eligible verse on page");
                passage=ActiveVoicePassage.createPageAt(geometry,WordGeometryRepository.shared(this),route,start,currentPage);
            }else if(continuation>=0&&!voiceManualBrowse){
                passage=ActiveVoicePassage.createAt(geometry,WordGeometryRepository.shared(this),route,continuation);
                int nextPage=passage.scope.words().get(0).page;
                if(nextPage!=currentPage){
                    currentPage=nextPage;currentLineIds=applyActiveLandmarks(currentPage);showCurrent();
                }
            }else passage=ActiveVoicePassage.create(geometry,WordGeometryRepository.shared(this),route,currentPage);
            ensureActiveVoiceController();
            java.util.Set<RecitationJournal.Word> hints=new java.util.HashSet<>(voicePaintedAid);
            hints.retainAll(passage.scope.words());
            voiceManualBrowse=false;
            // Keep the exact pending segment until full supported coverage confirms completion.
            // Permission prompts, silence, partial captures and failed engines cannot consume it.
            voiceNextSegment=route.get(passage.firstRouteIndex);
            Toast.makeText(this,R.string.voice_preparing,Toast.LENGTH_SHORT).show();
            VoicePauseCheckpoint saved=recovered>=0?new VoiceTakeStore(this).recoveryCheckpoint(voiceSessionId(),recoveryFolio,route,WordGeometryRepository.shared(this)):null;
            if(recovered>=0&&(saved==null||saved.resumeIndex(route,recoveryFolio)!=recovered)){voiceNotice("RECOVERY_CHANGED");return;}
            voicePageUnassessed=BuildConfig.TAJWEEDFORMER_CARRYOVER&&nativeActivePageReview();
            saveActiveVoiceReview();
            voiceExerciseStarted=true;updateQuickVoiceBar();
            voiceController.start(passage,hints,ActiveAidSession.session(sessionDate,activeSlot),"ACTIVE_REVIEW",saved==null?null:saved.beforeResume(route,recovered));
        }catch(Exception invalid){voiceNotice("PASSAGE_START");}
    }

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(requestCode,permissions,grants);
        if(requestCode==OfflineTilawa.PERMISSION&&voiceController!=null){
            voiceController.permissionResult(grants);
            if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)
                Toast.makeText(this,R.string.voice_permission_retry,Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleAnnotationMode() {
        if(!settleStructuredVoice())return;
        annotationEnabled = !annotationEnabled;
        annotationOverlay.setDrawingEnabled(annotationEnabled);
        annotationButton.setSelected(annotationEnabled);
        Ui.setIconDescription(annotationButton,
            getString(annotationEnabled ? R.string.reading_pen_disable : R.string.reading_pen_enable));
        annotationUndoButton.setVisibility(annotationEnabled ? View.VISIBLE : View.GONE);
        annotationClearButton.setVisibility(annotationEnabled ? View.VISIBLE : View.GONE);
    }

    private void renderMode() {
        if(structuredVoiceMode()&&voiceController!=null&&voiceController.busy()){
            clearStructuredVoiceDisplay();voiceController.stop();
        }
        sessionRenderFailed = false;
        waitingForEveningLesson = false;
        timerText.setVisibility(View.VISIBLE);
        if(fragilityVersePicker!=null){fragilityVersePicker.dismiss();fragilityVersePicker=null;}
        closeAudio();
        // Amorces/page-word holes are never carried into another mode or a validation flow by
        // accident: Révision active and post-An-Nās Itqān recall opt back in explicitly.
        if (mushaf != null) { mushaf.clearSemanticCues(); mushaf.clearPageLandmarkBoxes(); }
        actions.removeAllViews();
        if(generalAudioButton!=null){
            if(generalAudioButton.getParent()==null&&commandBar!=null)commandBar.addView(generalAudioButton);
            generalAudioButton.setVisibility(View.VISIBLE);
        }
        timerText.setTextSize(displayUsesWideLayout(this, 600) && Ui.windowShortSideDp(this) >= 600 ? 13f : 10.5f);
        timerText.setTextColor(Ui.MUTED);
        revealButton = null;
        murajaahFinishButton = null;
        awaitingValidation = false;
        unitFirstPage = 1;
        unitLastPage = 1;
        try {
            if (completeExpiredTimedSession()) { renderMode(); return; }
            if (SABQI.equals(mode)) renderSabqi();
            else if (SABQI_TODAY_REVIEW.equals(mode)) renderSabqiTodayReview();
            else if (ITQAN.equals(mode)) renderItqan();
            else if (RECENT_SABQI_REVIEW.equals(mode)) renderConsolidationCycle();
            else if (LEARNING_CONSOLIDATION.equals(mode)) renderLearningConsolidationCycle();
            else if (CONSOLIDATION_FINAL.equals(mode)) renderConsolidationFinalReview();
            else if (LEARNING_FINAL.equals(mode)) renderLearningFinalReview();
            else if (POST_FINAL_RECALL.equals(mode)) renderPostFinalRecall();
            else if (MURAJAAH_ACTIVE.equals(mode)) renderMurajaahActive();
            else renderMurajaah();
        } catch (RuntimeException error) {
            sessionRenderFailed = true;
            sessionCompleted = true;
            clock.pause();
            android.util.Log.e("QuranHifz", "Unable to render " + mode, error);
            program.setText(getString(R.string.session_feedback_check_state, displayModeName()));
            progress.setText(R.string.session_feedback_render_error);
        }
        if (hasAuthenticClosingReceipt()) showClosingFatiha();
        updateDiscriminantAction();
    }

    private static VerseRef readAtlasVerse(Bundle state,String key){
        String value=state.getString(key);
        if(value==null)return null;
        try{String[] parts=value.split(":");return new VerseRef(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]));}
        catch(RuntimeException invalid){return null;}
    }

    private boolean canCompareRevisionVerse(VerseRef verse){
        if(!isMurajaahMode()||verse==null||geometry==null)return false;
        boolean active=MURAJAAH_ACTIVE.equals(mode);
        boolean covered=active ? verse.equals(validatedDiscriminantVerse)
            : murajaahPlan!=null&&murajaahPlan.traversalVerses.contains(verse);
        return RevisionAtlasAccess.allowed(active,sessionCompleted,
            active && activeReceiptLabel()!=null,
            AtlasDiscriminantCases.indexFor(verse.getSurah(),verse.getAyah())>=0,
            AtlasDiscriminantCases.versesOnPage(currentPage).contains(verse),covered);
    }

    /** Passive: only acquired traversal; Active: never before validated receipt. */
    private boolean canCompareCorrespondenceVerse(VerseRef verse){
        if(!isMurajaahMode()||verse==null||geometry==null)return false;
        boolean active=MURAJAAH_ACTIVE.equals(mode);
        boolean covered=active ? verse.equals(validatedCorrespondenceVerse)
            : murajaahPlan!=null&&murajaahPlan.traversalVerses.contains(verse);
        return !sessionRenderFailed&&correctionState==null&&RevisionAtlasAccess.allowed(active,sessionCompleted,
            active && activeReceiptLabel()!=null,
            !CorrespondenceCases.forVerse(verse).isEmpty(),
            !active&&CorrespondenceCases.versesOnPage(currentPage,geometry).contains(verse),covered);
    }

    @Override public void onCorrespondenceTap(VerseRef verse){
        if(!MURAJAAH.equals(mode)||!canCompareCorrespondenceVerse(verse))return;
        selectRevisionCorrespondence(verse,CorrespondenceCases.forVerse(verse));
    }

    private void openValidatedCorrespondence(){
        VerseRef verse=validatedCorrespondenceVerse;
        if(!canCompareCorrespondenceVerse(verse))return;
        selectRevisionCorrespondence(verse,CorrespondenceCases.forVerse(verse));
    }

    private void selectRevisionCorrespondence(VerseRef verse,List<CorrespondenceCases.Entry> entries){
        if(!sessionResumed||correspondenceLaunching||correspondenceSelector!=null||!canCompareCorrespondenceVerse(verse))return;
        boolean wasRunning=clock.isRunning()||correspondenceSelectorClockWasRunning;
        correspondenceSelectorVerse=verse;
        correspondenceSelectorClockWasRunning=wasRunning;
        long elapsed=clock.pause();
        if(MURAJAAH.equals(mode)){
            prefs.setElapsedFor(mode,elapsed);
            checkpointMurajaah(elapsed);
        }
        correspondenceSelector=CorrespondenceComparisonActivity.chooseCase(this,entries,entry->{
            if(!sessionResumed||!canCompareCorrespondenceVerse(verse))return false;
            correspondenceSelectorVerse=null;
            correspondenceLaunching=true;
            startActivity(new Intent(this,CorrespondenceComparisonActivity.class)
                .putExtra(CorrespondenceComparisonActivity.EXTRA_SURAH,verse.getSurah())
                .putExtra(CorrespondenceComparisonActivity.EXTRA_AYAH,verse.getAyah())
                .putExtra(CorrespondenceComparisonActivity.EXTRA_ID,entry.id)
                .putExtra(CorrespondenceComparisonActivity.EXTRA_ORIGIN,
                    MURAJAAH_ACTIVE.equals(mode)?"Révision active":"Révision passive"));
            return true;
        },opened->{
            correspondenceSelector=null;
            correspondenceSelectorVerse=null;
            correspondenceSelectorClockWasRunning=false;
            if(!opened&&wasRunning)resumeSessionClock();
        });
    }

    private void updateDiscriminantAction(){
        boolean listening=MURAJAAH_ACTIVE.equals(mode)&&!BuildConfig.PHONETIC_ENABLED
            &&(voiceController!=null&&voiceController.busy()||VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null&&voiceQuickReview.open());
        if(validatedCorrespondenceButton!=null)
            validatedCorrespondenceButton.setVisibility(
                !listening&&canCompareCorrespondenceVerse(validatedCorrespondenceVerse)?View.VISIBLE:View.GONE);
        if(discriminantButton==null)return;
        if(MURAJAAH_ACTIVE.equals(mode))discriminantVerse=validatedDiscriminantVerse;
        else if(!canCompareRevisionVerse(discriminantVerse)){
            discriminantVerse=null;
            if(MURAJAAH.equals(mode)&&murajaahPlan!=null&&!sessionCompleted)
                for(VerseRef verse:AtlasDiscriminantCases.versesOnPage(currentPage))
                    if(canCompareRevisionVerse(verse)){discriminantVerse=verse;break;}
        }
        boolean allowed=!listening&&canCompareRevisionVerse(discriminantVerse);
        discriminantButton.setVisibility(allowed?View.VISIBLE:View.GONE);
        if(allowed)Ui.setIconDescription(discriminantButton,getString(R.string.session_feedback_similarity_with_verse, discriminantVerse));
    }

    private void openRevisionDiscriminant(){
        if(!canCompareRevisionVerse(discriminantVerse))return;
        VerseRef source=discriminantVerse;
        // Pause before launching, so even launch time cannot count as revision time.
        clock.pause();
        Intent comparison=new Intent(this,AtlasDiscriminantActivity.class)
            .putExtra(AtlasDiscriminantActivity.EXTRA_SURAH,source.getSurah())
            .putExtra(AtlasDiscriminantActivity.EXTRA_AYAH,source.getAyah())
            .putExtra(AtlasDiscriminantActivity.EXTRA_ORIGIN,
                MURAJAAH_ACTIVE.equals(mode)?"Révision active":"Révision passive");
        // Active comparison stays restricted to its actually validated source verse.
        if(MURAJAAH.equals(mode))comparison.putExtra(AtlasDiscriminantActivity.EXTRA_PAGE,currentPage);
        comparison.putExtra(AtlasDiscriminantActivity.EXTRA_CASE_INDEX,
            AtlasDiscriminantCases.indexFor(source.getSurah(),source.getAyah()));
        startActivity(comparison);
    }

    @Override public void onAtlasDiscriminantTap(VerseRef verse){
        // A gutter tap is consultation only: never route through onVerseTap/checkpoint.
        if(!canCompareRevisionVerse(verse))return;
        discriminantVerse=verse;
        updateDiscriminantAction();
        openRevisionDiscriminant();
    }

    @Override protected void onSaveInstanceState(Bundle state){
        if(voiceQuickReview!=null)voiceQuickReview.saveState(state);
        state.putBoolean("voiceExerciseStarted",voiceExerciseStarted);
        if(discriminantVerse!=null)state.putString("atlasSelected",discriminantVerse.toString());
        if(validatedDiscriminantVerse!=null)state.putString("atlasValidated",validatedDiscriminantVerse.toString());
        if(validatedCorrespondenceVerse!=null)
            state.putString("correspondenceValidated",validatedCorrespondenceVerse.toString());
        if(correspondenceSelectorVerse!=null){
            state.putString("correspondenceSelectorVerse",correspondenceSelectorVerse.toString());
            state.putBoolean("correspondenceSelectorClockWasRunning",correspondenceSelectorClockWasRunning);
        }
        if (activeSlot != null) state.putString("activeSessionDate", sessionDate.toString());
        if(MURAJAAH_ACTIVE.equals(mode)&&activeSlot!=null&&!standaloneFragility){
            state.putString("voiceUiSession",ActiveAidSession.session(sessionDate,activeSlot));
            state.putBoolean("voiceAidEnabled",voiceAidEnabled);
            state.putBoolean("voiceManualBrowse",voiceManualBrowse);
            state.putInt("voiceReviewedFolio",voiceReviewedFolio);
            state.putBoolean("voicePageUnassessed",voicePageUnassessed||voicePageFinalizing);
            int[] coveredWords=new int[voicePageCovered.size()*4];int coveredIndex=0;
            for(RecitationJournal.Word word:voicePageCovered){coveredWords[coveredIndex++]=word.page;coveredWords[coveredIndex++]=word.surah;coveredWords[coveredIndex++]=word.ayah;coveredWords[coveredIndex++]=word.index;}
            state.putIntArray("voicePageCovered",coveredWords);
            if(voiceNextSegment!=null)state.putString("voiceNextSegment",voiceNextSegment.toString());
        }
        if (universalSession && ITQAN.equals(mode)) {
            state.putBoolean(STATE_ITQAN_MAINTENANCE, itqanMaintenanceSession);
            state.putString(STATE_ITQAN_DATE, sessionDate.toString());
        }
        super.onSaveInstanceState(state);
    }

    private boolean maintenanceRoute() {
        return universalSession ? itqanMaintenanceSession : prefs.usesJuzMaintenance();
    }

    /**
     * User decision: Al-Fātiḥa, whole and unmasked, is the default screen at the end of every
     * session — read to close it, never part of the Révision loop. Shown only when its page holds
     * exactly 1:1–1:7 (fail closed: otherwise the reader keeps its previous state).
     */
    /** Display-only guard: an inactive/blocked/error state is not a completed lesson.
     * Reads existing dated receipts; never creates or modifies a credit. */
    private boolean hasAuthenticClosingReceipt() {
        if (standaloneFragility || sessionRenderFailed || !sessionCompleted || awaitingValidation || correctionState!=null) return false;
        String date = sessionDate.toString();
        if (SABQI.equals(mode)) return date.equals(prefs.lastSabqiDate());
        if (SABQI_TODAY_REVIEW.equals(mode)) return date.equals(prefs.lastSabqiTodayReviewDate());
        if (ITQAN.equals(mode)) return (maintenanceRoute() ? HifzClock.today().toString() : date)
            .equals(prefs.lastItqanDate());
        if (RECENT_SABQI_REVIEW.equals(mode))
            return date.equals(prefs.lastStabilizationSnowballEveningDate());
        if (LEARNING_CONSOLIDATION.equals(mode))
            return date.equals(prefs.lastLearningSnowballEveningDate());
        if (CONSOLIDATION_FINAL.equals(mode)) return date.equals(prefs.lastRecentSabqiReviewDate());
        if (LEARNING_FINAL.equals(mode)) return date.equals(prefs.lastLearningConsolidationDate());
        if (MURAJAAH.equals(mode)) return date.equals(prefs.lastMurajaahDate());
        if (MURAJAAH_ACTIVE.equals(mode)) return activeReceiptLabel()!=null;
        // A finished post-final recall can close the reader without issuing Hifz credit.
        return POST_FINAL_RECALL.equals(mode) && postFinalRecallFinished;
    }

    private void showClosingFatiha() {
        if (mushaf == null) return;
        try {
            int page = geometry.pageForVerse(new VerseRef(1, 1));
            if (geometry.pageForVerse(new VerseRef(1, 7)) != page
                    || geometry.pageForVerse(new VerseRef(2, 1)) == page) return;
            hasShown = true;
            currentPage = page;
            currentSelection = Collections.emptyList();
            currentLineIds = Collections.emptyList();
            currentMask = 0;
            mushaf.setLandmarkLines(null, null);
            mushaf.clearSemanticCues();
            mushaf.clearPageLandmarkBoxes();
            mushaf.show(page, Collections.emptyList(), Collections.emptyList(), 0, false);
        } catch (RuntimeException unavailable) {
            android.util.Log.w("QuranHifz", "Closing Al-Fatiha unavailable", unavailable);
        }
    }

    private void renderSabqi() {
        String today = sessionDate.toString();
        if (today.equals(prefs.lastSabqiDate())) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_learning_valid);
            progress.setText(prefs.lastSabqiLabel().isEmpty() ? getString(R.string.session_feedback_block_done) : HifzDisplayVocabulary.localizedReceipt(this, prefs.lastSabqiLabel()));
            return;
        }
        int startLimit = geometry.firstLineIndex(prefs.sabqiStart());
        int endLimit = geometry.lastLineIndex(prefs.sabqiEnd());
        int cursor = prefs.sabqiLineCursor();
        if (prefs.universalProfile()) {
            UniversalLearningRoute.Span span = prefs.universalLearningRoute(geometry).at(prefs.universalLearningRangeIndex());
            if (span == null) {
                sessionCompleted = true;
                program.setText(R.string.setup_no_lesson);
                return;
            }
            startLimit = span.first;
            endLimit = span.last;
            if (cursor < startLimit) {
                cursor = startLimit;
                prefs.setSabqiLineCursor(cursor);
            }
        }
        if (cursor < 0) { cursor = startLimit; prefs.setSabqiLineCursor(cursor); }
        if (cursor < startLimit || cursor > endLimit) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_learning_cursor);
            progress.setText(QuranSurahNames.range(prefs.sabqiStart(), prefs.sabqiEnd()));
            return;
        }
        try {
            sessionDate=prefs.openSabqiLesson(geometry,sessionDate);
            sabqiLessonToken=prefs.sabqiLessonToken();
        }catch(IllegalStateException unverified) {
            sessionCompleted=false;clock.pause();
            program.setText(R.string.session_feedback_learning_resume);
            progress.setText(getString(R.string.session_old_date));
            addRoundAction(R.drawable.ic_ui_resume,getString(R.string.session_resume_action),v->restartSabqiAfterAssistance());
            return;
        }
        today=sessionDate.toString();
        sabqiBlock = prefs.frozenSabqiBlock(geometry,endLimit);
        currentPage = geometry.line(sabqiBlock.startLineIndex).page;
        unitFirstPage = currentPage;
        unitLastPage = geometry.line(sabqiBlock.endLineIndex).page;
        currentSelection = sabqiBlock.verses; currentLineIds = sabqiBlock.lineIds;
        int rep = prefs.sabqiRep();
        int target=prefs.sabqiLessonTargetReps();
        if(target<=0){
            onError(getString(R.string.session_feedback_sabqi_repeat_proof));
            return;
        }
        if (rep >= target) {
            boolean assistancePassed = prefs.sabqiLessonReadyForCredit();
            awaitingValidation = assistancePassed;
            sessionCompleted = true;
            clock.pause();
            currentMask = 0;
            program.setText(getString(R.string.sabqi_reader_title,sabqiBlock.verseLabel(),
            getResources().getQuantityString(R.plurals.today_lines,sabqiBlock.lineIds.size(),sabqiBlock.lineIds.size())));
            progress.setText(getString(assistancePassed ? R.string.itqan_reader_ready
                : R.string.itqan_reader_retry, target, prefs.sabqiAssisted()));
            showCurrent();
            if (assistancePassed) addRoundAction(R.drawable.ic_ui_validate,getString(R.string.itqan_reader_validate),v->runValidationSafely(this::validateSabqi));
            else addRoundAction(R.drawable.ic_ui_resume,getString(R.string.session_resume_action),v->restartSabqiAfterAssistance());
            if(prefs.usesSabqiRecoveryPass())
                addRoundAction(R.drawable.ic_ui_repeat,getString(R.string.itqan_reader_retry_action),v->beginSabqiFortyFiveRecovery());
            return;
        }
        sessionCompleted = false;
        currentMask = prefs.sabqiLessonMaskForNextRep(rep);
        program.setText(getString(R.string.sabqi_reader_title,sabqiBlock.verseLabel(),
            getResources().getQuantityString(R.plurals.today_lines,sabqiBlock.lineIds.size(),sabqiBlock.lineIds.size())));
        updateSabqiProgress(rep, prefs.sabqiAssisted());
        showCurrent();
        addRoundAction(R.drawable.ic_ui_repeat,getString(R.string.sabqi_repeat),v->completeSabqiRep());
        LinearLayout revealAction = Ui.roundAction(this,R.drawable.ic_ui_reveal,getString(R.string.itqan_reader_reveal),null);
        revealButton = (Button) revealAction.getChildAt(0);
        configureRevealButton(revealButton);
        actions.addView(revealAction);
        updateRevealButton();
    }

    private void updateSabqiProgress(int rep, int reveals) {
        int target=prefs.sabqiLessonTargetReps();
        progress.setText(getString(R.string.sabqi_reader_progress,Math.min(rep+1,target),target,currentMask,reveals));
        eink.local(progress, prefs);
    }

    private boolean takeRepLock() {
        if(!settleStructuredVoice())return false;
        if (repActionLocked) return false;
        repActionLocked = true;
        getWindow().getDecorView().postDelayed(() -> repActionLocked = false, 800L);
        return true;
    }

    private void completeSabqiRep() {
        if (!takeRepLock()) return;
        boolean revealed = consumeReveal();
        int rep=prefs.sabqiRep();
        int target=prefs.sabqiLessonTargetReps();
        if(target<=0 || rep>=target)return;
        int oldMask=currentMask;
        rep++; int reveals=prefs.sabqiAssisted()+(revealed?1:0);
        if(!prefs.recordSabqiRepetition(sabqiLessonToken,rep-1,revealed)){onError(getString(R.string.session_feedback_sabqi_repeat_save));return;}
        target=prefs.sabqiLessonTargetReps();
        if(target<=0){onError(getString(R.string.session_feedback_sabqi_resume_proof));return;}
        if(rep>=target){
            currentMask=0;mushaf.setMask(0);
            long elapsed=clock.pause();prefs.setElapsedFor(mode,elapsed);
            awaitingValidation=true;sessionCompleted=true;
            renderMode();return;
        }
        currentMask=prefs.sabqiLessonMaskForNextRep(rep);
        if(currentMask!=oldMask)mushaf.setMask(currentMask);
        updateRevealButton();
        if (currentPage != unitFirstPage) { currentPage = unitFirstPage; showCurrent(); }
        updateSabqiProgress(rep,reveals);
    }

    private void validateSabqi() {
        if (sabqiBlock==null || prefs.sabqiRep()<prefs.sabqiLessonTargetReps()) return;
        if (!prefs.sabqiLessonReadyForCredit()) {
            onError(getString(R.string.session_feedback_sabqi_recitation_retry));
            return;
        }
        String label="Apprentissage · "+sabqiBlock.verseLabel()+" · "
            +prefs.sabqiLessonTargetReps()+"/"+prefs.sabqiLessonTargetReps()
            +" · révélations "+prefs.sabqiAssisted();
        boolean ok = prefs.completeCurrentSabqi(sabqiBlock,sabqiLessonToken,sessionDate,dateAtSessionOpen,label);
        if (!ok) { onError(getString(R.string.session_feedback_sabqi_save)); return; }
        sessionDate=dateAtSessionOpen;
        awaitingValidation=false;
        closeClockForCompletedSession();
        mushaf.cycleCompleted();
        renderMode();
    }

    /** Explicit unsuccessful final recall: extend the *same* lesson by 5+5,
     * never issue a credit and never reset earlier earned repetitions. */
    private void beginSabqiFortyFiveRecovery() {
        if(!prefs.usesSabqiRecoveryPass()
                ||!prefs.beginSabqiRecovery(sabqiLessonToken)) {
            onError(getString(R.string.session_feedback_sabqi_resume));
            return;
        }
        awaitingValidation=false;
        sessionCompleted=false;
        clock.resume();
        renderMode();
    }

    private void restartSabqiAfterAssistance() {
        if (!prefs.restartSabqiLesson(sabqiLessonToken)) {
            onError(getString(R.string.session_feedback_learning_restart));
            return;
        }
        lastCheckpointBucket = -1L;
        clock.reset();
        prefs.setElapsedFor(mode, 0L);
        awaitingValidation = false;
        sessionCompleted = false;
        clock.resume();
        mushaf.cycleCompleted();
        renderMode();
    }


    private void renderSabqiTodayReview() {
        String today = sessionDate.toString();
        if (today.equals(prefs.lastSabqiTodayReviewDate())) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_learning_valid);
            progress.setText(prefs.lastSabqiTodayReviewLabel().isEmpty() ? getString(R.string.session_feedback_time_thirty_done) : HifzDisplayVocabulary.localizedReceipt(this, prefs.lastSabqiTodayReviewLabel()));
            return;
        }
        if (!today.equals(prefs.sabqiTodayReviewDate())) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_learning_empty);
            progress.setText(R.string.session_feedback_learning_evening_first);
            return;
        }
        int start = prefs.sabqiTodayReviewStartLine();
        int end = prefs.sabqiTodayReviewEndLine();
        if (start < 0 || end < start) throw new IllegalStateException("Bloc de reprise absent");
        GeometryRepository.FiveLineBlock block = geometry.fiveLineBlock(start);
        currentPage = geometry.line(start).page;
        unitFirstPage = currentPage;
        unitLastPage = geometry.line(end).page;
        currentSelection = block.verses;
        currentLineIds = block.lineIds;
        currentMask = 0;
        sessionCompleted = false;
        timedSessionLimitReached = PreviewConfig.timedSessionComplete(clock.elapsedMs(), targetMinutes());
        program.setText(getString(R.string.session_feedback_learning_range, block.verseLabel(),
            getResources().getQuantityString(R.plurals.today_lines, block.lineIds.size(), block.lineIds.size())));
        progress.setText(timedSessionLimitReached ? R.string.session_feedback_time_thirty_reached : R.string.session_feedback_repeat_same_lines);
        showCurrent();
        if (!timedSessionLimitReached) addRoundAction(R.drawable.ic_ui_repeat, getString(R.string.sabqi_repeat), v -> renderMode());
    }

    /**
     * How many of the week's own physical blocks a Sunday final session graduates — excluding the
     * weekly snowball's extra "continuous" unit (present whenever more than one block accumulated),
     * which repeats the same lines already counted by the blocks before it.
     */
    private static int physicalUnitCount(ConsolidationCycleEngine.Session session) {
        int groupSize = session.sessionGroupSize();
        return session.cycle().units().get(0).protocol() == ConsolidationCycleEngine.Protocol.SUNDAY_PAGE
            ? groupSize : groupSize > 1 ? groupSize - 1 : groupSize;
    }

    /** Shared plumbing for every grouped ×N repetition cycle (evening snowball or Sunday final review). */
    private void renderGroupedCycle(List<ConsolidationCycleEngine.Unit> units, ConsolidationCycleEngine.Family family,
                                     String cycleIdPrefix, String displayName, String emptyMessage,
                                     Runnable onValidate) {
        String today = sessionDate.toString();
        consolidationSession = prefs.restoreConsolidationSession(consolidationEngine, family,cycleIdPrefix+today);
        if (consolidationSession != null
                && !consolidationSession.cycle().cycleId().equals(cycleIdPrefix+today)) {
            // Cross-midnight or another final/evening session: NEVER attribute
            // repetitions from a different date to today's credits.
            throw new IllegalStateException("Séance antérieure encore ouverte : "
                +consolidationSession.cycle().cycleId()
                +". Reprendre l'ancienne séance avant une nouvelle validation.");
        }
        // A growing accumulator does not authorize discarding a legacy OPEN
        // session. Finish its exact frozen units; newly added work remains due.
        if (consolidationSession == null) {
            if (units.isEmpty()) {
                sessionCompleted = true;
                program.setText(getString(R.string.session_feedback_nothing_due, displayName));
                progress.setText(emptyMessage);
                return;
            }
            ConsolidationCycleEngine.Cycle cycle = null;
            for (int i = 0; i < units.size(); i++) {
                ConsolidationCycleEngine.Unit unit = units.get(i);
                cycle = i == 0
                    ? consolidationEngine.startCycle(cycleIdPrefix + today, family, unit)
                    : consolidationEngine.addUnit(cycle, unit);
            }
            consolidationSession = consolidationEngine.openSession(cycle, "session-" + today);
            if (!prefs.persistConsolidationSession(consolidationSession))
                throw new IllegalStateException("Impossible d’enregistrer la séance de " + displayName + " ouverte");
        }
        if (consolidationSession.readyToClose()) {
            sessionCompleted = true;
            program.setText(getString(R.string.session_feedback_ready_confirm, displayName));
            progress.setText(R.string.session_feedback_group_complete);
            addRoundAction(R.drawable.ic_ui_validate, getString(R.string.itqan_reader_validate), v -> runValidationSafely(onValidate));
            return;
        }
        int position = consolidationSession.nextUnitIndex();
        List<String> exactLineIds = ConsolidationPhysicalUnitPolicy.decodeLineUnit(
            consolidationSession.unitIds().get(position));
        List<GeometryRepository.LineMeta> physicalLines = geometry.linesForExactIds(exactLineIds);
        unitFirstPage = physicalLines.get(0).page;
        unitLastPage = physicalLines.get(physicalLines.size() - 1).page;
        currentPage = unitFirstPage;
        currentLineIds = new ArrayList<>(exactLineIds);
        currentSelection = geometry.versesOnLines(currentLineIds);
        // The page itself is one complete review unit: first fully visible, then twice
        // fully masked with exact anchors. Legacy OPEN grouped cycles are unchanged.
        ConsolidationCycleEngine.Protocol protocol=consolidationSession.cycle().units().get(position).protocol();
        boolean sundayPage=protocol==ConsolidationCycleEngine.Protocol.SUNDAY_PAGE;
        boolean maskedMaintien=protocol==ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED;
        currentMask = maskedMaintien || (sundayPage && consolidationSession.donePerStage()>0) ? 100 : 0;
        // A grouped-cycle unit is a frozen physical-line window, never a freshly reconstructed
        // verse range. showCurrent() applies the same exact-line reading focus as Sabqi/Itqān,
        // clipped to these persisted line ids, without changing the unit or progression logic.
        sessionCompleted = false;
        // "Cumul" names only a genuinely continuous, physically authenticated Mushaf
        // pass; stageVectorAt(position) below still displays the real ×5/×10/legacy ×1.
        boolean genuineCumul = protocol == ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS
            || protocol == ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE;
        // Sabqi's composite pass remains a frozen SNOWBALL ×10 (no new protocol).
        // Identify it by exact canonical concatenation of preceding source blocks,
        // not by its label, position alone, or a guessed full-week quota.
        if (!genuineCumul && family == ConsolidationCycleEngine.Family.LEARNING
                && position >= 2 && position == consolidationSession.sessionGroupSize()-1) {
            List<String> sources=consolidationSession.unitIds().subList(0,position);
            genuineCumul=ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(sources)
                    .equals(consolidationSession.unitIds().get(position))
                && ConsolidationPhysicalUnitPolicy.physicallyContinuous(sources,geometry);
        }
        program.setText(sundayPage
            ? getString(R.string.session_feedback_page_number, displayName, unitFirstPage)
            : maskedMaintien
                ? getString(R.string.session_feedback_grouped_maintenance, position + 1, consolidationSession.sessionGroupSize())
                : genuineCumul ? getString(R.string.session_feedback_cumulative, displayName) : displayName);
        showCurrent();
        updateGroupedCycleRepAction();
    }

    /**
     * A multi-page unit (the weekly snowball's continuous pass can span two pages) must not let a
     * repetition count while the last page is still unseen — otherwise every repetition could be
     * validated from page one alone, without ever reading the rest. The action only appears once
     * the unit's last page is on screen; goPage() calls this again after every page swipe.
     */
    private void updateGroupedCycleRepAction() {
        actions.removeAllViews();
        if (currentPage != unitLastPage) {
            progress.setText(R.string.session_feedback_turn_before_finish);
            return;
        }
        int position = consolidationSession.nextUnitIndex();
        int[] vector = consolidationSession.stageVectorAt(position);
        int target = vector[consolidationSession.stage()];
        if (isSundayFinalPageRepetition() && currentMask == 100
                && (sundayFinalAnchorUnavailable || !sundayFinalMaskedPageReady)) {
            progress.setText(sundayFinalAnchorUnavailable
                ? R.string.session_feedback_qcf_mask_unavailable
                : R.string.session_feedback_mask_loading);
            return;
        }
        String maskStatus = isSundayFinalPageRepetition() ? " · " + getString(currentMask == 100
            ? R.string.session_feedback_fully_hidden : R.string.session_feedback_unmasked) : "";
        progress.setText(getString(R.string.session_feedback_repetition_counter,
            consolidationSession.donePerStage(), target) + maskStatus);
        addRoundAction(R.drawable.ic_ui_repeat, getString(R.string.sabqi_repeat), v -> completeGroupedCycleRep());
    }

    private void completeGroupedCycleRep() {
        if (isSundayFinalPageRepetition() && currentMask == 100
                && (sundayFinalAnchorUnavailable || !sundayFinalMaskedPageReady)) {
            onError(getString(R.string.session_mask_not_ready));
            return;
        }
        if (!takeRepLock() || consolidationSession == null || consolidationSession.readyToClose()) return;
        consolidationSession = consolidationEngine.recordRepetition(consolidationSession);
        if (!prefs.persistConsolidationSession(consolidationSession)) {
            onError(getString(R.string.session_feedback_repeat_save));
            return;
        }
        metricsStore.addConsolidationLines(currentLineIds.size());
        renderMode();
    }

    /** Resume an OPEN snapshot before checking eligibility for new evening work. */
    private boolean awaitingNewEveningLesson(ConsolidationCycleEngine.Family family, String prefix) {
        String opened = prefs.unfinishedConsolidationSessionDate(family, prefix);
        if (sessionDate.toString().equals(opened)) return false;
        if (family == ConsolidationCycleEngine.Family.STABILIZATION
                && (prefs.itqanPostNasMaintenance() || prefs.universalMaintenanceReviewDue(sessionDate))) {
            return false;
        }
        return !prefs.hasDailyLessonForNewEvening(family, sessionDate);
    }

    /** Historic evening snowball or one continuous weekly post-Nas masked Maintien sequence. */
    private void renderConsolidationCycle() {
        String today = sessionDate.toString();
        if(awaitingNewEveningLesson(
                ConsolidationCycleEngine.Family.STABILIZATION,"stabilization-")) {
            sessionCompleted=today.equals(prefs.lastStabilizationSnowballEveningDate());
            waitingForEveningLesson = !sessionCompleted;
            if (waitingForEveningLesson) timerText.setVisibility(View.GONE);
            clock.pause();
            program.setText(sessionCompleted ? getString(R.string.session_feedback_consolidation_complete) : getString(R.string.session_feedback_consolidation_waiting));
            progress.setText(sessionCompleted ? getString(R.string.session_feedback_cumulative_evening_done)
                : getString(R.string.session_feedback_itqan_before_consolidation));
            return;
        }
        if (!prefs.snowballEveningPending(ConsolidationCycleEngine.Family.STABILIZATION,sessionDate)) {
            boolean completed=today.equals(prefs.lastStabilizationSnowballEveningDate());
            sessionCompleted=completed;
            if(!completed)clock.pause();
            if(prefs.itqanPostNasMaintenance()) {
                program.setText(completed?getString(R.string.session_feedback_consolidation_complete):getString(R.string.session_feedback_consolidation_coming));
                progress.setText(completed
                    ?getString(R.string.session_feedback_maintenance_recalled)
                    :getString(R.string.session_feedback_maintenance_after_last));
            } else {
                EveningReviewDisplay.Status status=EveningReviewDisplay.forDay(
                    today.equals(prefs.lastItqanDate()),completed,false);
                program.setText(HifzDisplayVocabulary.localizedReceipt(this, EveningReviewDisplay.stabilizationLabel(status, false)));
                progress.setText(completed?getString(R.string.session_feedback_cumulative_evening_done)
                    :status==EveningReviewDisplay.Status.WAITING_FOR_LESSON
                        ?getString(R.string.session_feedback_itqan_before_consolidation)
                        :getString(R.string.session_feedback_consolidation_empty));
            }
            return;
        }
        renderGroupedCycle(prefs.stabilizedConsolidationUnits(sessionDate), ConsolidationCycleEngine.Family.STABILIZATION,
            "stabilization-", getString(R.string.path_consolidate),
            getString(R.string.session_feedback_consolidation_empty_week),
            this::validateConsolidationCycle);
    }

    private void validateConsolidationCycle() {
        if (consolidationSession == null || !consolidationSession.readyToClose()) return;
        speedStore.calibrateConsolidation(metricsStore.consolidationLines(), clock.elapsedMs());
        if (!prefs.completeSnowballEvening(ConsolidationCycleEngine.Family.STABILIZATION, sessionDate.toString(), consolidationSession)) {
            onError(getString(R.string.session_feedback_consolidation_save));
            return;
        }
        consolidationSession = consolidationEngine.closeSession(consolidationSession);
        closeClockForCompletedSession();
        mushaf.cycleCompleted();
        renderMode();
    }

    /** Lundi/Mercredi/Vendredi soir: ×10 par unité, cumulatif dans la semaine ; ne graduate rien. */
    private void renderLearningConsolidationCycle() {
        String today = sessionDate.toString();
        if(awaitingNewEveningLesson(
                ConsolidationCycleEngine.Family.LEARNING,"learning-")) {
            sessionCompleted=today.equals(prefs.lastLearningSnowballEveningDate());
            waitingForEveningLesson = !sessionCompleted;
            if (waitingForEveningLesson) timerText.setVisibility(View.GONE);
            clock.pause();
            program.setText(sessionCompleted ? getString(R.string.session_feedback_strengthening_complete) : getString(R.string.session_feedback_strengthening_waiting));
            progress.setText(sessionCompleted ? getString(R.string.session_feedback_cumulative_evening_done)
                : getString(R.string.session_feedback_sabqi_before_strengthening));
            return;
        }
        if (!prefs.snowballEveningPending(ConsolidationCycleEngine.Family.LEARNING,sessionDate)) {
            EveningReviewDisplay.Status status=EveningReviewDisplay.forDay(
                today.equals(prefs.lastSabqiDate()),
                today.equals(prefs.lastLearningSnowballEveningDate()),false);
            sessionCompleted=status==EveningReviewDisplay.Status.COMPLETED;
            if(!sessionCompleted)clock.pause();
            program.setText(HifzDisplayVocabulary.localizedReceipt(this, EveningReviewDisplay.learningLabel(status)));
            progress.setText(sessionCompleted?getString(R.string.session_feedback_cumulative_evening_done)
                :status==EveningReviewDisplay.Status.WAITING_FOR_LESSON
                    ?getString(R.string.session_feedback_sabqi_before_strengthening)
                    :getString(R.string.session_feedback_strengthening_empty));
            return;
        }
        renderGroupedCycle(prefs.learningConsolidationUnits(sessionDate), ConsolidationCycleEngine.Family.LEARNING,
            "learning-", getString(R.string.path_strengthen),
            getString(R.string.session_feedback_strengthening_empty_week),
            this::validateLearningConsolidationCycle);
    }

    private void validateLearningConsolidationCycle() {
        if (consolidationSession == null || !consolidationSession.readyToClose()) return;
        speedStore.calibrateConsolidation(metricsStore.consolidationLines(), clock.elapsedMs());
        if (!prefs.completeSnowballEvening(ConsolidationCycleEngine.Family.LEARNING, sessionDate.toString(), consolidationSession)) {
            onError(getString(R.string.session_feedback_strengthening_save));
            return;
        }
        consolidationSession = consolidationEngine.closeSession(consolidationSession);
        closeClockForCompletedSession();
        mushaf.cycleCompleted();
        renderMode();
    }

    /** Dimanche matin : ×10 final de la boule de neige de la semaine — graduate vers Acquis. */
    private void renderConsolidationFinalReview() {
        String today = sessionDate.toString();
        if (today.equals(prefs.lastRecentSabqiReviewDate())) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_itqan_final_valid);
            progress.setText(prefs.lastRecentSabqiReviewLabel().isEmpty() ? getString(R.string.progress_acquired) : HifzDisplayVocabulary.localizedReceipt(this, prefs.lastRecentSabqiReviewLabel()));
            offerPostFinalRecall(PostFinalRecallStore.ITQAN);
            return;
        }
        // The physical An-Nas latch forbids every NEW final, including a
        // stale/direct intent or an explicit programme choice. A real OPEN
        // first-regime final still restores its original protocol and date.
        if(prefs.itqanPostNasMaintenance()
                && prefs.unfinishedConsolidationSessionDate(
                    ConsolidationCycleEngine.Family.STABILIZATION,"stabilization-final-")==null) {
            sessionCompleted=true;
            program.setText(R.string.session_feedback_maintenance);
            progress.setText(R.string.session_feedback_itqan_no_final);
            return;
        }
        renderGroupedCycle(prefs.stabilizationSnowballFinalUnits(sessionDate, geometry), ConsolidationCycleEngine.Family.STABILIZATION,
            "stabilization-final-", getString(R.string.today_itqan_final),
            getString(R.string.session_feedback_final_empty_week),
            this::validateConsolidationFinalReview);
    }

    private void validateConsolidationFinalReview() {
        if (consolidationSession == null || !consolidationSession.readyToClose()) return;
        speedStore.calibrateConsolidation(metricsStore.consolidationLines(), clock.elapsedMs());
        String label = "Consolidation · " + physicalUnitCount(consolidationSession) + " unité(s) · Acquis";
        preparePostFinalRecall(PostFinalRecallStore.ITQAN);
        boolean closed;
        try { closed=prefs.completeConsolidationSessionV6(consolidationSession, geometry, sessionDate.toString(), label); }
        catch(IllegalStateException missingEvening) {
            onError(getString(R.string.session_itqan_final_guard));
            return;
        }
        if (!closed) {
            onError(getString(R.string.session_feedback_consolidation_save));
            return;
        }
        postFinalStore.markReady(PostFinalRecallStore.ITQAN,sessionDate.toString());
        consolidationSession = consolidationEngine.closeSession(consolidationSession);
        closeClockForCompletedSession();
        mushaf.cycleCompleted();
        renderMode();
        promptPostFinalRecall(PostFinalRecallStore.ITQAN);
    }

    private String displayDate(LocalDate date) {
        return date.format(java.time.format.DateTimeFormatter
            .ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
            .withLocale(getResources().getConfiguration().getLocales().get(0)));
    }

    /** Dimanche matin : ×10 final de la boule de neige de la semaine — graduate vers Acquis. */
    private void renderLearningFinalReview() {
        String today = sessionDate.toString();
        if (today.equals(prefs.lastLearningConsolidationDate())) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_sabqi_final_valid);
            progress.setText(prefs.lastLearningConsolidationLabel().isEmpty() ? getString(R.string.progress_acquired) : HifzDisplayVocabulary.localizedReceipt(this, prefs.lastLearningConsolidationLabel()));
            offerPostFinalRecall(PostFinalRecallStore.SABQI);
            return;
        }
        // A known frozen Saturday evening session MUST be closed first.
        // Otherwise SundayFinalPagePolicy would see only the earlier receipts
        // and could close a 10/15-line partial final as though the week had ended.
        // Do not modify learned lines or synthesize missing repetition receipts.
        String overdue=prefs.unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.LEARNING,"learning-");
        String existingFinal=prefs.unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.LEARNING,"learning-final-");
        if(overdue!=null && existingFinal==null
                && !LocalDate.parse(overdue).isAfter(sessionDate)) {
            sessionCompleted=false;
            program.setText(getString(R.string.session_feedback_sabqi_final_waiting, displayDate(sessionDate)));
            progress.setText(getString(R.string.session_feedback_sabqi_overdue, displayDate(LocalDate.parse(overdue))));
            actions.removeAllViews();
            addRoundAction(R.drawable.ic_ui_resume,getString(R.string.session_resume_action),
                v -> {
                    Intent intent=new Intent(this,HifzSessionActivity.class)
                        .putExtra(EXTRA_MODE,LEARNING_CONSOLIDATION)
                        .putExtra(EXTRA_SCHEDULED_DATE,overdue);
                    startActivity(intent);
                    finish();
                });
            return;
        }
        renderGroupedCycle(prefs.learningSnowballFinalUnits(sessionDate, geometry), ConsolidationCycleEngine.Family.LEARNING,
            "learning-final-", getString(R.string.today_sabqi_final),
            getString(R.string.session_feedback_final_empty_week),
            this::validateLearningFinalReview);
    }

    private void validateLearningFinalReview() {
        if (consolidationSession == null || !consolidationSession.readyToClose()) return;
        speedStore.calibrateConsolidation(metricsStore.consolidationLines(), clock.elapsedMs());
        String label = "Renforcement · " + physicalUnitCount(consolidationSession) + " unité(s) · Acquis";
        preparePostFinalRecall(PostFinalRecallStore.SABQI);
        boolean closed;
        try { closed=prefs.completeLearningConsolidationSessionV6(consolidationSession, geometry, sessionDate.toString(), label); }
        catch(IllegalStateException missingEvening) {
            onError(getString(R.string.session_sabqi_final_guard));
            return;
        }
        if (!closed) {
            onError(getString(R.string.session_feedback_strengthening_save));
            return;
        }
        postFinalStore.markReady(PostFinalRecallStore.SABQI,sessionDate.toString());
        consolidationSession = consolidationEngine.closeSession(consolidationSession);
        closeClockForCompletedSession();
        mushaf.cycleCompleted();
        renderMode();
        promptPostFinalRecall(PostFinalRecallStore.SABQI);
    }


    /** Capture exact acquired-before and current-final lines without changing credit engines. */
    private void preparePostFinalRecall(String family){
        if(consolidationSession==null)return;
        try {
            java.util.HashMap<String,GeometryRepository.LineMeta> byId=new java.util.HashMap<>();
            for(int i=0;i<geometry.lineCount();i++){GeometryRepository.LineMeta line=geometry.line(i);byId.put(line.id,line);}
            ConsolidationCycleEngine.Family sourceFamily =
                PostFinalRecallStore.SABQI.equals(family)
                    ? ConsolidationCycleEngine.Family.LEARNING
                    : PostFinalRecallStore.ITQAN.equals(family)
                        ? ConsolidationCycleEngine.Family.STABILIZATION
                        : null;
            if(sourceFamily==null || consolidationSession.cycle().family()!=sourceFamily)
                throw new IllegalStateException("Post-final family's source does not match validated finale");
            List<GeometryRepository.LineMeta> prior=new ArrayList<>();
            for(String id:postFinalStore.previouslyAcquired(family,
                    prefs.progressionSnapshotV6().acquired)){
                GeometryRepository.LineMeta line=byId.get(id);
                if(line==null)throw new IllegalStateException("Missing acquired line geometry");
                prior.add(line);
            }
            java.util.LinkedHashSet<String> frozen=new java.util.LinkedHashSet<>();
            List<ConsolidationCycleEngine.Unit> units=consolidationSession.cycle().units();
            for(int i=0;i<units.size();i++){
                ConsolidationCycleEngine.Unit unit=units.get(i);
                if(i==units.size()-1&&units.size()>1
                        &&unit.protocol()==ConsolidationCycleEngine.Protocol.SNOWBALL_EXTENDED)continue;
                frozen.addAll(ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit.id()));
            }
            List<GeometryRepository.LineMeta> current=new ArrayList<>();
            for(String id:frozen){
                GeometryRepository.LineMeta line=byId.get(id);
                if(line==null)throw new IllegalStateException("Missing final line geometry");
                current.add(line);
            }
            postFinalStore.prepare(family,sessionDate.toString(),PostFinalCumulativePolicy.plan(prior,current));
        }catch(RuntimeException unavailable){
            android.util.Log.e("QuranHifz","Post-final optional snapshot unavailable",unavailable);
            onError(getString(R.string.session_feedback_cumulative_unavailable));
        }
    }

    private void launchPostFinalRecall(String family){
        startActivity(new Intent(this,HifzSessionActivity.class)
            .putExtra(EXTRA_MODE,POST_FINAL_RECALL)
            .putExtra(EXTRA_POST_FINAL_FAMILY,family));
    }

    private PostFinalRecallStore.Review readyPostFinalRecall(String family){
        try {
            postFinalStore.repairLegacyPendingFamilyPlans(
                geometry,prefs.progressionSnapshotV6().acquired);
        } catch(RuntimeException unverifiedLegacy) {
            // Optional non-crediting recall must not break a completed Sunday
            // final; leave the historical queue and Acquis unchanged.
            android.util.Log.e("QuranHifz","Post-final family proof unavailable",
                unverifiedLegacy);
            return null;
        }
        return postFinalStore.nextReadyFor(family,
            prefs.lastLearningConsolidationDate(),prefs.lastRecentSabqiReviewDate());
    }

    private void offerPostFinalRecall(String family){
        PostFinalRecallStore.Review ready=readyPostFinalRecall(family);
        if(ready!=null)addRoundAction(R.drawable.ic_ui_revision,getString(R.string.today_cumulative_read),
            v->launchPostFinalRecall(family));
    }

    /** Actual final credits already committed: offer the additional one-pass recall explicitly. */
    private void promptPostFinalRecall(String family){
        PostFinalRecallStore.Review ready=readyPostFinalRecall(family);
        if(ready==null){
            new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.session_feedback_cumulative_check)
                .setMessage(R.string.session_feedback_cumulative_plan_missing)
                .setPositiveButton(R.string.session_feedback_understood,null).show();
            return;
        }
        int title = PostFinalRecallStore.ITQAN.equals(family)
            ? R.string.session_feedback_itqan_final_valid : R.string.session_feedback_sabqi_final_valid;
        new android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(getString(R.string.session_feedback_cumulative_offer, ready.previousCount, ready.total))
            .setPositiveButton(R.string.session_feedback_start, (dialog,which)->launchPostFinalRecall(family))
            .setNegativeButton(R.string.session_feedback_later,null).show();
    }

    private void renderPostFinalRecall(){
        postFinalRecallFinished = false;
        try {
            postFinalStore.repairLegacyPendingFamilyPlans(
                geometry,prefs.progressionSnapshotV6().acquired);
        } catch(RuntimeException unverifiedLegacy) {
            android.util.Log.e("QuranHifz","Post-final family proof unavailable",
                unverifiedLegacy);
            sessionCompleted=true;
            program.setText(R.string.session_feedback_cumulative_proof);
            progress.setText(R.string.session_feedback_cumulative_older);
            return;
        }
        currentPostFinalReview=requestedPostFinalFamily==null
            ?postFinalStore.nextReady(prefs.lastLearningConsolidationDate(),prefs.lastRecentSabqiReviewDate())
            :readyPostFinalRecall(requestedPostFinalFamily);
        if(currentPostFinalReview==null){
            sessionCompleted=true;
            String family=requestedPostFinalFamily;
            boolean blocked=family!=null
                ?postFinalStore.hasBlockedLegacyFamily(family)
                :postFinalStore.hasBlockedLegacyFamily(PostFinalRecallStore.SABQI)
                    ||postFinalStore.hasBlockedLegacyFamily(PostFinalRecallStore.ITQAN);
            postFinalRecallFinished = !blocked;
            program.setText(blocked ? R.string.session_feedback_cumulative_proof
                : R.string.session_feedback_cumulative_done);
            progress.setText(blocked ? R.string.session_feedback_cumulative_older
                : R.string.session_feedback_cumulative_once_done);
            return;
        }
        PostFinalRecallStore.Review review=currentPostFinalReview;
        if(!geometry.lineIdsOnPage(review.page).containsAll(review.lines))
            throw new IllegalStateException("Invalid physical QCF recall lines");
        for(GeometryRepository.LineMeta line:geometry.linesForExactIds(review.lines))
            if(line.page!=review.page)throw new IllegalStateException("Cross-page recall");
        unitFirstPage=unitLastPage=currentPage=review.page;
        currentLineIds=new ArrayList<>(review.lines);
        currentSelection=geometry.versesOnLines(currentLineIds);
        currentMask=100;sessionCompleted=false;
        program.setText(getString(R.string.session_feedback_cumulative_position,
            PostFinalRecallStore.SABQI.equals(review.family) ? "Sabqi" : "Itqān", review.position + 1, review.total));
        progress.setText(R.string.session_feedback_cumulative_twenty);
        showCurrent();
        updatePostFinalRecallAction();
    }

    private void updatePostFinalRecallAction(){
        actions.removeAllViews();
        if(currentPostFinalReview==null||sessionCompleted)return;
        if(sundayFinalAnchorUnavailable||!sundayFinalMaskedPageReady
                ||currentPage!=currentPostFinalReview.page){
            progress.setText(sundayFinalAnchorUnavailable
                ? R.string.session_feedback_qcf_mask_unavailable : R.string.session_feedback_cumulative_load);
            return;
        }
        progress.setText(getString(R.string.session_feedback_cumulative_page,
            currentPostFinalReview.position + 1, currentPostFinalReview.total));
        addRoundAction(R.drawable.ic_ui_validate,getString(R.string.session_feedback_recite_page),v->{
            if(!settleStructuredVoice())return;
            if(!sundayFinalMaskedPageReady||sundayFinalAnchorUnavailable||currentPostFinalReview==null
                    ||currentPage!=currentPostFinalReview.page)return;
            if(!postFinalStore.advance(currentPostFinalReview,prefs.lastLearningConsolidationDate(),
                    prefs.lastRecentSabqiReviewDate())){
                onError(getString(R.string.session_feedback_recitation_not_saved));return;
            }
            sundayFinalMaskedPageReady=false;renderMode();
        });
    }

    /** Commit a timed session whose foreground clock reached its limit before process death. */
    private boolean completeExpiredTimedSession() {
        if (!isTimedMode() || !PreviewConfig.timedSessionComplete(clock.elapsedMs(), targetMinutes())) return false;
        String today = sessionDate.toString();
        if (SABQI_TODAY_REVIEW.equals(mode)
                && !today.equals(prefs.lastSabqiTodayReviewDate())
                && today.equals(prefs.sabqiTodayReviewDate())) {
            timedSessionLimitReached = true;
            prefs.completeSabqiTodayReview(today, "Apprentissage · 30 min");
            closeClockForCompletedSession();
            return true;
        }
        return false;
    }

    private void onTimedSessionLimit(long elapsed) {
        // A session can cross midnight into a scheduled Joker while still foregrounded.
        // Preserve unfinished work, but never turn a timer expiry into acquisition credit.
        if(prefs.isJoker(HifzClock.today())&&JokerSessionPolicy.suspended(mode)){
            timedSessionLimitReached=true;
            long saved=clock.pause();
            prefs.setElapsedFor(mode,Math.max(elapsed,saved));
            finish();
            return;
        }
        if (timedSessionLimitReached) return;
        timedSessionLimitReached = true;
        if (activeSlot != null) {
            checkpointMurajaah(clock.pause());
            updateMurajaahProgress();
            updateActiveClockAction();
            if (murajaahFinishButton != null) murajaahFinishButton.setEnabled(true);
            return;
        }
        if (isMurajaahMode()) {
            prefs.setElapsedFor(mode, Math.max(elapsed, clock.elapsedMs()));
            updateMurajaahProgress();
            return;
        }
        long saved = clock.pause();
        long effectiveElapsed = Math.max(elapsed, saved);
        prefs.setElapsedFor(mode, effectiveElapsed);
        String today = sessionDate.toString();
        if (SABQI_TODAY_REVIEW.equals(mode)) {
            prefs.completeSabqiTodayReview(today, "Apprentissage · 30 min");
            closeClockForCompletedSession();
            renderMode();
        }
    }

    private void renderItqan() { renderItqan(0); }

    private void renderItqan(int autoChainDepth) {
        if (maintenanceRoute()) {
            renderJuzMaintenance();
            return;
        }
        itqanProofToken="";
        // The open operation preserves historical V1 and legacy started checkpoints.
        long beforeOpen = prefs.elapsedFor(ITQAN);
        frozenItqan=prefs.openWeeklyItqan(geometry,sessionDate);
        if (frozenItqan!=null) {
            if (beforeOpen>0L && prefs.elapsedFor(ITQAN)==0L) clock.reset();
            renderFrozenItqan();
            return;
        }
        boolean pageClosed = prefs.weeklyItqanPageClosed(sessionDate);
        if (!sessionDate.toString().equals(prefs.lastItqanDate())
                && (pageClosed || prefs.frozenItqanSnapshot(geometry)!=null)) {
            sessionCompleted=true;
            clock.pause();
            program.setText(pageClosed ? getString(R.string.session_feedback_stabilisation_page_done) : getString(R.string.session_feedback_stabilisation_session_deferred));
            return;
        }
        String today=sessionDate.toString();
        if(today.equals(prefs.lastItqanDate())){
            sessionCompleted = true;
            if (prefs.itqanBlockIndex() > 0) {
                program.setText(R.string.session_feedback_stabilisation_session_done);
                progress.setText(prefs.lastItqanLabel().isEmpty()?getString(R.string.session_feedback_receipt_subblock_done):HifzDisplayVocabulary.localizedReceipt(this, prefs.lastItqanLabel()));
            } else {
                program.setText(R.string.session_feedback_stabilisation_unit_done);
                progress.setText(prefs.lastItqanLabel().isEmpty()?getString(R.string.session_feedback_stabilisation_session_done):HifzDisplayVocabulary.localizedReceipt(this, prefs.lastItqanLabel()));
            }
            return;
        }
        anchoringEntry = prefs.currentAnchoringEntry(geometry);
        if (anchoringEntry == null) {
            sessionCompleted = true;
            clock.pause();
            if (prefs.anchoringDeferredToday()) {
                program.setText(R.string.session_feedback_stabilisation_deferred);
                progress.setText(R.string.session_feedback_stabilisation_next_page);
            } else {
                program.setText(R.string.session_feedback_stabilisation_no_page);
                progress.setText(R.string.session_feedback_stabilisation_all_done);
            }
            return;
        }
        int rep=prefs.itqanRep();
        VerseRef savedStart=prefs.itqanUnitStart();
        VerseRef savedEnd=prefs.itqanUnitEnd();
        // Reported directly, confirmed on a live export: this used to trust savedStart/savedEnd
        // as soon as rep or blockIndex was non-zero, with no check against anchoringEntry (the
        // position currentAnchoringEntry just computed) — so a session already mid-repetition on
        // a unit from before a rotation-position fix (or a Plages Acquises edit that moved the
        // real position forward) kept reappearing verbatim forever, no matter what the rotation
        // itself now correctly computed. A saved unit is only ever safe to resume when it's still
        // the exact unit anchoringEntry says is current; anything else is stale and must be
        // discarded so the fresh pick below actually takes over.
        boolean savedMatchesCurrentEntry = savedStart!=null && savedEnd!=null
            && savedStart.toString().equals(anchoringEntry.start) && savedEnd.toString().equals(anchoringEntry.end);
        if ((rep>0 || prefs.itqanBlockIndex()>0) && !savedMatchesCurrentEntry) {
            if (!prefs.discardStaleItqanProgress()) {
                onError(getString(R.string.session_feedback_stabilisation_position_save));
                return;
            }
            // Re-render from a clean slate rather than patching every local variable below (rep,
            // itqanBonusDecision, …) that assumed the stale unit — this is the same recursion the
            // tiny-fragment fast path already uses after a state change, and it terminates
            // immediately: the freshly-cleared prefs make this branch false on the next pass.
            renderItqan(autoChainDepth);
            return;
        }
        if(savedMatchesCurrentEntry){
            List<VerseRef> verses=geometry.versesForRange(savedStart,savedEnd);
            List<String> lineIds=prefs.ordinaryItqanLineIds(savedStart,savedEnd,geometry);
            List<GeometryRepository.LineMeta> physicalLines = geometry.linesForExactIds(lineIds);
            unitFirstPage = physicalLines.get(0).page;
            unitLastPage = physicalLines.get(physicalLines.size() - 1).page;
            currentPage = unitFirstPage;
            itqanUnit=new GeometryRepository.VerseUnit(unitFirstPage,savedStart,savedEnd,verses,lineIds);
            AnchoringQueue.Entry inProgress = prefs.anchoringEntryFor(savedStart, savedEnd);
            if (inProgress != null) anchoringEntry = inProgress;
        } else {
            VerseRef entryStart = GeometryRepository.parseVerse(anchoringEntry.start);
            VerseRef entryEnd = GeometryRepository.parseVerse(anchoringEntry.end);
            List<String> lineIds = prefs.ordinaryItqanLineIds(entryStart, entryEnd, geometry);
            List<GeometryRepository.LineMeta> physicalLines = geometry.linesForExactIds(lineIds);
            unitFirstPage = physicalLines.get(0).page;
            unitLastPage = physicalLines.get(physicalLines.size() - 1).page;
            itqanUnit = new GeometryRepository.VerseUnit(unitFirstPage, entryStart, entryEnd,
                geometry.versesForRange(entryStart, entryEnd), lineIds);
            currentPage=unitFirstPage;
        }

        // FULL first pass ×40; after the first An-Nās arrival, one hizb ×3
        // (2 visible + 1 anchored). A previously opened ×4 unit finishes
        // its persisted plan without dropping the fourth repetition.
        ItqanRegimeStore.UnitPlan plan = prefs.itqanUnitPlan(anchoringEntry);
        if (!prefs.stampItqanUnitPlan(anchoringEntry, plan)) {
            onError(getString(R.string.session_feedback_stabilisation_protocol_save));
            return;
        }
        itqanRegime = plan.regime;
        itqanSessionProtocol = plan.protocol;
        itqanUnitPlan = plan;
        itqanTargetReps = ItqanMaintenancePolicy.totalReps(itqanUnitPlan);
        boolean maintenance = itqanRegime == ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE;
        List<GeometryRepository.LineMeta> unitLines = geometry.linesForExactIds(itqanUnit.lineIds);
        List<StabilizationHalfPagePolicy.Unit> plannedUnits = maintenance
            ? Collections.singletonList(new StabilizationHalfPagePolicy.Unit(unitLines.get(0).page,
                unitLines.get(0).verses.get(0).getSurah(), itqanUnit.lineIds))
            : StabilizationHalfPagePolicy.planPage(unitLines);
        itqanBlockCount = plannedUnits.size();
        itqanBlockIndex = Math.max(0, Math.min(prefs.itqanBlockIndex(), itqanBlockCount - 1));
        StabilizationHalfPagePolicy.Unit workingUnit = plannedUnits.get(itqanBlockIndex);
        List<String> ownLineIds = new ArrayList<>(workingUnit.lineIds);
        ownLineIds.removeAll(prefs.itqanConsumedBonusLineIds());
        currentLineIds = ownLineIds;
        currentSelection = geometry.versesOnLines(currentLineIds, itqanUnit.verses);
        fractionatedItqan = itqanBlockCount > 1;
        itqanBlockPage = geometry.linesForExactIds(currentLineIds).get(0).page;
        currentPage = itqanBlockPage;

        // Tiny Itqan fragments follow the same persisted repetition protocol.

        // P3 "finish the page?" (Itqān only, never Sabqi): the decision is settled once, before
        // rep 1, and then reused verbatim for every later render of this exact sub-block —
        // including after an assistance restart, which repeats the same block rather than asking
        // again. A decision for a different sub-block or a different parent unit never applies.
        itqanBonusDecision = prefs.itqanBonusSnapshot();
        if (itqanBonusDecision != null
                && !itqanBonusDecision.matches(itqanUnit.start, itqanUnit.end, itqanBlockIndex)) {
            itqanBonusDecision = null;
        }
        if (rep == 0 && itqanBonusDecision == null) {
            // A post-An-Nās unit is already a whole hizb: never offer to extend it.
            ItqanPageCompletionPolicy.Offer offer = maintenance ? null
                : computeItqanBonusOffer(plannedUnits, currentLineIds);
            if (offer == null || offer.choice == ItqanPageCompletionPolicy.Choice.NONE) {
                ItqanPlanSnapshot keep = ItqanPlanSnapshot.undecided(itqanUnit.start, itqanUnit.end, itqanBlockIndex).keep();
                if (!prefs.saveItqanBonusDecision(keep)) {
                    onError(getString(R.string.session_feedback_stabilisation_decision_save));
                    return;
                }
                itqanBonusDecision = keep;
            } else {
                showItqanBonusDialog(itqanUnit.start, itqanUnit.end, itqanBlockIndex, offer);
                return;
            }
        }
        if (itqanBonusDecision != null && itqanBonusDecision.decision == ItqanPlanSnapshot.Decision.EXTEND) {
            currentLineIds = new ArrayList<>(currentLineIds);
            currentLineIds.addAll(itqanBonusDecision.bonusLineIds);
            currentSelection = geometry.versesOnLines(currentLineIds, itqanUnit.verses);
        }

        if(!prefs.ensureItqanBlockProofV7(geometry,currentLineIds,
                itqanUnit.start,itqanUnit.end,itqanUnitPlan,sessionDate.toString())){
            // No authenticated physical witness for a scalar-only historical OPEN.
            // Do not erase its progress automatically or silently date it today.
            sessionCompleted=true;clock.pause();
            program.setText(R.string.session_feedback_stabilisation_resume);
            progress.setText(getString(R.string.session_old_proof));
            addRoundAction(R.drawable.ic_ui_resume,getString(R.string.session_resume_action),v->restartItqanAfterAssistance());
            return;
        }
        itqanProofToken=prefs.itqanBlockProofTokenV7();
        // V7 proof may have atomically appended 5 visible + 5 masked after a
        // failed recall. The proof's durable target outranks the initial plan.
        if (ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan)) {
            itqanTargetReps=prefs.itqanBlockProofTargetV7(itqanUnitPlan);
            if (itqanTargetReps<ItqanThirtyRecoveryPolicy.BASE) {
                onError(getString(R.string.session_itqan_incomplete));
                return;
            }
        }
        if(rep>=itqanTargetReps){
            // Post-An-Nās maintenance: reveals are recorded, never a reason to restart the hizb.
            boolean assistancePassed = ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan)
                ? prefs.itqanBlockProofReadyV7(itqanUnitPlan)
                : ItqanMaintenancePolicy.validationAllowed(itqanRegime, prefs.itqanAssisted());
            awaitingValidation=assistancePassed;sessionCompleted=true;clock.pause();currentMask=0;
            program.setText(itqanProgramLabel(true));
            if (universalSession) progress.setText(getString(
                assistancePassed ? R.string.itqan_reader_ready : R.string.itqan_reader_retry,
                itqanTargetReps, prefs.itqanAssisted()));
            else progress.setText(getString(assistancePassed ? R.string.itqan_reader_ready
                : R.string.session_feedback_itqan_retry_max_two, itqanTargetReps, prefs.itqanAssisted()));
            showCurrent();
            if (assistancePassed) addRoundAction(R.drawable.ic_ui_validate, getString(R.string.itqan_reader_validate),v->runValidationSafely(this::validateItqan));
            else addRoundAction(R.drawable.ic_ui_resume,getString(R.string.session_resume_action),v->restartItqanAfterAssistance());
            if (ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan))
                addRoundAction(R.drawable.ic_ui_repeat, getString(R.string.itqan_reader_retry_action),
                    v->beginItqanThirtyRecovery());
            return;
        }
        sessionCompleted=false;
        currentMask=ItqanBalancedMaskSchedule.maskForNextRep(itqanUnitPlan, rep);
        program.setText(itqanProgramLabel(true));
        updateItqanProgress(rep,prefs.itqanAssisted());showCurrent();
        addRoundAction(R.drawable.ic_ui_repeat, getString(R.string.sabqi_repeat),v->completeItqanRep());
        LinearLayout revealAction = Ui.roundAction(this,R.drawable.ic_ui_reveal, getString(R.string.itqan_reader_reveal),null);
        revealButton=(Button)revealAction.getChildAt(0);
        configureRevealButton(revealButton);
        actions.addView(revealAction);
        updateRevealButton();
    }

    private void renderJuzMaintenance() {
        LocalDate today = HifzClock.today();
        JuzMaintenanceStore store = prefs.juzMaintenance();
        EligibleCorpus acquired = prefs.activeMurajaahCorpus();
        maintenanceDraft = store.open(today, geometry, acquired);
        if (maintenanceDraft == null) {
            sessionCompleted = true;
            clock.pause();
            program.setText(today.toString().equals(prefs.lastItqanDate())
                ? R.string.maintenance_completed : R.string.maintenance_no_material);
            progress.setText(R.string.maintenance_cue);
            return;
        }
        maintenancePlan = JuzMaintenanceStore.plan(maintenanceDraft.juz, geometry, acquired);
        if (maintenancePlan == null || !maintenancePlan.pages.containsAll(maintenanceDraft.revealed))
            throw new IllegalStateException("Saved maintenance juz is no longer acquired");
        JuzMaintenanceStore.Phase phase = maintenanceDraft.phase;
        currentPage = maintenanceDraft.page(maintenancePlan);
        currentLineIds = phase.correction() ? geometry.lineIdsOnPage(currentPage)
            : maintenancePlan.linesByPage.get(currentPage);
        currentSelection = Collections.emptyList();
        currentMask = phase.masked() ? 100 : 0;
        sessionCompleted = false;
        maintenancePageReady = false;
        annotationOverlay.setVisibility(View.GONE);
        int step;
        switch (phase) {
            case READ: step = R.string.maintenance_visible; break;
            case RECALL: step = R.string.maintenance_hidden; break;
            case CORRECT_READ: step = R.string.maintenance_correct_read; break;
            case CORRECT_RECALL: step = R.string.maintenance_correct_recall; break;
            default: throw new IllegalStateException("Unknown maintenance phase");
        }
        program.setText(getString(R.string.maintenance_program, maintenanceDraft.juz, getString(step)));
        progress.setText((maintenanceDraft.index + 1) + "/"
            + (phase.correction() ? maintenanceDraft.revealed.size() : maintenancePlan.pages.size()));
        boolean retry = phase.masked() && maintenanceDraft.correctionAssisted;
        int label = !phase.masked() ? R.string.maintenance_page_read : retry ? R.string.maintenance_retry
            : phase.correction() ? R.string.fragility_validate : R.string.maintenance_page_recalled;
        int icon = retry ? R.drawable.ic_ui_repeat : R.drawable.ic_ui_validate;
        maintenancePageAction = Ui.iconButton(this, icon, getString(label), view -> runValidationSafely(() -> {
            if (!maintenancePageReady) return;
            if (!store.advance(maintenanceDraft, maintenancePlan, HifzClock.today())) {
                onError(getString(R.string.maintenance_page_save_error));
                return;
            }
            if (prefs.universalProfile() && store.read() == null) {
                sessionCompleted = true;
                clock.pause();
                actions.removeAllViews();
                program.setText(R.string.maintenance_completed);
                progress.setText(R.string.maintenance_cue);
                new DashboardLedger(this).capture(prefs);
                return;
            }
            renderMode();
        }));
        maintenancePageAction.setEnabled(false);
        actions.addView(maintenancePageAction);
        if (phase.masked()) {
            LinearLayout reveal = Ui.roundAction(this, R.drawable.ic_ui_reveal, getString(R.string.itqan_reader_reveal), null);
            revealButton = (Button) reveal.getChildAt(0);
            configureRevealButton(revealButton);
            revealButton.setEnabled(false);
            actions.addView(reveal);
        }
        showCurrent();
    }

    /** Live four-date window: every subblock stays in its original physical
     * order and on its exact saved ×40 progress, including across process death.
     * No P3 bonus, 1–2 line auto-credit, or legacy picker can rewrite this plan. */
    private void renderFrozenItqan() {
        if(sessionDate.toString().equals(prefs.lastItqanDate())) {
            sessionCompleted=true;
            clock.pause();
            program.setText(R.string.session_feedback_stabilisation_session_done);
            progress.setText(R.string.session_feedback_stabilisation_next);
            return;
        }
        if(frozenItqan.sessionIndex>=frozenItqan.plan.sessions.size())
            throw new IllegalStateException("Stale finished Itqan window");
        ItqanFourSessionPolicy.Session slot=
            frozenItqan.plan.sessions.get(frozenItqan.sessionIndex);
        if(frozenItqan.blockIndex<0||frozenItqan.blockIndex>=slot.blocks.size())
            throw new IllegalStateException("Frozen Itqan subblock index outside this date");
        ItqanFourSessionPolicy.Block block=slot.blocks.get(frozenItqan.blockIndex);
        List<GeometryRepository.LineMeta> physical=geometry.linesForExactIds(block.lineIds);
        if(physical.isEmpty())throw new IllegalStateException("Missing frozen QCF lines");
        GeometryRepository.LineMeta first=physical.get(0),last=physical.get(physical.size()-1);
        VerseRef start=first.verses.get(0);
        VerseRef end=last.verses.get(last.verses.size()-1);
        currentLineIds=new ArrayList<>(block.lineIds);
        List<VerseRef> verses=geometry.versesForRange(start,end);
        itqanUnit=new GeometryRepository.VerseUnit(first.page,start,end,verses,currentLineIds);
        anchoringEntry=new AnchoringQueue.Entry(start.toString(),end.toString(),
            AnchoringQueue.Origin.PROMOTED,AnchoringQueue.ItqanProtocol.FULL,0);
        currentSelection=geometry.versesOnLines(currentLineIds,verses);
        unitFirstPage=first.page;unitLastPage=last.page;
        itqanBlockPage=first.page;currentPage=first.page;
        itqanBlockCount=slot.blocks.size();
        itqanBlockIndex=frozenItqan.blockIndex;
        fractionatedItqan=slot.blocks.size()>1;
        itqanRegime=ItqanMaintenancePolicy.Regime.DEEP_FIRST_PASS;
        itqanSessionProtocol=AnchoringQueue.ItqanProtocol.FULL;
        itqanUnitPlan=new ItqanRegimeStore.UnitPlan(itqanRegime,itqanSessionProtocol,
            frozenItqan.usesRecovery() ? ItqanRegimeStore.MaskProfile.THREE_STAGE_10_10_10
                : ItqanRegimeStore.MaskProfile.BALANCED_20_5_5_5_5);
        itqanTargetReps=frozenItqan.targetReps();
        if(frozenItqan.reps>=itqanTargetReps) {
            boolean assistancePassed=prefs.frozenItqanReady(frozenItqan);
            awaitingValidation=assistancePassed;sessionCompleted=true;clock.pause();
            currentMask=0;
            program.setText(itqanProgramLabel(true));
            String count=frozenItqan.reps+"/"+itqanTargetReps;
            progress.setText(getString(assistancePassed ? R.string.session_feedback_ready_confirm
                : R.string.session_feedback_itqan_frozen_retry, count));
            showCurrent();
            if(assistancePassed)addRoundAction(R.drawable.ic_ui_validate,getString(R.string.itqan_reader_validate),v->runValidationSafely(this::validateItqan));
            else addRoundAction(R.drawable.ic_ui_resume,getString(R.string.session_resume_action),v->restartItqanAfterAssistance());
            if(frozenItqan.usesRecovery()) addRoundAction(R.drawable.ic_ui_repeat,getString(R.string.itqan_reader_retry_action),
                v->restartItqanAfterAssistance());
            return;
        }
        awaitingValidation=false;sessionCompleted=false;
        currentMask=ItqanBalancedMaskSchedule.maskForNextRep(itqanUnitPlan,frozenItqan.reps);
        program.setText(itqanProgramLabel(true));
        updateItqanProgress(frozenItqan.reps,prefs.itqanAssisted());
        showCurrent();
        addRoundAction(R.drawable.ic_ui_repeat,getString(R.string.sabqi_repeat),v->completeItqanRep());
        LinearLayout revealAction=Ui.roundAction(this,R.drawable.ic_ui_reveal,getString(R.string.itqan_reader_reveal),null);
        revealButton=(Button)revealAction.getChildAt(0);
        configureRevealButton(revealButton);
        actions.addView(revealAction);
        updateRevealButton();
    }

    private void validateFrozenItqan() {
        if(frozenItqan==null||frozenItqan.reps!=frozenItqan.targetReps())return;
        if(!prefs.frozenItqanReady(frozenItqan)) {
            restartItqanAfterAssistance();return;
        }
        String label=itqanProgramLabel()+" · validé · "+anchoringInstrumentation();
        if(!prefs.completeFrozenItqanSubblockV6(frozenItqan,geometry,sessionDate.toString(),label)) {
            onError(getString(R.string.session_wrong_date));
            return;
        }
        metricsStore.recordAnchoring(label);
        awaitingValidation=false;
        closeClockForCompletedSession();
        mushaf.cycleCompleted();
        renderMode();
        if (sessionResumed && !sessionCompleted) clock.resume();
    }

    private String itqanProgramLabel() {
        return itqanProgramLabel(false);
    }

    private String itqanProgramLabel(boolean localized) {
        if(frozenItqan!=null) {
            ItqanFourSessionPolicy.Session slot=frozenItqan.plan.sessions.get(frozenItqan.sessionIndex);
            String where=QuranSurahNames.block(geometry,currentLineIds,
                QuranSurahNames.range(itqanUnit.start,itqanUnit.end));
            if (localized) {
                String block = getString(R.string.itqan_reader_block, frozenItqan.blockIndex + 1,
                    slot.blocks.size(), where, frozenItqan.targetReps());
                return frozenItqan.weeklyPage() ? block
                    : getString(R.string.session_feedback_itqan_session_prefix, frozenItqan.sessionIndex + 1, block);
            }
            String header = frozenItqan.weeklyPage() ? "Stabilisation"
                : "Stabilisation · séance "+(frozenItqan.sessionIndex+1)+"/4";
            return header+" · bloc "+(frozenItqan.blockIndex+1)+"/"+slot.blocks.size()
                +" · "+where+" · ×"+frozenItqan.targetReps();
        }
        if (fractionatedItqan) {
            VerseRef start = currentSelection.isEmpty() ? itqanUnit.start : currentSelection.get(0);
            VerseRef end = currentSelection.isEmpty() ? itqanUnit.end : currentSelection.get(currentSelection.size() - 1);
            String where=QuranSurahNames.block(geometry,currentLineIds,QuranSurahNames.range(start,end));
            if (localized || universalSession)
                return getString(R.string.itqan_reader_block, itqanBlockIndex + 1, itqanBlockCount, where, itqanTargetReps);
            return "Stabilisation · bloc "+(itqanBlockIndex+1)+"/"+itqanBlockCount+" · "+where+" · ×"+itqanTargetReps;
        }
        String unitRange=QuranSurahNames.range(itqanUnit.start,itqanUnit.end);
        String where=itqanRegime==ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE
            ?unitRange:QuranSurahNames.block(geometry,currentLineIds,unitRange);
        if (universalSession) return getString(R.string.itqan_reader_unit, where, itqanTargetReps);
        int anchorCount = itqanTargetReps - ItqanMaintenancePolicy.VISIBLE_REPS;
        if (localized) {
            String label = getString(R.string.itqan_reader_unit, where, itqanTargetReps);
            if (itqanRegime == ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE)
                label = getString(R.string.session_feedback_itqan_hizb, label,
                    ItqanMaintenancePolicy.VISIBLE_REPS, anchorCount);
            if (anchoringEntry.origin == AnchoringQueue.Origin.FORCED_PROMOTION)
                label = getString(R.string.session_feedback_itqan_forced_promotion, label);
            return label;
        }
        return "Stabilisation · "+where+" · ×"+itqanTargetReps
            +(itqanRegime==ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE
                ?" · répétition d’un hizb · "+ItqanMaintenancePolicy.VISIBLE_REPS+" lectures + "+anchorCount+" avec ancrages":"")
            +(anchoringEntry.origin==AnchoringQueue.Origin.FORCED_PROMOTION?" · promotion de sécurité":"");
    }

    /**
     * P3: only ever offers to borrow from the immediate next sub-block of the SAME parent unit —
     * never a different parent/week's own working unit, which would need queue-level bookkeeping
     * this feature deliberately does not take on. Refusing is always legal (see
     * ItqanPageCompletionPolicy), so a parent's own last sub-block, or a next sub-block that would
     * be left with nothing of its own, simply never gets an offer.
     */
    private ItqanPageCompletionPolicy.Offer computeItqanBonusOffer(
            List<StabilizationHalfPagePolicy.Unit> plannedUnits, List<String> ownBlockLineIds) {
        List<String> nextLineIds=itqanBlockIndex + 1 < itqanBlockCount
            ? plannedUnits.get(itqanBlockIndex + 1).lineIds : Collections.emptyList();
        // Physically inspect the next one/two lines against the actual Mushaf:
        // an extension is legal only if it closes this page or this surah.
        return ItqanCompletionBoundaryPolicy.offer(geometry,ownBlockLineIds,nextLineIds);
    }

    /** Suspends the clock and the repetition button until the user answers — never automatic,
     *  per spec. A process death before the answer simply re-shows this same dialog next launch,
     *  since nothing is persisted until one of the two buttons is actually tapped. */
    private void showItqanBonusDialog(VerseRef unitStart, VerseRef unitEnd, int blockIndex,
                                       ItqanPageCompletionPolicy.Offer offer) {
        sessionCompleted = true;
        clock.pause();
        boolean plusOne = offer.choice == ItqanPageCompletionPolicy.Choice.PLUS_ONE;
        int remainingLines = plusOne ? 1 : 2;
        String remaining = getResources().getQuantityString(R.plurals.today_lines, remainingLines, remainingLines);
        program.setText(itqanProgramLabel(true));
        progress.setText(getString(R.string.session_feedback_page_remaining, remaining));
        new AlertDialog.Builder(this).setTitle(R.string.session_feedback_stabilisation)
            .setMessage(getString(R.string.session_feedback_page_finish_prompt, remaining))
            .setCancelable(false)
            .setNegativeButton(R.string.session_feedback_keep_block, (d, w) -> {
                if (!prefs.saveItqanBonusDecision(
                        ItqanPlanSnapshot.undecided(unitStart, unitEnd, blockIndex).keep())) {
                    onError(getString(R.string.session_feedback_stabilisation_decision_save));
                    return;
                }
                clock.resume();
                renderMode();
            })
            .setPositiveButton(getString(R.string.session_feedback_add_lines, remaining), (d, w) -> {
                if (!prefs.saveItqanBonusDecision(
                        ItqanPlanSnapshot.undecided(unitStart, unitEnd, blockIndex).extend(offer.bonusLineIds))) {
                    onError(getString(R.string.session_feedback_stabilisation_decision_save));
                    return;
                }
                clock.resume();
                renderMode();
            })
            .show();
    }

    private void updateItqanProgress(int rep,int reveals){
        boolean recovery = ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan) && rep >= ItqanThirtyRecoveryPolicy.BASE;
        int current = Math.min(rep + 1, itqanTargetReps);
        if (!universalSession && ItqanMaintenancePolicy.anchoredRecallRep(itqanUnitPlan, rep)) {
            int label = recovery
                ? R.string.itqan_reader_anchored_recovery_progress : R.string.itqan_reader_anchored_progress;
            progress.setText(getString(label, current, itqanTargetReps, reveals));
        } else {
            int label = recovery ? R.string.itqan_reader_recovery_progress : R.string.itqan_reader_progress;
            progress.setText(getString(label, current, itqanTargetReps, currentMask, reveals));
        }
        eink.local(progress, prefs);
    }

    private void completeItqanRep(){
        if (!takeRepLock()) return;
        boolean revealed=consumeReveal();
        if(frozenItqan!=null) {
            if(!prefs.recordFrozenItqanRep(frozenItqan,geometry,revealed,sessionDate)) {
                onError(getString(R.string.session_expired_rep));
                return;
            }
            frozenItqan=prefs.frozenItqanSnapshot(geometry);
            int rep=frozenItqan.reps,oldMask=currentMask;
            itqanTargetReps=frozenItqan.targetReps();
            if(rep>=itqanTargetReps) {
                currentMask=0;mushaf.setMask(0);
                long elapsed=clock.pause();prefs.setElapsedFor(mode,elapsed);
                awaitingValidation=true;sessionCompleted=true;renderMode();return;
            }
            currentMask=ItqanBalancedMaskSchedule.maskForNextRep(itqanUnitPlan,rep);
            if(currentMask!=oldMask)mushaf.setMask(displayedMask());
            updateRevealButton();
            if(currentPage!=itqanBlockPage){currentPage=itqanBlockPage;showCurrent();}
            updateItqanProgress(rep,prefs.itqanAssisted());
            return;
        }
        int rep=prefs.itqanRep();if(rep>=itqanTargetReps)return;
        int oldMask=currentMask;rep++;
        if(!prefs.recordItqanRepV7(itqanProofToken,rep-1,revealed,itqanUnitPlan)){
            onError(getString(R.string.session_expired_work));return;
        }
        if (ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan)) {
            itqanTargetReps=prefs.itqanBlockProofTargetV7(itqanUnitPlan);
            if(itqanTargetReps<ItqanThirtyRecoveryPolicy.BASE) {
                onError(getString(R.string.session_itqan_target));return;
            }
        }
        if(rep>=itqanTargetReps){
            currentMask=0;mushaf.setMask(0);
            long elapsed=clock.pause();prefs.setElapsedFor(mode,elapsed);
            awaitingValidation=true;sessionCompleted=true;renderMode();return;
        }
        currentMask=ItqanBalancedMaskSchedule.maskForNextRep(itqanUnitPlan, rep);
        if(ItqanMaintenancePolicy.anchoredRecallRep(itqanUnitPlan, rep)!=ItqanMaintenancePolicy.anchoredRecallRep(itqanUnitPlan, rep-1))
            applyItqanAnchors();
        if(currentMask!=oldMask)mushaf.setMask(displayedMask());
        updateRevealButton();if(currentPage!=itqanBlockPage){currentPage=itqanBlockPage;showCurrent();}
        updateItqanProgress(rep,prefs.itqanAssisted());
    }

    private String anchoringInstrumentation() {
        if (itqanUnit == null) return "0L/0s/0r";
        int lines = fractionatedItqan ? currentLineIds.size()
            : geometry.lineCountForVerseRange(itqanUnit.start, itqanUnit.end);
        long elapsed = Math.max(clock.elapsedMs(), prefs.elapsedFor(mode));
        return Math.max(0, lines) + "L/" + Math.max(0L, elapsed / 1000L) + "s/" + prefs.itqanRep() + "r";
    }

    private void validateItqan(){
        if(frozenItqan!=null){validateFrozenItqan();return;}
        if(itqanUnit==null||anchoringEntry==null||prefs.itqanRep()<itqanTargetReps)return;
        boolean passes=ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan)
            ?prefs.itqanBlockProofReadyV7(itqanUnitPlan)
            :ItqanMaintenancePolicy.validationAllowed(itqanRegime, prefs.itqanAssisted());
        if (!passes) {
            if (ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan)) {
                onError(getString(R.string.session_itqan_final_retry));
                return;
            }
            restartItqanAfterAssistance();
            return;
        }
        String metrics = anchoringInstrumentation();
        int nextBlock = itqanBlockIndex + 1;
        boolean finalBlock = nextBlock >= itqanBlockCount;
        EligibleCorpus corpus = prefs.itqanWorkCorpus();
        VerseRef next = corpus.nextAnchored(itqanUnit.end, prefs.repairedItqanRotationStart());
        String proofDate=prefs.itqanBlockProofDateV7();
        if(!proofDate.equals(sessionDate.toString()) || !sessionDate.equals(HifzClock.today())) {
            onError(getString(R.string.session_itqan_date_proof));
            return;
        }
        String label="Stabilisation · bloc "+(itqanBlockIndex+1)+"/"+itqanBlockCount
            +" validé · révélations "+prefs.itqanAssisted()+" · "+metrics;
         List<String> bonusLineIds = itqanBonusDecision != null
                && itqanBonusDecision.decision == ItqanPlanSnapshot.Decision.EXTEND
            ? itqanBonusDecision.bonusLineIds : Collections.emptyList();
        // P4: once every physical line here is already ACQUIRED (a later Itqān lap over material
        // stabilised long ago), this is a perpetual reinforcement pass, not a first build — credit
        // it without re-touching progression state or the Consolidation snowball a second time.
        boolean reinforcementLap = prefs.entryIsFullyStabilizedOrAcquired(anchoringEntry, geometry);
        boolean ok = itqanRegime == ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE
            ? prefs.completeItqanMaintenanceUnitV6(currentLineIds, itqanUnit.start, itqanUnit.end, next,
                proofDate, label, geometry)
            : reinforcementLap
            ? prefs.completeItqanReinforcementBlock(
                nextBlock, finalBlock, itqanUnit.start, itqanUnit.end, proofDate, label)
            : prefs.completeStabilizationBlockV6(
                currentLineIds, nextBlock, finalBlock, itqanUnit.start, itqanUnit.end, next,
                proofDate, label, bonusLineIds);
        if(!ok){onError(getString(R.string.session_feedback_stabilisation_validation_save));return;}
        // Metrics are earned only after the physical receipt is DURABLY committed.
        metricsStore.recordAnchoring("Stabilisation réussie · "+QuranSurahNames.range(itqanUnit.start,itqanUnit.end)
            +" · "+(itqanBlockIndex+1)+"/"+itqanBlockCount+" · "+metrics);
        awaitingValidation=false;closeClockForCompletedSession();mushaf.cycleCompleted();renderMode();
    }

    /** Declared failure after a 30-rep or recovery checkpoint: preserve the
     * physical lesson and receipts, and earn an additional 5+5. */
    private void beginItqanThirtyRecovery() {
        if (frozenItqan!=null || !ItqanThirtyRecoveryPolicy.eligible(itqanUnitPlan)
                ||itqanUnit==null || prefs.itqanRep()!=itqanTargetReps
                ||!prefs.beginItqanBlockRecoveryV7(itqanProofToken,itqanUnitPlan)) {
            onError(getString(R.string.session_feedback_itqan_five_resume));
            return;
        }
        awaitingValidation=false;
        sessionCompleted=false;
        clock.resume();
        renderMode();
    }

    private void restartItqanAfterAssistance() {
        if(frozenItqan!=null) {
            if(!prefs.restartFrozenItqanBlock(frozenItqan,geometry,sessionDate)) {
                onError(getString(R.string.session_feedback_stabilisation_resume_error));
                return;
            }
            lastCheckpointBucket=-1L;
            clock.reset();
            prefs.setElapsedFor(mode,0L);
            awaitingValidation=false;
            sessionCompleted=false;
            clock.resume();
            mushaf.cycleCompleted();
            renderMode();
            return;
        }
        if (itqanUnit == null || !prefs.restartItqanBlockV7(
                itqanProofToken,itqanUnit.start,itqanUnit.end)) {
            onError(getString(R.string.session_feedback_stabilisation_restart_error));
            return;
        }
        lastCheckpointBucket = -1L;
        clock.reset();
        prefs.setElapsedFor(mode, 0L);
        awaitingValidation = false;
        sessionCompleted = false;
        clock.resume();
        mushaf.cycleCompleted();
        renderMode();
    }

    private void renderMurajaah(){
        String today = sessionDate.toString();
        if (today.equals(prefs.lastMurajaahDate())) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_review_valid);
            progress.setText(prefs.lastMurajaahLabel().isEmpty() ? getString(R.string.session_feedback_cursor_saved) : HifzDisplayVocabulary.localizedReceipt(this, prefs.lastMurajaahLabel()));
            return;
        }
        if (!prefs.isMurajaahCursorValid()) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_review_check_position);
            progress.setText(R.string.session_feedback_cursor_outside);
            return;
        }
        sessionCompleted = false;
        timedSessionLimitReached = PreviewConfig.timedSessionComplete(clock.elapsedMs(), targetMinutes());
        EligibleCorpus corpus = prefs.murajaahCorpus(geometry);
        int lines = HifzCadence.targetLines(targetMinutes(), speedStore.maintenanceSecondsPerLine());
        murajaahPlan = geometry.planEligibleLines(prefs.murajaahCursor(), lines, corpus);
        murajaahActualEnd = prefs.murajaahActualEnd();
        // An uncommitted passive choice is reconfirmed after reopening; no tour is guessed.
        murajaahEndIndex = -1;
        if (murajaahActualEnd != null && !corpus.contains(murajaahActualEnd)) {
            murajaahActualEnd = null;
            prefs.setMurajaahActualEnd(null);
        }
        int savedPage = prefs.murajaahPage();
        currentPage = savedPage >= 1 && savedPage <= 604
            ? savedPage : geometry.pageForVerse(murajaahPlan.start);
        currentSelection = Collections.emptyList();
        currentLineIds = Collections.emptyList();
        currentMask = 0;
        program.setText(getString(R.string.session_feedback_review_objective, murajaahObjectiveLabel()));
        updateMurajaahProgress();
        mushaf.setMaskFollowsSelection(false);
        mushaf.setHighlightVerses(Collections.emptyList());
        showCurrent();
        restoreMurajaahEndpointSelectionOnCurrentPage();
        updateMurajaahActions();
    }

    private String activeReceiptLabel() {
        if(standaloneFragility)return null;
        if (activeSlot != null) return activeSlots.receipt(sessionDate, activeSlot);
        return sessionDate.toString().equals(prefs.lastActiveMurajaahDate())
            ? prefs.lastActiveMurajaahLabel() : null;
    }

    private String activeReviewTitle() {
        return activeSlot == null ? "Révision active" : activeSlot.title();
    }

    private String activeReviewDisplayTitle() {
        if (activeSlot == null) return getString(R.string.path_active_review);
        return getString(activeSlot == ActiveReviewSlots.Slot.MORNING
            ? R.string.recall_review_am : R.string.recall_review_pm);
    }

    /** Each active slot tests the settled corpus with the page masked from the start. */
    private void renderMurajaahActive(){
        if(activeCorrectionRecoveryRequired)
            throw new IllegalStateException("Revealed-page checkpoint requires recovery");
        String today = sessionDate.toString();
        correctionState=correctionStore.pending();
        if(standaloneFragility){
            if(correctionState==null){
                sessionCompleted=true;
                program.setText(R.string.fragility_title);
                progress.setText(R.string.session_feedback_done);
                updateActiveClockAction();
            }else{
                sessionCompleted=false;
                renderActiveCorrection();
            }
            return;
        }
        String receipt = activeReceiptLabel();
        if (activeSlot != null && correctionState == null && receipt == null
                && activeSlots.restoreExpiredRevealCorrection(sessionDate, activeSlot)) {
            correctionState = correctionStore.pending();
        }
        if (receipt != null) {
            if(activeSlot!=null&&correctionState!=null){
                List<VerseRef> confirmed = activeSlots.confirmedTraversal(sessionDate, activeSlot,
                    correctionState.start, correctionState.end);
                if (!confirmed.isEmpty()) setValidatedReviewAnchors(confirmed, correctionState.end);
                // Upgrades may contain an old timed correction with a genuine receipt.
                // Return unfinished pages to the independent queue without new credit.
                if(!activeSlots.finishIndependentCorrection(sessionDate,activeSlot,correctionState))
                    throw new IllegalStateException("Unable to preserve optional correction queue");
                stopFragilityClock();
                correctionState=null;
            }
            if(activeSlot==null&&!correctionStore.clear())
                throw new IllegalStateException("Validated correction checkpoint could not be cleared");
            correctionState=null;
            sessionCompleted = true;
            program.setText(getString(R.string.session_completed, activeReviewDisplayTitle()));
            progress.setText(receipt.isEmpty() ? getString(R.string.session_feedback_cursor_saved) : HifzDisplayVocabulary.localizedReceipt(this, receipt));
            updateActiveClockAction();
            if(activeSlot!=null&&sessionDate.equals(HifzClock.today()))
                actions.addView(Ui.roundAction(this,R.drawable.ic_ui_next,getString(R.string.session_continue_action),v->{
                    setResult(RESULT_OK,new Intent()
                        .putExtra(EXTRA_FINISHED_ACTIVE_SLOT,activeSlot.name())
                        .putExtra(EXTRA_FINISHED_ACTIVE_DATE,sessionDate.toString()));
                    finish();
                }));
            return;
        }
        if (activeSlot != null && correctionState != null && sessionDate.isBefore(HifzClock.today())) {
            sessionCompleted = false;
            clock.pause();
            renderActiveCorrection();
            return;
        }
        if(activeSlot!=null&&!activeSlots.scheduled(sessionDate,activeSlot)){
            sessionCompleted=true;
            program.setText(R.string.session_feedback_sunday_evening_off);
            progress.setText(R.string.session_feedback_itqan_final_available);
            updateActiveClockAction();
            return;
        }
        if (!prefs.isActiveMurajaahCursorValid()) {
            sessionCompleted = true;
            program.setText(R.string.session_feedback_active_check_position);
            progress.setText(R.string.session_feedback_cursor_outside);
            return;
        }
        // The other slot may have an unfinished checkpoint on this same date.
        // Never show the same passage as two independent sessions.
        if (activeSlot != null && !activeSlots.canOpen(sessionDate, activeSlot)) {
            sessionCompleted = true;
            program.setText(getString(R.string.session_pending, activeReviewDisplayTitle()));
            progress.setText(R.string.session_feedback_active_other_first);
            updateActiveClockAction();
            return;
        }
        // Historical overlapping drafts are preserved, not silently moved onto
        // the newer cursor or awarded an additional receipt.
        if (activeSlot != null && activeDraft != null && correctionState == null
                && !activeSlots.isCurrent(activeDraft, prefs.activeMurajaahCursor())) {
            sessionCompleted = true;
            program.setText(getString(R.string.session_check_draft, activeReviewDisplayTitle()));
            progress.setText(R.string.session_feedback_active_previous_saved);
            updateActiveClockAction();
            return;
        }
        sessionCompleted = false;
        timedSessionLimitReached = PreviewConfig.timedSessionComplete(clock.elapsedMs(), targetMinutes());
        EligibleCorpus corpus = prefs.activeMurajaahCorpus();
        double planningSeconds=activeSlot==null?speedStore.maintenanceSecondsPerLine():8.0;
        int lines = HifzCadence.targetLines(targetMinutes(), planningSeconds);
        VerseRef start = prefs.activeMurajaahCursor();
        if (activeDraft != null) start = activeDraft.start;
        if (activeDraft != null && !activeDraft.traversal.isEmpty()) {
            List<VerseRef> traversal = activeDraft.traversal;
            for (VerseRef verse : traversal) {
                if (!corpus.contains(verse))
                    throw new IllegalStateException("Frozen active-review plan no longer belongs to the acquired corpus");
            }
            murajaahPlan = new GeometryRepository.EligibleLinePlan(
                start, traversal.get(traversal.size() - 1), lines, traversal);
        } else {
            murajaahPlan = geometry.planEligibleLines(start, lines, corpus);
        }
        murajaahActualEnd = activeSlot == null ? prefs.activeMurajaahActualEnd()
            : activeDraft == null ? null : activeDraft.end;
        if (activeSlot != null) murajaahEndIndex = activeDraft == null ? -1 : activeDraft.endIndex;
        if(correctionState!=null){
            if (activeSlot!=null && murajaahActualEnd==null && sessionDate.isBefore(HifzClock.today()))
                murajaahActualEnd=correctionState.end;
            if(!correctionState.date.equals(today)
                ||!correctionState.start.equals(murajaahPlan.start)
                ||!corpus.contains(correctionState.end)
                ||!correctionState.end.equals(murajaahActualEnd))
                throw new IllegalStateException("Correction and active Hifz endpoint mismatch");
            murajaahActualEnd=correctionState.end;
            clock.pause();
            if(activeSlot!=null&&correctionState.activeElapsedMs==activeTargetMs()){
                if(!commitIndependentRecall())
                    throw new IllegalStateException("Unable to preserve active recall before correction");
                correctionState=null;
                closeClockForCompletedSession();
                renderMode();
                return;
            }
            renderActiveCorrection();
            return;
        }
        if (murajaahActualEnd != null && !corpus.contains(murajaahActualEnd)) {
            murajaahActualEnd = null;
            if (activeSlot == null) prefs.setActiveMurajaahActualEnd(null);
        }
        int savedPage = activeSlot == null ? prefs.activeMurajaahPage()
            : activeDraft == null ? 0 : activeDraft.page;
        currentPage = savedPage >= 1 && savedPage <= 604
            ? savedPage : geometry.pageForVerse(murajaahPlan.start);
        restoreActiveVoiceReview();
        // Reserve the shared cursor BEFORE showing the Mushaf. Otherwise two
        // Activities opened quickly can start at the same uncredited verse.
        if (activeSlot != null && !checkpointMurajaah(clock.elapsedMs())) {
            sessionCompleted = true;
            program.setText(getString(R.string.session_pending, activeReviewDisplayTitle()));
            progress.setText(R.string.session_feedback_active_other_running);
            updateActiveClockAction();
            return;
        }
        currentSelection = Collections.emptyList();
        currentMask = 100;
        currentLineIds = applyActiveLandmarks(currentPage);
        program.setText(activeReviewDisplayTitle() + " · " + murajaahObjectiveLabel());
        updateMurajaahProgress();
        mushaf.setHighlightVerses(Collections.emptyList());
        showCurrent();
        restoreMurajaahEndpointSelectionOnCurrentPage();
        updateMurajaahActions();
        updateActiveClockAction();
    }

    /**
     * Révision active only. The six exact first/last page-word landmarks are
     * retained. The historical Ibn Kathir/Munir cue holes are REPLACED by the
     * first exact physical QCF word of each approved Ayah Themes passage that
     * begins on the page. None of the corpus, mask code, other Hifz modes,
     * progress counters or page geometry is modified by this display adapter.
     *
     * A page with no new passage beginning still retains six page landmarks.
     * If source data or exact word boxes are missing, fail OPEN (never hide
     * Quran text with an incomplete set of landmarks).
     */
    private boolean activeAyahThemesReady;
    // Stage the new QCF page's exact holes without redrawing the old visible SVG.
    private org.json.JSONArray activePageLandmarks = new org.json.JSONArray();
    private org.json.JSONArray activePageAmorces = new org.json.JSONArray();
    private List<String> applyActiveLandmarks(int page) {
        List<String> lines = geometry.lineIdsOnPage(page);
        activeAyahThemesReady = false;
        activePageLandmarks = new org.json.JSONArray();
        activePageAmorces = new org.json.JSONArray();
        org.json.JSONArray firstLast = new org.json.JSONArray();
        org.json.JSONArray newStarts = new org.json.JSONArray();
        try {
            {
                firstLast = WordGeometryRepository.shared(this).pageLandmarkBoxes(page);
                // The public test APK has no private themes. Exact canonical
                // first/last word boxes remain sufficient for an ordinary mask.
                // A malformed present theme pack still fails open.
                newStarts = ayahThemesTitles == null ? new org.json.JSONArray() : ayahThemesTitles.forPage(page);
                if (firstLast.length() == 6) {
                    // One exact source-word box per new Ayah Themes passage start.
                    // Do not synthesize cues or approximate a word position.
                    activeAyahThemesReady = true;
                    for (int i=0;i<newStarts.length();i++) {
                        org.json.JSONObject cue = newStarts.getJSONObject(i);
                        if (cue.getInt("anchorWordCount") != 1 ||
                                cue.getJSONArray("boxes").length() != 1 ||
                                cue.getString("id").isEmpty()) {
                            activeAyahThemesReady = false;
                            break;
                        }
                    }
                }
            }
        } catch (Exception incomplete) {
            activeAyahThemesReady = false;
        }
        // Atomic mask boot alone publishes geometry and prevents a transient
        // unmasked frame. Invalid sidecar geometry keeps this page readable.
        if (activeAyahThemesReady && !lines.isEmpty()) {
            activePageLandmarks = firstLast;
            activePageAmorces = newStarts;
        } else {
            activeAyahThemesReady = false;
        }
        return lines;
    }

    private void updateMurajaahActions() {
        actions.removeAllViews();
        boolean active = MURAJAAH_ACTIVE.equals(mode);
        List<MurajaahSegment> segments = murajaahSegments();
        int currentIndex = murajaahSegmentIndexForPage(segments, currentPage);
        VerseRef nextSegment = murajaahNextSegmentAfterPage(currentPage);
        if (nextSegment != null) {
            VerseRef jumpTarget = nextSegment;
            MurajaahSegment current = currentIndex >= 0 ? segments.get(currentIndex) : null;
            boolean validated = current == null || murajaahValidatedThroughSegment(segments, currentIndex);
            LinearLayout jumpAction = Ui.roundAction(this, R.drawable.ic_ui_jump_next, getString(R.string.review_next_corpus_passage), v -> {
                if (current != null && !murajaahValidatedThroughSegment(segments, currentIndex)) {
                    Toast.makeText(this, getString(R.string.review_tap_passage_end,
                        murajaahVerseLabel(current.end)), Toast.LENGTH_LONG).show();
                    return;
                }
                if(!allowVoicePageTurn())return;
                if(voiceQuickReview!=null)voiceQuickReview.close();
                currentPage = geometry.pageForVerse(jumpTarget);
                currentSelection = Collections.emptyList();
                currentLineIds = active ? applyActiveLandmarks(currentPage) : Collections.emptyList();
                showCurrent();
                restoreMurajaahEndpointSelectionOnCurrentPage();
                updateMurajaahActions();
            });
            actions.addView(jumpAction);
            if (current != null && !validated && geometry.pageForVerse(current.end) == currentPage) {
                mushaf.setSelection(Collections.singletonList(current.end), currentLineIds);
            }
        }else if(active){
            LinearLayout unavailable=Ui.roundAction(this,R.drawable.ic_ui_jump_next,getString(R.string.review_next_corpus_passage),null);
            unavailable.getChildAt(0).setEnabled(false);actions.addView(unavailable);
        }
        // One physical row: next, aid, mic, report, mask, reveal, validate, previous.
        if(active && activeVoiceActions!=null)actions.addView(activeVoiceActions);
        if (active) {
            addRoundAction(R.drawable.ic_ui_hide_page,getString(R.string.reading_recall),v->{
                if(sessionCompleted||correctionState!=null||voiceController!=null&&voiceController.busy())return;
                currentMask=100;
                currentLineIds=applyActiveLandmarks(currentPage);
                showCurrent();updateRevealButton();
            });
            LinearLayout revealAction = Ui.roundAction(this, R.drawable.ic_ui_reveal, getString(R.string.itqan_reader_reveal), null);
            revealButton = (Button) revealAction.getChildAt(0);
            configureRevealButton(revealButton);
            actions.addView(revealAction);
            if(!BuildConfig.PHONETIC_ENABLED){
                // Same eye control as Lecture: tap remasks, long press supplies
                // the existing hold-to-reveal path without bypassing its ledger.
                View maskAction=actions.getChildAt(actions.getChildCount()-2);
                if(maskAction instanceof LinearLayout){
                    Button mask=(Button)((LinearLayout)maskAction).getChildAt(0);
                    mask.setOnLongClickListener(v->{showActiveSecondaryActions(mask);return true;});
                }
            }
            updateRevealButton();
        }
        if(active&&activeVoiceActions!=null&&voiceMicButton!=null&&!BuildConfig.PHONETIC_ENABLED&&generalAudioButton!=null){
            if(generalAudioButton.getParent() instanceof ViewGroup)((ViewGroup)generalAudioButton.getParent()).removeView(generalAudioButton);
            actions.addView(generalAudioButton);
        }
        LinearLayout validateAction = Ui.roundAction(this, R.drawable.ic_ui_validate, getString(R.string.review_confirm_through_here), v -> finishMurajaah());
        murajaahFinishButton = (Button) validateAction.getChildAt(0);
        murajaahFinishButton.setEnabled(activeSlot == null || timedSessionLimitReached);
        actions.addView(validateAction);
        if (currentIndex > 0) {
            VerseRef previousStart = segments.get(currentIndex - 1).start;
            actions.addView(Ui.roundAction(this, R.drawable.ic_ui_jump_prev, getString(R.string.review_previous_corpus_passage), v -> {
                if(!allowVoicePageTurn())return;
                if(voiceQuickReview!=null)voiceQuickReview.close();
                currentPage = geometry.pageForVerse(previousStart);
                currentSelection = Collections.emptyList();
                currentLineIds = active ? applyActiveLandmarks(currentPage) : Collections.emptyList();
                showCurrent();
                restoreMurajaahEndpointSelectionOnCurrentPage();
                updateMurajaahActions();
            }));
        }else if(active){
            LinearLayout unavailable=Ui.roundAction(this,R.drawable.ic_ui_jump_prev,getString(R.string.review_previous_corpus_passage),null);
            unavailable.getChildAt(0).setEnabled(false);actions.addView(unavailable);
        }
        updateQuickVoiceBar();
    }

    private void showActiveSecondaryActions(View anchor){
        if(voiceController!=null&&voiceController.busy())return;
        android.widget.PopupMenu menu=new android.widget.PopupMenu(this,anchor);
        final List<View> targets=new ArrayList<>();
        for(int i=0;i<actions.getChildCount();i++){
            View child=actions.getChildAt(i);
            if(child instanceof LinearLayout&&((LinearLayout)child).getChildCount()==1){
                View b=((LinearLayout)child).getChildAt(0);
                if(b==revealButton||b.getContentDescription()!=null&&(
                    getString(R.string.review_next_corpus_passage).contentEquals(b.getContentDescription())
                    ||getString(R.string.review_previous_corpus_passage).contentEquals(b.getContentDescription()))){
                    if(b==revealButton)continue; // hold-to-reveal is surfaced as an actual button below
                    targets.add(b);menu.getMenu().add(0,targets.size(),targets.size(),b.getContentDescription()).setEnabled(b.isEnabled());
                }
            }
        }
        if(revealButton!=null&&revealButton.getParent() instanceof View){
            menu.getMenu().add(0,100,100,getString(R.string.itqan_reader_reveal));
        }
        if(voiceAidButton!=null)menu.getMenu().add(0,101,101,getString(voiceAidEnabled?R.string.voice_assistance_disable:R.string.voice_assistance));
        menu.setOnMenuItemClickListener(item->{
            int id=item.getItemId();
            if(id==100){((View)revealButton.getParent()).setVisibility(View.VISIBLE);return true;}
            if(id==101){toggleVoiceAid();return true;}
            if(id>0&&id<=targets.size()){targets.get(id-1).performClick();return true;}
            return false;
        });menu.show();
    }

    private int murajaahSegmentIndexForPage(List<MurajaahSegment> segments, int page) {
        for (int i = 0; i < segments.size(); i++) {
            MurajaahSegment segment = segments.get(i);
            if (page >= segment.startPage && page <= segment.endPage) return i;
        }
        return -1;
    }

    private int murajaahSegmentIndexForVerse(List<MurajaahSegment> segments, VerseRef verse) {
        int ordinal = GeometryRepository.ordinal(verse);
        for (int i = 0; i < segments.size(); i++) {
            MurajaahSegment segment = segments.get(i);
            if (ordinal >= GeometryRepository.ordinal(segment.start) && ordinal <= GeometryRepository.ordinal(segment.end))
                return i;
        }
        return -1;
    }

    /**
     * A block-jump must be earned by actually touching this segment's own last verse first — not
     * by raw ordinal/page magnitude (see murajaahSegments' wraparound warning), but by segment
     * position: either murajaahActualEnd already sits in a later segment (already read past this
     * one earlier), or it sits in this exact segment and has reached its end.
     */
    private boolean murajaahValidatedThroughSegment(List<MurajaahSegment> segments, int segmentIndex) {
        if (murajaahActualEnd == null) return false;
        int actualIndex = murajaahSegmentIndexForVerse(segments, murajaahActualEnd);
        if (actualIndex < 0) return false;
        if (actualIndex > segmentIndex) return true;
        if (actualIndex < segmentIndex) return false;
        return GeometryRepository.ordinal(murajaahActualEnd)
            >= GeometryRepository.ordinal(segments.get(segmentIndex).end);
    }

    private static final class MurajaahSegment {
        final VerseRef start;
        final VerseRef end;
        final int startPage;
        final int endPage;
        final int firstIndex, lastIndex;
        MurajaahSegment(VerseRef start, VerseRef end, int startPage, int endPage, int firstIndex, int lastIndex) {
            this.firstIndex = firstIndex;
            this.lastIndex = lastIndex;
            this.start = start; this.end = end; this.startPage = startPage; this.endPage = endPage;
        }
    }

    /**
     * Splits the plan's traversal into maximal contiguous runs (murajaahObjectiveLabel builds the
     * same runs for display). The acquired corpus can hold several disjoint ranges and can wrap
     * mid-plan (e.g. finishing Juz 30's tail and continuing from Al-Baqara), so a later segment's
     * page or verse ordinal can be *lower* than an earlier one's. Callers must never compare
     * across segments by raw page/ordinal magnitude — only by a segment's own [start,end] bounds
     * or by its position in this list.
     */
    private List<MurajaahSegment> murajaahSegments() {
        List<VerseRef> traversal = murajaahPlan.traversalVerses;
        List<MurajaahSegment> segments = new ArrayList<>();
        if (traversal.isEmpty()) return segments;
        VerseRef segmentStart = traversal.get(0);
        VerseRef previous = segmentStart;
        int firstIndex = 0;
        for (int i = 1; i <= traversal.size(); i++) {
            VerseRef current = i < traversal.size() ? traversal.get(i) : null;
            boolean contiguous = current != null
                && GeometryRepository.ordinal(current) == GeometryRepository.ordinal(previous) + 1;
            if (!contiguous) {
                segments.add(new MurajaahSegment(segmentStart, previous,
                    geometry.pageForVerse(segmentStart), geometry.pageForVerse(previous), firstIndex, i-1));
                if (current != null) segmentStart = current;
                firstIndex=i;
            }
            if (current != null) previous = current;
        }
        return segments;
    }

    private VerseRef murajaahNextSegmentAfterPage(int page) {
        List<MurajaahSegment> segments = murajaahSegments();
        if (segments.size() < 2) return null;
        for (int i = 0; i < segments.size(); i++) {
            MurajaahSegment segment = segments.get(i);
            if (page >= segment.startPage && page <= segment.endPage) {
                return i + 1 < segments.size() ? segments.get(i + 1).start : null;
            }
        }
        for (MurajaahSegment segment : segments) if (segment.startPage > page) return segment.start;
        return null;
    }

    private VerseRef murajaahNextSegmentAfter(VerseRef end) {
        if (end == null) return null;
        List<MurajaahSegment> segments = murajaahSegments();
        if (segments.size() < 2) return null;
        int endOrdinal = GeometryRepository.ordinal(end);
        for (int i = 0; i < segments.size(); i++) {
            MurajaahSegment segment = segments.get(i);
            boolean containsEnd = murajaahEndIndex >= 0
                ? murajaahEndIndex >= segment.firstIndex && murajaahEndIndex <= segment.lastIndex
                : endOrdinal >= GeometryRepository.ordinal(segment.start)
                    && endOrdinal <= GeometryRepository.ordinal(segment.end);
            if (containsEnd) {
                return i + 1 < segments.size() ? segments.get(i + 1).start : null;
            }
        }
        return null;
    }

    private void finishMurajaah(){
        if(nativeActivePageReview()){
            if(voicePageFinalizing)return;
            if(voiceController!=null&&voiceController.busy()){finalizeVoicePage(false);return;}
            try{reloadVoiceReports();}catch(RuntimeException invalid){voiceNotice();return;}
            List<RecitationJournal.Event> pending=VoiceQuickReview.blockingPending(this,voiceReports);
            if(pending.stream().anyMatch(event->event.word.page==currentPage)){openQuickVoiceReview(null);return;}
            if(!pending.isEmpty()){
                Toast.makeText(this,getString(R.string.voice_page_pending_elsewhere,pending.get(0).word.page),Toast.LENGTH_LONG).show();
                return;
            }
            if(voicePageUnassessed){allowVoicePageTurn();return;}
        }
        if (activeSlot != null && (!carryActiveOverMidnight()
                || clock.elapsedMs() < activeTargetMs())) return;
        if (!StructuredSessionPolicy.murajaahCanValidate(murajaahActualEnd != null
                && (activeSlot==null||murajaahPlan.traversalVerses.contains(murajaahActualEnd)))) {
            Toast.makeText(this, getString(R.string.session_feedback_tap_last_reviewed), Toast.LENGTH_LONG).show();
            return;
        }
        if (chooseMurajaahOccurrence()) return;
        VerseRef unread = murajaahNextSegmentAfter(murajaahActualEnd);
        if (unread != null) {
            // Single prompt instance: repeated E-Ink taps cannot stack confirmation windows.
            if(murajaahPartialValidationDialog!=null&&murajaahPartialValidationDialog.isShowing())return;
            AlertDialog prompt=new AlertDialog.Builder(this).setTitle(R.string.session_feedback_remaining_passage)
                .setMessage(getString(R.string.session_feedback_remaining_warning, murajaahVerseLabel(unread)))
                .setNegativeButton(R.string.session_feedback_continue_reading, null)
                .setPositiveButton(R.string.session_feedback_confirm_anyway, (d, w) -> completeMurajaahValidation())
                .create();
            murajaahPartialValidationDialog=prompt;
            prompt.setOnDismissListener(ignored->{
                if(murajaahPartialValidationDialog==prompt)murajaahPartialValidationDialog=null;
            });
            prompt.show();
            return;
        }
        completeMurajaahValidation();
    }

    /** A verse tap alone cannot tell which lap the learner finished. Ask only in that case. */
    private boolean chooseMurajaahOccurrence() {
        List<VerseRef> route = murajaahPlan.traversalVerses;
        if (murajaahEndIndex >= 0 && murajaahEndIndex < route.size()
                && murajaahActualEnd.equals(route.get(murajaahEndIndex))) return false;
        if (!MurajaahTraversalPolicy.endpointAmbiguous(route, murajaahActualEnd)) return false;
        if (murajaahOccurrenceDialog != null && murajaahOccurrenceDialog.isShowing()) return true;
        List<Integer> positions = new ArrayList<>();
        List<String> options = new ArrayList<>();
        for (int i=0; i<route.size(); i++) {
            if (murajaahActualEnd.equals(route.get(i))) {
                positions.add(i);
                options.add(getString(R.string.session_feedback_review_occurrence, positions.size()));
            }
        }
        AlertDialog prompt = new AlertDialog.Builder(this)
            .setTitle(R.string.session_feedback_review_choose_occurrence)
            .setItems(options.toArray(new String[0]), (dialog, choice) -> {
                murajaahEndIndex=positions.get(choice);
                if (activeSlot != null && !checkpointMurajaah(clock.elapsedMs())) {
                    murajaahEndIndex=-1;
                    onError(getString(R.string.session_feedback_review_save_before_confirm));
                    return;
                }
                finishMurajaah();
            }).setNegativeButton(R.string.voice_cancel, null).create();
        murajaahOccurrenceDialog = prompt;
        prompt.setOnDismissListener(ignored -> {
            if (murajaahOccurrenceDialog == prompt) murajaahOccurrenceDialog=null;
        });
        prompt.show();
        return true;
    }

    /**
     * Active and passive each advance their own independent cursor over their own corpus (see
     * activeMurajaahCorpus): active excludes "à stabiliser" material, so the two can diverge —
     * there is no guaranteed overlap between what active tests and what passive covers that same
     * day. Active's elapsed time is also excluded from the maintenance speed calibration, since a
     * masked recall pass (thinking time, reveals) runs at a different pace than plain passive
     * reading and would otherwise corrupt the per-line estimate both modes size their line targets
     * from.
     */
    private void completeMurajaahValidation(){
        boolean active = MURAJAAH_ACTIVE.equals(mode);
        if(standaloneFragility){
            if(correctionState==null||!"DONE".equals(correctionState.stage))return;
            ActiveReviewCorrectionStore.State completed=correctionState;
            int processed="DONE".equals(completed.stage)?completed.pages.size():completed.pageIndex;
            int corrected=processed-completed.deferred.size();
            if(!correctionStore.finishIndependent(completed)){
                onError(getString(R.string.session_feedback_correction_save));return;
            }
            stopFragilityClock();
            correctionState=null;
            sessionCompleted=true;
            ++correctionRenderGeneration;
            int remaining=completed.pages.size()-corrected;
            String summary = remaining > 0
                ? getString(R.string.session_feedback_correction_remaining, corrected, completed.pages.size(), remaining)
                : getString(R.string.session_feedback_correction_finished, corrected, completed.pages.size());
            Toast.makeText(this, summary, Toast.LENGTH_LONG).show();
            // Return directly to the existing Parcours; no inert masked end screen.
            finish();
            return;
        }
        if (activeSlot != null && correctionState == null
                && clock.elapsedMs() < activeTargetMs()) return;
        if (activeSlot != null && correctionState != null && activeReceiptLabel() == null
                && sessionDate.isBefore(HifzClock.today())) {
            if (!activeSlots.finishCorrectionWithoutReceipt(sessionDate, activeSlot)) return;
            stopFragilityClock();
            correctionState = null;
            expireActiveReview();
            return;
        }
        if(activeSlot!=null&&correctionState!=null&&activeReceiptLabel()!=null){
            if(!"DONE".equals(correctionState.stage)
                    && correctionState.correctionElapsedMs<fragilityTargetMs())return;
            if(!activeSlots.finishIndependentCorrection(sessionDate,activeSlot,correctionState)){
                onError(getString(R.string.session_feedback_fragilities_finish));return;
            }
            stopFragilityClock();
            correctionState=null;
            closeClockForCompletedSession();
            renderMode();
            return;
        }
        if(active && correctionState==null){
            if(activeSlot!=null&&!carryActiveOverMidnight())return;
            if (!checkpointMurajaah(clock.elapsedMs())) {
                onError(getString(R.string.session_feedback_review_save_before_confirm));
                return;
            }
            if(activeSlot!=null&&!activeSlots.settleOtherCorrections(sessionDate,activeSlot)){
                onError(getString(R.string.session_feedback_defer_old_fragilities));return;
            }
            List<Integer> revealedPages=activeSlot==null?ActiveReviewCorrectionPlan.select(
                correctionStore.revealed(sessionDate.toString(),murajaahPlan.start))
                :FragilityQueuePolicy.merge(
                    correctionStore.pagesToCorrect(sessionDate.toString(),murajaahPlan.start),
                    prefs.weakVersePages(geometry));
            if(!revealedPages.isEmpty()){
                // Freeze the original cursor and time. These repeated pages earn no new credit.
                if(!correctionStore.begin(sessionDate.toString(),murajaahPlan.start,
                        murajaahActualEnd,activeSlot==null?clock.elapsedMs():activeTargetMs(),
                        revealedPages,currentPage)){
                    onError(getString(R.string.session_feedback_reread_save));return;
                }
                correctionState=correctionStore.pending();
                clock.pause();
                if(activeSlot!=null){
                    if(!commitIndependentRecall()){
                        onError(getString(R.string.session_feedback_review_save_resume));return;
                    }
                    correctionState=null;
                    closeClockForCompletedSession();
                    renderMode();
                    requestFinalVoiceReview();
                }else renderActiveCorrection(); // historical unscoped checkpoint only
                return;
            }
        }
        if(active&&correctionState!=null&&!"DONE".equals(correctionState.stage)
                &&(activeSlot==null||correctionState.correctionElapsedMs<fragilityTargetMs())){
            onError(getString(R.string.session_feedback_reread_masked));return;
        }
        if (activeSlot != null && correctionState != null && !carryActiveOverMidnight()) {
            onError(getString(R.string.session_feedback_correction_resume_check));
            return;
        }
        long elapsed=activeSlot!=null?activeTargetMs()
            :active&&correctionState!=null?correctionState.activeElapsedMs:clock.elapsedMs();
        int lines = countMurajaahLinesThrough(murajaahActualEnd);
        EligibleCorpus corpus = active ? prefs.activeMurajaahCorpus() : prefs.murajaahCorpus(geometry);
        VerseRef next = corpus.next(murajaahActualEnd);
        if (active) {
            String label = activeReviewTitle() + " · testé : " + QuranSurahNames.range(murajaahPlan.start, murajaahActualEnd)
                + " · " + lines + "L/" + Math.max(0L, elapsed / 1000L) + "s";
            boolean committed = activeSlot == null
                ? prefs.completeActiveMurajaah(next, sessionDate.toString(), label)
                : activeSlots.complete(sessionDate, activeSlot, murajaahPlan.start, next, label, confirmedCoverage(), geometry);
            if (!committed) {
                onError(getString(R.string.session_feedback_active_validation_save));
                return;
            }
            stopFragilityClock();
            // Return to the genuine pre-correction reading location; no fake cursor movement.
            if(correctionState!=null){
                currentPage=correctionState.originPage;
                currentMask=100;
            }
            // Scoped corrections close atomically with their receipt and cursor.
            if(activeSlot==null&&!correctionStore.clear())
                onError(getString(R.string.session_feedback_reread_cleanup));
            correctionState=null;
            validatedCorrespondenceVerse=CorrespondenceCases.lastValidatedAnchor(
                murajaahPlan.traversalVerses,murajaahActualEnd);
            validatedDiscriminantVerse=null;
            if(AtlasDiscriminantCases.indexFor(murajaahActualEnd.getSurah(),murajaahActualEnd.getAyah())>=0)
                validatedDiscriminantVerse=murajaahActualEnd;
            else if(murajaahPlan.traversalVerses.contains(murajaahActualEnd))
                for(VerseRef verse:murajaahPlan.traversalVerses){
                    if(AtlasDiscriminantCases.indexFor(verse.getSurah(),verse.getAyah())>=0)
                        validatedDiscriminantVerse=verse;
                    if(verse.equals(murajaahActualEnd))break;
                }
        } else {
            SpeedCalibration.Result calibration = speedStore.calibrateMaintenance(lines, elapsed);
            String raw = HifzSpeedStore.instrumentationLabel(lines, elapsed, calibration);
            if (calibration.status == SpeedCalibration.Status.ATYPICAL) raw += "·atyp";
            String label = "Révision · réel : " + QuranSurahNames.range(murajaahPlan.start, murajaahActualEnd)
                + " · prochain curseur " + QuranSurahNames.verse(next) + " · " + raw;
            if (!prefs.completeMurajaah(next, murajaahPlan.start, murajaahActualEnd, sessionDate.toString(), label)) {
                onError(getString(R.string.session_feedback_review_validation_save));
                return;
            }
        }
        closeClockForCompletedSession();
        renderMode();
        if(active)requestFinalVoiceReview();
    }

    private String confirmedCoverage(){
        return murajaahEndIndex >= 0
            ? ActiveReviewCoverage.confirm(murajaahPlan.traversalVerses, murajaahActualEnd, murajaahEndIndex)
            : ActiveReviewCoverage.encode(ActiveReviewCoverage.through(murajaahPlan.traversalVerses,murajaahActualEnd));
    }

    private boolean commitIndependentRecall(){
        if(activeSlot==null||correctionState==null||murajaahPlan==null||murajaahActualEnd==null
                ||!murajaahPlan.traversalVerses.contains(murajaahActualEnd))return false;
        if(activeReceiptLabel()!=null)return true;
        if(!carryActiveOverMidnight())return false;
        int lines=countMurajaahLinesThrough(murajaahActualEnd);
        VerseRef next=prefs.activeMurajaahCorpus().next(murajaahActualEnd);
        String label=activeReviewTitle()+" · testé : "+QuranSurahNames.range(murajaahPlan.start,murajaahActualEnd)
            +" · "+lines+"L/"+activeTargetMs()/1000L+"s";
        if(!activeSlots.completeRecallAndQueue(sessionDate,activeSlot,murajaahPlan.start,next,label,confirmedCoverage(),geometry))return false;
        setValidatedReviewAnchors(murajaahPlan.traversalVerses, murajaahActualEnd);
        return true;
    }

    private void setValidatedReviewAnchors(List<VerseRef> traversal, VerseRef end) {
        validatedCorrespondenceVerse = CorrespondenceCases.lastValidatedAnchor(traversal, end);
        validatedDiscriminantVerse = null;
        for (VerseRef verse : traversal) {
            if (AtlasDiscriminantCases.indexFor(verse.getSurah(), verse.getAyah()) >= 0)
                validatedDiscriminantVerse = verse;
            if (verse.equals(end)) break;
        }
    }

    /** Original 15-line QCF page; reread in full before masked recitation. */
    private long correctionRenderGeneration;

    private void renderActiveCorrection() {
        final long generation=++correctionRenderGeneration;
        fragilityPageReady=false;
        if(fragilityVersePicker!=null){fragilityVersePicker.dismiss();fragilityVersePicker=null;}
        ActiveReviewCorrectionStore.State state=correctionState;
        if(state==null)return;
        if("DONE".equals(state.stage)){completeMurajaahValidation();return;}
        updateActiveClockAction();
        closeAudio();
        if(generalAudioButton!=null)generalAudioButton.setVisibility(View.GONE);
        currentPage=state.page();
        correctionMaskedPageReady=false;
        correctionPageDoneButton=null;
        currentMask="READ".equals(state.stage)?0:100;
        currentSelection=Collections.emptyList();
        currentLineIds=currentMask==100?geometry.lineIdsOnPage(currentPage):Collections.emptyList();
        program.setText(R.string.fragility_title);
        timerText.setTextSize(displayUsesWideLayout(this, 600) && Ui.windowShortSideDp(this) >= 600 ? 19f : 15f);
        timerText.setTextColor(Ui.INK);
        timerText.setFontFeatureSettings("tnum");
        if(standaloneFragility)timerText.setText(R.string.fragility_free);
        else if(activeSlot!=null){
            if(fragilityClock==null)fragilityClock=new SessionClock(state.correctionElapsedMs,this::onFragilityTick);
            showFragilityTime(state.correctionElapsedMs);
        }
        mushaf.setHighlightVerses(Collections.emptyList());
        int visibility = state.assisted ? R.string.fragility_assisted
            : currentMask == 100 ? R.string.fragility_masked : R.string.fragility_visible;
        progress.setText(getString(R.string.fragility_progress, state.page(), state.pageIndex,
            state.pages.size(), getString(visibility)));
        actions.removeAllViews();
        // Fragility commands share one row in all window sizes.
        LinearLayout primary = actions;
        LinearLayout secondary = actions;
        int remaining=state.pages.size()-state.pageIndex;
        // Mushaf navigation is RTL even when the app UI is French, English or Wolof.
        // Use the same validated glyph family, but next points left and previous right.
        Button next=Ui.iconButton(this,R.drawable.ic_ui_previous,getString(R.string.fragility_next),v->navigateFragility(generation,1));
        next.setEnabled(remaining>1);primary.addView(next);
        boolean hidingPage = currentMask == 0 || state.assisted;
        fragilityMaskButton=Ui.iconButton(this,hidingPage ? R.drawable.ic_ui_hide_page : R.drawable.ic_ui_reveal,
            getString(hidingPage ? R.string.fragility_hide : R.string.fragility_show),v->{
            if(!isCurrentCorrectionRender(generation)||!fragilityPageReady||!fragilityHasTime())return;
            boolean saved=currentMask==0
                ?correctionStore.pageReread(correctionState)
                :correctionState.assisted?correctionStore.remask(correctionState)
                :correctionStore.restartPage(correctionState);
            if(!saved){onError(getString(R.string.fragility_mask_save_error));return;}
            correctionState=correctionStore.pending();renderActiveCorrection();
        });
        primary.addView(fragilityMaskButton);
        primary.addView(Ui.iconButton(this,R.drawable.ic_ui_focus,getString(R.string.fragility_reveal_verse),v->chooseFragilityVerse(generation,false)));
        primary.addView(Ui.iconButton(this,R.drawable.ic_ui_audio,getString(R.string.fragility_audio),v->chooseFragilityVerse(generation,true)));
        correctionPageDoneButton=Ui.iconButton(this,R.drawable.ic_ui_validate,getString(R.string.fragility_validate),v->{
            if(!isCurrentCorrectionRender(generation)||!fragilityHasTime())return;
            if(!correctionMaskedPageReady||correctionState.assisted||audioPlayer!=null){
                onError(getString(R.string.fragility_validate_help));return;
            }
            if(!correctionStore.pageRecalled(correctionState)){
                onError(getString(R.string.fragility_recitation_save_error));return;
            }
            correctionState=correctionStore.pending();renderActiveCorrection();
        });
        correctionPageDoneButton.setEnabled(false);secondary.addView(correctionPageDoneButton);
        secondary.addView(Ui.iconButton(this,R.drawable.ic_hifz_catchup_clock,getString(R.string.fragility_defer),v->{
            if(!isCurrentCorrectionRender(generation)||!fragilityHasTime())return;
            if(!correctionStore.deferPage(correctionState)){
                onError(getString(R.string.fragility_defer_save_error));return;
            }
            correctionState=correctionStore.pending();renderActiveCorrection();
        }));
        Button previous=Ui.iconButton(this,R.drawable.ic_ui_next,getString(R.string.fragility_previous),v->navigateFragility(generation,-1));
        previous.setEnabled(remaining>1);secondary.addView(previous);
        showCurrent();
    }

    private boolean fragilityHasTime(){
        if(standaloneFragility||activeSlot==null)return true;
        if(fragilityClock==null)return false;
        long elapsed=Math.min(fragilityClock.elapsedMs(),fragilityTargetMs());
        onFragilityTick(elapsed);
        if(elapsed>=fragilityTargetMs()){
            if(correctionState!=null)completeMurajaahValidation();
            return false;
        }
        return !fragilityClockFailed;
    }

    private void navigateFragility(long generation,int delta){
        if(!isCurrentCorrectionRender(generation)||!fragilityHasTime())return;
        if(correctionState.pages.size()-correctionState.pageIndex<2)return;
        if(!correctionStore.navigate(correctionState,delta)){onError(getString(R.string.fragility_navigation_save_error));return;}
        correctionState=correctionStore.pending();renderActiveCorrection();
    }

    private void chooseFragilityVerse(long generation,boolean audio){
        if(!isCurrentCorrectionRender(generation)||!fragilityPageReady||!fragilityHasTime())return;
        LinkedHashSet<VerseRef> verses=new LinkedHashSet<>();
        for(WordGeometryRepository.WordBox word:WordGeometryRepository.shared(this).wordsForPage(currentPage))
            verses.add(new VerseRef(word.surah,word.ayah));
        if(verses.isEmpty()){onError(getString(R.string.fragility_geometry_error));return;}
        List<VerseRef> choices=new ArrayList<>(verses);
        String[] labels=new String[choices.size()];
        for(int i=0;i<labels.length;i++)labels[i]=getString(R.string.fragility_verse_item, choices.get(i).toString());
        fragilityVersePicker=new AlertDialog.Builder(this)
            .setTitle(audio ? R.string.fragility_listen_verse : R.string.fragility_show_verse)
            .setItems(labels,(d,i)->applyFragilityAid(generation,choices.get(i),audio))
            .setNegativeButton(R.string.ui_close,null).show();
    }

    private void applyFragilityAid(long generation,VerseRef verse,boolean audio){
        if(!isCurrentCorrectionRender(generation)||!fragilityPageReady||!fragilityHasTime())return;
        org.json.JSONArray boxes=WordGeometryRepository.shared(this).boxesForVerse(currentPage,verse);
        if(boxes.length()==0){onError(getString(R.string.fragility_verse_absent));return;}
        if(audio&&!new HifzAudioGate(this).installed()){
            onError(getString(R.string.fragility_audio_missing));return;
        }
        if("RECALL".equals(correctionState.stage)){
            if(!correctionStore.revealDuringControl(correctionState)){
                onError(getString(R.string.fragility_aid_save_error));return;
            }
            correctionState=correctionStore.pending();
            if(correctionPageDoneButton!=null)correctionPageDoneButton.setEnabled(false);
            if(fragilityMaskButton!=null) {
                Ui.setIconDescription(fragilityMaskButton,getString(R.string.fragility_hide));
                Ui.setButtonIcon(fragilityMaskButton,R.drawable.ic_ui_hide_page);
            }
            progress.setText(getString(R.string.fragility_progress, currentPage, correctionState.pageIndex,
                correctionState.pages.size(), getString(R.string.fragility_assisted)));
        }
        closeAudio();
        if(audio){
            audioPlayer=new HifzAudioDialog(this,mushaf,Collections.singletonList(verse));
            audioPlayer.attachInline(audioHost, true);
        }else if(currentMask==100){
            fragilityPageReady=false;
            correctionMaskedPageReady=false;
            mushaf.showCorrectionVersePreparedPage(currentPage,currentLineIds,boxes);
        }else mushaf.highlightCorrectionVerse(verse,geometry.lineIdsOnPage(currentPage));
    }

    private boolean isCurrentCorrectionRender(long generation) {
        return generation == correctionRenderGeneration && correctionState != null;
    }

    private long fragilityTargetMs(){
        return ActiveReviewDurationPolicy.fragilityMinutes(targetMinutes())*60_000L;
    }

    private void showFragilityTime(long elapsed){
        if(timerText!=null){
            long remaining=Math.max(0L,fragilityTargetMs()-elapsed);
            timerText.setText(SessionClock.format(remaining+((remaining>0)?999L:0L)));
            timerText.setContentDescription(getString(R.string.fragility_time_remaining, timerText.getText()));
        }
    }

    private void onFragilityTick(long elapsed){
        if(standaloneFragility||activeSlot==null||correctionState==null||sessionCompleted||fragilityClockFailed
                ||"DONE".equals(correctionState.stage))return;
        long bounded=Math.min(elapsed,fragilityTargetMs());
        if(bounded>correctionState.correctionElapsedMs){
            if(!correctionStore.recordElapsed(correctionState,bounded)){
                fragilityClockFailed=true;
                if(fragilityClock!=null)fragilityClock.pause();
                onError(getString(R.string.fragility_time_save_error));
                return;
            }
            correctionState=correctionStore.pending();
        }
        showFragilityTime(bounded);
        if(bounded>=fragilityTargetMs()&&sessionResumed&&!fragilityTimeoutPosted){
            fragilityTimeoutPosted=true;
            timerText.post(()->{
                fragilityTimeoutPosted=false;
                if(sessionResumed&&!sessionCompleted&&correctionState!=null
                        &&correctionState.correctionElapsedMs>=fragilityTargetMs())
                    completeMurajaahValidation();
            });
        }
    }

    private void resumeFragilityClock(){
        if(standaloneFragility||fragilityClock==null||correctionState==null||!sessionResumed
                ||!fragilityPageReady||sessionCompleted||fragilityClockFailed)return;
        if(correctionState.correctionElapsedMs>=fragilityTargetMs())
            onFragilityTick(correctionState.correctionElapsedMs);
        else fragilityClock.resume();
    }

    private void stopFragilityClock(){
        SessionClock stopped=fragilityClock;
        fragilityClock=null;
        fragilityClockFailed=true;
        if(stopped!=null)stopped.dispose();
    }

    /**
     * The acquired corpus can be smaller than the time-budgeted line target, so a single
     * Révision session legitimately loops back through it more than once (e.g. a 60-minute
     * objective on a 366-line corpus). "through" may therefore sit on a second or later pass,
     * so this must not stop at the first return to the plan's start — only a hard cap
     * (comfortably above any realistic number of laps) guards against a corrupt corpus.
     */
    private int countMurajaahLinesThrough(VerseRef through){
        if (murajaahPlan == null || through == null) return 0;
        EligibleCorpus corpus = MURAJAAH_ACTIVE.equals(mode) ? prefs.activeMurajaahCorpus() : prefs.murajaahCorpus(geometry);
        if (!corpus.contains(through)) throw new IllegalArgumentException("Fin d’Révision hors du corpus acquis : " + through);
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        if (murajaahEndIndex >= 0 && murajaahEndIndex < murajaahPlan.traversalVerses.size()
                && through.equals(murajaahPlan.traversalVerses.get(murajaahEndIndex))) {
            LinkedHashSet<VerseRef> visited = new LinkedHashSet<>(
                murajaahPlan.traversalVerses.subList(0, murajaahEndIndex + 1));
            for (VerseRef reviewed : visited) ids.addAll(geometry.lineIdsForVerseRange(reviewed, reviewed));
            return ids.size();
        }
        VerseRef cursor = murajaahPlan.start;
        for (int visited = 0; visited < 6236 * 20; visited++) {
            ids.addAll(geometry.lineIdsForVerseRange(cursor, cursor));
            if (cursor.equals(through)) return ids.size();
            cursor = corpus.next(cursor);
        }
        throw new IllegalArgumentException("Fin d’Révision inaccessible depuis le curseur courant : " + through);
    }

    /**
     * Human-readable objective spanning every disjoint segment the plan actually traverses
     * (the acquired corpus may hold several ranges, and the plan can wrap back through it more
     * than once); a plain "start → end" would silently hide most of the session's real scope.
     */
    private String murajaahObjectiveLabel() {
        List<VerseRef> traversal = murajaahPlan.traversalVerses;
        if (traversal.isEmpty()) return murajaahRangeLabel(murajaahPlan.start, murajaahPlan.actualPlannedEnd);
        StringBuilder label = new StringBuilder();
        VerseRef segmentStart = traversal.get(0);
        VerseRef previous = segmentStart;
        for (int i = 1; i <= traversal.size(); i++) {
            VerseRef current = i < traversal.size() ? traversal.get(i) : null;
            boolean contiguous = current != null
                && GeometryRepository.ordinal(current) == GeometryRepository.ordinal(previous) + 1;
            if (!contiguous) {
                if (label.length() > 0) label.append(" · ").append(getString(R.string.session_feedback_then_separator)).append(' ');
                label.append(murajaahRangeLabel(segmentStart, previous));
                if (current != null) segmentStart = current;
            }
            if (current != null) previous = current;
        }
        return label.toString();
    }

    /**
     * User decision: each passage reads right-to-left like the Mushaf ("88 ← 1 البقرة"): the
     * range is a right-to-left isolate (RLI … PDI) and the arrow points left, toward An-Nās.
     */
    private String murajaahRangeLabel(VerseRef start, VerseRef end) {
        return QuranSurahNames.range(start, end);
    }

    private String murajaahVerseLabel(VerseRef ref) {
        return QuranSurahNames.name(ref.getSurah()) + " " + ref.getAyah();
    }

    private void updateMurajaahProgress() {
        if (!isMurajaahMode() || progress == null || murajaahPlan == null) return;
        int minutes = targetMinutes();
        String target = getString(timedSessionLimitReached ? R.string.session_feedback_minutes_target_met
            : R.string.session_feedback_minutes_target, minutes);
        if (murajaahActualEnd == null) {
            progress.setText(target + " · " + getString(R.string.session_feedback_tap_last_reviewed));
        } else {
            String action = timedSessionLimitReached ? target
                : activeSlot != null ? getString(R.string.session_feedback_confirm_after, minutes)
                : getString(R.string.session_feedback_confirm_anytime);
            progress.setText(getString(R.string.session_feedback_endpoint, murajaahActualEnd) + " · " + action);
        }
        eink.local(progress, prefs);
    }

    private void restoreMurajaahEndpointSelectionOnCurrentPage() {
        if (!isMurajaahMode() || murajaahActualEnd == null || mushaf == null) return;
        if (geometry.pageForVerse(murajaahActualEnd) != currentPage) return;
        mushaf.setSelection(Collections.singletonList(murajaahActualEnd), currentLineIds);
    }

    private boolean checkpointMurajaah(long elapsed){
        if (standaloneFragility || !isMurajaahMode() || sessionCompleted || correctionState!=null || murajaahPlan==null) return true;
        if (activeSlot != null) {
            if (!carryActiveOverMidnight()) return false;
            if (!activeSlots.checkpoint(sessionDate, activeSlot, murajaahPlan.start,
                    murajaahActualEnd, currentPage, elapsed, activeClockPaused, targetMinutes(),
                    murajaahPlan.traversalVerses, murajaahEndIndex)) return false;
            activeDraft = activeSlots.draft(sessionDate, activeSlot);
            return true;
        }
        if (MURAJAAH_ACTIVE.equals(mode)) {
            prefs.setActiveMurajaahActualEnd(murajaahActualEnd);
            prefs.setActiveMurajaahPage(currentPage);
        } else {
            prefs.setMurajaahActualEnd(murajaahActualEnd);
            prefs.setMurajaahPage(currentPage);
        }
        return true;
    }

    @Override public void onVerseTap(VerseRef verse){
        if (maintenanceDraft != null) return;
        if(correctionState!=null){
            if(currentMask==100)applyFragilityAid(correctionRenderGeneration,verse,false);
            else mushaf.highlightCorrectionVerse(verse,geometry.lineIdsOnPage(currentPage));
            return;
        }
        if (!isMurajaahMode() || murajaahPlan == null || sessionCompleted) return;
        EligibleCorpus corpus = MURAJAAH_ACTIVE.equals(mode) ? prefs.activeMurajaahCorpus() : prefs.murajaahCorpus(geometry);
        if (!corpus.contains(verse) || (activeSlot!=null&&!murajaahPlan.traversalVerses.contains(verse))) {
            Toast.makeText(this, getString(R.string.session_feedback_verse_outside), Toast.LENGTH_SHORT).show();
            return;
        }
        murajaahActualEnd=verse;
        murajaahEndIndex=-1;
        if(MURAJAAH.equals(mode))discriminantVerse=verse;
        updateDiscriminantAction();
        updateMurajaahProgress();
        mushaf.setSelection(Collections.singletonList(verse),currentLineIds);
        checkpointMurajaah(clock.elapsedMs());
        updateMurajaahActions();
    }

    @Override public void onPageSwipe(int delta){
        if(!nativeActivePageReview()){voiceManualBrowse=true;voiceNextSegment=null;}
        if(correctionState==null)goPage(delta);else navigateFragility(correctionRenderGeneration,delta);
    }
    @Override public void onSemanticCueTap(String passageId) {
        if(semanticTitleDialog!=null&&semanticTitleDialog.isShowing())semanticTitleDialog.dismiss();
        semanticTitleDialog=null;
        if(ayahThemesTitles==null||passageId==null||!passageId.startsWith("AT:"))return;
        String title=ayahThemesTitles.titleForVisibleStart(currentPage,passageId.substring(3));
        if(title==null)return;
        semanticTitleDialog=SemanticTitlePopup.showEnglish(this,title,null);
        SemanticTitlePopup.positionAboveIcons(this,semanticTitleDialog,actions);
    }
    /** Apprentissage, Stabilisation, Renforcement and Consolidation share one reading focus. */
    private boolean usesReadingFocus() {
        return SABQI.equals(mode) || SABQI_TODAY_REVIEW.equals(mode) || ITQAN.equals(mode)
            || RECENT_SABQI_REVIEW.equals(mode) || LEARNING_CONSOLIDATION.equals(mode)
            || CONSOLIDATION_FINAL.equals(mode) || LEARNING_FINAL.equals(mode);
    }

    private void showCurrent(){
        hasShown=true;
        voiceDisplayedPage=-1;
        voiceLastBoxes="";
        voicePaintedAid=Collections.emptySet();
        if (maintenanceDraft != null) {
            if (maintenanceDraft.phase.masked())
                mushaf.showFullMaskedPreparedPage(currentPage, currentLineIds);
            else mushaf.show(currentPage, Collections.emptyList(), currentLineIds, 0,
                !maintenanceDraft.phase.correction());
            return;
        }
        if(MURAJAAH_ACTIVE.equals(mode)&&correctionState!=null){
            if("READ".equals(correctionState.stage)){
                mushaf.showCorrectionVisiblePage(currentPage,geometry.lineIdsOnPage(currentPage));
            }else
                mushaf.showCorrectionFullPreparedPage(currentPage,currentLineIds);
            return;
        }
        if(MURAJAAH_ACTIVE.equals(mode)) {
            // Missing title/word geometry deliberately shows the page in clear.
            // Persist that exposure before loading even its first visible frame.
            if(!activeAyahThemesReady&&(murajaahPlan==null||!correctionStore.recordReveal(
                    sessionDate.toString(),murajaahPlan.start,currentPage))){
                onError(getString(R.string.session_feedback_visible_page_save));
                return;
            }
            // No old-page geometry redraw and no unmasked first frame on BOOX:
            // exact 100% SVG mask plus Quran-word holes precede the reveal.
            if(activeAyahThemesReady&&!sessionCompleted&&activeSlot!=null
                    &&(voiceAidEnabled||(voiceController!=null&&voiceController.tracking())
                        ||nativeActivePageReview()&&(voiceReviewedFolio==currentPage||currentPageHasVoiceCorrections()))){
                try{
                    voicePaintedAid=eligibleAidWords(currentPage);
                    org.json.JSONArray landmarks=combinedVoiceBoxes(currentPage,voicePaintedAid);
                    mushaf.showFreeActivePreparedPage(currentPage,currentLineIds,
                        landmarks,activePageAmorces,activeAyahThemesReady);
                    return;
                }catch(RuntimeException invalid){voicePaintedAid=Collections.emptySet();voiceNotice();}
            }
            // Original 2.0 mask path is unchanged with the two optional aids off.
            mushaf.showFreeActivePreparedPage(currentPage,currentLineIds,
                activePageLandmarks,activePageAmorces,activeAyahThemesReady);
            return;
        }
        if (isSundayFinalPageRepetition() || POST_FINAL_RECALL.equals(mode)) {
            if (currentMask == 100) {
                showSundayFinalLectureMaskPage();
                return;
            }
            sundayFinalAnchorUnavailable = false;
            mushaf.setMaskFollowsSelection(true);
            mushaf.clearSemanticCues();
            mushaf.clearPageLandmarkBoxes();
        } else if(ITQAN.equals(mode))applyItqanAnchors();
        boolean contextFocus=usesReadingFocus()&&!currentLineIds.isEmpty();
        mushaf.show(currentPage,currentSelection,currentLineIds,displayedMask(),contextFocus);
    }


    /** A Sunday finale must never count a visible pass as the required masked recall. */
    private boolean sundayFinalAnchorUnavailable;
    /** Set only by MushafView's generation-checked pageShown after atomic mask paint. */
    private boolean sundayFinalMaskedPageReady;

    private boolean isSundayFinalPageRepetition() {
        return consolidationSession != null && !consolidationSession.readyToClose()
            && ((LEARNING_FINAL.equals(mode) || CONSOLIDATION_FINAL.equals(mode))
                && consolidationSession.cycle().units().get(consolidationSession.nextUnitIndex())
                    .protocol() == ConsolidationCycleEngine.Protocol.SUNDAY_PAGE
                || RECENT_SABQI_REVIEW.equals(mode)
                && consolidationSession.cycle().units().get(consolidationSession.nextUnitIndex())
                    .protocol() == ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED);
    }

    /**
     * Reuses exactly the Lecture > Révision active amorce mask:
     * Ayah Themes word-one cues, six exact QCF landmark words, and the
     * atomic prepared first paint in MushafView. No Al-Munīr fallback.
     * Only currentLineIds, kept separately, can earn final credits.
     */
    private void showSundayFinalLectureMaskPage() {
        java.util.List<String> pageLines = java.util.Collections.emptyList();
        org.json.JSONArray landmarks = new org.json.JSONArray();
        org.json.JSONArray anchors = new org.json.JSONArray();
        boolean ready = false;
        try {
            pageLines = geometry.lineIdsOnPage(currentPage);
            if (ayahThemesTitles != null && !pageLines.isEmpty()) {
                landmarks = WordGeometryRepository.shared(this).pageLandmarkBoxes(currentPage);
                anchors = ayahThemesTitles.forPage(currentPage);
                if (landmarks.length() == 6) {
                    ready = true;
                    for (int i = 0; i < anchors.length(); i++) {
                        org.json.JSONObject cue = anchors.getJSONObject(i);
                        if (cue.getInt("anchorWordCount") != 1
                            || cue.getJSONArray("boxes").length() != 1
                            || cue.getString("id").isEmpty()) {
                            ready = false;
                            break;
                        }
                    }
                }
            }
        } catch (Exception missingExactGeometry) {
            ready = false;
        }
        sundayFinalAnchorUnavailable = !ready;
        sundayFinalMaskedPageReady = false;
        // Never show the Arabic glyphs unmasked and then paint the mask over
        // them: BOOX retains the momentary frame as E-Ink ghosting.
        mushaf.showFreeActivePreparedPage(currentPage, pageLines, landmarks, anchors, ready);
    }

    /** True when an anchored post-An-Nās page has an amorce without exact geometry: that page
     *  then stays visible (fail open) rather than hide Quran text behind an unverified anchor. */
    private boolean itqanAnchorFailOpen;

    /**
     * Post-An-Nās maintenance recall (pass 3; legacy OPEN sessions also pass 4):
     * the hizb disappears at 100% except validated anchors — Al-Munīr amorces (audited V2.1
     * start words, SemanticPassageRepository) of every unit beginning inside this Itqān unit on
     * the shown page, cut as exact quran-ws word holes — plus the reader's permanent page cues.
     * The page's first/last three words (a Révision active aid) are deliberately not added.
     * Nothing is invented or approximated: if one of those amorces has no exact boxes, the page
     * fails open. Every other Itqān repetition (visible, deep eraser, validation) clears them.
     */
    private void applyItqanAnchors() {
        itqanAnchorFailOpen = false;
        mushaf.setLandmarkLines(null, null);
        boolean anchored = !sessionCompleted && currentMask == 100 && itqanUnit != null
            && ItqanMaintenancePolicy.anchoredRecallRep(itqanUnitPlan, prefs.itqanRep())
            && currentLineIds != null && !currentLineIds.isEmpty();
        if (!anchored || semanticPassages == null || !semanticPassages.isAvailable()) {
            mushaf.clearSemanticCues();
            mushaf.clearPageLandmarkBoxes();
            if (anchored) itqanAnchorFailOpen = true; // anchors unavailable: never recall blind
            return;
        }
        org.json.JSONArray cues = new org.json.JSONArray();
        try {
            org.json.JSONArray page = semanticPassages.readerCuesForPage(currentPage);
            for (int i = 0; i < page.length(); i++) {
                org.json.JSONObject cue = page.getJSONObject(i);
                SemanticPassageRepository.Cue meta = semanticPassages.cue(cue.getString("id"));
                if (meta == null || !ItqanMaintenancePolicy.amorceInsideUnit(
                        meta.startVerse, itqanUnit.start, itqanUnit.end)) continue;
                if (cue.getJSONArray("boxes").length() != cue.getInt("anchorWordCount")) {
                    itqanAnchorFailOpen = true;
                    break;
                }
                cues.put(cue);
            }
        } catch (org.json.JSONException malformed) {
            itqanAnchorFailOpen = true;
        }
        mushaf.clearPageLandmarkBoxes();
        // A unit that has no Ibn Kathir beginning on the displayed page must
        // remain visible; a totally covered page is not a valid recall aid.
        if (cues.length() == 0) itqanAnchorFailOpen = true;
        if (itqanAnchorFailOpen) { mushaf.clearSemanticCues(); return; }
        mushaf.setSemanticCues(cues, true, false);
    }

    /** Fail open on active-recall pages with incomplete QCF landmark/cue geometry too. */
    private int displayedMask() {
        if (ITQAN.equals(mode) && itqanAnchorFailOpen) return 0;
        if ((isSundayFinalPageRepetition()||POST_FINAL_RECALL.equals(mode)) && sundayFinalAnchorUnavailable) return 0;
        if (MURAJAAH_ACTIVE.equals(mode) && currentMask > 0
                && correctionState==null && !activeAyahThemesReady) return 0;
        return currentMask;
    }

    private void goPage(int delta) {
        if(delta==0||currentPage+delta<1||currentPage+delta>604)return;
        if(!allowVoicePageTurn(delta))return;
        if(VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null)voiceQuickReview.close();
        if(!settleStructuredVoice())return;
        if(correctionState!=null || maintenanceDraft!=null)return;
        int target=Math.max(1,Math.min(604,currentPage+delta));
        boolean limited=SABQI.equals(mode)||SABQI_TODAY_REVIEW.equals(mode)||ITQAN.equals(mode)
            ||RECENT_SABQI_REVIEW.equals(mode)||LEARNING_CONSOLIDATION.equals(mode)
            ||CONSOLIDATION_FINAL.equals(mode)||LEARNING_FINAL.equals(mode)
            ||POST_FINAL_RECALL.equals(mode);
        if(limited)target=Math.max(unitFirstPage,Math.min(unitLastPage,target));
        if(target==currentPage)return;closeAudio();currentPage=target;
        if(MURAJAAH_ACTIVE.equals(mode))currentLineIds=applyActiveLandmarks(currentPage);
        showCurrent();
        boolean groupedCycle=RECENT_SABQI_REVIEW.equals(mode)||LEARNING_CONSOLIDATION.equals(mode)
            ||CONSOLIDATION_FINAL.equals(mode)||LEARNING_FINAL.equals(mode);
        if(groupedCycle&&consolidationSession!=null&&!consolidationSession.readyToClose())updateGroupedCycleRepAction();
        if(isMurajaahMode()&&murajaahPlan!=null&&!sessionCompleted)updateMurajaahActions();
    }

    private void addRoundAction(int iconRes,String label,View.OnClickListener listener){
        LinearLayout box=Ui.roundAction(this,iconRes,label,listener);actions.addView(box);
    }

    private void runValidationSafely(Runnable validation) {
        if(!settleStructuredVoice())return;
        if (validation == null) return;
        if (prefs.isJoker(HifzClock.today()) && JokerSessionPolicy.suspended(mode)) {
            onError(getString(R.string.joker_suspended));
            return;
        }
        try {
            validation.run();
        } catch (RuntimeException error) {
            android.util.Log.e("QuranHifz", "Validation failed for " + mode, error);
            onError(getString(R.string.session_feedback_progress_check));
        }
    }

    private void configureRevealButton(Button button) {
        button.setOnTouchListener((view,event)->{
            int action=event.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN){
                if(!settleStructuredVoice())return true;
                if(currentMask<=0)return false;
                if (universalSession && SABQI.equals(mode) && !prefs.markSabqiReveal(sabqiLessonToken,prefs.sabqiRep())) {
                    onError(getString(R.string.sabqi_reveal_save_error));
                    return true;
                }
                if (universalSession && ITQAN.equals(mode) && maintenanceDraft == null && frozenItqan == null
                        && !prefs.markUniversalItqanReveal(itqanProofToken, prefs.itqanRep(), itqanUnitPlan)) {
                    onError(getString(R.string.sabqi_reveal_save_error));
                    return true;
                }
                revealedThisRep=true;
                if (maintenanceDraft != null) {
                    if (!maintenancePageReady || !prefs.juzMaintenance().reveal(maintenanceDraft, maintenancePlan)) {
                        onError(getString(R.string.session_feedback_reveal_save));
                        return true;
                    }
                    maintenanceDraft = prefs.juzMaintenance().read();
                    if (maintenanceDraft.correctionAssisted) {
                        Ui.setIconDescription(maintenancePageAction, getString(R.string.maintenance_retry));
                        Ui.setButtonIcon(maintenancePageAction, R.drawable.ic_ui_repeat);
                    }
                } else if(MURAJAAH_ACTIVE.equals(mode)&&correctionState!=null){
                    if(!correctionStore.revealDuringControl(correctionState)){
                        onError(getString(R.string.session_feedback_this_reveal_save));return true;
                    }
                    correctionState=correctionStore.pending();
                    if(correctionPageDoneButton!=null)correctionPageDoneButton.setEnabled(false);
                }else if(MURAJAAH_ACTIVE.equals(mode)){
                    if(murajaahPlan==null||!correctionStore.recordReveal(
                            sessionDate.toString(),murajaahPlan.start,currentPage)){
                        onError(getString(R.string.session_feedback_revealed_page_save));return true;
                    }
                }
                view.setPressed(true);mushaf.setMask(0);return true;
            }
            if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL){
                view.setPressed(false);mushaf.setMask(displayedMask());if(action==android.view.MotionEvent.ACTION_UP)view.performClick();return true;
            }
            return false;
        });
    }

    private boolean consumeReveal(){boolean revealed=revealedThisRep;revealedThisRep=false;return revealed;}
    private void updateRevealButton(){if(revealButton!=null)revealButton.setEnabled(currentMask>0);}

    private void openAudio(){
        if(VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null)voiceQuickReview.close();
        if(voiceReviewDialog!=null)voiceReviewDialog.closeAudio();
        if(voiceController!=null&&voiceController.busy()){
            voiceController.stop();
            return; // never play a reference into the still-draining microphone
        }
        if (maintenanceDraft != null && maintenanceDraft.phase.masked()) return;
        HifzAudioGate gate=new HifzAudioGate(this);
        if(!gate.installed()){
            Toast.makeText(this,getString(R.string.session_feedback_install_audio),Toast.LENGTH_LONG).show();
            startActivity(new Intent(this,SettingsActivity.class));
            return;
        }
        if(MURAJAAH_ACTIVE.equals(mode)&&!sessionCompleted){
            boolean saved=correctionState!=null
                ? "READ".equals(correctionState.stage)||correctionStore.revealDuringControl(correctionState)
                : murajaahPlan!=null&&correctionStore.recordReveal(
                    sessionDate.toString(),murajaahPlan.start,currentPage);
            if(!saved){onError(getString(R.string.session_feedback_audio_aid_save));return;}
            if(correctionState!=null&&"RECALL".equals(correctionState.stage)){
                correctionState=correctionStore.pending();
                if(correctionPageDoneButton!=null)correctionPageDoneButton.setEnabled(false);
            }
        }
        closeAudio();
        audioPlayer=new HifzAudioDialog(this,mushaf,currentSelection);
        audioPlayer.attachInline(audioHost);
    }

    private void closeAudio(){
        HifzAudioDialog current=audioPlayer;
        audioPlayer=null;
        if(current!=null)current.detachInline();
    }

    private void restartAnchoringClockAfterDeferral(){
        lastCheckpointBucket=-1L;
        clock.reset();
        prefs.setElapsedFor(mode,0L);
        clock.resume();
    }

    private void closeClockForCompletedSession(){
        if(VoiceCorrectionLevel.nativeDashboard()&&MURAJAAH_ACTIVE.equals(mode)&&!standaloneFragility){
            if(voiceQuickReview!=null)voiceQuickReview.closeAudio();
            if(voiceReviewDialog!=null)voiceReviewDialog.closeAudio();
            if(!new VoiceTakeStore(this).closeNativeSessionAudio(voiceSessionId()))voiceNotice();
        }
        if(voiceController!=null&&voiceController.busy())voiceController.stop();
        if(voiceAidSession!=null)try{voiceAidSession.reconcile();}catch(RuntimeException invalid){voiceNotice();}
        sessionCompleted=true;awaitingValidation=false;clock.pause();clock.reset();
        if (activeSlot == null) prefs.setElapsedFor(mode,0L);
        prefs.clearMaskEntropy(mode);
        if (RECENT_SABQI_REVIEW.equals(mode) || LEARNING_CONSOLIDATION.equals(mode)
            || CONSOLIDATION_FINAL.equals(mode) || LEARNING_FINAL.equals(mode)) metricsStore.clearConsolidation();
    }
    private boolean isTimedMode() {
        return SABQI_TODAY_REVIEW.equals(mode) || MURAJAAH.equals(mode) || MURAJAAH_ACTIVE.equals(mode);
    }
    private boolean isMurajaahMode() {
        return MURAJAAH.equals(mode) || MURAJAAH_ACTIVE.equals(mode);
    }
    private int targetMinutes(){
    if(standaloneFragility)return standaloneMinutes;
    if (activeSlot != null) {
        return activeSlots.targetMinutes(sessionDate, activeSlot, prefs.activeReviewMinutes(geometry));
    }
    SessionKind kind;
    if (SABQI.equals(mode)) kind = SessionKind.SABQI_NEW;
    else if (SABQI_TODAY_REVIEW.equals(mode)) kind = SessionKind.SABQI_TODAY_REVIEW;
    else if (ITQAN.equals(mode)) kind = SessionKind.ITQAN;
    else if (RECENT_SABQI_REVIEW.equals(mode) || LEARNING_CONSOLIDATION.equals(mode)
        || CONSOLIDATION_FINAL.equals(mode) || LEARNING_FINAL.equals(mode)) kind = SessionKind.RECENT_SABQI_REVIEW;
    else if (MURAJAAH_ACTIVE.equals(mode)) kind = SessionKind.ACTIVE_MURAJAAH;
    else kind = SessionKind.OLD_ITQAN_MURAJAAH;
    if (kind == SessionKind.OLD_ITQAN_MURAJAAH || kind == SessionKind.ACTIVE_MURAJAAH) {
        // Passive and historical active sessions retain their coverage-based duration.
        return revisionCoverageMinutes();
    }
    return HifzSchedule.INSTANCE.targetMinutesFor(kind);
}
    private int revisionCoverageMinutes() {
        return MaintenanceCoveragePolicy.minutes(
            prefs.acquiredLineCountV6(), geometry.lineCount(), speedStore.maintenanceSecondsPerLine());
    }

    private long activeTargetMs() { return targetMinutes() * 60_000L; }

    private String displayModeName() {
        switch (mode) {
            case SABQI:
            case SABQI_TODAY_REVIEW: return getString(R.string.path_learn);
            case ITQAN: return getString(R.string.path_deepen);
            case RECENT_SABQI_REVIEW:
            case CONSOLIDATION_FINAL: return getString(R.string.path_consolidate);
            case LEARNING_CONSOLIDATION:
            case LEARNING_FINAL: return getString(R.string.path_strengthen);
            case POST_FINAL_RECALL: return getString(R.string.session_feedback_cumulative_masked);
            case MURAJAAH_ACTIVE: return getString(R.string.path_active_review);
            default: return getString(R.string.session_feedback_review);
        }
    }
    @Override public void onReady(){
        if(StructuredSessionPolicy.shouldInitialReaderShow(hasShown, sessionCompleted))showCurrent();
        else if(!hasShown&&hasAuthenticClosingReceipt())showClosingFatiha();
    }
    @Override public void onError(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    @Override public void onPageShown(int page){
        currentPage=page;
        if(nativeReviewRestore!=null)mushaf.post(()->{
            if(!sessionResumed||nativeReviewRestore==null||isFinishing()||isDestroyed())return;
            if(!MURAJAAH_ACTIVE.equals(mode)||sessionCompleted||correctionState!=null)return;
            if(java.util.Objects.equals(voiceSessionId(),nativeReviewRestore.getString("nativeReviewSession")))
                openQuickVoiceReview(null);
            else nativeReviewRestore=null;
        });
        voiceDisplayedPage=page;
        if(voiceRestartOnPaint&&nativeActivePageReview()){
            voiceRestartOnPaint=false;
            final int restartPage=page;
            mushaf.post(()->{
                if(sessionResumed&&currentPage==restartPage&&nativeActivePageReview()&&murajaahPlan!=null
                        &&murajaahPlan.traversalVerses.stream().anyMatch(v->geometry.pageForVerse(v)==restartPage))
                    startActiveVoice(-1);
            });
        }
        if(voiceAidSession!=null&&activeSlot!=null&&sessionDate!=null&&!voicePaintedAid.isEmpty()
                &&!sessionCompleted&&correctionState==null){
            try{voiceAidSession.recordPainted(sessionDate,activeSlot,voicePaintedAid);}
            catch(RuntimeException invalid){voiceNotice();}
        }
        if(voiceController!=null&&voiceController.busy()){
            try{voiceController.notePaintedPage(mushaf,page);}catch(RuntimeException invalid){voiceNotice();}
        }
        updateVoiceBoxes();
        updateStructuredVoiceBoxes();
        refreshQuickVoiceMarkers();
        annotationOverlay.setPage(page);
        if (maintenanceDraft != null && page == maintenanceDraft.page(maintenancePlan)) {
            maintenancePageReady = true;
            maintenancePageAction.setEnabled(true);
            if (revealButton != null) revealButton.setEnabled(true);
        }
        org.json.JSONArray atlasRows=new org.json.JSONArray();
        // Active recall never exposes either a marker or a link; closing Fatiha has none.
        java.util.Set<VerseRef> atlasSeen=new java.util.HashSet<>();
        if(MURAJAAH.equals(mode)&&murajaahPlan!=null&&!sessionCompleted)
            for(VerseRef verse:murajaahPlan.traversalVerses)
                if(canCompareRevisionVerse(verse)&&atlasSeen.add(verse))
                    atlasRows.put(verse.toString());
        if(isMurajaahMode()){
            org.json.JSONArray corrRows=new org.json.JSONArray();
            java.util.Set<VerseRef> corrSeen=new java.util.HashSet<>();
            if(MURAJAAH.equals(mode)&&murajaahPlan!=null&&!sessionCompleted){
                // Only current-page relation anchors, not every verse in the full revision corpus.
                for(VerseRef verse:CorrespondenceCases.versesOnPage(currentPage,geometry))
                    if(canCompareCorrespondenceVerse(verse)&&corrSeen.add(verse))
                        corrRows.put(verse.toString());
            }
            CorrespondenceGutterMarkers.show(mushaf,atlasRows,corrRows);
        }else AtlasDiscriminantMarkers.show(mushaf,atlasRows);
        updateDiscriminantAction();
        if ((isSundayFinalPageRepetition() && currentMask == 100)
                || (POST_FINAL_RECALL.equals(mode) && currentPostFinalReview != null
                    && page == currentPostFinalReview.page && currentMask == 100)) {
            // This callback happens only after the prepared QCF word-hole layer
            // exists; an unloaded/visible frame must not earn a masked pass.
            sundayFinalMaskedPageReady = !sundayFinalAnchorUnavailable;
            if(POST_FINAL_RECALL.equals(mode))updatePostFinalRecallAction();
            else updateGroupedCycleRepAction();
        }
        if(isMurajaahMode()&&!sessionCompleted&&correctionState==null){
            if(MURAJAAH_ACTIVE.equals(mode)){
                currentLineIds=applyActiveLandmarks(page);
                if (activeSlot == null) prefs.setActiveMurajaahPage(page);
                else {
                    activeReaderReady = true;
                    checkpointMurajaah(clock.elapsedMs());
                    updateActiveClockAction();
                    resumeSessionClock();
                }
            } else {
                prefs.setMurajaahPage(page);
            }
            restoreMurajaahEndpointSelectionOnCurrentPage();
        }
        if(semanticTitleDialog!=null&&semanticTitleDialog.isShowing())semanticTitleDialog.dismiss();
        semanticTitleDialog=null;
        if(MURAJAAH_ACTIVE.equals(mode)&&correctionState!=null
                &&"RECALL".equals(correctionState.stage)){
            correctionMaskedPageReady=page==correctionState.page()
                &&!currentLineIds.isEmpty()&&currentMask==100;
            if(correctionPageDoneButton!=null)
                correctionPageDoneButton.setEnabled(correctionMaskedPageReady
                    &&!correctionState.assisted);
        }
        if(correctionState!=null&&page==correctionState.page()){
            fragilityPageReady="READ".equals(correctionState.stage)||correctionMaskedPageReady;
            resumeFragilityClock();
        }
        boolean titleTargets=(isMurajaahMode()&&correctionState==null) || (ITQAN.equals(mode) && currentMask==100
            && itqanUnit!=null && ItqanMaintenancePolicy.anchoredRecallRep(itqanRegime,prefs.itqanRep()));
        if(titleTargets)AyahThemesReviewDisplay.apply(this,mushaf,ayahThemesTitles,page);
        if(MURAJAAH_ACTIVE.equals(mode))mushaf.post(()->{
            if(currentPage==page)followActiveVoicePage();
        });
    }
    @Override protected void onResume(){
        super.onResume();
        sessionResumed=true;
        showSuspendedVoice();
        if(voiceDeferredReviewFolio==currentPage&&voiceHost!=null){
            final int reviewed=voiceDeferredReviewFolio;
            voiceDeferredReviewFolio=-1;
            voiceHost.post(()->{
                if(sessionResumed&&!isFinishing()&&!isDestroyed()&&currentPage==reviewed
                        &&nativeActivePageReview()&&voiceController!=null&&!voiceController.busy())
                    openQuickVoiceReview(null);
            });
        }
        // Only active review: after the screen is built, warm the pinned local model
        // without opening the microphone. Avoid idle loads in other Hifz modes.
        if(MURAJAAH_ACTIVE.equals(mode)&&voiceMicButton!=null&&voiceHost!=null
                &&murajaahPlan!=null&&!sessionCompleted&&correctionState==null
                &&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED){
            voiceHost.post(()->{
                if(sessionResumed&&!isFinishing()&&!isDestroyed()&&!sessionCompleted
                        &&correctionState==null){
                    try{ensureActiveVoiceController();voiceController.prewarm();}
                    catch(RuntimeException ignored){/* explicit microphone start remains available */}
                }
            });
        }
        if(voiceReviewDialog!=null&&(voiceController==null||!voiceController.busy())){
            try{reloadVoiceReports();}catch(RuntimeException invalid){voiceNotice();}
        }
        if (prefs != null && prefs.isJoker(HifzClock.today()) && JokerSessionPolicy.suspended(mode)) {
            if(clock!=null)clock.pause();
            finish();
            return;
        }
        boolean returningFromComparison=correspondenceLaunching;
        correspondenceLaunching=false;
        // BOOX may return before the choice dialog has finished dismissing. A
        // completed selection must NEVER leave its stale dialog blocking the clock.
        if(returningFromComparison&&correspondenceSelector!=null){
            AlertDialog stale=correspondenceSelector;
            correspondenceSelector=null;
            correspondenceSelectorVerse=null;
            correspondenceSelectorClockWasRunning=false;
            if(stale.isShowing())stale.dismiss();
        }
        if(clock==null)return;
        if(activeSlot!=null && !sessionCompleted && !carryActiveOverMidnight()) {
            expireActiveReview();
            return;
        }
        clock.syncPersistedElapsed(persistedSessionElapsed());
        if(!VoiceCorrectionLevel.nativeDashboard()&&voiceReviewDialog!=null&&voiceHost!=null)voiceHost.post(()->{
            if(sessionResumed&&!isFinishing()&&!isDestroyed()&&(voiceController==null||!voiceController.busy()))
                voiceReviewDialog.resumeAfterCorrection(voiceSessionId());
        });
        if(correspondenceSelector==null&&correspondenceSelectorVerse!=null){
            VerseRef verse=correspondenceSelectorVerse;
            List<CorrespondenceCases.Entry> entries=CorrespondenceCases.forVerse(verse);
            if(entries.size()>1&&canCompareCorrespondenceVerse(verse)){
                selectRevisionCorrespondence(verse,entries);
                return;
            }
            correspondenceSelectorVerse=null;
            correspondenceSelectorClockWasRunning=false;
        }
        if(correctionState!=null){
            ActiveReviewCorrectionStore.State live=correctionStore.pending();
            if(live==null){stopFragilityClock();correctionState=null;renderMode();return;}
            correctionState=live;
            resumeFragilityClock();
        }else resumeSessionClock();
        maybeShowFinalVoiceReview();
    }

    private long persistedSessionElapsed() {
        if(standaloneFragility)return 0L;
        if (activeSlot == null) return prefs.elapsedFor(mode);
        return activeDraft == null || activeReceiptLabel()!=null ? 0L : activeDraft.elapsedMs;
    }

    private long sessionDisplayElapsed(long elapsed) {
        if (activeSlot == null) return elapsed;
        if (sessionCompleted && activeReceiptLabel()!=null) return activeTargetMs();
        return Math.min(elapsed, activeTargetMs());
    }

    private void updateActiveClockAction() {
        if (activeClockAction == null) return;
        boolean show = !sessionCompleted && correctionState == null && !timedSessionLimitReached;
        activeClockAction.setVisibility(show ? View.VISIBLE : View.GONE);
        activeClockAction.setEnabled(activeReaderReady);
        Ui.setIconDescription(activeClockAction, getString(activeClockPaused ? R.string.session_resume_action : R.string.session_pause_action));
        Ui.setButtonIcon(activeClockAction, activeClockPaused
            ? R.drawable.ic_ui_resume : R.drawable.ic_ui_pause);
        timerText.setText(SessionTimerPolicy.label(mode,
            sessionDisplayElapsed(clock.elapsedMs()), targetMinutes()));
    }

    /**
     * A running or paused active session remains genuinely resumable across
     * midnight. The old date remains unvalidated; only the date of actual
     * completion can receive a receipt. Never add missed-day minutes or move
     * the acquired-corpus cursor until an authentic completion.
     */
    private boolean carryActiveOverMidnight() {
        if (standaloneFragility || activeSlot == null || activeReceiptLabel()!=null || sessionDate.equals(HifzClock.today())) return true;
        LocalDate now = HifzClock.today();
        if (sessionDate.isAfter(now) || activeDraft == null || sessionCompleted) return false;
        if (correctionState == null && murajaahPlan != null && clock != null) {
            if (!activeSlots.checkpoint(sessionDate, activeSlot, murajaahPlan.start,
                    murajaahActualEnd, currentPage, clock.elapsedMs(),
                    activeClockPaused, targetMinutes(), murajaahPlan.traversalVerses, murajaahEndIndex)) return false;
        }
        if (!activeSlots.carryForward(sessionDate, activeSlot, now, activeSlot)) return false;
        sessionDate = now;
        activeDraft = activeSlots.draft(now, activeSlot);
        correctionStore = activeSlots.correction(now, activeSlot);
        correctionState = correctionStore.pending();
        return true;
    }

    private void expireActiveReview() {
        sessionCompleted = true;
        clock.pause();
        actions.removeAllViews();
        program.setText(getString(R.string.session_ended, activeReviewDisplayTitle()));
        progress.setText(R.string.session_feedback_open_today_review);
        updateActiveClockAction();
    }

    private void toggleActiveClock() {
        if (!sessionResumed || !activeReaderReady || sessionCompleted || correctionState != null
                || timedSessionLimitReached) return;
        activeClockPaused = !activeClockPaused;
        checkpointMurajaah(activeClockPaused ? clock.pause() : clock.elapsedMs());
        if (!activeClockPaused) resumeSessionClock();
        updateActiveClockAction();
    }

    private void resumeSessionClock(){
        if (waitingForEveningLesson) return;
        if (activeSlot != null && !sessionCompleted && correctionState==null
                && !carryActiveOverMidnight()) { expireActiveReview(); return; }
        if (activeSlot != null && (!activeReaderReady || activeClockPaused || timedSessionLimitReached)) return;
        if(sessionResumed&&!isFinishing()&&correspondenceSelector==null&&!sessionCompleted&&!awaitingValidation&&correctionState==null
                &&(!timedSessionLimitReached||isMurajaahMode()))clock.resume();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);
        if(VoiceCorrectionLevel.nativeDashboard()&&voiceQuickReview!=null&&voiceQuickReview.open())
            openQuickVoiceReview(null);
    }
    @Override public void onBackPressed(){if(voiceQuickReview!=null&&voiceQuickReview.open()){voiceQuickReview.close();return;}super.onBackPressed();}
    @Override protected void onPause(){
        if(voiceQuickReview!=null)voiceQuickReview.suspend();
        sessionResumed=false;
        voiceInterimRequested=false;
        if(voiceController!=null&&voiceController.busy()){
            if(isFinishing()||sessionCompleted||!voiceController.suspendForLifecycle(this::showSuspendedVoice)){
                if(structuredVoiceMode())clearStructuredVoiceDisplay();
                voiceController.stop();
            }
        }
        if(voiceReviewDialog!=null)voiceReviewDialog.closeAudio();
        if(clock==null){super.onPause();return;}
        if(fragilityClock!=null)fragilityClock.pause();
        long elapsed=clock.pause();
        if (activeSlot != null) checkpointMurajaah(elapsed);
        else if(sessionCompleted&&!awaitingValidation&&!sessionRenderFailed)prefs.setElapsedFor(mode,0L);
        else{prefs.setElapsedFor(mode,elapsed);checkpointMurajaah(elapsed);}
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(voiceQuickReview!=null)voiceQuickReview.close();
        if(voiceController!=null)voiceController.close();
        if(voiceReviewDialog!=null)voiceReviewDialog.closeAudio();
        if(fragilityLanguagePicker!=null)fragilityLanguagePicker.dismiss();
        if(fragilityVersePicker!=null)fragilityVersePicker.dismiss();
        stopFragilityClock();
        if(murajaahPartialValidationDialog!=null)murajaahPartialValidationDialog.dismiss();
        if(murajaahOccurrenceDialog!=null)murajaahOccurrenceDialog.dismiss();
        if(correspondenceSelector!=null)correspondenceSelector.dismiss();
        if(semanticTitleDialog!=null&&semanticTitleDialog.isShowing())semanticTitleDialog.dismiss();
        closeAudio();
        if(clock!=null)clock.dispose();
        if(mushaf!=null)mushaf.destroySafely();
        super.onDestroy();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if(nativeActivePageReview()&&(code==KeyEvent.KEYCODE_PAGE_UP||code==KeyEvent.KEYCODE_PAGE_DOWN)){
            if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)goPage(code==KeyEvent.KEYCODE_PAGE_UP?-1:1);
            return true;
        }
        if (correctionState != null && (code == KeyEvent.KEYCODE_PAGE_UP || code == KeyEvent.KEYCODE_PAGE_DOWN)) {
            // The reader WebView can consume page keys before Activity.onKeyDown.
            if (event.getAction() == KeyEvent.ACTION_DOWN)
                navigateFragility(correctionRenderGeneration, code == KeyEvent.KEYCODE_PAGE_UP ? -1 : 1);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
    @Override public boolean onKeyDown(int code,KeyEvent e){if(clock==null)return super.onKeyDown(code,e);if(correctionState!=null){if(code==KeyEvent.KEYCODE_PAGE_UP||code==KeyEvent.KEYCODE_PAGE_DOWN){navigateFragility(correctionRenderGeneration,code==KeyEvent.KEYCODE_PAGE_UP?-1:1);return true;}return super.onKeyDown(code,e);}if(code==KeyEvent.KEYCODE_PAGE_UP){goPage(-1);return true;}if(code==KeyEvent.KEYCODE_PAGE_DOWN){goPage(1);return true;}return super.onKeyDown(code,e);}
}

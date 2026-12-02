Warning: truncated output (original token count: 49260)
Total output lines: 3558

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
    private TextView program, progress, timerText;
    private LinearLayout actions, audioHost;
    private HifzAudioDialog audioPlayer;
    private SessionClock clock;
    private final EinkController eink = new EinkController();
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

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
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
                    .setMessage("Les lignes non travaillées restent au prochain jour "
                        +"Sabqi ou Itqān de leur discipline. Rien n’est crédité "
                        +"pour un ancien créneau manqué.")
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
        root.addView(top);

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
        meta.addView(timerText);
        if (activeSlot != null) {
            activeClockAction = Ui.iconButton(this, R.drawable.ic_ui_pause, "Pause", v -> toggleActiveClock());
            meta.addView(activeClockAction);
        }
        root.addView(meta);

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
        mushafContainer.addView(mushaf, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mushafContainer.addView(annotationOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(mushafContainer,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f));

        LinearLayout controlBar = Ui.row(this);
        controlBar.setGravity(Gravity.CENTER);
        controlBar.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,2));
        actions = Ui.row(this);
        actions.setGravity(Gravity.CENTER);
        if(MURAJAAH_ACTIVE.equals(mode)){
            android.widget.HorizontalScrollView actionScroll=new android.widget.HorizontalScrollView(this);
            actionScroll.setHorizontalScrollBarEnabled(false);
            actionScroll.setFillViewport(true);
            actionScroll.addView(actions);
            controlBar.addView(actionScroll,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
        }else controlBar.addView(actions);
        discriminantButton=Ui.iconButton(this,R.drawable.ic_ui_atlas_similar,"Similitudes",v->openRevisionDiscriminant());
        discriminantButton.setVisibility(View.GONE);
        controlBar.addView(discriminantButton);
        if(MURAJAAH_ACTIVE.equals(mode)){
            validatedCorrespondenceButton=Ui.iconButton(this,R.drawable.ic_ui_correspondances,"Correspondances",
                v->openValidatedCorrespondence());
            validatedCorrespondenceButton.setVisibility(View.GONE);
            controlBar.addView(validatedCorrespondenceButton);
        }
        if (!MURAJAAH_ACTIVE.equals(mode)) {
            annotationButton = Ui.iconButton(this, R.drawable.ic_ui_edit, "Annoter", v -> toggleAnnotationMode());
            annotationButton.setSelected(annotationEnabled);
            controlBar.addView(annotationButton);
            annotationUndoButton = Ui.iconButton(this, R.drawable.ic_ui_undo, "Annuler la note", v -> annotationOverlay.undoLastStroke());
            annotationClearButton = Ui.iconButton(this, R.drawable.ic_ui_annotation_erase, "Effacer les notes", v -> annotationOverlay.clearCurrentPage());
            annotationUndoButton.setVisibility(View.GONE);
            annotationClearButton.setVisibility(View.GONE);
            controlBar.addView(annotationUndoButton);
            controlBar.addView(annotationClearButton);
        }
        // Audio only when the recitation pack is actually installed.
        if (new HifzAudioGate(this).installed()) {
            generalAudioButton=Ui.iconButton(this,R.drawable.ic_ui_play,"Écouter",v->openAudio());
            controlBar.addView(generalAudioButton);
        }
        root.addView(controlBar);

        setContentView(root);
        Ui.respectSystemBars(this, root, 0, 0, 0, 0);
    }

    private void toggleAnnotationMode() {
        annotationEnabled = !annotationEnabled;
        annotationOverlay.setDrawingEnabled(annotationEnabled);
        annotationButton.setSelected(annotationEnabled);
        Ui.setIconDescription(annotationButton,
            annotationEnabled ? "Désactiver le crayon" : "Activer le crayon");
        annotationUndoButton.setVisibility(annotationEnabled ? View.VISIBLE : View.GONE);
        annotationClearButton.setVisibility(annotationEnabled ? View.VISIBLE : View.GONE);
    }

    private void renderMode() {
        sessionRenderFailed = false;
        if(fragilityVersePicker!=null){fragilityVersePicker.dismiss();fragilityVersePicker=null;}
        closeAudio();
        // Amorces/page-word holes are never carried into another mode or a validation flow by
        // accident: Révision active and post-An-Nās Itqān recall opt back in explicitly.
        if (mushaf != null) { mushaf.clearSemanticCues(); mushaf.clearPageLandmarkBoxes(); }
        actions.removeAllViews();
        if(generalAudioButton!=null)generalAudioButton.setVisibility(View.VISIBLE);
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
        if(validatedCorrespondenceButton!=null)
            validatedCorrespondenceButton.setVisibility(
                canCompareCorrespondenceVerse(validatedCorrespondenceVerse)?View.VISIBLE:View.GONE);
        if(discriminantButton==null)return;
        if(MURAJAAH_ACTIVE.equals(mode))discriminantVerse=validatedDiscriminantVerse;
        else if(!canCompareRevisionVerse(discriminantVerse)){
            discriminantVerse=null;
            if(MURAJAAH.equals(mode)&&murajaahPlan!=null&&!sessionCompleted)
                for(VerseRef verse:AtlasDiscriminantCases.versesOnPage(currentPage))
                    if(canCompareRevisionVerse(verse)){discriminantVerse=verse;break;}
        }
        boolean allowed=canCompareRevisionVerse(discriminantVerse);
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
        if(discriminantVerse!=null)state.putString("atlasSelected",discriminantVerse.toString());
        if(validatedDiscriminantVerse!=null)state.putString("atlasValidated",validatedDiscriminantVerse.toString());
        if(validatedCorrespondenceVerse!=null)
            state.putString("correspondenceValidated",validatedCorrespondenceVerse.toString());
        if(correspondenceSelectorVerse!=null){
            state.putString("correspondenceSelectorVerse",correspondenceSelectorVerse.toString());
            state.putBoolean("correspondenceSelectorClockWasRunning",correspondenceSelectorClockWasRunning);
        }
        if (activeSlot != null) state.putString("activeSessionDate", sessionDate.toString());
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
        if (MURAJAAH.equals(mode))…31260 tokens truncated…= 0; visited < 6236 * 20; visited++) {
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
                    murajaahPlan.traversalVerses)) return false;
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
        if(MURAJAAH.equals(mode))discriminantVerse=verse;
        updateDiscriminantAction();
        updateMurajaahProgress();
        mushaf.setSelection(Collections.singletonList(verse),currentLineIds);
        checkpointMurajaah(clock.elapsedMs());
        updateMurajaahActions();
    }

    @Override public void onPageSwipe(int delta){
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
        if (validation == null) return;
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
                        Ui.setIconDescription(maintenancePageAction, "Recommencer la page");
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
    }
    @Override protected void onResume(){
        super.onResume();
        sessionResumed=true;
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
            ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause);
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
                    activeClockPaused, targetMinutes())) return false;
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
        if (activeSlot != null && !sessionCompleted && correctionState==null
                && !carryActiveOverMidnight()) { expireActiveReview(); return; }
        if (activeSlot != null && (!activeReaderReady || activeClockPaused || timedSessionLimitReached)) return;
        if(sessionResumed&&!isFinishing()&&correspondenceSelector==null&&!sessionCompleted&&!awaitingValidation&&correctionState==null
                &&(!timedSessionLimitReached||isMurajaahMode()))clock.resume();
    }
    @Override protected void onPause(){
        sessionResumed=false;
        if(clock==null){super.onPause();return;}
        if(fragilityClock!=null)fragilityClock.pause();
        long elapsed=clock.pause();
        if (activeSlot != null) checkpointMurajaah(elapsed);
        else if(sessionCompleted&&!awaitingValidation&&!sessionRenderFailed)prefs.setElapsedFor(mode,0L);
        else{prefs.setElapsedFor(mode,elapsed);checkpointMurajaah(elapsed);}
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(fragilityLanguagePicker!=null)fragilityLanguagePicker.dismiss();
        if(fragilityVersePicker!=null)fragilityVersePicker.dismiss();
        stopFragilityClock();
        if(murajaahPartialValidationDialog!=null)murajaahPartialValidationDialog.dismiss();
        if(correspondenceSelector!=null)correspondenceSelector.dismiss();
        if(semanticTitleDialog!=null&&semanticTitleDialog.isShowing())semanticTitleDialog.dismiss();
        closeAudio();
        if(clock!=null)clock.dispose();
        if(mushaf!=null)mushaf.destroySafely();
        super.onDestroy();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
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

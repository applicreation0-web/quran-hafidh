package com.quransafeguard.hifz.preview;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.quransafeguard.hifz.core.CadenceAction;
import com.quransafeguard.hifz.core.HifzSchedule;
import com.quransafeguard.hifz.core.QuranCanon;
import com.quransafeguard.hifz.core.VerseRange;
import com.quransafeguard.hifz.core.VerseRef;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** BOOX-oriented configuration. Rotation anchor is editable; live cursors are read-only. */
public final class SettingsActivity extends HaafidhNavigationActivity {
    static final String EXTRA_INITIAL_RESTORE = "initialRestore";
    static final String EXTRA_JOKER = "openJokerSettings";
    private static final int REQUEST_AUDIO_ZIP = 4103;
    private static final int REQUEST_BACKUP_EXPORT = 4104;
    private static final int REQUEST_BACKUP_IMPORT = 4105;
    private static final String BACKUP_IMPORT_REVISION = "backupImportRevision";
    private String backupImportRevision;
    private HifzPrefs prefs;
    private HifzSpeedStore speedStore;
    private GeometryRepository geometry;
    private LinearLayout stabilizationRangesBox, acquiredRangesBox, sabqiStartRow, sabqiEndRow, rotationSetting, hardAnchoringSetting, audioSetting, learningDaysSetting, weeklyProgramSetting, morningTimeSetting, eveningTimeSetting;
    private TextView sabqiStatus, itqanStatus, acquiredStatus, effectiveCorpusStatus, murajaahStatus, audioStatus, protocol, consolidationSchemaNote, renforcementSchemaNote;
    private static final DayOfWeek[] WEEKDAYS = {
        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY
    };

    private interface VerseChosen { void accept(VerseRef verse); }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if(savedInstanceState!=null)backupImportRevision=savedInstanceState.getString(BACKUP_IMPORT_REVISION);
        handleSystemBack(this::onInAppBack);
        prefs = new HifzPrefs(this);
        if (getIntent().getBooleanExtra(EXTRA_INITIAL_RESTORE, false) && prefs.universalSetupPending()) {
            LinearLayout restore = subScreen(null, R.string.setup_restore, 0);
            restore.addView(Ui.button(this, getString(R.string.setup_restore), view -> confirmImportBackup()));
            showScreen(restore);
            return;
        }
        speedStore = new HifzSpeedStore(this);
        try {
            geometry = GeometryRepository.get(this);
        } catch (Throwable error) {
            Ui.showFatal(this, getString(R.string.settings_geometry_error));
            return;
        }

        // Spec UI pass 2 (§6): a six-line root; each rubric opens its own short sub-screen. Every
        // row below is the same as before — only where it is shown changed.
        LinearLayout root = subScreen(null, R.string.nav_settings, 0);
        root.addView(Ui.settingRow(this, getString(R.string.app_language), HaafidhActivity.LANGUAGE_LABELS[HaafidhActivity.languageIndex(this)],
            view -> HaafidhActivity.chooseLanguage(this)));
        LinearLayout parcours = subScreen(root, R.string.nav_plan, R.string.settings_plan_intro);
        LinearLayout corpus = subScreen(root, R.string.settings_corpus, R.string.settings_corpus_intro);
        LinearLayout revision = subScreen(root, R.string.settings_review, R.string.settings_review_intro);
        LinearLayout audioDisplay = subScreen(root, R.string.settings_display, R.string.display_audio_and_profile);
        LinearLayout backup = subScreen(root, R.string.settings_backup, R.string.settings_backup_intro);
        LinearLayout advanced = subScreen(root, R.string.settings_advanced, R.string.settings_advanced_intro);
        LinearLayout about = subScreen(null, R.string.settings_about, 0);

        protocol=Ui.text(this,weeklyCadenceSummary(),16f,false);
        protocol.setTextColor(Ui.MUTED);protocol.setPadding(Ui.dp(this,4),Ui.dp(this,4),Ui.dp(this,4),Ui.dp(this,4));parcours.addView(protocol);
        LinearLayout roadmapModeRow=Ui.row(this);roadmapModeRow.setPadding(Ui.dp(this,2),Ui.dp(this,3),Ui.dp(this,2),Ui.dp(this,3));roadmapModeRow.setMinimumHeight(Ui.dp(this,48));
        TextView roadmapModeLabel=Ui.text(this,getString(R.string.settings_roadmap_label),16f,false);Ui.weight(roadmapModeLabel,1);roadmapModeRow.addView(roadmapModeLabel);
        Switch roadmapModeSwitch=new Switch(this);roadmapModeSwitch.setChecked(prefs.roadmapMode()==HifzPrefs.RoadmapMode.AUTO);roadmapModeSwitch.setContentDescription(getString(R.string.settings_roadmap_access));
        roadmapModeRow.addView(roadmapModeSwitch);
        if (!prefs.universalProfile()) {
            advanced.addView(roadmapModeRow);advanced.addView(Ui.divider(this));
        }
        weeklyProgramSetting=Ui.settingRow(this,getString(R.string.calendar_program),
            weeklyProgramSummary(),v->chooseWeeklyProgram());
        if (!prefs.universalProfile()) {
            advanced.addView(weeklyProgramSetting);
            advanced.addView(Ui.divider(this));
        }
        // Informational only: the real An-Nas latch determines the regime.
        // Never offer a false calendar switch that cannot alter that latch.
        TextView itqanRegimeInfo=Ui.text(this,
            getString(R.string.calendar_itqan_historical),16f,false);
        if (prefs.universalProfile()) {
            addUniversalDisciplineSwitch(parcours, R.string.setup_deep, true);
            addUniversalDisciplineSwitch(parcours, R.string.setup_maintenance, false);
        } else {
            advanced.addView(itqanRegimeInfo);
        }
        parcours.addView(Ui.divider(this));
        LinearLayout jokerRow=Ui.settingRow(this,getString(R.string.joker_title),jokerSummary(),
            v->showJokerSettings((LinearLayout)v));
        parcours.addView(jokerRow);
        parcours.addView(Ui.divider(this));
        learningDaysSetting=Ui.settingRow(this,
            prefs.universalProfile() ? getString(R.string.setup_learning_days) : getString(R.string.settings_learning_week),
            learningDaysSummary(),v->chooseLearningDaysPerWeek());
        learningDaysSetting.setEnabled(prefs.universalProfile()
            || prefs.roadmapMode()==HifzPrefs.RoadmapMode.MANUAL
                && prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.MANUAL_SEVEN);
        roadmapModeSwitch.setOnCheckedChangeListener((button,checked)->{
            prefs.setRoadmapMode(checked?HifzPrefs.RoadmapMode.AUTO:HifzPrefs.RoadmapMode.MANUAL);
            learningDaysSetting.setEnabled(prefs.universalProfile()
                || !checked && prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.MANUAL_SEVEN);
            refreshWeeklyCadence();
        });
        LinearLayout cadenceSettings = prefs.universalProfile() ? parcours : advanced;
        cadenceSettings.addView(learningDaysSetting);cadenceSettings.addView(Ui.divider(this));
        morningTimeSetting=Ui.settingRow(this,getString(R.string.calendar_time_morning),
            suggestedTimeLabel(true),v->chooseSuggestedTime(true));
        parcours.addView(morningTimeSetting);parcours.addView(Ui.divider(this));
        eveningTimeSetting=Ui.settingRow(this,getString(R.string.calendar_time_evening),
            suggestedTimeLabel(false),v->chooseSuggestedTime(false));
        parcours.addView(eveningTimeSetting);parcours.addView(Ui.divider(this));
        TextView noLock=Ui.text(this,getString(R.string.calendar_time_hint),16f,false);
        parcours.addView(noLock);


        corpus.addView(Ui.settingRow(this, getString(R.string.setup_declared_ranges),
                getString(R.string.settings_declared_help), view -> editUniversalRanges(
                    R.string.setup_declared_ranges, prefs.itqanRanges(),
                    ranges -> prefs.setV6AcquiredRanges(ranges, geometry), this::refreshAll)));
        if (prefs.universalProfile()) {
            corpus.addView(Ui.settingRow(this, getString(R.string.settings_maintenance_juz),
                maintenanceSelectionSummary(), view -> chooseMaintenanceJuz((LinearLayout) view)));
        }

        section(corpus,getString(R.string.settings_confirmed));
        acquiredRangesBox=Ui.column(this); // read-only; do not edit physical credits
        TextView acquiredNote=Ui.menuSubline(this,
            getString(R.string.settings_confirmed_note));
        acquiredNote.setPadding(Ui.dp(this,4),Ui.dp(this,5),Ui.dp(this,4),Ui.dp(this,8));
        corpus.addView(acquiredNote);
        acquiredStatus=Ui.bookText(this,"",16f,true);
        acquiredStatus.setPadding(Ui.dp(this,4),Ui.dp(this,7),Ui.dp(this,4),Ui.dp(this,11));
        corpus.addView(acquiredStatus);

        section(corpus,getString(R.string.settings_stabilize_ranges));
        stabilizationRangesBox=Ui.column(this);stabilizationRangesBox.setPadding(0,0,0,0);corpus.addView(stabilizationRangesBox);
        corpus.addView(Ui.divider(this));
        corpus.addView(Ui.settingRow(this,getString(R.string.settings_add_range),getString(R.string.settings_new_range),v->chooseStabilizationRange(null,-1)));

        if (!prefs.universalProfile()) section(corpus,getString(R.string.setup_learning_ranges));
        sabqiStartRow=Ui.settingRow(this,getString(R.string.settings_learning_start),prefs.sabqiStart().toString(),v->chooseVerse(getString(R.string.settings_learning_start_picker),prefs.sabqiStart(),verse->setSabqiBound(true,verse)));
        corpus.addView(sabqiStartRow);
        sabqiEndRow=Ui.settingRow(this,getString(R.string.settings_learning_end),prefs.sabqiEnd().toString(),v->chooseVerse(getString(R.string.settings_learning_end_picker),prefs.sabqiEnd(),verse->setSabqiBound(false,verse)));
        corpus.addView(sabqiEndRow);
        if (prefs.universalProfile()) {
            sabqiStartRow.setVisibility(View.GONE);
            sabqiEndRow.setVisibility(View.GONE);
            weeklyProgramSetting.setVisibility(View.GONE);
            corpus.addView(Ui.settingRow(this, getString(R.string.setup_learning_ranges), "",
                view -> editUniversalLearning()));
            LinearLayout learningVolume = Ui.settingRow(this,getString(R.string.setup_learning_volume),
                learningVolumeLabel(prefs.learningLinesPerSession()), view -> chooseLearningVolume((LinearLayout)view));
            parcours.addView(learningVolume);
            parcours.addView(Ui.settingRow(this, getString(R.string.settings_sabqi_repetitions),
                getString(R.string.settings_sabqi_repetitions_value, prefs.configuredSabqiReps()),
                view -> chooseSabqiRepetitions((LinearLayout)view)));
            roadmapModeRow.setVisibility(View.GONE);
        }
        sabqiStatus=Ui.text(this,"",16f,false);sabqiStatus.setTextColor(Ui.MUTED);sabqiStatus.setPadding(Ui.dp(this,4),0,0,Ui.dp(this,4));corpus.addView(sabqiStatus);

        section(advanced,getString(R.string.settings_rotation));
        itqanStatus=Ui.text(this,"",16f,false);itqanStatus.setTextColor(Ui.MUTED);itqanStatus.setPadding(Ui.dp(this,4),Ui.dp(this,4),0,Ui.dp(this,2));advanced.addView(itqanStatus);
        rotationSetting=Ui.settingRow(this,getString(R.string.settings_rotation_start),prefs.itqanRotationStart().toString(),
            v->chooseVerse(getString(R.string.settings_rotation_picker),prefs.itqanRotationStart(),this::setRotationStart));
        advanced.addView(rotationSetting);
        advanced.addView(Ui.divider(this));
        hardAnchoringSetting=Ui.settingRow(this,getString(R.string.settings_difficult_surahs),getString(R.string.settings_surah_zero),v->showHardAnchoringSelector());
        advanced.addView(hardAnchoringSetting);

        section(advanced,getString(R.string.settings_effective_corpus));
        effectiveCorpusStatus=Ui.text(this,"",16f,false);
        effectiveCorpusStatus.setTextColor(Ui.MUTED);
        effectiveCorpusStatus.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,2));
        advanced.addView(effectiveCorpusStatus);

        murajaahStatus=Ui.text(this,"",16f,false);murajaahStatus.setPadding(Ui.dp(this,4),Ui.dp(this,4),0,Ui.dp(this,4));revision.addView(murajaahStatus);
        revision.addView(Ui.settingRow(this, getString(R.string.settings_review_budget),
            getString(R.string.settings_review_budget_help), view -> chooseReviewBudget()));
        revision.addView(Ui.divider(this));
        revision.addView(Ui.settingRow(this,getString(R.string.settings_active_target),getString(R.string.settings_active_target_value),null));
        revision.addView(Ui.divider(this));
        revision.addView(Ui.settingRow(this,getString(R.string.settings_consolidation_speed),speedStore.consolidationSummary(),null));

        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            revision.addView(Ui.divider(this));
            revision.addView(Ui.settingRow(this,getString(R.string.voice_v4_tolerance),
                getString(CarryoverTolerance.read(this).label),view->new AlertDialog.Builder(this)
                    .setTitle(R.string.voice_v4_tolerance)
                    .setSingleChoiceItems(CarryoverTolerance.labels(this),CarryoverTolerance.read(this).ordinal(),
                        (dialog,which)->{
                            CarryoverTolerance level=CarryoverTolerance.values()[which];
                            level.save(this);
                            Ui.settingValue((LinearLayout)view).setText(level.label);
                            dialog.dismiss();
                        }).setNegativeButton(android.R.string.cancel,null).show()));
            revision.addView(Ui.divider(this));
            revision.addView(Ui.settingRow(this,getString(R.string.voice_correction_level),
                getString(VoiceCorrectionLevel.read(this)==VoiceCorrectionLevel.FULL
                    ?R.string.voice_correction_full:R.string.voice_correction_essential),
                view->new AlertDialog.Builder(this).setTitle(R.string.voice_correction_level)
                    .setSingleChoiceItems(new CharSequence[]{getText(R.string.voice_correction_essential),
                        getText(R.string.voice_correction_full)},VoiceCorrectionLevel.read(this)==VoiceCorrectionLevel.FULL?1:0,
                        (dialog,which)->{
                            VoiceCorrectionLevel level=which==0?VoiceCorrectionLevel.ESSENTIAL:VoiceCorrectionLevel.FULL;
                            if(level.save(this))Ui.settingValue((LinearLayout)view).setText(level.label);
                            dialog.dismiss();
                        }).setNegativeButton(android.R.string.cancel,null).show()));
        }
        if(BuildConfig.AL_HEEKMA_ENABLED){
            revision.addView(Ui.divider(this));
            revision.addView(Ui.settingRow(this,getString(R.string.voice_correction_level),
                getString(R.string.voice_profile_count,Integer.bitCount(VoiceFaultProfile.read(this))),view->{
                    VoiceFaultProfile.Family[] families=VoiceFaultProfile.Family.values();
                    CharSequence[] labels=new CharSequence[families.length];
                    boolean[] checked=new boolean[families.length];
                    int[] mask={VoiceFaultProfile.read(this)};
                    for(int i=0;i<families.length;i++){labels[i]=getText(families[i].label);checked[i]=(mask[0]&families[i].bit)!=0;}
                    new AlertDialog.Builder(this).setTitle(R.string.voice_correction_level)
                        .setMultiChoiceItems(labels,checked,(dialog,i,on)->{
                            if(on)mask[0]|=families[i].bit;else mask[0]&=~families[i].bit;
                        }).setPositiveButton(android.R.string.ok,(dialog,which)->{
                            if(VoiceFaultProfile.save(this,mask[0]))Ui.settingValue((LinearLayout)view)
                                .setText(getString(R.string.voice_profile_count,Integer.bitCount(mask[0])));
                        }).setNegativeButton(android.R.string.cancel,null).show();
                }));
            revision.addView(Ui.divider(this));
            revision.addView(Ui.settingRow(this,getString(R.string.voice_retry_severity),
                getString(VoiceRetrySettings.read(this).label),view->new AlertDialog.Builder(this)
                    .setTitle(R.string.voice_retry_severity)
                    .setSingleChoiceItems(VoiceRetrySettings.labels(this),VoiceRetrySettings.read(this).ordinal(),
                        (dialog,choice)->{
                            VoiceRetrySettings level=VoiceRetrySettings.values()[choice];
                            level.save(this);
                            Ui.settingValue((LinearLayout)view).setText(level.label);
                            dialog.dismiss();
                        })
                    .setNegativeButton(android.R.string.cancel,null).show()));
        }

        audioSetting=Ui.settingRow(this,"Al-Husary Muʿallim",getString(R.string.settings_choose_audio),v->selectAudioZip());
        audioStatus=Ui.settingValue(audioSetting);audioDisplay.addView(audioSetting);audioDisplay.addView(Ui.divider(this));
        LinearLayout profileRow = Ui.settingRow(this, getString(R.string.display_profile),
            HaafidhActivity.displayProfileSummary(this), view -> chooseDisplayProfile(profile ->
                Ui.settingValue((LinearLayout) view).setText(HaafidhActivity.displayProfileSummary(this))));
        TextView profileSummary = Ui.settingValue(profileRow);
        profileSummary.setMaxLines(Integer.MAX_VALUE);
        profileSummary.setEllipsize(null);
        audioDisplay.addView(profileRow);

        backup.addView(Ui.settingRow(this,getString(R.string.backup_export),getString(R.string.backup_export_location),v->exportBackup()));backup.addView(Ui.divider(this));
        backup.addView(Ui.settingRow(this,getString(R.string.backup_import),getString(R.string.backup_import_location),v->confirmImportBackup()));backup.addView(Ui.divider(this));
        LinearLayout backupNoteRow=Ui.row(this);backupNoteRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView backupNote=Ui.text(this,getString(R.string.backup_device_only),16f,false);
        backupNote.setTextColor(Ui.MUTED);backupNote.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),0);Ui.weight(backupNote,1);backupNoteRow.addView(backupNote);
        backupNoteRow.addView(Ui.iconButton(this,R.drawable.ic_ui_info,getString(R.string.backup_reference),v->new AlertDialog.Builder(this)
            .setTitle(R.string.backup_title)
            .setMessage(R.string.backup_about)
            .setPositiveButton("OK",null).show()));
        backup.addView(backupNoteRow);

        // Keep episodic, manually scoped memorisation available without adding a
        // competing Home tile or touching saved FreeMem state and Hifz engines.
        advanced.addView(Ui.settingRow(this,getString(R.string.free_mem_entry),
            getString(R.string.free_mem_entry_hint),
            v->startActivity(new Intent(this,FreeMemActivity.class))));
        advanced.addView(Ui.divider(this));
        advanced.addView(Ui.settingRow(this,getString(R.string.settings_diagnostic),getString(R.string.settings_diagnostic_hint),v->showDiagnostic()));advanced.addView(Ui.divider(this));
        parents.put(about,advanced);
        advanced.addView(Ui.settingRow(this,getString(R.string.settings_about),"",v->showScreen(about)));advanced.addView(Ui.divider(this));
        advanced.addView(Ui.settingRow(this,getString(R.string.settings_reset_action),getString(R.string.settings_reset_hint),v->confirmReset()));

        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            about.addView(Ui.settingRow(this,getString(R.string.voice_quranhive_source),"",v->showAudioCredits()));
            about.addView(Ui.divider(this));
        }

        // Read-only technical definitions: no new mode, scheduler, Hifz event or credit.
        section(about,getString(R.string.settings_glossary));
        addGlossaryTerm(about,getString(R.string.settings_glossary_sabaq),
            getString(R.string.settings_glossary_sabaq_desc));
        addGlossaryTerm(about,getString(R.string.settings_glossary_sabqi),
            getString(R.string.settings_glossary_sabqi_desc));
        addGlossaryTerm(about,getString(R.string.settings_glossary_itqan),
            getString(R.string.settings_glossary_itqan_desc));
        addGlossaryTerm(about,getString(R.string.settings_glossary_murajaah),
            getString(R.string.settings_glossary_murajaah_desc));
        addGlossaryTerm(about,getString(R.string.settings_glossary_manzil),
            getString(R.string.settings_glossary_manzil_desc));
        TextView glossaryNote=Ui.text(this,
            getString(R.string.settings_glossary_note),15f,false);
        glossaryNote.setTextColor(Ui.MUTED);
        glossaryNote.setPadding(Ui.dp(this,4),Ui.dp(this,8),Ui.dp(this,4),Ui.dp(this,12));
        about.addView(glossaryNote);

        TextView schema=Ui.bookText(this,getString(R.string.settings_progress_schema),16f,true);
        schema.setPadding(Ui.dp(this,4),Ui.dp(this,8),Ui.dp(this,4),Ui.dp(this,5));about.addView(schema);
        consolidationSchemaNote=Ui.text(this,"",16f,false);
        consolidationSchemaNote.setTextColor(Ui.MUTED);consolidationSchemaNote.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,3));about.addView(consolidationSchemaNote);
        renforcementSchemaNote=Ui.text(this,"",16f,false);
        renforcementSchemaNote.setTextColor(Ui.MUTED);renforcementSchemaNote.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,3));about.addView(renforcementSchemaNote);
        TextView carryoverSchemaNote=Ui.text(this,getString(R.string.settings_carryover_note),16f,false);
        carryoverSchemaNote.setTextColor(Ui.MUTED);carryoverSchemaNote.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,5));about.addView(carryoverSchemaNote);

        showScreen(root);
        refreshAll();
        if(savedInstanceState==null&&getIntent().getBooleanExtra(EXTRA_JOKER,false)){
            showScreen(parcours);
            jokerRow.post(()->showJokerSettings(jokerRow));
        }
    }

    private void showAudioCredits(){
        AlertDialog credits=new AlertDialog.Builder(this).setTitle(R.string.voice_quranhive_source)
            .setMessage(R.string.voice_quranhive_attribution).setPositiveButton(R.string.ui_close,null).show();
        TextView detail=credits.findViewById(android.R.id.message);
        if(detail!=null)android.text.util.Linkify.addLinks(detail,
            android.text.util.Linkify.WEB_URLS|android.text.util.Linkify.EMAIL_ADDRESSES);
    }

    /** Surface-only pedagogical term; never interacts with the Hifz engine. */
    private void addGlossaryTerm(LinearLayout page,String label,String definition) {
        TextView heading=Ui.bookText(this,label,16f,true);
        heading.setPadding(Ui.dp(this,4),Ui.dp(this,9),Ui.dp(this,4),0);
        page.addView(heading);
        TextView explanation=Ui.text(this,definition,16f,false);
        explanation.setTextColor(Ui.MUTED);
        explanation.setPadding(Ui.dp(this,4),Ui.dp(this,2),Ui.dp(this,4),Ui.dp(this,5));
        page.addView(explanation);
    }

    private final java.util.Map<LinearLayout,ScrollView> screens=new java.util.HashMap<>();
    private final java.util.Map<LinearLayout,LinearLayout> parents=new java.util.HashMap<>();
    private LinearLayout rootScreen,currentScreen;

    /** One short page with a back header; a non-null parent also gets a "title ›" line on it. */
    private LinearLayout subScreen(LinearLayout parent,int titleId,int summaryId){
        String title = getString(titleId);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(Ui.PAPER);
        LinearLayout page=Ui.column(this);scroll.addView(page);
        LinearLayout top=Ui.row(this);top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.iconButton(this,R.drawable.ic_ui_back,getString(R.string.settings_back),v->goBack()));
        TextView heading=Ui.bookText(this,title,18,true);
        if(getResources().getConfiguration().smallestScreenWidthDp>=600)heading.setTextSize(22f);
        Ui.weight(heading,1);heading.setGravity(Gravity.CENTER);top.addView(heading);
        top.addView(new View(this),new LinearLayout.LayoutParams(Ui.dp(this,48),Ui.dp(this,48)));
        page.addView(top);page.addView(Ui.divider(this));
        int inset=Ui.dp(this,12);
        page.setPadding(inset,0,inset,inset);
        // Keep system bars outside the stationary viewport while its child scrolls.
        scroll.setClipToPadding(true);
        Ui.respectSystemBars(this,scroll,0,0,0,0);
        screens.put(page,scroll);
        if(rootScreen==null)rootScreen=page;
        if(parent!=null){
            parents.put(page,parent);
            parent.addView(Ui.settingRow(this,title,getString(summaryId),v->showScreen(page)));parent.addView(Ui.divider(this));
        }else if(page!=rootScreen)parents.put(page,null);
        return page;
    }

    private void showScreen(LinearLayout page){
        currentScreen=page;
        setContentView(screens.get(page));
    }

    private void goBack(){
        if(currentScreen==null||currentScreen==rootScreen){finish();return;}
        LinearLayout parent=parents.get(currentScreen);
        showScreen(parent!=null?parent:rootScreen);
    }

    private boolean onInAppBack() {
        goBack();
        return true;
    }

    private void section(LinearLayout root,String title){
        TextView view=Ui.bookText(this,title,18,true);
        if(getResources().getConfiguration().smallestScreenWidthDp>=600)view.setTextSize(21f);
        view.setPadding(0,Ui.dp(this,12),0,Ui.dp(this,3));root.addView(view);
    }

    private void refreshAll(){
        refreshWeeklyCadence();
        if(acquiredStatus!=null) {
            int count=prefs.acquiredLineCountV6();
            acquiredStatus.setText(count==0?getString(R.string.settings_acquired_empty):
                getString(R.string.settings_acquired_count,count));
        }
        refreshRangeLists();refreshSabqi();refreshItqan();refreshHardAnchoring();refreshEffectiveItqanCorpus();refreshMurajaah();refreshAudio();
    }

    /** P4: the Roadmap's own automatic ratio for today, when active, otherwise the user's manual
     *  learningDaysPerWeek setting — see HifzPrefs.currentRoadmapDecision for exactly when the
     *  automatic ratio applies (Phase.CURRENT only, for now). */
    private int effectiveLearningDaysPerWeek(){
        RoadmapPolicy.Decision decision = geometry != null ? prefs.currentRoadmapDecision(geometry) : null;
        return decision != null ? decision.learningDays : prefs.learningDaysPerWeek();
    }

    /** Weekday abbreviations (Mon..Sat) currently assigned to the given cadence action, e.g. "Lun/Mer/Ven". */
    private String jokerSummary() {
        JokerCalendar calendar=prefs.jokerCalendar();
        LocalDate today=HifzClock.today();
        int year=JokerCalendar.isoYear(today);
        return getString(R.string.joker_available,calendar.remaining(year),calendar.quota())
            +(calendar.isJoker(today)?" · "+getString(R.string.joker_active):"");
    }

    private void showJokerSettings(LinearLayout row) {
        LocalDate today=HifzClock.today();
        JokerCalendar calendar=prefs.jokerCalendar();
        java.util.ArrayList<String> choices=new java.util.ArrayList<>();
        choices.add(getString(R.string.joker_activate));
        choices.add(getString(R.string.joker_schedule));
        choices.add(getString(R.string.joker_quota));
        java.util.ArrayList<LocalDate> future=new java.util.ArrayList<>();
        java.time.format.DateTimeFormatter date=java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
        for(LocalDate week:calendar.reservations().keySet())
            if(week.isAfter(JokerCalendar.monday(today))){
                future.add(week);
                choices.add(getString(R.string.joker_cancel_week,calendar.reservations().get(week).format(date)));
            }
        new AlertDialog.Builder(this).setTitle(getString(R.string.joker_title)+" · "+jokerSummary())
            .setItems(choices.toArray(new String[0]),(dialog,index)->{
                if(index==0){
                    chooseJokerStart(row,today);
                }else if(index==1){
                    LocalDate earliest=JokerCalendar.monday(today).plusWeeks(1);
                    android.app.DatePickerDialog picker=new android.app.DatePickerDialog(this,(view,y,m,day)->{
                        LocalDate start=LocalDate.of(y,m+1,day);
                        if (start.getDayOfWeek()==java.time.DayOfWeek.SUNDAY) {
                            Toast.makeText(this,R.string.joker_sunday_normal,Toast.LENGTH_SHORT).show();
                            return;
                        }
                        LocalDate end=JokerCalendar.endForNewStart(start);
                        LocalDate duplicate=calendar.reservations().get(JokerCalendar.monday(start));
                        if (duplicate!=null) {
                            // A saved reservation (including legacy six-day records) is never rebooked.
                            LocalDate savedEnd=calendar.endForWeek(JokerCalendar.monday(duplicate));
                            new AlertDialog.Builder(this).setTitle(R.string.joker_title)
                                .setMessage(getString(R.string.joker_actual_range,duplicate.format(date),savedEnd.format(date))
                                    +"\n"+getString(R.string.joker_resume_date,savedEnd.plusDays(1).format(date)))
                                .setPositiveButton(R.string.ui_close,null).show();
                            return;
                        }
                        new AlertDialog.Builder(this).setTitle(R.string.joker_schedule)
                            .setMessage(getString(R.string.joker_actual_range,start.format(date),end.format(date))
                                +"\n"+getString(R.string.joker_resume_date,end.plusDays(1).format(date))
                                +"\n\n"+getString(R.string.joker_suspended))
                            .setPositiveButton(R.string.joker_confirm,(d,w)->applyJokerChange(row,()->prefs.reserveJoker(start)))
                            .setNegativeButton(R.string.voice_cancel,null).show();
                    },earliest.getYear(),earliest.getMonthValue()-1,earliest.getDayOfMonth());
                    picker.getDatePicker().setMinDate(earliest.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
                    picker.show();
                }else if(index==2){
                    android.widget.NumberPicker picker=new android.widget.NumberPicker(this);
                    picker.setMinValue(0);picker.setMaxValue(53);picker.setValue(calendar.quota());
                    new AlertDialog.Builder(this).setTitle(R.string.joker_quota).setView(picker)
                        .setPositiveButton(R.string.joker_confirm,(d,w)->applyJokerChange(row,()->prefs.setJokerQuota(picker.getValue())))
                        .setNegativeButton(R.string.voice_cancel,null).show();
                }else{
                    LocalDate week=future.get(index-3);
                    LocalDate start=calendar.reservations().get(week), end=calendar.endForWeek(week);
                    new AlertDialog.Builder(this).setTitle(getString(R.string.joker_cancel_week,start.format(date)))
                        .setMessage(getString(R.string.joker_actual_range,start.format(date),end.format(date)))
                        .setPositiveButton(R.string.joker_confirm,(d,w)->applyJokerChange(row,()->prefs.cancelJoker(week)))
                        .setNegativeButton(R.string.voice_cancel,null).show();
                }
            }).setNegativeButton(R.string.ui_close,null).show();
    }

    private void chooseJokerStart(LinearLayout row,LocalDate today){
        LocalDate monday=JokerCalendar.monday(today), saturday=monday.plusDays(5);
        java.time.format.DateTimeFormatter date=java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
        JokerCalendar calendar=prefs.jokerCalendar();
        LocalDate existing=calendar.activeStart(today);
        if(existing==null)existing=calendar.reservations().get(monday);
        if(existing!=null){
            LocalDate end=calendar.endForWeek(JokerCalendar.monday(existing));
            new AlertDialog.Builder(this).setTitle(R.string.joker_title)
                .setMessage(getString(R.string.joker_actual_range,existing.format(date),end.format(date))
                    +"\n"+getString(R.string.joker_resume_date,end.plusDays(1).format(date)))
                .setPositiveButton(R.string.ui_close,null).show();
            return;
        }
        if(today.isAfter(saturday)){
            new AlertDialog.Builder(this).setTitle(R.string.joker_title)
                .setMessage(R.string.joker_sunday_normal)
                .setPositiveButton(R.string.ui_close,null).show();
            return;
        }
        java.util.ArrayList<LocalDate> starts=new java.util.ArrayList<>();
        java.util.ArrayList<String> labels=new java.util.ArrayList<>();
        for(LocalDate day=today;!day.isAfter(saturday);day=day.plusDays(1)){
            starts.add(day);
            labels.add(day.equals(monday) ? getString(R.string.joker_full_week)
                : getString(R.string.joker_from_date,day.format(date)));
        }
        new AlertDialog.Builder(this).setTitle(R.string.joker_activate)
            .setItems(labels.toArray(new String[0]),(dialog,index)->{
                LocalDate start=starts.get(index);
                LocalDate end=JokerCalendar.endForNewStart(start);
                new AlertDialog.Builder(this).setTitle(R.string.joker_activate)
                    .setMessage(getString(R.string.joker_actual_range,start.format(date),end.format(date))
                        +"\n"+getString(R.string.joker_resume_date,end.plusDays(1).format(date))
                        +"\n\n"+getString(R.string.joker_suspended))
                    .setPositiveButton(R.string.joker_confirm,(d,w)->applyJokerChange(row,()->prefs.reserveRemainingJoker(start)))
                    .setNegativeButton(R.string.voice_cancel,null).show();
            }).setNegativeButton(R.string.voice_cancel,null).show();
    }

    private void applyJokerChange(LinearLayout row,java.util.function.BooleanSupplier change){
        try{
            if(!change.getAsBoolean())throw new IllegalStateException("Joker save failed");
            Ui.settingValue(row).setText(jokerSummary());
        }catch(RuntimeException problem){
            new AlertDialog.Builder(this).setTitle(R.string.joker_title).setMessage(R.string.joker_change_error)
                .setPositiveButton(R.string.ui_close,null).show();
        }
    }

    private String daysFor(CadenceAction action){
        if (prefs.universalProfile()) {
            LocalDate monday = HifzClock.today().with(DayOfWeek.MONDAY);
            return String.join(" / ", universalWeekdays(monday, action));
        }
        int days=effectiveLearningDaysPerWeek();
        StringBuilder out=new StringBuilder();
        for(int i=0;i<WEEKDAYS.length;i++){
            if(WEEKDAYS[i]==DayOfWeek.SUNDAY
                    && prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.CLASSIC)continue;
            if(WeeklyProgramPolicy.actionFor(WEEKDAYS[i],prefs.weeklyProgramMode(),days)!=action)continue;
            if(out.length()>0)out.append("/");
            out.append(CalendarText.weekday(this,WEEKDAYS[i],true));
        }
        return out.toString();
    }

    /**
     * "Lun/Mer/Ven · Apprentissage · Mar/Jeu/Sam · Stabilisation · Dim · Révision", built from the
     * current split. At the 0/6 extremes one family has no day at all that week — its clause is
     * dropped entirely rather than showing an empty day list before "· Apprentissage/Stabilisation".
     */
    private String weeklyCadenceSummary(){
        if (prefs.universalProfile()) {
            String learning = daysFor(CadenceAction.LEARNING);
            String stabilization = daysFor(CadenceAction.STABILIZATION);
            return getString(R.string.setup_week_in_progress,
                learning.isEmpty() ? getString(R.string.setup_none) : learning,
                stabilization.isEmpty() ? getString(R.string.setup_none) : stabilization);
        }
        String learningDays=daysFor(CadenceAction.LEARNING),stabilizationDays=daysFor(CadenceAction.STABILIZATION);
        List<String> parts=new ArrayList<>();
        if(!learningDays.isEmpty())parts.add(getString(R.string.cadence_learning_clause,learningDays));
        if(!stabilizationDays.isEmpty())parts.add(getString(R.string.cadence_stabilization_clause,stabilizationDays));
        int finals=prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.CLASSIC
            ? R.string.cadence_finals_legacy : R.string.cadence_finals;
        parts.add(getString(finals,CalendarText.weekday(this,DayOfWeek.SUNDAY,true)));
        return String.join("   ·   ",parts);
    }

    private String learningDaysSummary(){
        if (prefs.universalProfile()) {
            LocalDate monday = prefs.nextLearningWeek();
            List<String> days = universalWeekdays(monday, CadenceAction.LEARNING);
            String start = CalendarText.date(this,monday);
            return getString(R.string.setup_learning_days_from,
                days.isEmpty() ? getString(R.string.setup_none) : String.join(" / ", days), start);
        }
        int days=effectiveLearningDaysPerWeek();
        String base=prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.RECOMMENDED
            ? getString(R.string.cadence_split,3,3)
            : getString(R.string.cadence_split_finals,days,6-days);
        return base;
    }

    private void refreshWeeklyCadence(){
        protocol.setText(weeklyCadenceSummary());
        TextView modeValue=Ui.settingValue(weeklyProgramSetting);
        if(modeValue!=null)modeValue.setText(weeklyProgramSummary());
        TextView morningValue=Ui.settingValue(morningTimeSetting);
        if(morningValue!=null)morningValue.setText(suggestedTimeLabel(true));
        TextView eveningValue=Ui.settingValue(eveningTimeSetting);
        if(eveningValue!=null)eveningValue.setText(suggestedTimeLabel(false));
        TextView value=Ui.settingValue(learningDaysSetting);
        if(value!=null)value.setText(learningDaysSummary());
        String stabilizationDays=daysFor(CadenceAction.STABILIZATION),learningDays=daysFor(CadenceAction.LEARNING);
        boolean historicalProfile=!prefs.universalProfile();
        consolidationSchemaNote.setVisibility(historicalProfile ? View.VISIBLE : View.GONE);
        renforcementSchemaNote.setVisibility(historicalProfile ? View.VISIBLE : View.GONE);
        if(historicalProfile){
            consolidationSchemaNote.setText(getString(R.string.cadence_consolidation_evening,stabilizationDays));
            renforcementSchemaNote.setText(getString(R.string.cadence_legacy_protocol,learningDays,stabilizationDays));
        }
    }

    private String suggestedTimeLabel(boolean morning) {
        String time=morning?prefs.suggestedMorningTime():prefs.suggestedEveningTime();
        String[] parts=time.split(":");
        int end=(Integer.parseInt(parts[0])+1)%24;
        return time+" – "+String.format(java.util.Locale.ROOT,"%02d:%s",end,parts[1])
            +(morning?" "+getString(R.string.calendar_sunday_extended):"");
    }

    private void chooseSuggestedTime(boolean morning) {
        String original=morning?prefs.suggestedMorningTime():prefs.suggestedEveningTime();
        int hour=Integer.parseInt(original.substring(0,2));
        int minute=Integer.parseInt(original.substring(3,5));
        new android.app.TimePickerDialog(this,(view,h,m)->{
            String selected=String.format(java.util.Locale.ROOT,"%02d:%02d",h,m);
            boolean saved=morning?prefs.setSuggestedMorningTime(selected)
                :prefs.setSuggestedEveningTime(selected);
            if(!saved){Ui.showFatal(this,getString(R.string.setup_save_error));return;}
            refreshWeeklyCadence();
        },hour,minute,true).show();
    }

    private String weeklyProgramSummary() {
        return prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.RECOMMENDED
            ? getString(R.string.calendar_program_default)
            : prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.MANUAL_SEVEN
                ? getString(R.string.calendar_program_manual,effectiveLearningDaysPerWeek())
                : getString(R.string.calendar_program_legacy);
    }

    private void chooseWeeklyProgram() {
        HifzPrefs.WeeklyProgram previous=prefs.weeklyProgramMode();
        HifzPrefs.WeeklyProgram[] modes={HifzPrefs.WeeklyProgram.RECOMMENDED,
            HifzPrefs.WeeklyProgram.MANUAL_SEVEN};
        String[] titles={getString(R.string.calendar_program_default),getString(R.string.calendar_choose_manual)};
        int[] choice={previous==HifzPrefs.WeeklyProgram.MANUAL_SEVEN?1:0};
        new AlertDialog.Builder(this).setTitle(R.string.calendar_program)
            .setSingleChoiceItems(titles,choice[0],(dialog,index)->choice[0]=index)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(R.string.setup_save,(dialog,index)->{
                if(!prefs.setWeeklyProgramMode(modes[choice[0]])){
                    Ui.showFatal(this,getString(R.string.setup_save_error));
                    return;
                }
                learningDaysSetting.setEnabled(prefs.universalProfile()
                    || modes[choice[0]]==HifzPrefs.WeeklyProgram.MANUAL_SEVEN
                        && prefs.roadmapMode()==HifzPrefs.RoadmapMode.MANUAL);
                refreshWeeklyCadence();
            }).show();
    }

    private List<String> universalWeekdays(LocalDate monday, CadenceAction action) {
        List<String> days = new ArrayList<>();
        String[] labels = getResources().getStringArray(R.array.setup_weekdays);
        for (int i = 0; i < labels.length; i++) {
            if (WeeklyProgramPolicy.actionFor(prefs, monday.plusDays(i), prefs.defaultLearningDaysPerWeek()) == action)
                days.add(labels[i]);
        }
        return days;
    }

    private String maintenanceSelectionSummary() {
        int selection = prefs.juzMaintenance().selection();
        return selection == 0 ? getString(R.string.settings_maintenance_all)
            : getString(R.string.settings_maintenance_count, Integer.bitCount(selection));
    }

    private void chooseMaintenanceJuz(LinearLayout row) {
        JuzMaintenanceStore store = prefs.juzMaintenance();
        com.quransafeguard.hifz.core.EligibleCorpus acquired =
            prefs.hasUniversalReviewMaterial() ? prefs.activeMurajaahCorpus() : null;
        List<Integer> candidates = new ArrayList<>();
        if (acquired != null) {
            for (int juz = 1; juz <= 30; juz++)
                if (JuzMaintenanceStore.plan(juz, geometry, acquired) != null) candidates.add(juz);
        }
        int current = store.selection();
        String[] labels = new String[candidates.size()];
        boolean[] selected = new boolean[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            int juz = candidates.get(i);
            labels[i] = getString(R.string.settings_maintenance_juz_number, juz);
            selected[i] = JuzMaintenanceStore.includesJuz(current, juz);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(R.string.settings_maintenance_juz)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.settings_maintenance_all, (dialog, which) -> {
                if (store.setSelection(0, geometry, acquired))
                    Ui.settingValue(row).setText(maintenanceSelectionSummary());
            });
        if (candidates.isEmpty()) {
            builder.setMessage(R.string.maintenance_no_material).show();
            return;
        }
        AlertDialog dialog = builder.setMultiChoiceItems(labels, selected, (view, i, checked) -> selected[i] = checked)
            .setPositiveButton(R.string.setup_save, null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            int mask = 0;
            for (int i = 0; i < selected.length; i++)
                if (selected[i]) mask |= 1 << (candidates.get(i) - 1);
            if (mask == 0 || !store.setSelection(mask, geometry, acquired)) {
                Toast.makeText(this, R.string.settings_maintenance_protected, Toast.LENGTH_LONG).show();
                return;
            }
            Ui.settingValue(row).setText(maintenanceSelectionSummary());
            dialog.dismiss();
        });
    }

    private void chooseUniversalLearningWeekdays() {
        String[] labels = getResources().getStringArray(R.array.setup_weekdays);
        LocalDate monday = prefs.nextLearningWeek();
        boolean[] selected = new boolean[labels.length];
        for (int i = 0; i < selected.length; i++)
            selected[i] = WeeklyProgramPolicy.actionFor(prefs, monday.plusDays(i), prefs.defaultLearningDaysPerWeek())
                == CadenceAction.LEARNING;

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(R.string.setup_learning_days)
            .setMultiChoiceItems(labels, selected, (view, i, checked) -> selected[i] = checked)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(R.string.setup_save,null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            int mask = 0;
            for (int i = 0; i < selected.length; i++) if (selected[i]) mask |= 1 << i;
            int reserved = (prefs.universalDeepEnabled() ? 1 : 0) + (prefs.universalMaintenanceEnabled() ? 1 : 0);
            if (Integer.bitCount(mask) > labels.length - reserved) {
                Toast.makeText(this,R.string.setup_learning_days_capacity,Toast.LENGTH_LONG).show();
                return;
            }
            if (!prefs.setUniversalLearningWeekdays(mask)) {
                Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();
                return;
            }
            refreshWeeklyCadence();
            dialog.dismiss();
        });
    }

    private void chooseLearningDaysPerWeek(){
        if (prefs.universalProfile()) {
            chooseUniversalLearningWeekdays();
            return;
        }
        int min=HifzSchedule.MIN_LEARNING_DAYS_PER_WEEK,max=HifzSchedule.MAX_LEARNING_DAYS_PER_WEEK;
        int current=prefs.learningDaysPerWeek();
        String[] labels=new String[max-min+1];
        int checkedIndex=0;
        for(int i=0;i<labels.length;i++){
            int days=min+i;
            labels[i]=getString(R.string.cadence_split_finals,days,6-days);
            if(days==current)checkedIndex=i;
        }
        int[] selection={checkedIndex};
        new AlertDialog.Builder(this).setTitle(R.string.cadence_choose_title)
            .setSingleChoiceItems(labels,checkedIndex,(dialog,which)->selection[0]=which)
            .setNegativeButton(R.string.settings_cancel,null)
            .setPositiveButton(R.string.settings_save_action,(dialog,which)->{
                int days=min+selection[0];
                if(days==current){applyLearningDaysPerWeek(days);return;}
                if(HifzClock.today().getDayOfWeek()==DayOfWeek.SUNDAY){applyLearningDaysPerWeek(days);return;}
                warnBeforeMidWeekCadenceChange(days);
            }).show();
    }

    /**
     * The weekly cadence (and its boule de neige accumulator) resets every Monday, with Sunday as
     * the reserved boundary day — changing the split mid-week leaves days already passed classified
     * under the old split while the rest of this same week would follow the new one, so a day still
     * due can be reclassified differently once actually caught up. This can't corrupt anything, so
     * it's a warning the learner can override, not a hard block until Sunday.
     */
    private void warnBeforeMidWeekCadenceChange(int days){
        new AlertDialog.Builder(this).setTitle(R.string.cadence_midweek_title)
            .setMessage(R.string.cadence_midweek_message)
            .setNegativeButton(R.string.settings_cancel,null)
            .setPositiveButton(R.string.setup_next,(dialog,which)->applyLearningDaysPerWeek(days))
            .show();
    }

    private void applyLearningDaysPerWeek(int days){
        if(!prefs.setLearningDaysPerWeek(days)){Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();return;}
        refreshWeeklyCadence();
        Toast.makeText(this,getString(R.string.cadence_split_finals,days,6-days),Toast.LENGTH_LONG).show();
    }

    private void refreshSabqi(){
        if (prefs.universalProfile()) {
            sabqiStatus.setText(getString(R.string.settings_lines_remaining,prefs.sabqiLinesRemaining(geometry)));
            refreshEffectiveItqanCorpus();
            return;
        }
        int first=geometry.firstLineIndex(prefs.sabqiStart()),last=geometry.lastLineIndex(prefs.sabqiEnd());
        int total=last-first+1;
        boolean aligned=total>0&&(total%PreviewConfig.SABQI_LINES==0
            || SabqiRoute.ROUTE_END.equals(prefs.sabqiEnd()));
        sabqiStatus.setText(getString(R.string.settings_line_count,total)+(aligned?"":getString(R.string.settings_adjust_end)));
        TextView startValue=Ui.settingValue(sabqiStartRow),endValue=Ui.settingValue(sabqiEndRow);
        if(startValue!=null)startValue.setText(prefs.sabqiStart().toString());
        if(endValue!=null)endValue.setText(prefs.sabqiEnd().toString());
        refreshEffectiveItqanCorpus();
    }

    private void editUniversalLearning() {
        editUniversalRanges(R.string.setup_learning_ranges, prefs.configuredUniversalLearningRanges(),
            ranges -> prefs.updateUniversalLearning(ranges, geometry), this::refreshSabqi);
    }

    private void editUniversalRanges(int title, List<VerseRange> current,
            java.util.function.Predicate<List<VerseRange>> save, Runnable refresh) {
        // Edits stay in a private draft until the user explicitly saves. In particular,
        // removing a row here does not erase earned credit, a cursor or a live session.
        ArrayList<VerseRange> draft = new ArrayList<>(current);
        LinearLayout form = Ui.column(this);
        int gap = Ui.dp(this,16);
        form.setPadding(gap,0,gap,0);
        LinearLayout rows = Ui.column(this);
        form.addView(rows);
        Runnable redraw = () -> renderRangeDraft(rows, draft);
        redraw.run();
        form.addView(Ui.button(this,getString(R.string.setup_add_range), view ->
            QuranRangePicker.show(this, range -> { draft.add(range); redraw.run(); })));
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setNegativeButton(R.string.settings_cancel,null)
            .setNeutralButton(R.string.settings_advanced,null)
            .setPositiveButton(R.string.settings_save_action,null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view ->
            editUniversalRangesAdvanced(title, new ArrayList<>(draft), save, () -> {
                dialog.dismiss();
                refresh.run();
            }));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                if (!save.test(new ArrayList<>(draft))) {
                    Toast.makeText(this, title == R.string.setup_learning_ranges
                        ? R.string.setup_keep_finished_ranges : R.string.setup_save_error, Toast.LENGTH_LONG).show();
                    return;
                }
            } catch (IllegalArgumentException invalid) {
                Toast.makeText(this, R.string.setup_ranges_error, Toast.LENGTH_LONG).show();
                return;
            } catch (IllegalStateException protectedState) {
                Toast.makeText(this, R.string.settings_declared_protected, Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            refresh.run();
        });
    }

    private void renderRangeDraft(LinearLayout rows, ArrayList<VerseRange> draft) {
        rows.removeAllViews();
        if (draft.isEmpty()) {
            rows.addView(Ui.menuSubline(this,getString(R.string.setup_none)));
            return;
        }
        for (int i=0;i<draft.size();i++) {
            final int index=i;
            VerseRange range=draft.get(i);
            LinearLayout row=Ui.row(this);
            TextView label=Ui.menuSubline(this,QuranSurahNames.range(range.getStart(),range.getEndInclusive()));
            label.setMaxLines(Integer.MAX_VALUE);
            label.setEllipsize(null);
            Ui.weight(label,1);
            row.addView(label);
            row.addView(Ui.iconButton(this,R.drawable.ic_ui_edit,getString(R.string.settings_range_edit),view ->
                chooseVerse(getString(R.string.setup_range_first),range.getStart(),start ->
                    chooseVerse(getString(R.string.setup_range_last),range.getEndInclusive(),end -> {
                        if (GeometryRepository.ordinal(start)>GeometryRepository.ordinal(end)) {
                            Toast.makeText(this,R.string.setup_range_order_error,Toast.LENGTH_LONG).show();
                            return;
                        }
                        draft.set(index,new VerseRange(start,end));
                        renderRangeDraft(rows,draft);
                    }))));
            row.addView(Ui.iconButton(this,R.drawable.ic_ui_delete,
                getString(R.string.settings_range_delete),view -> {
                    draft.remove(index);
                    renderRangeDraft(rows,draft);
                }));
            rows.addView(row);
            rows.addView(Ui.divider(this));
        }
    }

    // Retain all existing expert reference formats and the original validation path.
    private void editUniversalRangesAdvanced(int title, List<VerseRange> current,
            java.util.function.Predicate<List<VerseRange>> save, Runnable refresh) {
        List<String> ranges = new ArrayList<>();
        for (VerseRange range : current)
            ranges.add(range.getStart()+"-"+range.getEndInclusive());
        android.widget.EditText input = new android.widget.EditText(this);
        input.setText(android.text.TextUtils.join(", ", ranges));
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout form = Ui.column(this);
        int gap = Ui.dp(this,16);
        form.setPadding(gap,0,gap,0);
        form.addView(input);
        form.addView(Ui.button(this,getString(R.string.setup_pick_range),
            view -> QuranRangePicker.show(this,range -> QuranRangePicker.appendTo(input,range))));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title)
            .setMessage(R.string.setup_ranges_help).setView(form)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(R.string.setup_save,null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                List<VerseRange> replacement = UniversalLearningRoute.parse(input.getText().toString(), geometry);
                if (!save.test(replacement)) {
                    Toast.makeText(this, title == R.string.setup_learning_ranges
                        ? R.string.setup_keep_finished_ranges : R.string.setup_save_error, Toast.LENGTH_LONG).show();
                    return;
                }
            } catch (IllegalArgumentException invalid) {
                Toast.makeText(this, R.string.setup_ranges_error, Toast.LENGTH_LONG).show();
                return;
            } catch (IllegalStateException protectedState) {
                Toast.makeText(this, R.string.settings_declared_protected, Toast.LENGTH_LONG).show();
                return;
            }
            dialog.dismiss();
            refresh.run();
        });
    }

    private String learningVolumeLabel(int lines) {
        return getResources().getQuantityString(R.plurals.learning_lines_per_session, lines, lines);
    }

    private void chooseLearningVolume(LinearLayout row) {
        String[] options = new String[PreviewConfig.SABQI_LINES];
        for (int i = 0; i < options.length; i++) options[i] = learningVolumeLabel(i+1);
        new AlertDialog.Builder(this).setTitle(R.string.setup_learning_volume)
            .setSingleChoiceItems(options,prefs.learningLinesPerSession()-1,(dialog,selected) -> {
                if (prefs.setUniversalLearningLines(selected+1))
                    Ui.settingValue(row).setText(learningVolumeLabel(prefs.learningLinesPerSession()));
                else Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();
                dialog.dismiss();
            }).setNegativeButton(R.string.ui_close,null).show();
    }

    private void chooseSabqiRepetitions(LinearLayout row) {
        String[] options = new String[8];
        for (int i = 0; i < options.length; i++)
            options[i] = getString(R.string.settings_sabqi_repetitions_value,10 + 5 * i);
        new AlertDialog.Builder(this).setTitle(R.string.settings_sabqi_repetitions)
            .setSingleChoiceItems(options,(prefs.configuredSabqiReps()-10)/5,(dialog,index) -> {
                if (!prefs.setConfiguredSabqiReps(10 + 5 * index)) {
                    Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();
                    return;
                }
                Ui.settingValue(row).setText(options[index]);
                dialog.dismiss();
            }).setNegativeButton(R.string.ui_close,null).show();
    }

    private void setSabqiBound(boolean isStart,VerseRef verse){
        VerseRef newStart=isStart?verse:prefs.sabqiStart(),newEnd=isStart?prefs.sabqiEnd():verse;
        if(GeometryRepository.ordinal(newStart)>GeometryRepository.ordinal(newEnd)){Toast.makeText(this,R.string.setup_range_order_error,Toast.LENGTH_LONG).show();return;}
        int low=geometry.firstLineIndex(newStart),high=geometry.lastLineIndex(newEnd),cursor=prefs.sabqiLineCursor();
        if(cursor>=0&&(cursor<low||cursor>high)){
            new AlertDialog.Builder(this).setTitle(R.string.settings_learning_position_title)
                .setMessage(getString(R.string.settings_learning_position_warning, newStart.toString()))
                .setNegativeButton(R.string.settings_cancel,(d,w)->refreshSabqi())
                .setPositiveButton(R.string.settings_move_to_start,(d,w)->saveHistoricalLearningBounds(newStart,newEnd,true)).show();
        }else saveHistoricalLearningBounds(newStart,newEnd,false);
    }

    private void saveHistoricalLearningBounds(VerseRef start, VerseRef end, boolean allowMove) {
        if(!prefs.updateHistoricalLearningBounds(start,end,allowMove,geometry))
            Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();
        refreshSabqi();
    }

    private void refreshRangeLists(){
        refreshStabilizationRanges();
        refreshAcquiredRanges();
    }

    private void refreshStabilizationRanges(){
        renderRanges(stabilizationRangesBox,prefs.unconsolidatedPromotedRanges(),true);
    }

    private void refreshAcquiredRanges(){
        // Acquis is progression, never a manually editable base setting.
        acquiredRangesBox.removeAllViews();
    }

    private void renderRanges(LinearLayout box,List<VerseRange> ranges,boolean stabilization){
        box.removeAllViews();
        if(ranges.isEmpty()){
            TextView empty=Ui.text(this,getString(R.string.settings_no_ranges),16f,false);empty.setTextColor(Ui.MUTED);empty.setPadding(Ui.dp(this,4),Ui.dp(this,4),0,Ui.dp(this,4));box.addView(empty);return;
        }
        for(int i=0;i<ranges.size();i++){
            final int index=i;VerseRange range=ranges.get(i);LinearLayout row=Ui.row(this);row.setMinimumHeight(Ui.dp(this,46));
            TextView label=Ui.text(this,getString(R.string.settings_range_index,i+1),16f,true);
            if(getResources().getConfiguration().smallestScreenWidthDp>=600)label.setTextSize(19f);
            label.setPadding(Ui.dp(this,4),0,Ui.dp(this,6),0);row.addView(label);
            TextView value=Ui.menuSubline(this,QuranSurahNames.range(range.getStart(),range.getEndInclusive()));
            value.setMaxLines(Integer.MAX_VALUE);value.setEllipsize(null);
            Ui.weight(value,1);row.addView(value);
            row.addView(Ui.iconButton(this,R.drawable.ic_ui_edit,getString(R.string.settings_range_edit),v->{if(stabilization)chooseStabilizationRange(range,index);else chooseAcquiredRange(range,index);}));
            row.addView(Ui.iconButton(this,R.drawable.ic_ui_delete,getString(R.string.settings_range_delete),v->{if(stabilization)removeStabilizationRange(index);else removeAcquiredRange(index);}));box.addView(row);
            if(i+1<ranges.size())box.addView(Ui.divider(this));
        }
    }

    private void chooseStabilizationRange(VerseRange existing,int index){chooseRange(existing,index,true);}
    private void chooseAcquiredRange(VerseRange existing,int index){chooseRange(existing,index,false);}

    private void chooseRange(VerseRange existing,int index,boolean stabilization){
        List<VerseRange> current=stabilization?prefs.unconsolidatedPromotedRanges():prefs.itqanRanges();
        VerseRef fallback=stabilization?prefs.itqanRotationStart():prefs.itqanRanges().get(0).getStart();
        VerseRef initialStart=existing==null?fallback:existing.getStart();
        chooseVerse(getString(existing==null? R.string.settings_range_new_start : R.string.setup_range_first),initialStart,start->
            chooseVerse(getString(R.string.setup_range_last),existing==null?start:existing.getEndInclusive(),end->{
                if(GeometryRepository.ordinal(start)>GeometryRepository.ordinal(end)){Toast.makeText(this,R.string.setup_range_order_error,Toast.LENGTH_LONG).show();return;}
                ArrayList<VerseRange> ranges=new ArrayList<>(current);VerseRange replacement=new VerseRange(start,end);
                if(index<0)ranges.add(replacement);else ranges.set(index,replacement);
                saveV6Ranges(ranges,stabilization);
            }));
    }

    private void removeStabilizationRange(int index){
        ArrayList<VerseRange> ranges=new ArrayList<>(prefs.unconsolidatedPromotedRanges());
        VerseRange target=ranges.get(index);
        new AlertDialog.Builder(this).setTitle(R.string.settings_range_delete_stabilization).setMessage(QuranSurahNames.range(target.getStart(),target.getEndInclusive()))
            .setNegativeButton(R.string.settings_cancel,null).setPositiveButton(R.string.settings_delete_action,(d,w)->{ranges.remove(index);saveV6Ranges(ranges,true);}).show();
    }

    private void removeAcquiredRange(int index){
        ArrayList<VerseRange> ranges=new ArrayList<>(prefs.itqanRanges());
        if(ranges.size()<=1){Toast.makeText(this,R.string.settings_range_acquired_minimum,Toast.LENGTH_LONG).show();return;}
        VerseRange target=ranges.get(index);
        new AlertDialog.Builder(this).setTitle(R.string.settings_range_delete_acquired).setMessage(QuranSurahNames.range(target.getStart(),target.getEndInclusive()))
            .setNegativeButton(R.string.settings_cancel,null).setPositiveButton(R.string.settings_delete_action,(d,w)->{ranges.remove(index);saveV6Ranges(ranges,false);}).show();
    }

    private void saveV6Ranges(List<VerseRange> ranges,boolean stabilization){
        try{
            boolean saved=stabilization
                ?prefs.setV6StabilizationRanges(ranges,geometry)
                :prefs.setV6AcquiredRanges(ranges,geometry);
            if(!saved){Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();return;}
        }catch(IllegalArgumentException|IllegalStateException error){
            Toast.makeText(this,R.string.settings_range_conflict,Toast.LENGTH_LONG).show();return;
        }
        refreshRangeLists();refreshItqan();refreshEffectiveItqanCorpus();
        boolean rotationInvalid=!prefs.isRotationStartValid();
        boolean itqanInvalid=!prefs.isItqanCursorValid();
        boolean murajaahInvalid=!prefs.isMurajaahCursorValid();
        if(!prefs.effectiveItqanRanges().isEmpty() && (rotationInvalid||itqanInvalid||murajaahInvalid)){
            new AlertDialog.Builder(this).setTitle(R.string.settings_corpus_position_title)
                .setMessage(R.string.settings_corpus_position_warning)
                .setNegativeButton(R.string.settings_keep_position,null)
                .setPositiveButton(R.string.settings_move_to_start,(d,w)->{
                    if(rotationInvalid){
                        VerseRef start=prefs.itqanWorkCorpus().getRanges().get(0).getStart();
                        prefs.setItqanRotationStart(start);
                    }
                    if(itqanInvalid){
                        VerseRef start=prefs.itqanWorkCorpus().getRanges().get(0).getStart();
                        prefs.setItqanCursor(start);
                    }
                    if(murajaahInvalid){
                        VerseRef start=prefs.murajaahCorpus().getRanges().get(0).getStart();
                        prefs.setMurajaahCursor(start);
                    }
                    refreshItqan();
                    Toast.makeText(this,R.string.settings_positions_moved,Toast.LENGTH_LONG).show();
                }).show();
        }
    }

    private void addUniversalDisciplineSwitch(LinearLayout screen, int label, boolean deep) {
        Switch control = new Switch(this);
        control.setText(label);
        control.setChecked(deep ? prefs.universalDeepEnabled() : prefs.universalMaintenanceEnabled());
        control.setMinHeight(Ui.dp(this, 48));
        control.setOnCheckedChangeListener((button, enabled) -> {
            if (!prefs.setUniversalItqanDisciplines(deep ? enabled : prefs.universalDeepEnabled(),
                    deep ? prefs.universalMaintenanceEnabled() : enabled)) {
                Toast.makeText(this, R.string.setup_save_error, Toast.LENGTH_LONG).show();
                recreate();
            }
        });
        screen.addView(control);
    }

    private void refreshItqan(){
        TextView rotationValue=Ui.settingValue(rotationSetting);if(rotationValue!=null)rotationValue.setText(prefs.itqanRotationStart().toString());
        // Reported directly: this used to show the legacy itqanCursor field, only ever moved by
        // the "reposition on invalid range" repair action below — never by a real session — so it
        // could silently diverge from where Stabilisation actually is. itqanRotationLiveCursor
        // reads the real perpetual-rotation position instead (see HifzPrefs for the full story).
        VerseRef liveItqanCursor=prefs.itqanRotationLiveCursor(geometry);
        boolean invalid=liveItqanCursor!=null&&!prefs.itqanWorkCorpus().contains(liveItqanCursor)
            ||!prefs.isMurajaahCursorValid();
        itqanStatus.setText((invalid?"⚠ ":"")+getString(R.string.settings_live_positions,
            String.valueOf(liveItqanCursor),String.valueOf(prefs.murajaahCursor())));
        itqanStatus.setTextColor(Ui.MUTED);
        itqanStatus.setVisibility(View.VISIBLE);
    }

    private void refreshHardAnchoring(){
        int count=prefs.hardAnchoringSurahs().size();
        TextView value=Ui.settingValue(hardAnchoringSetting);
        if(value!=null)value.setText(getString(count==1?R.string.settings_surah_one:R.string.settings_surah_many,count));
    }

    private List<Integer> availableHardAnchoringSurahs(){
        LinkedHashSet<Integer> result=new LinkedHashSet<>();
        for(VerseRange range:prefs.effectiveItqanRanges()){
            for(int surah=range.getStart().getSurah();surah<=range.getEndInclusive().getSurah();surah++)result.add(surah);
        }
        return new ArrayList<>(result);
    }

    private void showHardAnchoringSelector(){
        if(prefs.itqanRep()>0 || prefs.itqanBlockIndex()>0){
            Toast.makeText(this,getString(R.string.programme_feedback_rotation_busy),Toast.LENGTH_LONG).show();
            return;
        }
        List<Integer> candidates=availableHardAnchoringSurahs();
        if(candidates.isEmpty()){Toast.makeText(this,getString(R.string.programme_feedback_rotation_no_surahs),Toast.LENGTH_LONG).show();return;}
        List<Integer> selected=prefs.hardAnchoringSurahs();
        String[] labels=new String[candidates.size()];
        boolean[] checked=new boolean[candidates.size()];
        for(int i=0;i<candidates.size();i++){
            int surah=candidates.get(i);
            labels[i]=surah+" · "+QuranSurahNames.name(surah);
            checked[i]=selected.contains(surah);
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.programme_feedback_rotation_difficult)
            .setMultiChoiceItems(labels,checked,(dialog,which,isChecked)->checked[which]=isChecked)
            .setNegativeButton(R.string.settings_cancel,null)
            .setPositiveButton(R.string.settings_save_action,(dialog,which)->{
                ArrayList<Integer> chosen=new ArrayList<>();
                for(int i=0;i<candidates.size();i++)if(checked[i])chosen.add(candidates.get(i));
                if(!prefs.setHardAnchoringSurahs(chosen)){Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();return;}
                refreshHardAnchoring();
            }).show();
    }

    private void refreshEffectiveItqanCorpus(){
        List<VerseRange> learning=remainingLearningRanges(prefs,geometry);
        List<VerseRange> pending=prefs.unconsolidatedPromotedRanges();
        String memorize=learning.isEmpty()?getString(R.string.setup_none):rangeSummary(learning);
        String consolidate=pending.isEmpty()?getString(R.string.setup_none):rangeSummary(pending);
        effectiveCorpusStatus.setText(getString(R.string.settings_work_corpus,memorize,consolidate));
    }

    /** Read-only summary of the remaining Sabqi route, not the effective Itqan corpus. */
    static List<VerseRange> remainingLearningRanges(HifzPrefs prefs, GeometryRepository geometry) {
        List<VerseRange> result=new ArrayList<>();
        int cursor=prefs.sabqiLineCursor();
        if(prefs.universalProfile()){
            UniversalLearningRoute route=prefs.universalLearningRoute(geometry);
            int index=prefs.universalLearningRangeIndex();
            for(UniversalLearningRoute.Span span=route.at(index);span!=null;span=route.at(++index)){
                int first=Math.max(span.first,cursor);
                if(first<=span.last){
                    List<VerseRef> start=geometry.line(first).verses;
                    List<VerseRef> end=geometry.line(span.last).verses;
                    result.add(new VerseRange(start.get(0),end.get(end.size()-1)));
                }
                cursor=-1;
            }
        }else{
            VerseRef start=prefs.sabqiStart(), end=prefs.sabqiEnd();
            int first=Math.max(geometry.firstLineIndex(start),cursor);
            int last=geometry.lastLineIndex(end);
            if(first>=0 && first<=last){
                VerseRef remaining=geometry.line(first).verses.get(0);
                if(GeometryRepository.ordinal(remaining)>GeometryRepository.ordinal(start))start=remaining;
                if(GeometryRepository.ordinal(start)<=GeometryRepository.ordinal(end))result.add(new VerseRange(start,end));
            }
        }
        return result;
    }

    private static String rangeSummary(List<VerseRange> ranges){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<ranges.size();i++){
            if(i>0)out.append("  ·  ");
            VerseRange r=ranges.get(i);
            out.append(QuranSurahNames.range(r.getStart(),r.getEndInclusive()));
        }
        return out.toString();
    }

    private void setRotationStart(VerseRef verse){
        if(!prefs.itqanWorkCorpus().contains(verse)){
            Toast.makeText(this,getString(R.string.programme_feedback_rotation_verse_outside),Toast.LENGTH_LONG).show();
            return;
        }
        prefs.setItqanRotationStart(verse);
        refreshItqan();
        Toast.makeText(this,getString(R.string.programme_feedback_rotation_saved),Toast.LENGTH_LONG).show();
    }

    private int maintenanceMinutes(){
        return MaintenanceCoveragePolicy.minutes(
            prefs.acquiredLineCountV6(), geometry.lineCount(), speedStore.maintenanceSecondsPerLine());
    }

    private void refreshMurajaah(){
        int minutes=prefs.activeReviewMinutes(geometry);
        if (prefs.universalProfile()) {
            murajaahStatus.setText(reviewBudgetLabel(minutes));
            murajaahStatus.setTextColor(Ui.MUTED);
            return;
        }
        String coverage=prefs.activeCoverageSummary();
        if(coverage==null){
            murajaahStatus.setText(R.string.settings_review_no_passages);
        }else{
            murajaahStatus.setText(getString(R.string.programme_feedback_current_review_tier,
                minutes) + "\n"
                +coverage);
        }
        murajaahStatus.setTextColor(Ui.MUTED);
    }

    private String reviewBudgetLabel(int minutes) {
        return getString(R.string.settings_review_budget_minutes, minutes);
    }

    private void chooseReviewBudget() {
        int[] budgets = {0,30,40,45,60,70};
        String[] labels = new String[budgets.length];
        int selected = 0;
        labels[0] = getString(R.string.settings_review_budget_auto);
        for (int i = 1; i < budgets.length; i++) {
            labels[i] = reviewBudgetLabel(budgets[i]);
            if (budgets[i] == prefs.universalActiveReviewMinutes()) selected = i;
        }
        new AlertDialog.Builder(this).setTitle(R.string.settings_review_budget)
            .setSingleChoiceItems(labels, selected, (dialog, choice) -> {
                if (prefs.setUniversalActiveReviewMinutes(budgets[choice])) refreshMurajaah();
                else Toast.makeText(this,R.string.setup_save_error,Toast.LENGTH_LONG).show();
                dialog.dismiss();
            }).setNegativeButton(R.string.ui_close,null).show();
    }

    private void refreshAudio(){
        HifzAudioPack pack=new HifzAudioPack(this);
        if(pack.installed()){
            int count=pack.installedFileCount();
            if(count==HifzAudioPack.EXPECTED_VERSE_FILES)audioStatus.setText(R.string.settings_audio_ready);
            else audioStatus.setText(count+" / 6 236 · Al-Husary Muʿallim · TEST p. 1–22");
        }
        else audioStatus.setText(getString(R.string.settings_choose_audio));
    }

    private void selectAudioZip(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O){
            Uri downloads=Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload");
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,downloads);
        }
        startActivityForResult(Intent.createChooser(intent,getString(R.string.settings_audio_file,HifzAudioPack.PACK_FILE_NAME)),REQUEST_AUDIO_ZIP);
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==REQUEST_BACKUP_EXPORT){
            if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
            writeBackupTo(data.getData());
            return;
        }
        if(requestCode==REQUEST_BACKUP_IMPORT){
            String revision=backupImportRevision;
            backupImportRevision=null;
            if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
            if(revision==null){
                Toast.makeText(this,R.string.backup_import_changed,Toast.LENGTH_LONG).show();
                return;
            }
            readBackupFrom(data.getData(),revision);
            return;
        }
        if(requestCode!=REQUEST_AUDIO_ZIP||resultCode!=RESULT_OK||data==null)return;
        Uri uri=data.getData();if(uri==null)return;
        try{
            int flags=data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if(flags!=0)getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }catch(SecurityException ignored){}
        audioStatus.setText(R.string.settings_audio_importing);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(()->{
            HifzAudioPack.ImportResult result=new HifzAudioPack(getApplicationContext()).importZip(uri);
            runOnUiThread(()->{
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if(result.ok) refreshAudio();
                else audioStatus.setText(result.message);
                Toast.makeText(this,result.message,Toast.LENGTH_LONG).show();
            });
        },"hifz-audio-import").start();
    }

    private void exportBackup(){
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE,"quran-hifz-sauvegarde-"+HifzClock.today()+".json");
        startActivityForResult(intent,REQUEST_BACKUP_EXPORT);
    }

    private void writeBackupTo(Uri uri){
        try{
            // Build the full snapshot before opening the destination. Some SAF
            // providers report write errors only on close; never announce success early.
            byte[] bytes=HifzBackup.export(this).toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if(bytes.length>MAX_BACKUP_IMPORT_BYTES)
                throw new BackupTooLarge();
            try(java.io.OutputStream out=getContentResolver().openOutputStream(uri)){
                if(out==null)throw new java.io.IOException("Impossible d’ouvrir le fichier.");
                out.write(bytes);
            }
            Toast.makeText(this,R.string.backup_exported,Toast.LENGTH_LONG).show();
        }catch(Exception error){
            Toast.makeText(this,R.string.backup_ui_export_write_error,Toast.LENGTH_LONG).show();
        }
    }

    private void confirmImportBackup(){
        new AlertDialog.Builder(this).setTitle(R.string.backup_import_confirm)
            .setMessage(R.string.backup_import_warning)
            .setNegativeButton(R.string.ui_close,null)
            .setPositiveButton(R.string.backup_choose_file,(d,w)->{
                try {
                    backupImportRevision=HifzBackup.restoreRevision(getApplicationContext());
                }catch(Exception failure){
                    Toast.makeText(this,R.string.backup_ui_import_prepare_error,Toast.LENGTH_LONG).show();
                    return;
                }
                Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                // A document provider can label an exported JSON backup as generic data.
                intent.setType("*/*");
                startActivityForResult(Intent.createChooser(intent,getString(R.string.backup_chooser_title)),REQUEST_BACKUP_IMPORT);
            }).show();
    }

    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putString(BACKUP_IMPORT_REVISION,backupImportRevision);
    }

    /** Stream upper bound: never allocate an untrusted JSON document of arbitrary size. */
    private static final int MAX_BACKUP_IMPORT_BYTES = 16 * 1024 * 1024;
    private static final class BackupTooLarge extends java.io.IOException {}

    static byte[] readBoundedBackup(java.io.InputStream in) throws java.io.IOException {
        if(in==null)throw new java.io.IOException("Impossible d’ouvrir le fichier.");
        java.io.ByteArrayOutputStream buffer=new java.io.ByteArrayOutputStream();
        byte[] chunk=new byte[8192];int n;
        while((n=in.read(chunk))!=-1){
            if(n==0)continue;
            if(n>MAX_BACKUP_IMPORT_BYTES-buffer.size())
                throw new BackupTooLarge();
            buffer.write(chunk,0,n);
        }
        return buffer.toByteArray();
    }

    static org.json.JSONObject decodeBackup(byte[] bytes) throws java.io.IOException, org.json.JSONException {
        // A replacement character would silently change annotations or receipts.
        String decoded=java.nio.charset.StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        if (decoded.indexOf('\0') >= 0)
            throw new org.json.JSONException("Fichier de sauvegarde non reconnu.");
        // Android's JSONObject parser silently keeps the last value of a repeated key.
        // Validate the entire document before a corrupt file can replace any store.
        try (android.util.JsonReader reader = new android.util.JsonReader(new java.io.StringReader(decoded))) {
            if (reader.peek() != android.util.JsonToken.BEGIN_OBJECT)
                throw new org.json.JSONException("Fichier de sauvegarde non reconnu.");
            validateBackupJson(reader, 0);
            if (reader.peek() != android.util.JsonToken.END_DOCUMENT)
                throw new org.json.JSONException("Fichier de sauvegarde non reconnu.");
        } catch (java.io.IOException malformed) {
            throw new org.json.JSONException("Fichier de sauvegarde non reconnu.");
        }
        return new org.json.JSONObject(decoded);
    }

    private static void validateBackupJson(android.util.JsonReader reader, int depth)
            throws java.io.IOException, org.json.JSONException {
        // Exported V1–V3 backups use at most four nested containers. Their
        // structured session values are strings containing serialized JSON.
        if (depth > 16) throw new org.json.JSONException("Fichier de sauvegarde non reconnu.");
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                java.util.Set<String> keys = new java.util.HashSet<>();
                reader.beginObject();
                while (reader.hasNext()) {
                    if (!keys.add(reader.nextName()))
                        throw new org.json.JSONException("Clé dupliquée dans la sauvegarde.");
                    validateBackupJson(reader, depth + 1);
                }
                reader.endObject();
                break;
            case BEGIN_ARRAY:
                reader.beginArray();
                while (reader.hasNext()) validateBackupJson(reader, depth + 1);
                reader.endArray();
                break;
            default:
                reader.skipValue();
        }
    }

    private void readBackupFrom(Uri uri,String expectedRevision){
        // Modal guard prevents user changes while the independent restore worker
        // transactionally rewrites the Hifz and free-memory stores.
        final AlertDialog pending=new AlertDialog.Builder(this)
            .setTitle(R.string.backup_restoring_title)
            .setMessage(R.string.backup_restoring_message)
            .setCancelable(false).create();
        pending.show();
        new Thread(()->{
            int restored = -1;
            int error = 0;
            try {
                byte[] bytes;
                try(java.io.InputStream in=getContentResolver().openInputStream(uri)){
                    bytes=readBoundedBackup(in);
                }
                org.json.JSONObject root=decodeBackup(bytes);
                restored=HifzBackup.restore(getApplicationContext(),root,expectedRevision);
            }catch(HifzBackup.RestoreConflict changed){
                error = R.string.backup_import_changed;
            } catch (BackupTooLarge oversized) {
                error = R.string.backup_ui_import_large;
            } catch (org.json.JSONException | java.nio.charset.CharacterCodingException invalid) {
                error = R.string.backup_ui_import_invalid;
            } catch (java.io.IOException | SecurityException inaccessible) {
                error = R.string.backup_ui_import_file_error;
            } catch (RuntimeException failed) {
                error = R.string.backup_ui_import_restore_error;
            }
            final int count = restored;
            final int failure = error;
            runOnUiThread(()->{
                pending.dismiss();
                if (failure == 0) {
                    Toast.makeText(this,getString(R.string.backup_restored, count),Toast.LENGTH_LONG).show();
                    if (getIntent().getBooleanExtra(EXTRA_INITIAL_RESTORE, false)) finish();
                    else recreate();
                }else{
                    Toast.makeText(this,failure,Toast.LENGTH_LONG).show();
                }
            });
        },"hifz-backup-import").start();
    }

    private void chooseVerse(String title,VerseRef current,VerseChosen chosen){
        LinearLayout form=Ui.column(this);
        int padding=Ui.dp(this,16);
        form.setPadding(padding,Ui.dp(this,8),padding,Ui.dp(this,8));
        String[] names=new String[114];
        for(int index=0;index<names.length;index++)
            names[index]=(index+1)+" · "+QuranSurahNames.name(index+1);
        android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<>(this,
            android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        android.widget.Spinner surah=new android.widget.Spinner(this);
        surah.setAdapter(adapter);
        surah.setSelection(current.getSurah()-1);
        surah.setMinimumHeight(Ui.dp(this,48));
        form.addView(surah,new LinearLayout.LayoutParams(-1,-2));
        TextView heading=Ui.text(this,getString(R.string.setup_range_ayah),16f,true);
        form.addView(heading);
        NumberPicker ayah=new NumberPicker(this);
        ayah.setContentDescription(getString(R.string.setup_range_ayah));
        ayah.setMinValue(1);
        ayah.setMaxValue(QuranCanon.INSTANCE.ayahCount(current.getSurah()));
        ayah.setValue(current.getAyah());
        ayah.setWrapSelectorWheel(false);
        form.addView(ayah,new LinearLayout.LayoutParams(-1,-2));
        surah.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){
                ayah.setMaxValue(QuranCanon.INSTANCE.ayahCount(position+1));
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });
        android.widget.ScrollView scroll=new android.widget.ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setNegativeButton(R.string.settings_cancel,null)
            .setPositiveButton(R.string.settings_choose_action,(d,w)->{
                ayah.clearFocus();
                int selected=surah.getSelectedItemPosition()+1;
                int max=QuranCanon.INSTANCE.ayahCount(selected);
                chosen.accept(new VerseRef(selected,Math.min(max,Math.max(1,ayah.getValue()))));
            }).show();
    }

    private void showDiagnostic(){
        List<String> quarantine=prefs.v6QuarantineLineIds();
        // Reported directly: this screen used to report Itqan/Stabilisation's own progress off
        // itqanRanges()/unconsolidatedPromotedRanges() — the declared/manual corpus and the
        // Sabqi-only promotion bucket, neither of which the Itqan track's own completions ever
        // update (see ProgressMapActivity, which had the exact same bug) — so those two numbers
        // never moved as real Itqan/Stabilisation work happened. They now read the same live
        // per-line schema6 state the Progress Map and every session-completion method use.
        HifzPrefs.ProgressionSnapshot progression=prefs.progressionSnapshotV6();
        String state=String.join("\n",
            getString(R.string.diagnostic_version,BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE),
            getString(R.string.diagnostic_schema,prefs.schema()),
            getString(R.string.diagnostic_program_start,prefs.programStartDate()),
            getString(R.string.diagnostic_learning,prefs.sabqiStart(),prefs.sabqiEnd(),prefs.sabqiLineCursor()),
            getString(R.string.diagnostic_learning_eta,apprentissageEtaSummary()),
            getString(R.string.diagnostic_acquired,progression.acquired.size()),
            getString(R.string.diagnostic_corpus,prefs.effectiveItqanRanges().size()),
            getString(R.string.diagnostic_promoted,prefs.promotedRanges().size()),
            getString(R.string.diagnostic_stabilized,progression.stabilized.size()),
            getString(R.string.diagnostic_rotation_start,prefs.itqanRotationStart()),
            getString(R.string.diagnostic_stabilization_position,prefs.itqanRotationLiveCursor(geometry)),
            getString(R.string.diagnostic_passive_position,prefs.murajaahCursor()),
            getString(R.string.diagnostic_active_position,prefs.isActiveMurajaahCursorValid()
                ? prefs.activeMurajaahCursor().toString() : getString(R.string.diagnostic_active_unavailable)),
            getString(R.string.diagnostic_consolidation_queue,prefs.recentSabqi().size()),
            getString(R.string.diagnostic_quarantine,quarantine.size()),
            getString(R.string.diagnostic_stabilization_eta,stabilizationEtaSummary()),
            getString(R.string.diagnostic_passive_speed,speedStore.maintenanceSummary()),
            getString(R.string.diagnostic_consolidation_speed,speedStore.consolidationSummary()));
        AlertDialog.Builder dialog=new AlertDialog.Builder(this)
            .setTitle(R.string.diagnostic_title).setMessage(state).setPositiveButton(R.string.ui_close,null);
        if(!quarantine.isEmpty()){
            dialog.setNeutralButton(R.string.diagnostic_resume_stabilization,(d,w)->{
                int resolved=0;
                for(String lineId:new ArrayList<>(quarantine)){
                    try{
                        prefs.resolveV6Quarantine(lineId,HifzV6Migration.QuarantineResolution.RETURN_TO_STABILIZATION);
                        resolved++;
                    }catch(RuntimeException error){
                        Toast.makeText(this,R.string.diagnostic_resolution_interrupted,Toast.LENGTH_LONG).show();
                        break;
                    }
                }
                refreshAll();
                if(resolved>0)Toast.makeText(this,getString(R.string.diagnostic_resolution_count,resolved),Toast.LENGTH_LONG).show();
            });
        }
        dialog.show();
    }

    /**
     * Calendar-only estimates. The Recommended maximum is five physical lines
     * per Itqan day, with a weekly limit of one page. Manual and historical
     * CLASSIC keep their prior estimates.
     */
    private int forecastItqanLinesPerWeek(){
        HifzPrefs.WeeklyProgram mode=prefs.weeklyProgramMode();
        if(mode==HifzPrefs.WeeklyProgram.RECOMMENDED && !prefs.itqanPostNasMaintenance())
            return ItqanFourSessionPolicy.WEEKLY_PAGE_SESSIONS
                * ItqanFourSessionPolicy.WEEKLY_PAGE_LINES_PER_SESSION;
        if(mode==HifzPrefs.WeeklyProgram.MANUAL_SEVEN)
            return Math.max(0,(6-effectiveLearningDaysPerWeek())*7);
        return PreviewConfig.STABILIZATION_WEEKLY_LINES;
    }

    private String stabilizationEtaSummary(){
        int remaining=prefs.stabilizationLinesRemaining(geometry);
        if(remaining==0)return getString(R.string.diagnostic_up_to_date);
        int weeklyPace=forecastItqanLinesPerWeek();
        if(weeklyPace==0)return getString(R.string.diagnostic_no_itqan_days,remaining);
        int weeks=(remaining+weeklyPace-1)/weeklyPace;
        return getString(R.string.diagnostic_eta,remaining,weeks,HifzClock.today().plusWeeks(weeks));
    }

    /** Seven-day Sabqi forecast: only the Recommended programme fixes 3×5 lines.
     * A manual choice of zero days must NOT divide by zero or fabricate progress. */
    private String apprentissageEtaSummary(){
        int remaining=prefs.sabqiLinesRemaining(geometry);
        if(remaining==0)return getString(R.string.diagnostic_up_to_date);
        int sabqiDays=prefs.weeklyProgramMode()==HifzPrefs.WeeklyProgram.RECOMMENDED
            ?3:effectiveLearningDaysPerWeek();
        int weeklyPace=prefs.learningLinesPerSession()*Math.max(0,sabqiDays);
        if(weeklyPace==0)return getString(R.string.diagnostic_no_sabqi_days,remaining);
        int weeks;
        if (prefs.universalProfile()) {
            int lessons = prefs.forecastUniversalSabqiLessons(geometry);
            weeks = (lessons + sabqiDays - 1) / sabqiDays;
        } else {
            weeks = (remaining + weeklyPace - 1) / weeklyPace;
        }
        return getString(R.string.diagnostic_eta,remaining,weeks,HifzClock.today().plusWeeks(weeks));
    }

    private void confirmReset(){
        new AlertDialog.Builder(this).setTitle(R.string.settings_reset_title)
            .setMessage(R.string.settings_reset_warning)
            .setNegativeButton(R.string.settings_cancel,null).setPositiveButton(R.string.settings_reset_action,(d,w)->{prefs.resetPreviewState();getSharedPreferences("hifz_preview_session_gates",MODE_PRIVATE).edit().clear().apply();refreshAll();}).show();
    }

}

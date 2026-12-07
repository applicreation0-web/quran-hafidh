package com.quransafeguard.hifz.preview;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.quransafeguard.hifz.core.CadenceAction;
import com.quransafeguard.hifz.core.HifzSchedule;
import com.quransafeguard.hifz.core.ScheduledCadence;
import com.quransafeguard.hifz.core.VerseRef;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Quran Hifz personal home. No Safeguard/blocking API is linked here. */
public final class MainActivity extends HaafidhNavigationActivity {
    private HifzPrefs prefs;
    private PostFinalRecallStore postFinalStore;
    private HifzSpeedStore speedStore;
    private DashboardLedger ledger;
    private volatile GeometryRepository geometry;
    private WeeklyDashboardPlanner.Row todayRow;
    private boolean consolidationNeedsAttention;
    private boolean learningConsolidationNeedsAttention;
    private TextView today;
    private TextView todayObjective;
    private TextView recentSabqiAdvisory;
    private LinearLayout todayAction;
    private LinearLayout dashboard;
    private TextView dashboardTitle;
    private LinearLayout weekStrip;
    private LinearLayout weekDayPanel;
    private List<WeeklyDashboardPlanner.Row> weekRows = new ArrayList<>();
    private LocalDate selectedWeekDate;
    private LinearLayout sabqiQuickAccess;
    private LinearLayout itqanQuickAccess;
    private final List<View> geometryActions = new ArrayList<>();
    private LinearLayout itqanCard;
    private LinearLayout consolidationCard;
    private TextView todayHeading;
    private View homeViewport;
    private CapHifzPanel capHifz;
    private ViewGroup parcoursScroll;
    private TextView backlogHomeRow;
    private TextView backlogParcoursRow;
    private List<HifzBacklog.Due> backlogPending = java.util.Collections.emptyList();
    private boolean showingParcours;
    private int setupStep;
    private android.app.AlertDialog setupRangePicker;
    private final ExecutorService localLoader = Executors.newSingleThreadExecutor();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        handleSystemBack(this::onInAppBack);
        SemanticPassageRepository.preloadAsync(this);
        prefs = new HifzPrefs(this, true);
        if (prefs.universalSetupPending()) {
            showUniversalSetup(state);
            return;
        }
        postFinalStore = new PostFinalRecallStore(this);
        speedStore = new HifzSpeedStore(this);
        ledger = new DashboardLedger(this);

        // 1.17.5 CP1: BOOX-first home, one dominant session and four equally sized destinations.
        // Navigation-only refactor: all cadence, Hifz credits and geometry guards are unchanged.
        LinearLayout root = page();
        // The fixed BOOX viewport already respects the system navigation bar.
        // Reduce redundant internal bottom padding to show both forecast dates.
        if (wideBoox()) root.setPadding(root.getPaddingLeft(), root.getPaddingTop(),
            root.getPaddingRight(), Ui.dp(this, 2));
        // BOOX portrait home: fill the viewport without a centered 720dp tablet inset.
        homeViewport = wideBoox() ? fixedBooxParcours(root) : scrollOf(root);
        LinearLayout header = Ui.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        // Home brand mark must match the actual installed Android launcher icon.
        // Do not substitute the unrelated house/home navigation pictogram.
        ImageView appEmblem = new ImageView(this);
        appEmblem.setImageResource(R.drawable.ic_quran_hifz_header);
        appEmblem.setScaleType(ImageView.ScaleType.FIT_CENTER);
        appEmblem.setContentDescription("Quran Haafidh");
        int homeBrandDp = compactBooxHome() ? 50 : 64;
        header.addView(appEmblem, new LinearLayout.LayoutParams(Ui.dp(this, homeBrandDp), Ui.dp(this, homeBrandDp)));
        TextView title = Ui.notebookTitle(this, "Quran Haafidh", 24);
        if (wideBoox()) title.setTextSize(compactBooxHome() ? 25f : 29f);
        title.setGravity(Gravity.CENTER);
        Ui.weight(title, 1f);
        header.addView(title);
        header.addView(Ui.iconButton(this, R.drawable.ic_ui_settings, getString(R.string.nav_settings), v -> startActivity(new Intent(this, SettingsActivity.class))));
        root.addView(header);
        root.addView(Ui.divider(this));

        todayAction = todayLine();
        today = Ui.settingValue(todayAction);
        root.addView(todayAction);
        backlogHomeRow = backlogRow();
        root.addView(backlogHomeRow);

        recentSabqiAdvisory = Ui.text(this, "", 17f, false);
        recentSabqiAdvisory.setTextColor(Ui.MUTED);
        recentSabqiAdvisory.setVisibility(View.GONE);
        root.addView(recentSabqiAdvisory);

        TextView destinationsLabel = Ui.notebookTitle(this, getString(R.string.nav_shortcuts), 17f);
        if (wideBoox()) destinationsLabel.setTextSize(compactBooxHome() ? 18f : 21f);
        destinationsLabel.setPadding(0, Ui.dp(this, compactBooxHome() ? 5 : 18),
            0, Ui.dp(this, compactBooxHome() ? 3 : 8));
        root.addView(destinationsLabel);
        // Two rows with one visual grammar: practice + follow-up, reading + understanding.
        // No separator: Progression is an equal navigation destination, not a footer.
        LinearLayout practiceRow = Ui.row(this);
        LinearLayout parcours = primaryTile(practiceRow, R.drawable.ic_haafidh_parcours, getString(R.string.nav_plan), v -> showParcours());
        LinearLayout progress = primaryTile(practiceRow, R.drawable.ic_haafidh_progression, getString(R.string.nav_progress),
            v -> startActivity(new Intent(this, ProgressMapActivity.class)));
        addHomeAccessRow(root, practiceRow);

        LinearLayout readingRow = Ui.row(this);
        // Eight dp of breathing room groups the two related pairs without drawing a rule.
        readingRow.setPadding(0, Ui.dp(this, compactBooxHome() ? 0 : 8), 0, 0);
        LinearLayout study = primaryTile(readingRow, R.drawable.ic_haafidh_lecture, getString(R.string.nav_read),
            v -> startActivity(new Intent(this, StudyReaderActivity.class)));
        LinearLayout semanticMap = primaryTile(readingRow, R.drawable.ic_haafidh_atlas, getString(R.string.nav_atlas),
            v -> startActivity(new Intent(this, AtlasMapActivity.class)));
        addHomeAccessRow(root, readingRow);

        capHifz = new CapHifzPanel(this);
        // Assign remaining BOOX space to Cap Hifdh rather than a blank footer.
        // The viewport itself remains fixed; this does not enable scrolling.
        if (wideBoox()) root.addView(capHifz,
            new LinearLayout.LayoutParams(-1, 0, 1f));
        else root.addView(capHifz);

        // Mémorisation ponctuelle remains an optional advanced tool, not a fifth icon.

        geometryActions.add(study);
        geometryActions.add(semanticMap);
        geometryActions.add(progress);

        // --- Parcours Hifz: the five paths, one line each, then this week.
        LinearLayout path = page();
        if(wideBoox())path.setPadding(Ui.dp(this,12),Ui.dp(this,2),Ui.dp(this,12),Ui.dp(this,6));
        parcoursScroll = wideBoox() ? fixedBooxParcours(path) : scrollOf(path);
        LinearLayout pathHeader = Ui.row(this);
        pathHeader.setGravity(Gravity.CENTER_VERTICAL);
        pathHeader.addView(Ui.iconButton(this, R.drawable.ic_ui_back, getString(R.string.setup_previous), v -> showHome()));
        TextView pathTitle = Ui.notebookTitle(this, getString(R.string.nav_hifdh_plan), 24f);
        if (wideBoox()) pathTitle.setTextSize(22f);
        pathTitle.setGravity(Gravity.CENTER);
        Ui.weight(pathTitle, 1f);
        pathHeader.addView(pathTitle);
        pathHeader.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        path.addView(pathHeader);
        path.addView(Ui.divider(this));
        backlogParcoursRow = backlogRow();
        if(!wideBoox())path.addView(backlogParcoursRow);
        // The full weekly planner follows the six large pictograms. This direct
        // text link makes it reachable in one tap without shrinking those icons.
        TextView jumpToWeek = Ui.bookText(this, getString(R.string.nav_week_jump), 16f, true);
        if (wideBoox()) jumpToWeek.setTextSize(20f);
        jumpToWeek.setPadding(Ui.dp(this, 5), Ui.dp(this, wideBoox() ? 6 : 12), Ui.dp(this, 5), Ui.dp(this, wideBoox() ? 6 : 12));
        jumpToWeek.setContentDescription(getString(R.string.nav_week_accessibility));
        jumpToWeek.setClickable(true);
        jumpToWeek.setFocusable(true);
        jumpToWeek.setOnClickListener(v ->
            parcoursScroll.post(() -> parcoursScroll.scrollTo(0, dashboardTitle.getTop())));
        if(!wideBoox())path.addView(jumpToWeek);
        // Hifz semantic grammar: paired by the real corpus and operation.
        // Sabqi: introduce one set, then cumulatively revisit it.
        path.addView(pathSectionTitle(getString(R.string.path_group_learning)));
        LinearLayout learningModes = Ui.row(this);
        LinearLayout sabqi = pathTile(learningModes, PathDestination.LEARNING, getString(R.string.programme_feedback_page_week),
            v -> openMode(HifzSessionActivity.SABQI));
        LinearLayout renforcement = pathTile(learningModes, PathDestination.STRENGTHEN, "Sabqi",
            v -> openMode(renforcementQuickAccessMode()));
        if(wideBoox())path.addView(learningModes,new LinearLayout.LayoutParams(-1,0,1f));
        else path.addView(learningModes);

        // Itqan: one bounded memorization unit, then its accumulated units.
        path.addView(pathSectionTitle(getString(R.string.path_group_mastery)));
        LinearLayout otherModes = Ui.row(this);
        itqanCard = pathTile(otherModes, PathDestination.DEEP, stabilizationProgramCue(),
            v -> openMode(HifzSessionActivity.ITQAN));
        // The future Maintien regime is a second title line, directly beneath
        // Stabiliser, in the exact same BOOX book font. Never strand it below
        // the pictogram or alter the six destination icons.
        TextView maintienCue = Ui.bookText(this, getString(R.string.path_maintain_secondary), 19f, true);
        maintienCue.setGravity(Gravity.CENTER);
        if(!wideBoox())maintienCue.setTextSize(16f);
        maintienCue.setPadding(0,Ui.dp(this,1),0,0);
        itqanCard.addView(maintienCue, 1);
        LinearLayout itqan = itqanCard;
        LinearLayout consolidation = pathTile(otherModes, PathDestination.CUMULATIVE, "Itqān",
            v -> openMode(consolidationQuickAccessMode()));
        consolidationCard = consolidation; // Same action and immutable original icon.
        refreshItqanCardVocabulary(); // Correct title on first draw, not just onResume.
        if(wideBoox())path.addView(otherModes,new LinearLayout.LayoutParams(-1,0,
            compactBooxHome() ? 1.25f : 1f));
        else path.addView(otherModes);

        // Same acquired corpus, two modalities: text masked vs text visible.
        path.addView(pathSectionTitle(getString(R.string.path_group_review)));
        LinearLayout reviewModes = Ui.row(this);
        LinearLayout activeRevision = pathTile(reviewModes, PathDestination.ACTIVE_REVIEW, getString(R.string.maintenance_hidden),
            v -> showRevisionSelector(false));
        LinearLayout fragilities = pathTile(reviewModes, PathDestination.FRAGILITIES, "",
            v -> showFragilityQueue());
        if(wideBoox())path.addView(reviewModes,new LinearLayout.LayoutParams(-1,0,1f));
        else path.addView(reviewModes);
        sabqiQuickAccess = sabqi;
        itqanQuickAccess = itqan;
        geometryActions.add(parcours);
        geometryActions.add(sabqi);
        geometryActions.add(itqan);
        geometryActions.add(activeRevision);
        geometryActions.add(fragilities);
        geometryActions.add(renforcement);
        geometryActions.add(consolidation);
        setGeometryActionsEnabled(false);

        dashboardTitle = Ui.bookText(this, getString(R.string.nav_next_week), 20, true);
        if (wideBoox()) dashboardTitle.setTextSize(18f);
        dashboardTitle.setPadding(Ui.dp(this, 4), Ui.dp(this, wideBoox()?5:14), 0, Ui.dp(this, 3));
        dashboardTitle.setOnClickListener(v -> {
            if(weekRows.isEmpty()) refreshDashboard();
            if(wideBoox())showBooxDayDetails();
            else parcoursScroll.post(() -> ((ScrollView)parcoursScroll).smoothScrollTo(0,dashboardTitle.getTop()));
        });
        dashboardTitle.setContentDescription(getString(R.string.calendar_seven_access));
        path.addView(dashboardTitle);
        dashboard = Ui.column(this);
        dashboard.setPadding(0, 0, 0, 0);
        weekStrip = Ui.row(this);
        weekDayPanel = Ui.column(this);
        weekDayPanel.setPadding(Ui.dp(this, 6), Ui.dp(this, wideBoox()?2:14), Ui.dp(this, 6), 0);
        path.addView(dashboard);

        showHome();

        localLoader.execute(() -> {
            try {
                GeometryRepository loaded = GeometryRepository.get(getApplicationContext());
                prefs.reconcileV6AcquiredBootstrap(loaded);
                prefs.repairStraddlingAcquiredVerses(loaded);
                prefs.releaseRevisionCursorsFromFatiha();
                if (!prefs.universalProfile()) prefs.currentAnchoringEntry(loaded);
                // Rebase only old 1.17.7 pending post-final plans whose previous
                // pages came from global Acquis. No Hifz credits are changed.
                try {
                    postFinalStore.repairLegacyPendingFamilyPlans(
                        loaded,prefs.progressionSnapshotV6().acquired);
                } catch(RuntimeException incompleteLegacyProof) {
                    // Optional recall repair may fail closed; it must never
                    // disable the core Hifz dashboard or alter acquired credits.
                    android.util.Log.e("QuranHifz","Legacy post-final recall needs proof",
                        incompleteLegacyProof);
                }
                // Historical missing cumulative readings are not recreated at
                // startup. Only separately prepared future readings are resumed.
                geometry = loaded;
                runOnUiThread(() -> {
                    // shutdownNow cannot remove a completion already queued on
                    // the Android main thread. A closed home must not refresh
                    // from stale preferences (e.g. after restore or teardown).
                    if (isFinishing() || isDestroyed()) return;
                    setTodayEnabled(true);
                    setGeometryActionsEnabled(true);
                    ledger.capture(prefs);
                    refreshAll();
                    capHifz.refresh(loaded);
                });
            } catch (Throwable error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setToday(getString(R.string.programme_feedback_unavailable), false);
                    setGeometryActionsEnabled(false);
                });
            }
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("setupStep", setupStep);
        super.onSaveInstanceState(state);
    }

    private void showUniversalSetup(Bundle state) {
        LinearLayout root = page();
        root.addView(Ui.notebookTitle(this, getString(R.string.setup_title), 24f));
        android.widget.ViewFlipper panels = new android.widget.ViewFlipper(this);
        LinearLayout language = Ui.column(this);
        LinearLayout acquired = Ui.column(this);
        LinearLayout goal = Ui.column(this);
        LinearLayout disciplines = Ui.column(this);
        LinearLayout schedule = Ui.column(this);
        LinearLayout confirmation = Ui.column(this);
        for (LinearLayout panel : new LinearLayout[]{language, acquired, goal, disciplines, schedule, confirmation})
            panels.addView(panel);
        root.addView(panels);
        language.addView(Ui.settingRow(this, getString(R.string.app_language), HaafidhActivity.LANGUAGE_LABELS[HaafidhActivity.languageIndex(this)],
            view -> HaafidhActivity.chooseLanguage(this)));
        acquired.addView(Ui.text(this, getString(R.string.setup_ranges_help), 16f, false));
        android.widget.EditText declared = rangeInput(acquired, R.string.setup_declared_ranges, R.id.setup_declared);
        goal.addView(Ui.text(this, getString(R.string.setup_ranges_help), 16f, false));
        android.widget.EditText learning = rangeInput(goal, R.string.setup_learning_ranges, R.id.setup_learning);
        android.widget.EditText deepRanges = rangeInput(disciplines, R.string.setup_deep_ranges, R.id.setup_deep_ranges);
        android.widget.CheckBox deep = new android.widget.CheckBox(this);
        deep.setText(R.string.setup_deep);
        deep.setId(R.id.setup_deep);
        disciplines.addView(deep);
        android.widget.CheckBox maintenance = new android.widget.CheckBox(this);
        maintenance.setText(R.string.setup_maintenance);
        maintenance.setId(R.id.setup_maintenance);
        disciplines.addView(maintenance);
        schedule.addView(Ui.text(this, getString(R.string.setup_learning_days), 16f, true));
        android.widget.Spinner days = new android.widget.Spinner(this);
        days.setId(R.id.setup_days);
        android.widget.ArrayAdapter<Integer> choices = new android.widget.ArrayAdapter<>(
            this, android.R.layout.simple_spinner_dropdown_item, new Integer[]{0,1,2,3,4,5,6});
        days.setAdapter(choices);
        days.setSelection(3);
        schedule.addView(days);
        TextView volumeLabel = Ui.text(this,getString(R.string.setup_learning_volume),16f,true);
        volumeLabel.setLabelFor(R.id.setup_volume);
        schedule.addView(volumeLabel);
        android.widget.Spinner volume = new android.widget.Spinner(this);
        volume.setId(R.id.setup_volume);
        List<Integer> volumes = new ArrayList<>();
        for (int lines = 1; lines <= PreviewConfig.SABQI_LINES; lines++) volumes.add(lines);
        volume.setAdapter(new android.widget.ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,volumes));
        volume.setSelection(volumes.size()-1);
        schedule.addView(volume);
        language.addView(Ui.settingRow(this, getString(R.string.setup_template), "", view ->
            chooseStudyTemplate(declared, deep, maintenance, days)));
        language.addView(Ui.button(this, getString(R.string.setup_restore),
            view -> startActivity(new Intent(this, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_INITIAL_RESTORE, true))));

        TextView summary = Ui.text(this, "", 17f, false);
        confirmation.addView(summary);
        android.widget.Button save = Ui.button(this, getString(R.string.setup_save), view -> {
            try {
                GeometryRepository geo = GeometryRepository.get(this);
                boolean saved = prefs.configureNewProfile(
                    UniversalLearningRoute.parse(learning.getText().toString(), geo),
                    UniversalLearningRoute.parse(declared.getText().toString(), geo),
                    UniversalLearningRoute.parse(deepRanges.getText().toString(), geo), deep.isChecked(),
                    maintenance.isChecked(), days.getSelectedItemPosition(), (Integer)volume.getSelectedItem(), geo);
                if (saved) recreate();
                else showSetupMessage(R.string.setup_save_error);
            } catch (IllegalArgumentException invalid) {
                showSetupMessage(R.string.setup_ranges_error);
            } catch (RuntimeException unavailable) {
                showSetupMessage(R.string.setup_save_error);
            }
        });
        save.setId(R.id.setup_confirm);
        confirmation.addView(save);

        ScrollView viewport = scrollOf(root);
        android.widget.Button back = Ui.button(this, getString(R.string.setup_previous), null);
        android.widget.Button next = Ui.button(this, getString(R.string.setup_next), null);
        back.setId(R.id.setup_previous);
        next.setId(R.id.setup_next);
        root.addView(next);
        root.addView(back);
        int finalStep = panels.getChildCount() - 1;
        setupStep = state == null ? 0 : Math.min(finalStep, Math.max(0, state.getInt("setupStep")));
        Runnable showStep = () -> {
            panels.setDisplayedChild(setupStep);
            back.setVisibility(setupStep > 0 ? View.VISIBLE : View.GONE);
            next.setVisibility(setupStep < finalStep ? View.VISIBLE : View.GONE);
            if (setupStep == finalStep) {
                String enabled = java.util.stream.Stream.of(
                    deep.isChecked() ? getString(R.string.setup_deep) : "",
                    maintenance.isChecked() ? getString(R.string.setup_maintenance) : "")
                    .filter(item -> !item.isEmpty()).collect(java.util.stream.Collectors.joining(" · "));
                summary.setText(getString(R.string.setup_summary,
                    setupRangeSummary(learning), setupRangeSummary(declared), setupRangeSummary(deepRanges),
                    days.getSelectedItemPosition(), enabled.isEmpty() ? getString(R.string.setup_none) : enabled,
                    (Integer)volume.getSelectedItem()));
            }
            viewport.scrollTo(0, 0);
        };
        back.setOnClickListener(view -> { setupStep--; showStep.run(); });
        next.setOnClickListener(view -> { setupStep++; showStep.run(); });
        setContentView(viewport);
        showStep.run();
        if (state != null) viewport.post(showStep);
    }

    private String setupRangeSummary(android.widget.EditText input) {
        String value = input.getText().toString().trim();
        return value.isEmpty() ? getString(R.string.setup_none) : value;
    }

    private void chooseStudyTemplate(android.widget.EditText declaration, android.widget.CheckBox deep,
            android.widget.CheckBox maintenance, android.widget.Spinner days) {
        String[] choices = {
            getString(R.string.setup_beginner), getString(R.string.setup_intermediate),
            getString(R.string.setup_advanced), getString(R.string.setup_whole_quran),
            getString(R.string.setup_review_only)
        };
        new android.app.AlertDialog.Builder(this)
            .setTitle(R.string.setup_template)
            .setItems(choices, (dialog, choice) -> {
                days.setSelection(choice == 0 ? 2 : choice <= 2 ? 3 : 0);
                deep.setChecked(choice == 2);
                maintenance.setChecked(choice == 3);
                if (choice == 3 && declaration.getText().toString().trim().isEmpty())
                    declaration.setText("1:1-114:6");
            }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private android.widget.EditText rangeInput(LinearLayout root, int label, int id) {
        TextView caption = Ui.text(this, getString(label), 16f, true);
        caption.setLabelFor(id);
        root.addView(caption);
        android.widget.EditText input = new android.widget.EditText(this);
        input.setId(id);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        root.addView(input);
        root.addView(Ui.button(this,getString(R.string.setup_pick_range),
            view -> setupRangePicker = QuranRangePicker.show(this,range -> QuranRangePicker.appendTo(input,range))));
        return input;
    }

    private void showSetupMessage(int resourceId) {
        android.widget.Toast.makeText(this, resourceId, android.widget.Toast.LENGTH_LONG).show();
    }

    private void setGeometryActionsEnabled(boolean enabled) {
        for (View action : geometryActions) setLineEnabled(action, enabled);
    }

    /** A plain line greys out when it cannot be opened (no card to dim). */
    private static void setLineEnabled(View line, boolean enabled) {
        if (line == null) return;
        line.setEnabled(enabled);
        // Disabled items retain readable high contrast on E-Ink.
        // Their touch target is disabled, without fading the text into the paper.
        line.setAlpha(1f);
    }

    private LinearLayout page() {
        LinearLayout root = Ui.column(this);
        int side = Ui.dp(this, 16);
        root.setPadding(side, Ui.dp(this, 4), side, Ui.dp(this, 16));
        return root;
    }

    /**
     * True fixed BOOX display, NOT a ScrollView whose content overflows invisibly.
     * Three tile rows each get an equal share of remaining height. All secondary
     * information remains accessible from the seven-day strip via dialogs.
     */
    private FrameLayout fixedBooxParcours(LinearLayout root) {
        FrameLayout viewport=new FrameLayout(this);
        viewport.setBackgroundColor(Ui.PAPER);
        viewport.addView(root,new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.respectSystemBars(this,viewport,0,0,0,0);
        return viewport;
    }

    /** A single true full-width portrait column; fillViewport expands height, never constrains scroll. */
    private ScrollView scrollOf(LinearLayout root) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.PAPER);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.respectSystemBars(this, scroll, 0, 0, 0, 0);
        return scroll;
    }

    /** One dominant BOOX-safe action, preserving the existing openToday() routing. */
    private LinearLayout todayLine() {
        LinearLayout line = Ui.column(this);
        int inset = compactBooxHome() ? 4 : 10;
        line.setPadding(Ui.dp(this, 18), Ui.dp(this, inset), Ui.dp(this, 18), Ui.dp(this, inset));
        // Typographic reading surface, not a bordered card.
        todayHeading = Ui.bookText(this, getString(R.string.today_title), 17f, true);
        if (wideBoox()) todayHeading.setTextSize(compactBooxHome() ? 17f : 22f);
        line.addView(todayHeading);
        TextView value = Ui.bookText(this, "…", 23f, true);
        if (wideBoox()) value.setTextSize(compactBooxHome() ? 22f : 30f);
        value.setPadding(0, Ui.dp(this, compactBooxHome() ? 1 : 5),
            0, Ui.dp(this, compactBooxHome() ? 1 : 5));
        value.setMaxLines(2);
        line.addView(value);
        todayObjective = Ui.text(this, "", 16f, false);
        if (wideBoox()) todayObjective.setTextSize(compactBooxHome() ? 17f : 21f);
        todayObjective.setTextColor(Ui.MUTED);
        // Never truncate the authentic page/verse range on the BOOX screen.
        todayObjective.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, wideBoox() ? 3 : 6));
        todayObjective.setMaxLines(wideBoox() ? 3 : Integer.MAX_VALUE);
        todayObjective.setEllipsize(wideBoox() ? android.text.TextUtils.TruncateAt.END : null);
        line.addView(todayObjective);
        TextView action = Ui.bookText(this, getString(R.string.today_continue), 20f, true);
        if (wideBoox()) action.setTextSize(compactBooxHome() ? 19f : 24f);
        action.setGravity(Gravity.END);
        line.addView(action);
        line.setMinimumHeight(Ui.dp(this, 120));
        line.setContentDescription(getString(R.string.home_open_today_access));
        line.setClickable(true);
        line.setFocusable(true);
        line.setOnClickListener(v -> openToday());
        setLineEnabled(line, false);
        return line;
    }


    private enum PathDestination {
        LEARNING(R.drawable.ic_haafidh_apprentissage, R.string.path_learn, R.string.path_learn_short, R.string.study_new),
        STRENGTHEN(R.drawable.ic_haafidh_renforcement, R.string.path_strengthen, R.string.path_strengthen, R.string.study_sabqi_review),
        DEEP(R.drawable.ic_haafidh_stabilisation, R.string.path_deepen, R.string.path_deepen_short, R.string.study_deep_reps),
        CUMULATIVE(R.drawable.ic_haafidh_consolidation, R.string.path_consolidate, R.string.path_consolidate, R.string.study_itqan_review),
        ACTIVE_REVIEW(R.drawable.ic_haafidh_revision_active, R.string.path_active_review, R.string.path_active_review, R.string.study_masked_text),
        FRAGILITIES(R.drawable.ic_haafidh_fragilities, R.string.fragility_title, R.string.fragility_title, R.string.study_weak_material);

        final int icon;
        final int label;
        final int title;
        final int description;

        PathDestination(int icon, int label, int title, int description) {
            this.icon = icon;
            this.label = label;
            this.title = title;
            this.description = description;
        }
    }

    /** A wide overview gets the fixed layout only while its controls fit. */
    private boolean wideBoox() {
        return HaafidhActivity.displayFitsFixedOverview(this);
    }

    /** A short BOOX needs bounded direct-access icon rows, not weighted collapse. */
    private boolean compactBooxHome() {
        return wideBoox() && getResources().getConfiguration().screenHeightDp < 1000;
    }

    /** Distinguishes the genuinely large 1404px BOOX geometry from the 900px compact screen. */
    private boolean spaciousBooxHome() {
        return wideBoox() && HaafidhActivity.isEinkDisplay(this) && Ui.windowWidthDp(this) >= 800;
    }

    /** BOOX-only text hierarchy for Hifz group labels; leaves modes and icons untouched. */
    private TextView pathSectionTitle(String caption) {
        TextView heading = Ui.notebookTitle(this, caption, 16f);
        if (wideBoox()) heading.setTextSize(18f);
        heading.setPadding(Ui.dp(this, 4), Ui.dp(this, wideBoox() ? 1 : 5), 0, Ui.dp(this, 2));
        return heading;
    }

    /** Size from available BOOX display height, not tablet width: one-screen Hifz. */
    private int booxPathIconDp() {
        int heightDp=getResources().getConfiguration().screenHeightDp;
        if(heightDp<=0)heightDp=800;
        return Math.max(48,Math.min(96,(heightDp-270)/5));
    }

    /** Keep the pictograms compact enough for the calendar and session controls on BOOX. */
    private int booxIconDp(int columns, int maxDp) {
        int widthDp = getResources().getConfiguration().screenWidthDp;
        if (widthDp <= 0) widthDp = 360;
        int responsiveCapDp = widthDp >= 600 ? maxDp + 36 : maxDp;
        return Math.max(62, Math.min(responsiveCapDp, (widthDp - 48) / columns - 14));
    }

    private void addHomeAccessRow(LinearLayout root, LinearLayout row) {
        if (wideBoox()) {
            // Never consume the entire remaining viewport: on 1404px screens
            // the four symbols previously monopolised 47% of the display.
            // A bounded row reserves real legible space for Cap Hifdh.
            int rowDp = spaciousBooxHome() ? 148 : 82;
            root.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, rowDp)));
        } else {
            root.addView(row);
        }
    }

    /** Four equal-size home destinations in a 2×2 BOOX grid, without cards or separators. */
    private LinearLayout primaryTile(LinearLayout parent, int drawable, String display,
                                    View.OnClickListener listener) {
        LinearLayout tile = Ui.column(this);
        tile.setPadding(Ui.dp(this, 3), Ui.dp(this, (wideBoox() || HaafidhActivity.isEinkDisplay(this)) ? (compactBooxHome() ? 0 : 12) : 3),
            Ui.dp(this, 3), Ui.dp(this, (wideBoox() || HaafidhActivity.isEinkDisplay(this)) ? (compactBooxHome() ? 0 : 12) : 3));
        tile.setGravity(Gravity.CENTER);
        int sideDp = wideBoox()
            ? Math.min(booxIconDp(2, 112), spaciousBooxHome() ? 112 : 52)
            : HaafidhActivity.isEinkDisplay(this) ? booxIconDp(2, 112) : 52;
        if (!wideBoox()) tile.setMinimumHeight(Ui.dp(this, sideDp + 36));
        if (drawable != 0) {
            ImageView icon = new ImageView(this);
            icon.setImageResource(drawable);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            // One accessible label belongs to the complete tile, not the decorative image.
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            icon.setPadding(0, 0, 0, 0);
            tile.addView(icon, wideBoox()
                ? new LinearLayout.LayoutParams(Ui.dp(this, sideDp), 0, 1f)
                : new LinearLayout.LayoutParams(Ui.dp(this, sideDp), Ui.dp(this, sideDp)));
        }
        // Four short visible names: a screen reader must not be the only way
        // to distinguish Parcours / Progression / Lecture / Atlas.
        TextView caption = Ui.bookText(this, display, spaciousBooxHome() ? 16f : 13f, true);
        caption.setGravity(Gravity.CENTER);
        caption.setSingleLine(wideBoox());
        if (!wideBoox()) {
            // The scrollable layout may grow to fit localized labels, including Wolof.
            caption.setMaxLines(Integer.MAX_VALUE);
            caption.setEllipsize(null);
        }
        caption.setIncludeFontPadding(false);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        caption.setPadding(0, Ui.dp(this, 2), 0, 0);
        tile.addView(caption);
        tile.setContentDescription(display);
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            wideBoox() ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        parent.addView(tile, lp);
        return tile;
    }

    /** Borderless Hifz ribbon with frozen pictograms; child 1 remains live cue state. */
    private LinearLayout pathTile(LinearLayout parent, PathDestination destination, String state,
                                 View.OnClickListener listener) {
        LinearLayout tile = Ui.column(this);
        tile.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4));
        tile.setGravity(Gravity.CENTER);
        int sideDp = wideBoox() ? booxPathIconDp()
            : HaafidhActivity.isEinkDisplay(this) ? Math.min(80,booxIconDp(2, 124)) : 52;
        if(wideBoox()){
            // Keep the original sober six-icon layout, without individual cards.
            // The weighted row still owns the fixed viewport height.
            tile.setBackgroundColor(Ui.PAPER);
            tile.setMinimumHeight(0);
        } else tile.setMinimumHeight(Ui.dp(this, sideDp + (HaafidhActivity.isEinkDisplay(this) ? 36 : 24)));
        TextView name = Ui.bookText(this, getString(destination.title), wideBoox()?19f:16f, true);
        if (wideBoox()) name.setTextSize(19f);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        // Intrinsic drawable size is only 24dp; explicit bounds keep it legible on BOOX.
        Drawable architectural = getDrawable(destination.icon).mutate();
        architectural.setBounds(0, 0, Ui.dp(this, sideDp), Ui.dp(this, sideDp));
        tile.addView(name);
        ImageView iconView = new ImageView(this);
        iconView.setImageDrawable(architectural);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconLayout = wideBoox()
            ?new LinearLayout.LayoutParams(Ui.dp(this,sideDp),0,1f)
            :new LinearLayout.LayoutParams(Ui.dp(this,sideDp),Ui.dp(this,sideDp));
        iconLayout.topMargin=Ui.dp(this,wideBoox()?1:3);
        tile.addView(iconView, iconLayout);
        // The real target/verse range is on the selected day, not crammed into a 1/3-width cell.
        TextView cue = Ui.text(this, state, 15f, false);
        cue.setVisibility(View.GONE);
        tile.addView(cue);
        // No visible caption beneath Hifz pictograms; the title is ABOVE
        // the icon and a semantic subtitle remains available to accessibility.
        tile.setContentDescription(getString(destination.label)+" · "+getString(destination.description)+(state.isEmpty()?"":" · "+state));
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            wideBoox()?ViewGroup.LayoutParams.MATCH_PARENT:ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this,wideBoox()?4:2),Ui.dp(this,wideBoox()?2:0),
            Ui.dp(this,wideBoox()?4:2),Ui.dp(this,wideBoox()?2:0));
        parent.addView(tile,lp);
        return tile;
    }

    /** Today's dominant action displays the canonical next due session. */
    private void setToday(String text, boolean enabled) {
        setToday(text, enabled, R.string.today_continue, false);
    }

    private void setToday(String text, boolean enabled, int actionLabel, boolean overdue) {
        today.setText(text);
        // The single hero CTA always describes its actual destination.
        if (todayObjective != null) {
            // One read-only preview of actual schedule objectives, never a credit or cursor advance.
            todayObjective.setText(overdue ? R.string.today_overdue : R.string.today_details);
            todayObjective.setContentDescription(todayRow==null ? getString(R.string.home_program_details_access) : scheduleDetail(todayRow.morning));
        }
        if (todayAction != null && todayAction.getChildCount() >= 4
                && todayAction.getChildAt(3) instanceof TextView) {
            TextView action = (TextView) todayAction.getChildAt(3);
            action.setText(actionLabel);
        }
        setTodayEnabled(enabled);
    }

    private void setTodayEnabled(boolean enabled) {
        setLineEnabled(todayAction, enabled);
    }

    private void showHome() {
        showingParcours = false;
        setContentView(homeViewport);
    }

    private void showParcours() {
        showingParcours = true;
        setContentView(parcoursScroll);
    }

    private boolean onInAppBack() {
        if (!showingParcours) return false;
        showHome();
        return true;
    }

    @Override protected void onResume() {
        super.onResume();
        prefs = new HifzPrefs(this);
        if (today == null) {
            if (!prefs.universalSetupPending()) recreate();
            return;
        }
        speedStore = new HifzSpeedStore(this);
        if (ledger == null) ledger = new DashboardLedger(this);
        ledger.capture(prefs);
        // The visible Maintien subtitle sits at child 1; update only the
        // original hidden program cue at child 3 when resuming.
        TextView itqanCue = itqanCard != null && itqanCard.getChildCount() > 3
            && itqanCard.getChildAt(3) instanceof TextView
            ? (TextView) itqanCard.getChildAt(3) : null;
        if (itqanCue != null) itqanCue.setText(stabilizationProgramCue());
        if (today != null && geometry != null) {
            refreshAll();
            capHifz.refresh(geometry);
        }
    }

    /** Only change text; retain the original fixed pictogram and click destination. */
    private void refreshItqanCardVocabulary() {
        if(consolidationCard==null || prefs==null) return;
        boolean universal=prefs.universalProfile();
        boolean afterNas=prefs.itqanPostNasMaintenance();
        boolean maintaining=universal?prefs.universalMaintenanceDue(HifzClock.today()):afterNas;
        // Child order: title, subtitle, pictogram, invisible program cue.
        if(itqanCard!=null){
            if(itqanCard.getChildAt(0) instanceof TextView)
                ((TextView)itqanCard.getChildAt(0)).setText(maintaining ? R.string.path_maintain : R.string.path_deepen_short);
            if(itqanCard.getChildCount()>1 && itqanCard.getChildAt(1) instanceof TextView){
                TextView prochain=(TextView)itqanCard.getChildAt(1);
                prochain.setText(R.string.path_maintain_secondary);
                prochain.setVisibility(universal || afterNas ? View.GONE : View.VISIBLE);
            }
            itqanCard.setContentDescription(universal
                ? getString(maintaining ? R.string.setup_maintenance : R.string.setup_deep)
                : afterNas ? getString(R.string.path_maintain) + " · " + getString(R.string.maintenance_cue)
                    : getString(R.string.path_historical_itqan));
        }
        if(consolidationCard.getChildAt(0) instanceof TextView)
            ((TextView)consolidationCard.getChildAt(0)).setText(R.string.path_consolidate);
        String subtitle=getString(afterNas?R.string.path_masked_weekly_maintenance:R.string.study_itqan_review);
        if(consolidationCard.getChildCount()>3 && consolidationCard.getChildAt(3) instanceof TextView)
            ((TextView)consolidationCard.getChildAt(3)).setText(subtitle);
        consolidationCard.setContentDescription(getString(R.string.path_consolidate)+" · "+subtitle);
    }

    private void refreshAll() { refreshItqanCardVocabulary(); refreshBacklog(); refreshQuickAccessCadenceGating(); refreshDashboard(); refreshToday(); refreshRecentSabqiAdvisory(); refreshStabilizationPosition(); }

    /** BOOX-only compact text cue; never another oversized competing pictogram. */
    private TextView backlogRow() {
        TextView view=Ui.bookText(this,"",17f,true);
        view.setTextColor(Ui.INK);
        view.setPadding(Ui.dp(this,8),Ui.dp(this,12),Ui.dp(this,8),Ui.dp(this,12));
        view.setMinimumHeight(Ui.dp(this,52));
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_hifz_catchup_clock,0,0,0);
        view.setCompoundDrawablePadding(Ui.dp(this,8));
        view.setVisibility(View.GONE);
        view.setOnClickListener(v->showBacklog());
        return view;
    }

    private void refreshBacklog() {
        if(geometry==null)return;
        backlogPending=HifzBacklog.pending(prefs,ledger,HifzClock.today(),effectiveLearningDaysPerWeek());
        int count=HifzBacklog.lateCount(backlogPending,HifzClock.today());
        String summary=getResources().getQuantityString(R.plurals.path_missed_sessions,count,count);
        for(TextView label:new TextView[]{backlogHomeRow,backlogParcoursRow}) {
            if(label==null)continue;
            // The home has no missed-session counter: the next lesson simply shifts.
            if(label==backlogHomeRow) {
                label.setVisibility(View.GONE);
                label.setText("");
                label.setContentDescription("");
                continue;
            }
            label.setVisibility(count==0?View.GONE:View.VISIBLE);
            label.setText(count==0?"":summary);
            label.setContentDescription(getString(R.string.programme_feedback_missed_access, summary));
        }
    }

    private void showBacklog() {
        int overdue=HifzBacklog.lateCount(backlogPending,HifzClock.today());
        if(overdue==0)return;
        // Historical misses are attendance facts, not actionable extra sessions.
        // A missed family remains at its physical cursor until its next own weekday.
        int visible=Math.min(overdue,24);
        StringBuilder details=new StringBuilder(
            getString(R.string.programme_feedback_missed_explanation) + "\n\n");
        for(int i=0;i<visible;i++) {
            HifzBacklog.Due missed=backlogPending.get(i);
            details.append(CalendarText.date(this, missed.date)).append(" · ").append(modeTitle(missed.mode))
                .append(" · ").append(getString(R.string.programme_feedback_missed_status)).append('\n');
        }
        if (overdue > visible) details.append(getString(R.string.programme_feedback_missed_remaining, overdue - visible));
        new android.app.AlertDialog.Builder(this)
            .setTitle(getResources().getQuantityString(R.plurals.path_missed_sessions, overdue, overdue))
            .setMessage(details.toString())
            .setPositiveButton(R.string.ui_close,null).show();
    }

    /** The original hidden state cue, never the visible Maintien subtitle. */
    private TextView hiddenItqanProgramCue() {
        return itqanCard != null && itqanCard.getChildCount() > 3
            && itqanCard.getChildAt(3) instanceof TextView
            ? (TextView) itqanCard.getChildAt(3) : null;
    }

    /** Describes the selected weekly plan, never a stale fixed 22-line budget. */
    private String stabilizationProgramCue() {
        return prefs.itqanPostNasMaintenance() ? getString(R.string.programme_feedback_juz_visible)
            : getString(R.string.programme_feedback_page_week);
    }

    /** Option 7B: where the Stabilisation rotation stands, e.g. "Hizb 52 · 3/61 séances". */
    private void refreshStabilizationPosition() {
        TextView cue = hiddenItqanProgramCue();
        if (cue == null || geometry == null) return;
        // The Parcours menu contains navigation labels, not engine diagnostics.
        // Position, cursor, repetitions and block geometry stay inside Itqan.
        cue.setText(stabilizationProgramCue());
        // Keep the full live programme accessible without overcrowding the visible subtitle.
        itqanCard.setContentDescription(
            getString(prefs.itqanPostNasMaintenance() ? R.string.path_maintain : R.string.session_feedback_stabilisation)
                + " · " + cue.getText()
                + (prefs.itqanPostNasMaintenance() ? "" : " · " + getString(R.string.programme_feedback_later_maintenance)));
    }

    /**
     * Apprentissage/Stabilisation quick-access must respect the weekday-pinned cadence (Settings'
     * configurable Apprentissage-days-per-week split, Mon/Wed/Fri by default) — opening tomorrow's
     * Apprentissage today would let a learner get ahead of the weekly snowball attribution it's
     * built on. Révision/Renforcement/Consolidation stay free since they need to be
     * testable/catchable-up any day.
     */
    /** P4: the Roadmap's own automatic ratio for today, when active, otherwise the user's manual
     *  learningDaysPerWeek setting — see HifzPrefs.currentRoadmapDecision for exactly when the
     *  automatic ratio applies (Phase.CURRENT only, for now). */
    private int effectiveLearningDaysPerWeek() {
        RoadmapPolicy.Decision decision = geometry != null ? prefs.currentRoadmapDecision(geometry) : null;
        return decision != null ? decision.learningDays : prefs.learningDaysPerWeek();
    }

    private void refreshQuickAccessCadenceGating() {
        if (geometry == null) return;
        LocalDate today=HifzClock.today();
        // Only today's unvalidated own-family slot is actionable. A skipped
        // Tuesday never steals Wednesday Sabqi or adds a Thursday catch-up.
        HifzBacklog.Due slot=HifzBacklog.onDate(backlogPending,today);
        setLineEnabled(sabqiQuickAccess,slot!=null && HifzSessionActivity.SABQI.equals(slot.mode));
        setLineEnabled(itqanQuickAccess,slot!=null && HifzSessionActivity.ITQAN.equals(slot.mode));
    }

    private void showRevisionSelector() {
        showRevisionSelector(false);
    }

    private void showRevisionSelector(boolean includePassive) {
        if (prefs.universalProfile() && !prefs.hasUniversalReviewMaterial()) {
            showSetupMessage(R.string.setup_no_review);
            return;
        }
        RevisionSelector.show(this, prefs, geometry, speedStore, includePassive, new RevisionSelector.Choice() {
            @Override public void openActiveRevision(ActiveReviewSlots.Slot slot) { openMode(slot.mode); }
            @Override public void openPassiveRevision() { openMode(HifzSessionActivity.MURAJAAH); }
        });
    }

    private void showFragilityQueue(){
        try{
            ActiveReviewSlots slots=prefs.activeReviewSlots();
            LocalDate date=HifzClock.today();
            ActiveReviewCorrectionStore.State manual=slots.manualCorrection().pending();
            if(manual!=null){
                openManualFragility(manual.page());
                return;
            }
            // A real open correction must be resumed, not duplicated by a second reader.
            for(ActiveReviewSlots.Slot slot:ActiveReviewSlots.Slot.values()){
                LocalDate resume=slots.dateToResume(date,slot);
                if(slots.correction(resume,slot).pending()!=null){
                    openMode(slot.mode);
                    return;
                }
            }
            List<Integer> pages = FragilityQueuePolicy.merge(
                slots.correction(date, ActiveReviewSlots.Slot.MORNING).queuedPages(),
                prefs.weakVersePages(geometry));
            android.app.AlertDialog.Builder dialog=new android.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.home_fragility_queue,pages.size())).setNegativeButton(R.string.ui_close,null);
            if(pages.isEmpty())dialog.setMessage(R.string.home_fragility_queue_empty);
            else{
                String[] labels=new String[pages.size()];
                for(int i=0;i<pages.size();i++)labels[i]=getString(R.string.home_fragility_page,pages.get(i));
                dialog.setItems(labels,(d,i)->openManualFragility(pages.get(i)));
            }
            dialog.show();
        }catch(RuntimeException invalid){
            new android.app.AlertDialog.Builder(this).setTitle(R.string.fragility_title)
                .setMessage(R.string.home_fragility_queue_error)
                .setPositiveButton(R.string.ui_close,null).show();
        }
    }

    private void openManualFragility(int page){
        startActivity(new Intent(this,HifzSessionActivity.class)
            .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.MURAJAAH_ACTIVE)
            .putExtra(HifzSessionActivity.EXTRA_FRAGILITY_PAGE,page));
    }

    private void openMode(String mode) { openMode(mode,HifzClock.today()); }

    private void openMode(String mode,LocalDate scheduledDate) {
        if (prefs.isJoker(HifzClock.today()) && JokerSessionPolicy.suspended(mode)) {
            new android.app.AlertDialog.Builder(this).setTitle(R.string.joker_title)
                .setMessage(R.string.joker_suspended).setPositiveButton(R.string.ui_close,null).show();
            return;
        }
        if (prefs.universalProfile() && HifzSessionActivity.SABQI.equals(mode)
                && prefs.sabqiLinesRemaining(geometry)==0) {
            showSetupMessage(R.string.setup_no_lesson);
            return;
        }
        if (prefs.universalProfile() && HifzSessionActivity.ITQAN.equals(mode)
                && !prefs.universalItqanAvailable(scheduledDate, geometry)) {
            showSetupMessage(R.string.setup_no_itqan);
            return;
        }
        if (HifzSessionActivity.SABQI.equals(mode) || HifzSessionActivity.ITQAN.equals(mode)) {
            // Date/weekday and durable completion receipts gate real work;
            // old misses stay recorded but do not authorize retroactive credits.
            LocalDate today=HifzClock.today();
            List<HifzBacklog.Due> slots=HifzBacklog.pending(prefs,ledger,
                today,effectiveLearningDaysPerWeek());
            HifzBacklog.Due slot=HifzBacklog.onDate(slots,today);
            if(slot==null || !slot.mode.equals(mode)
                    || !today.equals(scheduledDate)) {
                new android.app.AlertDialog.Builder(this).setTitle(R.string.home_unscheduled_title)
                    .setMessage(R.string.home_unscheduled_body)
                    .setPositiveButton(R.string.ui_close,null).show();
                return;
            }
        }
        Intent intent=new Intent(this,HifzSessionActivity.class).putExtra(HifzSessionActivity.EXTRA_MODE,mode);
        if(scheduledDate!=null)intent.putExtra(HifzSessionActivity.EXTRA_SCHEDULED_DATE,scheduledDate.toString());
        if(ActiveReviewSlots.Slot.fromMode(mode)!=null)
            startActivityForResult(intent,ACTIVE_REVIEW_CONTINUATION);
        else startActivity(intent);
    }

    private static final int ACTIVE_REVIEW_CONTINUATION=1724;

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=ACTIVE_REVIEW_CONTINUATION||resultCode!=RESULT_OK||data==null||geometry==null)return;
        LocalDate current=HifzClock.today();
        if(!current.toString().equals(data.getStringExtra(HifzSessionActivity.EXTRA_FINISHED_ACTIVE_DATE)))return;
        String slotName=data.getStringExtra(HifzSessionActivity.EXTRA_FINISHED_ACTIVE_SLOT);
        ActiveReviewSlots.Slot slot;
        if("MORNING".equals(slotName))slot=ActiveReviewSlots.Slot.MORNING;
        else if("EVENING".equals(slotName))slot=ActiveReviewSlots.Slot.EVENING;
        else return;
        try{
            prefs=new HifzPrefs(this);
            ledger.capture(prefs);
            ActiveReviewSlots reviews=prefs.activeReviewSlots();
            if(reviews.receipt(current,slot)==null||reviews.correctionPending(current,slot))return;
            // Reuse the real day planner, never open a different half-day or
            // bypass the existing prerequisite for a snowball session.
            List<TodaySession> rows=todaySessions(current,null,null);
            for(TodaySession row:rows){
                if(!row.done&&!row.waiting
                        &&current.equals(row.scheduled)&&isSameSlotContinuation(slot,row.mode)){
                    openMode(row.mode,row.scheduled);
                    return;
                }
            }
        }catch(RuntimeException unavailable){
            android.util.Log.w("QuranHifz","Next activity unavailable; receipts retained",unavailable);
        }
    }

    static boolean isSameSlotContinuation(ActiveReviewSlots.Slot slot,String mode){
        if(slot==ActiveReviewSlots.Slot.MORNING)
            return HifzSessionActivity.SABQI.equals(mode)||HifzSessionActivity.ITQAN.equals(mode)
                ||HifzSessionActivity.LEARNING_FINAL.equals(mode);
        return slot==ActiveReviewSlots.Slot.EVENING
            &&(HifzSessionActivity.LEARNING_CONSOLIDATION.equals(mode)
                ||HifzSessionActivity.RECENT_SABQI_REVIEW.equals(mode)
                ||HifzSessionActivity.CONSOLIDATION_FINAL.equals(mode));
    }

    private boolean modeComplete(LocalDate date,String mode){
        return ledger.find(date,mode)!=null;
    }

    /**
     * Reported directly: these two direct-access tiles always opened the non-graduating evening
     * snowball review (LEARNING_CONSOLIDATION/RECENT_SABQI_REVIEW), even on the Sunday the real
     * finale (LEARNING_FINAL/CONSOLIDATION_FINAL — the only thing that ever graduates material to
     * Acquis and unlocks it for Révision passive) is due. A learner using these shortcuts instead of
     * "Aujourd'hui" could complete every review faithfully and still never graduate a single line,
     * with no error or warning — confirmed on a live export where recentSabqi/promotedRanges had
     * accumulated unpromoted material since day one. Mirror nextMode's own Sunday-due check so
     * these shortcuts reach the same finale "Aujourd'hui" would have sequenced them into.
     */
    private String renforcementQuickAccessMode(){
        LocalDate today=HifzClock.today();
        if(prefs.unfinishedConsolidationSessionDate(
                ConsolidationCycleEngine.Family.LEARNING,"learning-")!=null)
            return HifzSessionActivity.LEARNING_CONSOLIDATION;
        if(prefs.unfinishedConsolidationSessionDate(
                ConsolidationCycleEngine.Family.LEARNING,"learning-final-")!=null)
            return HifzSessionActivity.LEARNING_FINAL;
        CadenceAction action=WeeklyProgramPolicy.actionFor(prefs,today,effectiveLearningDaysPerWeek());
        return today.getDayOfWeek()==DayOfWeek.SUNDAY && !learningFinalResolved(today)
            ? HifzSessionActivity.LEARNING_FINAL : HifzSessionActivity.LEARNING_CONSOLIDATION;
    }

    /** See renforcementQuickAccessMode: the Consolidation-track counterpart. */
    private String consolidationQuickAccessMode(){
        LocalDate today=HifzClock.today();
        if(prefs.unfinishedConsolidationSessionDate(
                ConsolidationCycleEngine.Family.STABILIZATION,"stabilization-final-")!=null)
            return HifzSessionActivity.CONSOLIDATION_FINAL;
        // A previously OPEN ×7 evening outranks starting a NEW Sunday finale.
        // Direct access cannot silently bypass the evening's earned receipt.
        // HifzSessionActivity restores that evening's original frozen date.
        if(prefs.unfinishedConsolidationSessionDate(
                ConsolidationCycleEngine.Family.STABILIZATION,"stabilization-")!=null)
            return HifzSessionActivity.RECENT_SABQI_REVIEW;
        // The maintenance tile must lead to the hizb ×3, not a non-existent
        // post-An-Nās Consolidation finale. Existing pre-An-Nās OPEN finals
        // were checked above and always retain their original date/protocol.
        if(prefs.itqanPostNasMaintenance())return HifzSessionActivity.RECENT_SABQI_REVIEW;
        CadenceAction action=WeeklyProgramPolicy.actionFor(prefs,today,effectiveLearningDaysPerWeek());
        return today.getDayOfWeek()==DayOfWeek.SUNDAY && !prefs.itqanPostNasMaintenance()
                && !consolidationFinalResolved(today)
            ? HifzSessionActivity.CONSOLIDATION_FINAL : HifzSessionActivity.RECENT_SABQI_REVIEW;
    }

    /**
     * A past Sunday's weekly snowball final review can never be caught up later — by the time it
     * would be revisited, the accumulator has already rolled to a new week — so once a Sunday is
     * no longer today it is treated as satisfied rather than stalling every later cadence day.
     */
    /** Recommended Sunday contains finals only; no seventh ordinary lesson. */
    private boolean recommendedSunday(LocalDate date) {
        return date.getDayOfWeek()==DayOfWeek.SUNDAY
            && prefs.weeklyProgramFor(date)!=HifzPrefs.WeeklyProgram.CLASSIC;
    }

    private boolean cadenceComplete(LocalDate date){
        if(prefs.isJoker(date))return true;
        if(recommendedSunday(date)){
            // Sunday is reserved for finals; a missed ordinary Sunday Itqan must
            // not keep Monday's six-day calendar in backlog forever.
            return !date.equals(HifzClock.today())
                || (learningFinalResolved(date)
                    && (prefs.itqanPostNasMaintenance() || consolidationFinalResolved(date)));
        }
        CadenceAction action=WeeklyProgramPolicy.actionFor(prefs,date,effectiveLearningDaysPerWeek());
        switch(action){
            case LEARNING:return modeComplete(date,HifzSessionActivity.SABQI);
            case STABILIZATION:return prefs.weeklyItqanPageClosed(date) || modeComplete(date,HifzSessionActivity.ITQAN);
            case REVISION:
                if(!date.equals(HifzClock.today()))return true;
                return learningFinalResolved(date)
                    && (prefs.itqanPostNasMaintenance() || consolidationFinalResolved(date));
            default:return false;
        }
    }

    private ScheduledCadence nextDueCadence(LocalDate todayDate){
        // Follow the real calendar, NOT the oldest historical missed date.
        // Each family carries its physical cursor forward into its next eligible
        // slot; today's receipt is dated today. Sunday finals can therefore
        // legitimately contain fewer than 15 Sabqi or 22 Itqān weekly lines.
        if(todayDate.isBefore(prefs.programStartDate()) || cadenceComplete(todayDate))return null;
        return WeeklyProgramPolicy.nextDue(prefs,todayDate,todayDate,
            java.util.Collections.emptySet(),effectiveLearningDaysPerWeek());
    }

    /** Done, or nothing to review this week (rare, e.g. a brand-new install's first week). */
    private boolean learningFinalResolved(LocalDate date){
        return date.toString().equals(prefs.lastLearningConsolidationDate())
            || prefs.learningSnowballFinalUnits(date).isEmpty();
    }

    private boolean consolidationFinalResolved(LocalDate date){
        return date.toString().equals(prefs.lastRecentSabqiReviewDate())
            || prefs.stabilizationSnowballFinalUnits(date).isEmpty();
    }

    /** Evening Renforcement and Consolidation never re-schedule the morning revisions. */
    private String eveningLearningMode(LocalDate today){
        if(prefs.isJoker(today))return null;
        return prefs.snowballEveningPending(ConsolidationCycleEngine.Family.LEARNING,today)
            ?HifzSessionActivity.LEARNING_CONSOLIDATION:null;
    }

    private String eveningStabilizationMode(LocalDate today){
        if(prefs.isJoker(today))return null;
        return prefs.snowballEveningPending(ConsolidationCycleEngine.Family.STABILIZATION,today)
            ?HifzSessionActivity.RECENT_SABQI_REVIEW:null;
    }

    private String nextMode(ScheduledCadence due){
        consolidationNeedsAttention=false;
        learningConsolidationNeedsAttention=false;
        try{
            return computeNextMode(due);
        }catch(RuntimeException error){
            consolidationNeedsAttention=true;
            learningConsolidationNeedsAttention=true;
            android.util.Log.e("QuranHifz","Unable to evaluate next Hifz mode",error);
            return null;
        }
    }

    private String computeNextMode(ScheduledCadence due){
        LocalDate today=HifzClock.today();
        ActiveReviewSlots reviews=prefs.activeReviewSlots();
        if (prefs.universalProfile() && !prefs.hasUniversalReviewMaterial()) {
            if (due != null) return nextCadenceMode(due.getScheduledDate(), today, due.getAction());
            return eveningLearningMode(today);
        }
        if (reviews.receipt(today,ActiveReviewSlots.Slot.MORNING)==null) {
            // A skipped morning has no draft. If the evening was already
            // started instead, Continue must reopen that reserved passage,
            // not lead into a blocked new morning session.
            if (reviews.draft(today,ActiveReviewSlots.Slot.MORNING)==null
                    && reviews.draft(today,ActiveReviewSlots.Slot.EVENING)!=null
                    && reviews.receipt(today,ActiveReviewSlots.Slot.EVENING)==null && reviews.scheduled(today,ActiveReviewSlots.Slot.EVENING))
                return ActiveReviewSlots.Slot.EVENING.mode;
            return ActiveReviewSlots.Slot.MORNING.mode;
        }
        if (reviews.correctionPending(today, ActiveReviewSlots.Slot.MORNING))
            return ActiveReviewSlots.Slot.MORNING.mode;
        if (reviews.receipt(today, ActiveReviewSlots.Slot.EVENING) != null
                && reviews.correctionPending(today, ActiveReviewSlots.Slot.EVENING))
            return ActiveReviewSlots.Slot.EVENING.mode;
        if (due!=null) {
            String lesson=nextCadenceMode(due.getScheduledDate(),today,due.getAction());
            if(lesson!=null) {
                if ((HifzSessionActivity.LEARNING_CONSOLIDATION.equals(lesson)
                        || HifzSessionActivity.RECENT_SABQI_REVIEW.equals(lesson)
                        || HifzSessionActivity.CONSOLIDATION_FINAL.equals(lesson))
                        && reviews.receipt(today,ActiveReviewSlots.Slot.EVENING)==null && reviews.scheduled(today,ActiveReviewSlots.Slot.EVENING))
                    return ActiveReviewSlots.Slot.EVENING.mode;
                return lesson;
            }
        } else {
            CadenceAction action=WeeklyProgramPolicy.actionFor(prefs,today,effectiveLearningDaysPerWeek());
            String evening=action==CadenceAction.LEARNING?eveningLearningMode(today)
                :action==CadenceAction.STABILIZATION?eveningStabilizationMode(today):null;
            if(evening!=null) return reviews.scheduled(today,ActiveReviewSlots.Slot.EVENING)&&reviews.receipt(today,ActiveReviewSlots.Slot.EVENING)==null
                ?ActiveReviewSlots.Slot.EVENING.mode:evening;
        }
        return reviews.scheduled(today,ActiveReviewSlots.Slot.EVENING)&&reviews.receipt(today,ActiveReviewSlots.Slot.EVENING)==null
            ?ActiveReviewSlots.Slot.EVENING.mode:null;
    }

    private String nextCadenceMode(LocalDate date,LocalDate today,CadenceAction action){
        if(prefs.isJoker(today) || prefs.isJoker(date))return null;
        boolean isToday=date.equals(today);
        if (recommendedSunday(date) || action==CadenceAction.REVISION) {
            if (!isToday) return null;
            if(!learningFinalResolved(today))return HifzSessionActivity.LEARNING_FINAL;
            if(!prefs.itqanPostNasMaintenance() && !consolidationFinalResolved(today))
                return HifzSessionActivity.CONSOLIDATION_FINAL;
            return null;
        }
        switch(action){
            case LEARNING:
                if (prefs.universalProfile() && prefs.sabqiLinesRemaining(geometry)==0)
                    return isToday?eveningLearningMode(today):null;
                if(!modeComplete(date,HifzSessionActivity.SABQI))return HifzSessionActivity.SABQI;
                return isToday?eveningLearningMode(today):null;
            case STABILIZATION:
                if (prefs.universalProfile() && !prefs.universalItqanAvailable(date, geometry))
                    return isToday?eveningStabilizationMode(today):null;
                if(prefs.weeklyItqanPageClosed(date))return null;
                if(!modeComplete(date,HifzSessionActivity.ITQAN))return HifzSessionActivity.ITQAN;
                return isToday?eveningStabilizationMode(today):null;
            default:return null;
        }
    }

    private static boolean isTodayAnchoredMode(String mode){
        return HifzSessionActivity.RECENT_SABQI_REVIEW.equals(mode)
            ||HifzSessionActivity.LEARNING_CONSOLIDATION.equals(mode)
            ||HifzSessionActivity.CONSOLIDATION_FINAL.equals(mode)
            ||HifzSessionActivity.LEARNING_FINAL.equals(mode)
            ||HifzSessionActivity.MURAJAAH.equals(mode)
            ||ActiveReviewSlots.Slot.fromMode(mode)!=null;
    }

    private void openToday() {
        LocalDate current=HifzClock.today();
        if(prefs.isJoker(current)){
            List<TodaySession> rows=todaySessions(current,nextMode(null),current);
            if(rows.isEmpty()) new android.app.AlertDialog.Builder(this).setTitle(R.string.joker_title)
                .setMessage(R.string.joker_suspended).setPositiveButton(R.string.ui_close,null).show();
            else showTodayWindow(rows);
            return;
        }
        // Frozen prior-day work is always accessible, even if a cadence check fails.
        // This allows the 25 October Sunday finals to be resumed on Monday 26 without
        // overwriting their original dated receipts or forcing an unrelated lesson.
        List<TodaySession> unfinished=unfinishedWeekendSessions(current);
        if(!unfinished.isEmpty()) {
            try {
                for(TodaySession row:todaySessions(current,null,null))
                    addToday(unfinished,row.label,row.mode,row.scheduled,row.done,null);
            } catch(RuntimeException unavailable) {
                android.util.Log.w("QuranHifz","Today's preview unavailable during frozen recovery",unavailable);
            }
            showTodayWindow(unfinished);
            return;
        }
        ScheduledCadence due=nextDueCadence(current);
        String mode=nextMode(due);
        if(consolidationNeedsAttention||learningConsolidationNeedsAttention){
            startActivity(new Intent(this,SettingsActivity.class));
            return;
        }
        // A fully validated day must remain inspectable: the old disabled “Programme à jour”
        // prevented the learner from seeing the real session list and times afterwards.
        if(mode==null){
            List<TodaySession> completed;
            try { completed=todaySessions(current,null,null); }
            catch(RuntimeException error){ completed=new ArrayList<>(); }
            if(completed.isEmpty()){
                new android.app.AlertDialog.Builder(this).setTitle(R.string.calendar_today)
                    .setMessage(R.string.calendar_no_session).setPositiveButton(R.string.ui_close,null).show();
            }else showTodayWindow(completed);
            return;
        }
        LocalDate scheduled=isTodayAnchoredMode(mode)?current:due.getScheduledDate();
        List<TodaySession> sessions;
        try{ sessions=todaySessions(current,mode,scheduled); }
        catch(RuntimeException error){ sessions=new ArrayList<>(); }
        // Always show the destination before navigating, even for a single session.
        if(sessions.isEmpty()){
            new android.app.AlertDialog.Builder(this).setTitle(R.string.calendar_today)
                .setMessage(R.string.calendar_no_available).setPositiveButton(R.string.ui_close,null).show();
            return;
        }
        showTodayWindow(sessions);
    }

    /** Incomplete dated sessions remain open across Sunday/Monday boundaries.
     * This is navigation only: no new credit, replay, migration or week replan.
     * Finale Itqan is shown after the regime switch ONLY if already frozen OPEN. */
    private List<TodaySession> unfinishedWeekendSessions(LocalDate today) {
        ArrayList<TodaySession> out=new ArrayList<>();
        if(prefs.isJoker(today))return out; // defer rather than delete frozen prior work
        String learningEvening=prefs.unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.LEARNING,"learning-");
        if(learningEvening!=null) {
            LocalDate dated=LocalDate.parse(learningEvening);
            if(!dated.isAfter(today))
                addToday(out,"Reprendre Renforcement Sabqi du "+dated+" · soir",
                    HifzSessionActivity.LEARNING_CONSOLIDATION,dated,false,null,ActiveReviewSlots.Slot.EVENING,false);
        }
        // A frozen Itqan evening has its own slot and original calendar date,
        // just like Renforcement Sabqi. Without this entry, "Aujourd'hui"
        // silently hides it after midnight even though tapping the separate
        // Consolidation tile can still reopen it. Keep the original date and
        // do NOT replan, auto-close or award repetitions.
        String itqanEvening=prefs.unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.STABILIZATION,"stabilization-");
        if(itqanEvening!=null) {
            LocalDate dated=LocalDate.parse(itqanEvening);
            if(!dated.isAfter(today))
                addToday(out,"Reprendre Consolidation Itqān du "+dated+" · soir",
                    HifzSessionActivity.RECENT_SABQI_REVIEW,dated,false,null,ActiveReviewSlots.Slot.EVENING,false);
        }
        String sabqiFinal=prefs.unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.LEARNING,"learning-final-");
        if(sabqiFinal!=null) {
            LocalDate dated=LocalDate.parse(sabqiFinal);
            if(!dated.isAfter(today))
                addToday(out,"Reprendre finale Sabqi du "+dated+" · matin",
                    HifzSessionActivity.LEARNING_FINAL,dated,false,null,ActiveReviewSlots.Slot.MORNING,false);
        }
        String itqanFinal=prefs.unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.STABILIZATION,"stabilization-final-");
        if(itqanFinal!=null) {
            LocalDate dated=LocalDate.parse(itqanFinal);
            if(!dated.isAfter(today))
                addToday(out,"Reprendre finale Itqān du "+dated+" · soir",
                    HifzSessionActivity.CONSOLIDATION_FINAL,dated,false,null,ActiveReviewSlots.Slot.EVENING,false);
        }
        // Non-crediting cumulative recall survives day changes and process death.
        // It never replaces an unfinished original Sunday finale.
        // A detached legacy test/navigation shell has no Android Context;
        // the historical finals must not depend on this optional read-only queue.
        if(postFinalStore!=null)for(String family:new String[]{
                PostFinalRecallStore.SABQI,PostFinalRecallStore.ITQAN}){
            PostFinalRecallStore.Review recall=postFinalStore.nextReadyFor(family,
                prefs.lastLearningConsolidationDate(),prefs.lastRecentSabqiReviewDate());
            if(recall==null||LocalDate.parse(recall.date).isAfter(today))continue;
            out.add(new TodaySession("Lecture cumulative "
                +(PostFinalRecallStore.SABQI.equals(family)?"Sabqi":"Itqān")
                +" · "+(recall.position+1)+"/"+recall.total+" · masquée",
                HifzSessionActivity.POST_FINAL_RECALL,LocalDate.parse(recall.date),
                false,false,family,null,false));
        }
        // The learning final may have been BLOCKED before it could open. Give
        // access to the actual preceding Sunday rather than silently dropping
        // the ungraduated lines on Monday. Do not create a new Itqan final here.
        LocalDate sunday=prefs.pendingLearningFinalDate(today);
        if(sunday!=null && sunday.isBefore(today) && !sunday.isBefore(prefs.programStartDate())
                && !sunday.toString().equals(prefs.lastLearningConsolidationDate())
                && !prefs.learningSnowballFinalUnits(sunday).isEmpty()) {
            addToday(out,"Finale Sabqi du "+sunday+" · matin",
                HifzSessionActivity.LEARNING_FINAL,sunday,false,null,ActiveReviewSlots.Slot.MORNING,false);
        }
        return out;
    }

    /** One session expected today, as the "Aujourd’hui" window lists it. */
    static final class TodaySession {
        final String label; final String mode; final LocalDate scheduled; final boolean done; final boolean next;
        final String postFinalFamily;
        final ActiveReviewSlots.Slot slot;
        final boolean waiting;
        TodaySession(String label,String mode,LocalDate scheduled,boolean done,boolean next){
            this(label,mode,scheduled,done,next,null,null,false);
        }
        TodaySession(String label,String mode,LocalDate scheduled,boolean done,boolean next,
                String postFinalFamily,ActiveReviewSlots.Slot slot,boolean waiting){
            this.label=label;this.mode=mode;this.scheduled=scheduled;this.done=done;this.next=next;
            this.postFinalFamily=postFinalFamily;
            this.slot=slot;
            this.waiting=waiting;
        }
    }

    /**
     * User decision: "Aujourd’hui" usually holds several expected sessions (morning, evening
     * snowball, Révision active, Révision passive), so it opens a window listing all of them, in the
     * order the day sequences them, each with its state; the next one due is marked. Only
     * today's own cadence is listed (plus an overdue morning, if "Aujourd’hui" points to one).
     */
    private List<TodaySession> todaySessions(LocalDate today,String nextMode,LocalDate nextScheduled){
        ArrayList<TodaySession> out=new ArrayList<>();
        String todayStr=today.toString();
        String eveningLessonDetail=null;
        if(todayRow!=null){
            String planned=todayRow.morning;
            int separator=planned.indexOf(" + ");
            if(separator>=0) eveningLessonDetail=stripDone(compactSession(planned.substring(separator+3)));
        }
        if(nextScheduled!=null&&nextScheduled.isBefore(today)&&!isTodayAnchoredMode(nextMode)){
            out.add(new TodaySession("Report "+nextScheduled+" · "+modeTitle(nextMode),nextMode,nextScheduled,false,true));
        }
        CadenceAction action=WeeklyProgramPolicy.actionFor(prefs,today,effectiveLearningDaysPerWeek());
        ActiveReviewSlots reviews = prefs.activeReviewSlots();
        addActiveReviewToday(out,today,ActiveReviewSlots.Slot.MORNING,reviews,nextMode);
        if(prefs.isJoker(today)){
            addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);
            if(!prefs.universalProfile() || prefs.hasUniversalReviewMaterial())
                addToday(out,getString(R.string.calendar_title_passive),HifzSessionActivity.MURAJAAH,
                    today,modeComplete(today,HifzSessionActivity.MURAJAAH),nextMode);
            return out;
        }
        if(recommendedSunday(today)){
            // No seventh ordinary Itqan lesson on Sunday.
            if(!prefs.learningSnowballFinalUnits(today).isEmpty()||todayStr.equals(prefs.lastLearningConsolidationDate()))
                addToday(out,"Finale Sabqi · matin",HifzSessionActivity.LEARNING_FINAL,
                    today,learningFinalResolved(today),nextMode,ActiveReviewSlots.Slot.MORNING,false);
            addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);
            if(!prefs.itqanPostNasMaintenance()
                    && (!prefs.stabilizationSnowballFinalUnits(today).isEmpty()
                        || todayStr.equals(prefs.lastRecentSabqiReviewDate())))
                addToday(out,"Finale Itqān · soir",HifzSessionActivity.CONSOLIDATION_FINAL,
                    today,consolidationFinalResolved(today),nextMode,ActiveReviewSlots.Slot.EVENING,false);
            return out;
        }
        switch(action){
            case LEARNING:
                if (prefs.universalProfile() && prefs.sabqiLinesRemaining(geometry)==0
                        && !prefs.snowballEveningPending(ConsolidationCycleEngine.Family.LEARNING,today)) {
                    addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);
                    break;
                }
                addToday(out,eveningLessonDetail!=null?eveningLessonDetail:"Apprentissage",HifzSessionActivity.SABQI,today,modeComplete(today,HifzSessionActivity.SABQI),nextMode);
                addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);
                EveningReviewDisplay.Status learningEvening=EveningReviewDisplay.forDay(
                    modeComplete(today,HifzSessionActivity.SABQI),
                    modeComplete(today,HifzSessionActivity.LEARNING_CONSOLIDATION),
                    prefs.snowballEveningPending(ConsolidationCycleEngine.Family.LEARNING,today));
                if(learningEvening!=EveningReviewDisplay.Status.NO_NEW_UNITS)
                    addToday(out,EveningReviewDisplay.learningTodayLabel(learningEvening),
                        HifzSessionActivity.LEARNING_CONSOLIDATION,today,
                        learningEvening==EveningReviewDisplay.Status.COMPLETED,nextMode,null,
                        learningEvening==EveningReviewDisplay.Status.WAITING_FOR_LESSON);
                break;
            case STABILIZATION:
                if(prefs.weeklyItqanPageClosed(today)
                        || prefs.universalProfile() && !prefs.universalItqanAvailable(today, geometry)
                            && !prefs.snowballEveningPending(ConsolidationCycleEngine.Family.STABILIZATION,today)){
                    addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);
                    break;
                }
                addToday(out,eveningLessonDetail!=null?eveningLessonDetail:"Stabilisation",HifzSessionActivity.ITQAN,today,modeComplete(today,HifzSessionActivity.ITQAN),nextMode);
                addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);
                EveningReviewDisplay.Status stabilizationEvening=EveningReviewDisplay.forDay(
                    modeComplete(today,HifzSessionActivity.ITQAN),
                    modeComplete(today,HifzSessionActivity.RECENT_SABQI_REVIEW),
                    prefs.snowballEveningPending(ConsolidationCycleEngine.Family.STABILIZATION,today));
                if(stabilizationEvening!=EveningReviewDisplay.Status.NO_NEW_UNITS)
                    addToday(out,EveningReviewDisplay.stabilizationTodayLabel(stabilizationEvening),
                        HifzSessionActivity.RECENT_SABQI_REVIEW,today,
                        stabilizationEvening==EveningReviewDisplay.Status.COMPLETED,nextMode,null,
                        stabilizationEvening==EveningReviewDisplay.Status.WAITING_FOR_LESSON);
                break;
            case REVISION:
                if(!prefs.learningSnowballFinalUnits(today).isEmpty()||todayStr.equals(prefs.lastLearningConsolidationDate()))
                    addToday(out,"Finale Sabqi · révision par page ×3",HifzSessionActivity.LEARNING_FINAL,today,learningFinalResolved(today),nextMode);
                addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);
                if(!prefs.itqanPostNasMaintenance()
                        && (!prefs.stabilizationSnowballFinalUnits(today).isEmpty()
                            || todayStr.equals(prefs.lastRecentSabqiReviewDate())))
                    addToday(out,"Finale Itqān · révision par page ×3",HifzSessionActivity.CONSOLIDATION_FINAL,today,consolidationFinalResolved(today),nextMode);
                break;
            default:addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);break;
        }
        return out;
    }

    private int revisionCoverageMinutes(){
        return MaintenanceCoveragePolicy.minutes(
            prefs.acquiredLineCountV6(),geometry.lineCount(),speedStore.maintenanceSecondsPerLine());
    }

    private void addActiveReviewToday(List<TodaySession> out,LocalDate today,ActiveReviewSlots.Slot slot,
            ActiveReviewSlots reviews,String nextMode){
        if(!reviews.scheduled(today,slot))return;
        if (prefs.universalProfile() && !prefs.hasUniversalReviewMaterial()) return;
        int minutes=reviews.targetMinutes(today,slot,prefs.activeReviewMinutes(geometry));
        addToday(out,slot.title()+" · "+minutes+" min · Fragilités "+ActiveReviewDurationPolicy.fragilityMinutes(minutes)+" min",
            slot.mode,today,reviews.receipt(today,slot)!=null&&!reviews.correctionPending(today,slot),nextMode,slot,false);
    }

    private void addToday(List<TodaySession> out,String label,String mode,LocalDate scheduled,boolean done,String nextMode){
        addToday(out,label,mode,scheduled,done,nextMode,null,false);
    }

    private void addToday(List<TodaySession> out,String label,String mode,LocalDate scheduled,boolean done,
            String nextMode,ActiveReviewSlots.Slot slot,boolean waiting){
        for(TodaySession existing:out)if(existing.mode.equals(mode))return;
        out.add(new TodaySession(label,mode,scheduled,done,!done&&mode.equals(nextMode),null,slot,waiting));
    }

    private String revisionPassiveDetail(){
        if(todayRow==null||todayRow.morning==null)return "";
        String raw=todayRow.morning;
        int start=raw.indexOf("Révision passive · ");
        if(start<0)return "";
        int afterMinutes=raw.indexOf(" · ",start+"Révision passive · ".length());
        return afterMinutes<0?"":raw.substring(afterMinutes);
    }

    private static String stripDone(String label){
        return label!=null&&label.startsWith("✓ ")?label.substring(2):label;
    }

    private String modeTitle(String mode) {
        if (mode == null) return getString(R.string.today_choose_one);
        if (ActiveReviewSlots.Slot.fromMode(mode) != null || HifzSessionActivity.MURAJAAH_ACTIVE.equals(mode))
            return getString(R.string.path_active_review);
        switch (mode) {
            case HifzSessionActivity.SABQI:
                return getString(R.string.today_sabqi);
            case HifzSessionActivity.ITQAN:
                boolean maintenance = prefs.universalProfile() ? prefs.universalMaintenanceDue(HifzClock.today())
                    : prefs.itqanEntretienActive();
                return getString(maintenance ? R.string.today_itqan_maintenance : R.string.today_itqan_deep);
            case HifzSessionActivity.SABQI_TODAY_REVIEW:
            case HifzSessionActivity.LEARNING_CONSOLIDATION:
                return getString(R.string.path_strengthen);
            case HifzSessionActivity.RECENT_SABQI_REVIEW:
                return getString(R.string.path_consolidate);
            case HifzSessionActivity.LEARNING_FINAL:
                return getString(R.string.today_sabqi_final);
            case HifzSessionActivity.CONSOLIDATION_FINAL:
                return getString(R.string.today_itqan_final);
            case HifzSessionActivity.POST_FINAL_RECALL:
                return getString(R.string.today_cumulative_read);
            case HifzSessionActivity.MURAJAAH:
                return getString(R.string.today_optional_review);
            default:
                return getString(R.string.today_choose_one);
        }
    }

    private String todaySessionDetail(TodaySession session) {
        ActiveReviewSlots.Slot review = ActiveReviewSlots.Slot.fromMode(session.mode);
        if (review != null) {
            int duration = prefs.activeReviewSlots().targetMinutes(session.scheduled, review, prefs.activeReviewMinutes(geometry));
            return getString(R.string.today_review_minutes,duration,ActiveReviewDurationPolicy.fragilityMinutes(duration));
        }
        if (session.scheduled != null && session.scheduled.isBefore(HifzClock.today()))
            return getString(R.string.today_reported_session_date,CalendarText.date(this,session.scheduled));
        String detail = readableScheduleEssentials(session.label);
        if (!hasUsefulSchedulePreview(detail)) return "";
        List<String> rendered = new ArrayList<>();
        for (String token : detail.split(" · ")) {
            String[] words = token.split(" ",2);
            if (words.length == 2 && words[0].matches("\\d{1,6}")) {
                int count = Integer.parseInt(words[0]);
                int format = words[1].startsWith("ligne") ? R.plurals.today_lines
                    : words[1].startsWith("page") ? R.plurals.today_pages : 0;
                rendered.add(format == 0 ? token : getResources().getQuantityString(format,count,count));
            } else if (token.startsWith("séance ")) {
                rendered.add(getString(R.string.today_session_number,words[1]));
            } else if (token.equals("à prévoir selon les acquis")) {
                rendered.add(getString(R.string.today_final_forecast));
            } else if (token.equals("aucun passage admissible")) {
                rendered.add(getString(R.string.today_no_passage));
            } else if (token.equals("par page ×3")) {
                rendered.add(getString(R.string.today_per_page));
            } else if (!token.startsWith("Fragilités ")) {
                rendered.add(token);
            }
        }
        return String.join(" · ",rendered);
    }

    private void showTodayWindow(List<TodaySession> sessions){
        String[] items=new String[sessions.size()];
        for(int i=0;i<items.length;i++){
            TodaySession session=sessions.get(i);
            String slot = session.slot == null ? "" : getString(session.slot == ActiveReviewSlots.Slot.MORNING
                ? R.string.calendar_morning : R.string.calendar_evening)+" · ";
            String detail = todaySessionDetail(session);
            int status = session.waiting ? R.string.today_waiting
                : session.done ? R.string.calendar_done
                : HifzSessionActivity.MURAJAAH.equals(session.mode) ? R.string.today_optional : R.string.calendar_due;
            String marker = session.done ? "✓ " : session.next ? "▸ " : "";
            items[i] = marker+slot+modeTitle(session.mode)+" · "+getString(status)
                +(detail.isEmpty() ? "" : "\n"+detail);
        }
        android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<String>(
            this,android.R.layout.simple_list_item_1,items) {
            @Override public View getView(int position,View convertView,android.view.ViewGroup parent) {
                TextView line=(TextView)super.getView(position,convertView,parent);
                TodaySession session=sessions.get(position);
                int icon=HifzSessionActivity.LEARNING_FINAL.equals(session.mode)
                    ?R.drawable.ic_hifz_final_sabqi
                    :HifzSessionActivity.CONSOLIDATION_FINAL.equals(session.mode)
                    ?R.drawable.ic_hifz_final_itqan:0;
                if(icon!=0) {
                    Drawable picture=getDrawable(icon).mutate();
                    picture.setBounds(0,0,Ui.dp(MainActivity.this,40),Ui.dp(MainActivity.this,40));
                    line.setCompoundDrawablesRelative(picture,null,null,null);
                    line.setCompoundDrawablePadding(Ui.dp(MainActivity.this,12));
                } else line.setCompoundDrawablesRelative(null,null,null,null);
                line.setPadding(Ui.dp(MainActivity.this,16),Ui.dp(MainActivity.this,12),Ui.dp(MainActivity.this,12),Ui.dp(MainActivity.this,12));
                line.setMinHeight(Ui.dp(MainActivity.this,64));
                return line;
            }
        };
        new android.app.AlertDialog.Builder(this)
            .setTitle(R.string.today_choose_one)
            .setAdapter(adapter,(dialog,which)->{
                TodaySession session=sessions.get(which);
                if(session.waiting && !session.done) {
                    new android.app.AlertDialog.Builder(this)
                        .setTitle(R.string.today_waiting)
                        .setMessage(R.string.today_waiting_details)
                        .setPositiveButton(R.string.ui_close,null).show();
                    return;
                }
                if(HifzSessionActivity.POST_FINAL_RECALL.equals(session.mode)
                        && session.postFinalFamily!=null)
                    startActivity(new Intent(this,HifzSessionActivity.class)
                        .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.POST_FINAL_RECALL)
                        .putExtra(HifzSessionActivity.EXTRA_POST_FINAL_FAMILY,session.postFinalFamily));
                else openMode(session.mode,session.scheduled);
            }).show();
    }

    private void refreshToday() {
        GeometryRepository g=geometry;
        if(g==null){setToday("…",todayAction.isEnabled());return;}
        LocalDate current=HifzClock.today();
        if(todayHeading!=null) {
            todayHeading.setText(getString(R.string.today_title)+" · "+CalendarText.dateWithWeekday(this,current,false));
        }
        if(prefs.isJoker(current)){
            setToday(getString(R.string.joker_active),true,R.string.today_show_sessions,false);
            if(todayObjective!=null)todayObjective.setText(getString(R.string.joker_suspended));
            return;
        }
        // A past OPEN finale/renforcement outranks the new day's timetable.
        // Do not redirect the learner into Settings because an old due-day
        // cadence cannot be reconstructed after midnight.
        List<TodaySession> prior=unfinishedWeekendSessions(current);
        if(!prior.isEmpty()) {
            setToday(getString(prior.size() == 1 ? R.string.today_pending_one : R.string.today_pending_multiple),
                true, R.string.today_resume, false);
            if(todayObjective!=null) {
                java.util.LinkedHashSet<String> names=new java.util.LinkedHashSet<>();
                for(TodaySession item:prior) {
                    if(HifzSessionActivity.LEARNING_FINAL.equals(item.mode))names.add(getString(R.string.today_sabqi_final));
                    else if(HifzSessionActivity.CONSOLIDATION_FINAL.equals(item.mode))names.add(getString(R.string.today_itqan_final));
                    else if(HifzSessionActivity.RECENT_SABQI_REVIEW.equals(item.mode))names.add(getString(R.string.calendar_title_consolidate));
                    else if(HifzSessionActivity.POST_FINAL_RECALL.equals(item.mode))
                        names.add(getString(R.string.programme_feedback_recap_masked,
                            PostFinalRecallStore.ITQAN.equals(item.postFinalFamily) ? "Itqān" : "Sabqi"));
                    else names.add(getString(R.string.calendar_title_strengthen));
                }
                todayObjective.setText(getString(R.string.programme_feedback_dates_preserved, android.text.TextUtils.join(" · ", names)));
            }
            return;
        }
        if(current.isBefore(prefs.programStartDate())){
            setToday(getString(R.string.programme_feedback_not_started),false);return;
        }
        ScheduledCadence due=nextDueCadence(current);
        String mode=nextMode(due);
        if(consolidationNeedsAttention||learningConsolidationNeedsAttention){
            setToday(getString(R.string.today_check_consolidation),true,R.string.today_check,false);
            return;
        }
        if(mode==null){
            setToday(getString(R.string.today_up_to_date),true,R.string.today_show_sessions,false);
            return;
        }
        boolean overdue=!isTodayAnchoredMode(mode)&&due!=null&&due.getOverdue();
        String prefix=overdue?getString(R.string.today_deferred_date, CalendarText.date(this,due.getScheduledDate()))+" ":"";
        // A delayed lesson keeps its physical cursor. No fictitious 1/3
        // marker on Home: attendance dates are not learned-unit ordinals.
        setToday(prefix+todaySummary(mode),true,R.string.today_continue,overdue);
        if(todayObjective!=null){
            String description=ActiveReviewSlots.Slot.fromMode(mode)!=null
                ? getString(R.string.study_masked_text)
                : localizedHomePreview(mode);
            todayObjective.setText(description);
            todayObjective.setContentDescription(getString(R.string.home_planned_session_access,description));
        }
    }

    private String todaySummary(String mode) {
        if(HifzSessionActivity.SABQI.equals(mode))return getString(R.string.path_learn);
        if(HifzSessionActivity.ITQAN.equals(mode))return prefs.itqanEntretienActive()
            ? getString(R.string.today_itqan_maintenance) : getString(R.string.today_itqan_deep);
        if(HifzSessionActivity.SABQI_TODAY_REVIEW.equals(mode))return getString(R.string.programme_feedback_review_learning);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.fromMode(mode);
        if(slot!=null)return getString(R.string.path_active_review)+" · "+getString(
            slot==ActiveReviewSlots.Slot.MORNING?R.string.calendar_morning:R.string.calendar_evening);
        if(HifzSessionActivity.MURAJAAH.equals(mode))return getString(R.string.calendar_title_passive);
        if(HifzSessionActivity.LEARNING_CONSOLIDATION.equals(mode)
            ||HifzSessionActivity.LEARNING_FINAL.equals(mode))return getString(R.string.path_strengthen);
        if(HifzSessionActivity.RECENT_SABQI_REVIEW.equals(mode)
            ||HifzSessionActivity.CONSOLIDATION_FINAL.equals(mode))return getString(R.string.path_consolidate);
        return getString(R.string.today_title);
    }

    static String anchoringTodayDetail(HifzPrefs prefs,GeometryRepository geometry){
        if (prefs.usesJuzMaintenance()) return "Maintien · " + JuzMaintenanceStore.CUE;
        AnchoringQueue.Entry entry=prefs.inProgressAnchoringEntry();
        if(entry==null)entry=prefs.currentAnchoringEntry(geometry);
        if(entry==null)return "Stabilisation · aucune unité à stabiliser";
        VerseRef start=GeometryRepository.parseVerse(entry.start),end=GeometryRepository.parseVerse(entry.end);
        ItqanRegimeStore.UnitPlan plan=prefs.itqanUnitPlan(entry);
        int reps=ItqanMaintenancePolicy.totalReps(plan.regime,plan.protocol);
        List<String> owned=prefs.ordinaryItqanLineIds(start,end,geometry);
        if(plan.regime==ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE){
            java.util.LinkedHashSet<Integer> pages=new java.util.LinkedHashSet<>();
            for(GeometryRepository.LineMeta line:geometry.linesForExactIds(owned))pages.add(line.page);
            return "Stabilisation · "+shortRange(start,end)+" · "+pages.size()+" pages · ×"+reps+" répétitions";
        }
        List<StabilizationHalfPagePolicy.Unit> planned=StabilizationHalfPagePolicy.planPage(
            geometry.linesForExactIds(owned));
        int blocks=Math.max(1,planned.size());
        if(planned.isEmpty())return "Stabilisation · "+shortRange(start,end)+" · ×"+reps;
        if(blocks<=1)return "Stabilisation · "+QuranSurahNames.block(geometry,planned.get(0).lineIds,shortRange(start,end))+" · ×"+reps;
        int block=Math.max(0,Math.min(prefs.itqanBlockIndex(),blocks-1));
        return "Stabilisation · bloc "+(block+1)+"/"+blocks+" · "+QuranSurahNames.block(geometry,planned.get(block).lineIds,shortRange(start,end))+" · ×"+reps;
    }

    private void refreshRecentSabqiAdvisory() {
        if(recentSabqiAdvisory==null || geometry==null)return;
        // An overdue Sunday must NOT be counted as earned. Previously worked but
        // unpromoted physical blocks remain in extended history until a verified finale.
        boolean learning=!prefs.learningSnowballFinalUnits(HifzClock.today()).isEmpty();
        boolean historicalItqanFinal=prefs.unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.STABILIZATION,"stabilization-final-")!=null;
        boolean stabilization=(!prefs.itqanPostNasMaintenance() || historicalItqanFinal)
            && !prefs.stabilizationSnowballFinalUnits(HifzClock.today()).isEmpty();
        if(!learning && !stabilization) {
            recentSabqiAdvisory.setText("");
            recentSabqiAdvisory.setVisibility(View.GONE);
            return;
        }
        boolean sunday=HifzClock.today().getDayOfWeek()==DayOfWeek.SUNDAY;
        String families = learning && stabilization ? getString(R.string.programme_feedback_advisory_both)
            : learning ? "Sabqi" : "Itqān";
        recentSabqiAdvisory.setText(getString(sunday ? R.string.programme_feedback_advisory_today
            : R.string.programme_feedback_advisory_sunday, families));
        recentSabqiAdvisory.setVisibility(View.VISIBLE);
    }

    /**
     * The selected plan must be visible AND directly selectable on the week.
     * Never switch the learner's Hifz cadence silently or rewrite past dates.
     * HifzPrefs records an effective-dated transition without changing credits.
     */
    private void chooseWeeklyProgram() {
        HifzPrefs.WeeklyProgram[] options={
            HifzPrefs.WeeklyProgram.MANUAL_SEVEN,HifzPrefs.WeeklyProgram.RECOMMENDED
        };
        // "Manuel" selects only a NUMBER of days via Settings, not weekday positions.
        String[] labels={
            getString(R.string.programme_feedback_manual_days),
            getString(R.string.calendar_program_default)
        };
        int current=prefs.weeklyProgramMode()==options[1]?1:0;
        new android.app.AlertDialog.Builder(this)
            .setTitle(R.string.programme_feedback_weekly_title)
            .setSingleChoiceItems(labels,current,(dialog,which)->{
                dialog.dismiss();
                if(options[which]==prefs.weeklyProgramMode())return;
                new android.app.AlertDialog.Builder(this)
                    .setTitle(R.string.programme_feedback_weekly_change)
                    .setMessage(R.string.programme_feedback_weekly_change_explanation)
                    .setNegativeButton(R.string.programme_feedback_cancel,null)
                    .setPositiveButton(R.string.programme_feedback_confirm,(yes,button)->{
                        if(prefs.setWeeklyProgramMode(options[which])) refreshAll();
                        else Ui.showFatal(this,getString(R.string.programme_feedback_weekly_save_error));
                    }).show();
            }).setNegativeButton(R.string.ui_close,null).show();
    }

    /** Seven-day interactive rail, with one readable day instead of seven stacked lists. */
    private void refreshDashboard() {
        if (dashboard == null || geometry == null) return;
        dashboard.removeAllViews();
        if (dashboardTitle != null) dashboardTitle.setText(
            wideBoox()?R.string.calendar_cycle_seven:R.string.calendar_next_seven);
        List<WeeklyDashboardPlanner.Row> rows;
        try {
            rows = new WeeklyDashboardPlanner(prefs, geometry, ledger, speedStore).week(HifzClock.today());
            todayRow = rows.isEmpty() ? null : rows.get(0);
        } catch (RuntimeException error) {
            todayRow = null;
            weekRows = new ArrayList<>();
            // The real weekly projection can fail for one historical OPEN finale
            // or an unusually disjoint revision cursor. Never hide all seven dates.
            // The fallback is purely navigational; it credits and schedules nothing.
            android.util.Log.e("QuranHifz","Read-only weekly projection failed",error);
            rows = new ArrayList<>();
            for(LocalDate date:WeeklyDashboardPlanner.window(HifzClock.today())){
                rows.add(new WeeklyDashboardPlanner.Row(date,
                    "Matin · détails à vérifier","Soir · détails à vérifier",
                    WeeklyDashboardPlanner.State.CHECK_PROJECTION));
            }
            todayRow = rows.get(0);
        }
        weekRows = rows;
        LocalDate todayDate = HifzClock.today();
        boolean found = false;
        for (WeeklyDashboardPlanner.Row row : rows)
            if (row.date.equals(selectedWeekDate)) found = true;
        if (!found) selectedWeekDate = todayDate;
        TextView hours = Ui.text(this, getString(R.string.calendar_hours,prefs.suggestedMorningTime(),prefs.suggestedEveningTime()), 17f, false);
        if (wideBoox()) hours.setTextSize(20f);
        hours.setTextColor(Ui.MUTED);
        dashboard.addView(hours);
        dashboard.addView(weekStrip);
        dashboard.addView(weekDayPanel);
        renderSelectedWeekDay();
        if(wideBoox()){
            // Full recap/bilan is one tap away rather than taking the space of
            // the seven-day frieze and forcing a vertical swipe on E-Ink.
            TextView details=Ui.text(this,getString(R.string.calendar_bilan_extras),14f,true);
            details.setTextColor(Ui.INK);
            details.setGravity(Gravity.CENTER);
            details.setPadding(0,Ui.dp(this,2),0,0);
            details.setContentDescription(getString(R.string.calendar_bilan_access));
            details.setClickable(true);
            details.setFocusable(true);
            details.setOnClickListener(v->showBooxExtras());
            dashboard.addView(details);
            return;
        }
        // CP6: receipts only; never interpret time spent as acquired mastery.
        // Unlike the seven-day forward rail, this balance covers Monday through today.
        WeeklyBilan.Summary bilan=WeeklyBilan.calculate(HifzClock.today(),
            prefs.programStartDate(),ledger.coverageStartDate(),prefs.activeReviewSlots().programmeStart(),
            date->WeeklyProgramPolicy.lessonActionFor(prefs,date,effectiveLearningDaysPerWeek()),
            (date,mode)->ledger.find(date,mode)!=null,
            date->prefs.activeReviewSlots().scheduled(date,ActiveReviewSlots.Slot.EVENING));
        String balancePreview = localizedBilanPreview(bilan);
        TextView weeklyBalance=Ui.text(this,balancePreview,16f,false);
        weeklyBalance.setPadding(Ui.dp(this,6),Ui.dp(this,9),Ui.dp(this,6),Ui.dp(this,10));
        weeklyBalance.setContentDescription(localizedBilanDetail(bilan));
        weeklyBalance.setClickable(true);
        weeklyBalance.setFocusable(true);
        weeklyBalance.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
            .setTitle(R.string.calendar_bilan_title).setMessage(localizedBilanDetail(bilan))
            .setPositiveButton(R.string.ui_close,null).show());
        // A blank 0/N accounting line is noise, not an actionable control.
        // Existing verified totals and diagnostic days remain inspectable.
        if (bilan.validated > 0 || bilan.dueToday > 0 || bilan.unverifiedDays > 0) {
            dashboard.addView(Ui.divider(this));
            dashboard.addView(weeklyBalance);
        }
        // Do not add an empty post-final recap. When a genuine history, pending
        // reading or unverified legacy family exists, preserve the full action.
        if (hasPostFinalRecapContent()) {
            TextView recallRecap=Ui.bookText(this,postFinalRecapPreview(),16f,true);
            if(wideBoox())recallRecap.setTextSize(19f);
            recallRecap.setPadding(Ui.dp(this,6),Ui.dp(this,14),
                Ui.dp(this,6),Ui.dp(this,14));
            recallRecap.setContentDescription(getString(R.string.programme_feedback_recap_open));
            recallRecap.setClickable(true);
            recallRecap.setFocusable(true);
            recallRecap.setOnClickListener(v->showPostFinalRecap());
            dashboard.addView(recallRecap);
        }
    }

    /** Read-only formatting; WeeklyBilan.calculate and all historic receipts stay unchanged. */
    String localizedBilanPreview(WeeklyBilan.Summary bilan) {
        return getString(R.string.calendar_bilan_preview,bilan.validated,bilan.planned,bilan.dueToday)
            +(bilan.unverifiedDays>0?"\n"+getString(R.string.calendar_bilan_unverified,bilan.unverifiedDays):"");
    }

    String localizedBilanDetail(WeeklyBilan.Summary bilan) {
        return getString(R.string.calendar_bilan_detail,bilan.validated,bilan.planned,bilan.dueToday)
            +(bilan.unverifiedDays>0?"\n"+getString(R.string.calendar_bilan_unverified,bilan.unverifiedDays):"")
            +"\n"+getString(R.string.calendar_bilan_exclusion);
    }

    /** All details still available on BOOX, but not stacked below the viewport. */
    private void showBooxExtras(){
        new android.app.AlertDialog.Builder(this).setTitle(R.string.calendar_bilan_menu)
            .setItems(new String[]{getString(R.string.calendar_bilan_title),getString(R.string.calendar_bilan_cumulative)},(d,choice)->{
                if(choice==1){showPostFinalRecap();return;}
                WeeklyBilan.Summary bilan=WeeklyBilan.calculate(HifzClock.today(),
                    prefs.programStartDate(),ledger.coverageStartDate(),prefs.activeReviewSlots().programmeStart(),
                    date->WeeklyProgramPolicy.lessonActionFor(prefs,date,effectiveLearningDaysPerWeek()),
                    (date,mode)->ledger.find(date,mode)!=null,
                    date->prefs.activeReviewSlots().scheduled(date,ActiveReviewSlots.Slot.EVENING));
                new android.app.AlertDialog.Builder(this)
                    .setTitle(R.string.calendar_bilan_title).setMessage(localizedBilanDetail(bilan))
                    .setPositiveButton(R.string.ui_close,null).show();
            }).setNegativeButton(R.string.ui_close,null).show();
    }

    /** Tap the selected timeline date; preserve every planning detail verbatim. */
    private void showBooxDayDetails(){
        WeeklyDashboardPlanner.Row selected=null;
        for(WeeklyDashboardPlanner.Row row:weekRows)
            if(row.date.equals(selectedWeekDate)){selected=row;break;}
        if(selected==null)return;
        final WeeklyDashboardPlanner.Row day=selected;
        new android.app.AlertDialog.Builder(this)
            .setTitle(CalendarText.dateWithWeekday(this,day.date,false)+" · "+compactState(day.state))
            .setItems(new String[]{getString(R.string.calendar_morning_detail),
                getString(R.string.calendar_evening_detail)},(dialog,index)->
                showScheduleDetail(getString(index==0?R.string.calendar_morning:R.string.calendar_evening),
                    index==0?day.morning:day.evening))
            .setNegativeButton(R.string.ui_close,null).show();
    }

    /** Read-only presentation gate. Never hide a legacy-warning or a saved recap. */
    private boolean hasPostFinalRecapContent() {
        try {
            return postFinalStore.hasBlockedLegacyFamily(PostFinalRecallStore.SABQI)
                || postFinalStore.hasBlockedLegacyFamily(PostFinalRecallStore.ITQAN)
                || postFinalRecap(PostFinalRecallStore.SABQI) != null
                || postFinalRecap(PostFinalRecallStore.ITQAN) != null;
        } catch (RuntimeException unavailable) {
            // Keep the diagnostic action visible on corrupted/ambiguous history.
            return true;
        }
    }

    private PostFinalRecallStore.Recap postFinalRecap(String family){
        return postFinalStore.recapFor(family,
            prefs.lastLearningConsolidationDate(),prefs.lastRecentSabqiReviewDate());
    }

    private String recapDateLabel(String storedDate) {
        try {
            return CalendarText.date(this, LocalDate.parse(storedDate));
        } catch (java.time.format.DateTimeParseException invalid) {
            return getString(R.string.calendar_no_date);
        }
    }

    private String postFinalRecapLine(String label, PostFinalRecallStore.Recap recap) {
        if (recap == null) return getString(R.string.programme_feedback_recap_empty, label);
        String date = recapDateLabel(recap.date);
        if (recap.finished) return getString(R.string.programme_feedback_recap_finished, label, date,
            getResources().getQuantityString(R.plurals.today_pages, recap.totalPages, recap.totalPages));
        return getString(R.string.programme_feedback_recap_pending, label, date,
            recap.completedPages, recap.totalPages, recap.totalPages - recap.completedPages);
    }

    private String postFinalRecapPreview(){
        try {
            PostFinalRecallStore.Recap sabqi=postFinalRecap(PostFinalRecallStore.SABQI);
            PostFinalRecallStore.Recap itqan=postFinalRecap(PostFinalRecallStore.ITQAN);
            return getString(R.string.programme_feedback_recap_access)
                +"\n"+(postFinalStore.hasBlockedLegacyFamily(PostFinalRecallStore.SABQI)
                    ?getString(R.string.programme_feedback_recap_old, "Sabqi")
                    :postFinalRecapLine("Sabqi",sabqi))
                +"\n"+(postFinalStore.hasBlockedLegacyFamily(PostFinalRecallStore.ITQAN)
                    ?getString(R.string.programme_feedback_recap_old, "Itqān")
                    :postFinalRecapLine("Itqān",itqan));
        }catch(RuntimeException unavailable){
            android.util.Log.w("QuranHifz","Post-final recap unavailable",unavailable);
            return getString(R.string.programme_feedback_recap_access)
                +("\n" + getString(R.string.programme_feedback_recap_error));
        }
    }

    /** Read-only recap: only a saved READY review may be launched. */
    private void showPostFinalRecap(){
        final PostFinalRecallStore.Recap sabqi,itqan;
        try {
            sabqi=postFinalRecap(PostFinalRecallStore.SABQI);
            itqan=postFinalRecap(PostFinalRecallStore.ITQAN);
        }catch(RuntimeException unavailable){
            new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.programme_feedback_recap_title)
                .setMessage(R.string.programme_feedback_recap_error)
                .setPositiveButton(R.string.ui_close,null).show();
            return;
        }
        java.util.ArrayList<String> options=new java.util.ArrayList<>();
        java.util.ArrayList<String> families=new java.util.ArrayList<>();
        for(String family:new String[]{PostFinalRecallStore.SABQI,PostFinalRecallStore.ITQAN}){
            PostFinalRecallStore.Recap recap=PostFinalRecallStore.SABQI.equals(family)?sabqi:itqan;
            if(recap==null||recap.finished)continue;
            PostFinalRecallStore.Review ready=postFinalStore.nextReadyFor(family,
                prefs.lastLearningConsolidationDate(),prefs.lastRecentSabqiReviewDate());
            if(ready==null)continue;
            String title=PostFinalRecallStore.SABQI.equals(family)?"Sabqi":"Itqān";
            options.add(getString(R.string.programme_feedback_recap_resume, title, recapDateLabel(recap.date),
                recap.completedPages, recap.totalPages));
            families.add(family);
        }
        String detail=postFinalRecapLine("Sabqi",sabqi)+"\n"
            +postFinalRecapLine("Itqān",itqan)
            +"\n\n"+getString(R.string.programme_feedback_recap_explanation);
        if(options.isEmpty()){
            new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.programme_feedback_recap_summary)
                .setMessage(detail).setPositiveButton(R.string.ui_close,null).show();
        }else{
            new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.programme_feedback_recap_summary)
                .setItems(options.toArray(new String[0]),(dialog,index)->{
                    startActivity(new Intent(this,HifzSessionActivity.class)
                        .putExtra(HifzSessionActivity.EXTRA_MODE,HifzSessionActivity.POST_FINAL_RECALL)
                        .putExtra(HifzSessionActivity.EXTRA_POST_FINAL_FAMILY,families.get(index)));
                })
                .setNegativeButton(R.string.ui_close,null).show();
        }
    }

    private void renderSelectedWeekDay() {
        if (weekStrip == null || weekDayPanel == null) return;
        weekStrip.removeAllViews();
        weekDayPanel.removeAllViews();
        if (weekRows.isEmpty()) return;
        // Atlas is the GRAPHIC vocabulary only: one rail and seven real day targets.
        // A separate date marker identifies today; concentric rings highlight selection.
        // Both may coexist with a genuine completed day's solid fill.
        // This read-only view never changes Hifz receipts, dates, or the weekly programme.
        LocalDate realToday = HifzClock.today();
        WeeklyDashboardPlanner.Row chosen = weekRows.get(0);
        FrameLayout timeline = new FrameLayout(this);
        View axis = new View(this);
        axis.setBackgroundColor(Ui.INK);
        FrameLayout.LayoutParams lineParams = new FrameLayout.LayoutParams(-1, Ui.dp(this, 1));
        lineParams.setMargins(Ui.dp(this, 25), Ui.dp(this, 17), Ui.dp(this, 25), 0);
        timeline.addView(axis, lineParams);
        LinearLayout stations = Ui.row(this);
        stations.setGravity(Gravity.TOP);
        int stationMinHeight=Ui.dp(this,compactBooxHome()
            // The two date labels plus the marker fit in 80dp at 150%; reclaim
            // the unused footer height for Stabiliser's second title line.
            ? Math.max(84, Math.round(26 + 34 * getResources().getConfiguration().fontScale))
            : wideBoox()
                ? Math.max(75, Math.round(34 + 47 * getResources().getConfiguration().fontScale)) : Math.max(80, Math.round(34 + 42 * getResources().getConfiguration().fontScale)));
        for (WeeklyDashboardPlanner.Row row : weekRows) {
            boolean active = row.date.equals(selectedWeekDate);
            boolean currentDay = row.date.equals(realToday);
            if (active) chosen = row;
            boolean future = row.date.isAfter(realToday);
            // Validation is a real signed-off ledger state, never a forecast for future days.
            boolean done = !future && row.state == WeeklyDashboardPlanner.State.VALIDATED;
            String status = future ? getString(R.string.calendar_planned) : compactState(row.state);
            LinearLayout station = Ui.column(this);
            station.setPadding(0,0,0,0);
            station.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            station.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            // BOOX calendar: all circles remain empty of glyphs. Only a genuinely
            // validated day gets an ink fill. Today is marked below the circle
            // even while the user consults another date in the seven-day strip.
            TextView node = Ui.text(this, "", 15f, true);
            node.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable circle =
                new android.graphics.drawable.GradientDrawable();
            circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            circle.setColor(done ? Ui.INK : Ui.PAPER);
            circle.setStroke(Ui.dp(this,1),Ui.INK);
            node.setBackground(circle);
            FrameLayout marker = new FrameLayout(this);
            FrameLayout.LayoutParams inner = new FrameLayout.LayoutParams(
                Ui.dp(this,26),Ui.dp(this,26),Gravity.CENTER);
            marker.addView(node,inner);
            if (active) {
                for (int ringSize : new int[] {30, 34}) {
                    View ring = new View(this);
                    android.graphics.drawable.GradientDrawable outline =
                        new android.graphics.drawable.GradientDrawable();
                    outline.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    outline.setStroke(Ui.dp(this,1), Ui.INK);
                    ring.setBackground(outline);
                    marker.addView(ring, new FrameLayout.LayoutParams(
                        Ui.dp(this,ringSize), Ui.dp(this,ringSize), Gravity.CENTER));
                }
            }
            station.addView(marker,new LinearLayout.LayoutParams(
                Ui.dp(this,34),Ui.dp(this,34)));
            TextView day = Ui.bookText(this,CalendarText.weekday(this,row.date.getDayOfWeek(),true),
                compactBooxHome() ? 12f : wideBoox() ? 17f : 13f, active);
            day.setGravity(Gravity.CENTER);
            station.addView(day);
            TextView date = Ui.text(this, Integer.toString(row.date.getDayOfMonth()),
                compactBooxHome() ? 12f : wideBoox() ? 16f : 12f, active);
            date.setGravity(Gravity.CENTER);
            if (currentDay) {
                day.setPaintFlags(day.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            }
            if (active) date.setPaintFlags(date.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            station.addView(date);
            station.setMinimumHeight(stationMinHeight);
            station.setClickable(true);
            station.setFocusable(true);
            station.setContentDescription(CalendarText.dateWithWeekday(this,row.date,true)+" · "+status+
                (currentDay?" · "+getString(R.string.calendar_today):"")+
                (active?" · "+getString(R.string.calendar_selected):"")+
                " · "+getString(R.string.calendar_open_details));
            station.setOnClickListener(v -> {
                selectedWeekDate = row.date;
                renderSelectedWeekDay();
                if(wideBoox())showBooxDayDetails();
            });
            stations.addView(station,new LinearLayout.LayoutParams(
                0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
        }
        timeline.addView(stations,new FrameLayout.LayoutParams(-1,ViewGroup.LayoutParams.WRAP_CONTENT));
        weekStrip.addView(timeline,new LinearLayout.LayoutParams(-1,ViewGroup.LayoutParams.WRAP_CONTENT));
        if(wideBoox()){
            final WeeklyDashboardPlanner.Row selected=chosen;
            // Read-only compact strip; the full morning/evening descriptions
            // open as dialogs, preserving actions without a long scrolling panel.
            TextView summary=Ui.bookText(this,
                CalendarText.dateWithWeekday(this,chosen.date,false)+" · "+
                compactState(chosen.state),17f,true);
            summary.setGravity(Gravity.CENTER_VERTICAL);
            summary.setSingleLine(true);
            summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
            weekDayPanel.addView(summary);
            TextView morning=Ui.text(this,
                getString(R.string.calendar_morning)+"  "+localizedScheduleTitle(chosen.morning,prefs.itqanEntretienActive())+"  ›",
                15f,false);
            morning.setSingleLine(true);
            morning.setEllipsize(android.text.TextUtils.TruncateAt.END);
            morning.setContentDescription(localizedScheduleDetail(chosen.morning));
            morning.setOnClickListener(v->showScheduleDetail(getString(R.string.calendar_morning),selected.morning));
            weekDayPanel.addView(morning);
            TextView evening=Ui.text(this,
                getString(R.string.calendar_evening)+"  "+localizedScheduleTitle(chosen.evening,prefs.itqanEntretienActive())+"  ›",
                15f,false);
            evening.setSingleLine(true);
            evening.setEllipsize(android.text.TextUtils.TruncateAt.END);
            evening.setContentDescription(localizedScheduleDetail(chosen.evening));
            evening.setOnClickListener(v->showScheduleDetail(getString(R.string.calendar_evening),selected.evening));
            weekDayPanel.addView(evening);
            return;
        }
        TextView heading = Ui.bookText(this,
            CalendarText.dateWithWeekday(this,chosen.date,false)+" · "+compactState(chosen.state), 20f, true);
        weekDayPanel.addView(heading);
        TextView morning = Ui.text(this, getString(R.string.calendar_morning_detail)+" ›", 16f, true);
        morning.setPadding(0, Ui.dp(this, 7), 0, 0);
        morning.setContentDescription(getString(R.string.calendar_morning_detail));
        morning.setClickable(true);
        morning.setFocusable(true);
        final String fullMorning = chosen.morning;
        morning.setOnClickListener(v -> showScheduleDetail(getString(R.string.calendar_morning), fullMorning));
        weekDayPanel.addView(morning);
        TextView morningTitle=Ui.bookText(this,localizedScheduleTitle(chosen.morning,prefs.itqanEntretienActive()),19f,true);
        morningTitle.setPadding(0,Ui.dp(this,5),0,0);
        weekDayPanel.addView(morningTitle);
        TextView morningPreview = Ui.text(this, localizedScheduleEssentials(chosen.morning), 16f, false);
        morningPreview.setContentDescription(localizedScheduleDetail(chosen.morning));
        morningPreview.setClickable(true);
        morningPreview.setFocusable(true);
        morningPreview.setOnClickListener(v -> showScheduleDetail(getString(R.string.calendar_morning), fullMorning));
        if (hasUsefulSchedulePreview(readableScheduleEssentials(chosen.morning)))
            weekDayPanel.addView(morningPreview);
        String completedFinale=completedFinaleFromPreview(chosen.morning);
        if(!completedFinale.isEmpty()){
            TextView finalStatus=Ui.bookText(this,"✓ "+localizedScheduleTitle(completedFinale,prefs.itqanEntretienActive()),16f,true);
            finalStatus.setPadding(0,Ui.dp(this,7),0,Ui.dp(this,4));
            finalStatus.setOnClickListener(v -> showScheduleDetail(getString(R.string.calendar_morning), fullMorning));
            weekDayPanel.addView(finalStatus);
        }
        TextView evening = Ui.text(this, getString(R.string.calendar_evening_detail)+" ›", 16f, true);
        evening.setPadding(0, Ui.dp(this, 8), 0, 0);
        evening.setContentDescription(getString(R.string.calendar_evening_detail));
        evening.setClickable(true);
        evening.setFocusable(true);
        final String fullEvening = chosen.evening;
        evening.setOnClickListener(v -> showScheduleDetail(getString(R.string.calendar_evening), fullEvening));
        weekDayPanel.addView(evening);
        TextView eveningTitle=Ui.bookText(this,localizedScheduleTitle(chosen.evening,prefs.itqanEntretienActive()),19f,true);
        eveningTitle.setPadding(0,Ui.dp(this,5),0,0);
        weekDayPanel.addView(eveningTitle);
        TextView eveningPreview = Ui.text(this, localizedScheduleEssentials(chosen.evening), 16f, false);
        eveningPreview.setContentDescription(localizedScheduleDetail(chosen.evening));
        eveningPreview.setClickable(true);
        eveningPreview.setFocusable(true);
        eveningPreview.setOnClickListener(v -> showScheduleDetail(getString(R.string.calendar_evening), fullEvening));
        if (hasUsefulSchedulePreview(readableScheduleEssentials(chosen.evening)))
            weekDayPanel.addView(eveningPreview);
    }

    /** Suppress filler text only; the MATIN/SOIR detail actions and finales remain. */
    private static boolean hasUsefulSchedulePreview(String value) {
        return value != null && !value.trim().isEmpty()
            && !"Détails disponibles".equals(value)
            && !"Terminée".equals(value)
            && !"Aucune séance".equals(value);
    }

    private void addCell(LinearLayout row, String value, float weight, boolean bold, boolean singleLine) {
        TextView cell = Ui.text(this, value, 10.8f, bold);
        cell.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2));
        cell.setSingleLine(singleLine);
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        row.addView(cell);
    }

    private String compactState(WeeklyDashboardPlanner.State state) {
        return getString(state.labelRes);
    }

    private static String compactSession(String value) {
        if (value == null || value.trim().isEmpty()) return "—";
        return value.replace("Sourate ", "S.").replace("v.", "");
    }

    /** Render only a compact preview: the full unmodified forecast stays one tap away.
     * No schedule, credit, line or verse boundary is changed by this formatter. */
    static String compactSchedulePreview(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "—";
        String value = raw.replace(" bloc(s)", " bloc");
        // Two independent reviews each keep their own minutes; range stays on the next line.
        if (value.contains("Révision active · ") && value.contains("Révision passive · ")) {
            value = value.replace("Révision active · ", "Active ")
                .replace("Révision passive · ", "Passive ");
            int range = value.indexOf(" min · ", value.indexOf("Passive "));
            if (range >= 0) value = value.substring(0, range + 4)
                + "\n" + value.substring(range + " min · ".length());
        }
        return value;
    }

    /** Phone-first hierarchical rendering; original Mushaf bounds remain in details. */
    static String readableScheduleTitle(String raw, boolean postNas) {
        if(raw==null||raw.trim().isEmpty()||"—".equals(raw.trim()))return "Aucune séance";
        String value=stripDone(raw);
        if(value.startsWith("Stabilisation"))return postNas?"Itqān · Maintien de la maîtrise":"Itqān · Consolidation";
        if(value.startsWith("Apprentissage"))return "Apprentissage · Sabaq";
        if(value.contains("Finale Renforcement Sabqi"))return "Finale · Sabqi";
        if(value.contains("Finale Consolidation Itqān"))return "Finale · Itqān";
        if(value.startsWith("Renforcement"))return "Renforcement · Sabqi";
        if(value.startsWith("Consolidation"))return "Consolidation · Itqān";
        if(value.startsWith("Révision active")){
            int separator=value.indexOf(" + ");
            return separator<0?"Révision active":"Révision active + "+readableScheduleTitle(value.substring(separator+3),postNas);
        }
        if(value.startsWith("Révision passive"))return "Révision passive";
        return value.split(" · ",2)[0];
    }

    /** Only the display layer is localized. Historical planner text and receipt
     * identities stay intact. Never feed translated text back into a decision. */
    private String localizedScheduleTitle(String raw, boolean postNas) {
        String title=readableScheduleTitle(raw,postNas);
        return localizedScheduleLabel(title);
    }

    private String localizedScheduleLabel(String title) {
        if(title.startsWith("Révision active + "))
            return getString(R.string.path_active_review)+" + "+localizedScheduleLabel(title.substring("Révision active + ".length()));
        switch(title) {
            case "Aucune séance":
            case "Aucune séance prévue": return getString(R.string.calendar_empty_session);
            case "Apprentissage · Sabaq": return getString(R.string.calendar_title_sabqi);
            case "Itqān · Maintien de la maîtrise": return getString(R.string.calendar_title_maintain);
            case "Itqān · Consolidation": return getString(R.string.today_itqan_deep);
            case "Renforcement · Sabqi": return getString(R.string.calendar_title_strengthen);
            case "Consolidation · Itqān": return getString(R.string.calendar_title_consolidate);
            case "Finale · Sabqi": return getString(R.string.today_sabqi_final);
            case "Finale · Itqān": return getString(R.string.today_itqan_final);
            case "Révision active": return getString(R.string.path_active_review);
            case "Révision passive": return getString(R.string.calendar_title_passive);
            case "Maintien": return getString(R.string.path_maintain);
            case "Récitation masquée": return getString(R.string.study_masked_text);
            case "matin":
            case "Matin": return getString(R.string.calendar_morning);
            case "soir":
            case "Soir": return getString(R.string.calendar_evening);
            case "Détails disponibles": return getString(R.string.calendar_preview_details);
            case "Terminée": return getString(R.string.calendar_preview_done);
            case "détails à vérifier": return getString(R.string.calendar_verify_details);
            case "à prévoir selon les acquis": return getString(R.string.today_final_forecast);
            case "aucun passage admissible": return getString(R.string.today_no_passage);
            case "par page ×3": return getString(R.string.today_per_page);
            case "Apprentissage": return getString(R.string.path_learn);
            case "Stabilisation": return getString(R.string.path_deepen);
            case "Renforcement": return getString(R.string.path_strengthen);
            case "Consolidation": return getString(R.string.path_consolidate);
            case "Finale Sabqi": return getString(R.string.today_sabqi_final);
            case "Finale Itqān": return getString(R.string.today_itqan_final);
            case "Révision active matin": return getString(R.string.recall_review_am);
            case "Révision active soir": return getString(R.string.recall_review_pm);
            case "plage à vérifier": return getString(R.string.programme_feedback_check_range);
            case "séance validée": return getString(R.string.programme_feedback_planned_lesson_done);
            case "unité reportée": return getString(R.string.programme_feedback_unit_deferred);
            case "page terminée": return getString(R.string.programme_feedback_page_done);
            case "consolidation approfondie": return getString(R.string.programme_feedback_deep_practice);
            case "projection à vérifier": return getString(R.string.programme_feedback_check_forecast);
            case "prochaine page après validation": return getString(R.string.programme_feedback_next_page_after_finish);
            case "aucune unité à stabiliser": return getString(R.string.programme_feedback_none_to_stabilise);
            case "Finale Itqān uniquement": return getString(R.string.programme_feedback_itqan_final_only);
            case "en attente du Sabqi": return getString(R.string.programme_feedback_await_sabqi);
            case "en attente de l’Itqān": return getString(R.string.programme_feedback_await_itqan);
            case "révision cumulative": return getString(R.string.programme_feedback_cumulative_review);
            case "révision cumulative du soir": return getString(R.string.programme_feedback_evening_cumulative);
            case "maintien de la semaine": return getString(R.string.programme_feedback_weekly_maintenance);
            case "×1 masqué": return getString(R.string.programme_feedback_once_hidden);
            case "aucune nouvelle unité": return getString(R.string.programme_feedback_no_new_unit);
            case JuzMaintenanceStore.CUE: return getString(R.string.programme_feedback_maintenance_description);
            default: return localizedScheduleDetailToken(title);
        }
    }

    private String localizedScheduleDetailToken(String token) {
        if (token.startsWith("✓ ")) return "✓ " + localizedScheduleLabel(token.substring(2));
        if (token.matches("\\d+ (?:lignes?|pages?)")) {
            int count = Integer.parseInt(token.substring(0, token.indexOf(' ')));
            return getResources().getQuantityString(token.contains("ligne") ? R.plurals.today_lines
                : R.plurals.today_pages, count, count);
        }
        if (token.matches("Fragilités \\d+ min")) {
            int minutes = Integer.parseInt(token.substring("Fragilités ".length(), token.lastIndexOf(' ')));
            return getString(R.string.calendar_preview_weak_minutes, minutes);
        }
        if (token.matches("séance \\d+/\\d+"))
            return getString(R.string.today_session_number, token.substring("séance ".length()));
        if (token.matches("bloc \\d+/\\d+"))
            return getString(R.string.programme_feedback_block_number, token.substring("bloc ".length()));
        if (token.matches("Page \\d+"))
            return getString(R.string.programme_feedback_page_number, token.substring("Page ".length()));
        if (token.startsWith("puis "))
            return getString(R.string.programme_feedback_then_range, token.substring("puis ".length()));
        return token;
    }

    private String localizedScheduleEssentials(String raw) {
        String[] tokens = readableScheduleEssentials(raw).split(" · ");
        for (int i = 0; i < tokens.length; i++) tokens[i] = localizedScheduleLabel(tokens[i]);
        return String.join(" · ", tokens);
    }

    /** Avoid a wall of blocks/pages/Arabic coordinates in the main phone rail. */
    static String readableScheduleEssentials(String raw) {
        if(raw==null||raw.trim().isEmpty())return "Aucune séance";
        String[] tokens=stripDone(raw).split(" · | \\+ ");
        java.util.ArrayList<String> essentials=new java.util.ArrayList<>();
        for(String part:tokens){
            String t=part.trim();
            if(t.matches("séance \\d+/\\d+") || t.matches("\\d+ lignes?")
                || t.matches("\\d+ pages?") || t.matches("\\d+ min") || t.matches("Fragilités \\d+ min")
                || t.matches("×\\d+") || t.equals("à prévoir selon les acquis")
                || t.equals("aucun passage admissible")
                || t.equals("par page ×3")) essentials.add(t);
        }
        if(essentials.isEmpty())return raw.startsWith("✓")?"Terminée":"Détails disponibles";
        return String.join(" · ",essentials);
    }

    /** Older planning strings sometimes combine a lesson and an unrelated finale. */
    static String completedFinaleFromPreview(String raw) {
        if(raw==null)return "";
        int at=raw.indexOf("✓ Finale ");
        if(at<0)return "";
        String tail=raw.substring(at).trim();
        int next=tail.indexOf(" · ");
        return next<0?tail:tail.substring(0,next);
    }

    static String homePreviewForMode(String mode,WeeklyDashboardPlanner.Row row,boolean postNas){
        if(row==null)return "Séances à consulter";
        String morning=row.morning==null?"":row.morning;
        String evening=row.evening==null?"":row.evening;
        if(HifzSessionActivity.ITQAN.equals(mode)){
            String scheduled=morning.contains("Stabilisation")?morning:
                evening.contains("Stabilisation")?evening:"";
            if(!scheduled.isEmpty())return readableScheduleEssentials(scheduled);
            return postNas?JuzMaintenanceStore.CUE:"Voir le programme Itqān";
        }
        if(HifzSessionActivity.SABQI.equals(mode))
            return readableScheduleEssentials(evening.contains("Apprentissage")?evening:morning);
        if(HifzSessionActivity.LEARNING_FINAL.equals(mode))
            return "Finale Sabqi · 1 visible + 2 masquées";
        if(HifzSessionActivity.CONSOLIDATION_FINAL.equals(mode))
            return "Finale Itqān · 1 visible + 2 masquées";
        if(HifzSessionActivity.RECENT_SABQI_REVIEW.equals(mode)
            ||HifzSessionActivity.LEARNING_CONSOLIDATION.equals(mode))
            return readableScheduleEssentials(evening);
        ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.fromMode(mode);
        if(slot!=null)return "Récitation masquée";
        if(HifzSessionActivity.MURAJAAH.equals(mode))return "Révision facultative";
        return "Consulter les séances prévues";
    }

    private String localizedHomePreview(String mode) {
        if (HifzSessionActivity.LEARNING_FINAL.equals(mode) || HifzSessionActivity.CONSOLIDATION_FINAL.equals(mode))
            return getString(R.string.programme_feedback_review_protocol, modeTitle(mode));
        if (HifzSessionActivity.MURAJAAH.equals(mode)) return modeTitle(mode);
        String raw = homePreviewForMode(mode, todayRow, prefs.itqanEntretienActive());
        switch (raw) {
            case JuzMaintenanceStore.CUE: return getString(R.string.programme_feedback_maintenance_description);
            case "Voir le programme Itqān": return getString(R.string.programme_feedback_view_itqan);
            case "Récitation masquée": return getString(R.string.study_masked_text);
            case "Séances à consulter":
            case "Consulter les séances prévues": return getString(R.string.programme_feedback_review_scheduled);
            default: return localizedScheduleEssentials(raw);
        }
    }

    private void showScheduleDetail(String title, String raw) {
        new android.app.AlertDialog.Builder(this)
            .setTitle(title).setMessage(localizedScheduleDetail(raw))
            .setPositiveButton(R.string.ui_close, null).show();
    }

    /** Show *real* verse boundaries from WeeklyDashboardPlanner instead of discarding
     * them into a generic label. Projections remain read-only and may change on validation.
     * The delimiter becomes a line break to avoid dense walls of text on E-Ink. */
    private String localizedScheduleDetail(String raw) {
        if(raw==null||raw.trim().isEmpty()||"—".equals(raw.trim())||"Aucune séance prévue".equals(raw.trim()))
            return getString(R.string.calendar_empty_session);
        String[] lines=scheduleDetail(raw).split("\\n",-1);
        for(int i=0;i<lines.length;i++)lines[i]=localizedScheduleLabel(lines[i]);
        return String.join("\n",lines);
    }

    private static String scheduleDetail(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "—";
        return raw.replace(" · ", "\n");
    }

    private static String shortRange(VerseRef a, VerseRef b) {
        return QuranSurahNames.range(a, b);
    }

    @Override protected void onDestroy() {
        if (setupRangePicker != null) setupRangePicker.dismiss();
        localLoader.shutdownNow();
        super.onDestroy();
    }
}

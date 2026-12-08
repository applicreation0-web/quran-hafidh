package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.List;
import static org.junit.Assert.*;

/**
 * Independent BOOX source contract. This does not claim to replace real-device checks.
 * The official Hifz engines and progress stores must remain untouched.
 */
public final class BooxPortraitHomeSourceContractTest {
    private static String read(String path) throws Exception {
        Path file=Paths.get(path);
        if (!Files.exists(file)) file=Paths.get("..",path);
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static final String MAIN = "hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java";
    private static final String RES = "hifz-app/src/main/res/drawable/";

    @Test public void portraitIsRequestedForHomeAndNoOtherScreen() throws Exception {
        String manifest=read("hifz-app/src/main/AndroidManifest.xml");
        int at=manifest.indexOf("android:name=\".MainActivity\"");
        assertTrue(at>0);
        assertTrue(manifest.substring(at, Math.min(manifest.length(),at+180))
            .contains("android:screenOrientation=\"portrait\""));
        assertEquals(1, manifest.split("android:screenOrientation", -1).length-1);
    }

    @Test public void homeOccupiesEntireUsefulViewportWithoutPhoneWidthCap() throws Exception {
        String home=read(MAIN);
        assertTrue(home.contains("scroll.setFillViewport(true)"));
        assertTrue(home.contains("scroll.addView(root, new ScrollView.LayoutParams("));
        assertTrue(home.contains("ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT"));
        assertFalse(home.contains("Ui.dp(this, 720)"));
        assertFalse(home.contains("contentWidth"));
        assertTrue(home.contains("Ui.respectSystemBars(this, scroll, 0, 0, 0, 0)"));
        assertFalse("The former navigation list must be removed", home.contains("homeNavLine("));
        assertFalse("No seven stacked day cards", home.contains("dashboard.addView(day)"));
    }

    @Test public void homeShowsDominantSessionAndFourEqualDestinations() throws Exception {
        String home=read(MAIN);
        assertTrue(home.contains("todayAction = todayLine()"));
        assertTrue(home.contains("Ui.bookText(this, getString(R.string.today_title), 17f, true)"));
        assertTrue(home.contains("Ui.bookText(this, \"…\", 23f, true)"));
        assertTrue(home.contains("Ui.bookText(this, getString(R.string.today_continue), 20f, true)"));
        assertTrue("Captions require bounded icon row and sufficient text height",
            home.contains("tile.setMinimumHeight(Ui.dp(this, sideDp + 36))")
            && home.contains("TextView caption = Ui.bookText(this, display"));
        assertTrue("Four destinations have both concise visible captions and accessible descriptions",
            home.contains("tile.setContentDescription(display);")
            && home.contains("tile.addView(caption);"));
        assertFalse(home.contains("tile.addView(title);"));
        assertTrue(home.contains("booxIconDp(2, 112)"));
        assertTrue(home.contains("primaryTile(practiceRow, R.drawable.ic_haafidh_parcours, getString(R.string.nav_plan)"));
        assertTrue(home.contains("primaryTile(practiceRow, R.drawable.ic_haafidh_progression, getString(R.string.nav_progress)"));
        assertTrue(home.contains("primaryTile(readingRow, R.drawable.ic_haafidh_lecture, getString(R.string.nav_read)"));
        assertTrue(home.contains("primaryTile(readingRow, R.drawable.ic_haafidh_atlas, getString(R.string.nav_atlas)"));
        // All four home destinations must be presented identically, without a visual divider.
        int practiceEnd = home.indexOf("addHomeAccessRow(root, practiceRow)");
        int readingEnd = home.indexOf("addHomeAccessRow(root, readingRow)");
        int actionsStart = home.indexOf("geometryActions.add(study)");
        int capStart = home.indexOf("root.addView(capHifz,");
        assertTrue(practiceEnd > 0 && readingEnd > practiceEnd && capStart > readingEnd
            && actionsStart > capStart);
        assertTrue("BOOX uses a fixed viewport with two bounded direct-access rows",
            home.contains("homeViewport = wideBoox() ? fixedBooxParcours(root) : scrollOf(root);")
            && home.contains("int rowDp = spaciousBooxHome() ? 148 : 82;")
            && home.contains("root.addView(row, new LinearLayout.LayoutParams(-1, Ui.dp(this, rowDp)));"));
        assertFalse("Home destination rows must not be split by a rule",
            home.substring(practiceEnd, actionsStart).contains("Ui.divider(this)"));
        assertFalse("No asymmetric footer navigation", home.contains("secondaryTile("));
        assertFalse("Free memorisation is an optional advanced tool, not a Home destination",
            home.contains("secondaryTile(secondary, \"Mémorisation libre\""));
        assertTrue(home.contains("new Intent(this, ProgressMapActivity.class)"));
        assertTrue("No dimmed E-Ink labels", home.contains("line.setAlpha(1f)"));
        assertFalse("Never fade a control to 42%", home.contains("0.42f"));
    }

    @Test public void sevenDayRailShowsOneSelectedDayAndRealPlannerData() throws Exception {
        String home=read(MAIN);
        assertTrue(home.contains("weekRows = rows"));
        assertTrue(home.contains("new WeeklyDashboardPlanner(prefs, geometry, ledger, speedStore).week(HifzClock.today())"));
        assertTrue(home.contains("selectedWeekDate = row.date"));
        assertTrue(home.contains("renderSelectedWeekDay()"));
        assertTrue("Atlas-inspired 7-day rail must retain seven real clickable day stations",
            home.contains("weekStrip.addView(timeline")
            && home.contains("stations.addView(station")
            && home.contains("station.setOnClickListener")
            && home.contains("selectedWeekDate = row.date")
            && home.contains("boolean done = !future && row.state == WeeklyDashboardPlanner.State.VALIDATED"));
        assertTrue(home.contains("localizedScheduleDetail(chosen.morning)"));
        assertTrue(home.contains("localizedScheduleDetail(chosen.evening)"));
        assertTrue(home.contains("showRevisionSelector()"));
    }

    @Test public void booxNavigationHasNoCardsAndRetainsApprovedHifzIcons() throws Exception {
        String home=read(MAIN);
        assertFalse("The previous bordered-card UI is rejected by the BOOX owner",
            home.contains("Ui.panel(line)") || home.contains("Ui.panel(tile)")
            || home.contains("Ui.panel(day)"));
        assertFalse("Decorative curves were rejected by the BOOX owner",
            home.contains("new BooxFlowStroke(this)"));
        assertTrue("Each Hifz mode uses an approved dedicated full-size vector",
            home.contains("getDrawable(destination.icon)")
                && home.contains("R.drawable.ic_haafidh_apprentissage")
                && home.contains("architectural.setBounds(0, 0, Ui.dp(this, sideDp), Ui.dp(this, sideDp))")
                && home.contains("booxIconDp(2, 124)"));
        assertTrue("Compact mode names must fit in one BOOX column",
            home.contains("R.string.path_learn_short")
                && home.contains("R.string.path_deepen_short"));
        assertTrue("Real verse boundaries must be shown rather than discarded into only modes",
            home.contains("localizedScheduleDetail(chosen.morning)")
                && home.contains("localizedScheduleDetail(chosen.evening)")
                && home.contains("return raw.replace(\" · \", "));
        assertFalse(home.contains("compactScheduleLine("));
    }

    @Test public void capHifdhShowsTwoDatedNextStepsAndFinalGoalWithoutClutter() throws Exception {
        String home = read(MAIN);
        String panel = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/CapHifzPanel.java");
        String timeline = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/CapHifzTimelineView.java");
        assertTrue("The two group headings are French and do not repeat icon labels",
            home.contains("pathSectionTitle(getString(R.string.path_group_learning))")
            && home.contains("pathSectionTitle(getString(R.string.path_group_mastery))"));
        assertFalse(home.contains("pathSectionTitle(\"SABQI\")"));
        assertFalse(home.contains("pathSectionTitle(\"ITQĀN\")"));
        assertTrue("BOOX must fill the unused footer without any ScrollView",
            home.contains("if (wideBoox()) root.addView(capHifz,")
            && home.contains("new LinearLayout.LayoutParams(-1, 0, 1f)")
            && home.contains("homeViewport = wideBoox() ? fixedBooxParcours(root) : scrollOf(root)"));
        assertTrue("Large BOOX home must reserve space for the roadmap and show four concise captions",
            home.contains("int rowDp = spaciousBooxHome() ? 148 : 82;")
            && home.contains("TextView caption = Ui.bookText(this, display")
            && home.contains("tile.addView(caption)")
            && home.contains("spaciousBooxHome() ? 112 : 52"));
        assertTrue("Cap Hifdh respects BOOX font 150% without overlapping tracks",
            panel.contains("LinearLayout.LayoutParams layout = HaafidhActivity.displayFitsFixedOverview(context)")
            && panel.contains("new LinearLayout.LayoutParams(-1, 0, 1f)")
            && panel.contains("boolean fixedOverview = HaafidhActivity.displayFitsFixedOverview(context)")
            && panel.contains("historyDp = fixedOverview ? 48 : 64")
            && timeline.contains("width >= dp(720f) ? 1.13f : 1f")
            && timeline.contains("float contentHeight")
            && timeline.contains("getHeight() / dp(1f) * .50f")
            && timeline.contains("spacing.global")
            && timeline.contains("spacing.annual")
            && timeline.contains("spacing.caption")
            && timeline.contains("verticalOffset()"));
        assertTrue("Projected An-Nās removes Maîtrise after its final projected year",
            panel.contains("CapHifzForecast.projectedTailFinishedBeforeYear(quarters, year)")
            && panel.contains("boolean showMastery = tailForecast && !projectedPostNas")
            && panel.contains("boolean showEntretien = false")
            && panel.contains("forecastSabqi || tailForecast || postNas"));
        assertTrue("After An-Nās, Acquisition alone takes the extra BOOX room",
            timeline.contains("private boolean soloAcquisition()")
            && timeline.contains("showSabqi && !showTail && !showMaintenance")
            && timeline.contains("layoutSpacing(getWidth(), getHeight() / dp(1f))")
            && panel.contains("ViewGroup.LayoutParams.WRAP_CONTENT"));
        assertTrue("Maintenance continues in the actual Parcours workflow, never a ghost Cap Hifdh rail",
            panel.contains("prefs.juzMaintenance().read()")
            && timeline.contains("drawMaintenanceLane(")
            && !panel.contains("boolean showEntretien = postNas || projectedPostNas"));
        assertTrue("Global Quran-line progress and annual surah endings are separate",
            timeline.contains("float fraction = todayMode ? actualProgress(sabqi) : projectedProgress(sabqi)")
            && timeline.contains("selectedMilestoneProgress(sabqi)")
            && timeline.contains("spacing.global")
            && timeline.contains("spacing.annual")
            && timeline.contains("yearSurahFinishes(sabqi)")
            && timeline.contains("goalDiamond(canvas, x[3], globalY)"));
        String forecast = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/CapHifzForecast.java");
        assertTrue("Chapter starts must be projected from real QCF crossings, notably Āl ʿImrān 3:1",
            forecast.contains("new VerseRef(surah, 1)")
            && forecast.contains("SabqiRoute.ROUTE_END.getSurah()")
            && forecast.contains("crossings(geometry, sabqiBoundaries"));
        assertTrue("BOOX YEAR shows its value between its own two arrows",
            panel.contains("String yearText = context.getString(R.string.cap_year)")
            && panel.contains("yearBadge.setText(markedYear)")
            && panel.contains("labelNavigator(previousYear, \"‹\", \"\")")
            && panel.contains("labelNavigator(nextYear, \"›\", \"\")")
            && panel.contains("labelNavigator(previous, \"‹\", context.getString(R.string.cap_milestone))")
            && panel.contains("labelNavigator(next, \"›\", context.getString(R.string.cap_milestone))"));
        assertFalse("Old yearly tick axis must be removed", timeline.contains("yearY"));
        assertTrue("An empty year must never fabricate a finish, a dot or a date",
            timeline.contains("annual.isEmpty()")
            && timeline.contains("label(R.string.timeline_empty_year, selectedYear)")
            && timeline.contains("for (int i = 0; i < annual.size(); i++)"));
        assertTrue("After An-Nās, only the solo Acquisition frise is present",
            panel.contains("boolean showEntretien = false")
            && timeline.contains("if (showSabqi) drawLane(canvas, true")
            && timeline.contains("if (showTail) drawLane(canvas, false")
            && timeline.contains("if (showMaintenance)")
            && timeline.contains("private boolean hasTwoLanes() { return showSabqi && (showTail || showMaintenance); }"));
        assertTrue("A future checkpoint must be strictly after the authentic cursor",
            timeline.contains("GeometryRepository.ordinal(point.verse) > cursorOrdinal")
            && timeline.contains("sabqi ? actualSabqiVerse : actualTailVerse"));
        assertTrue("Real next-line cursors must be kept distinct from acquired receipts",
            panel.contains("geometry.line(cursor).verses.get(0)")
            && panel.contains("geometry.line(nextItqan).verses.get(0)")
            && timeline.contains("actualSabqiVerse")
            && timeline.contains("actualTailVerse")
            && timeline.contains("SabqiRoute.ROUTE_END")
            && timeline.contains("ItqanRotationPolicy.TAIL_END")
            && timeline.contains("terminalDate = finish(sabqi)"));
        String ui = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/Ui.java");
        assertFalse("Unapproved Kalam titles must not be rendered on BOOX",
            ui.contains("createFromAsset(context.getAssets(), \"fonts/Kalam-Regular.ttf\")"));
        assertTrue("All French interface text must use one offline font family",
            ui.contains("context.getResources().getFont(R.font.patrick_hand)")
            && ui.contains("view.setTypeface(typeface(context, bold ? Typeface.BOLD : Typeface.NORMAL))")
            && timeline.contains("Ui.typeface(getContext(), bold ? Typeface.BOLD : Typeface.NORMAL)"));
        assertFalse("No stray serif headings or sublines", ui.contains("Typeface.create(\"serif\""));
        assertFalse("No old caption under an adjacent rail",
            timeline.contains("lastLabelX") || timeline.contains("yearY")
            || timeline.contains("text(canvas, \"ICI\""));
        assertTrue("Global forecast cursor is the selected YEAR-END projected verse",
            timeline.contains("QuranSurahNames.rawName(yearEnd.getSurah())")
            && timeline.contains("projectedPositionAtYear(sabqi)")
            && !timeline.contains("\"p.\" + page")
            && panel.contains("QuranSurahNames.name(choice.verse.getSurah())"));
        assertTrue("Every stage caption has a width budget at large BOOX text sizes",
            timeline.contains("drawFitted(") && timeline.contains("paint.measureText(shown) > width"));
        assertTrue("Future boundaries respect the year, selected milestone and real start date",
            timeline.contains("LocalDate visibleFrom = windowStart()")
            && timeline.contains("selectedDate.isAfter(visibleFrom)")
            && timeline.contains("!point.date.isBefore(visibleFrom)")
            && timeline.contains("!point.date.isBefore(start)"));
        assertTrue("Selected three-ring surah dot has just one full-date label",
            timeline.contains("ring(canvas, px, annualY, 12f")
            && timeline.contains("ring(canvas, px, annualY, 7.4f")
            && timeline.contains("filled(canvas, px, annualY, 3.8f")
            && !timeline.contains("selected.date.format(SHORT_DATE)")
            && panel.contains("CalendarText.date(context,choice.date)")
            && panel.contains("checkpointDisplay(choice)")
            && timeline.contains("CalendarText.date(getContext(),point.date)")
            && timeline.contains("width * .86f"));
        assertTrue("Accessibility uses complete Quran positions, not Juz/Hizb numbers",
            timeline.contains("spokenVerse(point.verse)")
            && timeline.contains("QuranSurahNames.name(verse.getSurah())"));
        assertFalse("Juz/Hizb glyphs and number labels are removed from Cap Hifdh",
            timeline.contains("R.drawable.ic_cap_juz")
            || timeline.contains("R.drawable.ic_cap_hizb")
            || timeline.contains("milestoneNumber(")
            || panel.contains("new android.text.style.ImageSpan(icon"));
        assertTrue("Post-Nas maintenance does not invent an ongoing Juz session",
            timeline.contains("maintenanceVerse == null")
            && timeline.contains("label(R.string.timeline_maintenance_session, QuranSurahNames.rawName(maintenanceVerse.getSurah()), maintenanceVerse.getAyah())")
            && panel.contains("prefs.juzMaintenance().read()"));
        assertTrue("Touch must open a canonical Juz or Hizb milestone",
            timeline.contains("openMilestone.accept(true, hit)")
            && timeline.contains("openMilestone.accept(false, hit)")
            && timeline.contains("exploreYear.accept(selectedYear)"));
        assertTrue("No modal for Cap Hifdh roadmap: all markers are selected inline",
            panel.contains("shownCheckpoints = checkpointsForYear(quarters, year)")
            && panel.contains("ignoredYear -> nextCheckpoint()")
            && panel.contains("openMushaf(shownCheckpoints.get(checkpointIndex).verse)")
            && panel.contains("checkpointLabel.setContentDescription((dropdownPreview")); 
        assertFalse("Cap Hifdh itself must never create an Android dialog",
            panel.contains("new AlertDialog.Builder("));
        assertTrue("Only one fixed 90% target; no choice row and no mutable scenario",
            panel.contains("PROJECTION_ATTENDANCE_PERCENT = 90")
            && panel.contains("line(context.getString(R.string.cap_forecast_attendance), 12)")
            && !panel.contains("new int[]{80, 90, 100}")
            && !panel.contains("private int scenario"));
        assertTrue("Single 90% target always passed to read-only forecast",
            panel.contains("PROJECTION_ATTENDANCE_PERCENT / 100.0"));
        assertFalse("The weekly attendance summary must not obscure the roadmap",
            panel.contains("renderWeek();"));
        assertTrue("Acquired lines are browsed inline using the same controls",
            panel.contains("private List<AcquiredChoice> acquiredChoices()")
            && panel.contains("historyMode = !historyMode")
            && panel.contains("history.setText(context.getString(R.string.cap_exit_history))")
            && panel.contains("context.getString(R.string.cap_acquired_access,position(choice.verse),date)"));
        assertTrue("Reader entry point must use the actual QCF page and verse",
            panel.contains("geometry.pageForVerse(verse)")
            && panel.contains("new Intent(context, StudyReaderActivity.class)")
            && panel.contains("StudyReaderActivity.EXTRA_JUMP_PAGE")
            && panel.contains("StudyReaderActivity.EXTRA_JUMP_VERSE"));
        assertFalse("Forecast does not write Hifdh credits",panel.contains("completeDailyLesson("));
    }

    @Test public void projectedAnNasCompletionHidesMasteryFromFollowingYearsOnly() {
        CapHifzForecast.Quarter before = new CapHifzForecast.Quarter(
            LocalDate.of(2028, 6, 30), null, null, false, false);
        CapHifzForecast.Quarter finished = new CapHifzForecast.Quarter(
            LocalDate.of(2028, 12, 31), null, null, false, true,
            List.of(), List.of(), null, LocalDate.of(2028, 10, 26));
        List<CapHifzForecast.Quarter> plan = List.of(before, finished);
        assertFalse(CapHifzForecast.projectedTailFinishedBeforeYear(plan, 2027));
        assertFalse("Final An-Nās stays visible in its projected year",
            CapHifzForecast.projectedTailFinishedBeforeYear(plan, 2028));
        assertTrue("Following year must show only Entretien",
            CapHifzForecast.projectedTailFinishedBeforeYear(plan, 2029));
        assertTrue("2031 BOOX regression: no further Maîtrise rail",
            CapHifzForecast.projectedTailFinishedBeforeYear(plan, 2031));
        assertFalse("Unknown completion must not fabricate Entretien",
            CapHifzForecast.projectedTailFinishedBeforeYear(List.of(before), 2031));
    }

    @Test public void todayAndHifzNavigationKeepCanonicalRouting() throws Exception {
        String home=read(MAIN);
        assertTrue(home.contains("line.setOnClickListener(v -> openToday())"));
        assertFalse("Even one session must show the choice window",
            home.contains("if(sessions.size()<=1){ openMode(mode,scheduled); return; }"));
        assertTrue(home.contains("showTodayWindow(sessions);"));
        assertTrue("Quick access must use the actual, dated, unvalidated own-family slot",
            home.contains("HifzBacklog.onDate(backlogPending,today)"));
        assertTrue("Sabqi access is allowed only on an unvalidated Sabqi date",
            home.contains("setLineEnabled(sabqiQuickAccess,slot!=null && HifzSessionActivity.SABQI.equals(slot.mode))"));
        assertTrue("Itqan access is allowed only on an unvalidated Itqan date",
            home.contains("setLineEnabled(itqanQuickAccess,slot!=null && HifzSessionActivity.ITQAN.equals(slot.mode))"));
        assertTrue(home.contains("new Intent(this, StudyReaderActivity.class)"));
        assertTrue(home.contains("new Intent(this, AtlasMapActivity.class)"));
        assertFalse("No FreeMem shortcut on the Home navigation",
            home.contains("new Intent(this, FreeMemActivity.class)"));
        assertTrue(home.contains("new Intent(this, ProgressMapActivity.class)"));
        assertFalse(home.contains("new Intent(this, IbnKathirMapActivity.class)"));
        assertFalse(home.contains("new Intent(this, QuizActivity.class)"));
    }

    @Test public void fixedLucideSilhouettesAreActuallyPresentNotOnlyNames() throws Exception {
        String quiz=read(RES+"ic_ui_quiz.xml");
        assertTrue(quiz.contains("M22,12 A10,10 0 1,0 2,12 A10,10 0 1,0 22,12"));
        assertTrue(quiz.contains("m9 12 2 2 4-4"));
        String progress=read(RES+"ic_ui_progress_map.xml");
        assertTrue(progress.contains("M18,20 L18,10"));
        assertTrue(progress.contains("M12,20 L12,4"));
        assertTrue(progress.contains("M6,20 L6,14"));
        String back=read(RES+"ic_ui_back.xml");
        assertTrue(back.contains("m12 19-7-7 7-7") && back.contains("M19 12H5"));
        String resume=read(RES+"ic_ui_resume.xml");
        // Resume is circle-play; repeat is refresh-cw. Keep the two actions visually distinct.
        assertTrue(resume.contains("M2,12 A10,10 0 1,0 22,12 A10,10 0 1,0 2,12 Z"));
        assertTrue(resume.contains("M10 8 L16 12 L10 16 Z"));
        String repeat=read(RES+"ic_ui_repeat.xml");
        assertTrue(repeat.contains("M3 12a9 9"));
        assertTrue(repeat.contains("M21 3v5h-5"));
        assertTrue(repeat.contains("M21 12a9 9"));
        assertTrue(repeat.contains("M8 16H3v5"));
        assertFalse("Resume and repeat must remain distinct", resume.equals(repeat));
        String session=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        assertTrue(session.contains("addRoundAction(R.drawable.ic_ui_resume,"));
        for (String xml : new String[]{quiz,progress,back,resume,repeat}) {
            assertTrue(xml.contains("android:strokeColor=\"#121211\""));
            assertTrue(xml.contains("android:viewportWidth=\"24\""));
        }
    }
}

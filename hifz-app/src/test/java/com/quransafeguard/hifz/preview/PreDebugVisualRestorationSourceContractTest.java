package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import static org.junit.Assert.*;

/** Auditable UI-only regression guards; these are not BOOX hardware proofs.
 * Keep all Hifz engines and Quranic geometry outside the scope of this test. */
public final class PreDebugVisualRestorationSourceContractTest {
    private static String read(String path) throws Exception {
        Path f=Paths.get(path);
        if(!Files.exists(f))f=Paths.get("..",path);
        return new String(Files.readAllBytes(f),StandardCharsets.UTF_8);
    }

    @Test public void lectureHighlightsExactQcfWordBoxesAndNeverUsesUnderline() throws Exception {
        String js=read("hifz-app/src/main/assets/hifzreader/reader.js");
        int first=js.indexOf("function semanticCueRect(rect,cue){");
        int end=js.indexOf("function semanticCueLayer(svg){",first);
        assertTrue(first>0 && end>first);
        String cue=js.substring(first,end);
        assertTrue("The exact source word coordinates must be used",cue.contains("rect.x")
            && cue.contains("rect.y") && cue.contains("rect.width") && cue.contains("rect.height"));
        assertTrue("Restore translucent Al-Munir style highlight BEHIND the amorce words",
            cue.contains("setAttribute('fill','var(--sel)')")
            && cue.contains("setAttribute('fill-opacity',eink?'0.16':'0.10')"));
        assertTrue(cue.contains("N?.semanticCueTap?.(String(cue.id))"));
        assertFalse("User rejected underlining as a substitute for the highlight",
            cue.contains("createElementNS(NS,'line')"));
        assertFalse("No huge border around the calligraphy",
            cue.contains("setAttribute('stroke-width'"));
    }

    @Test public void contractPictogramsStayVisibleAndParcoursUsesArchitecturalPath() throws Exception {
        String ui=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/Ui.java");
        String home=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        assertTrue(home.contains("R.drawable.ic_haafidh_parcours, getString(R.string.nav_plan)"));
        assertTrue(ui.contains("new int[]{MUTED,PAPER,INK,INK}"));
        assertTrue("Selected icon must be dark on light background",ui.contains(
            "shape(SURFACE, LINE, dp(context, 6), Math.max(1, dp(context, 1)))"));
        assertTrue("The compact Today action must keep a readable text CTA and a 120dp minimum touch area",
            home.contains("Ui.bookText(this, getString(R.string.today_continue), 20f, true)")
            && home.contains("line.setMinimumHeight(Ui.dp(this, 120))"));
        assertTrue("The four equal home destinations must retain their visible frozen pictograms",
            home.contains("ImageView icon = new ImageView(this);")
            && home.contains("icon.setImageResource(drawable);")
            && home.contains("private LinearLayout primaryTile(LinearLayout parent, int drawable")
            && !home.contains("icon.setColorFilter(Ui.INK);")
            && home.contains("tile.setMinimumHeight(Ui.dp(this, sideDp + 36))")
            && home.contains("booxIconDp(2, 112)")
            && home.contains("tile.addView(caption)"));
    }

    @Test public void weeklyDialogIsCompactAndManualIsTruthfullyNamed() throws Exception {
        String main=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String settings=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        assertTrue(main.contains("getString(R.string.calendar_program_default)"));
        assertTrue(main.contains("getString(R.string.programme_feedback_manual_days)"));
        String calendar = read("hifz-app/src/main/res/values/calendar_strings.xml");
        String programme = read("hifz-app/src/main/res/values/programme_feedback_strings.xml");
        assertTrue(calendar.contains("Standard · 3 Sabqi / 3 Itqān"));
        assertTrue(programme.contains("Manuel · nombre de jours"));
        assertFalse((main+calendar+programme).contains("Manuel : répartition choisie"));
        assertTrue(settings.contains("getString(R.string.cadence_split_finals,days,6-days)"));
        assertTrue(settings.contains("getString(R.string.cadence_split,3,3)"));
        assertTrue("Historical cadence changes remain effective-dated",
            read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzPrefs.java")
                .contains("weeklyProgramTransitionsV1"));
    }

    @Test public void onlyOwnerApprovedAyahThemesLabelsDisplayedAndLegacySourceRemainsAuditOnly() throws Exception {
        String reader=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java");
        String titles=read("hifz-app/src/audit/legacy-ibn-kathir/java/IbnKathirOfflineTitles.java");
        assertTrue("First launch highlights the available exact-word amorces",
            reader.contains(".getBoolean(\"ayah_themes_start_markers_visible\",true)"));
        assertTrue("The OFF toggle is still explicitly persisted",
            reader.contains(".putBoolean(\"ayah_themes_start_markers_visible\",semanticCuesEnabled)"));
        assertTrue(reader.contains("AyahThemesCueIndex.load(this)"));
        assertTrue("Untitled cue must immediately clear any previous caption",
            reader.contains("if(label==null){closeSemanticTitle();return;}"));
        assertTrue("Page change must close the stale caption",
            reader.contains("closeSemanticTitle();\n        closeTafsirPanels();"));
        assertFalse(reader.contains("English heading not yet verified"));
        assertTrue(titles.contains("if(group.surah==50)return verifiedQafHeadings(group);"));
        assertTrue(titles.contains("if(group.surah==53)return verifiedNajmHeadings(group);"));
    }
}

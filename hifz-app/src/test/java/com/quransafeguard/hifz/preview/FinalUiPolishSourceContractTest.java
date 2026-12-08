package com.quransafeguard.hifz.preview;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Final BOOX UI contract: Study shares the approved offline inline player and Hifz chrome stays explicit and e-ink safe. */
public final class FinalUiPolishSourceContractTest {
    private static String read(String repoPath) throws Exception {
        Path direct = Paths.get(repoPath);
        if (Files.exists(direct)) return new String(Files.readAllBytes(direct), StandardCharsets.UTF_8);
        Path parent = Paths.get("..", repoPath);
        if (Files.exists(parent)) return new String(Files.readAllBytes(parent), StandardCharsets.UTF_8);
        throw new IllegalStateException("Missing repository file: " + repoPath);
    }

    @Test public void studyModeReusesApprovedOfflineInlinePlayer() throws Exception {
        String study = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java");
        String audio = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzAudioDialog.java");
        assertTrue(study.contains("readingAudioHost"));
        assertTrue(study.contains("new HifzAudioDialog(this,mushaf,verses)"));
        assertTrue(study.contains("readingAudio.attachInline(readingAudioHost)"));
        assertTrue(study.contains("new HifzAudioGate(this).installed()"));
        assertTrue(study.contains("closeReadingAudio();"));
        assertFalse(study.contains("new MediaPlayer("));
        assertFalse(audio.contains("new Dialog("));
        assertTrue(audio.contains("onActivityPaused(Activity a) { if(a==activity)suspendPlayback(); }"));
    }

    @Test public void unavailableTafsirAuthorsAreAbsentRatherThanDisabled() throws Exception {
        String study = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java");
        assertFalse(study.contains("edition.displayName + \" · —\""));
        assertFalse(study.contains("Hors couverture"));
        assertTrue(study.contains("available.size() <= 1"));
    }

    @Test public void multipleAvailableTafsirsUseOneCompactDropdown() throws Exception {
        String study = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java");
        assertTrue(study.contains("PopupMenu"));
        assertTrue(study.contains("showTafsirEditionMenu"));
        assertFalse(study.contains("styleTafsirEditionButton"));
        assertFalse(study.contains("new GradientDrawable()"));
    }

    /** Spec UI pass 2: Lecture footer is [Tafsir] [Amorces] [Annoter], icons only, slim bars. */
    @Test public void studyTafsirIsAnIconActionInASlimAlwaysClickableBar() throws Exception {
        String study = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java");
        assertFalse("no caption-under-icon action", study.contains("Ui.roundAction(this, R.drawable.ic_ui_tafsir"));
        assertTrue("Tafsir uses the shared icon grammar", study.contains("Ui.iconButton(this, R.drawable.ic_ui_tafsir, getString(R.string.reading_tafsir), v -> openConsultation(ReadingSource.Kind.TAFSIR))"));
        assertTrue("Tafsir must explain the missing selection instead of being disabled", study.contains("R.string.reading_select_verse"));
        assertFalse("Tafsir action must never be disabled in Lecture", study.contains("tafsirButton.setEnabled(false)"));
        assertTrue("action bar keeps the 48dp touch height only", study.contains("readerActions.setMinimumHeight(Ui.dp(this, 48))"));
        assertTrue("no blank band between actions and the surah/hizb rail", study.contains("railParams.topMargin = 0;"));
    }

    @Test public void audioRemainsAvailableInHifzAndFreeMem() throws Exception {
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        String free = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/FreeMemActivity.java");
        assertTrue(session.contains("HifzAudioDialog"));
        assertTrue(session.contains("getString(R.string.free_mem_audio)"));
        assertTrue(free.contains("HifzAudioDialog"));
        assertTrue(free.contains("Audio"));
    }

    @Test public void userFacingHifzVocabularyUsesCanonicalSchema6Names() throws Exception {
        String main = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        String settings = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        for (String action : new String[]{"path_learn", "path_deepen", "path_active_review"}) assertTrue(main.contains("R.string." + action));
        for (String label : new String[]{"path_learn", "path_deepen", "path_consolidate", "session_feedback_review"})
            assertTrue(session.contains("return getString(R.string." + label + ")"));
        String french = read("hifz-app/src/main/res/values/universal_strings.xml");
        assertTrue(french.contains("name=\"path_learn\">Apprentissage<"));
        assertTrue(french.contains("name=\"path_deepen\">Stabilisation<"));
        assertTrue(french.contains("name=\"path_consolidate\">Consolidation<"));
        assertTrue(read("hifz-app/src/main/res/values/session_feedback_strings.xml")
            .contains("name=\"session_feedback_review\">Révision<"));
        assertTrue(settings.contains("subScreen(null, R.string.settings_about, 0)"));
        assertTrue(settings.contains("getString(R.string.settings_progress_schema)"));
        assertTrue(settings.contains("consolidationSchemaNote.setText(getString(R.string.cadence_consolidation_evening,stabilizationDays));"));
        assertFalse(settings.contains("section(root,\"Repères\")"));
        assertFalse(settings.contains("addRepere(root"));
    }

    @Test public void settingsKeepConsolidationSpeedAndLegacyDiagnostic() throws Exception {
        String settings = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        String speed = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSpeedStore.java");
        assertFalse(settings.contains("\"Vitesse · Révision passive\""));
        assertTrue(settings.contains("getString(R.string.settings_consolidation_speed)"));
        assertTrue(settings.contains("speedStore.maintenanceSummary()"));
        assertTrue(settings.contains("speedStore.consolidationSummary()"));
        assertTrue(speed.contains("context.getString(R.string.speed_summary"));
        assertTrue(speed.contains("getQuantityString(R.plurals.speed_measurements"));
        assertTrue(speed.contains("s/ligne")); // Historical receipt format.
        assertFalse(speed.contains("+ \"L/\""));
    }

    @Test public void stabilizationHalfPagePolicyIsTheRuntimeProjectionContract() throws Exception {
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        String policy = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/StabilizationHalfPagePolicy.java");
        assertTrue(policy.contains("planPage"));
        assertTrue(policy.contains("count <= 11"));
        assertTrue(session.contains("StabilizationHalfPagePolicy.planPage"));
        assertFalse(session.contains("Ancrage fractionné"));
    }

@Test public void semanticHifzIconsStayMonochromeOutlineAndTwentyFourDp() throws Exception {
        String[] files = {
            "ic_hifz_new_lesson.xml", "ic_hifz_reprise.xml", "ic_hifz_consolidation.xml",
            "ic_hifz_anchor.xml", "ic_hifz_maintenance.xml", "ic_hifz_strengthen.xml",
            "ic_hifz_waiting.xml", "ic_hifz_acquired.xml"
        };
        for (String file : files) {
            String xml = read("hifz-app/src/main/res/drawable/" + file);
            assertTrue(file, xml.contains("android:width=\"24dp\""));
            assertTrue(file, xml.contains("android:height=\"24dp\""));
            assertTrue(file, xml.contains("android:fillColor=\"@android:color/transparent\""));
            assertTrue(file, xml.contains("android:strokeWidth=\"2\""));
            assertFalse(file, xml.contains("#808080"));
            assertFalse(file, xml.contains("#888888"));
        }
    }

    @Test public void maintenanceAndConsolidationUseSeparatedSpeedCalibration() throws Exception {
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        String store = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSpeedStore.java");
        assertTrue(session.contains("calibrateMaintenance"));
        assertTrue(session.contains("calibrateConsolidation"));
        assertTrue(session.contains("instrumentationLabel"));
        assertFalse(session.contains("calibrateOldSpeed"));
        assertTrue(store.contains("murajaahSecPerLine"));
        assertTrue(store.contains("recentSecPerLine"));
    }

    @Test public void legacyCoreActionsStillExist() throws Exception {
        String main = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String free = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/FreeMemActivity.java");
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        assertTrue(main.contains("R.string.nav_read"));
        String advanced = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        assertFalse("Libre must no longer compete with Lecture on Home",
            main.contains("secondaryTile(secondary, \"Mémorisation libre\""));
        assertTrue("Free memorisation remains reachable as a preserved advanced tool",
            advanced.contains("Ui.settingRow(this,getString(R.string.free_mem_entry)")
            && advanced.contains("new Intent(this,FreeMemActivity.class)"));
        assertTrue(main.contains("getString(R.string.nav_settings)"));
        assertTrue(free.contains("R.string.free_mem_remove_rep"));
        assertTrue(free.contains("R.string.free_mem_add_rep"));
        assertTrue(free.contains("R.string.free_mem_reset"));
        assertTrue(free.contains("R.string.fragility_next"));
        assertTrue(free.contains("R.string.fragility_previous"));
        // The actions must remain bound to their original icons and resource IDs,
        // not to the literal French strings that used to label those actions.
        assertTrue(session.contains("R.drawable.ic_ui_repeat,getString(R.string.sabqi_repeat)"));
        assertTrue(session.contains("R.drawable.ic_ui_reveal,getString(R.string.itqan_reader_reveal)"));
        assertTrue(session.contains("R.drawable.ic_ui_validate,getString(R.string.itqan_reader_validate)"));
        for (String locale : new String[]{"values", "values-en", "values-wo"}) {
            String strings = read("hifz-app/src/main/res/" + locale + "/universal_strings.xml");
            for (String key : new String[]{"sabqi_repeat", "itqan_reader_reveal", "itqan_reader_validate"}) {
                assertTrue(locale + " must supply a nonempty label for " + key,
                    java.util.regex.Pattern.compile("<string name=\"" + key + "\">[^<]+</string>")
                        .matcher(strings).find());
            }
        }
        assertTrue(session.contains("getString(R.string.free_mem_audio)"));
    }

    @Test public void runtimeExceptionsAreLoggedButNotShownRawToLearner() throws Exception {
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        assertTrue(session.contains("android.util.Log.e"));
        assertTrue(session.contains("progress.setText(R.string.session_feedback_render_error)"));
        assertTrue(read("hifz-app/src/main/res/values/session_feedback_strings.xml")
            .contains("La séance ne peut pas être affichée"));
        assertFalse(session.contains("progress.setText(detail)"));
    }
}

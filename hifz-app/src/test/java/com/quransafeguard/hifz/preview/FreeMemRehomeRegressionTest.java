package com.quransafeguard.hifz.preview;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Hiding the standalone free-memory home tile must never delete its
 * independent memorisation, saved repetitions, archive, or manual masks.
 * Reader/Atlas remain byte-protected by guard_atlas_boox_visual_snapshot.py.
 */
public final class FreeMemRehomeRegressionTest {
    private static String source(String name) throws Exception {
        String prefix = "hifz-app/src/main/java/com/quransafeguard/hifz/preview/";
        Path file = Paths.get(prefix + name);
        if (!Files.exists(file)) file = Paths.get("..", prefix + name);
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    @Test public void homeRemovesCompetingLibreTileButRetainsFourDestinations() throws Exception {
        String main = source("MainActivity.java");
        assertFalse(main.contains("secondaryTile(secondary, \"Mémorisation libre\""));
        assertFalse(main.contains("geometryActions.add(free)"));
        assertTrue(main.contains("primaryTile(practiceRow, R.drawable.ic_haafidh_parcours"));
        assertTrue(main.contains("primaryTile(readingRow, R.drawable.ic_haafidh_lecture"));
        assertTrue(main.contains("primaryTile(readingRow, R.drawable.ic_haafidh_atlas"));
        assertTrue(main.contains("primaryTile(practiceRow, R.drawable.ic_haafidh_progression"));
    }

    @Test public void standaloneMemorisationStaysDiscoverableAsAnAdvancedTool() throws Exception {
        String settings = source("SettingsActivity.java");
        assertTrue(settings.contains("Ui.settingRow(this,getString(R.string.free_mem_entry)"));
        assertTrue(settings.contains("startActivity(new Intent(this,FreeMemActivity.class))"));
        String standalone = source("FreeMemActivity.java");
        assertTrue(standalone.contains("getSharedPreferences(\"free_mem_preview\""));
        assertTrue(standalone.contains("int[] levels={0,25,50,75,100};"));
        assertTrue(standalone.contains("count++;save();updateCounter()"));
        assertTrue(standalone.contains("count--;save();updateCounter()"));
        assertTrue(standalone.contains("HifzAudioDialog"));
    }

    @Test public void backupsPreserveFreeMemoryAndGuidedHifzNeverSharesItsCounter() throws Exception {
        String backup = source("HifzBackup.java");
        String standalone = source("FreeMemActivity.java");
        assertTrue(backup.contains("return snapshot(context).put(\"magic\", MAGIC)"));
        assertTrue(backup.contains(".put(\"free_mem\", encoded(context.getSharedPreferences(FREE_MEM_NAME"));
        assertTrue(backup.contains("validateFreeMemory(freeMem)"));
        assertFalse(standalone.contains("completeSabqiBlockV6("));
        assertFalse(standalone.contains("completeStabilizationBlockV6("));
    }
}
